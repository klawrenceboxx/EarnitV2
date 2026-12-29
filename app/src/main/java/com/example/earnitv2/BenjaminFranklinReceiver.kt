package com.kaleel.earnitv2

import android.Manifest
import android.app.ActivityOptions
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import java.time.LocalDate

class BenjaminFranklinReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_MORNING_REMINDER -> showMorningReminder(context)
            ACTION_EVENING_REMINDER -> showEveningReminder(context)
            ACTION_CHECK_IN_DONE -> answerCheckIn(context, intent, completed = true)
            ACTION_CHECK_IN_MISSED -> answerCheckIn(context, intent, completed = false)
            ACTION_SNOOZE_MORNING -> BenjaminFranklinNotificationScheduler.snoozeMorning(context)
            ACTION_TIME_BLOCK_DUE -> showTimeBlockIntervention(context, intent)
            ACTION_START_TIME_BLOCK -> startTimeBlock(context, intent)
            ACTION_TIME_BLOCK_END_DUE -> showTimeBlockEndIntervention(context, intent)
            ACTION_FINISH_TIME_BLOCK -> finishTimeBlock(context, intent)
        }
    }

    private fun showTimeBlockIntervention(context: Context, intent: Intent) {
        val block = blockFromIntent(context, intent) ?: return
        val nowMillis = System.currentTimeMillis()
        if (!shouldDeliverTimeBlockIntervention(block, nowMillis) || !notificationsEnabled(context)) {
            if (resolvedTimeBlockStatus(block, nowMillis) != TimeBlockStatus.Planned) {
                cancelTimeBlockNotification(context, block.id)
            }
            return
        }
        val delivered = BenjaminFranklinStore.recordTimeBlockIntervention(
            context,
            block.date,
            block.id,
            nowMillis
        ) ?: return
        val contentIntent = interventionActivityPendingIntent(context, delivered, showNotNowOptions = false)
        val notNowIntent = interventionActivityPendingIntent(context, delivered, showNotNowOptions = true)
        val startIntent = interventionActivityPendingIntent(
            context,
            delivered,
            showNotNowOptions = false,
            startImmediately = true
        )
        val remainingMillis = (plannedTimeBlockEndMillis(delivered) - nowMillis).coerceAtLeast(1_000L)
        val timeRange = "${planningTimeLabel(delivered.startMinute)}–${planningTimeLabel(delivered.endMinute)}"
        val notification = NotificationCompat.Builder(context, ACCOUNTABILITY_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${delivered.title} starts now")
            .setContentText("$timeRange · Are you doing what you planned?")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "$timeRange\nAre you doing what you planned?"
            ))
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(remainingMillis)
            .addAction(0, "Start", startIntent)
            .addAction(0, "Not now", notNowIntent)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(timeBlockNotificationId(delivered.id), notification)
    }

    private fun startTimeBlock(context: Context, intent: Intent) {
        val block = blockFromIntent(context, intent) ?: return
        PlannedBlockFocusCoordinator.start(context, block.date, block.id)
    }

    private fun showTimeBlockEndIntervention(context: Context, intent: Intent) {
        val block = blockFromIntent(context, intent) ?: return
        if (block.status != TimeBlockStatus.Active || !notificationsEnabled(context)) {
            if (block.status != TimeBlockStatus.Active) cancelTimeBlockEndNotification(context, block.id)
            return
        }
        val delivered = BenjaminFranklinStore.recordTimeBlockEndIntervention(
            context,
            block.date,
            block.id,
            System.currentTimeMillis()
        ) ?: return
        val finishIntent = blockActionPendingIntent(
            context,
            delivered,
            ACTION_FINISH_TIME_BLOCK,
            "finish"
        )
        val notification = NotificationCompat.Builder(context, ACCOUNTABILITY_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${delivered.title}: planned time is up")
            .setContentText("Finish the block when you're ready, or keep focusing.")
            .setContentIntent(openAppIntent(context, requestCode = 3))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Finish block", finishIntent)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(timeBlockEndNotificationId(delivered.id), notification)
    }

    private fun finishTimeBlock(context: Context, intent: Intent) {
        val block = blockFromIntent(context, intent) ?: return
        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)
    }

    private fun showMorningReminder(context: Context) {
        // Reschedule first: returning early on days with a commitment used to end the reminder for good.
        val preferences = BenjaminFranklinStore.getReminderPreferences(context)
        if (preferences.morningEnabled) BenjaminFranklinNotificationScheduler.scheduleMorning(context, preferences)
        if (BenjaminFranklinStore.today(context) != null) return
        val openIntent = openAppIntent(context, requestCode = 0)
        val snoozeIntent = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, BenjaminFranklinReceiver::class.java).apply { action = ACTION_SNOOZE_MORNING },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        notify(
            context,
            id = MORNING_NOTIFICATION_ID,
            title = "Benjamin Franklin Mode",
            body = "What good shall you accomplish today?",
            contentIntent = openIntent,
            action = Pair("Snooze 1h", snoozeIntent)
        )
    }

    private fun showEveningReminder(context: Context) {
        val preferences = BenjaminFranklinStore.getReminderPreferences(context)
        if (preferences.eveningEnabled) {
            BenjaminFranklinNotificationScheduler.scheduleEvening(context, preferences) // tomorrow
        }
        val commitment = BenjaminFranklinStore.checkInDue(context) ?: return
        val openIntent = PendingIntent.getActivity(
            context, 2,
            EveningCheckInActivity.intent(context, commitment.date),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = "\"${commitment.commitment}\""
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Did you do what you said you would?")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .addAction(0, "Yes, I did it", checkInAnswerIntent(context, commitment.date, completed = true))
            .addAction(0, "Not today", checkInAnswerIntent(context, commitment.date, completed = false))
            .build()
        context.getSystemService(NotificationManager::class.java).notify(EVENING_NOTIFICATION_ID, notification)
    }

    private fun checkInAnswerIntent(context: Context, date: LocalDate, completed: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            context, if (completed) 4 else 5,
            Intent(context, BenjaminFranklinReceiver::class.java).apply {
                action = if (completed) ACTION_CHECK_IN_DONE else ACTION_CHECK_IN_MISSED
                putExtra(EXTRA_CHECK_IN_DATE, date.toString())
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun answerCheckIn(context: Context, intent: Intent, completed: Boolean) {
        val date = checkInDate(intent) ?: return
        BenjaminFranklinStore.review(context, date, completed, reflection = null)
        PlanTomorrowReminder.prompt(context) // the second evening step
    }

    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            context, requestCode,
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun blockFromIntent(context: Context, intent: Intent): PlannedTimeBlock? {
        val id = intent.getStringExtra(EXTRA_BLOCK_ID)?.takeIf { it.isNotBlank() } ?: return null
        val date = intent.getStringExtra(EXTRA_BLOCK_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: return null
        return BenjaminFranklinStore.getTimeBlocks(context, date).firstOrNull { it.id == id }
    }

    private fun blockActionPendingIntent(
        context: Context,
        block: PlannedTimeBlock,
        action: String,
        suffix: String
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        TIME_BLOCK_ACTION_REQUEST_CODE,
        Intent(context, BenjaminFranklinReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("earnit://bf/time-block/${Uri.encode(block.id)}/$suffix")
            putExtra(EXTRA_BLOCK_ID, block.id)
            putExtra(EXTRA_BLOCK_DATE, block.date.toString())
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    @Suppress("DEPRECATION")
    private fun interventionActivityPendingIntent(
        context: Context,
        block: PlannedTimeBlock,
        showNotNowOptions: Boolean,
        startImmediately: Boolean = false
    ): PendingIntent {
        val intent = TimeBlockInterventionActivity.intent(
            context,
            block,
            showNotNowOptions,
            startImmediately
        ).apply {
            data = Uri.parse(
                "earnit://bf/time-block/${Uri.encode(block.id)}/${when {
                    startImmediately -> "start"
                    showNotNowOptions -> "not-now"
                    else -> "open"
                }}"
            )
        }
        val options = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                pendingIntentCreatorBackgroundActivityStartMode =
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
        }
        return PendingIntent.getActivity(
            context,
            TIME_BLOCK_ACTIVITY_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            options.toBundle()
        )
    }

    private fun notificationsEnabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            manager.getNotificationChannel(ACCOUNTABILITY_CHANNEL_ID)?.importance !=
            NotificationManager.IMPORTANCE_NONE
    }

    private fun notify(
        context: Context,
        id: Int,
        title: String,
        body: String,
        contentIntent: PendingIntent,
        action: Pair<String, PendingIntent>? = null
    ) {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
        action?.let { (label, pi) -> builder.addAction(0, label, pi) }
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }

    companion object {
        const val CHANNEL_ID = "bf_reminders"
        const val ACCOUNTABILITY_CHANNEL_ID = "bf_accountability"
        const val ACTION_MORNING_REMINDER = "com.kaleel.earnitv2.BF_MORNING_REMINDER"
        const val ACTION_EVENING_REMINDER = "com.kaleel.earnitv2.BF_EVENING_REMINDER"
        const val ACTION_CHECK_IN_DONE = "com.kaleel.earnitv2.BF_CHECK_IN_DONE"
        const val ACTION_CHECK_IN_MISSED = "com.kaleel.earnitv2.BF_CHECK_IN_MISSED"
        const val EXTRA_CHECK_IN_DATE = "com.kaleel.earnitv2.extra.BF_CHECK_IN_DATE"
        const val ACTION_SNOOZE_MORNING = "com.kaleel.earnitv2.BF_SNOOZE_MORNING"
        const val ACTION_TIME_BLOCK_DUE = "com.kaleel.earnitv2.BF_TIME_BLOCK_DUE"
        const val ACTION_START_TIME_BLOCK = "com.kaleel.earnitv2.BF_START_TIME_BLOCK"
        const val ACTION_TIME_BLOCK_END_DUE = "com.kaleel.earnitv2.BF_TIME_BLOCK_END_DUE"
        const val ACTION_FINISH_TIME_BLOCK = "com.kaleel.earnitv2.BF_FINISH_TIME_BLOCK"
        const val EXTRA_BLOCK_ID = "com.kaleel.earnitv2.extra.BF_BLOCK_ID"
        const val EXTRA_BLOCK_DATE = "com.kaleel.earnitv2.extra.BF_BLOCK_DATE"
        const val MORNING_NOTIFICATION_ID = 4200
        const val EVENING_NOTIFICATION_ID = 4201
        private const val TIME_BLOCK_NOTIFICATION_BASE = 5_000
        private const val TIME_BLOCK_END_NOTIFICATION_BASE = 6_000
        private const val TIME_BLOCK_ACTION_REQUEST_CODE = 300
        private const val TIME_BLOCK_ACTIVITY_REQUEST_CODE = 301

        fun checkInDate(intent: Intent): LocalDate? = intent.getStringExtra(EXTRA_CHECK_IN_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

        fun cancelEveningNotification(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(EVENING_NOTIFICATION_ID)
        }

        fun timeBlockNotificationId(blockId: String): Int =
            (TIME_BLOCK_NOTIFICATION_BASE * 31) xor blockId.hashCode()

        fun timeBlockEndNotificationId(blockId: String): Int =
            (TIME_BLOCK_END_NOTIFICATION_BASE * 31) xor blockId.hashCode()

        fun cancelTimeBlockNotification(context: Context, blockId: String) {
            context.getSystemService(NotificationManager::class.java)
                .cancel(timeBlockNotificationId(blockId))
        }

        fun cancelTimeBlockEndNotification(context: Context, blockId: String) {
            context.getSystemService(NotificationManager::class.java)
                .cancel(timeBlockEndNotificationId(blockId))
        }
    }
}
