package com.kaleel.earnitv2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun editGateRuleName(rule: EarnItRuleStore.Rule): String = when (rule.type) {
    EarnItRuleStore.RuleType.EarnRewardTime -> rule.productiveName.ifBlank { "this rule" }
    else -> rule.blockedApps.firstOrNull()?.name ?: rule.normalizedBlockedDomains.firstOrNull() ?: "this rule"
}

internal fun editGateClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "${safe / 60}:${(safe % 60).toString().padStart(2, '0')}"
}

/** Full-screen pause before editing a rule: a choice, not an impulse. */
@Composable
internal fun EditGateScreen(
    ruleName: String,
    state: EditGateState,
    countdownSeconds: Int,
    totalSeconds: Int,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    deleting: Boolean = false
) {
    val done = state == EditGateState.Complete
    val remaining = if (done) 0 else countdownSeconds
    val progress by animateFloatAsState(
        targetValue = remaining.toFloat() / totalSeconds.coerceAtLeast(1),
        animationSpec = tween(durationMillis = 950, easing = LinearEasing),
        label = "editGateRing"
    )
    val track = MaterialTheme.colorScheme.surfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        FlowTopBar(leftLabel = "Cancel", onLeft = onCancel)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (deleting) "Delete $ruleName?" else "Edit $ruleName?",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (deleting) "Take a breath. Deleting removes this rule and its Reward Time for good."
                else "Take a breath. Editing opens when the timer ends, so it's a choice, not an impulse.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Box(modifier = Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 12.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(color = track, startAngle = 0f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
                    drawArc(color = accent, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (done) "Ready" else editGateClock(remaining),
                        style = MaterialTheme.typography.displayMedium.copy(fontSize = if (done) 40.sp else 52.sp),
                        fontWeight = FontWeight.Bold
                    )
                    if (!done) {
                        Text(text = "left", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        PrimaryPillButton(
            text = "${if (deleting) "Delete" else "Edit"} ${if (done) "rule" else "available in ${editGateClock(remaining)}"}",
            onClick = onContinue,
            enabled = done
        )
        Spacer(modifier = Modifier.height(8.dp))
        FooterNote("Changing your mind? Cancel keeps the rule as it is.")
        Spacer(modifier = Modifier.height(12.dp))
    }
}
