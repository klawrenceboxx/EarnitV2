package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeepWorkEndTest {
    private val hour = 3_600_000L
    private val session = DeepWorkSession(
        phase = DeepWorkPhase.Active, goalSeconds = 1_800L,
        startedElapsedRealtime = 10 * hour, startedWallClock = 100 * hour
    )

    @Test fun theEndIsDueWhenTheGoalIsReached() {
        assertEquals(1_800_000L, deepWorkMillisUntilGoal(session, 10 * hour, 100 * hour))
        assertEquals(600_000L, deepWorkMillisUntilGoal(session, 10 * hour + 1_200_000L, 100 * hour))
        assertEquals(0L, deepWorkMillisUntilGoal(session, 20 * hour, 100 * hour))
    }

    @Test fun nothingIsDueWithoutARunningGoal() {
        assertNull(deepWorkMillisUntilGoal(session.copy(goalSeconds = null), 11 * hour, 101 * hour))
        assertNull(deepWorkMillisUntilGoal(DeepWorkSession(), 11 * hour, 101 * hour))
    }

    /** Ten minutes in, the phone restarts. Its uptime later passes the old start value again. */
    @Test fun aRestartNeverMovesTheTimerBackwards() {
        val early = session.copy(startedElapsedRealtime = 600_000L)
        val rebased = deepWorkAfterReboot(early, nowElapsed = 60_000L, nowWall = 100 * hour + 600_000L)
        assertEquals(600L, rebased.elapsedSeconds(60_000L, 100 * hour + 600_000L))
        assertEquals(1_260L, rebased.elapsedSeconds(720_000L, 100 * hour + 1_260_000L))
        // The old code counted from the previous boot's start value and lost ten minutes here.
        assertEquals(120L, early.elapsedSeconds(720_000L, 100 * hour + 1_260_000L))
    }
}
