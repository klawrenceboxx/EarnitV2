package com.kaleel.earnitv2

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Saved Rules are decoded once, and again as soon as anything they are made from changes. */
class SavedRulesAreKeptTest {
    private fun saved(name: String) = EarnItRuleStore.encodeRules(
        listOf(
            EarnItRuleStore.Rule(
                id = "r", productivePackage = "learn", productiveName = "Learn", blockedApps = listOf(EarnItRuleStore.RuleApp("play", "Play")),
                rewardSecondsPerProductiveSecond = 1, activeDays = setOf(1), startMinute = 1_290, endMinute = 1_320, name = name
            )
        )
    )

    @After fun restore() { ClockTime.uses24Hour = false }

    @Test fun theSameTextGivesTheSameRules() =
        assertSame(EarnItRuleStore.savedRules(saved("One")), EarnItRuleStore.savedRules(saved("One")))

    @Test fun anEditIsSeenAtOnce() {
        assertEquals("One", EarnItRuleStore.savedRules(saved("One")).single().displayName)
        assertEquals("Two", EarnItRuleStore.savedRules(saved("Two")).single().displayName)
        assertEquals(emptyList<EarnItRuleStore.Rule>(), EarnItRuleStore.savedRules(null))
    }

    @Test fun labelsFollowThe24HourSetting() {
        val before = EarnItRuleStore.savedRules(saved("One")).single().scheduleLabel
        ClockTime.uses24Hour = true
        val after = EarnItRuleStore.savedRules(saved("One")).single().scheduleLabel
        assertEquals(before.replace("9:30 PM", "21:30").replace("10:00 PM", "22:00"), after)
    }
}
