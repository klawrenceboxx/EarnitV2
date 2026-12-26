package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

/** PIN verified, 7-day wait served, EarnIt opened 2 days later: Strict Mode must be off, as the countdown screen promises. */
class PinTurnOffMissedWindowTest {
    @Test fun aServedPinWaitTurnsStrictModeOffHoweverLateTheAppIsOpened() {
        val week = 7L * 24 * 60 * 60_000
        val f = StrictFixture(StrictModeProtectionMethod.Pin, wait = week)
        f.store.beginGlobalDeactivation()
        f.store.verifyPin(f.pending()!!.id, "2468".toCharArray())
        f.now += week + 2L * 24 * 60 * 60_000
        // Same order as MainActivity.refreshStrictModeState().
        f.store.globalConfiguration()
        f.store.restoreCountdownAuthorization()
        f.store.completePinDeactivationIfReady()
        assertEquals(RuleStrictModeLifecycle.Disabled, f.store.globalConfiguration()?.lifecycle)
    }
}
