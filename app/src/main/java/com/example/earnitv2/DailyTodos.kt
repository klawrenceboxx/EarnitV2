package com.kaleel.earnitv2

import android.content.Context
import java.time.LocalDate
import java.util.UUID

/**
 * The "check off my to-dos" requirement on a Complete to Unlock rule. It is stored as an ordinary
 * requirement with an id no app can have, so saved rules, Cloud Sync and the Chrome extension
 * need no new format: its progress is 0 until today's list is done, then the full amount.
 */
object TodoRequirement {
    const val ID = "todo:daily"
    const val NAME = "To-dos"
    private const val SECONDS = 60L

    fun create() = EarnItRuleStore.RuleRequirement(EarnItRuleStore.RuleApp(ID, NAME), SECONDS)
}

val EarnItRuleStore.RuleRequirement.isTodos: Boolean get() = app.packageName == TodoRequirement.ID

/** Checkboxes are easy to tick without doing anything, so to-dos only ever count next to app time. */
internal fun List<EarnItRuleStore.RuleRequirement>.includesAppTime(): Boolean = any { !it.isTodos }

data class DailyTodo(val id: String, val text: String, val done: Boolean = false)

/** One day's list. [finished] stays true once reached, so nothing relocks later that day. */
data class DailyTodoList(
    val day: LocalDate,
    val items: List<DailyTodo> = emptyList(),
    val finished: Boolean = false
) {
    val doneCount: Int get() = items.count { it.done }
    val canAdd: Boolean get() = items.size < DailyTodos.MAX_PER_DAY
}

/** Pure rules for the list. An empty list never counts as finished. */
object DailyTodos {
    const val MAX_PER_DAY = 3
    const val MAX_TEXT_LENGTH = 80

    /** On a new day, finished to-dos go away and unfinished ones carry over. */
    fun on(day: LocalDate, saved: DailyTodoList?): DailyTodoList = when {
        saved == null -> DailyTodoList(day)
        saved.day == day -> saved
        else -> DailyTodoList(day, saved.items.filterNot { it.done })
    }

    fun add(list: DailyTodoList, id: String, text: String): DailyTodoList {
        val clean = clean(text)
        if (clean.isEmpty() || !list.canAdd) return list
        return list.copy(items = list.items + DailyTodo(id, clean))
    }

    fun setDone(list: DailyTodoList, id: String, done: Boolean): DailyTodoList =
        settle(list.copy(items = list.items.map { if (it.id == id) it.copy(done = done) else it }))

    fun remove(list: DailyTodoList, id: String): DailyTodoList =
        settle(list.copy(items = list.items.filterNot { it.id == id }))

    private fun settle(list: DailyTodoList): DailyTodoList =
        list.copy(finished = list.finished || (list.items.isNotEmpty() && list.items.all { it.done }))

    private fun clean(text: String): String =
        text.replace(Regex("[\\u001E\\u001F\\s]+"), " ").trim().take(MAX_TEXT_LENGTH).trim()

    fun encode(list: DailyTodoList): String =
        (listOf("${list.day}$FIELD${list.finished}") +
            list.items.map { "${it.id}$FIELD${it.done}$FIELD${it.text}" }).joinToString(RECORD)

    fun decode(raw: String?): DailyTodoList? {
        val records = raw?.split(RECORD) ?: return null
        val head = records.first().split(FIELD)
        val day = runCatching { LocalDate.parse(head[0]) }.getOrNull() ?: return null
        val items = records.drop(1).mapNotNull { record ->
            val fields = record.split(FIELD)
            if (fields.size == 3) DailyTodo(fields[0], fields[2], fields[1].toBoolean()) else null
        }
        return DailyTodoList(day, items, head.getOrNull(1).toBoolean())
    }

    private const val FIELD = "\u001F"
    private const val RECORD = "\u001E"
}

/** Today's to-dos, shared by every rule that asks for them. They stay on this device. */
object DailyTodoStore {
    private const val PREFS_NAME = "daily_todos"
    private const val KEY_LIST = "list"

    fun today(context: Context, day: LocalDate = LocalDate.now()): DailyTodoList =
        DailyTodos.on(day, DailyTodos.decode(prefs(context).getString(KEY_LIST, null)))

    fun add(context: Context, text: String): DailyTodoList =
        update(context) { DailyTodos.add(it, UUID.randomUUID().toString(), text) }

    fun setDone(context: Context, id: String, done: Boolean): DailyTodoList =
        update(context) { DailyTodos.setDone(it, id, done) }

    fun remove(context: Context, id: String): DailyTodoList =
        update(context) { DailyTodos.remove(it, id) }

    /** What the reward ledger records for this requirement on this device. */
    fun progressSeconds(context: Context, requirement: EarnItRuleStore.RuleRequirement): Long =
        if (today(context).finished) requirement.requiredSeconds else 0L

    @Synchronized
    private fun update(context: Context, change: (DailyTodoList) -> DailyTodoList): DailyTodoList {
        val before = today(context)
        val after = change(before)
        prefs(context).edit().putString(KEY_LIST, DailyTodos.encode(after)).commit()
        if (after.finished && !before.finished) CloudSync.nudge(context) // so Chrome opens too
        return after
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
