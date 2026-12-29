package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The one alarm behind Plan My Tomorrow: a heads-up, the deadline, and the nudges after it. */
object PlanTomorrowReminder {
    private const val REQUEST_CODE = 102
    private const val OPEN_REQUEST_CODE = 6
    private const val NOTIFICATION_ID = 4202
    private const val WINDOW_MILLIS = 10 * 60_000L

    /** Set by the accessibility service, so an app already on screen locks at the deadline. */
    @Volatile var onPlanOverdue: (() -> Unit)? = null

    fun reschedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val pendingIntent = alarmIntent(context)
        val settings = PlanTomorrowStore.settings(context)
        val next = PlanTomorrow.nextReminder(settings, LocalDateTime.now()) { PlanTomorrowStore.isPlanned(context, it) }
        if (next == null) {
            manager.cancel(pendingIntent)
            if (!settings.enabled) cancelNotification(context)
            return
        }
        val triggerMillis = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (BenjaminFranklinNotificationScheduler.canSchedulePreciseInterventions(context)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pendingIntent)
        } else {
            manager.setWindow(AlarmManager.RTC_WAKEUP, triggerMillis, WINDOW_MILLIS, pendingIntent)
        }
    }

    fun deliver(context: Context) {
        reschedule(context)
        prompt(context)
        if (PlanTomorrowStore.lockingPlan(context) != null) onPlanOverdue?.invoke()
    }

    /** Asks for the plan with a notification, if it is still needed. */
    fun prompt(context: Context) {
        val settings = PlanTomorrowStore.settings(context)
        if (!settings.enabled) return
        val now = LocalDateTime.now()
        val overdue = PlanTomorrowStore.overdue(context, now)
        val target = PlanTomorrow.planningDay(overdue, now)
        if (PlanTomorrowStore.isPlanned(context, target)) return
        val day = planDayName(target)
        val due = planningTimeLabel(settings.dueMinute)
        val text = when {
            overdue == null -> "Due by $due."
            settings.ifMissed == PlanMissedAction.BlockEverything -> "It was due at $due. Everything opens again once it's planned."
            settings.ifMissed == PlanMissedAction.LockRules -> "It was due at $due. Your unlock apps stay locked until it's planned."
            else -> "It was due at $due."
        }
        val openIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE, PlanTomorrowActivity.planIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, BenjaminFranklinReceiver.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Plan $day")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    fun cancelNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_CODE, Intent(context, PlanTomorrowReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class PlanTomorrowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PlanTomorrowReminder.deliver(context)
}

internal fun planDayName(date: java.time.LocalDate): String =
    date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
