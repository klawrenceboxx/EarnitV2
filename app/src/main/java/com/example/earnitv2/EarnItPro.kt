package com.kaleel.earnitv2

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.WarmCoral
import com.kaleel.earnitv2.ui.theme.WarmInk
import com.kaleel.earnitv2.ui.theme.WarmOutline
import com.kaleel.earnitv2.ui.theme.WarmSurface
import com.kaleel.earnitv2.ui.theme.WarmSurfaceRaised
import com.kaleel.earnitv2.ui.theme.WarmText
import com.kaleel.earnitv2.ui.theme.WarmTextMuted

enum class ProRoute { Gate, Intro, Plans, Compare, Restore, PurchaseStatus }

data class ProFlowState(
    val route: ProRoute,
    val entryPoint: PremiumEntryPoint = PremiumEntryPoint.Settings,
    val selectedPlanId: String = SubscriptionConfig.Placeholder.annual.id
)

data class PremiumGateContent(
    val title: String,
    val body: String,
    val benefits: List<String>,
    @androidx.annotation.DrawableRes val icon: Int,
    val iconSemantic: String,
    val benefitIcons: List<Int> = List(benefits.size) { icon },
    val strict: Boolean = false
)

internal fun premiumGateContent(entryPoint: PremiumEntryPoint): PremiumGateContent = when (entryPoint) {
    PremiumEntryPoint.DeepWork -> PremiumGateContent(
        "Focus sessions that pay you back",
        "Put the phone down, every locked app stays shut, and you earn Reward Time by the second.",
        listOf("30 min, 1 hour or your own length", "Blocks every app your rules lock", "Do Not Disturb turns on by itself"),
        R.drawable.ic_earnit_timer,
        "Deep Work timer",
        listOf(R.drawable.ic_earnit_timer, R.drawable.ic_earnit_lock, R.drawable.ic_earnit_bolt)
    )
    PremiumEntryPoint.StrictMode -> PremiumGateContent(
        "Lock in your rules for real",
        "A weak moment can't undo what a clear-headed you set up. Ease a rule only with the charger or your PIN.",
        listOf("Protects every rule at once", "Unlock with a charger or a PIN", "Making rules stricter always works"),
        R.drawable.ic_earnit_shield,
        "Protected Rule",
        listOf(R.drawable.ic_earnit_shield, R.drawable.ic_earnit_bolt, R.drawable.ic_earnit_check),
        strict = true
    )
    PremiumEntryPoint.Analytics, PremiumEntryPoint.Insights -> PremiumGateContent(
        "Unlock your weekly view",
        "See how your habits change across seven days.",
        listOf("Daily screen-time trends", "Earn versus Reward usage", "Most-used apps and insights"),
        R.drawable.ic_earnit_chart,
        "Weekly analytics"
    )
    PremiumEntryPoint.RuleLimit -> PremiumGateContent(
        "You've reached the free limit",
        "Free includes up to 2 active Rules.",
        listOf("Create unlimited active Rules", "Keep separate routines", "Build different focus systems"),
        R.drawable.ic_earnit_infinity,
        "Unlimited Rules"
    )
    PremiumEntryPoint.Settings -> PremiumGateContent(
        "Upgrade to EarnIt Pro",
        "Unlock unlimited Rules, Deep Work, Strict Mode, and weekly insights.",
        listOf("Unlimited active Rules", "Stronger focus tools", "Seven-day insights"),
        R.drawable.ic_earnit_glasses,
        "EarnIt Pro",
        listOf(R.drawable.ic_earnit_infinity, R.drawable.ic_earnit_timer, R.drawable.ic_earnit_chart)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumGateDialog(
    entryPoint: PremiumEntryPoint,
    onUpgrade: () -> Unit,
    onDismiss: () -> Unit
) {
    val copy = premiumGateContent(entryPoint)
    val accent = if (copy.strict) com.kaleel.earnitv2.ui.theme.StrictLavender else WarmCoral
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = WarmInk,
        contentColor = WarmText,
        dragHandle = {
            Surface(
                modifier = Modifier.padding(top = 10.dp).width(42.dp).heightIn(min = 4.dp),
                color = WarmOutline,
                shape = RoundedCornerShape(99.dp)
            ) {}
        }
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            GatePreview(entryPoint, copy, accent)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("EarnIt Pro", color = WarmCoral)
                Text(copy.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = WarmText)
                Text(copy.body, style = MaterialTheme.typography.bodyLarge, color = WarmTextMuted)
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                copy.benefits.forEachIndexed { index, benefit ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        DrawableTile(copy.benefitIcons.getOrElse(index) { copy.icon }, if (copy.strict && index == 0) accent else WarmCoral, size = 36)
                        Text(benefit, color = WarmText, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PrimaryPillButton(text = "See Pro plans", onClick = onUpgrade)
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Maybe later", color = WarmTextMuted)
                }
            }
        }
    }
}

/** A small, decorative picture of the feature, so the sheet shows what you get. */
@Composable
private fun GatePreview(entryPoint: PremiumEntryPoint, copy: PremiumGateContent, accent: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = WarmSurfaceRaised,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = copy.iconSemantic }
    ) {
        when (entryPoint) {
            PremiumEntryPoint.DeepWork -> Row(
                Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DrawableTile(R.drawable.ic_earnit_timer, accent, size = 64)
                Column {
                    Text("Deep Work · 24:10 left", style = MaterialTheme.typography.bodySmall, color = WarmTextMuted)
                    Text("+1:12", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = accent)
                    Text("Reward Time earned so far", style = MaterialTheme.typography.bodySmall, color = WarmTextMuted)
                }
            }
            PremiumEntryPoint.StrictMode -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    StrictShieldTile(size = 48)
                    Column {
                        Text("Night block", style = MaterialTheme.typography.titleMedium, color = WarmText)
                        Text("Protected for 6 more hours", style = MaterialTheme.typography.bodySmall, color = WarmTextMuted)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WarmInk).padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_earnit_bolt),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("  Plug in a charger to pause", style = MaterialTheme.typography.bodyMedium, color = WarmTextMuted)
                }
            }
            else -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.CenterStart) {
                DrawableTile(copy.icon, accent, size = 64, iconFraction = if (copy.icon == R.drawable.ic_earnit_infinity) 0.72f else 0.55f)
            }
        }
    }
}

internal fun premiumGateCopy(entryPoint: PremiumEntryPoint): Pair<String, String> =
    premiumGateContent(entryPoint).let { it.title to it.body }

internal fun proGateUpgradeFlow(flow: ProFlowState): ProFlowState = flow.copy(route = ProRoute.Plans)

internal fun selectedSubscriptionPlan(config: SubscriptionConfig, selectedPlanId: String): SubscriptionPlan =
    listOf(config.annual, config.monthly).first { it.id == selectedPlanId }

@Composable
fun EarnItProScreen(
    flow: ProFlowState,
    config: SubscriptionConfig,
    entitlement: EntitlementState,
    purchaseState: PurchaseState,
    onFlowChange: (ProFlowState) -> Unit,
    onPurchase: (SubscriptionPlan) -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        when (flow.route) {
            ProRoute.Gate, ProRoute.Intro -> onClose()
            ProRoute.Plans -> onClose()
            ProRoute.Compare -> onFlowChange(flow.copy(route = ProRoute.Plans))
            ProRoute.Restore, ProRoute.PurchaseStatus -> onFlowChange(flow.copy(route = ProRoute.Plans))
        }
    }
    when (flow.route) {
        ProRoute.Gate -> PremiumGateDialog(
            entryPoint = flow.entryPoint,
            onUpgrade = { onFlowChange(proGateUpgradeFlow(flow)) },
            onDismiss = onClose
        )
        ProRoute.Intro, ProRoute.Plans -> PlanSelection(
            flow = flow,
            config = config,
            onSelect = { onFlowChange(flow.copy(selectedPlanId = it.id)) },
            onContinue = {
                val selected = selectedSubscriptionPlan(config, flow.selectedPlanId)
                onPurchase(selected)
                onFlowChange(flow.copy(route = ProRoute.PurchaseStatus))
            },
            onCompare = { onFlowChange(flow.copy(route = ProRoute.Compare)) },
            onRestore = { onFlowChange(flow.copy(route = ProRoute.Restore)) },
            onBack = onClose,
            modifier = modifier
        )
        ProRoute.Compare -> ComparePlans(
            onBack = { onFlowChange(flow.copy(route = ProRoute.Plans)) },
            modifier = modifier
        )
        ProRoute.Restore -> RestorePurchases(
            state = purchaseState,
            onRestore = onRestore,
            onClose = onClose,
            modifier = modifier
        )
        ProRoute.PurchaseStatus -> PurchaseStatusScreen(
            state = purchaseState,
            entitlement = entitlement,
            onTryAgain = { onFlowChange(flow.copy(route = ProRoute.Plans)) },
            onClose = onClose,
            modifier = modifier
        )
    }
}

@Composable
private fun ProIntro(onSeePlans: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    ProPage("EarnIt Pro", onClose, modifier) {
        Text("♛", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.displaySmall)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "More freedom.\nMore focus.\nMore you.",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                "EarnIt Pro unlocks the full toolkit for building better habits.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                listOf(
                    "Unlimited active Rules" to "Create as many Rules as you need.",
                    "Deep Work Mode" to "Start focused sessions with stronger distraction blocking.",
                    "Strict Mode" to "Lock your Rules and stay committed.",
                    "7-Day Analytics & Insights" to "See patterns and progress over time."
                ).forEach { (title, detail) -> ProFeatureRow(title, detail) }
            }
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onSeePlans,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Text("See Plans", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Maybe later") }
    }
}

@Composable
private fun PlanSelection(
    flow: ProFlowState,
    config: SubscriptionConfig,
    onSelect: (SubscriptionPlan) -> Unit,
    onContinue: () -> Unit,
    onCompare: () -> Unit,
    onRestore: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier
) {
    val selected = selectedSubscriptionPlan(config, flow.selectedPlanId)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onBack)
                    .semantics { contentDescription = "Close" },
                contentAlignment = Alignment.Center
            ) {
                Text("✕", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Restore",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRestore)
                    .padding(8.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("EarnIt Pro", color = MaterialTheme.colorScheme.primary)
            Text("Build the whole system, not just one rule", style = MaterialTheme.typography.headlineLarge)
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PaywallFeature(R.drawable.ic_earnit_infinity, "Unlimited rules", "Run as many rules as your day needs.")
            PaywallFeature(R.drawable.ic_earnit_timer, "Deep Work", "Focus sessions that block everything else.")
            PaywallFeature(R.drawable.ic_earnit_shield, "Strict Mode", "Lock your rules so a weak moment can't undo them.")
            PaywallFeature(R.drawable.ic_earnit_chart, "Weekly insights", "See when you get distracted and what you earned.")
        }
        PlanCard(
            plan = config.annual,
            selected = selected.id == config.annual.id,
            badge = "Best value",
            supporting = "$${config.annualMonthlyEquivalent}/month · save ${config.yearlySavingsPercent}%",
            trialText = if (config.annualTrialEnabled) "${config.annual.trialDays}-day free trial" else null,
            onSelect = { onSelect(config.annual) }
        )
        PlanCard(
            plan = config.monthly,
            selected = selected.id == config.monthly.id,
            supporting = "Cancel anytime",
            onSelect = { onSelect(config.monthly) }
        )
        PrimaryPillButton(text = "Continue", onClick = onContinue)
        Text(
            "Billed through Google Play. Cancel anytime in Play Store subscriptions.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Compare Free and Pro",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onCompare)
                .padding(8.dp)
        )
    }
}

@Composable
private fun PaywallFeature(@androidx.annotation.DrawableRes icon: Int, title: String, detail: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        when (icon) {
            R.drawable.ic_earnit_shield -> StrictShieldTile(size = 48)
            R.drawable.ic_earnit_infinity -> DrawableTile(icon, MaterialTheme.colorScheme.primary, size = 48, iconFraction = 0.72f)
            else -> DrawableTile(icon, MaterialTheme.colorScheme.primary, size = 48)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanCard(
    plan: SubscriptionPlan,
    selected: Boolean,
    badge: String? = null,
    supporting: String? = null,
    trialText: String? = null,
    onSelect: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = "${plan.displayName} plan, ${plan.formattedPrice}, ${if (selected) "selected" else "not selected"}" },
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (selected) accent else MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(accent))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (plan.billingPeriod == BillingPeriod.Annual) "Yearly" else "Monthly", style = MaterialTheme.typography.titleMedium)
                    badge?.let { StatusPill(it.uppercase(), accent) }
                }
                supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                trialText?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium) }
            }
            Text(
                "${plan.formattedPrice}/${if (plan.billingPeriod == BillingPeriod.Annual) "yr" else "mo"}",
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@Composable
private fun ComparePlans(onBack: () -> Unit, modifier: Modifier) {
    ProPage("Compare Plans", onBack, modifier) {
        Row(Modifier.fillMaxWidth()) {
            Text("Feature", Modifier.weight(1.35f), fontWeight = FontWeight.Bold)
            Text("Free", Modifier.weight(.7f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Box(
                Modifier.weight(.85f).background(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = .46f),
                    RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
                ).padding(8.dp),
                contentAlignment = Alignment.Center
            ) { Text("♛ Pro", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
        }
        listOf(
            Triple("Active Rules", "Up to 2", "Unlimited"),
            Triple("Deep Work", "—", "✓"),
            Triple("Strict Mode", "—", "✓"),
            Triple("Analytics", "Today", "7-Day & Insights"),
            Triple("App Blocking", "✓", "✓"),
            Triple("Website Blocking", "✓", "✓"),
            Triple("Scheduled Rules", "✓", "✓")
        ).forEach { (feature, free, pro) ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(feature, Modifier.weight(1.35f), style = MaterialTheme.typography.bodySmall)
                Text(free, Modifier.weight(.7f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                Box(
                    Modifier.weight(.85f).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .28f))
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) { Text(pro, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

@Composable
private fun RestorePurchases(
    state: PurchaseState,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier
) {
    ProPage("Restore Purchases", onClose, modifier) {
        Text("☁", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            when (state) {
                PurchaseState.RestoreSuccess -> "EarnIt Pro was restored."
                PurchaseState.RestoreNotFound -> "No active purchase was found."
                is PurchaseState.Unavailable -> state.message
                else -> "If you've already purchased EarnIt Pro, we'll check and restore your access."
            },
            textAlign = TextAlign.Center
        )
        Button(
            onClick = onRestore,
            enabled = state != PurchaseState.Processing,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text(if (state == PurchaseState.Processing) "Restoring…" else "Restore") }
        TextButton(onClick = onClose) { Text("Maybe later") }
    }
}

@Composable
private fun PurchaseStatusScreen(
    state: PurchaseState,
    entitlement: EntitlementState,
    onTryAgain: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier
) {
    val title: String
    val body: String
    val symbol: String
    when (state) {
        PurchaseState.Idle, PurchaseState.LoadingPlans, PurchaseState.Processing -> {
            title = "Processing your purchase…"; body = "Please wait while we set up your subscription."; symbol = ""
        }
        PurchaseState.Success -> {
            title = "You're all set!"; body = "Enjoy your Premium features."; symbol = "✓"
        }
        PurchaseState.Pending -> {
            title = "Purchase pending"; body = "Your purchase is still being processed. Premium will unlock after it is confirmed."; symbol = "◷"
        }
        is PurchaseState.Failed -> {
            title = "Purchase failed"; body = state.message; symbol = "!"
        }
        PurchaseState.Cancelled -> {
            title = "Purchase cancelled"; body = "You can try again anytime."; symbol = "×"
        }
        PurchaseState.RestoreSuccess -> {
            title = "Purchase restored"; body = "EarnIt Pro is active again."; symbol = "✓"
        }
        PurchaseState.RestoreNotFound -> {
            title = "No purchase found"; body = "We couldn't find an active EarnIt Pro purchase."; symbol = "○"
        }
        is PurchaseState.Unavailable -> {
            title = "Purchases unavailable"; body = state.message; symbol = "i"
        }
    }
    if (state is PurchaseState.Unavailable) {
        PurchasesUnavailableScreen(onTryAgain = onTryAgain, onClose = onClose, modifier = modifier)
        return
    }
    ProPage("EarnIt Pro", onClose, modifier) {
        if (state == PurchaseState.Processing || state == PurchaseState.LoadingPlans || state == PurchaseState.Idle) {
            CircularProgressIndicator()
        } else {
            Box(
                Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(20.dp),
                contentAlignment = Alignment.Center
            ) { Text(symbol, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary) }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(body, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state == PurchaseState.Success && !entitlement.grantsPremium) {
            Text("Verifying access…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (state is PurchaseState.Failed || state is PurchaseState.Unavailable) {
            Button(onClick = onTryAgain, modifier = Modifier.fillMaxWidth()) { Text("Try Again") }
            TextButton(onClick = onClose) { Text("Maybe later") }
        } else if (state != PurchaseState.Processing) {
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}

@Composable
private fun PurchasesUnavailableScreen(onTryAgain: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        FlowTopBar(leftLabel = "Back", onLeft = onClose)
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_earnit_glasses),
                contentDescription = null,
                modifier = Modifier.width(170.dp)
            )
            Text("Pro isn't on sale yet", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                "Subscriptions open once Google Play Billing is connected. Nothing was charged, and your rules keep working.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        PrimaryPillButton(text = "Try again", onClick = onTryAgain)
        TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Back to EarnIt") }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun ProFeatureRow(title: String, detail: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                "✦",
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    spacing: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Spacer(Modifier.width(8.dp))
            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
fun DebugEntitlementSimulator(
    entitlement: EntitlementState,
    purchaseProvider: LocalPurchaseProvider,
    onEntitlement: (EntitlementState) -> Unit,
    onReset: () -> Unit
) {
    val selectedPurchaseOutcome by purchaseProvider.nextPurchaseOutcomeState.collectAsState()
    val selectedRestoreOutcome by purchaseProvider.nextRestoreOutcomeState.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "These controls simulate subscription states for testing. They do not create real purchases.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SimulatorGroupTitle("Entitlement")
        listOf(
            "Free" to EntitlementState.Free,
            "Purchased Premium" to EntitlementState(EntitlementStatus.Active, EntitlementSource.Purchase),
            "Beta Premium" to EntitlementState(EntitlementStatus.Active, EntitlementSource.Beta),
            "Grace period" to EntitlementState(EntitlementStatus.GracePeriod, EntitlementSource.Purchase),
            "Expired" to EntitlementState(EntitlementStatus.Expired, EntitlementSource.Purchase),
            "Unknown" to EntitlementState.Unknown,
            "Offline Premium" to EntitlementState(EntitlementStatus.Active, EntitlementSource.Purchase, offline = true),
            "Offline Free" to EntitlementState(EntitlementStatus.Free, offline = true)
        ).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) ->
                    val selected = entitlement.sameSimulatorState(value)
                    OutlinedButton(
                        onClick = { onEntitlement(value) },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                    ) {
                        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        SimulatorGroupTitle("Next purchase result")
        listOf(
            MockPurchaseOutcome.Success to "Success",
            MockPurchaseOutcome.Processing to "Processing",
            MockPurchaseOutcome.Pending to "Pending",
            MockPurchaseOutcome.Failed to "Failed",
            MockPurchaseOutcome.Cancelled to "Cancelled"
        ).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (outcome, label) ->
                    val selected = selectedPurchaseOutcome == outcome
                    OutlinedButton(
                        onClick = { purchaseProvider.nextPurchaseOutcome = outcome },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                    ) {
                        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        SimulatorGroupTitle("Restore result")
        listOf(
            MockPurchaseOutcome.RestoreSuccess to "Restored",
            MockPurchaseOutcome.RestoreNotFound to "Nothing found"
        ).forEach { (outcome, label) ->
            val selected = selectedRestoreOutcome == outcome
            OutlinedButton(
                onClick = { purchaseProvider.nextRestoreOutcome = outcome },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            ) { Text(label) }
        }
        TextButton(
            onClick = {
                purchaseProvider.nextPurchaseOutcome = MockPurchaseOutcome.Success
                purchaseProvider.nextRestoreOutcome = MockPurchaseOutcome.RestoreSuccess
                onReset()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Reset simulator") }
    }
}

@Composable
fun PremiumSimulatorScreen(
    entitlement: EntitlementState,
    purchaseProvider: LocalPurchaseProvider,
    onEntitlement: (EntitlementState) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    ProPage("Premium simulator", onBack, modifier) {
        DebugEntitlementSimulator(entitlement, purchaseProvider, onEntitlement, onReset)
    }
}

internal fun EntitlementState.sameSimulatorState(other: EntitlementState): Boolean =
    status == other.status && source == other.source && offline == other.offline

internal fun humanReadableEntitlement(state: EntitlementState): String = when {
    state.offline && state.grantsPremium -> "Offline Premium"
    state.offline -> "Offline Free"
    state.status == EntitlementStatus.Active && state.source == EntitlementSource.Purchase -> "Purchased Premium"
    state.status == EntitlementStatus.Active && state.source == EntitlementSource.Beta -> "Beta Premium"
    state.status == EntitlementStatus.GracePeriod -> "Grace period"
    state.status == EntitlementStatus.Expired -> "Expired"
    state.status == EntitlementStatus.Unknown -> "Unknown"
    else -> "Free"
}

@Composable
private fun SimulatorGroupTitle(value: String) {
    Text(value.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
