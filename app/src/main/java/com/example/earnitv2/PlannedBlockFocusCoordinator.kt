package com.kaleel.earnitv2

import android.content.Context
import android.os.SystemClock
import java.time.LocalDate

enum class PlannedBlockProtectionState {
    NotRequested,
    StartedOwnedSession,
    ReusedExistingSession,
    PremiumUnavailable
}

data class PlannedBlockStartResult(
    val block: PlannedTimeBlock,
    val protectionState: PlannedBlockProtectionState
)

object PlannedBlockFocusCoordinator {
    @Synchronized
    fun start(
        context: Context,
        date: LocalDate,
        blockId: String,
        startedAtMillis: Long = System.currentTimeMillis()
    ): PlannedBlockStartResult? {
        val planned = BenjaminFranklinStore.getTimeBlocks(context, date)
            .firstOrNull { it.id == blockId }
            ?: return null
        val candidate = transitionTimeBlockToActive(planned, startedAtMillis) ?: return null

        var deepWorkSession: DeepWorkSession? = null
        var protectionState = PlannedBlockProtectionState.NotRequested
        if (planned.focusProtectionEnabled) {
            if (PremiumSessionPolicy.canStartDeepWork(FeatureAccessPolicy.current(context))) {
                val existing = DeepWorkStore.load(context)
                if (existing.phase == DeepWorkPhase.Inactive) {
                    deepWorkSession = DeepWorkStore.activate(
                        context,
                        DeepWorkStore.begin(context, goal = null, plannedBlockId = planned.id)
                    )
                    protectionState = PlannedBlockProtectionState.StartedOwnedSession
                } else {
                    deepWorkSession = if (existing.phase == DeepWorkPhase.Preparing) {
                        DeepWorkStore.activate(context, existing)
                    } else {
                        existing
                    }
                    protectionState = PlannedBlockProtectionState.ReusedExistingSession
                }
            } else {
                protectionState = PlannedBlockProtectionState.PremiumUnavailable
            }
        }

        val active = candidate.copy(
            linkedDeepWorkSessionId = deepWorkSession?.sessionId,
            ownsDeepWorkSession = deepWorkSession?.plannedBlockId == planned.id
        )
        if (!BenjaminFranklinStore.saveTimeBlock(context, active)) {
            if (active.ownsDeepWorkSession && deepWorkSession != null) {
                DeepWorkStore.finish(context, deepWorkSession, elapsedSeconds(deepWorkSession))
            }
            return null
        }
        BenjaminFranklinNotificationScheduler.cancelTimeBlock(context, planned)
        BenjaminFranklinNotificationScheduler.scheduleTimeBlockEnd(context, active)
        return PlannedBlockStartResult(active, protectionState)
    }

    @Synchronized
    fun finishBlock(
        context: Context,
        date: LocalDate,
        blockId: String,
        completedAtMillis: Long = System.currentTimeMillis()
    ): PlannedTimeBlock? {
        val active = BenjaminFranklinStore.getTimeBlocks(context, date)
            .firstOrNull { it.id == blockId && it.status == TimeBlockStatus.Active }
            ?: return null
        val deepWork = DeepWorkStore.load(context)
        if (
            active.ownsDeepWorkSession &&
            active.linkedDeepWorkSessionId != null &&
            deepWork.sessionId == active.linkedDeepWorkSessionId
        ) {
            DeepWorkStore.finish(context, deepWork, elapsedSeconds(deepWork))
        }
        val completed = BenjaminFranklinStore.markTimeBlockCompleted(
            context,
            date,
            blockId,
            completedAtMillis
        ) ?: return null
        BenjaminFranklinNotificationScheduler.cancelTimeBlockEnd(context, completed)
        return completed
    }

    @Synchronized
    fun finishDeepWorkSession(
        context: Context,
        session: DeepWorkSession,
        elapsedSeconds: Long,
        completedAtMillis: Long = System.currentTimeMillis()
    ): Long {
        val creditedSeconds = DeepWorkStore.finish(context, session, elapsedSeconds)
        session.plannedBlockId
            ?.let { BenjaminFranklinStore.findTimeBlock(context, it) }
            ?.takeIf { it.status == TimeBlockStatus.Active }
            ?.let { block ->
                BenjaminFranklinStore.markTimeBlockCompleted(
                    context,
                    block.date,
                    block.id,
                    completedAtMillis
                )
                BenjaminFranklinNotificationScheduler.cancelTimeBlockEnd(context, block)
            }
        return creditedSeconds
    }

    private fun elapsedSeconds(session: DeepWorkSession): Long = session.elapsedSeconds(
        SystemClock.elapsedRealtime(),
        System.currentTimeMillis()
    )
}
