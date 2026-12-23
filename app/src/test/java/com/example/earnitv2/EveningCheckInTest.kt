package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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
    fun doesNotAskAboutACommitmentMadeAfterTheCheckInTime() {
        assertFalse(due(now = day.atTime(21, 5), createdAt = day.atTime(21, 0)))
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
        commitment = DailyCommitment(
            date = day,
            commitment = "Finish the landing page",
            estimatedMinutes = 60,
            importance = null,
            completionStatus = status,
            createdAtMillis = createdAt.atZone(zone).toInstant().toEpochMilli()
        ),
        preferences = preferences,
        now = now,
        zoneId = zone
    )
}
