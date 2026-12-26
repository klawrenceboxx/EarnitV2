package com.kaleel.earnitv2

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * What stays open when a missed plan blocks everything. The phone's own choices (default phone,
 * messages, home screen and so on) are looked up, and the well-known packages below are always
 * included, so a failed lookup can't lock someone out of a call.
 */
object PlanLockAllowedApps {
    enum class Shortcut(val label: String) { Phone("Phone"), Messages("Messages"), Clock("Clock"), Maps("Maps") }

    private val CALLS = listOf(
        "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer",
        "com.android.phone", "com.android.incallui", "com.samsung.android.incallui",
        "com.android.server.telecom"
    )
    private val PHONE = CALLS + listOf(
        "com.google.android.contacts", "com.android.contacts", "com.samsung.android.app.contacts"
    )
    private val MESSAGES = listOf(
        "com.google.android.apps.messaging", "com.android.mms", "com.android.messaging", "com.samsung.android.messaging"
    )
    private val CLOCK = listOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage")
    private val MAPS = listOf("com.google.android.apps.maps", "com.waze", "com.google.android.projection.gearhead")
    private val EMERGENCY = listOf(
        "com.android.emergency", "com.google.android.apps.safetyhub", "com.sec.android.app.safetyassurance",
        "com.android.cellbroadcastreceiver", "com.google.android.cellbroadcastreceiver"
    )
    /** Lock screen, notifications, permission dialogs and settings, plus TalkBack for anyone who relies on it. */
    private val SYSTEM_SCREENS = listOf(
        "android", "com.android.systemui",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.google.android.marvin.talkback", "com.samsung.android.accessibility.talkback"
    )
    private val SYSTEM = SYSTEM_SCREENS + listOf("com.android.settings", "com.google.android.settings.intelligence")

    /**
     * No Rule can block these: calls, emergency info and alerts, and the parts of Android itself. Settings,
     * Messages, Clock and Maps can still be locked by picking them one by one, never by "select all".
     */
    internal val NEVER_BLOCKED: Set<String> = (CALLS + EMERGENCY + SYSTEM_SCREENS).toSet()
    internal val ALWAYS: Set<String> = (PHONE + MESSAGES + CLOCK + MAPS + EMERGENCY + SYSTEM).toSet()

    private const val CACHE_MILLIS = 60_000L
    @Volatile private var cached: Pair<Long, Set<String>>? = null
    @Volatile private var cachedNeverBlocked: Pair<Long, Set<String>>? = null

    /** [NEVER_BLOCKED] plus this phone's own calling app, home screen and keyboard. */
    fun neverBlocked(context: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        cachedNeverBlocked?.let { (at, packages) -> if (now - at in 0 until CACHE_MILLIS) return packages }
        val app = context.applicationContext
        return buildSet {
            addAll(NEVER_BLOCKED)
            addAll(callingApps(app))
            defaultHandler(app.packageManager, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
                ?.takeIf { it !in SYSTEM }?.let(::add)
            attempt { Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) }
                ?.substringBefore('/')?.takeIf(String::isNotBlank)?.let(::add)
        }.also { cachedNeverBlocked = now to it }
    }

    private fun callingApps(context: Context): Set<String> = buildSet {
        attempt { context.getSystemService(TelecomManager::class.java).defaultDialerPackage?.let(::add) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            attempt { context.getSystemService(TelecomManager::class.java).systemDialerPackage?.let(::add) }
        }
    }

    /** Looked up at most once a minute: the lock is checked on nearly every screen change. */
    fun packages(context: Context): Set<String> {
        val now = SystemClock.elapsedRealtime()
        cached?.let { (at, packages) -> if (now - at in 0 until CACHE_MILLIS) return packages }
        return lookUp(context.applicationContext).also { cached = now to it }
    }

    internal fun lookUp(context: Context): Set<String> = buildSet {
        add(context.packageName)
        addAll(ALWAYS)
        val packageManager = context.packageManager
        // Every home screen, not only the default: one of them has to open when Home is pressed.
        attempt {
            packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
            ).forEach { add(it.activityInfo.packageName) }
        }
        attempt {
            context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.forEach { add(it.packageName) }
        }
        addAll(callingApps(context))
        attempt { Telephony.Sms.getDefaultSmsPackage(context)?.let(::add) }
        // Every alarm app, not only the default: with two installed Android names neither.
        attempt {
            packageManager.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0).forEach { add(it.activityInfo.packageName) }
        }
        listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")),
            Intent(Settings.ACTION_SETTINGS)
        ).forEach { intent -> attempt { defaultHandler(packageManager, intent)?.let(::add) } }
    }

    /** The app a shortcut on the lock screen opens, or null when this phone has none. */
    fun launchIntent(context: Context, shortcut: Shortcut): Intent? {
        val packageManager = context.packageManager
        val packages = when (shortcut) {
            Shortcut.Phone -> listOfNotNull(
                attempt { context.getSystemService(TelecomManager::class.java).defaultDialerPackage },
                defaultHandler(packageManager, Intent(Intent.ACTION_DIAL))
            ) + PHONE
            Shortcut.Messages -> listOfNotNull(attempt { Telephony.Sms.getDefaultSmsPackage(context) }) + MESSAGES
            Shortcut.Clock -> listOfNotNull(defaultHandler(packageManager, Intent(AlarmClock.ACTION_SHOW_ALARMS))) + CLOCK
            Shortcut.Maps -> listOfNotNull(defaultHandler(packageManager, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")))) + MAPS
        }
        return packages.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** True while the phone is ringing or in any call, including ones made in other apps. */
    fun inCall(context: Context): Boolean = attempt {
        context.getSystemService(AudioManager::class.java).mode in setOf(
            AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION
        )
    } ?: false

    /** Null when nothing handles it, or when Android would ask which app to use. */
    private fun defaultHandler(packageManager: PackageManager, intent: Intent): String? = attempt {
        packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }?.takeIf { it != "android" }

    private inline fun <T> attempt(block: () -> T): T? = runCatching(block).getOrNull()
}
