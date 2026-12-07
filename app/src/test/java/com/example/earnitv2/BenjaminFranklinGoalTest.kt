package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class BenjaminFranklinGoalTest {
    @Test
    fun monthlyGoalKey_includesTheSpecificYearAndMonth() {
        assertEquals(
            "monthly_goal_2026-08",
            monthlyGoalPreferenceKey(YearMonth.of(2026, 8))
        )
    }

    @Test
    fun calendarWeek_usesIsoWeekBasedYearAcrossNewYear() {
        val newYearsDay = calendarWeek(LocalDate.of(2021, 1, 1))

        assertEquals(CalendarWeek(2020, 53), newYearsDay)
        assertEquals("weekly_goal_2020-W53", weeklyGoalPreferenceKey(newYearsDay))
    }

    @Test
    fun datesInTheSameIsoWeek_shareAWeeklyGoalKey() {
        val monday = calendarWeek(LocalDate.of(2026, 8, 24))
        val sunday = calendarWeek(LocalDate.of(2026, 8, 30))

        assertEquals(monday, sunday)
        assertEquals(35, monday.weekOfYear)
    }
}
