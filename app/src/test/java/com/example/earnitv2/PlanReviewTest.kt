package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PlanReviewTest {
    private val day = LocalDate.of(2026, 12, 23)
    private val zone = ZoneId.of("America/Toronto")
    private val plan: DayPlan = (18..21).associateWith { "Edit reel" } + (24..25).associateWith { "Gym" }
    private val settings = PlanTomorrowSettings(enabled = true)

    private fun at(minute: Int): LocalDateTime = day.atStartOfDay().plusMinutes(minute.toLong())
    private fun slice(app: String, from: Int, to: Int) =
        UsageSlice(app, at(from).atZone(zone).toInstant().toEpochMilli(), at(to).atZone(zone).toInstant().toEpochMilli())

    @Test
    fun onlyFinishedHalfHoursAreCompared() {
        val review = PlanReviews.build(day, at(10 * 60 + 15), plan, mapOf(18 to "Edit reel", 21 to "Gym"), emptyMap())
        assertEquals(2, review.plannedSoFar)
        assertEquals(1, review.wentToPlan)
        assertEquals(listOf(19), review.unmarked.map { it.slot })
        assertEquals("1 of 1 half hours went to plan, 1 to mark", review.summary)
        assertEquals("2 half hours to mark", PlanReviews.build(day, at(10 * 60 + 15), plan, emptyMap(), emptyMap()).summary)
        assertNull(review.slots.single { it.slot == 21 }.happened)
    }

    @Test
    fun anAppCountsOnlyAfterTenMinutesOfTheHalfHour() {
        val apps = mapOf("ig" to "Instagram", "yt" to "YouTube")
        val phone = PlanReviews.phoneTime(
            day,
            listOf(slice("ig", 9 * 60, 9 * 60 + 9), slice("ig", 9 * 60 + 35, 9 * 60 + 40), slice("ig", 9 * 60 + 50, 10 * 60 + 5),
                slice("yt", 10 * 60 + 5, 10 * 60 + 25), slice("mail", 10 * 60 + 30, 11 * 60)),
            apps, zone
        )
        assertEquals(mapOf(19 to "Instagram", 20 to "YouTube"), phone)
    }

    @Test
    fun phoneTimeIsASlipUntilThePersonSaysOtherwise() {
        val phone = mapOf(19 to "Instagram", 20 to "Instagram")
        val review = PlanReviews.build(day, at(24 * 60), plan, emptyMap(), phone)
        assertEquals("Instagram took 1 hour you planned for Edit reel.", review.insight)
        assertTrue(review.slots.single { it.slot == 19 }.fromPhone)

        val rest = PlanReviews.restWentToPlan(review, emptyMap())
        assertFalse(19 in rest)
        assertEquals(4, PlanReviews.build(day, at(24 * 60), plan, rest, phone).wentToPlan)

        val corrected = PlanReviews.build(day, at(24 * 60), plan, mapOf(19 to "Edit reel", 20 to "Edit reel"), phone)
        assertNull(corrected.insight)
        assertEquals(2, corrected.wentToPlan)
    }

    @Test
    fun joinsHalfHoursOfTheSameActivity() {
        assertEquals(
            listOf(PlanSegment(18, 22, "Edit reel"), PlanSegment(24, 26, "Gym")),
            PlanTomorrow.segments(plan)
        )
        assertEquals(emptyList<PlanSegment>(), PlanTomorrow.segments(emptyMap()))
    }

    @Test
    fun widgetSaysWhatIsOnNow() {
        fun now(minute: Int) = PlanWidgetState.build(at(minute), settings) { if (it == day) plan else emptyMap() }
        assertEquals("Next: Edit reel at 9:00 AM", now(8 * 60).now)
        assertEquals("Edit reel until 11:00 AM", now(9 * 60).now)
        assertEquals("Next: Gym at 12:00 PM", now(11 * 60).now)
        assertEquals("Your plan is over for today", now(13 * 60).now)
        assertEquals(-1, now(13 * 60).currentIndex)
        assertEquals("No plan for today", PlanWidgetState.build(at(600), settings) { emptyMap() }.now)
    }

    @Test
    fun widgetNudgesInTheEveningUntilTomorrowIsPlanned() {
        fun nudge(minute: Int, on: Boolean = true, planned: Boolean = false) =
            PlanWidgetState.build(at(minute), settings.copy(enabled = on)) { if (it == day || planned) plan else emptyMap() }.nudge
        assertNull(nudge(19 * 60))
        assertEquals("Thursday isn't planned", nudge(19 * 60 + 30))
        assertNull(nudge(22 * 60, planned = true))
        assertNull(nudge(22 * 60, on = false))
    }

    @Test
    fun widgetAlwaysHasANextChangeAndNeverMissesOne() {
        fun text(at: LocalDateTime) = PlanWidgetState.build(at, settings) { if (it == day) plan else emptyMap() }
        for (minute in 0 until 24 * 60) {
            val next = PlanWidgetState.nextChange(at(minute), settings, plan)
            assertTrue(next.isAfter(at(minute)) && !next.isAfter(at(24 * 60)))
            if (next.isAfter(at(minute + 1))) assertEquals(text(at(minute)), text(at(minute + 1)))
        }
    }
}
