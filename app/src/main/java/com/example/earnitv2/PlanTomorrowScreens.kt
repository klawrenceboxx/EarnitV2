package com.kaleel.earnitv2

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import java.time.LocalDate

/** Fill and text for each activity, by its place in the list. */
private val ACTIVITY_COLORS = listOf(
    Color(0xFF4A2B26) to Color(0xFFFFC9C0),
    Color(0xFF4A3A1C) to Color(0xFFF3CF8B),
    Color(0xFF20381D) to Color(0xFFA5E398),
    Color(0xFF1B3040) to Color(0xFFA3D3F8),
    Color(0xFF332B40) to Color(0xFFD3C2F2)
)

internal fun activityColors(activities: List<String>, activity: String): Pair<Color, Color> {
    val index = activities.indexOf(activity).takeIf { it >= 0 } ?: (activity.hashCode() and Int.MAX_VALUE)
    return ACTIVITY_COLORS[index % ACTIVITY_COLORS.size]
}

data class PlanLockUiState(
    val title: String,
    val body: String,
    val plannedHalfHours: Int,
    val requiredHalfHours: Int
) {
    companion object {
        fun from(context: Context, blockedAppName: String?, planned: Int? = null): PlanLockUiState {
            val now = java.time.LocalDateTime.now()
            val overdue = PlanTomorrowStore.overdue(context, now)
            val target = PlanTomorrow.planningDay(overdue, now)
            val required = overdue?.requiredHalfHours ?: 1
            val due = planningTimeLabel(PlanTomorrowStore.settings(context).dueMinute)
            val isToday = target == now.toLocalDate()
            return PlanLockUiState(
                title = if (isToday) "Plan today first" else "Plan tomorrow first",
                body = "It was due at $due${if (isToday) " yesterday" else ""}. ${blockedAppName ?: "Everything"} opens again once " +
                    "${if (isToday) "today" else "tomorrow"} has ${PlanTomorrow.hoursLabel(required)} planned.",
                plannedHalfHours = planned ?: PlanTomorrowStore.draft(context, target).size,
                requiredHalfHours = required
            )
        }
    }
}

/** Shown over everything (with the apps that stay open), or over one app that a Rule locks. */
@Composable
internal fun PlanLockScreen(
    state: PlanLockUiState,
    onPlan: () -> Unit,
    onOpen: ((PlanLockAllowedApps.Shortcut) -> Unit)? = null,
    onNotNow: (() -> Unit)? = null
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
            ) {
                DrawableTile(R.drawable.ic_earnit_lock, MaterialTheme.colorScheme.primary, size = 56)
                Text(state.title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(state.body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RedesignCard {
                    PlanProgress(state.plannedHalfHours, state.requiredHalfHours)
                }
                PrimaryPillButton(text = if (state.plannedHalfHours > 0) "Finish my plan" else "Start my plan", onClick = onPlan)
            }
            if (onOpen != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Text(
                    "Still open",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanLockAllowedApps.Shortcut.entries.forEach { shortcut ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onOpen(shortcut) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(shortcut.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        }
                    }
                }
            }
            if (onNotNow != null) {
                TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
            }
        }
    }
}

@Composable
private fun PlanProgress(planned: Int, required: Int, trailing: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                "${PlanTomorrow.hoursLabel(planned).substringBefore(" ")} of ${PlanTomorrow.hoursLabel(required)} planned",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LinearProgressIndicator(
            progress = { (planned.toFloat() / required.coerceAtLeast(1)).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            gapSize = 0.dp,
            drawStopIndicator = {}
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun PlannerScreen(
    target: LocalDate,
    plan: DayPlan,
    activities: List<String>,
    requiredHalfHours: Int,
    openSlots: List<Int>,
    /** Null when nothing waits on this plan. */
    dueLabel: String?,
    /** Null when only one day can be planned right now. */
    planToday: Boolean?,
    onPlanTodayChange: (Boolean) -> Unit,
    dayBefore: DayPlan,
    onPlanChange: (DayPlan) -> Unit,
    onActivitiesChange: (List<String>) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit
) {
    /** Null means Clear. */
    var picked by rememberSaveable { mutableStateOf(activities.firstOrNull()) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val missing = (requiredHalfHours - plan.size).coerceAtLeast(0)
    val day = planDayName(target)

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowTopBar(
                    leftLabel = "Close",
                    onLeft = onClose,
                    rightText = if (dayBefore.isNotEmpty()) "Copy ${planDayName(target.minusDays(1))}" else null,
                    onRight = if (dayBefore.isNotEmpty()) ({ onPlanChange(PlanTomorrow.copyOnto(plan, dayBefore, openSlots)) }) else null
                )
                Text("Plan $day", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                if (planToday != null) {
                    SegmentedChoice(
                        options = listOf(true, false),
                        selected = planToday,
                        label = { if (it) "Today" else "Tomorrow" },
                        onSelect = onPlanTodayChange
                    )
                }
                if (dueLabel != null) {
                    PlanProgress(plan.size, requiredHalfHours, trailing = "Due $dueLabel")
                } else {
                    Text(
                        if (plan.isEmpty()) "Fill as much of the day as you like." else "${PlanTomorrow.hoursLabel(plan.size)} planned",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
            LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 20.dp)) {
                items(openSlots, key = { it }) { slot ->
                    HalfHourRow(slot, plan, activities) { onPlanChange(PlanTomorrow.toggle(plan, slot, picked)) }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Pick one, then tap the half hours it fills",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 152.dp).verticalScroll(rememberScrollState())
                    ) {
                        activities.forEach { activity ->
                            val (fill, text) = activityColors(activities, activity)
                            ActivityChip(
                                label = activity, fill = fill, text = text, selected = picked == activity,
                                modifier = Modifier.combinedClickable(
                                    onClickLabel = "Pick $activity",
                                    onLongClickLabel = "Remove $activity",
                                    onLongClick = { removing = activity },
                                    onClick = { picked = activity }
                                )
                            )
                        }
                        ActivityChip(
                            "Clear", Color.Transparent, MaterialTheme.colorScheme.onSurfaceVariant, selected = picked == null,
                            modifier = Modifier.clickable { picked = null }
                        )
                        if (activities.size < PlanTomorrow.MAX_ACTIVITIES) {
                            ActivityChip(
                                "+ New", Color.Transparent, MaterialTheme.colorScheme.primary, selected = false,
                                modifier = Modifier.clickable { adding = true }
                            )
                        }
                    }
                    PrimaryPillButton(
                        text = if (missing == 0) "Save plan"
                        else if (dueLabel == null) "Fill a half hour to save"
                        else "${PlanTomorrow.hoursLabel(missing).replace(" hour", " more hour")} to go",
                        onClick = onSave,
                        enabled = missing == 0
                    )
                }
            }
        }
    }
    if (adding) {
        NewActivityDialog(onDismiss = { adding = false }) { name ->
            adding = false
            val existing = activities.firstOrNull { it.equals(name, ignoreCase = true) }
            if (existing == null) onActivitiesChange(activities + name)
            picked = existing ?: name
        }
    }
    removing?.let { activity ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove $activity?") },
            text = { Text("It leaves this list. Half hours you already filled with it stay.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    if (picked == activity) picked = activities.firstOrNull { it != activity }
                    onActivitiesChange(activities - activity)
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun HalfHourRow(slot: Int, plan: DayPlan, activities: List<String>, onTap: () -> Unit) {
    val activity = plan[slot]
    val continues = activity != null && plan[slot - 1] == activity
    val continued = activity != null && plan[slot + 1] == activity
    val time = planningTimeLabel(slot * PlanTomorrow.HALF_HOUR)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onTap)
            .semantics { contentDescription = "$time, ${activity ?: "empty"}" }
    ) {
        Text(
            time,
            style = MaterialTheme.typography.bodySmall,
            color = if (slot % 2 == 0) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(68.dp).padding(top = 4.dp)
        )
        if (activity == null) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        } else {
            val (fill, text) = activityColors(activities, activity)
            val top = if (continues) 0.dp else 12.dp
            val bottom = if (continued) 0.dp else 12.dp
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(bottom = if (continued) 0.dp else 2.dp)
                    .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                    .background(fill)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (!continues) {
                    Text(activity, style = MaterialTheme.typography.titleSmall, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun ActivityChip(label: String, fill: Color, text: Color, selected: Boolean, modifier: Modifier) {
    val border = when {
        selected -> MaterialTheme.colorScheme.onSurface
        fill == Color.Transparent -> MaterialTheme.colorScheme.outline
        else -> fill
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(fill)
            .border(if (selected) 2.dp else 1.dp, border, CircleShape)
            .then(modifier)
            .heightIn(min = 44.dp)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = text, maxLines = 1)
    }
}

@Composable
private fun NewActivityDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val clean = PlanTomorrow.cleanActivity(name)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New activity") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= PlanTomorrow.MAX_ACTIVITY_LENGTH) name = it },
                placeholder = { Text("Edit reel") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onAdd(clean) }, enabled = clean.isNotEmpty()) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun PlanSavedScreen(
    target: LocalDate,
    plan: DayPlan,
    openedAgain: Boolean,
    /** What is left to plan after this, if anything. */
    stillDue: String?,
    onDone: () -> Unit,
    onEdit: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            DrawableTile(R.drawable.ic_earnit_check, MaterialTheme.colorScheme.tertiary, size = 64)
            Text("${planDayName(target)} is planned", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
            val start = plan.keys.minOrNull()?.let { "Your plan starts at ${planningTimeLabel(it * PlanTomorrow.HALF_HOUR)}." }.orEmpty()
            Text(
                listOfNotNull("Everything it locked is open again.".takeIf { openedAgain }, start.ifEmpty { null }, stillDue).joinToString(" "),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            PrimaryPillButton(text = "Done", onClick = onDone)
            TextButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Change something") }
        }
    }
}

@Composable
internal fun PlanTomorrowSettingsScreen(blockingReady: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var settings by remember { mutableStateOf(PlanTomorrowStore.settings(context)) }
    val locking = PlanTomorrowStore.lockingPlan(context) != null
    val strict = remember { CloudSync.strictModeProtecting(context) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        PlanTomorrowReminder.reschedule(context)
    }
    val save: (PlanTomorrowSettings) -> Unit = { updated ->
        PlanTomorrowStore.saveSettings(context, updated)
        settings = PlanTomorrowStore.settings(context)
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        FlowTopBar(leftLabel = "Settings", onLeft = onBack)
        ScreenHeadline("Plan My Tomorrow", "Plan your day the night before, in half hours.")
        if (locking) {
            RedesignCard(borderColor = MaterialTheme.colorScheme.primary) {
                Text("Finish your plan to change these settings.", style = MaterialTheme.typography.bodyLarge)
            }
        } else if (strict && settings.enabled && settings.ifMissed != PlanMissedAction.Remind) {
            RedesignCard(borderColor = MaterialTheme.colorScheme.primary) {
                Text("Strict Mode is on. You can make these stricter, not looser.", style = MaterialTheme.typography.bodyLarge)
            }
        }
        RedesignCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Plan every evening", style = MaterialTheme.typography.titleMedium)
                    Text("Follows your evening check-in", style = MaterialTheme.typography.bodyMedium, color = muted)
                }
                Switch(
                    checked = settings.enabled,
                    enabled = !locking,
                    onCheckedChange = { on ->
                        save(settings.copy(enabled = on))
                        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                        checkedThumbColor = MaterialTheme.colorScheme.onTertiary
                    )
                )
            }
        }
        RedesignCard {
            StepRow(
                title = "Plan due by",
                value = planningTimeLabel(settings.dueMinute),
                lessLabel = "Earlier",
                moreLabel = "Later",
                canLess = !locking && settings.dueMinute > PlanTomorrow.MIN_DUE_MINUTE,
                canMore = !locking && settings.dueMinute < PlanTomorrow.MAX_DUE_MINUTE,
                onStep = { save(settings.copy(dueMinute = settings.dueMinute + it * PlanTomorrow.DUE_STEP_MINUTES)) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            StepRow(
                title = "Counts as planned",
                value = PlanTomorrow.hoursLabel(settings.minimumHalfHours),
                lessLabel = "Fewer hours",
                moreLabel = "More hours",
                canLess = !locking && settings.minimumHalfHours > PlanTomorrow.MIN_HALF_HOURS,
                canMore = !locking && settings.minimumHalfHours < PlanTomorrow.MAX_HALF_HOURS,
                onStep = { save(settings.copy(minimumHalfHours = settings.minimumHalfHours + it * 2)) }
            )
        }
        RedesignCard {
            Text("If it isn't done by then", style = MaterialTheme.typography.titleMedium)
            MissedChoice("Remind me", "A nudge every 15 minutes", settings.ifMissed == PlanMissedAction.Remind, !locking) {
                save(settings.copy(ifMissed = PlanMissedAction.Remind))
            }
            MissedChoice("Keep my rule locked", "Apps in Complete to Unlock stay shut", settings.ifMissed == PlanMissedAction.LockRules, !locking) {
                save(settings.copy(ifMissed = PlanMissedAction.LockRules))
            }
            MissedChoice("Block everything", "Nothing else opens until the day is planned", settings.ifMissed == PlanMissedAction.BlockEverything, !locking) {
                save(settings.copy(ifMissed = PlanMissedAction.BlockEverything))
            }
            if (settings.ifMissed != PlanMissedAction.Remind && !blockingReady) {
                Text(
                    "EarnIt needs its accessibility permission before it can lock anything.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        RedesignCard {
            Text("Always allowed", style = MaterialTheme.typography.titleMedium)
            Text(
                "Phone, Messages, Clock, Maps, your home screen and phone settings open even when everything is blocked.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted
            )
        }
        SecondaryPillButton(
            text = "See today's plan",
            onClick = { context.startActivity(PlanDayActivity.intent(context)) }
        )
        SecondaryPillButton(
            text = "Open the planner",
            onClick = { context.startActivity(PlanTomorrowActivity.planIntent(context)) }
        )
        FooterNote("Changes made after today's deadline start tomorrow.")
    }
}

@Composable
private fun StepRow(
    title: String,
    value: String,
    lessLabel: String,
    moreLabel: String,
    canLess: Boolean,
    canMore: Boolean,
    onStep: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
        StepperCircle("−", lessLabel, canLess) { onStep(-1) }
        StepperCircle("+", moreLabel, canMore) { onStep(1) }
    }
}

@Composable
private fun MissedChoice(title: String, detail: String, selected: Boolean, enabled: Boolean, onPick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onPick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** On a Complete to Unlock Rule, when a missed plan locks Rules. */
@Composable
internal fun PlanTomorrowRuleSwitch(ruleId: String, settings: PlanTomorrowSettings) {
    val context = LocalContext.current
    var required by remember(ruleId) { mutableStateOf(PlanTomorrowStore.requiredByRule(context, ruleId)) }
    val strict = remember { CloudSync.strictModeProtecting(context) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Plan My Tomorrow", style = MaterialTheme.typography.titleSmall)
            Text(
                "Locks from ${planningTimeLabel(settings.dueMinute)} until your next day is planned." +
                    if (strict && required) " Strict Mode keeps this on." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = required,
            enabled = PlanTomorrowStore.lockingPlan(context) == null && !(strict && required),
            onCheckedChange = {
                PlanTomorrowStore.setRequiredByRule(context, ruleId, it)
                required = PlanTomorrowStore.requiredByRule(context, ruleId)
            }
        )
    }
}

private val previewPlan: DayPlan = mapOf(15 to "Meals", 16 to "Deep work", 17 to "Deep work", 18 to "Deep work", 21 to "Gym")

@Preview(showBackground = true)
@Composable
private fun PlannerScreenPreview() {
    EarnitV2Theme(darkTheme = true, dynamicColor = false) {
        PlannerScreen(LocalDate.of(2026, 12, 24), previewPlan, PlanTomorrow.DEFAULT_ACTIVITIES, 12,
            PlanTomorrow.SLOTS.toList(), "9:30 PM", false, {}, previewPlan, {}, {}, {}, {})
    }
}

@Preview(showBackground = true)
@Composable
private fun PlanLockScreenPreview() {
    EarnitV2Theme(darkTheme = true, dynamicColor = false) {
        PlanLockScreen(PlanLockUiState("Plan tomorrow first", "It was due at 9:30 PM.", 4, 12), onPlan = {}, onOpen = {})
    }
}
