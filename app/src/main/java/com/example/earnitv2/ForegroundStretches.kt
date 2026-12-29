package com.kaleel.earnitv2

import android.app.usage.UsageEvents.Event

/**
 * Turns Android's usage events into the stretches an app was in front. An app that crashes is only "stopped", never
 * "paused", and a phone that turns off says nothing about the apps left open, so both end a stretch here too.
 */
internal class ForegroundStretches(private val onStretch: (packageName: String, startMillis: Long, endMillis: Long) -> Unit) {
    private class Open(val className: String?, val sinceMillis: Long)

    private val open = LinkedHashMap<String, Open>()
    /** Screens paused but not yet stopped. Their stop is about the screen that was left, not the one now in front. */
    private val paused = HashMap<Pair<String, String?>, Int>()
    private var lastEventMillis = 0L

    /** Carries on from here on its own, reporting to [onStretch]. */
    fun copy(onStretch: (packageName: String, startMillis: Long, endMillis: Long) -> Unit) = ForegroundStretches(onStretch).also {
        it.open.putAll(open)
        it.paused.putAll(paused)
        it.lastEventMillis = lastEventMillis
    }

    fun add(eventType: Int, packageName: String, className: String?, atMillis: Long) {
        val screen = packageName to className
        when (eventType) {
            Event.ACTIVITY_RESUMED -> open[packageName] = Open(className, atMillis)
            Event.ACTIVITY_PAUSED -> {
                paused.merge(screen, 1, Int::plus)
                end(packageName, atMillis)
            }
            Event.ACTIVITY_STOPPED -> {
                val pauses = paused.remove(screen) ?: 0
                if (pauses > 1) paused[screen] = pauses - 1
                if (pauses == 0 && open[packageName]?.className == className) end(packageName, atMillis)
            }
            Event.DEVICE_SHUTDOWN -> endAll(atMillis)
            // No shutdown was recorded, as when the battery is pulled. The last event is the last sign of life.
            Event.DEVICE_STARTUP -> endAll(lastEventMillis)
        }
        lastEventMillis = atMillis
    }

    /** Whatever is still open is in front now. */
    fun finish(nowMillis: Long) = endAll(nowMillis)

    private fun endAll(atMillis: Long) = open.keys.toList().forEach { end(it, atMillis) }

    private fun end(packageName: String, atMillis: Long) {
        val since = open.remove(packageName)?.sinceMillis ?: return
        if (atMillis > since) onStretch(packageName, since, atMillis)
    }
}
