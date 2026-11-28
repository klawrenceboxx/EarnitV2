package com.kaleel.earnitv2

import android.content.Context
import java.time.Instant
import java.time.ZoneId

/**
 * Strict Mode "daily break": once per calendar day, all Rules stop blocking for up to
 * [BREAK_DURATION_MILLIS], then blocking resumes on its own. Strict Mode itself stays on,
 * so Rules can't be weakened, paused or deleted during the break.
 *
 * Turning the feature ON is a less-restrictive change, so it is only allowed while Strict
 * Mode is not protecting. Turning it OFF is always allowed.
 */
internal data class DailyBreakStatus(
    val enabled: Boolean,
    val activeUntilMillis: Long?,
    val usedToday: Boolean
) {
    val isActive: Boolean get() = activeUntilMillis != null
    val canStart: Boolean get() = enabled && !isActive && !usedToday
}

internal sealed class DailyBreakStartResult {
    data class Started(val endsAtMillis: Long) : DailyBreakStartResult()
    data class Rejected(val message: String) : DailyBreakStartResult()
}

internal interface DailyBreakPersistence {
    fun readLong(key: String): Long?
    fun readBoolean(key: String): Boolean
    fun write(longs: Map<String, Long?>, booleans: Map<String, Boolean> = emptyMap())
}

internal class SharedPreferencesDailyBreakPersistence(context: Context) : DailyBreakPersistence {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    override fun readLong(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null
    override fun readBoolean(key: String): Boolean = prefs.getBoolean(key, false)
    override fun write(longs: Map<String, Long?>, booleans: Map<String, Boolean>) {
        val editor = prefs.edit()
        longs.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putLong(key, value) }
        booleans.forEach { (key, value) -> editor.putBoolean(key, value) }
        editor.commit()
    }

    private companion object {
        const val PREFS_NAME = "earnit_strict_mode_daily_break"
    }
}

internal class StrictModeDailyBreakStore(
    private val persistence: DailyBreakPersistence,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault
) {
    fun status(): DailyBreakStatus {
        val now = nowMillis()
        val startedAt = persistence.readLong(KEY_LAST_STARTED_AT)
        val endsAt = persistence.readLong(KEY_ACTIVE_UNTIL)
        val active = endsAt != null && startedAt != null && now in startedAt until endsAt
        return DailyBreakStatus(
            enabled = persistence.readBoolean(KEY_ENABLED),
            activeUntilMillis = if (active) endsAt else null,
            usedToday = startedAt != null && usedOnOrAfterToday(startedAt, now)
        )
    }

    fun isBreakActive(): Boolean = status().isActive

    /** Enabling is refused while Strict Mode is protecting; disabling always works. */
    fun setEnabled(enabled: Boolean, strictModeProtecting: Boolean): Boolean {
        if (enabled && strictModeProtecting) return false
        persistence.write(
            longs = if (enabled) emptyMap() else mapOf(KEY_ACTIVE_UNTIL to null),
            booleans = mapOf(KEY_ENABLED to enabled)
        )
        return true
    }

    fun start(): DailyBreakStartResult {
        val current = status()
        if (!current.enabled) return DailyBreakStartResult.Rejected("Daily break is turned off.")
        if (current.isActive) return DailyBreakStartResult.Rejected("Your break is already running.")
        if (current.usedToday) return DailyBreakStartResult.Rejected("You've used today's break. It resets at midnight.")
        val now = nowMillis()
        val endsAt = now + BREAK_DURATION_MILLIS
        persistence.write(mapOf(KEY_LAST_STARTED_AT to now, KEY_ACTIVE_UNTIL to endsAt))
        return DailyBreakStartResult.Started(endsAt)
    }

    /** Ends the break early. Today's break stays used. */
    fun end() {
        persistence.write(mapOf(KEY_ACTIVE_UNTIL to null))
    }

    // A clock moved backwards (now < startedAt) counts as used, so changing the phone's
    // date can't hand out extra breaks.
    private fun usedOnOrAfterToday(startedAt: Long, now: Long): Boolean {
        if (now < startedAt) return true
        val z = zone()
        val usedDay = Instant.ofEpochMilli(startedAt).atZone(z).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        return !usedDay.isBefore(today)
    }

    companion object {
        const val BREAK_DURATION_MILLIS = 10L * 60_000L
        private const val KEY_ENABLED = "enabled"
        private const val KEY_LAST_STARTED_AT = "last_started_at"
        private const val KEY_ACTIVE_UNTIL = "active_until"

        fun from(context: Context) = StrictModeDailyBreakStore(SharedPreferencesDailyBreakPersistence(context))
    }
}
