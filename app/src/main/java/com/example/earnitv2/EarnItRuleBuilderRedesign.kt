package com.kaleel.earnitv2

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** Where the rule builder shows the icons of picked apps. Kaleel is A/B testing both. */
internal enum class PickedIconLayout { InBox, Below }

internal object BuilderUiPreferences {
    private const val PREFS = "earnit_ui_prefs"
    private const val KEY_ICON_LAYOUT = "builder_icon_layout"

    fun iconLayout(context: Context): PickedIconLayout =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ICON_LAYOUT, null)
            ?.let { saved -> PickedIconLayout.entries.firstOrNull { it.name == saved } }
            ?: PickedIconLayout.InBox

    fun setIconLayout(context: Context, layout: PickedIconLayout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ICON_LAYOUT, layout.name)
            .apply()
    }
}

/** Plain-language summary of the exchange, updated live as the ratio changes. */
internal fun plainWordsExchange(earnAppNames: List<String>, ratio: Int): String {
    val source = when (earnAppNames.size) {
        0 -> "your earn apps"
        1 -> earnAppNames.single()
        2 -> "${earnAppNames[0]} or ${earnAppNames[1]}"
        else -> "${earnAppNames[0]} and ${earnAppNames.size - 1} more"
    }
    val minutes = ratio.coerceAtLeast(1)
    return "every 10 min in $source earns $minutes min in the apps you lock."
}

internal fun ratioChoiceLabel(ratio: Int): String = "${ratio.coerceAtLeast(1)} min"

@Composable
internal fun RuleFlowHeader(
    stepNumber: Int,
    stepCount: Int,
    ruleType: EarnItRuleStore.RuleType,
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val presentation = ruleTypePresentation(ruleType)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowTopBar(leftLabel = "Back", onLeft = onBack, rightText = "Step $stepNumber of $stepCount")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(presentation.accentColor.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(presentation.accentColor)
                )
                Text(
                    text = presentation.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = presentation.accentColor
                )
            }
            Box(modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
internal fun IconLayoutToggle(layout: PickedIconLayout, onChange: (PickedIconLayout) -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        PickedIconLayout.entries.forEach { option ->
            val selected = option == layout
            Text(
                text = if (option == PickedIconLayout.InBox) "Icons in box" else "Icons below",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.background else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onChange(option) }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

/**
 * A selection field that shows what is going into the rule as you pick it.
 * [layout] decides whether app icons sit inside the box or in a row just below it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PickedAppsField(
    apps: List<EarnItAppUiState>,
    domains: List<String> = emptyList(),
    emptyLabel: String,
    dashedWhenEmpty: Boolean,
    layout: PickedIconLayout = PickedIconLayout.InBox,
    onClick: () -> Unit
) {
    val empty = apps.isEmpty() && domains.isEmpty()
    val outline = MaterialTheme.colorScheme.outline
    val shape = RoundedCornerShape(14.dp)
    val names = apps.map { it.name } + domains.map(::websiteLabel)
    val summary = when {
        names.isEmpty() -> ""
        names.size <= 2 -> names.joinToString(", ")
        else -> "${names.take(2).joinToString(", ")} +${names.size - 2}"
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(shape)
                .then(
                    if (empty && dashedWhenEmpty) {
                        Modifier.drawBehind {
                            drawRoundRect(
                                color = outline,
                                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                                cornerRadius = CornerRadius(14.dp.toPx())
                            )
                        }
                    } else {
                        Modifier.border(1.dp, outline, shape)
                    }
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (empty) {
                Text(
                    text = "+  $emptyLabel",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(text = "Change", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (layout == PickedIconLayout.InBox) {
                        PickedIconRow(apps = apps, domains = domains, iconSize = 30)
                    }
                }
            }
        }
        if (!empty && layout == PickedIconLayout.Below) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.forEach { app -> PickedChip(label = app.name) { EarnItAppIcon(packageName = app.packageName, appName = app.name, size = 22.dp) } }
                domains.forEach { domain -> PickedChip(label = websiteLabel(domain)) { DomainGlyph(domain = domain, size = 22) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickedIconRow(apps: List<EarnItAppUiState>, domains: List<String>, iconSize: Int) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        apps.forEach { app -> EarnItAppIcon(packageName = app.packageName, appName = app.name, size = iconSize.dp) }
        domains.forEach { domain -> DomainGlyph(domain = domain, size = iconSize) }
    }
}

@Composable
private fun PickedChip(label: String, icon: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Text(text = label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DomainGlyph(domain: String, size: Int) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(InfoGlyphBackground()),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (WebsiteCategory.fromToken(domain) != null) "18" else domain.firstOrNull()?.uppercase() ?: "W",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun InfoGlyphBackground() = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)

@Composable
internal fun PlainWordsCard(text: String) {
    RedesignCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("In plain words: ") }
                append(text)
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
internal fun ToggleRow(title: String, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                checkedThumbColor = MaterialTheme.colorScheme.onTertiary
            )
        )
    }
}

/** Holds the rule name while the builder is open; MainActivity reads it on save. */
internal object RuleBuilderDraft {
    var name by mutableStateOf("")
}

/** A column of numbered sections with a divider between each, so one screen reads as clear chunks. */
@Composable
internal fun BuilderSections(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(22.dp), content = content)
}

@Composable
internal fun BuilderSection(number: Int, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (number > 1) {
            HorizontalDivider(
                modifier = Modifier.padding(bottom = 10.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = number.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(text = title, style = MaterialTheme.typography.titleMedium)
        }
        if (subtitle != null) {
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@Composable
internal fun RuleNameSection(number: Int, value: String, onValueChange: (String) -> Unit, placeholder: String) {
    BuilderSection(number = number, title = "Name it", subtitle = "Optional. Shows on your home screen.") {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Step 2 for Earn Reward Time: everything about the exchange on one screen, in numbered chunks. */
@Composable
internal fun EarnRewardSetupStep(
    ruleName: String,
    onRuleNameChange: (String) -> Unit,
    earnApps: List<EarnItAppUiState>,
    earnWebsites: List<String>,
    rewardApps: List<EarnItAppUiState>,
    rewardDomains: List<String>,
    selectedRatio: Int,
    deepWorkCounts: Boolean,
    deepWorkNote: String?,
    showDeepWorkToggle: Boolean,
    onOpenEarnPicker: () -> Unit,
    onOpenLockPicker: () -> Unit,
    onSelectRatio: (Int) -> Unit,
    onDeepWorkChange: (Boolean) -> Unit
) {
    BuilderSections {
        RuleNameSection(number = 1, value = ruleName, onValueChange = onRuleNameChange, placeholder = "e.g. Duolingo for TikTok")
        BuilderSection(number = 2, title = "Time in these apps earns time") {
            PickedAppsField(
                apps = earnApps,
                domains = earnWebsites,
                emptyLabel = "Choose apps that earn",
                dashedWhenEmpty = true,
                onClick = onOpenEarnPicker
            )
        }
        BuilderSection(number = 3, title = "Every 10 min earns") {
            SegmentedChoice(
                options = EarnItRuleStore.allowedRatios,
                selected = selectedRatio,
                label = ::ratioChoiceLabel,
                onSelect = onSelectRatio
            )
            if (showDeepWorkToggle) {
                ToggleRow(
                    title = "Count Deep Work toward earning",
                    subtitle = deepWorkNote ?: "Deep Work sessions earn at the same rate.",
                    checked = deepWorkCounts,
                    onCheckedChange = onDeepWorkChange
                )
            }
        }
        BuilderSection(number = 4, title = "Spend it on") {
            PickedAppsField(
                apps = rewardApps,
                domains = rewardDomains,
                emptyLabel = "Choose apps to lock",
                dashedWhenEmpty = true,
                onClick = onOpenLockPicker
            )
            PlainWordsCard(text = plainWordsExchange(earnApps.map { it.name }, selectedRatio))
        }
    }
}
