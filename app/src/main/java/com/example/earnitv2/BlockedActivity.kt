package com.kaleel.earnitv2

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import com.kaleel.earnitv2.ui.theme.WarmInk
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BlockedActivity : ComponentActivity() {
    private var ruleId by mutableStateOf<String?>(null)
    private var blockedAppName by mutableStateOf("Instagram")
    private var blockedPackage by mutableStateOf<String?>(null)
    private var blockedDomain by mutableStateOf<String?>(null)
    private var earnApps by mutableStateOf(emptyList<BlockedEarnAppUiState>())
    private var blockedReason by mutableStateOf(RuleAccessEvaluator.DenialReason.OutOfRewardTime)
    private var fallbackMessage by mutableStateOf<String?>(null)
    private var incompleteRequirements by mutableStateOf(emptyList<BlockedRequirementUiState>())
    /** Today's to-dos when this rule asks for them. Kept on screen after they are all checked. */
    private var todos by mutableStateOf<DailyTodoList?>(null)
    private var scheduleStatus by mutableStateOf<BlockedScheduleUiState?>(null)
    private var checkInCommitment by mutableStateOf<DailyCommitment?>(null)
    private var availableRewardTimeLabel by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WarmInk.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WarmInk.toArgb())
        )
        updateRuleFromIntent(intent)
        refreshFromOtherDevicesWhileVisible()
        setContent {
            EarnitV2Theme(darkTheme = true, dynamicColor = false) {
                BackHandler(onBack = ::returnHome)
                val checkIn = checkInCommitment
                if (blockedReason == RuleAccessEvaluator.DenialReason.DailyCommitmentMissing) {
                    DailyCommitmentScreen(
                        blockedAppName = blockedAppName ?: "this app",
                        blockedPackage = blockedPackage,
                        onCommit = { commitment, minutes, importance ->
                            BenjaminFranklinStore.saveToday(this, commitment, minutes, importance)
                            updateRuleFromIntent(intent)
                            blockedPackage?.let { packageName -> openApp(packageName, blockedAppName) } ?: returnHome()
                        },
                        onNotNow = ::returnHome
                    )
                } else if (checkIn != null) {
                    EveningCheckInScreen(
                        commitment = checkIn,
                        blockedAppName = blockedAppName,
                        blockedPackage = blockedPackage,
                        onAnswer = { completed, reflection ->
                            BenjaminFranklinStore.review(this, checkIn.date, completed, reflection)
                            if (PlanTomorrowActivity.openAfterCheckIn(this)) finish() else continueAfterCheckIn()
                        },
                        onNotNow = ::returnHome
                    )
                } else if (blockedReason == RuleAccessEvaluator.DenialReason.PlanTomorrowMissing) {
                    PlanLockScreen(
                        state = PlanLockUiState.from(this, blockedAppName),
                        onPlan = { startActivity(PlanTomorrowActivity.planIntent(this)) },
                        onNotNow = ::returnHome
                    )
                } else BlockedScreen(
                    blockedAppName = blockedAppName,
                    blockedPackage = blockedPackage,
                    blockedDomain = blockedDomain,
                    earnApps = earnApps,
                    blockedReason = blockedReason,
                    incompleteRequirements = incompleteRequirements.filterNot { it.isTodos },
                    todos = todos,
                    onSetTodoDone = { todo, done -> DailyTodoStore.setDone(this, todo.id, done); recheckAccess() },
                    onAddTodo = { DailyTodoStore.add(this, it); recheckAccess() },
                    onRemoveTodo = { DailyTodoStore.remove(this, it.id); recheckAccess() },
                    scheduleStatus = scheduleStatus,
                    fallbackMessage = fallbackMessage,
                    availableRewardTimeLabel = availableRewardTimeLabel,
                    onOpenEarnApp = ::openEarnApp,
                    onOpenRequirementApp = ::openRequirementApp,
                    onViewMoreEarningApps = ::openRuleDetail,
                    onNotNow = ::returnHome
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateRuleFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updateRuleFromIntent(intent)
        if (blockedReason == RuleAccessEvaluator.DenialReason.EveningCheckInDue && checkInCommitment == null) {
            continueAfterCheckIn() // answered from the notification, or the day ended
            return
        }
        if (blockedReason == RuleAccessEvaluator.DenialReason.PlanTomorrowMissing &&
            PlanTomorrowStore.lockingPlan(this) == null
        ) {
            continueAfterCheckIn() // the plan is done
            return
        }
        if (blockedDomain != null && currentAccess()?.allowed == true) returnToChrome()
    }

    /** Reopens what was blocked; the accessibility service blocks it again if anything else applies. */
    private fun continueAfterCheckIn() {
        val packageName = blockedPackage
        when {
            blockedDomain != null -> returnToChrome()
            packageName != null -> {
                openApp(packageName, blockedAppName)
                finish()
            }
            else -> returnHome()
        }
    }

    /** Re-evaluates what this screen is blocking against the latest local and synced state. */
    private fun currentAccess(): RuleAccessEvaluator.Result? {
        val calendar = Calendar.getInstance()
        val day = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1; Calendar.TUESDAY -> 2; Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4; Calendar.FRIDAY -> 5; Calendar.SATURDAY -> 6; else -> 7
        }
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val rules = EarnItRuleStore.getRules(this)
        val runtimeState = { rule: EarnItRuleStore.Rule ->
            RuleAccessEvaluator.RuleRuntimeState(
                RewardLedger.snapshot(this, rule).remainingRewardSeconds,
                RewardLedger.completionProgress(this, rule),
                BenjaminFranklinStore.today(this) != null,
                BenjaminFranklinStore.checkInDue(this) != null,
                PlanTomorrowStore.locksRule(this, rule, blockedPackage.takeIf { blockedDomain == null })
            )
        }
        val domain = blockedDomain
        val packageName = blockedPackage
        return when {
            domain != null -> RuleAccessEvaluator.evaluateDomain(rules, domain, day, minute, runtimeState)
            packageName != null -> RuleAccessEvaluator.evaluate(rules, packageName, day, minute, runtimeState)
            else -> null
        }
    }

    /**
     * Complete-to-Unlock progress and Reward Time can be made on another device (the Chrome
     * extension). While this screen is waiting on them, pull the shared ledger now and every
     * 30 seconds instead of waiting for the next background sync, and get out of the way as soon
     * as the app or site is allowed.
     */
    private fun refreshFromOtherDevicesWhileVisible() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    if (blockedReason in REASONS_OTHER_DEVICES_CAN_CLEAR) {
                        val synced = withContext(Dispatchers.IO) { CloudSync.syncForWaitingScreen(applicationContext) }
                        if (synced) recheckAccess()
                    }
                    delay(OTHER_DEVICE_REFRESH_MILLIS)
                }
            }
        }
    }

    /** After progress from another device or a checked to-do: open up if allowed, else show the new state. */
    private fun recheckAccess() {
        if (isFinishing) return
        val access = currentAccess()
        if (access?.allowed != true) {
            updateRuleFromIntent(intent) // show the combined progress
            return
        }
        if (blockedDomain != null) {
            returnToChrome()
            return
        }
        val launch = blockedPackage?.let { packageManager.getLaunchIntentForPackage(it) }
        if (launch == null) {
            updateRuleFromIntent(intent)
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
        finish()
    }

    private fun updateRuleFromIntent(intent: Intent?) {
        val requestedRuleId = intent?.getStringExtra(EXTRA_RULE_ID)
        val rule = requestedRuleId?.let { EarnItRuleStore.findRule(this, it) } ?: EarnItRuleStore.getRule(this)
        ruleId = rule.id
        blockedAppName = intent?.getStringExtra(EXTRA_BLOCKED_APP_NAME)
            ?: rule.blockedApps.firstOrNull()?.name
            ?: "Reward App"
        blockedPackage = intent?.getStringExtra(EXTRA_BLOCKED_PACKAGE)
            ?: rule.blockedApps.firstOrNull { it.name == blockedAppName }?.packageName
        blockedDomain = intent?.getStringExtra(EXTRA_BLOCKED_DOMAIN)?.let(DomainNormalizer::normalize)
        earnApps = blockedEarnAppUiStates(
            rule = rule,
            legacyEarnAppName = intent?.getStringExtra(EXTRA_PRODUCTIVE_APP_NAME) ?: rule.productiveName,
            legacyEarnAppPackage = intent?.getStringExtra(EXTRA_PRODUCTIVE_PACKAGE) ?: rule.productivePackage
        )
        blockedReason = intent?.getStringExtra(EXTRA_BLOCKED_REASON)?.let { rawReason ->
            RuleAccessEvaluator.DenialReason.entries.firstOrNull { it.name == rawReason }
        } ?: RuleAccessEvaluator.DenialReason.OutOfRewardTime
        checkInCommitment = if (blockedReason == RuleAccessEvaluator.DenialReason.EveningCheckInDue) {
            BenjaminFranklinStore.checkInDue(this)
        } else null
        incompleteRequirements = blockedRequirementUiStates(
            rule = rule,
            progressSeconds = RewardLedger.completionProgress(this, rule)
        )
        todos = if (rule.requirements.any { it.isTodos }) DailyTodoStore.today(this) else null
        scheduleStatus = blockedScheduleUiState(rule)
        availableRewardTimeLabel = if (rule.type == EarnItRuleStore.RuleType.EarnRewardTime) {
            EarnItUiFormatters.rewardTimeAvailability(RewardLedger.snapshot(this, rule).remainingRewardSeconds)
        } else null
    }

    private fun openEarnApp(app: BlockedEarnAppUiState) {
        openApp(app.packageName, app.name)
    }

    private fun openRequirementApp(requirement: BlockedRequirementUiState) {
        openApp(requirement.packageName, requirement.name)
    }

    private fun openRuleDetail() {
        val targetRuleId = blockedRuleDetailTarget(ruleId) ?: return
        val detailIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_RULE_DETAIL_ID, targetRuleId)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(detailIntent)
        finish()
    }

    private fun openApp(packageName: String, appName: String) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            fallbackMessage = "$appName is not installed on this device."
            return
        }

        fallbackMessage = null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        TrackedAppLaunchStore.registerPendingLaunch(
            context = this,
            logicalPackageName = packageName,
            launchedPackageName = launchIntent.targetPackageName(packageName)
        )
        try {
            startActivity(launchIntent)
        } catch (_: ActivityNotFoundException) {
            TrackedAppLaunchStore.savePendingLaunch(this, null)
            fallbackMessage = "$appName could not be opened on this device."
        }
    }

    private fun returnHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(homeIntent)
        finish()
    }

    private fun returnToChrome() {
        packageManager.getLaunchIntentForPackage(ChromeBrowserAdapter.CHROME_PACKAGE)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            startActivity(it)
        }
        finish()
    }

    companion object {
        private const val OTHER_DEVICE_REFRESH_MILLIS = 30_000L
        private val REASONS_OTHER_DEVICES_CAN_CLEAR = setOf(
            RuleAccessEvaluator.DenialReason.CompleteToUnlockIncomplete,
            RuleAccessEvaluator.DenialReason.OutOfRewardTime,
            // Today's commitment, or tonight's answer, can come from Chrome (or another device).
            RuleAccessEvaluator.DenialReason.DailyCommitmentMissing,
            RuleAccessEvaluator.DenialReason.EveningCheckInDue
        )

        const val EXTRA_RULE_ID = "com.kaleel.earnitv2.extra.RULE_ID"
        const val EXTRA_BLOCKED_APP_NAME = "com.kaleel.earnitv2.extra.BLOCKED_APP_NAME"
        const val EXTRA_BLOCKED_PACKAGE = "com.kaleel.earnitv2.extra.BLOCKED_PACKAGE"
        const val EXTRA_BLOCKED_DOMAIN = "com.kaleel.earnitv2.extra.BLOCKED_DOMAIN"
        const val EXTRA_PRODUCTIVE_APP_NAME = "com.kaleel.earnitv2.extra.PRODUCTIVE_APP_NAME"
        const val EXTRA_PRODUCTIVE_PACKAGE = "com.kaleel.earnitv2.extra.PRODUCTIVE_PACKAGE"
        const val EXTRA_BLOCKED_REASON = "com.kaleel.earnitv2.extra.BLOCKED_REASON"
    }
}

data class BlockedEarnAppUiState(
    val packageName: String,
    val name: String,
    val exchangeSummary: String
)

data class BlockedScheduleUiState(
    val activeDays: String,
    val activeTimeRange: String,
    val remainingTime: String?
)

data class BlockedScreenPresentation(
    val ruleType: EarnItRuleStore.RuleType,
    val title: String,
    val sectionTitle: String?
)

fun blockedScreenPresentation(reason: RuleAccessEvaluator.DenialReason): BlockedScreenPresentation {
    return when (reason) {
        RuleAccessEvaluator.DenialReason.OutOfRewardTime -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.EarnRewardTime,
            title = "You're out of Reward Time",
            sectionTitle = "Earn more with"
        )
        RuleAccessEvaluator.DenialReason.CompleteToUnlockIncomplete -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.CompleteToUnlock,
            title = "Complete requirements to unlock",
            sectionTitle = "Complete all requirements"
        )
        RuleAccessEvaluator.DenialReason.DailyCommitmentMissing -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.CompleteToUnlock,
            title = "Set today's commitment",
            sectionTitle = null
        )
        RuleAccessEvaluator.DenialReason.EveningCheckInDue -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.CompleteToUnlock,
            title = "Evening check-in",
            sectionTitle = null
        )
        RuleAccessEvaluator.DenialReason.PlanTomorrowMissing -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.CompleteToUnlock,
            title = "Plan your day first",
            sectionTitle = null
        )
        RuleAccessEvaluator.DenialReason.ScheduledBlockActive -> BlockedScreenPresentation(
            ruleType = EarnItRuleStore.RuleType.ScheduledBlock,
            title = "Blocked by schedule",
            sectionTitle = null
        )
    }
}

fun blockedScheduleUiState(rule: EarnItRuleStore.Rule): BlockedScheduleUiState {
    val calendar = Calendar.getInstance()
    val day = ((calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1
    val minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    return blockedScheduleUiState(rule, day, minuteOfDay)
}

fun blockedScheduleUiState(
    rule: EarnItRuleStore.Rule,
    day: Int,
    minuteOfDay: Int
): BlockedScheduleUiState {
    val detailLines = EarnItRuleStore.scheduleDetailLines(rule.activeDays, rule.effectiveTimeWindows)
    val remainingMinutes = remainingMinutesUntilScheduleEnds(rule, day, minuteOfDay)
    return BlockedScheduleUiState(
        activeDays = detailLines.firstOrNull().orEmpty(),
        activeTimeRange = detailLines.drop(1).joinToString(" · "),
        remainingTime = remainingMinutes?.let(::blockedScheduleRemainingLabel)
    )
}

fun remainingMinutesUntilScheduleEnds(
    rule: EarnItRuleStore.Rule,
    day: Int,
    minuteOfDay: Int
): Int? {
    if (!rule.isActiveAt(day, minuteOfDay)) return null
    for (offset in 1..MINUTES_PER_WEEK) {
        val absoluteMinute = minuteOfDay + offset
        val futureDay = ((day - 1 + absoluteMinute / MINUTES_PER_DAY) % EarnItRuleStore.allDays.size) + 1
        val futureMinute = absoluteMinute % MINUTES_PER_DAY
        if (!rule.isActiveAt(futureDay, futureMinute)) return offset
    }
    return null
}

fun blockedScheduleRemainingLabel(totalMinutes: Int): String {
    val safeMinutes = totalMinutes.coerceAtLeast(1)
    val hours = safeMinutes / 60
    val minutes = safeMinutes % 60
    val duration = when {
        hours == 0 -> "$minutes min"
        minutes == 0 -> "$hours hr"
        else -> "$hours hr $minutes min"
    }
    return "Ends in $duration"
}

data class BlockedOptionsPresentation<T>(
    val visibleOptions: List<T>,
    val hiddenCount: Int
)

fun <T> blockedOptionsPresentation(options: List<T>): BlockedOptionsPresentation<T> {
    return BlockedOptionsPresentation(
        visibleOptions = options.take(MAX_BLOCKED_ACTIONABLE_OPTIONS),
        hiddenCount = (options.size - MAX_BLOCKED_ACTIONABLE_OPTIONS).coerceAtLeast(0)
    )
}

fun blockedOverflowLabel(hiddenCount: Int): String {
    val noun = if (hiddenCount == 1) "earning app" else "earning apps"
    return "View ${hiddenCount.coerceAtLeast(0)} more $noun"
}

fun blockedRequirementOverflowLabel(hiddenCount: Int): String {
    val noun = if (hiddenCount == 1) "requirement" else "requirements"
    return "View ${hiddenCount.coerceAtLeast(0)} more $noun"
}

fun blockedRuleDetailTarget(ruleId: String?): String? = ruleId?.takeIf { it.isNotBlank() }

fun blockedEarnAppUiStates(
    rule: EarnItRuleStore.Rule,
    legacyEarnAppName: String? = null,
    legacyEarnAppPackage: String? = null
): List<BlockedEarnAppUiState> {
    val configuredApps = rule.earnApps
        .filter { it.packageName.isNotBlank() }
        .distinctBy { it.packageName }
    val apps = configuredApps.ifEmpty {
        val packageName = legacyEarnAppPackage.orEmpty()
        if (packageName.isBlank()) {
            emptyList()
        } else {
            listOf(EarnItRuleStore.RuleApp(packageName, legacyEarnAppName ?: "Earn App"))
        }
    }
    val exchangeSummary = EarnItUiFormatters.exchangeSummary(rule.rewardSecondsPerProductiveSecond)
    return apps.map { app ->
        BlockedEarnAppUiState(
            packageName = app.packageName,
            name = app.name,
            exchangeSummary = exchangeSummary
        )
    }
}

@Composable
fun BlockedScreen(
    blockedAppName: String,
    blockedPackage: String?,
    blockedDomain: String? = null,
    earnApps: List<BlockedEarnAppUiState>,
    blockedReason: RuleAccessEvaluator.DenialReason,
    incompleteRequirements: List<BlockedRequirementUiState>,
    scheduleStatus: BlockedScheduleUiState?,
    fallbackMessage: String?,
    onOpenEarnApp: (BlockedEarnAppUiState) -> Unit,
    onOpenRequirementApp: (BlockedRequirementUiState) -> Unit,
    onViewMoreEarningApps: () -> Unit,
    onNotNow: () -> Unit,
    availableRewardTimeLabel: String? = null,
    todos: DailyTodoList? = null,
    onSetTodoDone: (DailyTodo, Boolean) -> Unit = { _, _ -> },
    onAddTodo: (String) -> Unit = {},
    onRemoveTodo: (DailyTodo) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val presentation = blockedScreenPresentation(blockedReason)
    val accentColor = ruleTypePresentation(presentation.ruleType).accentColor
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_earnit_glasses),
                contentDescription = null,
                modifier = Modifier.padding(top = 36.dp).width(168.dp)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${websiteLabel(blockedDomain ?: "").takeIf { blockedDomain != null } ?: blockedAppName} is locked",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = lockedReasonLine(blockedReason),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (availableRewardTimeLabel != null) {
                Text(
                    text = availableRewardTimeLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = accentColor,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (blockedReason) {
                    RuleAccessEvaluator.DenialReason.OutOfRewardTime -> {
                        SectionLabel("Earn it back")
                        EarnAppsAvailable(
                            earnApps = earnApps,
                            onOpenEarnApp = onOpenEarnApp,
                            onViewMore = onViewMoreEarningApps,
                            accentColor = accentColor
                        )
                    }
                    RuleAccessEvaluator.DenialReason.CompleteToUnlockIncomplete -> {
                        SectionLabel("Finish these first")
                        if (todos == null || incompleteRequirements.isNotEmpty()) {
                            RequirementsRemaining(
                                requirements = incompleteRequirements,
                                onOpenRequirementApp = onOpenRequirementApp,
                                onViewMore = onViewMoreEarningApps,
                                accentColor = accentColor
                            )
                        }
                        if (todos != null) {
                            DailyTodosCard(
                                list = todos,
                                accentColor = accentColor,
                                onSetDone = onSetTodoDone,
                                onAdd = onAddTodo,
                                onRemove = onRemoveTodo
                            )
                        }
                    }
                    RuleAccessEvaluator.DenialReason.DailyCommitmentMissing,
                    RuleAccessEvaluator.DenialReason.EveningCheckInDue,
                    RuleAccessEvaluator.DenialReason.PlanTomorrowMissing -> Unit
                    RuleAccessEvaluator.DenialReason.ScheduledBlockActive -> {
                        if (scheduleStatus != null) {
                            BlockedScheduleStatusCard(scheduleStatus, accentColor)
                        }
                    }
                }
                if (fallbackMessage != null) {
                    Text(
                        text = fallbackMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            BlockedNotNowAction(onClick = onNotNow)
        }
    }
}

internal fun lockedReasonLine(reason: RuleAccessEvaluator.DenialReason): String = when (reason) {
    RuleAccessEvaluator.DenialReason.OutOfRewardTime -> "You're out of Reward Time. Earn more and it opens right back up."
    RuleAccessEvaluator.DenialReason.CompleteToUnlockIncomplete -> "Finish today's requirements and it unlocks for the rest of the day."
    RuleAccessEvaluator.DenialReason.DailyCommitmentMissing -> "Set today's commitment first."
    RuleAccessEvaluator.DenialReason.EveningCheckInDue -> "Answer tonight's check-in first."
    RuleAccessEvaluator.DenialReason.PlanTomorrowMissing -> "Finish your plan and it opens again."
    RuleAccessEvaluator.DenialReason.ScheduledBlockActive -> "Your schedule has it locked right now."
}

@Composable
private fun BlockedRuleHeader(
    ruleType: EarnItRuleStore.RuleType,
    title: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RuleTypeIcon(ruleType = ruleType, size = 54.dp)
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BlockedAppIdentity(
    packageName: String?,
    isWebsite: Boolean,
    appName: String,
    description: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isWebsite) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Text(
                    "🌐",
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.padding(14.dp).semantics { contentDescription = "Website" }
                )
            }
        } else {
            EarnItAppIcon(packageName = packageName, appName = appName, size = 72.dp)
        }
        Text(
            text = appName,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun BlockedSectionTitle(title: String, accentColor: Color) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = accentColor,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun BlockedScheduleStatusCard(status: BlockedScheduleUiState, accentColor: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BlockedScheduleStatusLine(label = "Active days", value = status.activeDays)
            BlockedScheduleStatusLine(label = "Active time", value = status.activeTimeRange)
            if (status.remainingTime != null) {
                BlockedScheduleStatusLine(
                    label = "Current block",
                    value = status.remainingTime,
                    valueColor = accentColor
                )
            }
        }
    }
}

@Composable
private fun BlockedScheduleStatusLine(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge, color = valueColor)
    }
}

@Composable
private fun BlockedNotNowAction(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(text = "Not now", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun blockedTitle(reason: RuleAccessEvaluator.DenialReason): String {
    return blockedScreenPresentation(reason).title
}

fun blockedDescription(reason: RuleAccessEvaluator.DenialReason, blockedAppName: String): String {
    return when (reason) {
        RuleAccessEvaluator.DenialReason.ScheduledBlockActive -> "$blockedAppName is blocked by a Scheduled Block Rule right now."
        RuleAccessEvaluator.DenialReason.CompleteToUnlockIncomplete -> "$blockedAppName unlocks after this Rule's requirements are complete."
        RuleAccessEvaluator.DenialReason.DailyCommitmentMissing -> "Set today's commitment before this app can unlock."
        RuleAccessEvaluator.DenialReason.EveningCheckInDue -> "Say whether you did today's commitment before $blockedAppName can open."
        RuleAccessEvaluator.DenialReason.PlanTomorrowMissing -> "$blockedAppName opens again once your day is planned."
        RuleAccessEvaluator.DenialReason.OutOfRewardTime -> "$blockedAppName uses Reward Time from this Rule."
    }
}

@Composable
private fun DailyCommitmentScreen(
    blockedAppName: String,
    blockedPackage: String?,
    onCommit: (String, Int, String) -> Unit,
    onNotNow: () -> Unit
) {
    val context = LocalContext.current
    var monthlyGoal by remember { mutableStateOf(BenjaminFranklinStore.currentMonthlyGoal(context)?.goal) }
    var weeklyGoal by remember { mutableStateOf(BenjaminFranklinStore.currentWeeklyGoal(context)?.goal) }
    var editingGoal by remember { mutableStateOf<String?>(null) }
    var commitment by remember { mutableStateOf("") }
    var durationChoice by remember { mutableStateOf(1) }
    var customMinutes by remember { mutableStateOf(90) }
    var importance by remember { mutableStateOf("") }
    val minutes = when (durationChoice) { 0 -> 30; 1 -> 60; else -> customMinutes }
    androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                    if (blockedPackage != null) EarnItAppIcon(packageName = blockedPackage, appName = blockedAppName, size = 36.dp)
                    SectionLabel("Benjamin Franklin Mode", color = MaterialTheme.colorScheme.primary)
                }
                Text("What good will you do today?", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Set it once and $blockedAppName unlocks. You'll check it off tonight.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                RedesignCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                    CommitmentGoalRow("Month", monthlyGoal) { editingGoal = "Month" }
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    CommitmentGoalRow("Week", weeklyGoal) { editingGoal = "Week" }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel("Today I will")
                    androidx.compose.material3.OutlinedTextField(
                        value = commitment,
                        onValueChange = { commitment = it },
                        placeholder = { Text("Finish the onboarding screens") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldLabel("About how long?")
                    SegmentedChoice(
                        options = listOf(0, 1, 2),
                        selected = durationChoice,
                        label = { listOf("30 min", "1 hour", "Custom")[it] },
                        onSelect = { durationChoice = it }
                    )
                    if (durationChoice == 2) MinuteStepper(minutes = customMinutes, onChange = { customMinutes = it }, max = 12 * 60)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        FieldLabel("Why it matters ")
                        Text("(optional)", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = importance,
                        onValueChange = { importance = it },
                        placeholder = { Text("One line is enough") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            PrimaryPillButton(
                text = "Commit and open $blockedAppName",
                onClick = { onCommit(commitment.trim(), minutes, importance) },
                enabled = commitment.isNotBlank()
            )
            TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        }
    }
    editingGoal?.let { which ->
        var draft by remember(which) { mutableStateOf((if (which == "Month") monthlyGoal else weeklyGoal).orEmpty()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editingGoal = null },
            title = { Text(if (which == "Month") "This month's goal" else "This week's goal") },
            text = {
                androidx.compose.material3.OutlinedTextField(value = draft, onValueChange = { draft = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    val goal = draft.trim()
                    if (which == "Month") {
                        if (goal.isEmpty()) BenjaminFranklinStore.clearMonthlyGoal(context, java.time.YearMonth.now())
                        else BenjaminFranklinStore.saveMonthlyGoal(context, java.time.YearMonth.now(), goal)
                        monthlyGoal = goal.ifEmpty { null }
                    } else {
                        if (goal.isEmpty()) BenjaminFranklinStore.clearWeeklyGoal(context, java.time.LocalDate.now())
                        else BenjaminFranklinStore.saveWeeklyGoal(context, java.time.LocalDate.now(), goal)
                        weeklyGoal = goal.ifEmpty { null }
                    }
                    editingGoal = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingGoal = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CommitmentGoalRow(label: String, goal: String?, onEdit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(52.dp))
        Text(
            goal ?: "Not set",
            style = MaterialTheme.typography.bodyLarge,
            color = if (goal == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onEdit) { Text(if (goal == null) "Set" else "Edit") }
    }
}

@Composable
private fun EarnAppsAvailable(
    earnApps: List<BlockedEarnAppUiState>,
    onOpenEarnApp: (BlockedEarnAppUiState) -> Unit,
    onViewMore: () -> Unit,
    accentColor: Color
) {
    val presentation = blockedOptionsPresentation(earnApps)
    presentation.visibleOptions.forEach { app ->
        BlockedAppActionRow(
            packageName = app.packageName,
            name = app.name,
            supportingText = app.exchangeSummary,
            accentColor = accentColor,
            onOpen = { onOpenEarnApp(app) }
        )
    }
    if (presentation.hiddenCount > 0) {
        ViewMoreEarningOptionsRow(
            label = blockedOverflowLabel(presentation.hiddenCount),
            accentColor = accentColor,
            onClick = onViewMore
        )
    }
}

@Composable
private fun RequirementsRemaining(
    requirements: List<BlockedRequirementUiState>,
    onOpenRequirementApp: (BlockedRequirementUiState) -> Unit,
    onViewMore: () -> Unit,
    accentColor: Color
) {
    if (requirements.isEmpty()) {
        Text(
            text = "Requirements remaining",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val presentation = blockedOptionsPresentation(requirements)
        presentation.visibleOptions.forEach { requirement ->
            RequirementRow(
                requirement = requirement,
                accentColor = accentColor,
                onOpen = { onOpenRequirementApp(requirement) }
            )
        }
        if (presentation.hiddenCount > 0) {
            ViewMoreEarningOptionsRow(
                label = blockedRequirementOverflowLabel(presentation.hiddenCount),
                accentColor = accentColor,
                onClick = onViewMore
            )
        }
    }
}

@Composable
private fun ViewMoreEarningOptionsRow(label: String, accentColor: Color, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f))
    ) {
        TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(text = label, style = MaterialTheme.typography.titleSmall, color = accentColor)
        }
    }
}

@Composable
private fun RequirementRow(
    requirement: BlockedRequirementUiState,
    accentColor: Color,
    onOpen: () -> Unit
) {
    BlockedAppActionRow(
        packageName = requirement.packageName,
        name = requirement.name,
        supportingText = requirement.progressLabel,
        accentColor = accentColor,
        onOpen = onOpen
    )
}

@Composable
private fun BlockedAppActionRow(
    packageName: String,
    name: String,
    supportingText: String,
    accentColor: Color,
    onOpen: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EarnItAppIcon(packageName = packageName, appName = name, size = 40.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = onOpen,
                modifier = Modifier
                    .widthIn(max = 128.dp)
                    .semantics { contentDescription = "Open $name" }
            ) {
                Text(
                    text = "Open",
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun BlockedScreenPreview() {
    EarnitV2Theme {
        BlockedScreen(
            blockedAppName = "Instagram",
            blockedPackage = "com.instagram.android",
            earnApps = listOf(
                BlockedEarnAppUiState(
                    packageName = "com.duolingo",
                    name = "Duolingo",
                    exchangeSummary = "Every 10 min earns 20 min Reward Time"
                ),
                BlockedEarnAppUiState(
                    packageName = "com.ichi2.anki",
                    name = "AnkiDroid",
                    exchangeSummary = "Every 10 min earns 20 min Reward Time"
                )
            ),
            blockedReason = RuleAccessEvaluator.DenialReason.OutOfRewardTime,
            incompleteRequirements = emptyList(),
            scheduleStatus = null,
            fallbackMessage = null,
            onOpenEarnApp = {},
            onOpenRequirementApp = {},
            onViewMoreEarningApps = {},
            onNotNow = {}
        )
    }
}

private const val MAX_BLOCKED_ACTIONABLE_OPTIONS = 4
private const val MINUTES_PER_DAY = 1_440
private const val MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY
