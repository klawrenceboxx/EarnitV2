package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The daily commitment and Plan My Tomorrow are part of how strict a Rule is, so Strict Mode covers them. */
class StrictModeCommitmentSwitchesTest {
    private val rule = strictTestRule(type = EarnItRuleStore.RuleType.CompleteToUnlock).copy(
        requirements = listOf(EarnItRuleStore.RuleRequirement(EarnItRuleStore.RuleApp("duo", "Duo"), 600)),
        requiresDailyCommitment = true
    )
    private val plan = PlanTomorrowSettings(enabled = true, ifMissed = PlanMissedAction.LockRules)

    @Test fun droppingTheDailyCommitmentNeedsTheUnlockAndAddingItDoesNot() {
        val without = rule.copy(requiresDailyCommitment = false)
        assertEquals(RestrictionClassification.LessRestrictive, RuleRestrictionPolicy.compare(rule, without).classification)
        assertEquals(RestrictionClassification.Stricter, RuleRestrictionPolicy.compare(without, rule).classification)
    }

    @Test fun onlyLooserPlanSettingsCountAsLooser() {
        listOf(
            plan.copy(enabled = false),
            plan.copy(ifMissed = PlanMissedAction.Remind),
            plan.copy(dueMinute = plan.dueMinute + 15),
            plan.copy(minimumHalfHours = plan.minimumHalfHours - 2)
        ).forEach { assertTrue("$it", PlanTomorrow.loosens(plan, it)) }
        listOf(
            plan,
            plan.copy(ifMissed = PlanMissedAction.BlockEverything),
            plan.copy(dueMinute = plan.dueMinute - 15),
            plan.copy(minimumHalfHours = plan.minimumHalfHours + 2)
        ).forEach { assertFalse("$it", PlanTomorrow.loosens(plan, it)) }
        // Off, or reminders only: nothing is locked, so nothing can get looser.
        assertFalse(PlanTomorrow.loosens(plan.copy(enabled = false), plan))
        assertFalse(PlanTomorrow.loosens(plan.copy(ifMissed = PlanMissedAction.Remind), plan.copy(enabled = false)))
    }

    @Test fun strictModeKeepsThePlanAndTheRulesPlanSwitchOn() {
        val context = FakeLedgerContext()
        context.getSharedPreferences("plan_tomorrow", 0).edit()
            .putBoolean("enabled", true).putString("if_missed", "LockRules")
            .putLong("armed_at", System.currentTimeMillis()).commit()
        val strict = GlobalStrictModeStore(SharedPreferencesStrictModeFoundationPersistence(context))
        strict.migrateToGlobal(StrictModeState())
        strict.requestGlobalActivation(StrictModeProtectionMethod.Charger, 0L, null)
        assertTrue(CloudSync.strictModeProtecting(context))

        assertFalse(PlanTomorrowStore.saveSettings(context, PlanTomorrowStore.settings(context).copy(enabled = false)))
        assertTrue(PlanTomorrowStore.settings(context).enabled)
        assertFalse(PlanTomorrowStore.setRequiredByRule(context, "rule", false))
        assertTrue(PlanTomorrowStore.requiredByRule(context, "rule"))
    }
}
