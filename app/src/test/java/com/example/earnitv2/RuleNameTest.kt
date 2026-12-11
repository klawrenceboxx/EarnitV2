package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleNameTest {
    private fun rule(name: String = "") = EarnItRuleStore.Rule(
        id = "rule_1",
        productivePackage = "com.duolingo",
        productiveName = "Duolingo",
        blockedApps = listOf(EarnItRuleStore.RuleApp("com.instagram.android", "Instagram")),
        rewardSecondsPerProductiveSecond = 2,
        activeDays = EarnItRuleStore.allDays.toSet(),
        startMinute = 0,
        endMinute = 1_440,
        name = name
    )

    @Test
    fun nameSurvivesStorageRoundTrip() {
        val decoded = EarnItRuleStore.decodeRules(EarnItRuleStore.encodeRules(listOf(rule("Duolingo for Instagram"))))
        assertEquals("Duolingo for Instagram", decoded.single().name)
    }

    @Test
    fun rulesSavedBeforeNamesDecodeWithBlankName() {
        val encoded = EarnItRuleStore.encodeRules(listOf(rule()))
        val withoutNameField = encoded.substringBeforeLast('\u001F')
        assertEquals("", EarnItRuleStore.decodeRules(withoutNameField).single().name)
    }

    @Test
    fun blankNameFallsBackToFirstLockedApp() {
        assertEquals("Instagram", rule().displayName)
        assertEquals("Night", rule("  Night ").displayName)
    }

    @Test
    fun unnamedRulePayloadHasNoNameKeySoExistingSyncStaysStable() {
        assertFalse(RuleSyncCodec.encode(rule()).contains("\"name\":\"Duolingo for"))
        assertFalse(RuleSyncCodec.encode(rule()).contains("\"name\":\"\""))
        assertTrue(RuleSyncCodec.encode(rule("Night")).contains("\"name\":\"Night\""))
        assertEquals("Night", RuleSyncCodec.decode("rule_1", RuleSyncCodec.encode(rule("Night")))?.name)
    }
}

class WebsiteCategoryTest {
    private val adult = WebsiteCategory.Adult.token

    @Test
    fun adultCategoryBlocksKnownAndKeywordSites() {
        assertTrue(DomainMatcher.matches(adult, "www.pornhub.com"))
        assertTrue(DomainMatcher.matches(adult, "de.xhamster.com"))
        assertTrue(DomainMatcher.matches(adult, "somethingporn.net"))
        assertTrue(DomainMatcher.matches(adult, "example.xxx"))
        assertTrue(DomainMatcher.matches(adult, "free-sex.example.com"))
    }

    @Test
    fun adultCategoryLeavesOrdinarySitesAlone() {
        assertFalse(DomainMatcher.matches(adult, "www.essex.ac.uk"))
        assertFalse(DomainMatcher.matches(adult, "youtube.com"))
        assertFalse(DomainMatcher.matches(adult, "middlesex.gov"))
        assertEquals("All adult sites", websiteLabel(adult))
        assertEquals("youtube.com", websiteLabel("youtube.com"))
    }
}

class AnalyticsWeekTest {
    private val zone = java.time.ZoneId.of("America/New_York")

    @Test
    fun weekRunsMondayToSundayAndStopsAtNow() {
        val wednesday = java.time.LocalDate.of(2026, 12, 9)
        val now = wednesday.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val week = AnalyticsPeriods.week(wednesday, now, zone)
        assertEquals(java.time.LocalDate.of(2026, 12, 7), week.dates.first())
        assertEquals(java.time.LocalDate.of(2026, 12, 13), week.dates.last())
        assertEquals(now, week.endMillis)
        val previous = AnalyticsPeriods.previousWeek(wednesday, now, zone)
        assertEquals(java.time.LocalDate.of(2026, 11, 30), previous.dates.first())
        assertEquals(week.endMillis - week.startMillis, previous.endMillis - previous.startMillis)
    }

    @Test
    fun weekLabelsNameThisAndLastWeek() {
        val thisMonday = java.time.LocalDate.of(2026, 12, 7)
        assertEquals("This week, Dec 7 – 13", analyticsWeekLabel(thisMonday, thisMonday, java.util.Locale.US))
        assertEquals("Last week, Nov 30 – Dec 6", analyticsWeekLabel(thisMonday.minusWeeks(1), thisMonday, java.util.Locale.US))
    }
}

class DeepWorkEarningTest {
    private fun rule(id: String, type: EarnItRuleStore.RuleType) = EarnItRuleStore.Rule(
        id = id,
        productivePackage = "com.duolingo",
        productiveName = "Duolingo",
        blockedApps = listOf(EarnItRuleStore.RuleApp("com.instagram.android", "Instagram")),
        rewardSecondsPerProductiveSecond = 2,
        activeDays = EarnItRuleStore.allDays.toSet(),
        startMinute = 0,
        endMinute = 1_440,
        type = type
    )

    @Test
    fun linkedEarnRuleWins() {
        val rules = listOf(rule("a", EarnItRuleStore.RuleType.EarnRewardTime), rule("b", EarnItRuleStore.RuleType.EarnRewardTime))
        assertEquals("b", deepWorkEarningRule(rules, "b")?.id)
    }

    @Test
    fun withoutALinkDeepWorkEarnsForTheFirstEarnRule() {
        val rules = listOf(rule("block", EarnItRuleStore.RuleType.ScheduledBlock), rule("earn", EarnItRuleStore.RuleType.EarnRewardTime))
        assertEquals("earn", deepWorkEarningRule(rules, null)?.id)
        assertEquals("earn", deepWorkEarningRule(rules, "deleted")?.id)
    }

    @Test
    fun earnedClockTicksInSeconds() {
        assertEquals("+0:01", formatDeepWorkEarnedClock(1))
        assertEquals("+1:05", formatDeepWorkEarnedClock(65))
        assertEquals("+1:00:00", formatDeepWorkEarnedClock(3600))
    }
}
