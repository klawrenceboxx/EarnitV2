package com.kaleel.earnitv2

/**
 * Keeps one block from opening its screen twice. A block it holds back is checked again once
 * [waitMillis] is over, never dropped. Times are elapsed time, so moving the phone's clock changes nothing.
 */
internal class BlockLaunchGate(private val quietMillis: Long) {
    private var launchedAtMillis: Long? = null

    /** Zero when a block screen may open now. */
    fun waitMillis(nowElapsedMillis: Long): Long {
        val launchedAt = launchedAtMillis ?: return 0L
        return (launchedAt + quietMillis - nowElapsedMillis).coerceIn(0L, quietMillis)
    }

    fun launched(nowElapsedMillis: Long) { launchedAtMillis = nowElapsedMillis }
}

/**
 * Remembers which app was checked last. Keyboards and volume panels send window events of their own, and
 * an app that was already open sends none, so the app really in front is compared with this afterwards.
 */
internal class FrontAppCheck {
    private var checkedPackage: String? = null

    fun checked(packageName: String) { checkedPackage = packageName }
    fun forget() { checkedPackage = null }
    fun isDue(frontPackage: String?): Boolean = frontPackage != null && frontPackage != checkedPackage
}

/** Lets something through at most once every [intervalMillis]. */
internal class OncePer(private val intervalMillis: Long) {
    private var lastAtMillis: Long? = null

    fun isDue(nowMillis: Long): Boolean {
        val last = lastAtMillis
        if (last != null && nowMillis - last in 0 until intervalMillis) return false
        lastAtMillis = nowMillis
        return true
    }
}
