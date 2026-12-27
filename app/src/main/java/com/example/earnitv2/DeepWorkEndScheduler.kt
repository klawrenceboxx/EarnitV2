package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Ends Deep Work at its goal time even when EarnIt is closed, so Do Not Disturb and the extra app
 * blocking never outlive the session.
 */
object DeepWorkEndScheduler {
    private const val REQUEST_CODE = 7_301
    /** The shortest window Android honours without the exact-alarm permission. */
    private const val WINDOW_MILLIS = 10 * 60_000L

    fun schedule(context: Context, session: DeepWorkSession) {
        val delay = deepWorkMillisUntilGoal(session, SystemClock.elapsedRealtime(), System.currentTimeMillis()) ?: return
        val manager = context.getSystemService(AlarmManager::class.java)
        // Elapsed time, not the clock: changing the date must not move the end of a session.
        val at = SystemClock.elapsedRealtime() + delay
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        if (exact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pendingIntent(context))
        } else {
            manager.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, WINDOW_MILLIS, pendingIntent(context))
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingIntent(context))
    }

    /** Finishes a session whose goal has passed, or makes sure one that is still running will end on time. */
    fun finishOrReschedule(context: Context) {
        if (!DeepWorkStore.finishIfGoalReached(context)) schedule(context, DeepWorkStore.load(context))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, REQUEST_CODE, Intent(context, DeepWorkEndReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class DeepWorkEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = DeepWorkEndScheduler.finishOrReschedule(context)
}

/** Null when nothing is running or the session has no goal. Zero when the goal has already passed. */
internal fun deepWorkMillisUntilGoal(session: DeepWorkSession, nowElapsed: Long, nowWall: Long): Long? {
    val goal = session.goalSeconds ?: return null
    if (session.phase != DeepWorkPhase.Active && session.phase != DeepWorkPhase.GoalComplete) return null
    return ((goal - session.elapsedSeconds(nowElapsed, nowWall)) * 1_000L).coerceAtLeast(0L)
}

/**
 * The elapsed-time clock restarts at zero on every boot. Bank what the wall clock says has passed and
 * count on from here, so the timer can't jump backwards later.
 */
internal fun deepWorkAfterReboot(session: DeepWorkSession, nowElapsed: Long, nowWall: Long): DeepWorkSession {
    if (session.phase != DeepWorkPhase.Active) return session
    val sinceStart = ((nowWall - session.startedWallClock) / 1_000L).coerceAtLeast(0L)
    return session.copy(
        baseElapsedSeconds = session.baseElapsedSeconds + sinceStart,
        startedElapsedRealtime = nowElapsed,
        startedWallClock = nowWall
    )
}
