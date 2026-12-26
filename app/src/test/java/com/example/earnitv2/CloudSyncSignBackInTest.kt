package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signing in again, or a restored backup, must not undo newer changes. Twin of sync-sign-back-in.test.js. */
class CloudSyncSignBackInTest {
    private fun payload(ratio: Int) = RuleSyncCodec.encode(
        EarnItRuleStore.Rule(
            id = "rule-1",
            productivePackage = "com.duolingo",
            productiveName = "Duolingo",
            blockedApps = listOf(EarnItRuleStore.RuleApp("com.instagram.android", "Instagram")),
            rewardSecondsPerProductiveSecond = ratio,
            activeDays = setOf(1, 2, 3, 4, 5),
            startMinute = 0,
            endMinute = 1_440
        )
    )

    private fun server(payload: String, at: Long, deleted: Boolean = false) = listOf(
        SyncRecord(SyncCollections.RULES, "rule-1", payload, at, deleted, "chrome-1", "web")
    )

    private fun plan(
        local: Map<String, String>,
        journal: Map<String, SyncJournalEntry>,
        remote: List<SyncRecord>,
        protectedIds: Set<String> = emptySet()
    ) = SyncPlanner.plan(SyncCollections.RULES, local, journal, remote, 1_000L, "phone", "android", protectedIds)

    // Signed out and in again, or restored from a backup. The Rule is here but the journal is not.
    @Test
    fun withoutAJournalTheServerCopyOfAKnownRuleWins() {
        val result = plan(mapOf("rule-1" to payload(2)), emptyMap(), server(payload(5), 500L))
        assertTrue("a copy of unknown age must not replace the server's", result.pushes.isEmpty())
        assertEquals(1, result.applyUpserts.size)
    }

    @Test
    fun withoutAJournalARuleDeletedElsewhereStaysDeleted() {
        val result = plan(mapOf("rule-1" to payload(2)), emptyMap(), server("{}", 500L, deleted = true))
        assertTrue(result.pushes.isEmpty())
        assertEquals(listOf("rule-1"), result.applyDeletes)
    }

    // Guard for the fix: passes today and must keep passing.
    @Test
    fun withoutAJournalStrictModeStillKeepsTheLocalRule() {
        val result = plan(mapOf("rule-1" to payload(2)), emptyMap(), server("{}", 5_000L, deleted = true), setOf("rule-1"))
        assertTrue(result.applyDeletes.isEmpty())
        assertFalse(result.pushes.single().deleted)
    }

    @Test
    fun signingOutKeepsTheJournalForTheSameAccountOnly() {
        val store = CloudSyncStore(FakeLedgerContext())
        fun session(user: String) = CloudSession(user, "$user@example.com", "access", "refresh", 1L)
        val journal = mapOf("rule-1" to SyncJournalEntry("hash", 5L, false))
        store.saveSession(session("a"))
        store.saveRuleJournal(journal)
        store.clearSession()
        assertEquals(null, store.session())
        store.saveSession(session("a"))
        assertEquals(journal, store.ruleJournal())
        store.clearSession()
        store.saveSession(session("b"))
        assertTrue(store.ruleJournal().isEmpty())
    }
}
