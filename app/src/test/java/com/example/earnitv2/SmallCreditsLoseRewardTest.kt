package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ten productive minutes must earn the same whether they are credited at once or in small steps. */
class SmallCreditsLoseRewardTest {
    private fun earned(ratio: Int, stepSeconds: Int): Long {
        val context = FakeLedgerContext()
        val rule = ledgerRule(ratio)
        for (total in stepSeconds..600 step stepSeconds) RewardLedger.creditProductiveUsage(context, rule, total.toLong())
        return RewardLedger.snapshot(context, rule).rewardIssuedSeconds
    }

    @Test fun controlOneBigStepAlreadyWorks() = assertEquals(60L, earned(ratio = 1, stepSeconds = 600))
    @Test fun oneSecondStepsAtTenToOne() = assertEquals(60L, earned(ratio = 1, stepSeconds = 1))
    @Test fun oneSecondStepsAtTenToTwo() = assertEquals(120L, earned(ratio = 2, stepSeconds = 1))
    @Test fun oneSecondStepsAtTenToFive() = assertEquals(300L, earned(ratio = 5, stepSeconds = 1))
    @Test fun fiveSecondStepsAtTenToOne() = assertEquals(60L, earned(ratio = 1, stepSeconds = 5))
    @Test fun fiveSecondStepsAtTenToFive() = assertEquals(300L, earned(ratio = 5, stepSeconds = 5))

    /** What the service does on a page that changes all the time (a chess clock, a lesson). */
    @Test fun countedWebsiteWithALivePageEarnsReward() {
        val context = FakeLedgerContext()
        val rule = ledgerRule(ratio = 2)
        val session = CountedWebsiteSession(maxGapMillis = 15_000L)
        val start = 1_700_000_000_000L
        for (now in start..start + 600_000L step 250L) {
            val credit = session.observe("duolingo.com", now) ?: continue
            RewardLedger.creditTrackedAppHandoff(context, listOf(rule), "com.duolingo", credit.startedAtMillis, credit.endedAtMillis)
            RewardLedger.creditProductiveUsage(context, rule, trackedSeconds(context))
        }
        assertEquals(120L, RewardLedger.snapshot(context, rule).rewardIssuedSeconds)
    }

    private fun trackedSeconds(context: FakeLedgerContext) =
        context.getSharedPreferences("earnit_reward_ledger", 0).getLong("rule_tracked_handoff_seconds_com.duolingo", 0L)
}
