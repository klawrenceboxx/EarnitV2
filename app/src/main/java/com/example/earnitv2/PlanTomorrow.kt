package com.kaleel.earnitv2

import android.content.Context
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What happens once the deadline passes and the next day still isn't planned. */
enum class PlanMissedAction { Remind, LockRules, BlockEverything }

data class PlanTomorrowSettings(
    val enabled: Boolean = false,
    /** Minute of the day the plan for the next day is due. */
    val dueMinute: Int = 21 * 60 + 30,
    /** Half hours that must be filled before the plan can be saved. */
    val minimumHalfHours: Int = 12,
    val ifMissed: PlanMissedAction = PlanMissedAction.BlockEverything,
    /** Last time these settings changed. Deadlines before it never count, so a change can't lock the phone on the spot. */
    val armedAtMillis: Long = 0L
)

/** A plan whose deadline has passed. */
data class OverduePlan(val target: LocalDate, val dueAt: LocalDateTime, val requiredHalfHours: Int)

/** Half-hour slots by index: 0 is 00:00, 47 is 23:30. */
typealias DayPlan = Map<Int, String>

/** Half hours in a row with the same activity. [end] is the first slot after it. */
data class PlanSegment(val start: Int, val end: Int, val activity: String)

/** All rules about when a plan is due and what counts as done. No Android in here, so it can be tested directly. */
object PlanTomorrow {
    const val HALF_HOUR = 30
    /** The planner shows 07:00 to 22:00. */
    val SLOTS = 14 until 44
    const val MIN_DUE_MINUTE = 12 * 60
    const val MAX_DUE_MINUTE = 23 * 60 + 30
    const val DUE_STEP_MINUTES = 15
    const val MIN_HALF_HOURS = 2
    val MAX_HALF_HOURS = SLOTS.count()
    const val MAX_ACTIVITY_LENGTH = 24
    const val MAX_ACTIVITIES = 16
    val DEFAULT_ACTIVITIES = listOf("Deep work", "Client work", "Gym", "Meals", "Rest")
    private const val NUDGE_MINUTES = 15L
    private const val HEADS_UP_MINUTES = 30L

    fun normalize(settings: PlanTomorrowSettings): PlanTomorrowSettings = settings.copy(
        dueMinute = settings.dueMinute.coerceIn(MIN_DUE_MINUTE, MAX_DUE_MINUTE),
        minimumHalfHours = settings.minimumHalfHours.coerceIn(MIN_HALF_HOURS, MAX_HALF_HOURS)
    )

    /** Whether [updated] locks less, or later, than [current]. Strict Mode holds such a change back. */
    fun loosens(current: PlanTomorrowSettings, updated: PlanTomorrowSettings): Boolean =
        current.enabled && current.ifMissed != PlanMissedAction.Remind && (
            !updated.enabled || updated.ifMissed < current.ifMissed ||
                updated.dueMinute > current.dueMinute || updated.minimumHalfHours < current.minimumHalfHours
            )

    /**
     * The plan that should have been made by now, or null. The latest deadline that has passed is the
     * one that counts: from tonight's deadline that is tomorrow, and before it, today. So a plan
     * missed last night is still asked for this morning.
     */
    fun overdue(
        settings: PlanTomorrowSettings,
        now: LocalDateTime,
        isPlanned: (LocalDate) -> Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): OverduePlan? {
        if (!settings.enabled) return null
        val dueTonight = now.toLocalDate().atMinute(settings.dueMinute)
        val dueAt = if (now.isBefore(dueTonight)) dueTonight.minusDays(1) else dueTonight
        val armedAt = Instant.ofEpochMilli(settings.armedAtMillis).atZone(zoneId).toLocalDateTime()
        if (!dueAt.isAfter(armedAt)) return null
        val target = dueAt.toLocalDate().plusDays(1)
        if (isPlanned(target)) return null
        val required = requiredHalfHours(settings, target, now)
        return if (required == 0) null else OverduePlan(target, dueAt, required)
    }

    /** Never asks for more half hours than the day has left, so a late plan can always be finished. */
    fun requiredHalfHours(settings: PlanTomorrowSettings, target: LocalDate, now: LocalDateTime): Int {
        return minOf(settings.minimumHalfHours, openSlots(target, now).size)
    }

    /** The half hours of [target] that aren't over yet. Only these can be filled. */
    fun openSlots(target: LocalDate, now: LocalDateTime): List<Int> =
        SLOTS.filter { target.atMinute((it + 1) * HALF_HOUR).isAfter(now) }

    /** Today can be planned while it has half hours left, unless a missed plan has to be made first. */
    fun canPlanToday(overdue: OverduePlan?, now: LocalDateTime): Boolean =
        overdue == null && openSlots(now.toLocalDate(), now).isNotEmpty()

    /** The day the planner opens on: the overdue one if there is one, otherwise tomorrow, or today when asked for. */
    fun planningDay(overdue: OverduePlan?, now: LocalDateTime, wantsToday: Boolean = false): LocalDate = when {
        overdue != null -> overdue.target
        wantsToday && canPlanToday(overdue, now) -> now.toLocalDate()
        else -> now.toLocalDate().plusDays(1)
    }

    /** Half hours needed to save. Planning today by choice has no minimum: nothing waits on it. */
    fun halfHoursToSave(settings: PlanTomorrowSettings, target: LocalDate, overdue: OverduePlan?, now: LocalDateTime): Int =
        if (overdue?.target != target && target == now.toLocalDate()) 1
        else requiredHalfHours(settings, target, now).coerceAtLeast(1)

    /** [from] on the half hours still open, and what [plan] already had on the ones that are over. */
    fun copyOnto(plan: DayPlan, from: DayPlan, open: Collection<Int>): DayPlan =
        plan.filterKeys { it !in open } + from.filterKeys { it in open }

    /**
     * The next moment to say something: half an hour before the deadline, at the deadline, and with
     * "Remind me" every 15 minutes after it until midnight. Skips a day that is already planned.
     */
    fun nextReminder(
        settings: PlanTomorrowSettings,
        now: LocalDateTime,
        isPlanned: (LocalDate) -> Boolean
    ): LocalDateTime? {
        if (!settings.enabled) return null
        for (offset in 0L..2L) {
            val evening = now.toLocalDate().plusDays(offset)
            if (isPlanned(evening.plusDays(1))) continue
            val dueAt = evening.atMinute(settings.dueMinute)
            var next = dueAt.minusMinutes(HEADS_UP_MINUTES)
            if (next.isAfter(now)) return next
            next = dueAt
            while (!next.isAfter(now)) {
                if (settings.ifMissed != PlanMissedAction.Remind) break
                next = next.plusMinutes(NUDGE_MINUTES)
            }
            if (next.isAfter(now) && next.toLocalDate() == evening) return next
        }
        return null
    }

    /** Benjamin Franklin time blocks as a plan. A block takes each half hour it covers at least half of. */
    internal fun fromTimeBlocks(blocks: List<PlannedTimeBlock>): DayPlan = blocks.filter { it.status != TimeBlockStatus.Skipped }.flatMap { block ->
        SLOTS.filter { slot ->
            val start = slot * HALF_HOUR
            minOf(block.endMinute, start + HALF_HOUR) - maxOf(block.startMinute, start) >= HALF_HOUR / 2
        }.map { it to cleanActivity(block.title) }
    }.toMap()

    fun toggle(plan: DayPlan, slot: Int, activity: String?): DayPlan = when {
        slot !in SLOTS -> plan
        activity == null || plan[slot] == activity -> plan - slot
        else -> plan + (slot to activity)
    }

    fun segments(plan: DayPlan): List<PlanSegment> =
        plan.toSortedMap().entries.fold(emptyList()) { done, (slot, activity) ->
            val last = done.lastOrNull()
            if (last != null && last.end == slot && last.activity == activity) {
                done.dropLast(1) + last.copy(end = slot + 1)
            } else {
                done + PlanSegment(slot, slot + 1, activity)
            }
        }

    fun cleanActivity(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").take(MAX_ACTIVITY_LENGTH).trim()

    fun hoursLabel(halfHours: Int): String {
        val number = if (halfHours % 2 == 0) "${halfHours / 2}" else "${halfHours / 2}.5"
        return "$number ${if (halfHours == 2) "hour" else "hours"}"
    }

    internal fun encodePlan(plan: DayPlan): String = plan.toSortedMap().entries
        .filter { it.key in 0..47 && it.value.isNotBlank() }
        .joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }

    internal fun decodePlan(raw: String?): DayPlan = raw.orEmpty().split("&").mapNotNull { entry ->
        val slot = entry.substringBefore("=").toIntOrNull()?.takeIf { it in 0..47 } ?: return@mapNotNull null
        val activity = decode(entry.substringAfter("=", "")).takeIf { it.isNotBlank() } ?: return@mapNotNull null
        slot to activity
    }.toMap()

    internal fun encodeList(values: List<String>): String =
        values.joinToString("&") { URLEncoder.encode(it, "UTF-8") }

    internal fun decodeList(raw: String): List<String> =
        raw.split("&").map(::decode).filter { it.isNotBlank() }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault("")

    private fun LocalDate.atMinute(minute: Int): LocalDateTime = atStartOfDay().plusMinutes(minute.toLong())
}

/** Settings, saved plans and unfinished drafts. Kept on this phone only. */
object PlanTomorrowStore {
    private const val PREFS = "plan_tomorrow"
    private const val PLAN_PREFIX = "plan_"
    private const val DRAFT_PREFIX = "draft_"
    private const val HAPPENED_PREFIX = "happened_"
    private const val KEY_ACTIVITIES = "activities"
    private const val KEY_RULES_OFF = "rules_off"
    private const val KEY_BLOCKS_MOVED = "time_blocks_moved"

    fun settings(context: Context): PlanTomorrowSettings {
        val prefs = prefs(context)
        val defaults = PlanTomorrowSettings()
        return PlanTomorrow.normalize(
            PlanTomorrowSettings(
                enabled = prefs.getBoolean("enabled", defaults.enabled),
                dueMinute = prefs.getInt("due_minute", defaults.dueMinute),
                minimumHalfHours = prefs.getInt("minimum_half_hours", defaults.minimumHalfHours),
                ifMissed = prefs.getString("if_missed", null)
                    ?.let { raw -> PlanMissedAction.entries.firstOrNull { it.name == raw } }
                    ?: defaults.ifMissed,
                armedAtMillis = prefs.getLong("armed_at", 0L)
            )
        )
    }

    /**
     * Returns false and changes nothing while a missed plan is locking the phone (planning is the way out),
     * or when Strict Mode is on and the change would lock less.
     */
    fun saveSettings(context: Context, settings: PlanTomorrowSettings, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (lockingPlan(context, now) != null) return false
        val clean = PlanTomorrow.normalize(settings)
        if (PlanTomorrow.loosens(settings(context), clean) && CloudSync.strictModeProtecting(context)) return false
        prefs(context).edit()
            .putBoolean("enabled", clean.enabled)
            .putInt("due_minute", clean.dueMinute)
            .putInt("minimum_half_hours", clean.minimumHalfHours)
            .putString("if_missed", clean.ifMissed.name)
            .putLong("armed_at", now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            .commit()
        PlanTomorrowReminder.reschedule(context)
        PlanWidget.refresh(context)
        return true
    }

    fun overdue(context: Context, now: LocalDateTime = LocalDateTime.now()): OverduePlan? =
        PlanTomorrow.overdue(settings(context), now, { isPlanned(context, it) })

    /** The overdue plan when it locks something, not only reminds. */
    fun lockingPlan(context: Context, now: LocalDateTime = LocalDateTime.now()): OverduePlan? =
        if (settings(context).ifMissed == PlanMissedAction.Remind) null else overdue(context, now)

    fun blocksEverything(context: Context, now: LocalDateTime = LocalDateTime.now()): Boolean =
        settings(context).ifMissed == PlanMissedAction.BlockEverything && overdue(context, now) != null

    /** Whether the missed plan locks this Rule. The always-allowed apps stay open even if the Rule lists them. */
    fun locksRule(context: Context, rule: EarnItRuleStore.Rule, packageName: String?): Boolean {
        if (rule.type != EarnItRuleStore.RuleType.CompleteToUnlock) return false
        if (settings(context).ifMissed != PlanMissedAction.LockRules || !requiredByRule(context, rule.id)) return false
        if (overdue(context) == null) return false
        return packageName == null || packageName !in PlanLockAllowedApps.packages(context)
    }

    fun requiredByRule(context: Context, ruleId: String): Boolean =
        ruleId !in prefs(context).getStringSet(KEY_RULES_OFF, emptySet()).orEmpty()

    fun setRequiredByRule(context: Context, ruleId: String, required: Boolean): Boolean {
        if (lockingPlan(context) != null || (!required && CloudSync.strictModeProtecting(context))) return false
        val off = prefs(context).getStringSet(KEY_RULES_OFF, emptySet()).orEmpty()
        prefs(context).edit().putStringSet(KEY_RULES_OFF, if (required) off - ruleId else off + ruleId).commit()
        return true
    }

    fun isPlanned(context: Context, date: LocalDate): Boolean = prefs(context).contains(PLAN_PREFIX + date)

    /** Only plans that had enough in them are ever stored here, so its presence means the day is planned. */
    fun plan(context: Context, date: LocalDate): DayPlan =
        PlanTomorrow.decodePlan(prefs(context).getString(PLAN_PREFIX + date, null))

    /** Saves the plan if it has enough in it, which also lifts any lock waiting on that day. */
    fun savePlan(context: Context, date: LocalDate, plan: DayPlan, now: LocalDateTime = LocalDateTime.now()): Boolean {
        val overdue = overdue(context, now)
        if (plan.size < PlanTomorrow.halfHoursToSave(settings(context), date, overdue, now)) return false
        prefs(context).edit()
            .putString(PLAN_PREFIX + date, PlanTomorrow.encodePlan(plan))
            .remove(DRAFT_PREFIX + date)
            .commit()
        // Planning today leaves the reminder for tomorrow's plan alone.
        if (date == PlanTomorrow.planningDay(overdue, now)) PlanTomorrowReminder.cancelNotification(context)
        PlanTomorrowReminder.reschedule(context)
        DeepWorkStartPrompt.reschedule(context)
        PlanWidget.refresh(context)
        return true
    }

    /** What the person marked for each half hour. Phone time is read from the phone, not stored here. */
    fun happened(context: Context, date: LocalDate): DayPlan =
        PlanTomorrow.decodePlan(prefs(context).getString(HAPPENED_PREFIX + date, null))

    fun saveHappened(context: Context, date: LocalDate, happened: DayPlan) {
        prefs(context).edit().putString(HAPPENED_PREFIX + date, PlanTomorrow.encodePlan(happened)).apply()
    }

    /** What the planner opens with: the unfinished draft, or the plan already saved. */
    fun draft(context: Context, date: LocalDate): DayPlan =
        PlanTomorrow.decodePlan(prefs(context).getString(DRAFT_PREFIX + date, null) ?: prefs(context).getString(PLAN_PREFIX + date, null))

    fun saveDraft(context: Context, date: LocalDate, plan: DayPlan) {
        prefs(context).edit().putString(DRAFT_PREFIX + date, PlanTomorrow.encodePlan(plan)).apply()
    }

    fun activities(context: Context): List<String> =
        prefs(context).getString(KEY_ACTIVITIES, null)?.let(PlanTomorrow::decodeList) ?: PlanTomorrow.DEFAULT_ACTIVITIES

    fun saveActivities(context: Context, activities: List<String>) {
        prefs(context).edit()
            .putString(KEY_ACTIVITIES, PlanTomorrow.encodeList(activities.distinct().take(PlanTomorrow.MAX_ACTIVITIES)))
            .apply()
    }

    /**
     * Once: brings what was planned in Benjamin Franklin Mode here, now that this is the only planner.
     * Today's blocks become today's plan unless there is one, and block names join the activities.
     * The original blocks stay stored, and past days still show them in the commitment history.
     */
    fun moveTimeBlocksIn(context: Context, now: LocalDateTime = LocalDateTime.now()) {
        if (prefs(context).getBoolean(KEY_BLOCKS_MOVED, false)) return
        val today = now.toLocalDate()
        val blocks = BenjaminFranklinStore.getTimeBlocks(context, today)
        val names = (BenjaminFranklinStore.getBlockTemplates(context).map { it.title } + blocks.map { it.title })
            .map(PlanTomorrow::cleanActivity).filter { it.isNotBlank() }
        if (names.isNotEmpty()) {
            saveActivities(context, (activities(context) + names).distinctBy { it.lowercase() })
        }
        val plan = PlanTomorrow.fromTimeBlocks(blocks)
        if (plan.isNotEmpty() && draft(context, today).isEmpty() && !savePlan(context, today, plan, now)) {
            saveDraft(context, today, plan)
        }
        blocks.filter { it.status == TimeBlockStatus.Planned }
            .forEach { BenjaminFranklinNotificationScheduler.cancelTimeBlock(context, it) }
        prefs(context).edit().putBoolean(KEY_BLOCKS_MOVED, true).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
