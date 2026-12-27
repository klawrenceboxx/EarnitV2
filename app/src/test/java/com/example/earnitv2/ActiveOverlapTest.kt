package com.kaleel.earnitv2

import java.time.Instant
import java.util.TimeZone
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** The quick way to count time inside a Rule's hours must agree with asking the clock for every minute. */
class ActiveOverlapTest {
    private fun rule(days: Set<Int>, vararg windows: Pair<Int, Int>) = EarnItRuleStore.Rule(
        productivePackage = "learn", productiveName = "Learn", blockedApps = listOf(EarnItRuleStore.RuleApp("play", "Play")),
        rewardSecondsPerProductiveSecond = 1, activeDays = days, startMinute = 0, endMinute = 1_440,
        timeWindows = windows.map { EarnItRuleStore.TimeWindow(it.first, it.second) }
    )

    private fun minuteByMinute(start: Long, end: Long, rule: EarnItRuleStore.Rule, zone: TimeZone): Long {
        var total = 0L
        var at = start
        while (at < end) {
            val local = Instant.ofEpochMilli(at).atZone(zone.toZoneId())
            val segmentEnd = minOf(end, (at / 60_000 + 1) * 60_000)
            if (rule.isActiveAt(local.dayOfWeek.value, local.hour * 60 + local.minute)) total += segmentEnd - at
            at = segmentEnd
        }
        return total
    }

    @Test fun agreesWithTheClockInEveryZoneAndSchedule() {
        val everyDay = (1..7).toSet()
        val rules = listOf(
            rule(everyDay, 0 to 1_440), rule(setOf(1, 2, 3, 4, 5), 540 to 1_020), rule(setOf(6, 7), 0 to 1_440),
            rule(setOf(5), 1_320 to 420), rule(everyDay, 60 to 180, 1_380 to 30), rule(setOf(7), 100 to 101)
        )
        val random = Random(1)
        // New York and London change their clocks within this span; Nepal is 5:45 ahead; Lord Howe moves by half an hour.
        for (id in listOf("America/New_York", "Europe/London", "Asia/Kathmandu", "Australia/Lord_Howe", "UTC")) {
            val zone = TimeZone.getTimeZone(id)
            repeat(150) {
                val start = 1_772_300_000_000L + random.nextLong(0, 260L * 86_400_000)
                val end = start + random.nextLong(1, 14 * 3_600_000L)
                for (rule in rules) {
                    assertEquals("$id $start-$end ${rule.scheduleLabel}", minuteByMinute(start, end, rule, zone), RewardLedger.activeOverlapMillis(start, end, rule, zone))
                }
            }
        }
        // The nights the clocks change, on purpose. The Calendar used before skipped the hour that comes twice.
        for ((id, at) in listOf("America/New_York" to 1_772_953_200_000L, "America/New_York" to 1_793_512_800_000L, "Europe/London" to 1_774_746_000_000L)) {
            val zone = TimeZone.getTimeZone(id)
            for (rule in rules) assertEquals(id, minuteByMinute(at - 7_200_123, at + 7_200_456, rule, zone), RewardLedger.activeOverlapMillis(at - 7_200_123, at + 7_200_456, rule, zone))
        }
    }
}
