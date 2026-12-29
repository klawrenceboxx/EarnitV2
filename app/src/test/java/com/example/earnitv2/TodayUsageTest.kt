package com.kaleel.earnitv2

import android.app.usage.UsageEvents.Event
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Keeping what was read must never give another answer than reading the whole day again. */
class TodayUsageTest {
    private data class Seen(val type: Int, val app: String, val screen: String?, val at: Long)

    private val phone = mutableListOf<Seen>()
    private val asked = mutableListOf<Long>()
    private val midnight = 1_000_000_000L
    private val reader = newReader()

    private fun newReader() = TodayUsage { start, end, onEvent ->
        asked += start
        phone.filter { it.at in start until end }.sortedBy { it.at }.forEach { onEvent(it.type, it.app, it.screen, it.at) }
    }

    private fun TodayUsage.at(now: Long, clockMovedBy: Long = 0L, startOfDay: Long = midnight) =
        read(now, now - clockMovedBy, startOfDay).filterValues { it.isNotEmpty() }

    private fun seconds(usage: Map<String, List<Stretch>>) = usage.mapValues { (_, all) -> all.sumOf { it.endMillis - it.startMillis } / 1_000 }

    @Test fun keepsTheSameTotalsAsReadingTheWholeDay() {
        val types = listOf(Event.ACTIVITY_RESUMED, Event.ACTIVITY_RESUMED, Event.ACTIVITY_PAUSED, Event.ACTIVITY_STOPPED, Event.NONE)
        repeat(40) { seed ->
            phone.clear()
            val random = Random(seed)
            val kept = newReader()
            var now = midnight
            repeat(300) {
                now += random.nextLong(1, 40_000)
                val type = if (random.nextInt(60) == 0) listOf(Event.DEVICE_SHUTDOWN, Event.DEVICE_STARTUP).random(random) else types.random(random)
                phone += Seen(type, "app${random.nextInt(4)}", "screen${random.nextInt(2)}", now)
                if (random.nextInt(3) == 0) {
                    val readAt = now + random.nextLong(1, 5_000)
                    assertEquals("seed $seed", newReader().at(readAt), kept.at(readAt))
                }
            }
        }
    }

    @Test fun asksOnlyForTheLastMinuteOnceTheDayIsKnown() {
        val now = midnight + 8 * 3_600_000L
        reader.at(now)
        reader.at(now + 1_000)
        assertEquals(listOf(midnight, now - TodayUsage.SETTLE_MILLIS), asked)
    }

    @Test fun anEventRecordedLateIsCounted() {
        phone += Seen(Event.ACTIVITY_RESUMED, "learn", "Main", midnight + 100_000)
        assertEquals(mapOf("learn" to 60L), seconds(reader.at(midnight + 160_000)))
        phone += Seen(Event.ACTIVITY_PAUSED, "learn", "Main", midnight + 130_000)
        assertEquals(mapOf("learn" to 30L), seconds(reader.at(midnight + 170_000)))
    }

    @Test fun aChangedClockReadsTheDayAgain() {
        phone += Seen(Event.ACTIVITY_RESUMED, "learn", "Main", midnight + 100_000)
        phone += Seen(Event.ACTIVITY_PAUSED, "learn", "Main", midnight + 130_000)
        reader.at(midnight + 600_000)
        // Android moves past events along with the clock.
        phone.replaceAll { it.copy(at = it.at + 300_000) }
        assertEquals(listOf(Stretch(midnight + 400_000, midnight + 430_000)), reader.at(midnight + 901_000, clockMovedBy = 300_000)["learn"])
        phone.replaceAll { it.copy(at = it.at - 350_000) }
        assertEquals(listOf(Stretch(midnight + 50_000, midnight + 80_000)), reader.at(midnight + 552_000, clockMovedBy = -50_000)["learn"])
    }

    @Test fun aNewDayStartsFromNothing() {
        phone += Seen(Event.ACTIVITY_RESUMED, "learn", "Main", midnight + 100_000)
        phone += Seen(Event.ACTIVITY_PAUSED, "learn", "Main", midnight + 130_000)
        reader.at(midnight + 200_000)
        val nextMidnight = midnight + 86_400_000
        assertEquals(emptyMap<String, List<Stretch>>(), reader.at(nextMidnight + 5_000, startOfDay = nextMidnight))
    }

    @Test fun everythingIsReadAgainNowAndThen() {
        val now = midnight + 3_600_000
        reader.at(now)
        phone += Seen(Event.ACTIVITY_RESUMED, "learn", "Main", midnight + 100_000)
        phone += Seen(Event.ACTIVITY_PAUSED, "learn", "Main", midnight + 130_000)
        assertEquals(mapOf("learn" to 30L), seconds(reader.at(now + TodayUsage.FULL_READ_MILLIS + 1)))
    }
}
