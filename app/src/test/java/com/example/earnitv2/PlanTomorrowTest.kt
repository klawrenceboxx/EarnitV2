package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTomorrowTest {
    private val wednesday = LocalDate.of(2026, 12, 23)
    private val thursday = wednesday.plusDays(1)
    private val utc: ZoneId = ZoneOffset.UTC
    private val nothingPlanned = { _: LocalDate -> false }

    private fun millis(at: LocalDateTime) = at.toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun settings(
        armedAt: LocalDateTime = wednesday.minusDays(7).atTime(12, 0),
        due: Int = 21 * 60 + 30,
        minimum: Int = 12,
        ifMissed: PlanMissedAction = PlanMissedAction.BlockEverything
    ) = PlanTomorrowSettings(true, due, minimum, ifMissed, millis(armedAt))

    @Test
    fun offUntilTurnedOn() {
        val defaults = PlanTomorrowSettings()
        assertFalse(defaults.enabled)
        assertEquals(21 * 60 + 30, defaults.dueMinute)
        assertEquals(12, defaults.minimumHalfHours)
        assertNull(PlanTomorrow.overdue(defaults, wednesday.atTime(23, 0), nothingPlanned, utc))
        assertNull(PlanTomorrow.nextReminder(defaults, wednesday.atTime(12, 0), nothingPlanned))
    }

    @Test
    fun locksFromTheDeadlineForTomorrow() {
        val planned = { date: LocalDate -> date == wednesday }
        assertNull(PlanTomorrow.overdue(settings(), wednesday.atTime(21, 29, 59), planned, utc))
        val overdue = PlanTomorrow.overdue(settings(), wednesday.atTime(21, 30), planned, utc)
        assertEquals(OverduePlan(thursday, wednesday.atTime(21, 30), 12), overdue)
    }

    @Test
    fun savingThePlanUnlocks() {
        assertNull(PlanTomorrow.overdue(settings(), wednesday.atTime(23, 0), { it == thursday }, utc))
        // and stays unlocked until the next deadline
        assertNull(PlanTomorrow.overdue(settings(), thursday.atTime(21, 29), { it == thursday }, utc))
        assertNotNull(PlanTomorrow.overdue(settings(), thursday.atTime(21, 30), { it == thursday }, utc))
    }

    @Test
    fun missedLastNightIsAskedForThisMorning() {
        val overdue = PlanTomorrow.overdue(settings(), thursday.atTime(0, 5), nothingPlanned, utc)
        assertEquals(thursday, overdue?.target)
        assertEquals(thursday, PlanTomorrow.planningDay(overdue, thursday.atTime(0, 5)))
    }

    @Test
    fun turningItOnAfterTheDeadlineWaitsForTomorrow() {
        val late = settings(armedAt = wednesday.atTime(22, 0))
        assertNull(PlanTomorrow.overdue(late, wednesday.atTime(22, 1), nothingPlanned, utc))
        assertNull(PlanTomorrow.overdue(late, thursday.atTime(9, 0), nothingPlanned, utc))
        assertNotNull(PlanTomorrow.overdue(late, thursday.atTime(21, 30), nothingPlanned, utc))
    }

    @Test
    fun aLatePlanCanAlwaysBeFinished() {
        // Every minute of a missed day, for every setting: what is asked for fits in what is left.
        for (minimum in listOf(2, 12, PlanTomorrow.MAX_HALF_HOURS)) {
            for (due in listOf(PlanTomorrow.MIN_DUE_MINUTE, 21 * 60 + 30, PlanTomorrow.MAX_DUE_MINUTE)) {
                for (minute in 0 until 48 * 60) {
                    val now = wednesday.atStartOfDay().plusMinutes(minute.toLong())
                    val overdue = PlanTomorrow.overdue(settings(due = due, minimum = minimum), now, nothingPlanned, utc) ?: continue
                    val left = PlanTomorrow.SLOTS.count {
                        overdue.target.atStartOfDay().plusMinutes((it + 1) * 30L).isAfter(now)
                    }
                    assertTrue("$now asks ${overdue.requiredHalfHours} of $left", overdue.requiredHalfHours in 1..left)
                    // The planner opens on the very day the lock is waiting for.
                    assertEquals(overdue.target, PlanTomorrow.planningDay(overdue, now))
                    // And planning that day clears it.
                    assertNull(PlanTomorrow.overdue(settings(due = due, minimum = minimum), now, { it == overdue.target }, utc))
                }
            }
        }
    }

    @Test
    fun noLockOnceTheDayIsOver() {
        val lateDue = settings(due = PlanTomorrow.MAX_DUE_MINUTE)
        assertNotNull(PlanTomorrow.overdue(lateDue, thursday.atTime(21, 59), nothingPlanned, utc))
        assertNull(PlanTomorrow.overdue(lateDue, thursday.atTime(22, 0), nothingPlanned, utc))
    }

    @Test
    fun remindersBeforeAtAndAfterTheDeadline() {
        val lock = settings()
        fun next(s: PlanTomorrowSettings, at: LocalDateTime) = PlanTomorrow.nextReminder(s, at, nothingPlanned)
        assertEquals(wednesday.atTime(21, 0), next(lock, wednesday.atTime(12, 0)))
        assertEquals(wednesday.atTime(21, 30), next(lock, wednesday.atTime(21, 0)))
        assertEquals(thursday.atTime(21, 0), next(lock, wednesday.atTime(21, 30)))
        val remind = settings(ifMissed = PlanMissedAction.Remind)
        assertEquals(wednesday.atTime(21, 45), next(remind, wednesday.atTime(21, 30)))
        assertEquals(wednesday.atTime(23, 45), next(remind, wednesday.atTime(23, 31)))
        assertEquals(thursday.atTime(21, 0), next(remind, wednesday.atTime(23, 45)))
    }

    @Test
    fun noReminderForADayAlreadyPlanned() {
        assertEquals(thursday.atTime(21, 0), PlanTomorrow.nextReminder(settings(), wednesday.atTime(12, 0)) { it == thursday })
    }

    @Test
    fun tappingFillsAndClearsHalfHours() {
        val one = PlanTomorrow.toggle(emptyMap(), 18, "Gym")
        assertEquals(mapOf(18 to "Gym"), one)
        assertEquals(mapOf(18 to "Meals"), PlanTomorrow.toggle(one, 18, "Meals"))
        assertEquals(emptyMap<Int, String>(), PlanTomorrow.toggle(one, 18, "Gym"))
        assertEquals(emptyMap<Int, String>(), PlanTomorrow.toggle(one, 18, null))
        assertEquals(one, PlanTomorrow.toggle(one, 3, "Gym")) // not on the grid
    }

    @Test
    fun plansAndActivitiesSurviveStorage() {
        val plan = mapOf(14 to "Edit reel & post = done", 15 to "Crème brûlée", 43 to "Rest")
        assertEquals(plan, PlanTomorrow.decodePlan(PlanTomorrow.encodePlan(plan)))
        assertEquals(emptyMap<Int, String>(), PlanTomorrow.decodePlan(null))
        assertEquals(mapOf(20 to "Gym"), PlanTomorrow.decodePlan("99=Gym&x&20=Gym&21="))
        val names = listOf("A&B", "C=D", "Gym")
        assertEquals(names, PlanTomorrow.decodeList(PlanTomorrow.encodeList(names)))
    }

    @Test
    fun hoursReadNaturally() {
        assertEquals("1 hour", PlanTomorrow.hoursLabel(2))
        assertEquals("6 hours", PlanTomorrow.hoursLabel(12))
        assertEquals("0.5 hours", PlanTomorrow.hoursLabel(1))
    }

    @Test
    fun savedSettingsAreKeptInRange() {
        val odd = PlanTomorrow.normalize(PlanTomorrowSettings(dueMinute = 5, minimumHalfHours = 90))
        assertEquals(PlanTomorrow.MIN_DUE_MINUTE, odd.dueMinute)
        assertEquals(PlanTomorrow.MAX_HALF_HOURS, odd.minimumHalfHours)
    }

    @Test
    fun phoneMessagesClockAndMapsAreAllowedWithoutAnyLookup() {
        listOf(
            "com.google.android.dialer", "com.android.phone", "com.android.server.telecom",
            "com.google.android.apps.messaging", "com.google.android.deskclock", "com.google.android.apps.maps",
            "com.android.systemui", "com.android.settings", "com.google.android.permissioncontroller"
        ).forEach { assertTrue(it, it in PlanLockAllowedApps.ALWAYS) }
        listOf("com.instagram.android", "com.android.chrome").forEach { assertFalse(it, it in PlanLockAllowedApps.ALWAYS) }
    }

    @Test
    fun todayCanBePlannedJustAfterMidnight() {
        val now = wednesday.atTime(0, 3)
        assertEquals(wednesday, PlanTomorrow.planningDay(null, now, wantsToday = true))
        assertEquals(thursday, PlanTomorrow.planningDay(null, now))
        assertEquals(PlanTomorrow.SLOTS.toList(), PlanTomorrow.openSlots(wednesday, now))
        assertEquals(1, PlanTomorrow.halfHoursToSave(settings(), wednesday, null, now))
        assertEquals(12, PlanTomorrow.halfHoursToSave(settings(), thursday, null, now))
    }

    @Test
    fun onlyTheRestOfTodayCanBeFilled() {
        assertEquals(29, PlanTomorrow.openSlots(wednesday, wednesday.atTime(14, 59)).first())
        assertEquals(30, PlanTomorrow.openSlots(wednesday, wednesday.atTime(15, 0)).first())
        // nothing is left after 10 PM, so the planner goes to tomorrow
        assertFalse(PlanTomorrow.canPlanToday(null, wednesday.atTime(22, 0)))
        assertEquals(thursday, PlanTomorrow.planningDay(null, wednesday.atTime(22, 0), wantsToday = true))
        val copied = PlanTomorrow.copyOnto(mapOf(14 to "Meals", 40 to "Rest"), mapOf(14 to "Gym", 30 to "Gym"), (30 until 44).toList())
        assertEquals(mapOf(14 to "Meals", 30 to "Gym"), copied)
    }

    @Test
    fun planningTodayDoesNotCountAsPlanningTomorrow() {
        val onlyToday = { date: LocalDate -> date == wednesday }
        val overdue = PlanTomorrow.overdue(settings(), wednesday.atTime(21, 30), onlyToday, utc)
        assertEquals(thursday, overdue?.target)
        assertEquals(wednesday.atTime(21, 0), PlanTomorrow.nextReminder(settings(), wednesday.atTime(12, 0), onlyToday))
        // and a missed plan can't be dodged by choosing the other day
        assertEquals(thursday, PlanTomorrow.planningDay(overdue, wednesday.atTime(21, 30), wantsToday = true))
    }

    @Test
    fun aMissedPlanForTodayKeepsItsMinimum() {
        val now = thursday.atTime(8, 0)
        val overdue = PlanTomorrow.overdue(settings(), now, nothingPlanned, utc)
        assertFalse(PlanTomorrow.canPlanToday(overdue, now))
        assertEquals(12, PlanTomorrow.halfHoursToSave(settings(), thursday, overdue, now))
    }
}
