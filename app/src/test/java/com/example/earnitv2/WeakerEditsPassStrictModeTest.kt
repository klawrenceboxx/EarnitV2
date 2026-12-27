package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

/** Edits that make a Rule easier but are let through by Strict Mode. */
class WeakerEditsPassStrictModeTest {
    private fun classify(before: EarnItRuleStore.Rule, after: EarnItRuleStore.Rule) =
        RuleRestrictionPolicy.compare(before, after).classification

    @Test fun addingAnEarnAppIsWeaker() {
        val rule = strictTestRule()
        assertEquals(RestrictionClassification.LessRestrictive,
            classify(rule, rule.copy(productiveApps = rule.productiveApps + EarnItRuleStore.RuleApp("com.android.chrome", "Chrome"))))
    }

    @Test fun removingAnEarnAppIsStricter() {
        val rule = strictTestRule().let { it.copy(productiveApps = it.productiveApps + EarnItRuleStore.RuleApp("book", "Books")) }
        assertEquals(RestrictionClassification.Stricter,
            classify(rule, rule.copy(productiveApps = rule.productiveApps.take(1))))
    }

    @Test fun countingAnEarnAppsWebsiteTooIsWeaker() {
        val rule = strictTestRule().copy(appWebsites = mapOf("duo" to AppWebsites.APP_ONLY))
        assertEquals(RestrictionClassification.LessRestrictive,
            classify(rule, rule.copy(appWebsites = mapOf("duo" to "duolingo.com"))))
    }
}
