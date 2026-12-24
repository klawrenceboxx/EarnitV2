package com.kaleel.earnitv2

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.WeekFields

data class DailyCommitment(
    val date: LocalDate,
    val commitment: String,
    val estimatedMinutes: Int,
    val importance: String?,
    val completionStatus: CompletionStatus = CompletionStatus.Pending,
    val reflection: String? = null,
    val createdAtMillis: Long,
    val completedAtMillis: Long? = null
)

enum class CompletionStatus { Pending, Completed, Missed, NotReviewed }

data class BfReminderPreferences(
    val morningEnabled: Boolean = false,
    val morningHour: Int = 8,
    val morningMinute: Int = 0,
    val eveningEnabled: Boolean = true,
    val eveningHour: Int = 20,
    val eveningMinute: Int = 0
)

data class MonthlyGoal(
    val yearMonth: YearMonth,
    val goal: String
)

data class CalendarWeek(
    val weekBasedYear: Int,
    val weekOfYear: Int
)

data class WeeklyGoal(
    val week: CalendarWeek,
    val goal: String
)

data class PlannedTimeBlock(
    val id: String,
    val date: LocalDate,
    val title: String,
    val startMinute: Int,
    val endMinute: Int,
    val commitmentDate: LocalDate? = null,
    val accountabilityEnabled: Boolean = false,
    val createdAtMillis: Long,
    val status: TimeBlockStatus = TimeBlockStatus.Planned,
    val actualStartAtMillis: Long? = null,
    val actualEndAtMillis: Long? = null,
    val skippedAtMillis: Long? = null,
    val snoozedUntilMillis: Long? = null,
    val lastInterventionAtMillis: Long? = null,
    val focusProtectionEnabled: Boolean = false,
    val linkedDeepWorkSessionId: String? = null,
    val ownsDeepWorkSession: Boolean = false,
    val lastEndInterventionAtMillis: Long? = null
)

enum class TimeBlockStatus { Planned, Active, Completed, Skipped, Missed }

data class BlockTemplate(
    val id: String,
    val title: String,
    val defaultDurationMinutes: Int,
    val accountabilityEnabled: Boolean = false,
    val createdAtMillis: Long,
    val focusProtectionEnabled: Boolean = false
)

/**
 * When to ask about this commitment: at the check-in time, or, for one made after it, once its
 * estimated time has passed (by 23:45 at the latest, so it is still asked that night).
 * Null when it was made too late in the day to ask about.
 */
internal fun eveningCheckInAt(
    commitment: DailyCommitment,
    preferences: BfReminderPreferences,
    zoneId: ZoneId = ZoneId.systemDefault()
): LocalDateTime? {
    val checkIn = commitment.date.atTime(preferences.eveningHour, preferences.eveningMinute)
    val created = Instant.ofEpochMilli(commitment.createdAtMillis).atZone(zoneId).toLocalDateTime()
    if (created.isBefore(checkIn)) return checkIn
    val latest = commitment.date.atTime(23, 45)
    if (!created.isBefore(latest)) return null
    return minOf(created.plusMinutes(commitment.estimatedMinutes.toLong()), latest)
}

internal fun isEveningCheckInDue(
    commitment: DailyCommitment,
    preferences: BfReminderPreferences,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault()
): Boolean {
    if (!preferences.eveningEnabled || commitment.completionStatus != CompletionStatus.Pending) return false
    if (commitment.date != now.toLocalDate()) return false
    val askAt = eveningCheckInAt(commitment, preferences, zoneId) ?: return false
    return !now.isBefore(askAt)
}

/** The next evening alarm: later tonight if there is still something to ask about, else the next check-in time. */
internal fun nextEveningCheckIn(
    today: DailyCommitment?,
    preferences: BfReminderPreferences,
    now: LocalDateTime,
    zoneId: ZoneId = ZoneId.systemDefault()
): LocalDateTime {
    val tonight = today?.takeIf { it.completionStatus == CompletionStatus.Pending }
        ?.let { eveningCheckInAt(it, preferences, zoneId) }
    if (tonight != null && tonight.isAfter(now)) return tonight
    val checkIn = now.toLocalDate().atTime(preferences.eveningHour, preferences.eveningMinute)
    return if (checkIn.isAfter(now)) checkIn else checkIn.plusDays(1)
}

object BenjaminFranklinStore {
    private const val PREFS = "benjamin_franklin_mode"
    private const val PREFIX = "commitment_"
    /** Chrome doesn't ask for an estimate; used for tonight's check-in when one is missing. */
    private const val DEFAULT_SYNCED_MINUTES = 30
    private const val TIME_BLOCK_PREFIX = "time_blocks_"
    private const val BLOCK_TEMPLATES_KEY = "block_templates"
    // Replaces "reminder_evening_enabled", which was stored as false for anyone who had only changed
    // the morning reminder, so it can't tell "turned off" from "never chosen".
    private const val EVENING_CHECK_IN_ENABLED_KEY = "evening_check_in_enabled"
    private const val SEPARATOR = "\u001F"
    private const val RECORD_SEPARATOR = "\u001E"

    fun currentMonthlyGoal(context: Context): MonthlyGoal? =
        getMonthlyGoal(context, YearMonth.now())

    fun getMonthlyGoal(context: Context, yearMonth: YearMonth): MonthlyGoal? {
        val goal = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(monthlyGoalPreferenceKey(yearMonth), null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return MonthlyGoal(yearMonth, goal)
    }

    fun saveMonthlyGoal(context: Context, yearMonth: YearMonth, goal: String) {
        saveGoal(context, monthlyGoalPreferenceKey(yearMonth), goal)
    }

    fun clearMonthlyGoal(context: Context, yearMonth: YearMonth) {
        clearGoal(context, monthlyGoalPreferenceKey(yearMonth))
    }

    fun currentWeeklyGoal(context: Context): WeeklyGoal? =
        getWeeklyGoal(context, LocalDate.now())

    fun getWeeklyGoal(context: Context, date: LocalDate): WeeklyGoal? {
        val week = calendarWeek(date)
        val goal = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(weeklyGoalPreferenceKey(week), null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return WeeklyGoal(week, goal)
    }

    fun saveWeeklyGoal(context: Context, date: LocalDate, goal: String) {
        saveGoal(context, weeklyGoalPreferenceKey(calendarWeek(date)), goal)
    }

    fun clearWeeklyGoal(context: Context, date: LocalDate) {
        clearGoal(context, weeklyGoalPreferenceKey(calendarWeek(date)))
    }

    fun todayTimeBlocks(context: Context): List<PlannedTimeBlock> =
        getTimeBlocks(context, LocalDate.now())

    fun getTimeBlocks(context: Context, date: LocalDate): List<PlannedTimeBlock> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(timeBlockPreferenceKey(date), null)
        return decodeTimeBlocks(raw, date)
    }

    fun saveTimeBlock(context: Context, block: PlannedTimeBlock): Boolean {
        val normalized = normalizeTimeBlock(block) ?: return false
        val updated = (getTimeBlocks(context, normalized.date).filterNot { it.id == normalized.id } + normalized)
            .sortedWith(timeBlockComparator)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(timeBlockPreferenceKey(normalized.date), encodeTimeBlocks(updated))
            .apply()
        return true
    }

    fun deleteTimeBlock(context: Context, date: LocalDate, id: String) {
        val updated = getTimeBlocks(context, date).filterNot { it.id == id }
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (updated.isEmpty()) {
            editor.remove(timeBlockPreferenceKey(date))
        } else {
            editor.putString(timeBlockPreferenceKey(date), encodeTimeBlocks(updated))
        }
        editor.apply()
    }

    fun accountabilityTimeBlocksFrom(context: Context, fromDate: LocalDate): List<PlannedTimeBlock> {
        return timeBlocksFrom(context, fromDate)
            .filter { it.accountabilityEnabled }
    }

    fun activeTimeBlocksFrom(context: Context, fromDate: LocalDate): List<PlannedTimeBlock> =
        timeBlocksFrom(context, fromDate).filter { it.status == TimeBlockStatus.Active }

    fun findTimeBlock(context: Context, id: String): PlannedTimeBlock? =
        timeBlocksFrom(context, LocalDate.MIN).firstOrNull { it.id == id }

    private fun timeBlocksFrom(context: Context, fromDate: LocalDate): List<PlannedTimeBlock> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.all.keys.mapNotNull { key ->
            if (!key.startsWith(TIME_BLOCK_PREFIX)) return@mapNotNull null
            val date = key.removePrefix(TIME_BLOCK_PREFIX)
                .let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: return@mapNotNull null
            date.takeIf { !it.isBefore(fromDate) }
        }.distinct().flatMap { date -> getTimeBlocks(context, date) }
            .sortedWith(compareBy<PlannedTimeBlock>({ it.date }).then(timeBlockComparator))
    }

    fun recordTimeBlockIntervention(
        context: Context,
        date: LocalDate,
        id: String,
        deliveredAtMillis: Long
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        block.copy(lastInterventionAtMillis = deliveredAtMillis)
    }

    fun recordTimeBlockEndIntervention(
        context: Context,
        date: LocalDate,
        id: String,
        deliveredAtMillis: Long
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        block.takeIf { it.status == TimeBlockStatus.Active }
            ?.copy(lastEndInterventionAtMillis = deliveredAtMillis)
    }

    fun markTimeBlockStarted(
        context: Context,
        date: LocalDate,
        id: String,
        startedAtMillis: Long = System.currentTimeMillis(),
        linkedDeepWorkSessionId: String? = null,
        ownsDeepWorkSession: Boolean = false
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        transitionTimeBlockToActive(
            block,
            startedAtMillis,
            linkedDeepWorkSessionId = linkedDeepWorkSessionId,
            ownsDeepWorkSession = ownsDeepWorkSession
        )
    }

    fun snoozeTimeBlock(
        context: Context,
        date: LocalDate,
        id: String,
        snoozedAtMillis: Long = System.currentTimeMillis(),
        durationMillis: Long = DEFAULT_BLOCK_SNOOZE_MILLIS
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        transitionTimeBlockToSnoozed(block, snoozedAtMillis, durationMillis)
    }

    fun markTimeBlockSkipped(
        context: Context,
        date: LocalDate,
        id: String,
        skippedAtMillis: Long = System.currentTimeMillis()
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        transitionTimeBlockToSkipped(block, skippedAtMillis)
    }

    fun markTimeBlockCompleted(
        context: Context,
        date: LocalDate,
        id: String,
        completedAtMillis: Long = System.currentTimeMillis()
    ): PlannedTimeBlock? = updateTimeBlock(context, date, id) { block ->
        transitionTimeBlockToCompleted(block, completedAtMillis)
    }

    fun getBlockTemplates(context: Context): List<BlockTemplate> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(BLOCK_TEMPLATES_KEY, null)
        return decodeBlockTemplates(raw)
    }

    fun saveBlockTemplate(context: Context, template: BlockTemplate): Boolean {
        val normalized = normalizeBlockTemplate(template) ?: return false
        val updated = (getBlockTemplates(context).filterNot { it.id == normalized.id } + normalized)
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(BLOCK_TEMPLATES_KEY, encodeBlockTemplates(updated))
            .apply()
        return true
    }

    fun deleteBlockTemplate(context: Context, id: String) {
        val updated = getBlockTemplates(context).filterNot { it.id == id }
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (updated.isEmpty()) {
            editor.remove(BLOCK_TEMPLATES_KEY)
        } else {
            editor.putString(BLOCK_TEMPLATES_KEY, encodeBlockTemplates(updated))
        }
        editor.apply()
    }

    fun today(context: Context): DailyCommitment? = get(context, LocalDate.now())

    fun get(context: Context, date: LocalDate): DailyCommitment? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PREFIX + date, null) ?: return null
        val values = raw.split(SEPARATOR)
        val commitment = values.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        val storedStatus = values.getOrNull(3)
            ?.let { runCatching { CompletionStatus.valueOf(it) }.getOrNull() }
            ?: CompletionStatus.Pending
        // Past entries left as Pending (e.g. app was uninstalled/cleared) are treated as NotReviewed.
        val resolvedStatus = if (storedStatus == CompletionStatus.Pending && date.isBefore(LocalDate.now())) {
            CompletionStatus.NotReviewed
        } else {
            storedStatus
        }
        return DailyCommitment(
            date = date,
            commitment = commitment,
            estimatedMinutes = values.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            importance = values.getOrNull(2)?.takeIf { it.isNotBlank() },
            completionStatus = resolvedStatus,
            reflection = values.getOrNull(4)?.takeIf { it.isNotBlank() },
            createdAtMillis = values.getOrNull(5)?.toLongOrNull() ?: 0L,
            completedAtMillis = values.getOrNull(6)?.toLongOrNull()
        )
    }

    fun saveToday(context: Context, commitment: String, estimatedMinutes: Int, importance: String?) {
        val date = LocalDate.now()
        val record = DailyCommitment(
            date = date,
            commitment = commitment.trim(),
            estimatedMinutes = estimatedMinutes.coerceAtLeast(1),
            importance = importance?.trim()?.takeIf { it.isNotBlank() },
            createdAtMillis = System.currentTimeMillis()
        )
        save(context, record)
        val reminders = getReminderPreferences(context)
        if (reminders.eveningEnabled) BenjaminFranklinNotificationScheduler.scheduleEvening(context, reminders)
        CloudSync.commitmentChanged(context)
    }

    /** Today's commitment when the evening check-in is on, its time has passed, and it is unanswered. */
    fun checkInDue(context: Context, now: LocalDateTime = LocalDateTime.now()): DailyCommitment? =
        get(context, now.toLocalDate())
            ?.takeIf { isEveningCheckInDue(it, getReminderPreferences(context), now) }

    fun reviewToday(context: Context, completed: Boolean, reflection: String?) =
        review(context, LocalDate.now(), completed, reflection)

    /** Takes the date so a check-in answered after midnight is saved to the day it asked about. */
    fun review(context: Context, date: LocalDate, completed: Boolean, reflection: String?) {
        val current = get(context, date) ?: return
        BenjaminFranklinReceiver.cancelEveningNotification(context)
        save(context, current.copy(
            completionStatus = if (completed) CompletionStatus.Completed else CompletionStatus.Missed,
            reflection = reflection?.trim()?.takeIf { it.isNotBlank() },
            completedAtMillis = System.currentTimeMillis()
        ))
        CloudSync.commitmentChanged(context)
    }

    /** This day's commitment in the shape every device syncs, or null when there is none. */
    internal fun syncedCommitment(context: Context, date: LocalDate): SyncedCommitment? {
        val c = get(context, date) ?: return null
        val answered = c.completionStatus == CompletionStatus.Completed || c.completionStatus == CompletionStatus.Missed
        return SyncedCommitment(
            text = c.commitment,
            minutes = c.estimatedMinutes,
            importance = c.importance,
            status = when (c.completionStatus) {
                CompletionStatus.Completed -> CommitmentSync.DONE
                CompletionStatus.Missed -> CommitmentSync.MISSED
                CompletionStatus.Pending, CompletionStatus.NotReviewed -> CommitmentSync.PENDING
            },
            reflection = c.reflection,
            createdAtMillis = c.createdAtMillis,
            answeredAtMillis = if (answered) c.completedAtMillis ?: c.createdAtMillis else null
        )
    }

    /** Stores a commitment that another device wrote, and keeps tonight's check-in alarm in step. */
    internal fun applySyncedCommitment(context: Context, date: LocalDate, synced: SyncedCommitment) {
        save(context, DailyCommitment(
            date = date,
            commitment = synced.text,
            estimatedMinutes = synced.minutes ?: DEFAULT_SYNCED_MINUTES,
            importance = synced.importance,
            completionStatus = when (synced.status) {
                CommitmentSync.DONE -> CompletionStatus.Completed
                CommitmentSync.MISSED -> CompletionStatus.Missed
                else -> CompletionStatus.Pending
            },
            reflection = synced.reflection,
            createdAtMillis = synced.createdAtMillis,
            completedAtMillis = synced.answeredAtMillis
        ))
        if (date != LocalDate.now()) return
        if (synced.answered) {
            BenjaminFranklinReceiver.cancelEveningNotification(context)
        } else {
            val reminders = getReminderPreferences(context)
            if (reminders.eveningEnabled) BenjaminFranklinNotificationScheduler.scheduleEvening(context, reminders)
        }
    }

    fun getReminderPreferences(context: Context): BfReminderPreferences {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return BfReminderPreferences(
            morningEnabled = prefs.getBoolean("reminder_morning_enabled", false),
            morningHour = prefs.getInt("reminder_morning_hour", 8),
            morningMinute = prefs.getInt("reminder_morning_minute", 0),
            eveningEnabled = prefs.getBoolean(EVENING_CHECK_IN_ENABLED_KEY, true),
            eveningHour = prefs.getInt("reminder_evening_hour", 20),
            eveningMinute = prefs.getInt("reminder_evening_minute", 0)
        )
    }

    fun saveReminderPreferences(context: Context, prefs: BfReminderPreferences) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("reminder_morning_enabled", prefs.morningEnabled)
            .putInt("reminder_morning_hour", prefs.morningHour)
            .putInt("reminder_morning_minute", prefs.morningMinute)
            .putBoolean(EVENING_CHECK_IN_ENABLED_KEY, prefs.eveningEnabled)
            .putInt("reminder_evening_hour", prefs.eveningHour)
            .putInt("reminder_evening_minute", prefs.eveningMinute)
            .apply()
    }

    private fun save(context: Context, record: DailyCommitment) {
        val raw = listOf(
            record.commitment.replace(SEPARATOR, " "), record.estimatedMinutes.toString(),
            record.importance.orEmpty().replace(SEPARATOR, " "), record.completionStatus.name,
            record.reflection.orEmpty().replace(SEPARATOR, " "), record.createdAtMillis.toString(),
            record.completedAtMillis?.toString().orEmpty()
        ).joinToString(SEPARATOR)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(PREFIX + record.date, raw).apply()
    }

    private fun saveGoal(context: Context, key: String, goal: String) {
        val trimmed = goal.trim()
        if (trimmed.isBlank()) {
            clearGoal(context, key)
            return
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key, trimmed)
            .apply()
    }

    private fun clearGoal(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(key)
            .apply()
    }

    private fun updateTimeBlock(
        context: Context,
        date: LocalDate,
        id: String,
        transform: (PlannedTimeBlock) -> PlannedTimeBlock?
    ): PlannedTimeBlock? {
        val current = getTimeBlocks(context, date).firstOrNull { it.id == id } ?: return null
        val updated = transform(current) ?: return null
        return updated.takeIf { saveTimeBlock(context, it) }
    }
}

internal fun calendarWeek(date: LocalDate): CalendarWeek {
    val weekFields = WeekFields.ISO
    return CalendarWeek(
        weekBasedYear = date.get(weekFields.weekBasedYear()),
        weekOfYear = date.get(weekFields.weekOfWeekBasedYear())
    )
}

internal fun monthlyGoalPreferenceKey(yearMonth: YearMonth): String =
    "monthly_goal_$yearMonth"

internal fun weeklyGoalPreferenceKey(week: CalendarWeek): String =
    "weekly_goal_${week.weekBasedYear}-W${week.weekOfYear.toString().padStart(2, '0')}"

internal fun timeBlockPreferenceKey(date: LocalDate): String = "time_blocks_$date"

internal val timeBlockComparator = compareBy<PlannedTimeBlock>(
    { it.startMinute },
    { it.endMinute },
    { it.createdAtMillis },
    { it.id }
)

internal fun normalizeTimeBlock(block: PlannedTimeBlock): PlannedTimeBlock? {
    val id = block.id.trim().takeIf { it.isNotBlank() } ?: return null
    val title = sanitizePlanningText(block.title).takeIf { it.isNotBlank() } ?: return null
    if (block.startMinute !in 0..1439 || block.endMinute !in 1..1440) return null
    if (block.endMinute <= block.startMinute) return null
    return block.copy(
        id = id,
        title = title,
        focusProtectionEnabled = block.focusProtectionEnabled && block.accountabilityEnabled,
        commitmentDate = block.commitmentDate?.takeIf { it == block.date },
        actualStartAtMillis = block.actualStartAtMillis?.coerceAtLeast(0L),
        actualEndAtMillis = block.actualEndAtMillis?.coerceAtLeast(0L),
        skippedAtMillis = block.skippedAtMillis?.coerceAtLeast(0L),
        snoozedUntilMillis = block.snoozedUntilMillis?.coerceAtLeast(0L),
        lastInterventionAtMillis = block.lastInterventionAtMillis?.coerceAtLeast(0L),
        lastEndInterventionAtMillis = block.lastEndInterventionAtMillis?.coerceAtLeast(0L),
        linkedDeepWorkSessionId = block.linkedDeepWorkSessionId?.trim()?.takeIf { it.isNotBlank() },
        ownsDeepWorkSession = block.ownsDeepWorkSession && !block.linkedDeepWorkSessionId.isNullOrBlank(),
        createdAtMillis = block.createdAtMillis.coerceAtLeast(0L)
    )
}

internal fun normalizeBlockTemplate(template: BlockTemplate): BlockTemplate? {
    val id = template.id.trim().takeIf { it.isNotBlank() } ?: return null
    val title = sanitizePlanningText(template.title).takeIf { it.isNotBlank() } ?: return null
    if (template.defaultDurationMinutes !in 1..1440) return null
    return template.copy(
        id = id,
        title = title,
        focusProtectionEnabled = template.focusProtectionEnabled && template.accountabilityEnabled,
        createdAtMillis = template.createdAtMillis.coerceAtLeast(0L)
    )
}

internal fun encodeTimeBlocks(blocks: List<PlannedTimeBlock>): String = blocks
    .mapNotNull(::normalizeTimeBlock)
    .sortedWith(timeBlockComparator)
    .joinToString("\u001E") { block ->
        listOf(
            block.id,
            block.title,
            block.startMinute.toString(),
            block.endMinute.toString(),
            block.commitmentDate?.toString().orEmpty(),
            block.accountabilityEnabled.toString(),
            block.createdAtMillis.toString(),
            block.status.name,
            block.actualStartAtMillis?.toString().orEmpty(),
            block.actualEndAtMillis?.toString().orEmpty(),
            block.skippedAtMillis?.toString().orEmpty(),
            block.snoozedUntilMillis?.toString().orEmpty(),
            block.lastInterventionAtMillis?.toString().orEmpty(),
            block.focusProtectionEnabled.toString(),
            block.linkedDeepWorkSessionId.orEmpty(),
            block.ownsDeepWorkSession.toString(),
            block.lastEndInterventionAtMillis?.toString().orEmpty()
        ).joinToString("\u001F")
    }

internal fun decodeTimeBlocks(raw: String?, date: LocalDate): List<PlannedTimeBlock> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split("\u001E").mapNotNull { record ->
        val values = record.split("\u001F")
        normalizeTimeBlock(
            PlannedTimeBlock(
                id = values.getOrNull(0).orEmpty(),
                date = date,
                title = values.getOrNull(1).orEmpty(),
                startMinute = values.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null,
                endMinute = values.getOrNull(3)?.toIntOrNull() ?: return@mapNotNull null,
                commitmentDate = values.getOrNull(4)?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                accountabilityEnabled = values.getOrNull(5)?.toBooleanStrictOrNull() ?: false,
                createdAtMillis = values.getOrNull(6)?.toLongOrNull() ?: 0L,
                status = values.getOrNull(7)
                    ?.let { runCatching { TimeBlockStatus.valueOf(it) }.getOrNull() }
                    ?: TimeBlockStatus.Planned,
                actualStartAtMillis = values.getOrNull(8)?.toLongOrNull(),
                actualEndAtMillis = values.getOrNull(9)?.toLongOrNull(),
                skippedAtMillis = values.getOrNull(10)?.toLongOrNull(),
                snoozedUntilMillis = values.getOrNull(11)?.toLongOrNull(),
                lastInterventionAtMillis = values.getOrNull(12)?.toLongOrNull(),
                focusProtectionEnabled = values.getOrNull(13)?.toBooleanStrictOrNull() ?: false,
                linkedDeepWorkSessionId = values.getOrNull(14)?.takeIf { it.isNotBlank() },
                ownsDeepWorkSession = values.getOrNull(15)?.toBooleanStrictOrNull() ?: false,
                lastEndInterventionAtMillis = values.getOrNull(16)?.toLongOrNull()
            )
        )
    }.distinctBy { it.id }.sortedWith(timeBlockComparator)
}

internal fun encodeBlockTemplates(templates: List<BlockTemplate>): String = templates
    .mapNotNull(::normalizeBlockTemplate)
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    .joinToString("\u001E") { template ->
        listOf(
            template.id,
            template.title,
            template.defaultDurationMinutes.toString(),
            template.accountabilityEnabled.toString(),
            template.createdAtMillis.toString(),
            template.focusProtectionEnabled.toString()
        ).joinToString("\u001F")
    }

internal fun decodeBlockTemplates(raw: String?): List<BlockTemplate> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split("\u001E").mapNotNull { record ->
        val values = record.split("\u001F")
        normalizeBlockTemplate(
            BlockTemplate(
                id = values.getOrNull(0).orEmpty(),
                title = values.getOrNull(1).orEmpty(),
                defaultDurationMinutes = values.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null,
                accountabilityEnabled = values.getOrNull(3)?.toBooleanStrictOrNull() ?: false,
                createdAtMillis = values.getOrNull(4)?.toLongOrNull() ?: 0L,
                focusProtectionEnabled = values.getOrNull(5)?.toBooleanStrictOrNull() ?: false
            )
        )
    }.distinctBy { it.id }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
}

private fun sanitizePlanningText(value: String): String = value.trim()
    .replace("\u001E", " ")
    .replace("\u001F", " ")

internal const val DEFAULT_BLOCK_SNOOZE_MILLIS = 10 * 60 * 1_000L
internal const val BLOCK_INTERVENTION_STALE_AFTER_MILLIS = 30 * 60 * 1_000L

internal fun plannedTimeBlockStartMillis(
    block: PlannedTimeBlock,
    zoneId: ZoneId = ZoneId.systemDefault()
): Long = LocalDateTime.of(
    block.date,
    java.time.LocalTime.of(block.startMinute / 60, block.startMinute % 60)
).atZone(zoneId).toInstant().toEpochMilli()

internal fun plannedTimeBlockEndMillis(
    block: PlannedTimeBlock,
    zoneId: ZoneId = ZoneId.systemDefault()
): Long {
    val endDate = if (block.endMinute == 1440) block.date.plusDays(1) else block.date
    val endMinute = if (block.endMinute == 1440) 0 else block.endMinute
    return LocalDateTime.of(
        endDate,
        java.time.LocalTime.of(endMinute / 60, endMinute % 60)
    ).atZone(zoneId).toInstant().toEpochMilli()
}

internal fun resolvedTimeBlockStatus(
    block: PlannedTimeBlock,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault()
): TimeBlockStatus = if (
    block.status == TimeBlockStatus.Planned && nowMillis >= plannedTimeBlockEndMillis(block, zoneId)
) {
    TimeBlockStatus.Missed
} else {
    block.status
}

internal fun shouldDeliverTimeBlockIntervention(
    block: PlannedTimeBlock,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    staleAfterMillis: Long = BLOCK_INTERVENTION_STALE_AFTER_MILLIS
): Boolean {
    if (!block.accountabilityEnabled || block.status != TimeBlockStatus.Planned) return false
    val expectedAtMillis = block.snoozedUntilMillis ?: plannedTimeBlockStartMillis(block, zoneId)
    if (nowMillis < expectedAtMillis || nowMillis >= plannedTimeBlockEndMillis(block, zoneId)) return false
    if (nowMillis - expectedAtMillis > staleAfterMillis) return false
    if ((block.lastInterventionAtMillis ?: Long.MIN_VALUE) >= expectedAtMillis) return false
    return true
}

internal fun transitionTimeBlockToActive(
    block: PlannedTimeBlock,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    linkedDeepWorkSessionId: String? = null,
    ownsDeepWorkSession: Boolean = false
): PlannedTimeBlock? {
    if (resolvedTimeBlockStatus(block, nowMillis, zoneId) != TimeBlockStatus.Planned) return null
    return block.copy(
        status = TimeBlockStatus.Active,
        actualStartAtMillis = nowMillis,
        snoozedUntilMillis = null,
        linkedDeepWorkSessionId = linkedDeepWorkSessionId,
        ownsDeepWorkSession = ownsDeepWorkSession && linkedDeepWorkSessionId != null
    )
}

internal fun transitionTimeBlockToSnoozed(
    block: PlannedTimeBlock,
    nowMillis: Long,
    durationMillis: Long = DEFAULT_BLOCK_SNOOZE_MILLIS,
    zoneId: ZoneId = ZoneId.systemDefault()
): PlannedTimeBlock? {
    if (resolvedTimeBlockStatus(block, nowMillis, zoneId) != TimeBlockStatus.Planned) return null
    val snoozedUntil = nowMillis + durationMillis.coerceAtLeast(1L)
    if (snoozedUntil >= plannedTimeBlockEndMillis(block, zoneId)) return null
    return block.copy(snoozedUntilMillis = snoozedUntil)
}

internal fun transitionTimeBlockToSkipped(
    block: PlannedTimeBlock,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault()
): PlannedTimeBlock? {
    if (resolvedTimeBlockStatus(block, nowMillis, zoneId) != TimeBlockStatus.Planned) return null
    return block.copy(
        status = TimeBlockStatus.Skipped,
        skippedAtMillis = nowMillis,
        snoozedUntilMillis = null
    )
}

internal fun transitionTimeBlockToCompleted(
    block: PlannedTimeBlock,
    nowMillis: Long
): PlannedTimeBlock? {
    if (block.status != TimeBlockStatus.Active) return null
    return block.copy(status = TimeBlockStatus.Completed, actualEndAtMillis = nowMillis)
}
