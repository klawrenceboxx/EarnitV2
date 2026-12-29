package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppWebsitesTest {
    private val instagram = "com.instagram.android"
    private val duolingo = "com.duolingo"

    private fun rule(
        type: EarnItRuleStore.RuleType = EarnItRuleStore.RuleType.EarnRewardTime,
        appWebsites: Map<String, String> = emptyMap(),
        requirements: List<EarnItRuleStore.RuleRequirement> = emptyList()
    ) = EarnItRuleStore.Rule(
        id = "r1",
        productivePackage = duolingo,
        productiveName = "Duolingo",
        blockedApps = listOf(EarnItRuleStore.RuleApp(instagram, "Instagram")),
        rewardSecondsPerProductiveSecond = 2,
        activeDays = EarnItRuleStore.allDays.toSet(),
        startMinute = 0,
        endMinute = 1_440,
        type = type,
        requirements = requirements,
        appWebsites = appWebsites
    )

    @Test
    fun everyCatalogWebsiteIsAlreadyNormalized() {
        listOf(instagram, duolingo, "notion.id", "com.whoop.android", "com.td").forEach { packageName ->
            val website = requireNotNull(AppWebsites.forPackage(packageName))
            assertEquals(website, DomainNormalizer.normalize(website))
        }
    }

    @Test
    fun promptsOnlyWhenThereIsSomethingToAsk() {
        assertEquals("duolingo.com", WebsitePrompt.forCountedApp(duolingo, "Duolingo")?.website)
        assertNull(WebsitePrompt.forCountedApp("org.readera", "ReadEra"))
        assertEquals("instagram.com", WebsitePrompt.forBlockedApp(instagram, "Instagram", emptyList())?.website)
        assertNull(WebsitePrompt.forBlockedApp(instagram, "Instagram", listOf("instagram.com")))
    }

    @Test
    fun removingAnAppAsksAboutItsWebsiteUnlessAnotherAppSharesIt() {
        val docs = "com.google.android.apps.docs.editors.docs"
        val sheets = "com.google.android.apps.docs.editors.sheets"
        assertEquals(
            WebsitePrompt.Kind.StopBlocking,
            WebsitePrompt.forUnblockedApp(docs, "Docs", listOf("docs.google.com"), emptySet())?.kind
        )
        assertNull(WebsitePrompt.forUnblockedApp(docs, "Docs", listOf("docs.google.com"), setOf(sheets)))
        assertNull(WebsitePrompt.forUnblockedApp(docs, "Docs", emptyList(), emptySet()))
    }

    @Test
    fun takingAWebsiteOffTheListMeansAppOnlyAndPuttingItBackUndoesThat() {
        val removed = AppWebsites.choicesAfterDomainEdit(emptyMap(), setOf(instagram), listOf("instagram.com"), emptyList())
        assertEquals(mapOf(instagram to AppWebsites.APP_ONLY), removed)
        val restored = AppWebsites.choicesAfterDomainEdit(removed, setOf(instagram), emptyList(), listOf("instagram.com"))
        assertTrue(restored.isEmpty())
    }

    @Test
    fun savesOnlyAnswersThatStillMatterToTheRule() {
        val choices = mapOf(duolingo to "duolingo.com", instagram to AppWebsites.APP_ONLY, "com.chess" to "chess.com")
        assertEquals(
            mapOf(duolingo to "duolingo.com", instagram to AppWebsites.APP_ONLY),
            AppWebsites.choicesForRule(choices, setOf(duolingo), setOf(instagram), emptyList())
        )
        assertEquals(
            mapOf(duolingo to "duolingo.com"),
            AppWebsites.choicesForRule(choices, setOf(duolingo), setOf(instagram), listOf("instagram.com"))
        )
    }

    @Test
    fun includedWebsiteCountsForItsApp() {
        assertEquals(setOf(duolingo), rule(appWebsites = mapOf(duolingo to "duolingo.com")).countedAppsForHost("www.duolingo.com"))
        assertTrue(rule(appWebsites = mapOf(duolingo to AppWebsites.APP_ONLY)).countedAppsForHost("duolingo.com").isEmpty())
        assertTrue(rule().countedAppsForHost("duolingo.com").isEmpty())
        val notion = EarnItRuleStore.RuleRequirement(EarnItRuleStore.RuleApp("notion.id", "Notion"), 600L)
        val complete = rule(EarnItRuleStore.RuleType.CompleteToUnlock, mapOf("notion.id" to "notion.com"), listOf(notion))
        assertEquals(setOf("notion.id"), complete.countedAppsForHost("app.notion.com"))
    }

    @Test
    fun renamedSitesMatchUnderEitherAddress() {
        assertTrue(DomainMatcher.matches("notion.so", "app.notion.com"))
        assertTrue(DomainMatcher.matches("threads.com", "threads.net"))
        assertFalse(DomainMatcher.matches("notion.so", "notnotion.com"))
    }

    @Test
    fun answersSurviveStorageAndOldRulesKeepTheirExactEncoding() {
        val saved = rule(appWebsites = mapOf(duolingo to "duolingo.com", instagram to AppWebsites.APP_ONLY))
        assertEquals(saved.appWebsites, EarnItRuleStore.decodeRules(EarnItRuleStore.encodeRules(listOf(saved))).single().appWebsites)
        assertEquals(18, EarnItRuleStore.encodeRules(listOf(rule())).split("\u001F").size)
    }

    @Test
    fun syncPayloadCarriesAnswersAndStaysVersionOneWithoutThem() {
        val answered = rule(appWebsites = mapOf(duolingo to "duolingo.com", instagram to AppWebsites.APP_ONLY))
        val payload = RuleSyncCodec.encode(answered)
        assertTrue(payload.contains(""""appSites":{"com.duolingo":"duolingo.com","com.instagram.android":""}"""))
        assertTrue(payload.contains(""""v":2"""))
        assertEquals(payload, RuleSyncCodec.encode(requireNotNull(RuleSyncCodec.decode("r1", payload))))
        val unanswered = RuleSyncCodec.encode(rule())
        assertTrue(unanswered.contains(""""v":1"""))
        assertFalse(unanswered.contains("appSites"))
    }

    @Test
    fun choosingAppOnlyForABlockedAppIsLessRestrictive() {
        val before = rule()
        val after = rule(appWebsites = mapOf(instagram to AppWebsites.APP_ONLY))
        assertEquals(RestrictionClassification.LessRestrictive, RuleRestrictionPolicy.compare(before, after).classification)
        assertEquals(RestrictionClassification.Stricter, RuleRestrictionPolicy.compare(after, before).classification)
    }

    @Test
    fun websiteSessionCreditsWholeSecondsWithoutLosingFractions() {
        val session = CountedWebsiteSession(maxGapMillis = 15_000L)
        assertNull(session.observe("duolingo.com", 1_000L))
        assertEquals(CountedWebsiteSession.Credit("duolingo.com", 1_000L, 6_000L), session.observe("duolingo.com", 6_700L))
        // The address bar is hidden: still the same page.
        assertEquals(CountedWebsiteSession.Credit("duolingo.com", 6_000L, 11_000L), session.observe(null, 11_400L))
        // Moving to another page credits the first one, then starts the next.
        assertEquals("duolingo.com", session.observe("notion.com", 13_000L)?.host)
        assertEquals(CountedWebsiteSession.Credit("notion.com", 13_000L, 15_000L), session.stop(15_000L))
        assertFalse(session.isActive)
    }

    @Test
    fun websiteSessionIgnoresGapsWhileThePhoneSlept() {
        val session = CountedWebsiteSession(maxGapMillis = 15_000L)
        session.observe("duolingo.com", 0L)
        assertNull(session.observe("duolingo.com", 600_000L))
        assertEquals(CountedWebsiteSession.Credit("duolingo.com", 600_000L, 603_000L), session.stop(603_000L))
    }
}
