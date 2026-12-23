package com.kaleel.earnitv2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import java.time.LocalDate

/** Amber is only ever used for half hours an app took over. */
private val PHONE_FILL = Color(0xFF33260F)
private val PHONE_TEXT = Color(0xFFFFD9A0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanDayScreen(
    date: LocalDate,
    today: LocalDate,
    review: PlanReview,
    activities: List<String>,
    onShow: (LocalDate) -> Unit,
    onMark: (Int, String?) -> Unit,
    onRestWentToPlan: (PlanReview) -> Unit,
    /** The day the planner would open on from an empty today. */
    planningDay: LocalDate,
    onOpenPlanner: () -> Unit,
    onClose: () -> Unit
) {
    /** Null means Clear. */
    var picked by rememberSaveable { mutableStateOf(activities.firstOrNull()) }
    val listState = rememberLazyListState()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hasPlan = review.slots.any { it.planned != null }
    LaunchedEffect(date) {
        // Start a little above the half hour that is running now.
        val current = review.slots.indexOfFirst { !it.past }
        if (date == today && current > 2) listState.scrollToItem(current - 2)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowTopBar(leftLabel = "Close", onLeft = onClose)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (date == today) "Today" else planDayName(date),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (date > today.minusDays(PlanReviews.DAYS_BACK)) {
                        TextButton(onClick = { onShow(date.minusDays(1)) }) { Text("Day before") }
                    }
                    if (date < today) TextButton(onClick = { onShow(date.plusDays(1)) }) { Text("Next day") }
                }
                if (review.plannedSoFar > 0) {
                    Text(
                        review.summary,
                        style = MaterialTheme.typography.bodyLarge,
                        color = muted
                    )
                }
                if (hasPlan) Row {
                    Box(Modifier.width(TIME_WIDTH))
                    Text("Plan", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("What happened", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 8.dp))
                }
            }
            if (!hasPlan) {
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    Text(
                        "${if (date == today) "Today" else planDayName(date)} has no plan.",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (date == today) PrimaryPillButton(text = if (planningDay == today) "Plan today" else "Plan ${planDayName(planningDay)}", onClick = onOpenPlanner)
                }
                return@Column
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(horizontal = 20.dp)) {
                itemsIndexed(review.slots, key = { _, slot -> slot.slot }) { index, slot ->
                    ReviewRow(review.slots.getOrNull(index - 1), slot, activities) { onMark(slot.slot, picked) }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    review.insight?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        "Went differently? Pick one, then tap the half hours it took",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 96.dp).verticalScroll(rememberScrollState())
                    ) {
                        (activities + PlanReviews.SOMETHING_ELSE).forEach { activity ->
                            val (fill, text) = happenedColors(activities, activity, fromPhone = false)
                            ActivityChip(activity, fill, text, selected = picked == activity, modifier = Modifier.clickable { picked = activity })
                        }
                        ActivityChip("Clear", Color.Transparent, muted, selected = picked == null, modifier = Modifier.clickable { picked = null })
                    }
                    if (review.unmarked.isNotEmpty()) {
                        PrimaryPillButton(text = "The rest went to plan", onClick = { onRestWentToPlan(review) })
                    }
                }
            }
        }
    }
}

private val TIME_WIDTH = 68.dp

@Composable
private fun happenedColors(activities: List<String>, activity: String, fromPhone: Boolean): Pair<Color, Color> = when {
    fromPhone -> PHONE_FILL to PHONE_TEXT
    activity == PlanReviews.SOMETHING_ELSE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurface
    else -> activityColors(activities, activity)
}

@Composable
private fun ReviewRow(before: PlanReviewSlot?, slot: PlanReviewSlot, activities: List<String>, onTap: () -> Unit) {
    val time = planningTimeLabel(slot.slot * PlanTomorrow.HALF_HOUR)
    val happened = slot.happened
    Row(modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Text(
            time,
            style = MaterialTheme.typography.bodySmall,
            color = if (slot.slot % 2 == 0) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(TIME_WIDTH).padding(top = 4.dp)
        )
        ReviewCell(
            label = slot.planned,
            showLabel = before?.planned != slot.planned,
            colors = slot.planned?.let { activityColors(activities, it) },
            outlined = false,
            modifier = Modifier.weight(1f)
        )
        ReviewCell(
            label = happened,
            showLabel = before?.happened != happened,
            colors = happened?.let { happenedColors(activities, it, slot.fromPhone) },
            outlined = slot.past,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
                .then(
                    if (slot.past) Modifier.clickable(onClick = onTap).semantics {
                        contentDescription = "$time, " + when {
                            happened == null -> "not marked yet"
                            slot.fromPhone -> "$happened, from your phone"
                            else -> happened
                        }
                    } else Modifier
                )
        )
    }
}

@Composable
private fun ReviewCell(label: String?, showLabel: Boolean, colors: Pair<Color, Color>?, outlined: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    val look = when {
        colors != null -> Modifier.background(colors.first)
        outlined -> Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), shape)
        else -> Modifier
    }
    Box(
        modifier = modifier.fillMaxHeight().padding(bottom = 2.dp).clip(shape).then(look).padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (label != null && colors != null && showLabel) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = colors.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PlanDayScreenPreview() {
    val day = LocalDate.of(2026, 12, 23)
    val plan = (14..17).associateWith { "Meals" } + (18..25).associateWith { "Deep work" }
    EarnitV2Theme(darkTheme = true, dynamicColor = false) {
        PlanDayScreen(
            date = day,
            today = day,
            review = PlanReviews.build(day, day.atTime(12, 10), plan, (14..19).associateWith { plan.getValue(it) }, mapOf(21 to "Instagram")),
            activities = PlanTomorrow.DEFAULT_ACTIVITIES,
            onShow = {}, onMark = { _, _ -> }, onRestWentToPlan = {}, planningDay = day, onOpenPlanner = {}, onClose = {}
        )
    }
}
