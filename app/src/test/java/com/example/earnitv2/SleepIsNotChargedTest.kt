package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The clock is ticked every second while a reward app is used. A gap of hours means the phone slept. */
class SleepIsNotChargedTest {
    @Test fun aNightAsleepIsNotSpent() {
        val clock = ProtectedUsageClock()
        clock.start(ProtectedUsageClock.Key("r", "com.instagram.android"), 1_000L)
        assertEquals(1L, clock.tick(2_000L))
        val charged = clock.tick(2_000L + 8 * 60 * 60 * 1_000L)
        assertTrue("charged $charged seconds for a phone that was asleep", charged <= 10L)
    }
}
