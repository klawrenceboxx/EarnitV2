package com.kaleel.earnitv2

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import java.util.Calendar

/** One stretch an app was in front. */
internal data class Stretch(val startMillis: Long, val endMillis: Long)

/**
 * Which apps were in front today, and when. Android hands over every event of the period asked for, thousands by
 * evening, so what is long past is kept here and only the last minute is asked for again.
 */
internal class TodayUsage(
    private val query: (startMillis: Long, endMillis: Long, onEvent: (type: Int, packageName: String, className: String?, atMillis: Long) -> Unit) -> Unit
) {
    private val settledStretches = HashMap<String, MutableList<Stretch>>()
    private var settled = ForegroundStretches(addTo(settledStretches))
    private var dayStartMillis = -1L
    private var settledUntilMillis = 0L
    private var fullReadAtMillis = 0L
    private var clockOffsetMillis = 0L

    /** Every stretch since [startOfDayMillis], by app. An app still open counts up to [nowMillis]. */
    @Synchronized
    fun read(nowMillis: Long, elapsedRealtimeMillis: Long, startOfDayMillis: Long): Map<String, List<Stretch>> {
        // Android moves the times of past events when the clock is changed, so what was kept is wrong then.
        val offset = nowMillis - elapsedRealtimeMillis
        val clockChanged = Math.abs(offset - clockOffsetMillis) > CLOCK_CHANGE_MILLIS
        if (startOfDayMillis != dayStartMillis || clockChanged || nowMillis - fullReadAtMillis > FULL_READ_MILLIS) {
            settledStretches.clear()
            settled = ForegroundStretches(addTo(settledStretches))
            dayStartMillis = startOfDayMillis
            settledUntilMillis = startOfDayMillis
            fullReadAtMillis = nowMillis
            clockOffsetMillis = offset
        }
        // An event can be recorded a moment late, so the last minute is never final.
        val settleAt = maxOf(settledUntilMillis, nowMillis - SETTLE_MILLIS)
        val recentStretches = HashMap<String, MutableList<Stretch>>()
        var recent: ForegroundStretches? = null
        query(settledUntilMillis, nowMillis) { type, packageName, className, atMillis ->
            if (recent == null && atMillis >= settleAt) recent = settled.copy(addTo(recentStretches))
            (recent ?: settled).add(type, packageName, className, atMillis)
        }
        settledUntilMillis = settleAt
        (recent ?: settled.copy(addTo(recentStretches))).finish(nowMillis)
        return (settledStretches.keys + recentStretches.keys).associateWith {
            settledStretches[it].orEmpty() + recentStretches[it].orEmpty()
        }
    }

    private fun addTo(stretches: HashMap<String, MutableList<Stretch>>) = { packageName: String, start: Long, end: Long ->
        stretches.getOrPut(packageName) { mutableListOf() } += Stretch(start, end)
    }

    companion object {
        const val SETTLE_MILLIS = 60_000L
        /** Everything is read afresh this often, so nothing missed can stay missed. */
        const val FULL_READ_MILLIS = 10 * 60_000L
        private const val CLOCK_CHANGE_MILLIS = 1_000L
        private var shared: TodayUsage? = null

        /** Needs Usage Access; without it nothing was in front. */
        fun read(context: Context): Map<String, List<Stretch>> {
            val reader = synchronized(this) {
                shared ?: TodayUsage(systemQuery(context.applicationContext.getSystemService(UsageStatsManager::class.java))).also { shared = it }
            }
            val startOfDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return reader.read(System.currentTimeMillis(), SystemClock.elapsedRealtime(), startOfDay)
        }

        private fun systemQuery(manager: UsageStatsManager) = { start: Long, end: Long, onEvent: (Int, String, String?, Long) -> Unit ->
            val events = manager.queryEvents(start, end)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                event.packageName?.let { onEvent(event.eventType, it, event.className, event.timeStamp) }
            }
        }
    }
}
