package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Keep it on for 1 hour" was only shown on the review screen. Strict Mode stayed on until it was turned off by hand. */
class StrictModeChosenLengthTest {
    private val hour = 60 * 60_000L
    private var now = 1_000L
    private val persistence = SharedPreferencesStrictModeFoundationPersistence(FakeLedgerContext())
    private fun store() = GlobalStrictModeStore(persistence, nowMillis = { now }).also { it.migrateToGlobal(StrictModeState()) }

    @Test fun itTurnsOffWhenTheChosenTimeIsUpAndNotBefore() {
        store().requestGlobalActivation(StrictModeProtectionMethod.Charger, delayMillis = 30_000L, deactivationWaitMillis = null, activeForMillis = hour)
        now += 30_000L + hour - 1
        assertTrue(store().globalConfiguration()!!.protectsLessRestrictiveChanges())
        now += 1
        assertEquals(RuleStrictModeLifecycle.Disabled, store().globalConfiguration()?.lifecycle)
    }

    @Test fun aRequestStillWaitingWhenItEndsIsDropped() {
        store().requestGlobalActivation(StrictModeProtectionMethod.Charger, 0L, null, activeForMillis = hour)
        store().beginGlobalDeactivation(ChargingState(false, false))
        now += hour
        store().globalConfiguration()
        assertEquals(null, store().activePendingAction(GlobalStrictModeStore.GLOBAL_CONFIGURATION_ID))
    }

    @Test fun changingHowItIsProtectedKeepsTheEndTime() {
        store().requestGlobalActivation(StrictModeProtectionMethod.Charger, 0L, null, activeForMillis = hour)
        store().replaceMethodAfterConfirmation(GlobalStrictModeStore.GLOBAL_CONFIGURATION_ID, StrictModeProtectionMethod.Countdown, 60_000L)
        assertTrue(store().globalConfiguration()!!.protectsLessRestrictiveChanges())
        now += hour
        assertFalse(store().globalConfiguration()!!.protectsLessRestrictiveChanges())
    }

    @Test fun untilITurnItOffHasNoEndAndTheOldEndIsForgotten() {
        store().requestGlobalActivation(StrictModeProtectionMethod.Charger, 0L, null, activeForMillis = hour)
        now += hour
        store().globalConfiguration()
        store().requestGlobalActivation(StrictModeProtectionMethod.Charger, 0L, null)
        now += 1_000 * hour
        assertTrue(store().globalConfiguration()!!.protectsLessRestrictiveChanges())
    }
}
