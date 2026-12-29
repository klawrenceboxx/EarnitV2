package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

/** Editing a rule mid-day must neither hand back spent Reward Time nor throw away earned time. */
class EditingRuleRefundsSpentTimeTest {
    private val rule = ledgerRule(ratio = 2)
    private val stricter = ledgerRule(ratio = 2, blocked = listOf("com.instagram.android", "com.reddit.frontpage"))

    @Test fun addingALockedAppDoesNotRefundSpentTime() {
        val context = FakeLedgerContext()
        RewardLedger.creditProductiveUsage(context, rule, 3_000L)
        RewardLedger.consumeRewardSeconds(context, rule, 600L)
        assertEquals(0L, RewardLedger.snapshot(context, rule).remainingRewardSeconds)

        // Strict Mode lets this edit through without asking, because it only adds a locked app.
        assertEquals(RestrictionClassification.Stricter, RuleRestrictionPolicy.compare(rule, stricter).classification)
        val afterEdit = RewardLedger.creditProductiveUsage(context, stricter, 3_000L)
        assertEquals(0L, afterEdit.remainingRewardSeconds)
    }

    @Test fun editingKeepsDeepWorkReward() {
        val context = FakeLedgerContext()
        RewardLedger.creditDeepWork(context, rule, "session", 1_800L)
        assertEquals(360L, RewardLedger.snapshot(context, stricter).remainingRewardSeconds)
    }

    @Test fun editingKeepsTimeFromAnIncludedWebsite() {
        val context = FakeLedgerContext()
        val start = 1_700_000_000_000L
        RewardLedger.creditTrackedAppHandoff(context, listOf(rule), "com.duolingo", start, start + 600_000L)
        RewardLedger.snapshot(context, stricter)
        assertEquals(600L, context.getSharedPreferences("earnit_reward_ledger", 0).getLong("rule_tracked_handoff_seconds_com.duolingo", 0L))
    }

    /** Adding an app you already used for an hour must not pay that hour out at once. */
    @Test fun aNewEarnAppOnlyEarnsFromNowOn() {
        val context = FakeLedgerContext()
        RewardLedger.creditProductiveUsage(context, rule, 600L)
        val withChat = rule.copy(productiveApps = rule.earnApps + EarnItRuleStore.RuleApp("com.whatsapp", "WhatsApp"))
        assertEquals(120L, RewardLedger.creditProductiveUsage(context, withChat, 4_200L).rewardIssuedSeconds)
        assertEquals(240L, RewardLedger.creditProductiveUsage(context, withChat, 4_800L).rewardIssuedSeconds)
    }

    @Test fun removingAnEarnAppKeepsTheRestEarning() {
        val context = FakeLedgerContext()
        val both = rule.copy(productiveApps = rule.earnApps + EarnItRuleStore.RuleApp("org.lichess.mobileV2", "Lichess"))
        RewardLedger.creditProductiveUsage(context, both, 3_000L)
        RewardLedger.creditProductiveUsage(context, rule, 600L)
        assertEquals(720L, RewardLedger.creditProductiveUsage(context, rule, 1_200L).rewardIssuedSeconds)
    }
}
