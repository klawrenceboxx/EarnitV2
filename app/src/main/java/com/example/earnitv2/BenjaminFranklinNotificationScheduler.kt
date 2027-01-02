package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object BenjaminFranklinNotificationScheduler {

    fun rescheduleAll(context: Context) {
        val prefs = BenjaminFranklinStore.getReminderPreferences(context)
        if (prefs.morningEnabled) scheduleMorning(context, prefs) else cancelMorning(context)
        if (prefs.eveningEnabled) scheduleEvening(context, prefs) else cancelEvening(context)
        rescheduleTimeBlockEnds(context)
        PlanTomorrowReminder.reschedule(context)
        DeepWorkStartPrompt.reschedule(context)
    }

    fun scheduleMorning(context: Context, prefs: BfReminderPreferences) {
        schedule(context, BenjaminFranklinReceiver.ACTION_MORNING_REMINDER, 100, prefs.morningHour, prefs.morningMinute)
    }

    fun scheduleEvening(context: Context, prefs: BfReminderPreferences) {
        // Rules lock at this time, so the question should arrive close to it.
        val manager = alarmManager(context)
        val triggerMillis = nextEveningCheckIn(BenjaminFranklinStore.today(context), prefs, LocalDateTime.now())
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pendingIntent = pendingIntent(context, BenjaminFranklinReceiver.ACTION_EVENING_REMINDER, 101)
        if (canSchedulePreciseInterventions(context)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        } else {
            // setAndAllowWhileIdle can be up to an hour late; this is the shortest window Android allows.
            manager.setWindow(AlarmManager.RTC_WAKEUP, triggerMillis, EVENING_WINDOW_MILLIS, pendingIntent)
        }
    }

    fun snoozeMorning(context: Context) {
        val triggerMillis = System.currentTimeMillis() + AlarmManager.INTERVAL_HOUR
        alarmManager(context).setWindow(
            AlarmManager.RTC_WAKEUP,
            triggerMillis,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pendingIntent(context, BenjaminFranklinReceiver.ACTION_MORNING_REMINDER, 100)
        )
    }

    fun cancelMorning(context: Context) {
        alarmManager(context).cancel(pendingIntent(context, BenjaminFranklinReceiver.ACTION_MORNING_REMINDER, 100))
    }

    fun cancelEvening(context: Context) {
        alarmManager(context).cancel(pendingIntent(context, BenjaminFranklinReceiver.ACTION_EVENING_REMINDER, 101))
    }

    fun scheduleTimeBlock(context: Context, block: PlannedTimeBlock) {
        val pendingIntent = timeBlockPendingIntent(context, block)
        alarmManager(context).cancel(pendingIntent)
        val triggerMillis = accountabilityAlarmTriggerMillis(block, System.currentTimeMillis())
        if (triggerMillis == null) {
            if (!block.accountabilityEnabled || block.status != TimeBlockStatus.Planned ||
                resolvedTimeBlockStatus(block) == TimeBlockStatus.Missed
            ) {
                BenjaminFranklinReceiver.cancelTimeBlockNotification(context, block.id)
            }
            return
        }
        val manager = alarmManager(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }
    }

    fun cancelTimeBlock(context: Context, block: PlannedTimeBlock) {
        alarmManager(context).cancel(timeBlockPendingIntent(context, block))
        cancelTimeBlockEnd(context, block)
        BenjaminFranklinReceiver.cancelTimeBlockNotification(context, block.id)
    }

    fun scheduleTimeBlockEnd(context: Context, block: PlannedTimeBlock) {
        val pendingIntent = timeBlockEndPendingIntent(context, block)
        alarmManager(context).cancel(pendingIntent)
        val triggerMillis = timeBlockEndAlarmTriggerMillis(block, System.currentTimeMillis()) ?: return
        val manager = alarmManager(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        }
    }

    fun cancelTimeBlockEnd(context: Context, block: PlannedTimeBlock) {
        alarmManager(context).cancel(timeBlockEndPendingIntent(context, block))
        BenjaminFranklinReceiver.cancelTimeBlockEndNotification(context, block.id)
    }

    /** Time blocks can no longer be planned; only one that was already running still gets its end check-in. */
    fun rescheduleTimeBlockEnds(context: Context) {
        BenjaminFranklinStore.activeTimeBlocksFrom(context, LocalDate.now())
            .forEach { scheduleTimeBlockEnd(context, it) }
    }

    fun canSchedulePreciseInterventions(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(context).canScheduleExactAlarms()
    }

    private fun schedule(context: Context, action: String, requestCode: Int, hour: Int, minute: Int) {
        alarmManager(context).setWindow(
            AlarmManager.RTC_WAKEUP,
            nextTriggerMillis(hour, minute),
            AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            pendingIntent(context, action, requestCode)
        )
    }

    private fun nextTriggerMillis(hour: Int, minute: Int): Long {
        val now = LocalDateTime.now()
        var trigger = LocalDateTime.of(LocalDate.now(), LocalTime.of(hour, minute))
        if (!trigger.isAfter(now)) trigger = trigger.plusDays(1)
        return trigger.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun pendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, BenjaminFranklinReceiver::class.java).apply { this.action = action },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun timeBlockPendingIntent(context: Context, block: PlannedTimeBlock): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            TIME_BLOCK_REQUEST_CODE,
            Intent(context, BenjaminFranklinReceiver::class.java).apply {
                action = BenjaminFranklinReceiver.ACTION_TIME_BLOCK_DUE
                data = Uri.parse("earnit://bf/time-block/${Uri.encode(block.id)}")
                putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_ID, block.id)
                putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_DATE, block.date.toString())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun timeBlockEndPendingIntent(context: Context, block: PlannedTimeBlock): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            TIME_BLOCK_END_REQUEST_CODE,
            Intent(context, BenjaminFranklinReceiver::class.java).apply {
                action = BenjaminFranklinReceiver.ACTION_TIME_BLOCK_END_DUE
                data = Uri.parse("earnit://bf/time-block/${Uri.encode(block.id)}/end")
                putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_ID, block.id)
                putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_DATE, block.date.toString())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun alarmManager(context: Context): AlarmManager =
        context.getSystemService(AlarmManager::class.java)

    private const val EVENING_WINDOW_MILLIS = 10 * 60_000L
    private const val TIME_BLOCK_REQUEST_CODE = 200
    private const val TIME_BLOCK_END_REQUEST_CODE = 201
}

internal fun accountabilityAlarmTriggerMillis(
    block: PlannedTimeBlock,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    staleAfterMillis: Long = BLOCK_INTERVENTION_STALE_AFTER_MILLIS
): Long? {
    if (!block.accountabilityEnabled || block.status != TimeBlockStatus.Planned) return null
    val plannedEndMillis = plannedTimeBlockEndMillis(block, zoneId)
    if (nowMillis >= plannedEndMillis) return null
    val requestedTrigger = block.snoozedUntilMillis ?: plannedTimeBlockStartMillis(block, zoneId)
    if ((block.lastInterventionAtMillis ?: Long.MIN_VALUE) >= requestedTrigger) return null
    if (requestedTrigger > nowMillis) return requestedTrigger
    if (nowMillis - requestedTrigger > staleAfterMillis) return null
    return nowMillis + 1_000L
}

internal fun timeBlockEndAlarmTriggerMillis(
    block: PlannedTimeBlock,
    nowMillis: Long,
    zoneId: ZoneId = ZoneId.systemDefault()
): Long? {
    if (block.status != TimeBlockStatus.Active || block.lastEndInterventionAtMillis != null) return null
    return plannedTimeBlockEndMillis(block, zoneId).coerceAtLeast(nowMillis + 1_000L)
}
