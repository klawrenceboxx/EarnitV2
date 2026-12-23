package com.kaleel.earnitv2

internal fun planningTimeLabel(minuteOfDay: Int): String = ClockTime.label(minuteOfDay)

internal fun timeBlockStatusLabel(
    block: PlannedTimeBlock,
    status: TimeBlockStatus = resolvedTimeBlockStatus(block)
): String = when (status) {
    TimeBlockStatus.Planned -> block.snoozedUntilMillis?.let { snoozedUntil ->
        val localTime = java.time.Instant.ofEpochMilli(snoozedUntil)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalTime()
        "Snoozed until ${planningTimeLabel(localTime.hour * 60 + localTime.minute)}"
    } ?: "Planned"
    TimeBlockStatus.Active -> "In progress"
    TimeBlockStatus.Completed -> "Completed"
    TimeBlockStatus.Skipped -> "Skipped"
    TimeBlockStatus.Missed -> "Missed"
}
