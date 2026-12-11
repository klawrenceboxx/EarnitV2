package com.kaleel.earnitv2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val QUICK_PAUSE_WAIT_SECONDS = 10
internal const val PAUSE_OPTIONS_WAIT_SECONDS = 30
internal const val DEFAULT_PAUSE_MINUTES = 10
internal val PAUSE_PRESET_MINUTES = listOf(15, 30)

internal fun pauseBackOnLabel(nowMillis: Long, durationMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    "Back on at " + DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        .format(Instant.ofEpochMilli(nowMillis + durationMillis).atZone(zone))

internal fun pausedAppsLabel(rule: EarnItRuleStore.Rule): String {
    val names = rule.blockedApps.map { it.name } + rule.normalizedBlockedDomains.map(::websiteLabel)
    return when (names.size) {
        0 -> "Your locked apps"
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        3 -> "${names[0]}, ${names[1]} and ${names[2]}"
        else -> "${names[0]}, ${names[1]} and ${names.size - 2} more"
    }
}

/** Reason is required; "Other" needs typed text. */
internal fun pauseReasonComplete(reason: String?, otherText: String): Boolean =
    reason != null && (reason != "Other" || otherText.isNotBlank())

@Composable
private fun secondsCountdown(total: Int, key: Any): Int {
    var remaining by remember(key) { mutableIntStateOf(total) }
    LaunchedEffect(key) {
        remaining = total
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
        }
    }
    return remaining
}

/** Full-screen wait before the 5-minute pause, like the edit gate. */
@Composable
internal fun QuickPauseScreen(
    rule: EarnItRuleStore.Rule,
    onPause: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remaining = secondsCountdown(QUICK_PAUSE_WAIT_SECONDS, rule.id)
    val done = remaining <= 0
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        FlowTopBar(leftLabel = "Cancel", onLeft = onCancel)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Pause ${rule.displayName} for 5 minutes?", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                "${pausedAppsLabel(rule)} open for 5 minutes, then lock again. Take a breath first.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            CountdownRing(remainingSeconds = remaining, totalSeconds = QUICK_PAUSE_WAIT_SECONDS)
        }
        PrimaryPillButton(
            text = if (done) "Pause for 5 minutes" else "Pause available in $remaining s",
            onClick = onPause,
            enabled = done
        )
        Spacer(Modifier.height(8.dp))
        FooterNote("Changing your mind? Cancel keeps the rule on.")
        Spacer(Modifier.height(12.dp))
    }
}

/** Longer pause: a 30-second wait, 10 minutes by default, and a reason. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PauseOptionsScreen(
    rule: EarnItRuleStore.Rule,
    onPause: (durationMillis: Long, reason: String?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remaining = secondsCountdown(PAUSE_OPTIONS_WAIT_SECONDS, rule.id)
    var minutes by remember(rule.id) { mutableIntStateOf(DEFAULT_PAUSE_MINUTES) }
    var changing by remember(rule.id) { mutableStateOf(false) }
    var custom by remember(rule.id) { mutableStateOf(false) }
    var reason by remember(rule.id) { mutableStateOf<String?>(null) }
    var otherText by remember(rule.id) { mutableStateOf("") }
    val durationMillis = minutes * 60_000L
    val ready = remaining <= 0 && pauseReasonComplete(reason, otherText)

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)) {
        FlowTopBar(leftLabel = "Cancel", onLeft = onCancel, rightText = rule.displayName)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text("Take a breath first", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            CountdownRing(remainingSeconds = remaining, totalSeconds = PAUSE_OPTIONS_WAIT_SECONDS, sizeDp = 180)
            RedesignCard(containerColor = MaterialTheme.colorScheme.surface, contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pause for ${stepperMinutesLabel(minutes)}", style = MaterialTheme.typography.titleMedium)
                        Text(pauseBackOnLabel(System.currentTimeMillis(), durationMillis), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { changing = !changing }) { Text(if (changing) "Done" else "Change") }
                }
                if (changing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PAUSE_PRESET_MINUTES.forEach { preset ->
                            PresetChip(
                                text = "$preset min",
                                selected = !custom && minutes == preset,
                                onClick = { custom = false; minutes = preset },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        PresetChip(text = "Custom", selected = custom, onClick = { custom = true }, modifier = Modifier.weight(1f))
                    }
                    if (custom) MinuteStepper(minutes = minutes, onChange = { minutes = it }, max = 24 * 60)
                }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("While you wait: why?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pauseReasonOptions().forEach { option ->
                        PresetChip(text = option, selected = reason == option, onClick = { reason = option })
                    }
                }
                if (reason == "Other") {
                    OutlinedTextField(
                        value = otherText,
                        onValueChange = { otherText = it.take(120) },
                        label = { Text("What's going on?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PrimaryPillButton(
            text = when {
                remaining > 0 -> "Pause available in $remaining s"
                !pauseReasonComplete(reason, otherText) -> "Pick a reason to pause"
                else -> "Pause for ${stepperMinutesLabel(minutes)}"
            },
            onClick = { onPause(durationMillis, pauseReasonValue(reason, otherText)) },
            enabled = ready
        )
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Never mind, keep it on") }
        Spacer(Modifier.height(8.dp))
    }
}
