package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailyTodosTest {
    private val today = LocalDate.of(2026, 12, 23)
    private fun list(vararg texts: String) =
        texts.foldIndexed(DailyTodoList(today)) { index, list, text -> DailyTodos.add(list, "$index", text) }

    @Test
    fun anEmptyListIsNeverFinished() {
        assertFalse(list().finished)
        assertFalse(DailyTodos.remove(list("Invoice"), "0").finished)
    }

    @Test
    fun finishesOnlyWhenEveryTodoIsChecked() {
        val one = DailyTodos.setDone(list("Invoice", "Dentist"), "0", true)
        assertFalse(one.finished)
        assertTrue(DailyTodos.setDone(one, "1", true).finished)
    }

    @Test
    fun addingOrUncheckingLaterTheSameDayDoesNotRelock() {
        val finished = DailyTodos.setDone(list("Invoice"), "0", true)
        assertTrue(DailyTodos.add(finished, "9", "Dentist").finished)
        assertTrue(DailyTodos.setDone(finished, "0", false).finished)
    }

    @Test
    fun takesThreeADayAndIgnoresBlanks() {
        assertEquals(3, list("a", "b", "c", "d").items.size)
        assertEquals(0, list("  ", "\n").items.size)
        assertEquals("a b", list(" a\u001F\u001Eb ").items.single().text)
    }

    @Test
    fun aNewDayKeepsUnfinishedTodosAndLocksAgain() {
        val finished = DailyTodos.setDone(list("Invoice", "Dentist"), "0", true).copy(finished = true)
        val next = DailyTodos.on(today.plusDays(1), finished)
        assertEquals(listOf("Dentist"), next.items.map { it.text })
        assertFalse(next.finished)
        assertEquals(finished, DailyTodos.on(today, finished))
    }

    @Test
    fun survivesSaving() {
        val list = DailyTodos.setDone(list("Invoice", "Dentist"), "1", true)
        assertEquals(list, DailyTodos.decode(DailyTodos.encode(list)))
        assertEquals(DailyTodoList(today), DailyTodos.decode(DailyTodos.encode(DailyTodoList(today))))
        assertEquals(null, DailyTodos.decode("junk"))
    }

    @Test
    fun aRuleNeedsAppTimeNextToTodos() {
        val todos = TodoRequirement.create()
        val app = EarnItRuleStore.RuleRequirement(EarnItRuleStore.RuleApp("com.duolingo", "Duolingo"), 600L)
        assertFalse(listOf(todos).includesAppTime())
        assertTrue(listOf(app, todos).includesAppTime())
    }

    @Test
    fun progressTextNeverShowsMinutes() {
        fun state(progress: Long) = CompleteRequirementUiState(TodoRequirement.ID, TodoRequirement.NAME, progress, 60L)
        assertEquals("Not all checked off yet", state(0L).progressLabel)
        assertEquals("All checked off", state(60L).progressLabel)
        assertEquals("Up to 3 a day, all checked off", requirementDurationLabel(TodoRequirement.create()))
    }
}
