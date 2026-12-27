package com.kaleel.earnitv2

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** One tap must not be enough to get rid of a Rule. */
class RuleShortcutsTest {
    @get:Rule val compose = createComposeRule()

    private val ready = PermissionSetupUiState(EarnItPermissionStatus.Granted, EarnItPermissionStatus.Granted, true, false, emptyList())
    private val rule = EarnItRuleStore.Rule(
        id = "rule", productivePackage = "duo", productiveName = "Duo",
        blockedApps = listOf(EarnItRuleStore.RuleApp("ig", "Instagram")), rewardSecondsPerProductiveSecond = 2,
        activeDays = EarnItRuleStore.allDays.toSet(), startMinute = 0, endMinute = 1_440, type = EarnItRuleStore.RuleType.EarnRewardTime,
        productiveApps = listOf(EarnItRuleStore.RuleApp("duo", "Duo"))
    )
    private val home = homeRuleUiState(RuleDashboardState(rule, 0L, 0L), usageAccessGranted = true, appBlockingEnabled = true)

    @Test fun deletingWaitsTenSecondsAndThenAsksAgain() {
        val deleted = mutableListOf<String>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            EarnitV2Theme {
                EarnItRuleDetail(
                    homeRule = home, detail = EarnItUiStateAdapters.ruleDetail(home.card, rule), pausedUntilMillis = null,
                    permissionState = ready, onBack = {}, onOpenEarnApp = {}, onOpenUsageAccessSettings = {},
                    onOpenAccessibilitySettings = {}, onEditRule = {}, onPauseRuleFor = { _, _, _ -> }, onResumeRule = {},
                    onToggleDailyCommitment = { _, _ -> }, onTodosChanged = {}, isProtectedByStrictMode = false,
                    strictModeConfiguration = null, onOpenStrictMode = {}, onStrictModeTick = {}, onProtectedActionBlocked = {},
                    onDeleteRule = { deleted += it.id }
                )
            }
        }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Delete Rule").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(emptyList<String>(), deleted)
        compose.onNodeWithText("Delete available in", substring = true).assertIsNotEnabled()
        compose.mainClock.advanceTimeBy(9_000)
        assertEquals(emptyList<String>(), deleted)
        compose.onNodeWithText("Delete rule").performClick()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(listOf("rule"), deleted)
    }

    @Test fun homeHasNoWayAroundTheWaits() {
        compose.setContent {
            EarnitV2Theme {
                EarnItHome(
                    rules = listOf(home), permissionState = ready, deepWorkActive = false, onOpenDeepWork = {}, onAddRule = {},
                    onOpenEarnApp = {}, onOpenUsageAccessSettings = {}, onOpenAccessibilitySettings = {}, onContinueSetup = {},
                    onOpenSettings = {}, onOpenRuleDetail = {}
                )
            }
        }
        compose.onNodeWithText("+ Add Rule").assertIsDisplayed()
        compose.onNodeWithText("Temporary Rule management").assertDoesNotExist()
    }
}
