package com.kaleel.earnitv2

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import com.kaleel.earnitv2.ui.theme.WarmInk
import java.time.LocalDate
import java.time.LocalDateTime

/** The planner, and the screen that covers everything else while a missed plan blocks the phone. */
class PlanTomorrowActivity : ComponentActivity() {
    private enum class Step { Locked, CheckIn, Planner, Saved }

    private var step by mutableStateOf(Step.Planner)
    private var target by mutableStateOf(LocalDate.now())
    private var plan by mutableStateOf<DayPlan>(emptyMap())
    private var activities by mutableStateOf(emptyList<String>())
    private var checkIn by mutableStateOf<DailyCommitment?>(null)
    private var requiredHalfHours by mutableStateOf(0)
    private var openedSomethingAgain by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WarmInk.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WarmInk.toArgb())
        )
        val restored = savedInstanceState?.getString(STATE_STEP)?.let { name -> Step.entries.firstOrNull { it.name == name } }
        load()
        when (restored) {
            null -> begin(intent)
            Step.CheckIn -> startPlanning()
            else -> step = restored
        }
        setContent {
            EarnitV2Theme(darkTheme = true, dynamicColor = false) {
                BackHandler(onBack = ::leave)
                val question = checkIn
                when {
                    step == Step.Locked -> PlanLockScreen(
                        state = PlanLockUiState.from(this, blockedAppName = null, planned = plan.size),
                        onPlan = ::startPlanning,
                        onOpen = ::openShortcut
                    )
                    step == Step.CheckIn && question != null -> EveningCheckInScreen(
                        commitment = question,
                        blockedAppName = null,
                        onAnswer = { completed, reflection ->
                            BenjaminFranklinStore.review(this, question.date, completed, reflection)
                            step = Step.Planner
                        },
                        onNotNow = { step = Step.Planner }
                    )
                    step == Step.Saved -> PlanSavedScreen(target, plan, openedSomethingAgain, onDone = ::finish, onEdit = { step = Step.Planner })
                    else -> PlannerScreen(
                        target = target,
                        plan = plan,
                        activities = activities,
                        requiredHalfHours = requiredHalfHours,
                        dueLabel = planningTimeLabel(PlanTomorrowStore.settings(this).dueMinute),
                        dayBefore = PlanTomorrowStore.plan(this, target.minusDays(1)),
                        onPlanChange = {
                            plan = it
                            PlanTomorrowStore.saveDraft(this, target, it)
                        },
                        onActivitiesChange = {
                            PlanTomorrowStore.saveActivities(this, it)
                            activities = PlanTomorrowStore.activities(this)
                        },
                        onSave = ::save,
                        onClose = ::leave
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        load()
        begin(intent)
    }

    override fun onResume() {
        super.onResume()
        if (step == Step.Saved) return
        val now = LocalDateTime.now()
        // Left open past midnight or a deadline, this can be about a different day now.
        if (PlanTomorrow.planningDay(PlanTomorrowStore.overdue(this, now), now) != target) load()
        requiredHalfHours = required(now)
        if (step == Step.Locked && !PlanTomorrowStore.blocksEverything(this)) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_STEP, step.name)
        super.onSaveInstanceState(outState)
    }

    private fun load() {
        val now = LocalDateTime.now()
        target = PlanTomorrow.planningDay(PlanTomorrowStore.overdue(this, now), now)
        plan = PlanTomorrowStore.draft(this, target)
        activities = PlanTomorrowStore.activities(this)
        requiredHalfHours = required(now)
    }

    private fun required(now: LocalDateTime): Int =
        PlanTomorrow.requiredHalfHours(PlanTomorrowStore.settings(this), target, now).coerceAtLeast(1)

    private fun begin(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_LOCKED, false)) step = Step.Locked else startPlanning()
    }

    /** The evening goes check-in first, then the plan. "Not now" on the check-in still reaches the plan. */
    private fun startPlanning() {
        checkIn = BenjaminFranklinStore.checkInDue(this)
        step = if (checkIn != null) Step.CheckIn else Step.Planner
    }

    private fun save() {
        val wasLocking = PlanTomorrowStore.lockingPlan(this) != null
        if (!PlanTomorrowStore.savePlan(this, target, plan)) {
            requiredHalfHours = required(LocalDateTime.now())
            return
        }
        openedSomethingAgain = wasLocking && PlanTomorrowStore.lockingPlan(this) == null
        step = Step.Saved
    }

    private fun leave() {
        when {
            step == Step.Locked -> goHome()
            step != Step.Saved && PlanTomorrowStore.blocksEverything(this) -> step = Step.Locked
            else -> finish()
        }
    }

    private fun openShortcut(shortcut: PlanLockAllowedApps.Shortcut) {
        val launch = PlanLockAllowedApps.launchIntent(this, shortcut) ?: return
        runCatching { startActivity(launch) }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_LOCKED = "com.kaleel.earnitv2.extra.PLAN_LOCKED"
        private const val STATE_STEP = "plan_step"

        fun planIntent(context: Context): Intent =
            Intent(context, PlanTomorrowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun lockIntent(context: Context): Intent = planIntent(context).putExtra(EXTRA_LOCKED, true)

        /** Goes from an answered check-in to the plan. False when the plan is off or already made. */
        fun openAfterCheckIn(context: Context): Boolean {
            if (!PlanTomorrowStore.settings(context).enabled) return false
            val now = LocalDateTime.now()
            val day = PlanTomorrow.planningDay(PlanTomorrowStore.overdue(context, now), now)
            if (PlanTomorrowStore.isPlanned(context, day)) return false
            context.startActivity(planIntent(context))
            return true
        }
    }
}
