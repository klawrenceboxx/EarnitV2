package com.kaleel.earnitv2

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime

internal data class TimeBlockEditorRequest(
    val date: LocalDate,
    val existingBlock: PlannedTimeBlock? = null,
    val initialTitle: String = "",
    val initialDurationMinutes: Int = 60,
    val initialCommitmentDate: LocalDate? = null,
    val commitmentAvailable: Boolean = false,
    val initialAccountabilityEnabled: Boolean = false,
    val initialFocusProtectionEnabled: Boolean = false
)

internal data class BlockTemplateEditorRequest(
    val existingTemplate: BlockTemplate? = null
)

@Composable
internal fun BfTodayPlanSection(
    blocks: List<PlannedTimeBlock>,
    templates: List<BlockTemplate>,
    notificationsReady: Boolean,
    preciseTimingReady: Boolean,
    onAddBlock: () -> Unit,
    onEditBlock: (PlannedTimeBlock) -> Unit,
    onUseTemplate: (BlockTemplate) -> Unit,
    onAddTemplate: () -> Unit,
    onEditTemplate: (BlockTemplate) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestPreciseTiming: () -> Unit,
    onCompleteBlock: (PlannedTimeBlock) -> Unit
) {
    BfCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Today's Plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "When will you do the work?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onAddBlock) { Text("Add block") }
        }

        if (blocks.isEmpty()) {
            Text(
                "No timeblocks yet. Give today's work a place to happen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            blocks.sortedWith(timeBlockComparator).forEachIndexed { index, block ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
                }
                BfTimeBlockRow(
                    block = block,
                    onClick = { onEditBlock(block) },
                    onComplete = { onCompleteBlock(block) }
                )
            }
        }

        if (blocks.any { it.accountabilityEnabled && it.status == TimeBlockStatus.Planned }) {
            if (!notificationsReady) {
                PlanningReadinessRow(
                    title = "Notifications are off",
                    supportingText = "Turn them on so EarnIt can deliver accountability check-ins.",
                    actionLabel = "Open settings",
                    onClick = onOpenNotificationSettings
                )
            } else if (!preciseTimingReady) {
                PlanningReadinessRow(
                    title = "Precise timing is off",
                    supportingText = "Android may delay check-ins unless Alarms & reminders access is allowed.",
                    actionLabel = "Allow",
                    onClick = onRequestPreciseTiming
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Reusable blocks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onAddTemplate) { Text("New") }
        }
        if (templates.isEmpty()) {
            Text(
                "Save common blocks here for faster planning.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            templates.forEach { template ->
                BfTemplateRow(
                    template = template,
                    onSchedule = { onUseTemplate(template) },
                    onEdit = { onEditTemplate(template) }
                )
            }
        }
    }
}

@Composable
private fun BfTimeBlockRow(
    block: PlannedTimeBlock,
    onClick: () -> Unit,
    onComplete: () -> Unit
) {
    val status = resolvedTimeBlockStatus(block)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "${planningTimeLabel(block.startMinute)}\n${planningTimeLabel(block.endMinute)}",
            modifier = Modifier.width(56.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(block.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            val details = buildList {
                add(timeBlockStatusLabel(block, status))
                if (block.commitmentDate == block.date) add("Today's commitment")
                if (block.accountabilityEnabled) add("Accountability on")
                if (block.focusProtectionEnabled) add("Focus protected")
            }
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (status == TimeBlockStatus.Active) {
            TextButton(onClick = onComplete) { Text("Finish") }
        } else {
            Text("Edit", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PlanningReadinessRow(
    title: String,
    supportingText: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primary.copy(alpha = .08f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .28f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onClick) { Text(actionLabel) }
        }
    }
}

@Composable
private fun BfTemplateRow(
    template: BlockTemplate,
    onSchedule: () -> Unit,
    onEdit: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .3f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onSchedule).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(template.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    buildList {
                        add("${template.defaultDurationMinutes} min")
                        if (template.accountabilityEnabled) add("Accountability on")
                        if (template.focusProtectionEnabled) add("Focus protected")
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onEdit) { Text("Edit") }
        }
    }
}

@Composable
internal fun TimeBlockEditorDialog(
    request: TimeBlockEditorRequest,
    onDismiss: () -> Unit,
    onSave: (PlannedTimeBlock, saveAsTemplate: Boolean) -> Unit,
    onDelete: ((PlannedTimeBlock) -> Unit)? = null
) {
    val context = LocalContext.current
    val existing = request.existingBlock
    val lifecycleLocked = existing?.status == TimeBlockStatus.Active
    val canUseProtection = FeatureAccessPolicy.current(context).canUse(PremiumFeature.DeepWork)
    val initialDuration = existing?.let { it.endMinute - it.startMinute }
        ?: request.initialDurationMinutes.coerceIn(1, 1440)
    val initialStart = existing?.startMinute
        ?: if (initialDuration == 1440) 0 else nextPlanningStartMinute(LocalTime.now())
    var title by remember(request) { mutableStateOf(existing?.title ?: request.initialTitle) }
    var startMinute by remember(request) { mutableStateOf(initialStart) }
    var endMinute by remember(request) {
        mutableStateOf(existing?.endMinute ?: (initialStart + initialDuration).coerceAtMost(1440))
    }
    var linkedToCommitment by remember(request) {
        mutableStateOf(existing?.commitmentDate == request.date || request.initialCommitmentDate == request.date)
    }
    var accountabilityEnabled by remember(request) {
        mutableStateOf(existing?.accountabilityEnabled ?: request.initialAccountabilityEnabled)
    }
    var focusProtectionEnabled by remember(request) {
        mutableStateOf(existing?.focusProtectionEnabled ?: request.initialFocusProtectionEnabled)
    }
    var saveAsTemplate by remember(request) { mutableStateOf(false) }
    var showStartPicker by remember(request) { mutableStateOf(false) }
    var showEndPicker by remember(request) { mutableStateOf(false) }
    val timeIsValid = startMinute in 0..1439 && endMinute in 1..1440 && endMinute > startMinute

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add timeblock" else "Edit timeblock") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (!lifecycleLocked && it.length <= 160) title = it },
                    label = { Text("Block title") },
                    placeholder = { Text("Deep Work") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2,
                    enabled = !lifecycleLocked
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showStartPicker = true },
                        modifier = Modifier.weight(1f),
                        enabled = !lifecycleLocked
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("Start", style = MaterialTheme.typography.labelSmall)
                            Text(planningTimeLabel(startMinute))
                        }
                    }
                    OutlinedButton(
                        onClick = { showEndPicker = true },
                        modifier = Modifier.weight(1f),
                        enabled = !lifecycleLocked
                    ) {
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("End", style = MaterialTheme.typography.labelSmall)
                            Text(planningTimeLabel(endMinute))
                        }
                    }
                }
                if (!timeIsValid) {
                    Text(
                        "End time must be after start time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (request.commitmentAvailable) {
                    PlanningSwitchRow(
                        label = "Today's commitment",
                        supportingText = "Connect this block to what you committed to today.",
                        checked = linkedToCommitment,
                        onCheckedChange = { linkedToCommitment = it }
                    )
                }
                PlanningSwitchRow(
                    label = "Accountability",
                    supportingText = "EarnIt will check in when this block begins.",
                    checked = accountabilityEnabled,
                    enabled = !lifecycleLocked,
                    onCheckedChange = {
                        accountabilityEnabled = it
                        if (!it) focusProtectionEnabled = false
                    }
                )
                if (accountabilityEnabled) {
                    PlanningSwitchRow(
                        label = "Block distracting apps",
                        supportingText = if (canUseProtection) {
                            "Uses your existing Deep Work blocked apps and Do Not Disturb settings."
                        } else {
                            "Deep Work protection is included with Pro."
                        },
                        checked = focusProtectionEnabled,
                        enabled = !lifecycleLocked && canUseProtection,
                        onCheckedChange = { focusProtectionEnabled = it }
                    )
                }
                if (existing == null) {
                    PlanningSwitchRow(
                        label = "Save as reusable block",
                        supportingText = "Keep the title, duration, and protection settings.",
                        checked = saveAsTemplate,
                        onCheckedChange = { saveAsTemplate = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && timeIsValid,
                onClick = {
                    onSave(
                        PlannedTimeBlock(
                            id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                            date = request.date,
                            title = title,
                            startMinute = startMinute,
                            endMinute = endMinute,
                            commitmentDate = request.date.takeIf { linkedToCommitment },
                            accountabilityEnabled = accountabilityEnabled,
                            createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
                            status = existing?.status ?: TimeBlockStatus.Planned,
                            actualStartAtMillis = existing?.actualStartAtMillis,
                            actualEndAtMillis = existing?.actualEndAtMillis,
                            skippedAtMillis = existing?.skippedAtMillis,
                            snoozedUntilMillis = existing?.snoozedUntilMillis,
                            lastInterventionAtMillis = existing?.lastInterventionAtMillis,
                            focusProtectionEnabled = focusProtectionEnabled,
                            linkedDeepWorkSessionId = existing?.linkedDeepWorkSessionId,
                            ownsDeepWorkSession = existing?.ownsDeepWorkSession ?: false,
                            lastEndInterventionAtMillis = existing?.lastEndInterventionAtMillis
                        ),
                        saveAsTemplate
                    )
                }
            ) { Text("Save block") }
        },
        dismissButton = {
            Row {
                if (existing != null && onDelete != null) {
                    TextButton(onClick = { onDelete(existing) }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showStartPicker) {
        BfTimePickerDialog(
            initialHour = startMinute / 60,
            initialMinute = startMinute % 60,
            onDismiss = { showStartPicker = false },
            onConfirm = { hour, minute ->
                val duration = (endMinute - startMinute).coerceAtLeast(1)
                startMinute = hour * 60 + minute
                endMinute = (startMinute + duration).coerceAtMost(1440)
                showStartPicker = false
            }
        )
    }
    if (showEndPicker) {
        BfTimePickerDialog(
            initialHour = if (endMinute == 1440) 0 else endMinute / 60,
            initialMinute = if (endMinute == 1440) 0 else endMinute % 60,
            onDismiss = { showEndPicker = false },
            onConfirm = { hour, minute ->
                endMinute = (hour * 60 + minute).let { if (it == 0) 1440 else it }
                showEndPicker = false
            }
        )
    }
}

@Composable
internal fun BlockTemplateEditorDialog(
    request: BlockTemplateEditorRequest,
    onDismiss: () -> Unit,
    onSave: (BlockTemplate) -> Unit,
    onDelete: ((BlockTemplate) -> Unit)? = null
) {
    val existing = request.existingTemplate
    var title by remember(request) { mutableStateOf(existing?.title.orEmpty()) }
    var duration by remember(request) { mutableStateOf(existing?.defaultDurationMinutes?.toString() ?: "60") }
    var accountabilityEnabled by remember(request) { mutableStateOf(existing?.accountabilityEnabled ?: false) }
    var focusProtectionEnabled by remember(request) {
        mutableStateOf(existing?.focusProtectionEnabled ?: false)
    }
    val context = LocalContext.current
    val canUseProtection = FeatureAccessPolicy.current(context).canUse(PremiumFeature.DeepWork)
    val durationMinutes = duration.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New reusable block" else "Edit reusable block") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 160) title = it },
                    label = { Text("Name") },
                    placeholder = { Text("Reading") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
                OutlinedTextField(
                    value = duration,
                    onValueChange = { duration = it.filter(Char::isDigit).take(4) },
                    label = { Text("Default duration (minutes)") },
                    modifier = Modifier.fillMaxWidth()
                )
                PlanningSwitchRow(
                    label = "Accountability",
                    supportingText = "Use this setting whenever the block is added.",
                    checked = accountabilityEnabled,
                    onCheckedChange = {
                        accountabilityEnabled = it
                        if (!it) focusProtectionEnabled = false
                    }
                )
                if (accountabilityEnabled) {
                    PlanningSwitchRow(
                        label = "Block distracting apps",
                        supportingText = if (canUseProtection) {
                            "Start with your existing Deep Work protection settings."
                        } else {
                            "Deep Work protection is included with Pro."
                        },
                        checked = focusProtectionEnabled,
                        enabled = canUseProtection,
                        onCheckedChange = { focusProtectionEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && durationMinutes != null && durationMinutes in 1..1440,
                onClick = {
                    onSave(
                        BlockTemplate(
                            id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                            title = title,
                            defaultDurationMinutes = durationMinutes ?: 60,
                            accountabilityEnabled = accountabilityEnabled,
                            createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
                            focusProtectionEnabled = focusProtectionEnabled
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (existing != null && onDelete != null) {
                    TextButton(onClick = { onDelete(existing) }) { Text("Delete") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun PlanningSwitchRow(
    label: String,
    supportingText: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange.takeIf { enabled },
            enabled = enabled
        )
    }
}

internal fun nextPlanningStartMinute(now: LocalTime): Int {
    val currentMinute = now.hour * 60 + now.minute
    return (((currentMinute + 29) / 30) * 30).coerceAtMost(1410)
}

internal fun planningTimeLabel(minuteOfDay: Int): String {
    if (minuteOfDay == 1440) return "24:00"
    val normalized = minuteOfDay.coerceIn(0, 1439)
    return "%02d:%02d".format(normalized / 60, normalized % 60)
}

internal fun timeBlockStatusLabel(
    block: PlannedTimeBlock,
    status: TimeBlockStatus = resolvedTimeBlockStatus(block)
): String = when (status) {
    TimeBlockStatus.Planned -> block.snoozedUntilMillis?.let { snoozedUntil ->
        val localTime = java.time.Instant.ofEpochMilli(snoozedUntil)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalTime()
        "Snoozed until ${planningTimeLabel(localTime.hour * 60 + localTime.minute)}"
    } ?: "Planned"
    TimeBlockStatus.Active -> "In progress"
    TimeBlockStatus.Completed -> "Completed"
    TimeBlockStatus.Skipped -> "Skipped"
    TimeBlockStatus.Missed -> "Missed"
}
