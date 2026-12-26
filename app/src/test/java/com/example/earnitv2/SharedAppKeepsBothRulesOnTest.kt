package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two Earn Rules may lock the same app. Saving one used to switch the other off without a word. */
class SharedAppKeepsBothRulesOnTest {
    private val context = FakeLedgerContext()
    private val pro = FeatureAccessPolicy(EntitlementState(EntitlementStatus.Active))
    private val first = strictTestRule("first").copy(blockedApps = listOf(EarnItRuleStore.RuleApp("clock", "Clock")))
    private val second = strictTestRule("second").let { it.copy(blockedApps = it.blockedApps + EarnItRuleStore.RuleApp("tiktok", "TikTok")) }
    private val edited = first.copy(blockedApps = first.blockedApps + strictTestRule().blockedApps)

    @Test fun addingAnAppToOneRuleDoesNotSwitchOffAnother() {
        EarnItRuleStore.saveRules(context, listOf(first, second))
        // Strict Mode lets this edit through: it only adds a locked app.
        assertEquals(RestrictionClassification.Stricter, RuleRestrictionPolicy.compare(first, edited).classification)
        EarnItRuleStore.saveRule(context, edited, pro)
        assertEquals(listOf("first" to true, "second" to true), EarnItRuleStore.getRules(context, pro).map { it.id to it.enabled })
    }

    @Test fun theSharedAppOpensOnlyWhenBothRulesHaveTimeLeft() {
        fun allowed(vararg left: Pair<String, Long>) = RuleAccessEvaluator.evaluate(listOf(edited, second), "ig", 1, 600) { rule ->
            RuleAccessEvaluator.RuleRuntimeState(remainingRewardSeconds = left.toMap()[rule.id] ?: 0L)
        }.allowed
        assertTrue(allowed("first" to 60L, "second" to 60L))
        assertFalse(allowed("first" to 60L))
        assertFalse(allowed("second" to 60L))
    }
}
