package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What the widget says, without any Android in it. */
data class PlanWidgetState(
    val title: String,
    val now: String,
    val segments: List<PlanSegment>,
    /** The segment that is running, or the next one. */
    val currentIndex: Int,
    /** Set once tonight's planning is close and tomorrow is still empty. */
    val nudge: String?
) {
    companion object {
        fun build(
            now: LocalDateTime,
            settings: PlanTomorrowSettings,
            planFor: (LocalDate) -> DayPlan
        ): PlanWidgetState {
            val today = now.toLocalDate()
            val minute = now.hour * 60 + now.minute
            val segments = PlanTomorrow.segments(planFor(today))
            val index = segments.indexOfFirst { minute < it.end * PlanTomorrow.HALF_HOUR }
            val current = segments.getOrNull(index)
            val label = when {
                segments.isEmpty() -> "No plan for today"
                current == null -> "Your plan is over for today"
                minute >= current.start * PlanTomorrow.HALF_HOUR ->
                    "${current.activity} until ${planningTimeLabel(current.end * PlanTomorrow.HALF_HOUR)}"
                else -> "Next: ${current.activity} at ${planningTimeLabel(current.start * PlanTomorrow.HALF_HOUR)}"
            }
            val tomorrow = today.plusDays(1)
            val nudge = if (settings.enabled && minute >= settings.dueMinute - NUDGE_BEFORE_MINUTES && planFor(tomorrow).isEmpty()) {
                "${planDayName(tomorrow)} isn't planned"
            } else null
            return PlanWidgetState(planDayName(today), label, segments, index, nudge)
        }

        /** When the widget will next say something different: a segment starts or ends, the nudge, or midnight. */
        fun nextChange(now: LocalDateTime, settings: PlanTomorrowSettings, plan: DayPlan): LocalDateTime {
            val midnight = now.toLocalDate().atStartOfDay()
            val minutes = PlanTomorrow.segments(plan).flatMap { listOf(it.start, it.end) }.map { it * PlanTomorrow.HALF_HOUR } +
                (settings.dueMinute - NUDGE_BEFORE_MINUTES) + 24 * 60
            return minutes.map { midnight.plusMinutes(it.toLong()) }.filter { it.isAfter(now) }.min()
        }

        private const val NUDGE_BEFORE_MINUTES = 120
    }
}

/** Home screen widget: the whole day, with the half hours running now marked. */
class PlanWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TICK) refresh(context)
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(tick(context))
    }

    companion object {
        private const val ACTION_TICK = "com.kaleel.earnitv2.action.PLAN_WIDGET_TICK"
        private const val REQUEST_TICK = 103
        private const val REQUEST_DAY = 104
        private const val REQUEST_PLAN = 105
        private const val TICK_WINDOW_MILLIS = 10 * 60_000L

        fun state(context: Context, now: LocalDateTime = LocalDateTime.now()): PlanWidgetState =
            PlanWidgetState.build(now, PlanTomorrowStore.settings(context)) { PlanTomorrowStore.plan(context, it) }

        /** Redraws every placed widget. Does nothing when there is none. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, PlanWidget::class.java))
            if (ids == null || ids.isEmpty()) return
            val state = state(context)
            ids.forEach { id ->
                manager.updateAppWidget(id, views(context, id, state))
                manager.notifyAppWidgetViewDataChanged(id, R.id.plan_widget_list)
            }
            scheduleTick(context)
        }

        internal fun views(context: Context, id: Int, state: PlanWidgetState): RemoteViews =
            RemoteViews(context.packageName, R.layout.plan_widget).apply {
                setTextViewText(R.id.plan_widget_day, state.title)
                setTextViewText(R.id.plan_widget_now, state.now)
                setViewVisibility(R.id.plan_widget_nudge, if (state.nudge != null) View.VISIBLE else View.GONE)
                setTextViewText(R.id.plan_widget_nudge, state.nudge?.let { "$it. Plan it now" }.orEmpty())
                val openDay = PendingIntent.getActivity(context, REQUEST_DAY, PlanDayActivity.intent(context), IMMUTABLE)
                setOnClickPendingIntent(R.id.plan_widget_root, openDay)
                setOnClickPendingIntent(
                    R.id.plan_widget_nudge,
                    PendingIntent.getActivity(context, REQUEST_PLAN, PlanTomorrowActivity.planIntent(context), IMMUTABLE)
                )
                val rows = Intent(context, PlanWidgetRows::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                rows.data = Uri.parse(rows.toUri(Intent.URI_INTENT_SCHEME))
                @Suppress("DEPRECATION") // the replacement needs Android 12
                setRemoteAdapter(R.id.plan_widget_list, rows)
                // List rows fill this in; the system requires it to be mutable, so the target is explicit.
                setPendingIntentTemplate(
                    R.id.plan_widget_list,
                    PendingIntent.getActivity(
                        context, REQUEST_DAY + 100, PlanDayActivity.intent(context),
                        PendingIntent.FLAG_UPDATE_CURRENT or
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    )
                )
                if (state.currentIndex > 0) setScrollPosition(R.id.plan_widget_list, state.currentIndex)
            }

        private const val IMMUTABLE = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        /** Doesn't wake the phone: a widget only matters while someone is looking. */
        private fun scheduleTick(context: Context) {
            val now = LocalDateTime.now()
            val next = PlanWidgetState.nextChange(now, PlanTomorrowStore.settings(context), PlanTomorrowStore.plan(context, now.toLocalDate()))
            context.getSystemService(AlarmManager::class.java).setWindow(
                AlarmManager.RTC,
                next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                TICK_WINDOW_MILLIS,
                tick(context)
            )
        }

        private fun tick(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, REQUEST_TICK, Intent(context, PlanWidget::class.java).setAction(ACTION_TICK), IMMUTABLE
        )
    }
}

/** Feeds the widget's scrolling list. */
class PlanWidgetRows : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Rows(applicationContext)

    private class Rows(private val context: Context) : RemoteViewsFactory {
        private var state = PlanWidget.state(context)
        private var activities = PlanTomorrowStore.activities(context)

        override fun onCreate() = Unit
        override fun onDataSetChanged() {
            state = PlanWidget.state(context)
            activities = PlanTomorrowStore.activities(context)
        }
        override fun onDestroy() = Unit
        override fun getCount(): Int = state.segments.size
        override fun getViewAt(position: Int): RemoteViews {
            val segment = state.segments.getOrNull(position) ?: return RemoteViews(context.packageName, R.layout.plan_widget_row)
            val over = state.currentIndex == -1 || position < state.currentIndex
            val current = position == state.currentIndex
            return RemoteViews(context.packageName, R.layout.plan_widget_row).apply {
                setTextViewText(R.id.plan_widget_row_time, planningTimeLabel(segment.start * PlanTomorrow.HALF_HOUR))
                setTextViewText(R.id.plan_widget_row_activity, segment.activity)
                setTextColor(R.id.plan_widget_row_activity, context.getColor(if (over) R.color.plan_widget_muted else R.color.plan_widget_text))
                setInt(R.id.plan_widget_row_bar, "setColorFilter", activityColors(activities, segment.activity).second.toArgb())
                setInt(R.id.plan_widget_row, "setBackgroundResource", if (current) R.drawable.plan_widget_current else 0)
                setOnClickFillInIntent(R.id.plan_widget_row, Intent())
            }
        }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = false
    }
}
