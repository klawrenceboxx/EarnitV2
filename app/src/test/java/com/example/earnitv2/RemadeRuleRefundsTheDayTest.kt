package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deleting a rule and making it again used to pay out the whole day's earn-app time a second time. */
class RemadeRuleRefundsTheDayTest {
    private val context = FakeLedgerContext()
    private val pro = FeatureAccessPolicy(EntitlementState(EntitlementStatus.Active))
    private val now = System.currentTimeMillis()
    private val hourAgo = now - 3_600_000L

    private fun use(rule: EarnItRuleStore.Rule, from: Long, to: Long) {
        RewardLedger.creditTrackedAppHandoff(context, listOf(rule), "com.duolingo", from, to)
    }
    private fun countedSeconds(id: String) =
        context.getSharedPreferences("earnit_reward_ledger", 0).getLong("${id}_tracked_handoff_seconds_com.duolingo", 0L)

    @Test fun aRemadeRuleIsNotPaidForTimeBeforeItWasMade() {
        val remade = ledgerRule().copy(id = "remade")
        EarnItRuleStore.saveRule(context, ledgerRule(), pro)
        EarnItRuleStore.deleteRule(context, "rule")
        EarnItRuleStore.saveRule(context, remade, pro)
        use(remade, hourAgo, now - 1_000L)
        assertEquals(0L, countedSeconds("remade"))
    }

    @Test fun aStretchAlreadyRunningCountsFromWhenTheRuleWasMade() {
        val remade = ledgerRule().copy(id = "remade")
        EarnItRuleStore.saveRule(context, remade, pro)
        val made = context.getSharedPreferences("earnit_reward_ledger", 0).getLong("remade_earns_from", 0L)
        use(remade, hourAgo, made + 600_000L)
        assertEquals(600L, countedSeconds("remade"))
    }

    @Test fun earlierUseOfTheEarnAppItselfIsNotPaidEither() {
        fun seconds(rule: EarnItRuleStore.Rule, vararg use: Stretch) =
            RewardLedger.activeProductiveUsageSecondsToday(context, mapOf("com.duolingo" to use.toList()), rule)
        val remade = ledgerRule().copy(id = "remade")
        val made = now - 600_000L
        RewardLedger.startEarningFrom(context, "remade", made)
        val before = Stretch(hourAgo, hourAgo + 900_000L)
        assertEquals(0L, seconds(remade, before))
        assertEquals(300L, seconds(remade, before, Stretch(made - 60_000L, made + 300_000L)))
        assertEquals(900L, seconds(ledgerRule(), before)) // a rule from before this version
        assertEquals(900L, seconds(remade.copy(type = EarnItRuleStore.RuleType.CompleteToUnlock), before))
    }

    @Test fun editingARuleKeepsItsDay() {
        EarnItRuleStore.saveRules(context, listOf(ledgerRule())) // a rule from before this version
        EarnItRuleStore.saveRule(context, ledgerRule(ratio = 5), pro)
        use(ledgerRule(ratio = 5), hourAgo, now)
        assertEquals(3_600L, countedSeconds("rule"))
    }

    /** What a Complete to Unlock rule asks for is today's total, which was never spent, so there is nothing to refund. */
    @Test fun completeToUnlockStillCountsTheWholeDay() {
        val complete = ledgerRule(type = EarnItRuleStore.RuleType.CompleteToUnlock)
        EarnItRuleStore.saveRule(context, complete, pro)
        use(complete, hourAgo, now)
        assertEquals(3_600L, countedSeconds("rule"))
    }

    /** The clock was days ahead when the rule was made. Put right, the rule must be able to earn again. */
    @Test fun aRuleMadeWithTheClockAheadCanStillEarn() {
        val rule = ledgerRule()
        RewardLedger.startEarningFrom(context, rule.id, now + 3 * 86_400_000L)
        use(rule, now, now + 601_000L)
        assertTrue("${countedSeconds("rule")}", countedSeconds("rule") in 600L..601L)
    }

    /** Made in Chrome while this phone was offline: it earns here from when Chrome made it. */
    @Test fun aRuleMadeOnAnotherDeviceEarnsFromWhenItWasMade() {
        val made = now - 600_000L
        val session = CloudSession("user", "user@example.com", "access", "refresh", now + 3_600_000L)
        CloudSyncStore(context).saveSession(session)
        val server = object : CloudSyncBackend {
            override val isConfigured = true
            override fun requestEmailCode(email: String) = CloudResult.Ok(Unit)
            override fun verifyEmailCode(email: String, code: String, nowMillis: Long) = CloudResult.Ok(session)
            override fun refresh(session: CloudSession, nowMillis: Long) = CloudResult.Ok(session)
            override fun signOut(session: CloudSession) = Unit
            override fun fetch(session: CloudSession, collection: String) = CloudResult.Ok(
                if (collection != SyncCollections.RULES) emptyList() else listOf(
                    SyncRecord(collection, "chrome", RuleSyncCodec.encode(ledgerRule().copy(id = "chrome")), made, false, "chrome-1", "chrome")
                )
            )
            override fun push(session: CloudSession, records: List<SyncRecord>) = CloudResult.Ok(Unit)
            override fun fetchLedger(session: CloudSession, day: String) = CloudResult.Ok(emptyList<LedgerRow>())
            override fun pushLedger(session: CloudSession, rows: List<LedgerRow>) = CloudResult.Ok(Unit)
            override fun pruneLedger(session: CloudSession, deviceId: String, beforeDay: String) = CloudResult.Ok(Unit)
        }
        assertEquals(CloudSyncOutcome.Synced, CloudSyncEngine(context, server, strictModeProtecting = { false }).sync().outcome)
        use(EarnItRuleStore.findRule(context, "chrome")!!, hourAgo, now)
        assertEquals(600L, countedSeconds("chrome"))
    }
}
