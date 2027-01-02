package com.kaleel.earnitv2

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

enum class DeepWorkPhase { Inactive, Preparing, Active, GoalComplete }

data class DeepWorkSession(
    val phase: DeepWorkPhase = DeepWorkPhase.Inactive,
    val goalSeconds: Long? = 1800L,
    val startedElapsedRealtime: Long = 0L,
    val startedWallClock: Long = 0L,
    val baseElapsedSeconds: Long = 0L,
    val preparationEndsElapsedRealtime: Long = 0L,
    val linkedRuleId: String? = null,
    val previousInterruptionFilter: Int? = null,
    val sessionId: String = "",
    val rewardCreditThroughSeconds: Long = 0L,
    val completed: Boolean = false,
    val plannedBlockId: String? = null
) {
    fun elapsedSeconds(nowElapsed: Long, nowWall: Long): Long {
        if (phase != DeepWorkPhase.Active && phase != DeepWorkPhase.GoalComplete) {
            return baseElapsedSeconds
        }
        val monotonicElapsed = if (
            startedElapsedRealtime > 0 && nowElapsed >= startedElapsedRealtime
        ) {
            nowElapsed - startedElapsedRealtime
        } else {
            -1L
        }
        val elapsedMillis = if (monotonicElapsed >= 0) {
            monotonicElapsed
        } else {
            (nowWall - startedWallClock).coerceAtLeast(0L)
        }
        return baseElapsedSeconds + elapsedMillis / 1_000L
    }

    fun displayPhase(nowElapsed: Long, nowWall: Long): DeepWorkPhase =
        if (
            phase == DeepWorkPhase.Active &&
            goalSeconds != null &&
            elapsedSeconds(nowElapsed, nowWall) >= goalSeconds
        ) {
            DeepWorkPhase.GoalComplete
        } else {
            phase
        }
}

object DeepWorkStore {
    private const val PREFS = "deep_work"
    private const val LINKED = "linked_rule"

    fun load(context: Context): DeepWorkSession {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = DeepWorkSession(
            phase = runCatching {
                DeepWorkPhase.valueOf(prefs.getString("phase", "Inactive")!!)
            }.getOrDefault(DeepWorkPhase.Inactive),
            goalSeconds = if (prefs.getBoolean("has_goal", true)) prefs.getLong("goal", 1800) else null,
            startedElapsedRealtime = prefs.getLong("started_elapsed", 0),
            startedWallClock = prefs.getLong("started_wall", 0),
            baseElapsedSeconds = prefs.getLong("base_elapsed", 0),
            preparationEndsElapsedRealtime = prefs.getLong("prepare_end", 0),
            linkedRuleId = prefs.getString("session_rule", null),
            previousInterruptionFilter = if (prefs.contains("previous_dnd")) {
                prefs.getInt("previous_dnd", 0)
            } else {
                null
            },
            sessionId = prefs.getString("session_id", "").orEmpty(),
            rewardCreditThroughSeconds = prefs.getLong("credit_cursor", 0),
            completed = prefs.getBoolean("completed", false),
            plannedBlockId = prefs.getString("planned_block_id", null)
        )
        val restored = if (
            raw.displayPhase(SystemClock.elapsedRealtime(), System.currentTimeMillis()) ==
            DeepWorkPhase.GoalComplete
        ) {
            raw.copy(phase = DeepWorkPhase.GoalComplete, completed = true)
        } else {
            raw
        }
        if (restored != raw) save(context, restored)
        return restored
    }

    fun save(context: Context, session: DeepWorkSession) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("phase", session.phase.name)
            .putBoolean("has_goal", session.goalSeconds != null)
            .putLong("goal", session.goalSeconds ?: 0)
            .putLong("started_elapsed", session.startedElapsedRealtime)
            .putLong("started_wall", session.startedWallClock)
            .putLong("base_elapsed", session.baseElapsedSeconds)
            .putLong("prepare_end", session.preparationEndsElapsedRealtime)
            .putString("session_rule", session.linkedRuleId)
            .putString("session_id", session.sessionId)
            .putLong("credit_cursor", session.rewardCreditThroughSeconds)
            .putBoolean("completed", session.completed)
            .apply {
                if (session.previousInterruptionFilter == null) remove("previous_dnd")
                else putInt("previous_dnd", session.previousInterruptionFilter)
                if (session.plannedBlockId == null) remove("planned_block_id")
                else putString("planned_block_id", session.plannedBlockId)
            }
            .commit()
    }

    fun linkedRuleId(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LINKED, null)

    /** The rule Deep Work earns for: the one linked in its settings, else the first Earn Reward Time rule. */
    fun earningRule(context: Context): EarnItRuleStore.Rule? {
        val rules = EarnItRuleStore.getRules(context)
        return deepWorkEarningRule(rules, linkedRuleId(context))
    }

    fun standaloneBlockedPackages(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet("standalone_blocked", emptySet())
            ?.toSet()
            .orEmpty()

    fun setStandaloneBlockedPackages(context: Context, packages: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet("standalone_blocked", packages)
            .apply()
    }

    @Synchronized
    fun linkRule(context: Context, id: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (id == null) remove(LINKED) else putString(LINKED, id)
        }.commit()
    }

    fun begin(
        context: Context,
        goal: Long?,
        plannedBlockId: String? = null
    ): DeepWorkSession = DeepWorkSession(
        phase = DeepWorkPhase.Preparing,
        goalSeconds = goal,
        preparationEndsElapsedRealtime = SystemClock.elapsedRealtime() + 3_000,
        linkedRuleId = earningRule(context)?.id,
        sessionId = java.util.UUID.randomUUID().toString(),
        plannedBlockId = plannedBlockId
    ).also {
        DeepWorkBreaks.clear(context)
        save(context, it)
    }

    fun activate(context: Context, session: DeepWorkSession): DeepWorkSession {
        val manager = context.getSystemService(NotificationManager::class.java)
        val previousFilter = if (manager.isNotificationPolicyAccessGranted) {
            manager.currentInterruptionFilter
        } else {
            null
        }
        if (previousFilter != null) {
            // Not FILTER_NONE: that also mutes alarms and every call. This follows the user's own exceptions.
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        }
        return session.copy(
            phase = DeepWorkPhase.Active,
            startedElapsedRealtime = SystemClock.elapsedRealtime(),
            startedWallClock = System.currentTimeMillis(),
            previousInterruptionFilter = previousFilter
        ).also {
            save(context, it)
            DeepWorkEndScheduler.schedule(context, it)
            DeepWorkNotifications.showRunning(context, it)
            DeepWorkWidget.refresh(context)
        }
    }

    /** Ends a session whose goal passed while EarnIt was closed. True when there was one to end. */
    @Synchronized
    fun finishIfGoalReached(context: Context): Boolean {
        val session = load(context)
        if (session.phase != DeepWorkPhase.GoalComplete) return false
        val elapsed = eligibleDeepWorkSeconds(
            session, session.elapsedSeconds(SystemClock.elapsedRealtime(), System.currentTimeMillis())
        )
        PlannedBlockFocusCoordinator.finishDeepWorkSession(context, session, elapsed)
        return true
    }

    /** Call once after a restart, before anything reads the session's elapsed time. */
    @Synchronized
    fun onReboot(context: Context) {
        val session = load(context)
        val rebased = deepWorkAfterReboot(session, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        if (rebased != session) save(context, rebased)
        // A break counts on the clock that just restarted.
        DeepWorkBreaks.clear(context)
    }

    fun continueOpenEnded(
        context: Context,
        session: DeepWorkSession,
        elapsedSeconds: Long
    ): DeepWorkSession = session.copy(
        phase = DeepWorkPhase.Active,
        goalSeconds = null,
        baseElapsedSeconds = elapsedSeconds,
        startedElapsedRealtime = SystemClock.elapsedRealtime(),
        startedWallClock = System.currentTimeMillis()
    ).also {
        save(context, it)
        DeepWorkNotifications.cancelRunning(context)
        DeepWorkWidget.refresh(context)
    }

    @Synchronized
    fun finish(context: Context, session: DeepWorkSession, elapsedSeconds: Long): Long {
        val eligibleSeconds = eligibleDeepWorkSeconds(session, elapsedSeconds)
        val creditedSeconds = session.linkedRuleId
            ?.let { EarnItRuleStore.findRule(context, it) }
            ?.let { rule ->
                RewardLedger.creditDeepWork(
                    context,
                    rule,
                    session.sessionId,
                    eligibleSeconds
                ).creditedRewardSeconds
            }
            ?: 0L
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.isNotificationPolicyAccessGranted && session.previousInterruptionFilter != null) {
            manager.setInterruptionFilter(session.previousInterruptionFilter)
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // The open app and the alarm can both finish the same session; only the first starts a break.
        val earnsBreak = prefs.getString("last_completed_session_id", null) != session.sessionId &&
            deepWorkEarnsBreak(session, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        prefs.edit()
            .putString("last_completed_session_id", session.sessionId)
            .putLong("last_completed_elapsed", eligibleSeconds)
            .putLong("last_completed_at", System.currentTimeMillis())
            .apply()
        save(context, DeepWorkSession())
        DeepWorkEndScheduler.cancel(context)
        DeepWorkNotifications.cancelRunning(context)
        if (earnsBreak) DeepWorkBreaks.start(context) else DeepWorkWidget.refresh(context)
        return creditedSeconds
    }
}

internal fun deepWorkEarningRule(rules: List<EarnItRuleStore.Rule>, linkedId: String?): EarnItRuleStore.Rule? =
    rules.firstOrNull { it.id == linkedId && supportsDeepWorkEarning(it.type) }
        ?: rules.firstOrNull { supportsDeepWorkEarning(it.type) }

/** Earned Reward Time as a ticking clock, e.g. "+1:05". */
internal fun formatDeepWorkEarnedClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return if (safe >= 3600) "+%d:%02d:%02d".format(safe / 3600, (safe % 3600) / 60, safe % 60)
    else "+%d:%02d".format(safe / 60, safe % 60)
}

internal fun supportsDeepWorkEarning(type: EarnItRuleStore.RuleType): Boolean = type == EarnItRuleStore.RuleType.EarnRewardTime
internal fun eligibleDeepWorkSeconds(session: DeepWorkSession, elapsedSeconds: Long): Long =
    session.goalSeconds?.let { elapsedSeconds.coerceIn(0L, it) } ?: elapsedSeconds.coerceAtLeast(0L)

internal fun formatDeepWorkReward(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val minutes = safe / 60L
    val remainder = safe % 60L
    return when {
        remainder == 0L -> "$minutes min"
        minutes == 0L -> "$remainder sec"
        else -> "$minutes min $remainder sec"
    }
}

@Composable fun DeepWorkRuleSetting(rule: EarnItRuleStore.Rule, editingProtected: Boolean = false, onProtectedAction: () -> Unit = {}) {
    val context = LocalContext.current
    var linkedId by remember(rule.id) { mutableStateOf(DeepWorkStore.linkedRuleId(context)) }
    var conflictId by remember { mutableStateOf<String?>(null) }
    val enabled = linkedId == rule.id
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Deep Work", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Count Deep Work toward earning")
                if (enabled) Text("Every 10 min of Deep Work earns ${rule.rewardSecondsPerProductiveSecond} min Reward Time.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(enabled, onCheckedChange = { checked ->
                if (editingProtected) onProtectedAction()
                else if (!checked) { DeepWorkStore.linkRule(context, null); linkedId = null }
                else { val current = DeepWorkStore.linkedRuleId(context); if (current == null || current == rule.id) { DeepWorkStore.linkRule(context, rule.id); linkedId = rule.id } else conflictId = current }
            })
        }
    }
    conflictId?.let { oldId ->
        val oldName = EarnItRuleStore.findRule(context, oldId)?.productiveName?.ifBlank { "another Rule" } ?: "another Rule"
        AlertDialog(onDismissRequest = { conflictId = null }, title = { Text("Deep Work is already linked") }, text = { Text("Deep Work currently earns through $oldName. Move it to this Rule?") }, confirmButton = { TextButton({ DeepWorkStore.linkRule(context, rule.id); linkedId = rule.id; conflictId = null }) { Text("Move Deep Work") } }, dismissButton = { TextButton({ conflictId = null }) { Text("Cancel") } })
    }
}
@Composable
fun DeepWorkHomeCard(active: Boolean, premium: Boolean = true, onClick: () -> Unit) {
    val accent = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(accent.copy(alpha = .1f)),
        border = BorderStroke(1.dp, accent.copy(alpha = .75f))
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = accent.copy(alpha = .16f)) {
                Icon(Icons.Rounded.Star, null, Modifier.padding(12.dp), tint = accent)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (active) "Deep Work Active" else "Start Deep Work", fontWeight = FontWeight.SemiBold, color = accent)
                    if (!premium && !active) {
                        Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = .16f)) {
                            Text("Pro", Modifier.padding(horizontal = 7.dp, vertical = 2.dp), color = accent, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text(if (active) "Return to your focus session." else "Silence distractions and focus.")
            }
            Text(">")
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeepWorkSetupSheet(
    linkedRule: EarnItRuleStore.Rule?,
    apps: List<EarnItRuleStore.LaunchableApp> = emptyList(),
    onDismiss: () -> Unit,
    onStart: (Long?) -> Unit
) {
    val context = LocalContext.current
    // 0 = 30 min, 1 = 1 hour, 2 = custom
    var choice by remember { mutableStateOf(0) }
    var customMinutes by remember { mutableStateOf(45) }
    var showDndRationale by remember { mutableStateOf(false) }
    val goalSeconds: Long = when (choice) {
        0 -> 1_800L
        1 -> 3_600L
        else -> customMinutes * 60L
    }
    fun start() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val prefs = context.getSharedPreferences("deep_work", 0)
        if (!manager.isNotificationPolicyAccessGranted && !prefs.getBoolean("dnd_rationale_seen", false)) {
            showDndRationale = true
        } else {
            onStart(goalSeconds)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text("Start Deep Work", style = MaterialTheme.typography.headlineSmall)
            Text(
                linkedRule?.let { "Do Not Disturb turns on and every app your rules lock stays blocked. Every 10 min of Deep Work earns ${it.rewardSecondsPerProductiveSecond} min." }
                    ?: "Do Not Disturb turns on and every app your rules lock stays blocked until you finish.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SectionLabel("Focus for")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("30 min", "1 hour", "Custom").forEachIndexed { index, label ->
                    PresetChip(text = label, selected = choice == index, onClick = { choice = index }, modifier = Modifier.weight(1f))
                }
            }
            if (choice == 2) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepperButton("−", enabled = customMinutes > 5) { customMinutes = (customMinutes - 5).coerceAtLeast(5) }
                    Text(
                        text = if (customMinutes >= 60 && customMinutes % 60 == 0) "${customMinutes / 60} hr" else if (customMinutes > 60) "${customMinutes / 60} hr ${customMinutes % 60} min" else "$customMinutes min",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    StepperButton("+", enabled = customMinutes < 240) { customMinutes = (customMinutes + 5).coerceAtMost(240) }
                }
            }
            PrimaryPillButton(text = "Start", onClick = { start() })
        }
    }
    if (showDndRationale) AlertDialog(
        onDismissRequest = { showDndRationale = false },
        title = { Text("Silence interruptions automatically") },
        text = { Text("Allow Do Not Disturb access so Deep Work can silence notifications, then restore your previous setting. Deep Work still works without it.") },
        confirmButton = {
            TextButton({
                context.getSharedPreferences("deep_work", 0).edit().putBoolean("dnd_rationale_seen", true).apply()
                showDndRationale = false
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }) { Text("Open settings") }
        },
        dismissButton = {
            TextButton({
                context.getSharedPreferences("deep_work", 0).edit().putBoolean("dnd_rationale_seen", true).apply()
                showDndRationale = false
                onStart(goalSeconds)
            }) { Text("Not now") }
        }
    )
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.headlineSmall,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        )
    }
}
@Composable fun DeepWorkScreen(session:DeepWorkSession,onActivated:()->Unit,onContinue:(Long)->Unit,onFinish:(Long)->Unit){
    val context=LocalContext.current;var ne by remember{mutableLongStateOf(SystemClock.elapsedRealtime())};var nw by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(session){while(true){delay(250);ne=SystemClock.elapsedRealtime();nw=System.currentTimeMillis()}}
    if(session.phase==DeepWorkPhase.Preparing&&ne>=session.preparationEndsElapsedRealtime)LaunchedEffect(Unit){onActivated()}
    val elapsed=session.elapsedSeconds(ne,nw);val phase=session.displayPhase(ne,nw);val remaining=session.goalSeconds?.let{(it-elapsed).coerceAtLeast(0)}
    val linkedRule=session.linkedRuleId?.let{EarnItRuleStore.findRule(context,it)};val rewardSeconds=linkedRule?.let{deepWorkRewardSeconds(eligibleDeepWorkSeconds(session,elapsed),it.rewardSecondsPerProductiveSecond)}?:0
    if(phase==DeepWorkPhase.GoalComplete)LaunchedEffect(session.sessionId){onFinish(eligibleDeepWorkSeconds(session,elapsed))}
    Box(Modifier.fillMaxSize().padding(28.dp),contentAlignment=Alignment.Center){Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(22.dp)){
        Icon(Icons.Rounded.Star,null,Modifier.size(72.dp));when(phase){
            DeepWorkPhase.Preparing->{Text("Starting Deep Work",style=MaterialTheme.typography.headlineMedium);Text("Put your phone down and focus",textAlign=TextAlign.Center);Text((((session.preparationEndsElapsedRealtime-ne)/1000)+1).coerceAtLeast(1).toString(),style=MaterialTheme.typography.displayLarge);Text(if(context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)"Do Not Disturb turning on…" else "Do Not Disturb access not granted")}
            DeepWorkPhase.Active->{Text("Deep Work Active");Text(formatDeepWorkDuration(remaining?:elapsed),style=MaterialTheme.typography.displayLarge);Text(if(remaining==null)"elapsed" else "remaining");if(linkedRule!=null){Text(formatDeepWorkEarnedClock(rewardSeconds),style=MaterialTheme.typography.displayMedium,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold);Text("Reward Time earned for ${linkedRule.displayName}",textAlign=TextAlign.Center,color=MaterialTheme.colorScheme.onSurfaceVariant)};OutlinedButton({onFinish(eligibleDeepWorkSeconds(session,elapsed))}){Text("End Session")}}
            DeepWorkPhase.GoalComplete->{Text("Goal Complete!",style=MaterialTheme.typography.headlineMedium);Text("Saving your Reward Time...",textAlign=TextAlign.Center)}
            else->Unit
        }
    }}
}
fun formatDeepWorkDuration(s0:Long):String{val s=s0.coerceAtLeast(0);val h=s/3600;val m=(s%3600)/60;val r=s%60;return if(h>0)"%d:%02d:%02d".format(h,m,r)else"%02d:%02d".format(m,r)}
