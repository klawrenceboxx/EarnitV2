package com.kaleel.earnitv2

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictModeDailyBreakTest {
    private val zone = ZoneId.of("America/Toronto")

    @Test fun cannotEnableWhileStrictModeIsProtectingButCanDisable() {
        val f = fixture()
        assertFalse(f.store.setEnabled(true, strictModeProtecting = true))
        assertFalse(f.store.status().enabled)
        assertTrue(f.store.setEnabled(true, strictModeProtecting = false))
        assertTrue(f.store.setEnabled(false, strictModeProtecting = true))
        assertFalse(f.store.status().enabled)
    }

    @Test fun breakRunsTenMinutesThenEndsByItself() {
        val f = fixture(enabled = true)
        val started = f.store.start() as DailyBreakStartResult.Started
        assertEquals(f.clock.now + StrictModeDailyBreakStore.BREAK_DURATION_MILLIS, started.endsAtMillis)
        assertTrue(f.store.isBreakActive())
        f.clock.now += StrictModeDailyBreakStore.BREAK_DURATION_MILLIS - 1
        assertTrue(f.store.isBreakActive())
        f.clock.now += 1
        assertFalse(f.store.isBreakActive())
    }

    @Test fun onlyOneBreakPerDayAndItResetsAtMidnight() {
        val f = fixture(enabled = true)
        f.store.start()
        f.store.end()
        assertFalse(f.store.isBreakActive())
        assertTrue(f.store.status().usedToday)
        assertTrue(f.store.start() is DailyBreakStartResult.Rejected)

        f.clock.now = millis(LocalDateTime.of(2026, 11, 28, 0, 0, 1))
        assertFalse(f.store.status().usedToday)
        assertTrue(f.store.start() is DailyBreakStartResult.Started)
    }

    @Test fun movingTheClockBackDoesNotGrantAnotherBreak() {
        val f = fixture(enabled = true)
        f.store.start()
        f.clock.now = millis(LocalDateTime.of(2026, 11, 26, 12, 0))
        assertTrue(f.store.status().usedToday)
        assertFalse(f.store.isBreakActive())
        assertTrue(f.store.start() is DailyBreakStartResult.Rejected)
    }

    @Test fun disabledFeatureCannotStartAndDisablingEndsARunningBreak() {
        val f = fixture()
        assertTrue(f.store.start() is DailyBreakStartResult.Rejected)
        f.store.setEnabled(true, strictModeProtecting = false)
        f.store.start()
        f.store.setEnabled(false, strictModeProtecting = true)
        assertFalse(f.store.isBreakActive())
    }

    private fun millis(time: LocalDateTime) = time.atZone(zone).toInstant().toEpochMilli()

    private fun fixture(enabled: Boolean = false): Fixture {
        val clock = Clock(millis(LocalDateTime.of(2026, 11, 27, 22, 0)))
        val store = StrictModeDailyBreakStore(MemoryPersistence(), { clock.now }, { zone })
        if (enabled) store.setEnabled(true, strictModeProtecting = false)
        return Fixture(store, clock)
    }

    private data class Fixture(val store: StrictModeDailyBreakStore, val clock: Clock)
    private class Clock(var now: Long)

    private class MemoryPersistence : DailyBreakPersistence {
        private val longs = mutableMapOf<String, Long>()
        private val booleans = mutableMapOf<String, Boolean>()
        override fun readLong(key: String) = longs[key]
        override fun readBoolean(key: String) = booleans[key] ?: false
        override fun write(longs: Map<String, Long?>, booleans: Map<String, Boolean>) {
            longs.forEach { (k, v) -> if (v == null) this.longs.remove(k) else this.longs[k] = v }
            this.booleans.putAll(booleans)
        }
    }
}
