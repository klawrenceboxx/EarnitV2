package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.ZoneOffset

class ClockTimeTest {
    @Test
    fun twelveHourTimeIsTheDefault() {
        assertFalse(ClockTime.uses24Hour)
        assertEquals("9:30 PM", ClockTime.label(21 * 60 + 30))
    }

    @Test
    fun writesMidnightAndNoonCorrectly() {
        assertEquals("12:00 AM", ClockTime.label(0, use24Hour = false))
        assertEquals("12:05 PM", ClockTime.label(12 * 60 + 5, use24Hour = false))
        assertEquals("11:59 PM", ClockTime.label(1_439, use24Hour = false))
        assertEquals("12:00 AM", ClockTime.label(1_440, use24Hour = false))
    }

    @Test
    fun writes24HourTime() {
        assertEquals("00:00", ClockTime.label(0, use24Hour = true))
        assertEquals("09:05", ClockTime.label(9 * 60 + 5, use24Hour = true))
        assertEquals("21:30", ClockTime.label(21 * 60 + 30, use24Hour = true))
        assertEquals("24:00", ClockTime.label(1_440, use24Hour = true))
    }

    @Test
    fun writesHoursAndInstants() {
        assertEquals("12 AM", ClockTime.hourLabel(24, use24Hour = false))
        assertEquals("6 PM", ClockTime.hourLabel(18, use24Hour = false))
        assertEquals("18:00", ClockTime.hourLabel(18, use24Hour = true))
        val afternoon = (15 * 60 + 7) * 60_000L
        assertEquals("3:07 PM", ClockTime.label(afternoon, ZoneOffset.UTC, use24Hour = false))
        assertEquals("15:07", ClockTime.label(afternoon, ZoneOffset.UTC, use24Hour = true))
    }
}
