package com.kaleel.earnitv2

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import com.kaleel.earnitv2.ui.theme.WarmInk
import java.time.LocalDate

class TimeBlockInterventionActivity : ComponentActivity() {
    private var block by mutableStateOf<PlannedTimeBlock?>(null)
    private var showNotNowOptions by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WarmInk.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WarmInk.toArgb())
        )
        loadFromIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_IMMEDIATELY, false) && block != null) {
            startBlock()
            return
        }
        setContent {
            EarnitV2Theme(darkTheme = true, dynamicColor = false) {
                val current = block
                if (current != null) {
                    TimeBlockInterventionScreen(
                        block = current,
                        showNotNowOptions = showNotNowOptions,
                        canSnooze = transitionTimeBlockToSnoozed(current, System.currentTimeMillis()) != null,
                        onStart = ::startBlock,
                        onNotNow = { showNotNowOptions = true },
                        onBackToQuestion = { showNotNowOptions = false },
                        onSnooze = ::snoozeBlock,
                        onSkip = ::skipBlock
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        loadFromIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_IMMEDIATELY, false) && block != null) {
            startBlock()
        }
    }

    private fun loadFromIntent(intent: Intent) {
        showNotNowOptions = intent.getBooleanExtra(EXTRA_SHOW_NOT_NOW_OPTIONS, false)
        val id = intent.getStringExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_ID)
        val date = intent.getStringExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        block = if (id != null && date != null) {
            BenjaminFranklinStore.getTimeBlocks(this, date).firstOrNull { it.id == id }
                ?.takeIf { resolvedTimeBlockStatus(it) == TimeBlockStatus.Planned }
        } else null
        if (block == null) finish()
    }

    private fun startBlock() {
        val current = block ?: return
        val result = PlannedBlockFocusCoordinator.start(this, current.date, current.id)
        if (result?.protectionState == PlannedBlockProtectionState.PremiumUnavailable) {
            Toast.makeText(
                this,
                "Block started. Deep Work protection requires Pro.",
                Toast.LENGTH_LONG
            ).show()
        }
        finish()
    }

    private fun snoozeBlock() {
        val current = block ?: return
        val snoozed = BenjaminFranklinStore.snoozeTimeBlock(this, current.date, current.id) ?: return
        BenjaminFranklinReceiver.cancelTimeBlockNotification(this, current.id)
        BenjaminFranklinNotificationScheduler.scheduleTimeBlock(this, snoozed)
        finish()
    }

    private fun skipBlock() {
        val current = block ?: return
        BenjaminFranklinStore.markTimeBlockSkipped(this, current.date, current.id)
        BenjaminFranklinNotificationScheduler.cancelTimeBlock(this, current)
        finish()
    }

    companion object {
        private const val EXTRA_SHOW_NOT_NOW_OPTIONS =
            "com.kaleel.earnitv2.extra.BF_SHOW_NOT_NOW_OPTIONS"
        private const val EXTRA_START_IMMEDIATELY =
            "com.kaleel.earnitv2.extra.BF_START_IMMEDIATELY"

        fun intent(
            context: Context,
            block: PlannedTimeBlock,
            showNotNowOptions: Boolean,
            startImmediately: Boolean = false
        ): Intent = Intent(context, TimeBlockInterventionActivity::class.java).apply {
            putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_ID, block.id)
            putExtra(BenjaminFranklinReceiver.EXTRA_BLOCK_DATE, block.date.toString())
            putExtra(EXTRA_SHOW_NOT_NOW_OPTIONS, showNotNowOptions)
            putExtra(EXTRA_START_IMMEDIATELY, startImmediately)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
    }
}

@Composable
private fun TimeBlockInterventionScreen(
    block: PlannedTimeBlock,
    showNotNowOptions: Boolean,
    canSnooze: Boolean,
    onStart: () -> Unit,
    onNotNow: () -> Unit,
    onBackToQuestion: () -> Unit,
    onSnooze: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            "Benjamin Franklin Mode",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.weight(0.35f))
        Text(
            if (showNotNowOptions) "Choose what happens next" else "${block.title} starts now",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(block.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "${planningTimeLabel(block.startMinute)} – ${planningTimeLabel(block.endMinute)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            if (showNotNowOptions) {
                "Snooze the check-in or record that you're skipping this block."
            } else {
                "Are you doing what you planned?"
            },
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.weight(1f))
        if (showNotNowOptions) {
            if (canSnooze) {
                Button(onClick = onSnooze, modifier = Modifier.fillMaxWidth()) {
                    Text("Snooze 10 min")
                }
            }
            OutlinedButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Skip block")
            }
            OutlinedButton(onClick = onBackToQuestion, modifier = Modifier.fillMaxWidth()) {
                Text("Back")
            }
        } else {
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                Text("Start")
            }
            OutlinedButton(onClick = onNotNow, modifier = Modifier.fillMaxWidth()) {
                Text("Not now")
            }
        }
    }
}
