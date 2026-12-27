package com.kaleel.earnitv2

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object RewardLedger {
    private const val PREFS_NAME = "earnit_reward_ledger"
    private const val KEY_ACCOUNTING_DAY = "accounting_day"
    private const val KEY_RULE_SIGNATURE = "rule_signature"
    private const val KEY_PRODUCTIVE_CREDITED_SECONDS = "productive_credited_seconds"
    private const val KEY_REWARD_ISSUED_SECONDS = "reward_issued_seconds"
    private const val KEY_REWARD_CONSUMED_SECONDS = "reward_consumed_seconds"
    private const val KEY_REQUIREMENT_PROGRESS_SECONDS = "requirement_progress_seconds"
    private const val KEY_TRACKED_HANDOFF_SECONDS = "tracked_handoff_seconds"
    private const val KEY_TRACKED_HANDOFF_CREDIT_CURSOR = "tracked_handoff_credit_cursor"
    private const val KEY_REBASELINE_PENDING = "rebaseline_pending"
    private const val KEY_EARNS_FROM = "earns_from"
    private const val KEY_DEEP_WORK_CREDITED_SECONDS = "deep_work_credited_seconds"
    private const val KEY_DEEP_WORK_PROCESSED_SESSION_IDS = "deep_work_processed_session_ids"

    data class Snapshot(
        val productiveCreditedSeconds: Long,
        val rewardIssuedSeconds: Long,
        val rewardConsumedSeconds: Long
    ) {
        val remainingRewardSeconds: Long = (rewardIssuedSeconds - rewardConsumedSeconds).coerceAtLeast(0L)
        val isUnlocked: Boolean = remainingRewardSeconds > 0L
    }

    /**
     * Call when a Rule is made. An Earn Rule isn't paid for time in its earn apps before this, or deleting a Rule and
     * making it again would hand the whole day back.
     */
    @Synchronized
    fun startEarningFrom(context: Context, ruleId: String, atMillis: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putLong("${ruleId}_$KEY_EARNS_FROM", atMillis)
            .commit()
    }

    /** 0 for a Rule from before this was recorded, which keeps its whole day. */
    private fun earnsFromMillis(context: Context, rule: EarnItRuleStore.Rule): Long {
        if (rule.type != EarnItRuleStore.RuleType.EarnRewardTime) return 0L
        val from = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getLong(ruleKey(rule, KEY_EARNS_FROM), 0L)
        val now = System.currentTimeMillis()
        if (from <= now) return from
        // The clock was ahead when the Rule was made. Waiting for it to catch up could stop the Rule earning for days.
        startEarningFrom(context, rule.id, now)
        return now
    }

    @Synchronized
    fun creditProductiveUsage(
        context: Context,
        rule: EarnItRuleStore.Rule,
        productiveUsageSecondsToday: Long
    ): Snapshot {
        val prefs = currentPrefs(context, rule)
        val creditedSeconds = prefs.getLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), 0L)
        val rewardIssuedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), 0L)
        val rewardConsumedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS), 0L)
        val safeProductiveSeconds = productiveUsageSecondsToday.coerceAtLeast(0L)
        if (prefs.getBoolean(ruleKey(rule, KEY_REBASELINE_PENDING), false)) {
            // The Rule's earn apps or hours changed today: count from here on, so earlier use is never paid twice.
            prefs.edit()
                .putLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), safeProductiveSeconds)
                .remove(ruleKey(rule, KEY_REBASELINE_PENDING))
                .commit()
            return withRemote(context, rule, Snapshot(safeProductiveSeconds, rewardIssuedSeconds, rewardConsumedSeconds))
        }
        val newlyEarnedSeconds = (safeProductiveSeconds - creditedSeconds).coerceAtLeast(0L)

        if (newlyEarnedSeconds <= 0L) {
            return withRemote(context, rule, Snapshot(creditedSeconds, rewardIssuedSeconds, rewardConsumedSeconds))
        }

        // Work from running totals: rounding each small credit down on its own would lose the remainder.
        val updatedRewardIssuedSeconds = rewardIssuedSeconds +
            newRewardSeconds(creditedSeconds, safeProductiveSeconds, rule.rewardSecondsPerProductiveSecond)
        prefs.edit()
            .putLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), safeProductiveSeconds)
            .putLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), updatedRewardIssuedSeconds)
            .commit()

        return withRemote(context, rule, Snapshot(safeProductiveSeconds, updatedRewardIssuedSeconds, rewardConsumedSeconds))
    }

    @Synchronized
    fun consumeRewardSeconds(
        context: Context,
        rule: EarnItRuleStore.Rule,
        consumedSeconds: Long
    ): Snapshot {
        val prefs = currentPrefs(context, rule)
        val productiveCreditedSeconds = prefs.getLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), 0L)
        val rewardIssuedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), 0L)
        val rewardConsumedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS), 0L)
        // Time earned on other devices (synced) can be spent here too.
        val remote = RemoteLedgerStore.counters(context, rule.id)
        val remainingRewardSeconds = (rewardIssuedSeconds + remote.issuedSeconds - rewardConsumedSeconds - remote.consumedSeconds)
            .coerceAtLeast(0L)
        val secondsToConsume = consumedSeconds.coerceAtLeast(0L).coerceAtMost(remainingRewardSeconds)

        if (secondsToConsume <= 0L) {
            return withRemote(context, rule, Snapshot(productiveCreditedSeconds, rewardIssuedSeconds, rewardConsumedSeconds))
        }

        val updatedRewardConsumedSeconds = rewardConsumedSeconds + secondsToConsume
        prefs.edit()
            .putLong(ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS), updatedRewardConsumedSeconds)
            .commit()

        return withRemote(context, rule, Snapshot(productiveCreditedSeconds, rewardIssuedSeconds, updatedRewardConsumedSeconds))
    }

    /** This device's balance plus what other signed-in devices earned and spent today. */
    @Synchronized
    fun snapshot(context: Context, rule: EarnItRuleStore.Rule): Snapshot =
        withRemote(context, rule, localSnapshot(context, rule))

    /** Today's counters recorded on this device only, as pushed to the shared ledger. */
    @Synchronized
    internal fun localCounters(context: Context, rule: EarnItRuleStore.Rule): LedgerCounters {
        val local = localSnapshot(context, rule)
        val prefs = currentPrefs(context, rule)
        val prefix = "${rule.id}_${KEY_REQUIREMENT_PROGRESS_SECONDS}_"
        val progress = prefs.all.entries
            .filter { it.key.startsWith(prefix) }
            .mapNotNull { (key, value) -> (value as? Long)?.let { key.removePrefix(prefix) to it } }
            .toMap()
        val todos = rule.requirements.filter { it.isTodos }
            .associate { it.app.packageName to DailyTodoStore.progressSeconds(context, it) }
        return LedgerCounters(local.rewardIssuedSeconds, local.rewardConsumedSeconds, progress + todos)
    }

    private fun withRemote(context: Context, rule: EarnItRuleStore.Rule, local: Snapshot): Snapshot {
        val remote = RemoteLedgerStore.counters(context, rule.id)
        if (remote.issuedSeconds == 0L && remote.consumedSeconds == 0L) return local
        return Snapshot(
            productiveCreditedSeconds = local.productiveCreditedSeconds,
            rewardIssuedSeconds = local.rewardIssuedSeconds + remote.issuedSeconds,
            rewardConsumedSeconds = local.rewardConsumedSeconds + remote.consumedSeconds
        )
    }

    private fun localSnapshot(context: Context, rule: EarnItRuleStore.Rule): Snapshot {
        val prefs = currentPrefs(context, rule)
        return Snapshot(
            productiveCreditedSeconds = prefs.getLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), 0L),
            rewardIssuedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), 0L),
            rewardConsumedSeconds = prefs.getLong(ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS), 0L)
        )
    }

    fun activeProductiveUsageSecondsToday(
        usageStatsManager: UsageStatsManager,
        rule: EarnItRuleStore.Rule
    ): Long {
        return rule.earnAppPackages.sumOf { packageName ->
            activeAppUsageSecondsToday(usageStatsManager, rule, packageName)
        }
    }

    internal data class TrackedHandoffCreditDecision(
        val creditStartMillis: Long,
        val activeSeconds: Long,
        val rejectionReason: String?
    )

    data class DeepWorkCreditResult(val snapshot: Snapshot, val creditedRewardSeconds: Long)

    @Synchronized
    fun creditDeepWork(
        context: Context,
        rule: EarnItRuleStore.Rule,
        sessionId: String,
        elapsedSeconds: Long
    ): DeepWorkCreditResult {
        val prefs = currentPrefs(context, rule)
        val current = localSnapshot(context, rule)
        if (!supportsDeepWorkEarning(rule.type) || sessionId.isBlank()) {
            return DeepWorkCreditResult(withRemote(context, rule, current), 0L)
        }
        val processedKey = ruleKey(rule, KEY_DEEP_WORK_PROCESSED_SESSION_IDS)
        val processedSessionIds = prefs.getStringSet(processedKey, emptySet()).orEmpty()
        val rewardSeconds = deepWorkRewardSeconds(elapsedSeconds, rule.rewardSecondsPerProductiveSecond)
        if (sessionId in processedSessionIds || rewardSeconds <= 0L) {
            return DeepWorkCreditResult(withRemote(context, rule, current), 0L)
        }
        val issued = current.rewardIssuedSeconds + rewardSeconds
        val updatedProcessedIds = processedSessionIds.toMutableSet().apply { add(sessionId) }
        prefs.edit()
            .putStringSet(processedKey, updatedProcessedIds)
            .putLong(
                ruleKey(rule, KEY_DEEP_WORK_CREDITED_SECONDS),
                prefs.getLong(ruleKey(rule, KEY_DEEP_WORK_CREDITED_SECONDS), 0L) + elapsedSeconds.coerceAtLeast(0L)
            )
            .putLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), issued)
            .commit()
        return DeepWorkCreditResult(
            withRemote(context, rule, Snapshot(current.productiveCreditedSeconds, issued, current.rewardConsumedSeconds)),
            rewardSeconds
        )
    }

    fun activeAppUsageSecondsToday(
        usageStatsManager: UsageStatsManager,
        rule: EarnItRuleStore.Rule,
        packageName: String,
        earnsFromMillis: Long = 0L
    ): Long {
        val now = System.currentTimeMillis()
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val events = usageStatsManager.queryEvents(startOfDay, now)
        val event = UsageEvents.Event()
        var totalMillis = 0L
        val stretches = ForegroundStretches { openedPackage, startedAt, endedAt ->
            if (openedPackage == packageName) totalMillis += activeOverlapMillis(maxOf(startedAt, earnsFromMillis), endedAt, rule)
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            stretches.add(event.eventType, event.packageName ?: continue, event.className, event.timeStamp)
        }
        stretches.finish(now)

        return totalMillis / 1_000L
    }

    fun activeProductiveUsageSecondsToday(
        context: Context,
        usageStatsManager: UsageStatsManager,
        rule: EarnItRuleStore.Rule
    ): Long {
        return rule.earnAppPackages.sumOf { packageName ->
            activeAppUsageSecondsToday(context, usageStatsManager, rule, packageName)
        }
    }

    fun activeAppUsageSecondsToday(
        context: Context,
        usageStatsManager: UsageStatsManager,
        rule: EarnItRuleStore.Rule,
        packageName: String
    ): Long {
        return activeAppUsageSecondsToday(usageStatsManager, rule, packageName, earnsFromMillis(context, rule)) +
            trackedHandoffSeconds(context, rule, packageName)
    }

    @Synchronized
    fun creditCompletionProgress(
        context: Context,
        rule: EarnItRuleStore.Rule,
        usageStatsManager: UsageStatsManager
    ): Map<String, Long> {
        val prefs = currentPrefs(context, rule)
        val updates = rule.requirements.associate { requirement ->
            val progress = if (requirement.isTodos) {
                DailyTodoStore.progressSeconds(context, requirement)
            } else {
                activeAppUsageSecondsToday(usageStatsManager, rule, requirement.app.packageName).coerceAtLeast(0L)
            }
            requirement.app.packageName to progress
        }
        val editor = prefs.edit()
        updates.forEach { (packageName, progress) ->
            editor.putLong(requirementKey(rule, packageName), progress)
        }
        editor.commit()
        return updates
    }

    @Synchronized
    fun creditCompletionProgress(
        context: Context,
        rule: EarnItRuleStore.Rule,
        usageStatsManager: UsageStatsManager,
        includeTrackedHandoffs: Boolean
    ): Map<String, Long> {
        if (!includeTrackedHandoffs) {
            return creditCompletionProgress(context, rule, usageStatsManager)
        }

        val prefs = currentPrefs(context, rule)
        val updates = rule.requirements.associate { requirement ->
            val progress = if (requirement.isTodos) {
                DailyTodoStore.progressSeconds(context, requirement)
            } else {
                activeAppUsageSecondsToday(context, usageStatsManager, rule, requirement.app.packageName).coerceAtLeast(0L)
            }
            requirement.app.packageName to progress
        }
        val editor = prefs.edit()
        updates.forEach { (packageName, progress) ->
            editor.putLong(requirementKey(rule, packageName), progress)
        }
        editor.commit()
        return updates
    }

    @Synchronized
    fun creditTrackedAppHandoff(
        context: Context,
        rules: List<EarnItRuleStore.Rule>,
        logicalPackageName: String,
        startedAtMillis: Long,
        endedAtMillis: Long
    ) {
        if (endedAtMillis <= startedAtMillis) {
            logTrackedHandoffCredit(context, null, logicalPackageName, startedAtMillis, endedAtMillis, null, startedAtMillis, 0L, "invalid-interval")
            return
        }
        rules.filter { it.enabled }.forEach { rule ->
            val shouldCredit = when (rule.type) {
                EarnItRuleStore.RuleType.EarnRewardTime -> logicalPackageName in rule.earnAppPackages
                EarnItRuleStore.RuleType.CompleteToUnlock -> rule.requirements.any {
                    it.app.packageName == logicalPackageName
                }
                EarnItRuleStore.RuleType.ScheduledBlock -> false
            }
            if (!shouldCredit) return@forEach

            val prefs = currentPrefs(context, rule)
            val cursorKey = trackedHandoffCursorKey(rule, logicalPackageName)
            val creditCursor = maxOf(prefs.getLong(cursorKey, startedAtMillis), earnsFromMillis(context, rule))
            val decision = trackedHandoffCreditDecision(
                rule = rule,
                startedAtMillis = startedAtMillis,
                endedAtMillis = endedAtMillis,
                creditCursor = creditCursor
            )
            if (decision.rejectionReason == "duplicate-interval") {
                logTrackedHandoffCredit(context, rule, logicalPackageName, startedAtMillis, endedAtMillis, creditCursor, decision.creditStartMillis, 0L, "duplicate-interval")
                return@forEach
            }
            val key = trackedHandoffKey(rule, logicalPackageName)
            val updated = prefs.getLong(key, 0L) + decision.activeSeconds
            prefs.edit()
                .putLong(cursorKey, endedAtMillis)
                .putLong(key, updated)
                .commit()
            logTrackedHandoffCredit(
                context = context,
                rule = rule,
                logicalPackageName = logicalPackageName,
                startedAtMillis = startedAtMillis,
                endedAtMillis = endedAtMillis,
                creditCursor = creditCursor,
                creditStartMillis = decision.creditStartMillis,
                creditedSeconds = decision.activeSeconds,
                rejectionReason = decision.rejectionReason
            )
        }
    }

    internal fun trackedHandoffCreditDecision(
        rule: EarnItRuleStore.Rule,
        startedAtMillis: Long,
        endedAtMillis: Long,
        creditCursor: Long
    ): TrackedHandoffCreditDecision {
        val creditStartMillis = maxOf(startedAtMillis, creditCursor)
        if (endedAtMillis <= creditStartMillis) {
            return TrackedHandoffCreditDecision(
                creditStartMillis = creditStartMillis,
                activeSeconds = 0L,
                rejectionReason = "duplicate-interval"
            )
        }
        val activeSeconds = activeOverlapMillis(creditStartMillis, endedAtMillis, rule) / 1_000L
        return TrackedHandoffCreditDecision(
            creditStartMillis = creditStartMillis,
            activeSeconds = activeSeconds,
            rejectionReason = if (activeSeconds == 0L) "outside-active-schedule" else null
        )
    }

    @Synchronized
    fun completionProgress(context: Context, rule: EarnItRuleStore.Rule): Map<String, Long> {
        val prefs = currentPrefs(context, rule)
        // Progress made on other devices counts too, keyed the same way ("web:domain" for sites).
        val remote = RemoteLedgerStore.counters(context, rule.id).progressSeconds
        return rule.requirements.associate { requirement ->
            val key = requirement.app.packageName
            // To-dos are read live: no usage event follows a tick, so the saved value can be behind.
            val local = if (requirement.isTodos) {
                DailyTodoStore.progressSeconds(context, requirement)
            } else {
                prefs.getLong(requirementKey(rule, key), 0L)
            }
            key to local + (remote[key] ?: 0L)
        }
    }

    @Synchronized
    fun deleteRuleState(context: Context, ruleId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = "${ruleId}_"
        val keys = prefs.all.keys.filter { it.startsWith(prefix) }
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
        editor.commit()
    }

    private fun activeOverlapMillis(startMillis: Long, endMillis: Long, rule: EarnItRuleStore.Rule): Long {
        if (endMillis <= startMillis) return 0L
        var total = 0L
        val cursor = Calendar.getInstance().apply { timeInMillis = startMillis }
        while (cursor.timeInMillis < endMillis) {
            val day = cursor.toEarnItDay()
            val minute = cursor.get(Calendar.HOUR_OF_DAY) * 60 + cursor.get(Calendar.MINUTE)
            val nextMinute = cursor.clone() as Calendar
            nextMinute.set(Calendar.SECOND, 0)
            nextMinute.set(Calendar.MILLISECOND, 0)
            nextMinute.add(Calendar.MINUTE, 1)
            val segmentEnd = minOf(endMillis, nextMinute.timeInMillis)
            if (rule.isActiveAt(day, minute)) {
                total += segmentEnd - cursor.timeInMillis
            }
            cursor.timeInMillis = segmentEnd
        }
        return total
    }

    private fun currentPrefs(context: Context, rule: EarnItRuleStore.Rule): SharedPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = todayKey()
        val dayKey = ruleKey(rule, KEY_ACCOUNTING_DAY)
        val signatureKey = ruleKey(rule, KEY_RULE_SIGNATURE)
        val ruleSignature = rule.signature()
        if (!prefs.contains(dayKey)) {
            migrateLegacyLedgerIfPresent(prefs, rule, today, ruleSignature)
        }
        val storedDay = prefs.getString(dayKey, null)
        val storedSignature = prefs.getString(signatureKey, null)
        if (!shouldResetRuleLedger(storedDay, today, storedSignature, ruleSignature)) return prefs
        val editor = prefs.edit()
            .putString(dayKey, today)
            .putString(signatureKey, ruleSignature)
        if (storedDay == today && storedSignature != null) {
            // The Rule was edited, the day did not change: time earned and spent today still counts.
            if (earningTermsChanged(storedSignature, ruleSignature)) {
                editor.putBoolean(ruleKey(rule, KEY_REBASELINE_PENDING), true)
            }
        } else {
            clearRulePackageKeys(prefs, editor, rule, KEY_REQUIREMENT_PROGRESS_SECONDS)
            clearRulePackageKeys(prefs, editor, rule, KEY_TRACKED_HANDOFF_SECONDS)
            clearRulePackageKeys(prefs, editor, rule, KEY_TRACKED_HANDOFF_CREDIT_CURSOR)
            editor
                .remove(ruleKey(rule, KEY_REBASELINE_PENDING))
                .putLong(ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS), 0L)
                .putLong(ruleKey(rule, KEY_REWARD_ISSUED_SECONDS), 0L)
                .putLong(ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS), 0L)
                .putLong(ruleKey(rule, KEY_DEEP_WORK_CREDITED_SECONDS), 0L)
        }
        editor.commit()
        return prefs
    }

    private fun migrateLegacyLedgerIfPresent(
        prefs: SharedPreferences,
        rule: EarnItRuleStore.Rule,
        today: String,
        ruleSignature: String
    ) {
        val legacyDay = prefs.getString(KEY_ACCOUNTING_DAY, null)
        if (rule.id != "default" || legacyDay != today) return

        prefs.edit()
            .putString(ruleKey(rule, KEY_ACCOUNTING_DAY), legacyDay)
            .putString(ruleKey(rule, KEY_RULE_SIGNATURE), ruleSignature)
            .putLong(
                ruleKey(rule, KEY_PRODUCTIVE_CREDITED_SECONDS),
                prefs.getLong(KEY_PRODUCTIVE_CREDITED_SECONDS, 0L)
            )
            .putLong(
                ruleKey(rule, KEY_REWARD_ISSUED_SECONDS),
                prefs.getLong(KEY_REWARD_ISSUED_SECONDS, 0L)
            )
            .putLong(
                ruleKey(rule, KEY_REWARD_CONSUMED_SECONDS),
                prefs.getLong(KEY_REWARD_CONSUMED_SECONDS, 0L)
            )
            .commit()
    }

    private fun ruleKey(rule: EarnItRuleStore.Rule, key: String): String {
        return "${rule.id}_$key"
    }

    private fun requirementKey(rule: EarnItRuleStore.Rule, packageName: String): String {
        return "${rule.id}_${KEY_REQUIREMENT_PROGRESS_SECONDS}_$packageName"
    }

    private fun trackedHandoffSeconds(context: Context, rule: EarnItRuleStore.Rule, packageName: String): Long {
        return currentPrefs(context, rule).getLong(trackedHandoffKey(rule, packageName), 0L)
    }

    private fun trackedHandoffKey(rule: EarnItRuleStore.Rule, packageName: String): String {
        return "${rule.id}_${KEY_TRACKED_HANDOFF_SECONDS}_$packageName"
    }

    private fun trackedHandoffCursorKey(rule: EarnItRuleStore.Rule, packageName: String): String {
        return "${rule.id}_${KEY_TRACKED_HANDOFF_CREDIT_CURSOR}_$packageName"
    }

    private fun logTrackedHandoffCredit(
        context: Context,
        rule: EarnItRuleStore.Rule?,
        logicalPackageName: String,
        startedAtMillis: Long,
        endedAtMillis: Long,
        creditCursor: Long?,
        creditStartMillis: Long,
        creditedSeconds: Long,
        rejectionReason: String?
    ) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        Log.d(
            "EarnItRewardLedger",
            "trackedHandoff rule=${rule?.id} type=${rule?.type} enabled=${rule?.enabled} " +
                "scheduleActive=${rule?.isActiveNow()} logicalPackage=$logicalPackageName " +
                "sessionStart=$startedAtMillis sessionEnd=$endedAtMillis cursor=$creditCursor " +
                "creditInterval=$creditStartMillis..$endedAtMillis creditedSeconds=$creditedSeconds " +
                "rejection=${rejectionReason ?: "none"}"
        )
    }

    private fun clearRulePackageKeys(
        prefs: SharedPreferences,
        editor: SharedPreferences.Editor,
        rule: EarnItRuleStore.Rule,
        key: String
    ) {
        val prefix = "${rule.id}_${key}_"
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
    }

    private fun EarnItRuleStore.Rule.signature(): String {
        val blockedRuleId = blockedApps.map { it.packageName }.sorted().joinToString(",")
        val blockedDomainsId = normalizedBlockedDomains.joinToString(",")
        val activeDaysId = activeDays.sorted().joinToString(",")
        val earnRuleId = earnApps.map { it.packageName }.sorted().joinToString(",")
        val requirementsId = requirements.joinToString(",") { "${it.app.packageName}:${it.requiredSeconds}" }
        val windowsId = effectiveTimeWindows.joinToString(",") { "${it.startMinute}-${it.endMinute}" }
        val legacyCompatible = "$type|$earnRuleId|$blockedRuleId|$rewardSecondsPerProductiveSecond|$activeDaysId|$windowsId|$requirementsId"
        return if (blockedDomainsId.isEmpty()) legacyCompatible else "$legacyCompatible|domains=$blockedDomainsId"
    }

    private fun todayKey(): String {
        return SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
    }

    private fun Calendar.toEarnItDay(): Int {
        return when (get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
    }
}

/**
 * Today's ledger counters from the user's other devices, summed per Rule. Written by
 * [CloudSyncEngine] after each sync; read on every evaluation, so it is cached in memory.
 */
internal object RemoteLedgerStore {
    private const val PREFS_NAME = "earnit_remote_ledger"
    private const val KEY_DAY = "day"
    private const val KEY_COUNTERS = "counters"

    @Volatile private var cache: Pair<String, Map<String, LedgerCounters>>? = null

    fun counters(context: Context, ruleId: String): LedgerCounters {
        val today = todayLedgerDay()
        val cached = cache ?: load(context).also { cache = it }
        if (cached.first != today) return LedgerCounters()
        return cached.second[ruleId] ?: LedgerCounters()
    }

    fun save(context: Context, day: String, byRule: Map<String, LedgerCounters>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_DAY, day)
            .putString(KEY_COUNTERS, LedgerSync.encodeCounters(byRule))
            .commit()
        cache = day to byRule
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        cache = null
    }

    private fun load(context: Context): Pair<String, Map<String, LedgerCounters>> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_DAY, null).orEmpty() to LedgerSync.decodeCounters(prefs.getString(KEY_COUNTERS, null))
    }
}

/** Same day key as RewardLedger's accounting day and the Chrome extension's todayKey(). */
internal fun todayLedgerDay(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

internal fun deepWorkRewardSeconds(elapsedSeconds: Long, rewardSecondsPerProductiveSecond: Int): Long =
    elapsedSeconds.coerceAtLeast(0L) * rewardSecondsPerProductiveSecond.coerceAtLeast(1) / 10L

/** Reward owed for the productive total moving from [fromSeconds] to [toSeconds]. Many small steps pay the same as one. */
internal fun newRewardSeconds(fromSeconds: Long, toSeconds: Long, rewardSecondsPerProductiveSecond: Int): Long =
    (deepWorkRewardSeconds(toSeconds, rewardSecondsPerProductiveSecond) -
        deepWorkRewardSeconds(fromSeconds, rewardSecondsPerProductiveSecond)).coerceAtLeast(0L)

/** True when the apps that earn, or the hours they earn in, differ between two saved Rule signatures. */
internal fun earningTermsChanged(before: String, after: String): Boolean {
    val old = before.split('|')
    val new = after.split('|')
    // Signature order: type | earn apps | locked apps | ratio | days | hours | requirements | domains
    return listOf(0, 1, 4, 5).any { old.getOrNull(it) != new.getOrNull(it) }
}

internal fun shouldResetRuleLedger(
    storedDay: String?,
    currentDay: String,
    storedRuleSignature: String?,
    currentRuleSignature: String
): Boolean = storedDay != currentDay || storedRuleSignature != currentRuleSignature
