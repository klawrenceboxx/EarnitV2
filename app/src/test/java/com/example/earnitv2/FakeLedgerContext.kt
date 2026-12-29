package com.kaleel.earnitv2

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo

/** In-memory SharedPreferences, so the real RewardLedger code can run in a plain JVM test. */
internal class FakeLedgerContext : ContextWrapper(null) {
    private val files = mutableMapOf<String, FakePrefs>()
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = files.getOrPut(name) { FakePrefs() }
    override fun getApplicationInfo() = ApplicationInfo()
    override fun getApplicationContext(): Context = this
}

internal class FakePrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = values.toMutableMap()
    override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?) = values[key] as MutableSet<String>? ?: defValues
    override fun getInt(key: String, defValue: Int) = values[key] as Int? ?: defValue
    override fun getLong(key: String, defValue: Long) = values[key] as Long? ?: defValue
    override fun getFloat(key: String, defValue: Float) = values[key] as Float? ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = values[key] as Boolean? ?: defValue
    override fun contains(key: String) = key in values
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val puts = mutableMapOf<String, Any?>()
        private val removes = mutableSetOf<String>()
        private var clear = false
        private fun put(key: String, value: Any?) = apply { puts[key] = value; removes -= key }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: MutableSet<String>?) = put(key, value?.toMutableSet())
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { removes += key; puts -= key }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            if (clear) values.clear()
            values -= removes
            values += puts
            return true
        }
        override fun apply() { commit() }
    }
}

internal fun ledgerRule(
    ratio: Int = 2,
    blocked: List<String> = listOf("com.instagram.android"),
    type: EarnItRuleStore.RuleType = EarnItRuleStore.RuleType.EarnRewardTime
) = EarnItRuleStore.Rule(
    id = "rule",
    productivePackage = "com.duolingo",
    productiveName = "Duolingo",
    blockedApps = blocked.map { EarnItRuleStore.RuleApp(it, it) },
    rewardSecondsPerProductiveSecond = ratio,
    activeDays = EarnItRuleStore.allDays.toSet(),
    startMinute = 0,
    endMinute = 1_440,
    type = type,
    requirements = if (type == EarnItRuleStore.RuleType.CompleteToUnlock) {
        listOf(EarnItRuleStore.RuleRequirement(EarnItRuleStore.RuleApp("com.duolingo", "Duolingo"), 600L))
    } else emptyList(),
    appWebsites = mapOf("com.duolingo" to "duolingo.com")
)
