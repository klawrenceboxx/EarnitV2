package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The service passes the matched Rule entry (here the category token), not the visited host, to the
 * block screen and to the spending tick. Both re-evaluate that value with evaluateDomain.
 */
class AdultCategoryStaysBlockedTest {
    private val token = WebsiteCategory.Adult.token
    private val rule = EarnItRuleStore.Rule(
        id = "r", productivePackage = "learn", productiveName = "Learn", blockedApps = emptyList(),
        blockedDomains = listOf(token), rewardSecondsPerProductiveSecond = 2,
        activeDays = EarnItRuleStore.allDays.toSet(), startMinute = 0, endMinute = 1_440
    )

    /** BlockedActivity.currentAccess(): "allowed" makes onResume close the block screen at once. */
    @Test fun blockScreenForTheCategoryStaysDenied() {
        val matched = rule.blockedDomainForHost("pornhub.com")!!
        val access = RuleAccessEvaluator.evaluateDomain(listOf(rule), matched, 1, 600) {
            RuleAccessEvaluator.RuleRuntimeState(remainingRewardSeconds = 0)
        }
        assertFalse(access.allowed)
    }

    /** consumeRunnable: no spendRule stops charging Reward Time after the first second. */
    @Test fun rewardTimeKeepsBeingChargedOnTheCategory() {
        val matched = rule.blockedDomainForHost("pornhub.com")!!
        val access = RuleAccessEvaluator.evaluateDomain(listOf(rule), matched, 1, 600) {
            RuleAccessEvaluator.RuleRuntimeState(remainingRewardSeconds = 60)
        }
        assertEquals(rule, access.spendRule)
    }
}
