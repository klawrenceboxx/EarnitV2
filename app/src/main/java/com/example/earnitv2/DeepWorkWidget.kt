package com.kaleel.earnitv2

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews

/** Home screen widget: one press starts 30 minutes. Shows the time left while a session or break runs. */
class DeepWorkWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private const val START_REQUEST_CODE = 7_320
        private const val LENGTH_REQUEST_CODE = 7_321

        /** Redraws every placed widget. Does nothing when there is none. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, DeepWorkWidget::class.java))
            if (ids == null || ids.isEmpty()) return
            manager.updateAppWidget(ids, views(context))
        }

        internal fun views(context: Context): RemoteViews {
            val nowElapsed = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val session = DeepWorkStore.load(context)
            val sessionLeft = deepWorkMillisUntilGoal(session, nowElapsed, nowWall)?.takeIf { it > 0L }
            val onBreak = DeepWorkBreaks.current(context)?.takeIf { it.phase(nowElapsed) == DeepWorkBreak.Phase.Running }
            val open = DeepWorkNotifications.openIntent(context)
            return RemoteViews(context.packageName, R.layout.deep_work_widget).apply {
                val timing = session.phase == DeepWorkPhase.Active || onBreak != null
                setViewVisibility(R.id.deep_work_widget_ready, if (timing) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.deep_work_widget_timing, if (timing) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.deep_work_widget_skip, if (onBreak != null) View.VISIBLE else View.GONE)
                when {
                    session.phase == DeepWorkPhase.Active && sessionLeft != null -> {
                        countDown(nowElapsed + sessionLeft)
                        setTextColor(R.id.deep_work_widget_clock, context.getColor(R.color.plan_widget_text))
                        setTextViewText(R.id.deep_work_widget_label, "Deep Work, until ${ClockTime.label(nowWall + sessionLeft)}")
                    }
                    session.phase == DeepWorkPhase.Active -> {
                        setChronometerCountDown(R.id.deep_work_widget_clock, false)
                        setChronometer(R.id.deep_work_widget_clock, nowElapsed - session.elapsedSeconds(nowElapsed, nowWall) * 1_000L, null, true)
                        setTextColor(R.id.deep_work_widget_clock, context.getColor(R.color.plan_widget_text))
                        setTextViewText(R.id.deep_work_widget_label, "Deep Work")
                    }
                    onBreak != null -> {
                        countDown(onBreak.endsElapsedRealtime)
                        setTextColor(R.id.deep_work_widget_clock, context.getColor(R.color.deep_work_widget_break))
                        setTextViewText(R.id.deep_work_widget_label, "Break")
                    }
                    else -> setChronometer(R.id.deep_work_widget_clock, nowElapsed, null, false)
                }
                // Without Deep Work in the plan, the button opens EarnIt, which explains why.
                val start = if (PremiumSessionPolicy.canStartDeepWork(FeatureAccessPolicy.current(context))) {
                    DeepWorkActionReceiver.startIntent(context, START_REQUEST_CODE)
                } else open
                setOnClickPendingIntent(R.id.deep_work_widget_start, start)
                setOnClickPendingIntent(R.id.deep_work_widget_skip, start)
                setOnClickPendingIntent(
                    R.id.deep_work_widget_length,
                    PendingIntent.getActivity(
                        context, LENGTH_REQUEST_CODE, MainActivity.deepWorkIntent(context, chooseLength = true),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                setOnClickPendingIntent(R.id.deep_work_widget_timing, open)
            }
        }

        private fun RemoteViews.countDown(endsElapsed: Long) {
            setChronometerCountDown(R.id.deep_work_widget_clock, true)
            setChronometer(R.id.deep_work_widget_clock, endsElapsed, null, true)
        }
    }
}
