package com.kaleel.earnitv2

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** App-facing entry points for cloud sync. Sync is opt-in: nothing runs until the user signs in. */
internal object CloudSync {
    private const val STALE_AFTER_MILLIS = 15 * 60_000L

    fun backend(): CloudSyncBackend = SupabaseCloudSyncBackend()

    fun engine(context: Context): CloudSyncEngine {
        val appContext = context.applicationContext
        return CloudSyncEngine(
            context = appContext,
            backend = backend(),
            strictModeProtecting = { strictModeProtecting(appContext) },
            strictModeSignal = { runCatching { readStrictModeProtecting(appContext) }.getOrNull() }
        )
    }

    /** Minimum gap between syncs started by everyday activity (opening apps). */
    private const val NUDGE_INTERVAL_MILLIS = 60_000L
    @Volatile private var lastNudgeAtMillis = 0L
    @Volatile private var trailingQueuedForNudgeAtMillis = -1L

    /**
     * Called on every app switch. Keeps earned time close to live across devices without a
     * server push channel: at most one sync a minute, and only while signed in.
     */
    fun nudge(context: Context) {
        val now = System.currentTimeMillis()
        val sinceLast = now - lastNudgeAtMillis
        if (sinceLast < NUDGE_INTERVAL_MILLIS) {
            // Still send what happened in this minute (for example the last minutes of a
            // Complete-to-Unlock requirement) once the minute is up, instead of waiting for the
            // next app switch or the 15-minute background sync. Queued once per minute.
            if (trailingQueuedForNudgeAtMillis == lastNudgeAtMillis) return
            trailingQueuedForNudgeAtMillis = lastNudgeAtMillis
            if (CloudSyncStore(context.applicationContext).session() == null) return
            CloudSyncWorker.syncLater(context, NUDGE_INTERVAL_MILLIS - sinceLast)
            return
        }
        lastNudgeAtMillis = now
        if (CloudSyncStore(context.applicationContext).session() == null) return
        CloudSyncWorker.syncSoon(context, replaceRunning = false)
    }

    /** Today's commitment was written or answered here: send it now, so other devices stop asking. */
    fun commitmentChanged(context: Context) {
        runCatching {
            if (CloudSyncStore(context.applicationContext).session() == null) return
            CloudSyncWorker.syncSoon(context, replaceRunning = false)
        }
    }

    /** Minimum gap between syncs started by a block screen that is waiting on another device. */
    private const val WAITING_SCREEN_INTERVAL_MILLIS = 10_000L
    @Volatile private var lastWaitingScreenSyncAtMillis = 0L

    /**
     * Runs one sync on the calling (background) thread for a screen that is waiting on progress
     * from another device. Returns true when it ran and succeeded, so the caller can re-check.
     */
    fun syncForWaitingScreen(context: Context): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastWaitingScreenSyncAtMillis < WAITING_SCREEN_INTERVAL_MILLIS) return false
        lastWaitingScreenSyncAtMillis = now
        if (!isSignedIn(context)) return false
        return runCatching { engine(context).sync().outcome == CloudSyncOutcome.Synced }.getOrDefault(false)
    }

    fun isSignedIn(context: Context): Boolean = CloudSyncStore(context.applicationContext).session() != null

    /** Queues a sync when signed in and the last successful one is older than 15 minutes. */
    fun syncIfStale(context: Context) {
        val store = CloudSyncStore(context.applicationContext)
        if (store.session() == null) return
        if (System.currentTimeMillis() - store.lastSyncAtMillis() < STALE_AFTER_MILLIS) return
        CloudSyncWorker.syncSoon(context)
    }

    /**
     * Whether Strict Mode currently forbids weakening Rules. If the state cannot be read, assume
     * it does: holding a remote change back is always the safe direction.
     */
    internal fun strictModeProtecting(context: Context): Boolean = runCatching {
        readStrictModeProtecting(context)
    }.getOrDefault(true)

    private fun readStrictModeProtecting(context: Context): Boolean {
        // The PIN store must be passed: without it a PIN-protected setup looks incomplete and
        // reading it would save it as Invalid.
        val global = GlobalStrictModeStore(
            persistence = SharedPreferencesStrictModeFoundationPersistence(context),
            pinStore = SharedPreferencesStrictModePinStore(context)
        ).run {
            globalConfiguration()
            completePinDeactivationIfReady() // a served PIN wait ends without EarnIt being opened
            globalConfiguration()?.protectsLessRestrictiveChanges() == true
        }
        val legacy = StrictModeStore(SharedPreferencesStrictModePersistence(context))
            .state()
            .lifecycleState
            .isStrictModeProtecting()
        return global || legacy
    }
}

class CloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        when (CloudSync.engine(applicationContext).sync().outcome) {
            CloudSyncOutcome.Offline -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        private const val PERIODIC_WORK = "cloud_sync_periodic"
        private const val ONE_TIME_WORK = "cloud_sync_now"
        private const val TRAILING_WORK = "cloud_sync_trailing"

        private fun networkConstraints() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        /** Keeps a background sync running every 15 minutes (WorkManager's minimum) while signed in. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(networkConstraints())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun syncSoon(context: Context, replaceRunning: Boolean = true) {
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(networkConstraints())
                .build()
            val policy = if (replaceRunning) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(ONE_TIME_WORK, policy, request)
        }

        /** Queues one sync after [delayMillis]; a sync already waiting is kept, not pushed back. */
        fun syncLater(context: Context, delayMillis: Long) {
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(networkConstraints())
                .setInitialDelay(delayMillis.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(TRAILING_WORK, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            workManager.cancelUniqueWork(PERIODIC_WORK)
            workManager.cancelUniqueWork(ONE_TIME_WORK)
            workManager.cancelUniqueWork(TRAILING_WORK)
        }
    }
}
