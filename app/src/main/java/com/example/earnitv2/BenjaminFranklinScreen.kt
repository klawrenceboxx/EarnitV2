package com.kaleel.earnitv2

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val BfGreen = Color(0xFF79C957)
private val BfAmber = Color(0xFFFFA33D)
private val BfGray = Color(0xFF9E9E9E)

private enum class GoalDialogType { Monthly, Weekly }

// ─── Dashboard ───────────────────────────────────────────────────────────────

@Composable
fun BenjaminFranklinDashboard(
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    val currentMonth = YearMonth.from(today)
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    val checkNotificationsReady = {
        val channelReady = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            notificationManager.getNotificationChannel(BenjaminFranklinReceiver.ACCOUNTABILITY_CHANNEL_ID)
                ?.importance != NotificationManager.IMPORTANCE_NONE
        notificationManager.areNotificationsEnabled() && channelReady &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    var todayCommitment by remember { mutableStateOf(BenjaminFranklinStore.today(context)) }
    var monthlyGoal by remember { mutableStateOf(BenjaminFranklinStore.getMonthlyGoal(context, currentMonth)) }
    var weeklyGoal by remember { mutableStateOf(BenjaminFranklinStore.getWeeklyGoal(context, today)) }
    var todayTimeBlocks by remember { mutableStateOf(BenjaminFranklinStore.getTimeBlocks(context, today)) }
    var blockTemplates by remember { mutableStateOf(BenjaminFranklinStore.getBlockTemplates(context)) }
    var notificationsReady by remember { mutableStateOf(checkNotificationsReady()) }
    var preciseTimingReady by remember {
        mutableStateOf(BenjaminFranklinNotificationScheduler.canSchedulePreciseInterventions(context))
    }
    var reminders by remember { mutableStateOf(BenjaminFranklinStore.getReminderPreferences(context)) }
    var goalDialogType by remember { mutableStateOf<GoalDialogType?>(null) }
    var timeBlockEditorRequest by remember { mutableStateOf<TimeBlockEditorRequest?>(null) }
    var templateEditorRequest by remember { mutableStateOf<BlockTemplateEditorRequest?>(null) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var showSetCommitmentDialog by remember { mutableStateOf(false) }
    var showMorningTimePicker by remember { mutableStateOf(false) }
    var showEveningTimePicker by remember { mutableStateOf(false) }
    var pendingReminderUpdate by remember { mutableStateOf<BfReminderPreferences?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, today) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                todayCommitment = BenjaminFranklinStore.today(context)
                todayTimeBlocks = BenjaminFranklinStore.getTimeBlocks(context, today)
                blockTemplates = BenjaminFranklinStore.getBlockTemplates(context)
                notificationsReady = checkNotificationsReady()
                preciseTimingReady = BenjaminFranklinNotificationScheduler
                    .canSchedulePreciseInterventions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Android 13+ requires POST_NOTIFICATIONS at runtime. The launcher result applies the pending
    // preference update if granted, or reverts the switch state if denied.
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        val pending = pendingReminderUpdate ?: return@rememberLauncherForActivityResult
        pendingReminderUpdate = null
        if (isGranted) {
            BenjaminFranklinStore.saveReminderPreferences(context, pending)
            BenjaminFranklinNotificationScheduler.rescheduleAll(context)
            reminders = pending
        } else {
            // Permission denied: revert the optimistic switch state. The evening check-in still
            // works without notifications, because it also asks on the block screen.
            val allowed = BenjaminFranklinStore.getReminderPreferences(context)
                .copy(eveningEnabled = pending.eveningEnabled)
            BenjaminFranklinStore.saveReminderPreferences(context, allowed)
            BenjaminFranklinNotificationScheduler.rescheduleAll(context)
            reminders = allowed
        }
    }
    val applyReminderToggle: (BfReminderPreferences, Boolean) -> Unit = { updated, isEnabling ->
        if (isEnabling &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) {
            reminders = updated  // Optimistic UI — switch shows ON while requesting
            pendingReminderUpdate = updated
            notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            reminders = updated
            BenjaminFranklinStore.saveReminderPreferences(context, updated)
            BenjaminFranklinNotificationScheduler.rescheduleAll(context)
        }
    }

    // Milestone notifications fire automatically (no toggle), so we request POST_NOTIFICATIONS
    // proactively here. If the user grants via this path, both milestones and BF reminders work.
    // If they dismiss, milestone notifications are silently skipped until permission is granted
    // through the reminder toggle path. LaunchedEffect(Unit) fires once per composition entry.
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val history = remember {
        (0..59).mapNotNull { BenjaminFranklinStore.get(context, today.minusDays(it.toLong())) }
    }
    val streak = bfStreak(history, today)

    BackHandler(onBack = onBack)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onBack,
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
            Text(
                "Benjamin Franklin Mode",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Month → Week context
        BfCard {
            BfGoalRow(
                label = "Month",
                goal = monthlyGoal?.goal,
                emptyLabel = "Set this month's goal",
                onClick = { goalDialogType = GoalDialogType.Monthly }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            BfGoalRow(
                label = "Week",
                goal = weeklyGoal?.goal,
                emptyLabel = "Set this week's goal",
                onClick = { goalDialogType = GoalDialogType.Weekly }
            )
        }

        // Today's commitment remains the primary action and focus.
        BfCard {
            Text(
                "Today",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (todayCommitment != null) {
                val c = todayCommitment!!
                Text(
                    c.commitment,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
                c.importance?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val (label, color) = statusPresentation(c.completionStatus)
                    Surface(color = color.copy(alpha = .12f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            label,
                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (c.completionStatus == CompletionStatus.Pending) {
                        TextButton(onClick = { showReviewDialog = true }) { Text("Review") }
                    }
                }
                if (todayTimeBlocks.none { it.commitmentDate == today }) {
                    OutlinedButton(
                        onClick = {
                            timeBlockEditorRequest = TimeBlockEditorRequest(
                                date = today,
                                initialTitle = c.commitment,
                                initialDurationMinutes = c.estimatedMinutes,
                                initialCommitmentDate = today,
                                commitmentAvailable = true
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Schedule it") }
                }
            } else {
                Text(
                    "No commitment set today.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Button(onClick = { showSetCommitmentDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Set today's commitment")
                }
            }
        }

        BfTodayPlanSection(
            blocks = todayTimeBlocks,
            templates = blockTemplates,
            notificationsReady = notificationsReady,
            preciseTimingReady = preciseTimingReady,
            onAddBlock = {
                timeBlockEditorRequest = TimeBlockEditorRequest(
                    date = today,
                    commitmentAvailable = todayCommitment != null
                )
            },
            onEditBlock = { block ->
                timeBlockEditorRequest = TimeBlockEditorRequest(
                    date = today,
                    existingBlock = block,
                    commitmentAvailable = todayCommitment != null
                )
            },
            onUseTemplate = { template ->
                timeBlockEditorRequest = TimeBlockEditorRequest(
                    date = today,
                    initialTitle = template.title,
                    initialDurationMinutes = template.defaultDurationMinutes,
                    commitmentAvailable = todayCommitment != null,
                    initialAccountabilityEnabled = template.accountabilityEnabled,
                    initialFocusProtectionEnabled = template.focusProtectionEnabled
                )
            },
            onAddTemplate = { templateEditorRequest = BlockTemplateEditorRequest() },
            onEditTemplate = { template ->
                templateEditorRequest = BlockTemplateEditorRequest(existingTemplate = template)
            },
            onOpenNotificationSettings = {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
            },
            onRequestPreciseTiming = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
            },
            onCompleteBlock = { block ->
                PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)
                todayTimeBlocks = BenjaminFranklinStore.getTimeBlocks(context, today)
            }
        )

        // Streak
        BfStreakCard(streak)

        // Reminders
        BfCard {
            Text(
                "Reminders",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            BfReminderRow(
                label = "Morning reminder",
                subtitle = "Set your commitment before the day starts",
                enabled = reminders.morningEnabled,
                time = bfTimeLabel(reminders.morningHour, reminders.morningMinute),
                onToggle = { enabled ->
                    applyReminderToggle(reminders.copy(morningEnabled = enabled), enabled)
                },
                onEditTime = { showMorningTimePicker = true }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
            BfReminderRow(
                label = "Evening check-in",
                subtitle = "Asks if you did what you said. Rules that need a commitment stay locked until you answer.",
                enabled = reminders.eveningEnabled,
                time = bfTimeLabel(reminders.eveningHour, reminders.eveningMinute),
                onToggle = { enabled ->
                    applyReminderToggle(reminders.copy(eveningEnabled = enabled), enabled)
                },
                onEditTime = { showEveningTimePicker = true }
            )
        }

        // History link
        Card(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenHistory),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Commitment History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Calendar view of all past commitments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("›", modifier = Modifier.clearAndSetSemantics { }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
            }
        }
    }

    if (showReviewDialog) {
        todayCommitment?.let { c ->
            CommitmentReviewDialog(
                commitment = c,
                timeBlocks = todayTimeBlocks,
                onDismiss = { showReviewDialog = false },
                onSave = { completed, reflection ->
                    BenjaminFranklinStore.reviewToday(context, completed, reflection)
                    todayCommitment = BenjaminFranklinStore.today(context)
                    showReviewDialog = false
                }
            )
        }
    }

    if (showSetCommitmentDialog) {
        SetCommitmentDialog(
            monthlyGoal = monthlyGoal?.goal,
            weeklyGoal = weeklyGoal?.goal,
            onDismiss = { showSetCommitmentDialog = false },
            onSave = { commitment, minutes, importance ->
                BenjaminFranklinStore.saveToday(context, commitment, minutes, importance)
                todayCommitment = BenjaminFranklinStore.today(context)
                showSetCommitmentDialog = false
            }
        )
    }

    goalDialogType?.let { type ->
        val isMonthly = type == GoalDialogType.Monthly
        val existingGoal = if (isMonthly) monthlyGoal?.goal else weeklyGoal?.goal
        GoalEditDialog(
            periodLabel = if (isMonthly) "monthly" else "weekly",
            existingGoal = existingGoal,
            onDismiss = { goalDialogType = null },
            onSave = { goal ->
                if (isMonthly) {
                    BenjaminFranklinStore.saveMonthlyGoal(context, currentMonth, goal)
                    monthlyGoal = BenjaminFranklinStore.getMonthlyGoal(context, currentMonth)
                } else {
                    BenjaminFranklinStore.saveWeeklyGoal(context, today, goal)
                    weeklyGoal = BenjaminFranklinStore.getWeeklyGoal(context, today)
                }
                goalDialogType = null
            },
            onClear = {
                if (isMonthly) {
                    BenjaminFranklinStore.clearMonthlyGoal(context, currentMonth)
                    monthlyGoal = null
                } else {
                    BenjaminFranklinStore.clearWeeklyGoal(context, today)
                    weeklyGoal = null
                }
                goalDialogType = null
            }
        )
    }

    timeBlockEditorRequest?.let { request ->
        TimeBlockEditorDialog(
            request = request,
            onDismiss = { timeBlockEditorRequest = null },
            onSave = { block, saveAsTemplate ->
                val existing = request.existingBlock
                val scheduleChanged = existing != null && (
                    existing.date != block.date ||
                        existing.startMinute != block.startMinute ||
                        existing.endMinute != block.endMinute ||
                        existing.accountabilityEnabled != block.accountabilityEnabled ||
                        existing.focusProtectionEnabled != block.focusProtectionEnabled
                    )
                val blockToSave = if (scheduleChanged && block.status == TimeBlockStatus.Planned) {
                    block.copy(snoozedUntilMillis = null, lastInterventionAtMillis = null)
                } else {
                    block
                }
                if (BenjaminFranklinStore.saveTimeBlock(context, blockToSave)) {
                    if (scheduleChanged) {
                        BenjaminFranklinReceiver.cancelTimeBlockNotification(context, blockToSave.id)
                    }
                    BenjaminFranklinNotificationScheduler.scheduleTimeBlock(context, blockToSave)
                    todayTimeBlocks = BenjaminFranklinStore.getTimeBlocks(context, today)
                    if (saveAsTemplate) {
                        BenjaminFranklinStore.saveBlockTemplate(
                            context,
                            BlockTemplate(
                                id = java.util.UUID.randomUUID().toString(),
                                title = blockToSave.title,
                                defaultDurationMinutes = blockToSave.endMinute - blockToSave.startMinute,
                                accountabilityEnabled = blockToSave.accountabilityEnabled,
                                createdAtMillis = System.currentTimeMillis(),
                                focusProtectionEnabled = blockToSave.focusProtectionEnabled
                            )
                        )
                        blockTemplates = BenjaminFranklinStore.getBlockTemplates(context)
                    }
                    timeBlockEditorRequest = null
                }
            },
            onDelete = { block ->
                if (block.status == TimeBlockStatus.Active) {
                    PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)
                }
                BenjaminFranklinNotificationScheduler.cancelTimeBlock(context, block)
                BenjaminFranklinStore.deleteTimeBlock(context, block.date, block.id)
                todayTimeBlocks = BenjaminFranklinStore.getTimeBlocks(context, today)
                timeBlockEditorRequest = null
            }
        )
    }

    templateEditorRequest?.let { request ->
        BlockTemplateEditorDialog(
            request = request,
            onDismiss = { templateEditorRequest = null },
            onSave = { template ->
                if (BenjaminFranklinStore.saveBlockTemplate(context, template)) {
                    blockTemplates = BenjaminFranklinStore.getBlockTemplates(context)
                    templateEditorRequest = null
                }
            },
            onDelete = { template ->
                BenjaminFranklinStore.deleteBlockTemplate(context, template.id)
                blockTemplates = BenjaminFranklinStore.getBlockTemplates(context)
                templateEditorRequest = null
            }
        )
    }

    if (showMorningTimePicker) {
        BfTimePickerDialog(
            initialHour = reminders.morningHour,
            initialMinute = reminders.morningMinute,
            onDismiss = { showMorningTimePicker = false },
            onConfirm = { h, m ->
                val updated = reminders.copy(morningHour = h, morningMinute = m)
                reminders = updated
                BenjaminFranklinStore.saveReminderPreferences(context, updated)
                if (updated.morningEnabled) BenjaminFranklinNotificationScheduler.scheduleMorning(context, updated)
                showMorningTimePicker = false
            }
        )
    }

    if (showEveningTimePicker) {
        BfTimePickerDialog(
            initialHour = reminders.eveningHour,
            initialMinute = reminders.eveningMinute,
            onDismiss = { showEveningTimePicker = false },
            onConfirm = { h, m ->
                val updated = reminders.copy(eveningHour = h, eveningMinute = m)
                reminders = updated
                BenjaminFranklinStore.saveReminderPreferences(context, updated)
                if (updated.eveningEnabled) BenjaminFranklinNotificationScheduler.scheduleEvening(context, updated)
                showEveningTimePicker = false
            }
        )
    }
}

// ─── Calendar history ────────────────────────────────────────────────────────

@Composable
fun BenjaminFranklinCalendarScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var selectedDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var displayMonth by rememberSaveable { mutableStateOf(YearMonth.from(today)) }

    BackHandler(onBack = onBack)
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("‹", style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                "Commitment History",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Streak card
        val history = remember(displayMonth) {
            (0..59).mapNotNull { BenjaminFranklinStore.get(context, today.minusDays(it.toLong())) }
        }
        BfStreakCard(bfStreak(history, today))

        // Month navigation
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(0.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Month header
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = { displayMonth = displayMonth.minusMonths(1) }) {
                        Text("‹", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        displayMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(
                        onClick = { displayMonth = displayMonth.plusMonths(1) },
                        enabled = displayMonth.isBefore(YearMonth.from(today))
                    ) {
                        Text(
                            "›",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (displayMonth.isBefore(YearMonth.from(today)))
                                MaterialTheme.colorScheme.onSurface
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)
                        )
                    }
                }

                // Day-of-week headers (Mon–Sun)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("M", "T", "W", "T", "F", "S", "S").forEach { day ->
                        Text(
                            day,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Calendar grid
                val firstOfMonth = displayMonth.atDay(1)
                // offset: Mon=0, Tue=1, ... Sun=6
                val startOffset = (firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
                val daysInMonth = displayMonth.lengthOfMonth()
                val totalCells = startOffset + daysInMonth
                val rows = (totalCells + 6) / 7

                for (row in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val dayNumber = cellIndex - startOffset + 1
                            if (dayNumber < 1 || dayNumber > daysInMonth) {
                                Box(Modifier.weight(1f).aspectRatio(1f))
                            } else {
                                val date = displayMonth.atDay(dayNumber)
                                val isFuture = date.isAfter(today)
                                val commitment = if (!isFuture) BenjaminFranklinStore.get(context, date) else null
                                val isSelected = date == selectedDate
                                CalendarDayCell(
                                    day = dayNumber,
                                    isToday = date == today,
                                    isSelected = isSelected,
                                    isFuture = isFuture,
                                    commitment = commitment,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        selectedDate = if (isSelected) null else date
                                    }
                                )
                            }
                        }
                    }
                }

                // Legend
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    listOf(
                        "Completed" to BfGreen,
                        "Missed" to MaterialTheme.colorScheme.error,
                        "Not reviewed" to BfGray,
                        "Pending" to BfAmber
                    ).forEach { (label, color) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(8.dp).background(color, CircleShape))
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Day detail
        selectedDate?.let { date ->
            val commitment = BenjaminFranklinStore.get(context, date)
            BfDayDetail(
                date = date,
                commitment = commitment,
                timeBlocks = BenjaminFranklinStore.getTimeBlocks(context, date),
                isToday = date == today
            )
        }
    }
}

@Composable
private fun CalendarDayCell(
    day: Int,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    commitment: DailyCommitment?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val dotColor = when (commitment?.completionStatus) {
        CompletionStatus.Completed -> BfGreen
        CompletionStatus.Missed -> MaterialTheme.colorScheme.error
        CompletionStatus.NotReviewed -> BfGray
        CompletionStatus.Pending -> BfAmber
        null -> Color.Transparent
    }
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        isToday -> MaterialTheme.colorScheme.surfaceVariant
        else -> Color.Transparent
    }
    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .then(if (!isFuture) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            day.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = if (isFuture) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .38f)
                    else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
        )
        Box(Modifier.size(6.dp).background(dotColor, CircleShape))
    }
}

@Composable
private fun BfDayDetail(
    date: LocalDate,
    commitment: DailyCommitment?,
    timeBlocks: List<PlannedTimeBlock>,
    isToday: Boolean
) {
    BfCard {
        Text(
            bfDateLabel(date),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (commitment == null) {
            Text(
                "No commitment was set.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(commitment.commitment, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            commitment.importance?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val (label, color) = statusPresentation(commitment.completionStatus)
                Surface(color = color.copy(alpha = .12f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        label,
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = color,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    "~${commitment.estimatedMinutes}m",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            commitment.reflection?.let { reflection ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                Text("\"$reflection\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (timeBlocks.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
            Text("Planned blocks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            timeBlocks.sortedWith(timeBlockComparator).forEach { block ->
                BfBlockOutcomeRow(block)
            }
        }
    }
}

// ─── Legacy list history (kept for EarnItRuleDetail compatibility) ─────────────

@Composable
fun BenjaminFranklinHistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BenjaminFranklinCalendarScreen(onBack = onBack, modifier = modifier)
}

// ─── Dialogs ─────────────────────────────────────────────────────────────────

@Composable
fun CommitmentReviewDialog(
    commitment: DailyCommitment,
    timeBlocks: List<PlannedTimeBlock> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (completed: Boolean, reflection: String?) -> Unit
) {
    var completed by remember { mutableStateOf(true) }
    var reflection by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review today's commitment") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("What good have I done today?", style = MaterialTheme.typography.titleSmall)
                Text(commitment.commitment, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = completed, onClick = { completed = true }, label = { Text("Completed") }, modifier = Modifier.weight(1f))
                    FilterChip(selected = !completed, onClick = { completed = false }, label = { Text("Missed") }, modifier = Modifier.weight(1f))
                }
                if (timeBlocks.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    Text("Today's plan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    timeBlocks.sortedWith(timeBlockComparator).forEach { block ->
                        BfBlockOutcomeRow(block)
                    }
                }
                OutlinedTextField(
                    value = reflection,
                    onValueChange = { if (it.length <= 500) reflection = it },
                    label = { Text("Reflection (optional)") },
                    placeholder = { Text("What did you learn or notice?") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(completed, reflection.trim().takeIf { it.isNotBlank() }) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SetCommitmentDialog(
    monthlyGoal: String?,
    weeklyGoal: String?,
    onDismiss: () -> Unit,
    onSave: (commitment: String, estimatedMinutes: Int, importance: String?) -> Unit
) {
    var commitment by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("60") }
    var importance by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set today's commitment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BfGoalContext(monthlyGoal = monthlyGoal, weeklyGoal = weeklyGoal)
                Text(
                    "What good shall I do today?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = commitment,
                    onValueChange = { commitment = it },
                    label = { Text("Today's commitment") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it.filter(Char::isDigit) },
                    label = { Text("Estimated duration (minutes)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = importance,
                    onValueChange = { importance = it },
                    label = { Text("Why is this important? (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(commitment.trim(), minutes.toIntOrNull() ?: 60, importance.trim().takeIf { it.isNotBlank() }) },
                enabled = commitment.isNotBlank() && (minutes.toIntOrNull() ?: 0) > 0
            ) { Text("Set commitment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BfBlockOutcomeRow(block: PlannedTimeBlock) {
    val status = resolvedTimeBlockStatus(block)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "${planningTimeLabel(block.startMinute)}–${planningTimeLabel(block.endMinute)}",
            modifier = Modifier.width(128.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(block.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                timeBlockStatusLabel(block, status),
                style = MaterialTheme.typography.labelSmall,
                color = when (status) {
                    TimeBlockStatus.Completed -> BfGreen
                    TimeBlockStatus.Skipped, TimeBlockStatus.Missed -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun GoalEditDialog(
    periodLabel: String,
    existingGoal: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onClear: () -> Unit
) {
    var goal by remember(existingGoal) { mutableStateOf(existingGoal.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existingGoal == null) "Set $periodLabel goal" else "Edit $periodLabel goal")
        },
        text = {
            OutlinedTextField(
                value = goal,
                onValueChange = { if (it.length <= 200) goal = it },
                label = { Text("${periodLabel.replaceFirstChar(Char::uppercase)} goal") },
                placeholder = {
                    Text(if (periodLabel == "monthly") "Launch EarnIt MVP" else "Finish onboarding + landing page")
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )
        },
        confirmButton = {
            Button(onClick = { onSave(goal) }, enabled = goal.isNotBlank()) {
                Text("Save goal")
            }
        },
        dismissButton = {
            Row {
                if (existingGoal != null) {
                    TextButton(onClick = onClear) { Text("Clear") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BfTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit
) {
    val state = rememberTimePickerState(initialHour = initialHour, initialMinute = initialMinute, is24Hour = ClockTime.uses24Hour)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set reminder time") },
        text = { TimePicker(state = state) },
        confirmButton = {
            Button(onClick = { onConfirm(state.hour, state.minute) }) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ─── Shared sub-composables ──────────────────────────────────────────────────

@Composable
private fun BfGoalRow(
    label: String,
    goal: String?,
    emptyLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                goal ?: emptyLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (goal == null) FontWeight.Normal else FontWeight.SemiBold,
                color = if (goal == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            if (goal == null) "Set" else "Edit",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
internal fun BfGoalContext(
    monthlyGoal: String?,
    weeklyGoal: String?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BfGoalContextLine("Month", monthlyGoal)
            BfGoalContextLine("Week", weeklyGoal)
        }
    }
}

@Composable
private fun BfGoalContextLine(label: String, goal: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            goal ?: "Not set",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (goal == null) FontWeight.Normal else FontWeight.Medium,
            color = if (goal == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun BfReminderRow(
    label: String,
    subtitle: String,
    enabled: Boolean,
    time: String,
    onToggle: (Boolean) -> Unit,
    onEditTime: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = onToggle)
        }
        if (enabled) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f),
                modifier = Modifier.clickable(onClick = onEditTime)
            ) {
                Text(
                    time,
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun BfStreakCard(streak: Int) {
    BfCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.size(48.dp).background(BfGreen.copy(alpha = .15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(if (streak > 0) "🔥" else "○", style = MaterialTheme.typography.titleLarge)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("$streak-day streak", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (streak == 0) "Complete a commitment today to start your streak."
                    else "Consecutive days with a completed commitment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BfCommitmentRow(commitment: DailyCommitment) {
    val (statusLabel, statusColor) = statusPresentation(commitment.completionStatus)
    BfCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(bfDateLabel(commitment.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(commitment.commitment, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                commitment.importance?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                commitment.reflection?.let { reflection ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))
                    Text("\"$reflection\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(color = statusColor.copy(alpha = .12f), shape = RoundedCornerShape(8.dp)) {
                Text(
                    statusLabel,
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun BfCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .8f)),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

// ─── Helpers ─────────────────────────────────────────────────────────────────

@Composable
private fun statusPresentation(status: CompletionStatus): Pair<String, Color> = when (status) {
    CompletionStatus.Completed -> "Completed" to BfGreen
    CompletionStatus.Missed -> "Missed" to MaterialTheme.colorScheme.error
    CompletionStatus.Pending -> "Pending" to BfAmber
    CompletionStatus.NotReviewed -> "Not reviewed" to BfGray
}

internal fun bfStreak(history: List<DailyCommitment>, today: LocalDate): Int {
    var streak = 0
    var cursor = today
    while (true) {
        val entry = history.firstOrNull { it.date == cursor }
        if (entry?.completionStatus == CompletionStatus.Completed) {
            streak++
            cursor = cursor.minusDays(1)
        } else break
    }
    return streak
}

internal fun bfDateLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault()))
    }
}

private fun bfTimeLabel(hour: Int, minute: Int): String =
    ClockTime.label(hour * 60 + minute)
