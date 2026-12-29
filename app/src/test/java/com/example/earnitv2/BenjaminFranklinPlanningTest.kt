package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenjaminFranklinPlanningTest {
    private val date = LocalDate.of(2026, 8, 25)
    private val utc = ZoneId.of("UTC")

    @Test
    fun timeBlocks_roundTripAndLoadChronologically() {
        val later = block(id = "later", title = "Cold Calls", start = 13 * 60, end = 13 * 60 + 30)
        val earlier = block(
            id = "earlier",
            title = "Deep Work",
            start = 9 * 60,
            end = 11 * 60,
            commitmentDate = date,
            accountability = true,
            protection = true
        )

        val decoded = decodeTimeBlocks(encodeTimeBlocks(listOf(later, earlier)), date)

        assertEquals(listOf("earlier", "later"), decoded.map { it.id })
        assertEquals(date, decoded.first().commitmentDate)
        assertTrue(decoded.first().accountabilityEnabled)
        assertTrue(decoded.first().focusProtectionEnabled)
    }

    @Test
    fun invalidOrCorruptBlocksFailClosed() {
        assertNull(normalizeTimeBlock(block(start = 600, end = 600)))
        assertNull(normalizeTimeBlock(block(start = -1, end = 60)))
        assertTrue(decodeTimeBlocks("not-a-valid-record", date).isEmpty())
    }

    @Test
    fun templates_roundTripWithDurationAndAccountabilityDefaults() {
        val template = BlockTemplate(
            id = "reading",
            title = " Reading ",
            defaultDurationMinutes = 30,
            accountabilityEnabled = true,
            createdAtMillis = 10L,
            focusProtectionEnabled = true
        )

        val decoded = decodeBlockTemplates(encodeBlockTemplates(listOf(template))).single()

        assertEquals("Reading", decoded.title)
        assertEquals(30, decoded.defaultDurationMinutes)
        assertTrue(decoded.accountabilityEnabled)
        assertTrue(decoded.focusProtectionEnabled)
    }

    @Test
    fun timeBlocksBecomeHalfHoursOfThePlan() {
        val plan = PlanTomorrow.fromTimeBlocks(
            listOf(
                block(id = "a", title = "Deep Work", start = 9 * 60, end = 10 * 60 + 10),
                block(id = "b", title = "Gym", start = 12 * 60 + 15, end = 13 * 60),
                block(id = "c", title = "Skipped", start = 15 * 60, end = 16 * 60).copy(status = TimeBlockStatus.Skipped),
                block(id = "d", title = "Late", start = 23 * 60, end = 1440)
            )
        )
        assertEquals(mapOf(18 to "Deep Work", 19 to "Deep Work", 24 to "Gym", 25 to "Gym"), plan)
    }

    @Test
    fun normalizationPreservesStableIdentityAndTrimsTitle() {
        val normalized = normalizeTimeBlock(block(id = " stable-id ", title = " Gym "))!!

        assertEquals("stable-id", normalized.id)
        assertEquals("Gym", normalized.title)
        assertFalse(normalized.accountabilityEnabled)
    }

    @Test
    fun interventionEligibilityRejectsDuplicatesStaleAndFinishedBlocks() {
        val block = block(accountability = true)
        val start = plannedTimeBlockStartMillis(block, utc)

        assertTrue(shouldDeliverTimeBlockIntervention(block, start, utc))
        assertFalse(shouldDeliverTimeBlockIntervention(block.copy(lastInterventionAtMillis = start), start + 1_000, utc))
        assertFalse(shouldDeliverTimeBlockIntervention(block, start + BLOCK_INTERVENTION_STALE_AFTER_MILLIS + 1, utc))
        assertFalse(shouldDeliverTimeBlockIntervention(block, plannedTimeBlockEndMillis(block, utc), utc))
        assertEquals(TimeBlockStatus.Missed, resolvedTimeBlockStatus(block, plannedTimeBlockEndMillis(block, utc), utc))
    }

    @Test
    fun startCompleteAndSkipTransitionsPersistExecutionTimestamps() {
        val planned = block(accountability = true)
        val start = plannedTimeBlockStartMillis(planned, utc)
        val active = transitionTimeBlockToActive(planned, start, utc)!!

        assertEquals(TimeBlockStatus.Active, active.status)
        assertEquals(start, active.actualStartAtMillis)

        val completed = transitionTimeBlockToCompleted(active, start + 20 * 60_000L)!!
        assertEquals(TimeBlockStatus.Completed, completed.status)
        assertEquals(start + 20 * 60_000L, completed.actualEndAtMillis)

        val skipped = transitionTimeBlockToSkipped(planned, start, utc)!!
        assertEquals(TimeBlockStatus.Skipped, skipped.status)
        assertEquals(start, skipped.skippedAtMillis)
        assertNull(transitionTimeBlockToActive(skipped, start + 1_000L, utc))
    }

    @Test
    fun activeTransitionRecordsDeepWorkOwnershipWithoutChangingPlanningIdentity() {
        val planned = block(accountability = true, protection = true)
        val active = transitionTimeBlockToActive(
            planned,
            plannedTimeBlockStartMillis(planned, utc),
            zoneId = utc,
            linkedDeepWorkSessionId = "deep-work-session",
            ownsDeepWorkSession = true
        )!!

        assertEquals(planned.id, active.id)
        assertEquals("deep-work-session", active.linkedDeepWorkSessionId)
        assertTrue(active.ownsDeepWorkSession)
    }

    @Test
    fun snoozeCreatesANewEligibleTriggerBeforeTheBlockEnds() {
        val deliveredAt = plannedTimeBlockStartMillis(block(), utc)
        val delivered = block(accountability = true).copy(lastInterventionAtMillis = deliveredAt)
        val snoozed = transitionTimeBlockToSnoozed(delivered, deliveredAt, zoneId = utc)!!

        assertEquals(deliveredAt + DEFAULT_BLOCK_SNOOZE_MILLIS, snoozed.snoozedUntilMillis)
        assertTrue(shouldDeliverTimeBlockIntervention(snoozed, snoozed.snoozedUntilMillis!!, utc))
        assertNull(
            transitionTimeBlockToSnoozed(
                delivered,
                plannedTimeBlockEndMillis(delivered, utc) - 5 * 60_000L,
                zoneId = utc
            )
        )
    }

    @Test
    fun alarmSchedulingUsesFutureOrFreshCatchUpAndRejectsStaleBlocks() {
        val planned = block(accountability = true)
        val start = plannedTimeBlockStartMillis(planned, utc)

        assertEquals(start, accountabilityAlarmTriggerMillis(planned, start - 60_000L, utc))
        assertEquals(start + 5 * 60_000L + 1_000L, accountabilityAlarmTriggerMillis(planned, start + 5 * 60_000L, utc))
        assertNull(
            accountabilityAlarmTriggerMillis(
                planned,
                start + BLOCK_INTERVENTION_STALE_AFTER_MILLIS + 1,
                utc
            )
        )
        assertNull(accountabilityAlarmTriggerMillis(planned.copy(accountabilityEnabled = false), start, utc))
        assertNull(
            accountabilityAlarmTriggerMillis(
                planned.copy(lastInterventionAtMillis = start),
                start + 1_000L,
                utc
            )
        )
    }

    @Test
    fun activeBlockEndCheckInCatchesUpWithoutEndingTheBlock() {
        val active = transitionTimeBlockToActive(
            block(accountability = true),
            plannedTimeBlockStartMillis(block(), utc),
            utc
        )!!
        val end = plannedTimeBlockEndMillis(active, utc)

        assertEquals(end, timeBlockEndAlarmTriggerMillis(active, end - 60_000L, utc))
        assertEquals(end + 61_000L, timeBlockEndAlarmTriggerMillis(active, end + 60_000L, utc))
        assertEquals(TimeBlockStatus.Active, resolvedTimeBlockStatus(active, end + 60_000L, utc))
        assertNull(timeBlockEndAlarmTriggerMillis(active.copy(lastEndInterventionAtMillis = end), end, utc))
    }

    @Test
    fun oldSevenFieldBlockRecordsRemainPlannedAndCompatible() {
        val raw = listOf("legacy", "Deep Work", "540", "600", "", "true", "1")
            .joinToString("\u001F")

        val decoded = decodeTimeBlocks(raw, date).single()

        assertEquals(TimeBlockStatus.Planned, decoded.status)
        assertNull(decoded.actualStartAtMillis)
        assertNull(decoded.lastInterventionAtMillis)
    }

    private fun block(
        id: String = "block-id",
        title: String = "Work",
        start: Int = 9 * 60,
        end: Int = 10 * 60,
        commitmentDate: LocalDate? = null,
        accountability: Boolean = false,
        protection: Boolean = false
    ) = PlannedTimeBlock(
        id = id,
        date = date,
        title = title,
        startMinute = start,
        endMinute = end,
        commitmentDate = commitmentDate,
        accountabilityEnabled = accountability,
        focusProtectionEnabled = protection,
        createdAtMillis = 1L
    )
}
