package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.time.LocalDateTime
import java.time.ZoneId

/** Alarms and buttons that act on Deep Work without opening EarnIt. */
class DeepWorkActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PLANNED_START -> DeepWorkStartPrompt.deliver(context)
            ACTION_BREAK_OVER -> DeepWorkBreaks.onTimeUp(context)
            ACTION_DONE -> DeepWorkBreaks.clear(context)
            ACTION_START -> start(
                context,
                deepWorkGoalSeconds(
                    intent.getLongExtra(EXTRA_GOAL_SECONDS, DeepWorkBreak.NEXT_BLOCK_SECONDS),
                    intent.getLongExtra(EXTRA_ENDS_AT, 0L),
                    System.currentTimeMillis()
                )
            )
        }
    }

    private fun start(context: Context, goalSeconds: Long) {
        DeepWorkStore.finishIfGoalReached(context)
        DeepWorkBreaks.clear(context)
        // A running session is never restarted. One left in its 3-second countdown never began.
        if (DeepWorkStore.load(context).phase == DeepWorkPhase.Active) return
        if (!PremiumSessionPolicy.canStartDeepWork(FeatureAccessPolicy.current(context))) return
        DeepWorkStore.activate(context, DeepWorkStore.begin(context, goalSeconds))
        ProductAnalytics.capture("deep_work_started", mapOf("has_goal" to true))
    }

    companion object {
        const val ACTION_PLANNED_START = "com.kaleel.earnitv2.action.DEEP_WORK_PLANNED_START"
        const val ACTION_BREAK_OVER = "com.kaleel.earnitv2.action.DEEP_WORK_BREAK_OVER"
        const val ACTION_DONE = "com.kaleel.earnitv2.action.DEEP_WORK_DONE"
        const val ACTION_START = "com.kaleel.earnitv2.action.DEEP_WORK_START"
        private const val EXTRA_GOAL_SECONDS = "goal_seconds"
        private const val EXTRA_ENDS_AT = "ends_at"

        fun pendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
            pendingIntent(context, requestCode, Intent(context, DeepWorkActionReceiver::class.java).setAction(action))

        /** Runs for [goalSeconds], or until [endsAtMillis] when that is given. */
        fun startIntent(
            context: Context,
            requestCode: Int,
            goalSeconds: Long = DeepWorkBreak.NEXT_BLOCK_SECONDS,
            endsAtMillis: Long = 0L
        ): PendingIntent = pendingIntent(
            context, requestCode,
            Intent(context, DeepWorkActionReceiver::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_GOAL_SECONDS, goalSeconds)
                .putExtra(EXTRA_ENDS_AT, endsAtMillis)
        )

        private fun pendingIntent(context: Context, requestCode: Int, intent: Intent): PendingIntent =
            PendingIntent.getBroadcast(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/** A planned block runs to its planned end. Pressed with less than five minutes of it left, it is a normal session. */
internal fun deepWorkGoalSeconds(goalSeconds: Long, endsAtMillis: Long, nowMillis: Long): Long {
    val left = (endsAtMillis - nowMillis + 999) / 1_000L // rounded up, or "until 11:00" reads 10:59
    return if (left >= 5 * 60L) left else goalSeconds
}

/** Asks to start Deep Work when a planned block begins. It never starts by itself. */
object DeepWorkStartPrompt {
    private const val REQUEST_CODE = 7_303
    private const val WINDOW_MILLIS = 10 * 60_000L

    /** One alarm, for the next planned start. Call after anything that changes a plan or the clock. */
    fun reschedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val alarm = DeepWorkActionReceiver.pendingIntent(context, DeepWorkActionReceiver.ACTION_PLANNED_START, REQUEST_CODE)
        val next = PlannedDeepWork.nextStart(LocalDateTime.now()) { PlanTomorrowStore.plan(context, it) }
        if (next == null) {
            manager.cancel(alarm)
            return
        }
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (BenjaminFranklinNotificationScheduler.canSchedulePreciseInterventions(context)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } else {
            manager.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MILLIS, alarm)
        }
    }

    fun deliver(context: Context) {
        reschedule(context)
        val now = LocalDateTime.now()
        val end = PlannedDeepWork.currentEnd(now, PlanTomorrowStore.plan(context, now.toLocalDate())) ?: return
        DeepWorkStore.finishIfGoalReached(context)
        if (DeepWorkStore.load(context).phase == DeepWorkPhase.Active) return
        // A running break asks by itself when it ends.
        if (DeepWorkBreaks.current(context)?.phase(SystemClock.elapsedRealtime()) == DeepWorkBreak.Phase.Running) return
        if (!PremiumSessionPolicy.canStartDeepWork(FeatureAccessPolicy.current(context))) return
        DeepWorkBreaks.clear(context)
        DeepWorkNotifications.askToStart(context, end)
    }
}
