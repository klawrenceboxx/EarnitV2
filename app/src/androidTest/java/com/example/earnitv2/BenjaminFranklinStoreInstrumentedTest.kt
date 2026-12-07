package com.kaleel.earnitv2

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.YearMonth
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BenjaminFranklinStoreInstrumentedTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    @After
    fun clearState() {
        context.getSharedPreferences("benjamin_franklin_mode", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun monthlyAndWeeklyGoals_arePeriodSpecificAndCanBeCleared() {
        val august = YearMonth.of(2026, 8)
        val september = YearMonth.of(2026, 9)
        val augustWeek = LocalDate.of(2026, 8, 25)
        val septemberWeek = LocalDate.of(2026, 9, 8)

        BenjaminFranklinStore.saveMonthlyGoal(context, august, "  Launch EarnIt MVP  ")
        BenjaminFranklinStore.saveMonthlyGoal(context, september, "Prepare beta")
        BenjaminFranklinStore.saveWeeklyGoal(context, augustWeek, "Finish onboarding")
        BenjaminFranklinStore.saveWeeklyGoal(context, septemberWeek, "Invite testers")

        assertEquals("Launch EarnIt MVP", BenjaminFranklinStore.getMonthlyGoal(context, august)?.goal)
        assertEquals("Prepare beta", BenjaminFranklinStore.getMonthlyGoal(context, september)?.goal)
        assertEquals("Finish onboarding", BenjaminFranklinStore.getWeeklyGoal(context, augustWeek)?.goal)
        assertEquals("Invite testers", BenjaminFranklinStore.getWeeklyGoal(context, septemberWeek)?.goal)

        BenjaminFranklinStore.clearMonthlyGoal(context, august)
        BenjaminFranklinStore.clearWeeklyGoal(context, augustWeek)

        assertNull(BenjaminFranklinStore.getMonthlyGoal(context, august))
        assertNull(BenjaminFranklinStore.getWeeklyGoal(context, augustWeek))
        assertEquals("Prepare beta", BenjaminFranklinStore.getMonthlyGoal(context, september)?.goal)
        assertEquals("Invite testers", BenjaminFranklinStore.getWeeklyGoal(context, septemberWeek)?.goal)
    }

    @Test
    fun goalWrites_doNotChangeExistingDailyCommitments() {
        BenjaminFranklinStore.saveToday(context, "Finish landing page hero", 60, "Launch")
        val before = BenjaminFranklinStore.today(context)

        BenjaminFranklinStore.saveMonthlyGoal(context, YearMonth.now(), "Launch EarnIt MVP")
        BenjaminFranklinStore.saveWeeklyGoal(context, LocalDate.now(), "Finish landing page")

        assertEquals(before, BenjaminFranklinStore.today(context))
    }

    @Test
    fun timeBlocks_areDateSpecificEditableAndChronological() {
        val today = LocalDate.of(2026, 8, 25)
        val tomorrow = today.plusDays(1)
        val later = plannedBlock("later", today, "Cold Calls", 13 * 60, 13 * 60 + 30)
        val earlier = plannedBlock("earlier", today, "Deep Work", 9 * 60, 11 * 60)

        assertEquals(true, BenjaminFranklinStore.saveTimeBlock(context, later))
        assertEquals(true, BenjaminFranklinStore.saveTimeBlock(context, earlier))
        assertEquals(listOf("earlier", "later"), BenjaminFranklinStore.getTimeBlocks(context, today).map { it.id })
        assertEquals(emptyList<PlannedTimeBlock>(), BenjaminFranklinStore.getTimeBlocks(context, tomorrow))

        BenjaminFranklinStore.saveTimeBlock(context, later.copy(startMinute = 8 * 60, endMinute = 8 * 60 + 30))
        assertEquals(listOf("later", "earlier"), BenjaminFranklinStore.getTimeBlocks(context, today).map { it.id })

        BenjaminFranklinStore.deleteTimeBlock(context, today, "later")
        assertEquals(listOf("earlier"), BenjaminFranklinStore.getTimeBlocks(context, today).map { it.id })
    }

    @Test
    fun reusableTemplates_persistEditAndDelete() {
        val template = BlockTemplate("deep-work", "Deep Work", 60, true, 1L)

        assertEquals(true, BenjaminFranklinStore.saveBlockTemplate(context, template))
        assertEquals(template, BenjaminFranklinStore.getBlockTemplates(context).single())

        BenjaminFranklinStore.saveBlockTemplate(context, template.copy(defaultDurationMinutes = 90))
        assertEquals(90, BenjaminFranklinStore.getBlockTemplates(context).single().defaultDurationMinutes)

        BenjaminFranklinStore.deleteBlockTemplate(context, template.id)
        assertEquals(emptyList<BlockTemplate>(), BenjaminFranklinStore.getBlockTemplates(context))
    }

    @Test
    fun executionLifecyclePersistsAcrossStoreReads() {
        val date = LocalDate.now()
        val startMillis = System.currentTimeMillis()
        val block = plannedBlock("lifecycle", date, "Deep Work", 0, 1_440)
            .copy(accountabilityEnabled = true)
        BenjaminFranklinStore.saveTimeBlock(context, block)

        val active = BenjaminFranklinStore.markTimeBlockStarted(context, date, block.id, startMillis)!!
        assertEquals(TimeBlockStatus.Active, active.status)
        assertEquals(startMillis, BenjaminFranklinStore.getTimeBlocks(context, date).single().actualStartAtMillis)

        val completedAt = startMillis + 30 * 60_000L
        BenjaminFranklinStore.markTimeBlockCompleted(context, date, block.id, completedAt)
        val completed = BenjaminFranklinStore.getTimeBlocks(context, date).single()
        assertEquals(TimeBlockStatus.Completed, completed.status)
        assertEquals(completedAt, completed.actualEndAtMillis)
    }

    private fun plannedBlock(
        id: String,
        date: LocalDate,
        title: String,
        start: Int,
        end: Int
    ) = PlannedTimeBlock(
        id = id,
        date = date,
        title = title,
        startMinute = start,
        endMinute = end,
        createdAtMillis = 1L
    )
}
