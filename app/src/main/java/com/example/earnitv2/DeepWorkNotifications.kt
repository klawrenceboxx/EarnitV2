package com.kaleel.earnitv2

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import java.time.LocalDateTime
import java.time.ZoneId

/** Two notifications: a question that chimes (start now, break, go again) and a silent one while a session runs. */
object DeepWorkNotifications {
    private const val QUESTION_CHANNEL = "deep_work_chime"
    private const val RUNNING_CHANNEL = "deep_work_running"
    private const val QUESTION_ID = 4301
    private const val RUNNING_ID = 4302
    private const val OPEN_REQUEST_CODE = 7_310
    private const val START_REQUEST_CODE = 7_311
    private const val DONE_REQUEST_CODE = 7_312

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(QUESTION_CHANNEL, "Deep Work", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks to start planned Deep Work, and chimes when a session or break ends."
                // By name, not by number: resource numbers change between builds and channels keep the old one.
                setSound(
                    Uri.parse("android.resource://${context.packageName}/raw/deep_work_chime"),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                enableVibration(true)
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(RUNNING_CHANNEL, "Deep Work timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows the time left while Deep Work is on."
            }
        )
    }

    /** [end] is when the planned block ends; the question goes away by itself then. */
    fun askToStart(context: Context, end: LocalDateTime) {
        val endMillis = end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val start = DeepWorkActionReceiver.startIntent(context, START_REQUEST_CODE, endsAtMillis = endMillis)
        notifyQuestion(
            context,
            question(context, "Start Deep Work now?", "You planned it until ${ClockTime.label(endMillis)}.")
                .setTimeoutAfter((endMillis - System.currentTimeMillis()).coerceAtLeast(1_000L))
                .addAction(0, "Start", start)
                .addAction(0, "Not now", doneIntent(context))
        )
    }

    fun showBreak(context: Context) {
        val current = DeepWorkBreaks.current(context) ?: return
        val left = current.endsElapsedRealtime - SystemClock.elapsedRealtime()
        notifyQuestion(
            context,
            question(context, "Deep Work done. Take 5 minutes", "Your break has started. Want to keep going?")
                .setWhen(System.currentTimeMillis() + left)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .addAction(0, "Skip break, start 30 min", startNextIntent(context))
                .addAction(0, "Done", doneIntent(context))
        )
    }

    fun showBreakOver(context: Context) = notifyQuestion(
        context,
        question(context, "Break's over", "Start another 30 minutes?")
            .setTimeoutAfter(DeepWorkBreak.QUESTION_MILLIS)
            .addAction(0, "Start 30 min", startNextIntent(context))
            .addAction(0, "Done", doneIntent(context))
    )

    /** Shown while a session runs, so one started without opening EarnIt is visible. */
    fun showRunning(context: Context, session: DeepWorkSession) {
        cancelQuestion(context)
        val left = deepWorkMillisUntilGoal(session, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        if (left == null || left == 0L) return
        val endMillis = System.currentTimeMillis() + left
        manager(context).notify(
            RUNNING_ID,
            NotificationCompat.Builder(context, RUNNING_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_earnit)
                .setContentTitle("Deep Work")
                .setContentText("Until ${ClockTime.label(endMillis)}")
                .setWhen(endMillis)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOngoing(true)
                .setTimeoutAfter(left + 60_000L)
                .setContentIntent(openIntent(context))
                .build()
        )
    }

    fun cancelQuestion(context: Context) = manager(context).cancel(QUESTION_ID)

    fun cancelRunning(context: Context) = manager(context).cancel(RUNNING_ID)

    private fun question(context: Context, title: String, text: String) =
        NotificationCompat.Builder(context, QUESTION_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_earnit)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(context))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

    /** Taken down first, so a question that replaces another one still chimes. */
    private fun notifyQuestion(context: Context, builder: NotificationCompat.Builder) {
        cancelQuestion(context)
        manager(context).notify(QUESTION_ID, builder.build())
    }

    private fun startNextIntent(context: Context) =
        DeepWorkActionReceiver.startIntent(context, START_REQUEST_CODE, goalSeconds = DeepWorkBreak.NEXT_BLOCK_SECONDS)

    private fun doneIntent(context: Context) =
        DeepWorkActionReceiver.pendingIntent(context, DeepWorkActionReceiver.ACTION_DONE, DONE_REQUEST_CODE)

    internal fun openIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, OPEN_REQUEST_CODE, MainActivity.deepWorkIntent(context),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
