package com.kaleel.earnitv2

/** Shared by the Strict Mode bug tests. */
internal class StrictFixture(method: StrictModeProtectionMethod, wait: Long? = null) {
    var now = 1_000L
    val store = GlobalStrictModeStore(
        persistence = MemoryStrictPersistence(),
        pinStore = object : StrictModePinStore {
            override fun hasPin() = true
            override fun save(pin: CharArray) = true
            override fun verify(pin: CharArray) = pin.concatToString() == "2468"
        },
        nowMillis = { now }
    )

    init {
        store.migrateToGlobal(StrictModeState())
        store.requestGlobalActivation(method, 0L, wait)
        store.globalConfiguration()
    }

    fun pending() = store.activePendingAction(GlobalStrictModeStore.GLOBAL_CONFIGURATION_ID)
}

private class MemoryStrictPersistence : StrictModeFoundationPersistence {
    private var configurations: String? = null
    private var pending: String? = null
    private var sessions: String? = null
    override fun readConfigurations() = configurations
    override fun writeConfigurations(value: String) { configurations = value }
    override fun readPendingActions() = pending
    override fun writePendingActions(value: String) { pending = value }
    override fun readChargerSessions() = sessions
    override fun writeChargerSessions(value: String) { sessions = value }
}

internal fun strictTestRule(id: String = "rule", type: EarnItRuleStore.RuleType = EarnItRuleStore.RuleType.EarnRewardTime) = EarnItRuleStore.Rule(
    id = id, productivePackage = "duo", productiveName = "Duo",
    blockedApps = listOf(EarnItRuleStore.RuleApp("ig", "Instagram")),
    rewardSecondsPerProductiveSecond = 2, activeDays = EarnItRuleStore.allDays.toSet(),
    startMinute = 0, endMinute = 1_440, type = type,
    productiveApps = listOf(EarnItRuleStore.RuleApp("duo", "Duo"))
)
