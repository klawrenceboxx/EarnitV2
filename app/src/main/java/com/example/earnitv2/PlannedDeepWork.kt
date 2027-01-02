package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime

/** When a day plan says Deep Work starts and ends. No Android in here, so it can be tested directly. */
object PlannedDeepWork {
    /** [end] is the first slot after it. */
    data class Block(val start: Int, val end: Int)

    fun isDeepWork(activity: String): Boolean = activity.contains("deep work", ignoreCase = true)

    /** Deep Work half hours that follow each other are one block, whatever each is called, so only the first asks. */
    fun blocks(plan: DayPlan): List<Block> =
        plan.filterValues(::isDeepWork).keys.sorted().fold(emptyList()) { done, slot ->
            val last = done.lastOrNull()
            if (last?.end == slot) done.dropLast(1) + last.copy(end = slot + 1) else done + Block(slot, slot + 1)
        }

    /** The next time a planned block begins, today or tomorrow. */
    fun nextStart(now: LocalDateTime, planFor: (LocalDate) -> DayPlan): LocalDateTime? =
        (0L..1L).asSequence()
            .map { now.toLocalDate().plusDays(it) }
            .flatMap { day -> blocks(planFor(day)).map { day.atSlot(it.start) } }
            .firstOrNull { it.isAfter(now) }

    /** When the block running at [now] ends, or null outside one. */
    fun currentEnd(now: LocalDateTime, plan: DayPlan): LocalDateTime? {
        val today = now.toLocalDate()
        return blocks(plan).firstOrNull { !now.isBefore(today.atSlot(it.start)) && now.isBefore(today.atSlot(it.end)) }
            ?.let { today.atSlot(it.end) }
    }

    private fun LocalDate.atSlot(slot: Int): LocalDateTime = atStartOfDay().plusMinutes(slot * PlanTomorrow.HALF_HOUR.toLong())
}
