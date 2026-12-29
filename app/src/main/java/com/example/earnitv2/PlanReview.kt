package com.kaleel.earnitv2

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** One half hour: what was planned beside what happened. */
data class PlanReviewSlot(
    val slot: Int,
    val planned: String?,
    val happened: String?,
    /** [happened] is an app that took over the half hour, not something the person marked. */
    val fromPhone: Boolean,
    val past: Boolean
)

data class PlanReview(val slots: List<PlanReviewSlot>) {
    private val pastPlanned = slots.filter { it.past && it.planned != null }
    val plannedSoFar: Int = pastPlanned.size
    val wentToPlan: Int = pastPlanned.count { it.happened == it.planned }
    /** Planned half hours that are over and that nothing is known about yet. */
    val unmarked: List<PlanReviewSlot> = pastPlanned.filter { it.happened == null }

    /** Half hours nobody has marked yet are never counted against the plan. */
    val summary: String = (plannedSoFar - unmarked.size).let { known ->
        val result = "$wentToPlan of $known half hours went to plan"
        when {
            known == 0 -> "${unmarked.size} half hours to mark"
            unmarked.isEmpty() -> result
            else -> "$result, ${unmarked.size} to mark"
        }
    }

    /** The app that took the most planned time, as one sentence. */
    val insight: String? = pastPlanned.filter { it.fromPhone && it.happened != it.planned }
        .groupBy { it.happened to it.planned }
        .maxByOrNull { it.value.size }
        ?.let { (names, slots) -> "${names.first} took ${PlanTomorrow.hoursLabel(slots.size)} you planned for ${names.second}." }
}

/** Compares a plan with the day. No Android in here, so it can be tested directly. */
object PlanReviews {
    /** An app has to fill this much of a half hour before it counts as what happened. */
    const val PHONE_MINUTES = 10
    const val SOMETHING_ELSE = "Something else"
    const val DAYS_BACK = 6L

    fun build(date: LocalDate, now: LocalDateTime, plan: DayPlan, marked: DayPlan, phone: DayPlan): PlanReview =
        PlanReview(PlanTomorrow.SLOTS.map { slot ->
            val past = !slotStart(date, slot + 1).isAfter(now)
            val happened = if (past) marked[slot] ?: phone[slot] else null
            PlanReviewSlot(slot, plan[slot], happened, fromPhone = happened != null && marked[slot] == null, past = past)
        })

    /** The distracting app that filled each half hour, if one did. [appNames] lists the apps to look for. */
    fun phoneTime(
        date: LocalDate,
        slices: List<UsageSlice>,
        appNames: Map<String, String>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DayPlan = PlanTomorrow.SLOTS.mapNotNull { slot ->
        val start = slotStart(date, slot).atZone(zoneId).toInstant().toEpochMilli()
        val end = slotStart(date, slot + 1).atZone(zoneId).toInstant().toEpochMilli()
        val top = slices.filter { it.packageName in appNames }
            .groupBy { it.packageName }
            .mapValues { (_, used) -> used.sumOf { (minOf(end, it.endMillis) - maxOf(start, it.startMillis)).coerceAtLeast(0L) } }
            .maxByOrNull { it.value }
            ?.takeIf { it.value >= PHONE_MINUTES * 60_000L }
        top?.let { slot to appNames.getValue(it.key) }
    }.toMap()

    /** Marks everything that is over and still unknown as done the way it was planned. */
    fun restWentToPlan(review: PlanReview, marked: DayPlan): DayPlan =
        marked + review.unmarked.associate { it.slot to it.planned!! }

    private fun slotStart(date: LocalDate, slot: Int): LocalDateTime =
        date.atStartOfDay().plusMinutes(slot.toLong() * PlanTomorrow.HALF_HOUR)
}
