package com.kaleel.earnitv2

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlannedBlockFocusCoordinatorInstrumentedTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        clearState()
        SharedPreferencesEntitlementRepository(
            context,
            allowDebugOverrides = true,
            betaEntitlement = false
        ).simulate(EntitlementState(EntitlementStatus.Active, EntitlementSource.Debug))
    }

    @After
    fun tearDown() {
        val session = DeepWorkStore.load(context)
        if (session.phase != DeepWorkPhase.Inactive) {
            DeepWorkStore.finish(
                context,
                session,
                session.elapsedSeconds(SystemClock.elapsedRealtime(), System.currentTimeMillis())
            )
        }
        clearState()
    }

    @Test
    fun protectedBlockOwnsAndFinishesTheDeepWorkSessionItCreates() {
        val block = protectedBlock("owned")
        BenjaminFranklinStore.saveTimeBlock(context, block)

        val started = PlannedBlockFocusCoordinator.start(context, block.date, block.id)!!
        val session = DeepWorkStore.load(context)

        assertEquals(PlannedBlockProtectionState.StartedOwnedSession, started.protectionState)
        assertEquals(TimeBlockStatus.Active, started.block.status)
        assertTrue(started.block.ownsDeepWorkSession)
        assertEquals(block.id, session.plannedBlockId)
        assertEquals(DeepWorkPhase.Active, session.phase)

        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)

        assertEquals(
            TimeBlockStatus.Completed,
            BenjaminFranklinStore.getTimeBlocks(context, block.date).single().status
        )
        assertEquals(DeepWorkPhase.Inactive, DeepWorkStore.load(context).phase)
    }

    @Test
    fun protectedBlockCanReuseButCannotEndAnIndependentDeepWorkSession() {
        val independent = DeepWorkStore.activate(context, DeepWorkStore.begin(context, goal = null))
        val block = protectedBlock("borrowed")
        BenjaminFranklinStore.saveTimeBlock(context, block)

        val started = PlannedBlockFocusCoordinator.start(context, block.date, block.id)!!
        assertEquals(PlannedBlockProtectionState.ReusedExistingSession, started.protectionState)
        assertFalse(started.block.ownsDeepWorkSession)
        assertEquals(independent.sessionId, started.block.linkedDeepWorkSessionId)

        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)

        assertEquals(independent.sessionId, DeepWorkStore.load(context).sessionId)
        assertEquals(DeepWorkPhase.Active, DeepWorkStore.load(context).phase)
    }

    @Test
    fun finishingProtectedBlockCreditsLinkedDeepWorkOnlyOnce() {
        val rule = earnRule("earning")
        EarnItRuleStore.saveRules(context, listOf(rule))
        DeepWorkStore.linkRule(context, rule.id)
        val block = protectedBlock("credited")
        BenjaminFranklinStore.saveTimeBlock(context, block)
        PlannedBlockFocusCoordinator.start(context, block.date, block.id)
        val session = DeepWorkStore.load(context).copy(
            baseElapsedSeconds = 300L,
            startedElapsedRealtime = SystemClock.elapsedRealtime(),
            startedWallClock = System.currentTimeMillis()
        )
        DeepWorkStore.save(context, session)

        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)
        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)

        assertEquals(30L, RewardLedger.snapshot(context, rule).remainingRewardSeconds)
    }

    @Test
    fun finishingABlockDoesNotMutateOrBypassExistingRules() {
        val rule = earnRule("scheduled").copy(type = EarnItRuleStore.RuleType.ScheduledBlock)
        EarnItRuleStore.saveRules(context, listOf(rule))
        val before = EarnItRuleStore.getRules(context)
        val block = protectedBlock("rule-safe").copy(focusProtectionEnabled = false)
        BenjaminFranklinStore.saveTimeBlock(context, block)

        PlannedBlockFocusCoordinator.start(context, block.date, block.id)
        PlannedBlockFocusCoordinator.finishBlock(context, block.date, block.id)

        val after = EarnItRuleStore.getRules(context)
        val denial = RuleAccessEvaluator.evaluateRule(
            after.single(),
            day = 1,
            minuteOfDay = 12 * 60,
            state = RuleAccessEvaluator.RuleRuntimeState()
        )
        assertEquals(before, after)
        assertEquals(RuleAccessEvaluator.DenialReason.ScheduledBlockActive, denial?.reason)
    }

    private fun protectedBlock(id: String) = PlannedTimeBlock(
        id = id,
        date = LocalDate.now(),
        title = "Deep Work",
        startMinute = 0,
        endMinute = 1_440,
        accountabilityEnabled = true,
        createdAtMillis = 1L,
        focusProtectionEnabled = true
    )

    private fun earnRule(id: String) = EarnItRuleStore.Rule(
        id = id,
        productivePackage = "focus",
        productiveName = "Focus",
        blockedApps = listOf(EarnItRuleStore.RuleApp("social", "Social")),
        rewardSecondsPerProductiveSecond = 1,
        activeDays = EarnItRuleStore.allDays.toSet(),
        startMinute = 0,
        endMinute = 1_440,
        enabled = true,
        type = EarnItRuleStore.RuleType.EarnRewardTime
    )

    private fun clearState() {
        listOf(
            "benjamin_franklin_mode",
            "deep_work",
            "earnit_debug_entitlement",
            "earnit_reward_ledger",
            "earnit_rule"
        ).forEach { name ->
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
