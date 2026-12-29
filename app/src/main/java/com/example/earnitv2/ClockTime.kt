package com.kaleel.earnitv2

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.ZoneId

/**
 * How every time of day in the app is written: 9:30 PM, or 21:30 when [uses24Hour] is on.
 * Screens that are open redraw when the setting changes, because it is Compose state.
 */
object ClockTime {
    private const val PREFS = "earnit_display"
    private const val KEY_24_HOUR = "uses_24_hour"

    var uses24Hour: Boolean by mutableStateOf(false)
        internal set

    /** Called once when the app process starts, before anything shows a time. */
    fun load(context: Context) {
        uses24Hour = prefs(context).getBoolean(KEY_24_HOUR, false)
    }

    fun save(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_24_HOUR, enabled).apply()
        uses24Hour = enabled
        PlanWidget.refresh(context)
    }

    /** [minuteOfDay] is 0 to 1440, where 1440 is the midnight that ends the day. */
    fun label(minuteOfDay: Int, use24Hour: Boolean = uses24Hour): String {
        val minute = minuteOfDay.coerceIn(0, 1_440)
        val hour = minute / 60
        val minutes = (minute % 60).toString().padStart(2, '0')
        return if (use24Hour) "${hour.toString().padStart(2, '0')}:$minutes" else "${hour12(hour)}:$minutes ${suffix(hour)}"
    }

    fun label(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), use24Hour: Boolean = uses24Hour): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).let { label(it.hour * 60 + it.minute, use24Hour) }

    /** A whole hour, short: 9 PM or 21:00. */
    fun hourLabel(hour: Int, use24Hour: Boolean = uses24Hour): String {
        val safeHour = Math.floorMod(hour, 24)
        return if (use24Hour) label(safeHour * 60, true) else "${hour12(safeHour)} ${suffix(safeHour)}"
    }

    private fun hour12(hour: Int): Int = (hour % 12).let { if (it == 0) 12 else it }

    private fun suffix(hour: Int): String = if (hour % 24 < 12) "AM" else "PM"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
