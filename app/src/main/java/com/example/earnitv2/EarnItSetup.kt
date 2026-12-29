package com.kaleel.earnitv2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.clip
import com.kaleel.earnitv2.ui.theme.AmberAccent
import com.kaleel.earnitv2.ui.theme.InfoBlue
import com.kaleel.earnitv2.ui.theme.StrictLavender
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme

enum class FirstLaunchStep {
    ValueIntroduction,
    TimeKey,
    Permissions,
    Ready
}

@Composable
fun EarnItFirstLaunch(
    currentStep: FirstLaunchStep,
    permissionState: PermissionSetupUiState,
    onStepChange: (FirstLaunchStep) -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCreateFirstRule: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(text = "EarnIt", style = MaterialTheme.typography.headlineMedium)
        Text(text = "Setup", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SetupProgress(currentStep = currentStep)

        when (currentStep) {
            FirstLaunchStep.ValueIntroduction -> SetupIntroStep(
                title = "Do the work. Earn the time.",
                body = "Choose an Earn App. Spend time there. EarnIt turns that time into Reward Time for the apps you choose.",
                primaryAction = "See how it works",
                showDiagram = true,
                onPrimaryAction = { onStepChange(FirstLaunchStep.TimeKey) }
            )
            FirstLaunchStep.TimeKey -> SetupIntroStep(
                title = "Your time becomes the key.",
                body = "Reward Apps stay closed until your Rule has Reward Time available. You control the exchange and the schedule.",
                primaryAction = "Continue",
                onPrimaryAction = { onStepChange(FirstLaunchStep.Permissions) }
            )
            FirstLaunchStep.Permissions -> SetupPermissionsStep(
                permissionState = permissionState,
                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onContinue = { onStepChange(FirstLaunchStep.Ready) }
            )
            FirstLaunchStep.Ready -> SetupReadyStep(
                permissionState = permissionState,
                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onCreateFirstRule = onCreateFirstRule
            )
        }
    }
}


@Composable
private fun SetupProgress(currentStep: FirstLaunchStep) {
    val steps = FirstLaunchStep.entries
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        steps.forEach { step ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(
                        if (steps.indexOf(step) <= steps.indexOf(currentStep)) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
            )
        }
    }
}

@Composable
private fun SetupValueDiagram() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EarnItAppIcon(packageName = AppPackages.DEFAULT_PRODUCTIVE_APP, appName = "Duolingo", size = 56.dp)
        Text(text = "Duolingo", style = MaterialTheme.typography.bodySmall)
        Text(text = "earns", style = MaterialTheme.typography.labelSmall)
        Text(
            text = "Reward Time",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )
        Text(text = "unlocks", style = MaterialTheme.typography.labelSmall)
        EarnItAppIcon(packageName = AppPackages.DEFAULT_BLOCKED_APP, appName = "Instagram", size = 56.dp)
        Text(text = "Instagram", style = MaterialTheme.typography.bodySmall)
    }
}
@Composable
private fun SetupIntroStep(
    title: String,
    body: String,
    primaryAction: String,
    showDiagram: Boolean = false,
    onPrimaryAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Text(text = body, style = MaterialTheme.typography.bodyLarge)
            if (showDiagram) {
                SetupValueDiagram()
            }
            Button(onClick = onPrimaryAction, modifier = Modifier.fillMaxWidth()) {
                Text(text = primaryAction)
            }
        }
    }
}

@Composable
private fun SetupPermissionsStep(
    permissionState: PermissionSetupUiState,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onContinue: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = "EarnIt needs a few Android permissions.", style = MaterialTheme.typography.headlineSmall)
        Text(
            text = "These let EarnIt count earning progress and close Reward Apps when Reward Time runs out.",
            style = MaterialTheme.typography.bodyLarge
        )
        PermissionRepairCard(
            title = "Allow earning progress",
            body = "EarnIt needs permission to count time in your Earn App.",
            granted = permissionState.earningProgressStatus == EarnItPermissionStatus.Granted,
            actionLabel = "Open Android Settings",
            onAction = onOpenUsageAccessSettings
        )
        PermissionRepairCard(
            title = "Allow app blocking",
            body = "EarnIt needs permission to close Reward Apps when this Rule says they are out of time.",
            granted = permissionState.appBlockingStatus == EarnItPermissionStatus.Granted,
            actionLabel = "Open Android Settings",
            onAction = onOpenAccessibilitySettings
        )
        Button(
            onClick = onContinue,
            enabled = permissionState.isReady,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = if (permissionState.isReady) "Continue" else "Finish permissions to continue")
        }
    }
}

@Composable
private fun SetupReadyStep(
    permissionState: PermissionSetupUiState,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCreateFirstRule: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = if (permissionState.isReady) "EarnIt is ready." else "Finish setup",
            style = MaterialTheme.typography.headlineSmall
        )
        if (permissionState.isReady) {
            Text(text = "Create your first Rule to start earning Reward Time.", style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onCreateFirstRule, modifier = Modifier.fillMaxWidth()) {
                Text(text = "Create First Rule")
            }
        } else {
            Text(text = "EarnIt still needs setup before your first Rule can work.", style = MaterialTheme.typography.bodyLarge)
            PermissionRepairRows(
                permissionState = permissionState,
                onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings
            )
        }
    }
}

@Composable
internal fun EarnItSettings(
    permissionState: PermissionSetupUiState,
    hasRules: Boolean,
    strictModeState: StrictModeState,
    entitlementState: EntitlementState = EntitlementState.Free,
    purchaseProvider: LocalPurchaseProvider? = null,
    onOpenPro: () -> Unit = {},
    onRestorePurchases: () -> Unit = {},
    onManageSubscription: () -> Unit = {},
    onSimulateEntitlement: (EntitlementState) -> Unit = {},
    onResetEntitlement: () -> Unit = {},
    onOpenPremiumSimulator: () -> Unit = {},
    onBack: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenBenjaminFranklin: () -> Unit = {},
    onOpenStrictMode: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCreateFirstRule: () -> Unit,
    showDeveloperTools: Boolean,
    onReplayOnboarding: () -> Unit,
    pendingFeedbackCount: Int = 0,
    shakeToReportEnabled: Boolean = false,
    shakeSettingError: String? = null,
    onOpenFeedback: () -> Unit = {},
    onOpenCloudSync: () -> Unit = {},
    onShakeToReportChange: (Boolean) -> Unit = {},
    onDebugShakeFeedback: () -> Unit = {},
    onClearDebugFeedback: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val cloudSyncOn = remember { CloudSyncStore(context).signedInEmail() != null }
    var planTomorrowOpen by rememberSaveable { mutableStateOf(false) }
    if (planTomorrowOpen) {
        PlanTomorrowSettingsScreen(
            blockingReady = permissionState.appBlockingStatus == EarnItPermissionStatus.Granted,
            onBack = { planTomorrowOpen = false },
            modifier = modifier
        )
        return
    }
    val strictOn = strictModeState.lifecycleState != StrictModeLifecycleState.Inactive
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Settings", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            Text(
                text = "Done",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(8.dp)
            )
        }

        SettingsGroup {
            val premium = entitlementState.grantsPremium
            SettingsRow(
                leading = {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("\u2605", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge)
                    }
                },
                title = "EarnIt Pro",
                subtitle = when {
                    premium && entitlementState.offline -> "Active from your last check while we reconnect"
                    premium -> "Active \u00B7 Manage or restore purchases"
                    else -> "Unlimited rules, Deep Work, Strict Mode"
                },
                trailingText = if (premium) null else "Upgrade",
                trailingColor = MaterialTheme.colorScheme.primary,
                onClick = if (premium) onManageSubscription else onOpenPro
            )
        }

        if (!permissionState.isReady) {
            SettingsGroup {
                SettingsRow(
                    leading = { GlyphTile("!", MaterialTheme.colorScheme.error) },
                    title = "Finish setup",
                    subtitle = permissionState.repairTargetLabels.joinToString(" and ") + " needs attention."
                )
                PermissionRepairRows(
                    permissionState = permissionState,
                    onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings
                )
            }
        } else if (!hasRules) {
            PrimaryPillButton(text = "Create your first rule", onClick = onCreateFirstRule)
        }

        SectionLabel("Your tools", modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        SettingsGroup {
            SettingsRow(
                leading = { GlyphTile("\u2581\u2583\u2585", MaterialTheme.colorScheme.onSurfaceVariant) },
                title = "Analytics",
                onClick = onOpenAnalytics
            )
            SettingsDivider()
            SettingsRow(
                leading = { GlyphTile("B", AmberAccent) },
                title = "Benjamin Franklin Mode",
                onClick = onOpenBenjaminFranklin
            )
            SettingsDivider()
            val planOn = PlanTomorrowStore.settings(context).enabled
            SettingsRow(
                leading = { GlyphTile("P", MaterialTheme.colorScheme.primary) },
                title = "Plan My Tomorrow",
                trailingText = if (planOn) "On" else "Off",
                trailingColor = if (planOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = { planTomorrowOpen = true }
            )
            SettingsDivider()
            SettingsRow(
                leading = { StrictShieldTile() },
                title = "Strict Mode",
                trailingText = strictModeSettingsBadge(strictModeState.lifecycleState).let { if (it == "Active") "On" else it },
                trailingColor = if (strictOn) StrictLavender else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenStrictMode
            )
            SettingsDivider()
            SettingsRow(
                leading = { GlyphTile("\u2601", InfoBlue) },
                title = "Cloud Sync",
                trailingText = if (cloudSyncOn) "On" else "Off",
                trailingColor = if (cloudSyncOn) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onOpenCloudSync
            )
        }

        SectionLabel("Display", modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        SettingsGroup {
            SettingsSwitchRow(
                title = "24-hour time",
                subtitle = "Show 21:30 instead of 9:30 PM",
                checked = ClockTime.uses24Hour,
                onCheckedChange = { ClockTime.save(context, it) }
            )
        }

        SectionLabel("Help", modifier = Modifier.padding(top = 6.dp, start = 4.dp))
        SettingsGroup {
            SettingsRow(
                title = "Send feedback",
                subtitle = if (pendingFeedbackCount > 0) "$pendingFeedbackCount report${if (pendingFeedbackCount == 1) "" else "s"} waiting to send" else null,
                onClick = onOpenFeedback
            )
            SettingsDivider()
            SettingsSwitchRow(
                title = "Shake to report",
                subtitle = "Shake your phone to open feedback",
                checked = shakeToReportEnabled,
                onCheckedChange = onShakeToReportChange
            )
            shakeSettingError?.let {
                Text(
                    it,
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            SettingsDivider()
            SettingsRow(title = "Restore purchases", onClick = onRestorePurchases)
        }

        if (showDeveloperTools) {
            SectionLabel("Developer", modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            SettingsGroup {
                SettingsRow(
                    leading = { GlyphTile("\u2699", MaterialTheme.colorScheme.primary) },
                    title = "Pro / Free simulator",
                    subtitle = "Now: ${humanReadableEntitlement(entitlementState)}",
                    trailingText = "Open",
                    trailingColor = MaterialTheme.colorScheme.primary,
                    onClick = onOpenPremiumSimulator
                )
                SettingsDivider()
                SettingsRow(title = "Replay onboarding", onClick = onReplayOnboarding)
                SettingsDivider()
                SettingsRow(title = "Simulate shake report", onClick = onDebugShakeFeedback)
                SettingsDivider()
                SettingsRow(title = "Create next-launch crash marker", onClick = { CrashMarkerStore.markFake(context) })
                SettingsDivider()
                SettingsRow(title = "Clear queued debug reports ($pendingFeedbackCount)", onClick = onClearDebugFeedback)
            }
        }

        Text(
            text = "EarnIt ${appVersionName(context)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        )
    }
}

private fun appVersionName(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp), content = content)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    )
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                checkedThumbColor = MaterialTheme.colorScheme.onTertiary
            )
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    trailingColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium))
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailingText != null) {
            Text(text = trailingText, style = MaterialTheme.typography.bodyMedium, color = trailingColor)
        }
        if (onClick != null) {
            Text(
                text = "\u203A",
                modifier = Modifier.clearAndSetSemantics { },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

@Composable
private fun SettingsSymbolBadge(
    symbol: String,
    emphasized: Boolean = false,
    success: Boolean = false
) {
    val container = when {
        success -> MaterialTheme.colorScheme.tertiaryContainer
        emphasized -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when {
        success -> MaterialTheme.colorScheme.onTertiaryContainer
        emphasized -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = Modifier.size(46.dp).clearAndSetSemantics { },
        shape = CircleShape,
        color = container
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = symbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = content)
        }
    }
}

@Composable
private fun SettingsStatusBadge(status: String) {
    val active = status != "Off"
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = status,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun strictModeSettingsDetail(state: StrictModeState): String {
    return when {
        state.lifecycleState == StrictModeLifecycleState.Inactive -> "Choose a commitment and deactivation wait time."
        state.lifecycleState == StrictModeLifecycleState.Activating -> "Activating after the review countdown."
        state.lifecycleState == StrictModeLifecycleState.DeactivationCounting -> "Deactivation countdown in progress."
        state.lifecycleState == StrictModeLifecycleState.DeactivationReady -> "Ready to confirm deactivation."
        state.configuration.durationType == StrictModeDurationType.Indefinite -> "Active until you turn it off."
        state.expiresAtMillis != null -> "${durationLabel(strictModeRemainingMillis(state.expiresAtMillis))} remaining."
        else -> "Your enabled Rules are protected."
    }
}

internal fun strictModeSettingsBadge(state: StrictModeLifecycleState): String {
    return when (state) {
        StrictModeLifecycleState.Inactive -> "Off"
        StrictModeLifecycleState.Activating -> "Activating"
        StrictModeLifecycleState.Active,
        StrictModeLifecycleState.DeactivationCounting,
        StrictModeLifecycleState.DeactivationReady -> "Active"
    }
}

@Composable
private fun PermissionRepairRows(
    permissionState: PermissionSetupUiState,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (permissionState.earningProgressStatus == EarnItPermissionStatus.NeedsAttention) {
            OutlinedButton(onClick = onOpenUsageAccessSettings, modifier = Modifier.fillMaxWidth()) {
                Text(text = "Allow earning progress")
            }
        }
        if (permissionState.appBlockingStatus == EarnItPermissionStatus.NeedsAttention) {
            OutlinedButton(onClick = onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                Text(text = "Allow app blocking")
            }
        }
    }
}

@Composable
private fun PermissionRepairCard(
    title: String,
    body: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(text = if (granted) "Allowed" else body, style = MaterialTheme.typography.bodyMedium)
            if (!granted) {
                OutlinedButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun EarnItFirstLaunchPreview() {
    EarnitV2Theme {
        EarnItFirstLaunch(
            currentStep = FirstLaunchStep.Permissions,
            permissionState = EarnItUiStateAdapters.permissionSetup(
                usageAccessGranted = false,
                appBlockingEnabled = true
            ),
            onStepChange = {},
            onOpenUsageAccessSettings = {},
            onOpenAccessibilitySettings = {},
            onCreateFirstRule = {}
        )
    }
}
