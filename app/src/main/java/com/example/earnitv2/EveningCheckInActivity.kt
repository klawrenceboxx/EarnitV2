package com.kaleel.earnitv2

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import com.kaleel.earnitv2.ui.theme.WarmInk
import java.time.LocalDate

/** Opened from the evening notification. The same question appears on the block screen. */
class EveningCheckInActivity : ComponentActivity() {
    private var commitment by mutableStateOf<DailyCommitment?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WarmInk.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WarmInk.toArgb())
        )
        load(intent)
        setContent {
            EarnitV2Theme(darkTheme = true, dynamicColor = false) {
                commitment?.let { current ->
                    EveningCheckInScreen(
                        commitment = current,
                        blockedAppName = null,
                        onAnswer = { completed, reflection ->
                            BenjaminFranklinStore.review(this, current.date, completed, reflection)
                            PlanTomorrowActivity.openAfterCheckIn(this)
                            finish()
                        },
                        onNotNow = ::finish
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        load(intent)
    }

    private fun load(intent: Intent) {
        commitment = BenjaminFranklinReceiver.checkInDate(intent)
            ?.let { BenjaminFranklinStore.get(this, it) }
            ?.takeIf {
                // A past day that was never answered reads back as NotReviewed.
                it.completionStatus == CompletionStatus.Pending || it.completionStatus == CompletionStatus.NotReviewed
            }
        if (commitment == null) finish()
    }

    companion object {
        fun intent(context: Context, date: LocalDate): Intent =
            Intent(context, EveningCheckInActivity::class.java)
                .putExtra(BenjaminFranklinReceiver.EXTRA_CHECK_IN_DATE, date.toString())
    }
}

@Composable
internal fun EveningCheckInScreen(
    commitment: DailyCommitment,
    blockedAppName: String?,
    blockedPackage: String? = null,
    onAnswer: (completed: Boolean, reflection: String?) -> Unit,
    onNotNow: () -> Unit
) {
    var reflection by rememberSaveable { mutableStateOf("") }
    val answer = { completed: Boolean -> onAnswer(completed, reflection.trim().takeIf { it.isNotBlank() }) }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    if (blockedPackage != null && blockedAppName != null) {
                        EarnItAppIcon(packageName = blockedPackage, appName = blockedAppName, size = 36.dp)
                    }
                    SectionLabel("Evening check-in", color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    "Did you do what you said you would?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (blockedAppName != null) {
                    Text(
                        "Either answer lets you continue to $blockedAppName.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                RedesignCard {
                    FieldLabel(
                        if (commitment.date == LocalDate.now()) "Today's commitment"
                        else "${bfDateLabel(commitment.date)}'s commitment"
                    )
                    Text(
                        commitment.commitment,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel("How did it go? (optional)")
                    OutlinedTextField(
                        value = reflection,
                        onValueChange = { if (it.length <= 500) reflection = it },
                        placeholder = { Text("One line is enough") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryPillButton(text = "Yes, I did it", onClick = { answer(true) })
            Spacer(Modifier.height(10.dp))
            SecondaryPillButton(text = "Not today", onClick = { answer(false) })
            TextButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EveningCheckInScreenPreview() {
    EarnitV2Theme(darkTheme = true, dynamicColor = false) {
        EveningCheckInScreen(
            commitment = DailyCommitment(
                date = LocalDate.now(),
                commitment = "Finish the landing page hero",
                estimatedMinutes = 60,
                importance = null,
                createdAtMillis = 0L
            ),
            blockedAppName = "Instagram",
            onAnswer = { _, _ -> },
            onNotNow = {}
        )
    }
}
