package com.kaleel.earnitv2

import android.app.usage.UsageEvents.Event
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundStretchesTest {
    private val stretches = mutableListOf<Triple<String, Long, Long>>()
    private val reader = ForegroundStretches { name, start, end -> stretches += Triple(name, start, end) }
    private fun event(type: Int, at: Long, screen: String = "Main", app: String = "learn") = reader.add(type, app, screen, at)

    /** Seen on Android 16: `am crash` gives ACTIVITY_RESUMED then ACTIVITY_STOPPED, with no ACTIVITY_PAUSED. */
    @Test fun aCrashedAppStopsEarning() {
        event(Event.ACTIVITY_RESUMED, 1_000)
        event(Event.ACTIVITY_STOPPED, 6_000)
        reader.finish(nowMillis = 3_600_000)
        assertEquals(listOf(Triple("learn", 1_000L, 6_000L)), stretches)
    }

    @Test fun anAppOpenWhenThePhoneTurnsOffStopsEarning() {
        event(Event.ACTIVITY_RESUMED, 1_000)
        event(Event.DEVICE_SHUTDOWN, 6_000, app = "android")
        event(Event.DEVICE_STARTUP, 3_000_000, app = "android")
        reader.finish(nowMillis = 3_600_000)
        assertEquals(listOf(Triple("learn", 1_000L, 6_000L)), stretches)
    }

    @Test fun aPhoneThatDiesWithoutAShutdownCountsUpToItsLastEvent() {
        event(Event.ACTIVITY_RESUMED, 1_000)
        event(Event.NONE, 9_000, app = "other")
        event(Event.DEVICE_STARTUP, 3_000_000, app = "android")
        reader.finish(nowMillis = 3_600_000)
        assertEquals(listOf(Triple("learn", 1_000L, 9_000L)), stretches)
    }

    @Test fun movingBetweenScreensOfOneAppKeepsEarning() {
        for (next in listOf("Lesson", "Main")) {
            stretches.clear()
            event(Event.ACTIVITY_RESUMED, 1_000)
            event(Event.ACTIVITY_PAUSED, 5_000)
            event(Event.ACTIVITY_RESUMED, 5_100, screen = next)
            // The screen that was left stops only after the next one is in front.
            event(Event.ACTIVITY_STOPPED, 5_600)
            event(Event.ACTIVITY_PAUSED, 9_000, screen = next)
            event(Event.ACTIVITY_STOPPED, 9_500, screen = next)
            assertEquals(next, listOf(Triple("learn", 1_000L, 5_000L), Triple("learn", 5_100L, 9_000L)), stretches)
        }
    }

    @Test fun anAppStillOpenCountsUntilNow() {
        event(Event.ACTIVITY_RESUMED, 1_000)
        reader.finish(nowMillis = 7_000)
        assertEquals(listOf(Triple("learn", 1_000L, 7_000L)), stretches)
    }
}
