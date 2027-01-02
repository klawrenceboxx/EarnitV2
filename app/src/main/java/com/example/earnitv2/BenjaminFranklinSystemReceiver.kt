package com.kaleel.earnitv2

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BenjaminFranklinSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action in SUPPORTED_ACTIONS) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) DeepWorkStore.onReboot(context)
            DeepWorkEndScheduler.finishOrReschedule(context)
            DeepWorkNotifications.showRunning(context, DeepWorkStore.load(context))
            BenjaminFranklinNotificationScheduler.rescheduleAll(context)
            PlanWidget.refresh(context)
            DeepWorkWidget.refresh(context)
        }
    }

    private companion object {
        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
