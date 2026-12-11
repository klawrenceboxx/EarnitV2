package com.kaleel.earnitv2

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

enum class RuleTypeOption(
    val title: String,
    val description: String,
    val example: String,
    val ruleType: EarnItRuleStore.RuleType
) {
    EarnRewardTime(
        title = "Earn Reward Time",
        description = "Time in a useful app earns time in a distracting one.",
        example = "e.g. 10 min of Duolingo earns 2 min of TikTok",
        ruleType = EarnItRuleStore.RuleType.EarnRewardTime
    ),
    CompleteToUnlock(
        title = "Complete to Unlock",
        description = "Finish a set amount first, then the app opens for the day.",
        example = "e.g. read 30 min before Instagram opens",
        ruleType = EarnItRuleStore.RuleType.CompleteToUnlock
    ),
    ScheduledBlock(
        title = "Scheduled Block",
        description = "Apps stay locked during the hours you choose.",
        example = "e.g. no YouTube on weekdays 9:00 to 17:00",
        ruleType = EarnItRuleStore.RuleType.ScheduledBlock
    )
}

@Composable
fun EarnItRuleTypeSelection(
    onBack: () -> Unit,
    onSelectRuleType: (EarnItRuleStore.RuleType) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    var selectedOption by remember { mutableStateOf(RuleTypeOption.EarnRewardTime) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        FlowTopBar(leftLabel = "Cancel", onLeft = onBack, rightText = "Step 1 of 3")
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ScreenHeadline(
                title = "What should unlock your apps?",
                subtitle = "Pick one. You can add more rules later."
            )
            Spacer(modifier = Modifier.size(4.dp))
            RuleTypeOption.entries.forEach { option ->
                RuleTypeCard(
                    option = option,
                    selected = selectedOption == option,
                    onClick = { selectedOption = option }
                )
            }
        }
        PrimaryPillButton(
            text = "Continue with ${selectedOption.title}",
            onClick = { onSelectRuleType(selectedOption.ruleType) },
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}

@Composable
private fun RuleTypeCard(
    option: RuleTypeOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val presentation = ruleTypePresentation(option.ruleType)
    RedesignCard(
        onClick = onClick,
        borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            IconTile(tint = presentation.accentColor, size = 40) {
                RuleTypeIcon(ruleType = option.ruleType, size = 30.dp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = option.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = option.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = option.example,
                    style = MaterialTheme.typography.bodySmall,
                    color = presentation.accentColor
                )
            }
        }
    }
}
