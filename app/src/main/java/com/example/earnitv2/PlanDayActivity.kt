package com.kaleel.earnitv2

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import com.kaleel.earnitv2.ui.theme.WarmInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The plan for a day beside what happened. Opens from the widget and from settings. */
class PlanDayActivity : ComponentActivity() {
    private var date by mutableStateOf(LocalDate.now())
    private var now by mutableStateOf(LocalDateTime.now())
    private var plan by mutableStateOf<DayPlan>(emptyMap())
    private var marked by mutableStateOf<DayPlan>(emptyMap())
    private var phone by mutableStateOf<DayPlan>(emptyMap())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WarmInk.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WarmInk.toArgb())
        )
        savedInstanceState?.getString(STATE_DATE)?.let { date = LocalDate.parse(it) }
        setContent {
            EarnitV2Theme(darkTheme = true, dynamicColor = false) {
                PlanDayScreen(
                    date = date,
                    today = now.toLocalDate(),
                    review = PlanReviews.build(date, now, plan, marked, phone),
                    activities = PlanTomorrowStore.activities(this),
                    onShow = ::show,
                    onMark = { slot, activity -> save(PlanTomorrow.toggle(marked, slot, activity)) },
                    onRestWentToPlan = { save(PlanReviews.restWentToPlan(it, marked)) },
                    planningDay = PlanTomorrow.planningDay(PlanTomorrowStore.overdue(this, now), now, wantsToday = true),
                    onOpenPlanner = { startActivity(PlanTomorrowActivity.todayIntent(this)) },
                    onClose = ::finish
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        date = LocalDate.now()
    }

    override fun onResume() {
        super.onResume()
        show(date)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_DATE, date.toString())
        super.onSaveInstanceState(outState)
    }

    private fun show(day: LocalDate) {
        now = LocalDateTime.now()
        date = day
        plan = PlanTomorrowStore.plan(this, day)
        marked = PlanTomorrowStore.happened(this, day)
        phone = emptyMap()
        lifecycleScope.launch {
            val used = withContext(Dispatchers.IO) { phoneTime(applicationContext, day) }
            if (date == day) phone = used
        }
    }

    private fun save(updated: DayPlan) {
        marked = updated
        PlanTomorrowStore.saveHappened(this, date, updated)
    }

    companion object {
        private const val STATE_DATE = "date"

        fun intent(context: Context): Intent =
            Intent(context, PlanDayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Half hours that went to an app one of the Rules blocks. */
        private fun phoneTime(context: Context, day: LocalDate): DayPlan {
            val apps = EarnItRuleStore.getRules(context).flatMap { it.blockedApps }.associate { it.packageName to it.name }
            if (apps.isEmpty()) return emptyMap()
            val zone = ZoneId.systemDefault()
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), System.currentTimeMillis())
            return PlanReviews.phoneTime(day, AnalyticsRepository(context).foregroundSlices(start, end), apps)
        }
    }
}
