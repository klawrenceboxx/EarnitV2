package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningCheckInTest {
    private val zone = ZoneId.of("America/Toronto")
    private val day = LocalDate.of(2026, 12, 22)
    private val preferences = BfReminderPreferences()

    @Test
    fun asksFromEightPmByDefault() {
        assertFalse(due(now = day.atTime(19, 59)))
        assertTrue(due(now = day.atTime(20, 0)))
        assertTrue(due(now = day.atTime(23, 59)))
    }

    @Test
    fun followsTheChosenTimeAndSwitch() {
        val later = preferences.copy(eveningHour = 21, eveningMinute = 30)
        assertFalse(due(now = day.atTime(21, 29), preferences = later))
        assertTrue(due(now = day.atTime(21, 30), preferences = later))
        assertFalse(due(now = day.atTime(22, 0), preferences = preferences.copy(eveningEnabled = false)))
    }

    @Test
    fun stopsOnceAnsweredEitherWay() {
        assertFalse(due(now = day.atTime(21, 0), status = CompletionStatus.Completed))
        assertFalse(due(now = day.atTime(21, 0), status = CompletionStatus.Missed))
    }

    @Test
    fun goalSetAfterCheckInTimeIsAskedAboutOnceItsTimeHasPassed() {
        val createdAt = day.atTime(21, 38)
        assertFalse(due(now = day.atTime(21, 47), createdAt = createdAt))
        assertFalse(due(now = day.atTime(22, 37), createdAt = createdAt))
        assertTrue(due(now = day.atTime(22, 38), createdAt = createdAt))
    }

    @Test
    fun lateGoalIsStillAskedAboutBeforeMidnight() {
        assertTrue(due(now = day.atTime(23, 45), createdAt = day.atTime(23, 10)))
        assertFalse(due(now = day.atTime(23, 59), createdAt = day.atTime(23, 50)))
    }

    @Test
    fun alarmComesBackTonightForALateGoalAndOtherwiseAtTheNextCheckInTime() {
        val late = commitment(createdAt = day.atTime(21, 38))
        fun next(today: DailyCommitment?, now: LocalDateTime) = nextEveningCheckIn(today, preferences, now, zone)

        assertEquals(day.atTime(22, 38), next(late, day.atTime(21, 38)))
        assertEquals(day.plusDays(1).atTime(20, 0), next(late, day.atTime(22, 38)))
        assertEquals(
            day.plusDays(1).atTime(20, 0),
            next(late.copy(completionStatus = CompletionStatus.Completed), day.atTime(22, 0))
        )
        assertEquals(day.atTime(20, 0), next(commitment(createdAt = day.atTime(8, 0)), day.atTime(8, 0)))
        assertEquals(day.atTime(20, 0), next(null, day.atTime(12, 0)))
    }

    @Test
    fun doesNotCarryOverToTheNextDay() {
        assertFalse(due(now = day.plusDays(1).atTime(20, 30)))
    }

    private fun due(
        now: LocalDateTime,
        createdAt: LocalDateTime = day.atTime(8, 0),
        status: CompletionStatus = CompletionStatus.Pending,
        preferences: BfReminderPreferences = this.preferences
    ): Boolean = isEveningCheckInDue(
        commitment = commitment(createdAt, status),
        preferences = preferences,
        now = now,
        zoneId = zone
    )

    private fun commitment(
        createdAt: LocalDateTime,
        status: CompletionStatus = CompletionStatus.Pending
    ) = DailyCommitment(
        date = day,
        commitment = "Finish the landing page",
        estimatedMinutes = 60,
        importance = null,
        completionStatus = status,
        createdAtMillis = createdAt.atZone(zone).toInstant().toEpochMilli()
    )
}
