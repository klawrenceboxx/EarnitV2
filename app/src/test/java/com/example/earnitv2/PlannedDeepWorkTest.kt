package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannedDeepWorkTest {
    private val today = LocalDate.of(2027, 1, 4)
    private fun at(hour: Int, minute: Int = 0, day: LocalDate = today): LocalDateTime = day.atTime(hour, minute)

    /** 9:00 to 10:00 Deep work, 10:00 Rest, 10:30 to 11:30 Deep work. */
    private val plan: DayPlan = mapOf(18 to "Deep work", 19 to "Deep work", 20 to "Rest", 21 to "Deep work", 22 to "Deep work")

    private fun next(now: LocalDateTime, vararg plans: Pair<LocalDate, DayPlan>) =
        PlannedDeepWork.nextStart(now) { plans.toMap()[it].orEmpty() }

    @Test fun asksAtTheStartOfABlockAndAgainAfterARest() {
        assertEquals(at(9), next(at(8), today to plan))
        assertEquals(at(10, 30), next(at(9), today to plan))
        assertNull(next(at(10, 30), today to plan))
    }

    @Test fun backToBackBlocksAskOnce() {
        val named = mapOf(18 to "Deep work", 19 to "Deep work: essay", 20 to "DEEP WORK")
        assertEquals(listOf(PlannedDeepWork.Block(18, 21)), PlannedDeepWork.blocks(named))
        assertNull(next(at(9), today to named))
    }

    @Test fun aPlanMadeTheDayBeforeAsksTheNextDay() {
        val tomorrow = today.plusDays(1)
        assertEquals(at(9, day = tomorrow), next(at(21), today to plan, tomorrow to plan))
    }

    @Test fun otherActivitiesNeverAsk() {
        assertNull(next(at(6), today to mapOf(18 to "Client work", 19 to "Gym")))
    }

    @Test fun aBlockRunsUntilItsLastHalfHourEnds() {
        assertEquals(at(10), PlannedDeepWork.currentEnd(at(9, 3), plan))
        assertNull(PlannedDeepWork.currentEnd(at(10), plan))
        assertNull(PlannedDeepWork.currentEnd(at(8, 59), plan))
    }

    @Test fun startingAPlannedBlockRunsToItsEnd() {
        val now = 1_000_000_000L
        assertEquals(3_420L, deepWorkGoalSeconds(1_800L, now + 3_420_000L, now))
        assertEquals(1_800L, deepWorkGoalSeconds(1_800L, now + 60_000L, now))
        assertEquals(1_800L, deepWorkGoalSeconds(1_800L, 0L, now))
    }

    @Test fun onlyAGoalThatWasJustReachedEarnsABreak() {
        val session = DeepWorkSession(phase = DeepWorkPhase.Active, goalSeconds = 1_800L, startedElapsedRealtime = 1_000L, startedWallClock = 1_000L)
        fun earns(seconds: Long, of: DeepWorkSession = session) = deepWorkEarnsBreak(of, 1_000L + seconds * 1_000L, 1_000L + seconds * 1_000L)
        assertFalse(earns(1_799L))
        assertTrue(earns(1_800L))
        assertTrue(earns(1_800L + 600L))
        assertFalse(earns(3 * 3_600L))
        assertFalse(earns(1_800L, session.copy(goalSeconds = null)))
    }

    @Test fun aBreakRunsThenAsksThenGoesAway() {
        val rest = DeepWorkBreak(endsElapsedRealtime = 300_000L)
        assertEquals(DeepWorkBreak.Phase.Running, rest.phase(299_999L))
        assertEquals(300L, rest.remainingSeconds(0L))
        assertEquals(DeepWorkBreak.Phase.Over, rest.phase(300_000L))
        assertNull(rest.phase(300_000L + DeepWorkBreak.QUESTION_MILLIS))
    }
}
