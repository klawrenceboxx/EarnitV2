package com.kaleel.earnitv2

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kaleel.earnitv2.ui.theme.EarnitV2Theme
import kotlinx.coroutines.delay

/** The five minutes after a Deep Work goal is reached, then the question whether to go again. */
data class DeepWorkBreak(val endsElapsedRealtime: Long) {
    enum class Phase { Running, Over }

    /** Null once nobody has answered for a while, so EarnIt doesn't open on an old question. */
    fun phase(nowElapsed: Long): Phase? = when {
        nowElapsed < endsElapsedRealtime -> Phase.Running
        nowElapsed < endsElapsedRealtime + QUESTION_MILLIS -> Phase.Over
        else -> null
    }

    fun remainingSeconds(nowElapsed: Long): Long = ((endsElapsedRealtime - nowElapsed + 999) / 1_000L).coerceAtLeast(0L)

    companion object {
        const val LENGTH_MILLIS = 5 * 60_000L
        const val QUESTION_MILLIS = 10 * 60_000L
        const val NEXT_BLOCK_SECONDS = 1_800L
    }
}

/** A break follows a goal that was just reached: not "End Session", and not one noticed long after. */
internal fun deepWorkEarnsBreak(session: DeepWorkSession, nowElapsed: Long, nowWall: Long): Boolean {
    val goal = session.goalSeconds ?: return false
    if (session.phase != DeepWorkPhase.Active && session.phase != DeepWorkPhase.GoalComplete) return false
    // The alarm can be this late without the exact-alarm permission.
    return session.elapsedSeconds(nowElapsed, nowWall) - goal in 0L..LATE_END_SECONDS
}

private const val LATE_END_SECONDS = 15 * 60L

object DeepWorkBreaks {
    private const val PREFS = "deep_work"
    private const val KEY_ENDS = "break_ends_elapsed"
    private const val KEY_ASKED = "break_asked"
    private const val REQUEST_CODE = 7_302
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun current(context: Context): DeepWorkBreak? {
        val ends = prefs(context).getLong(KEY_ENDS, 0L)
        return DeepWorkBreak(ends).takeIf { ends > 0L && it.phase(SystemClock.elapsedRealtime()) != null }
    }

    @Synchronized
    fun start(context: Context) {
        val ends = SystemClock.elapsedRealtime() + DeepWorkBreak.LENGTH_MILLIS
        prefs(context).edit().putLong(KEY_ENDS, ends).putBoolean(KEY_ASKED, false).commit()
        schedule(context, ends)
        DeepWorkNotifications.showBreak(context)
        DeepWorkWidget.refresh(context)
    }

    /** Ends the break and takes its question away, whether it is running or over. */
    @Synchronized
    fun clear(context: Context) {
        unschedule(context)
        if (prefs(context).contains(KEY_ENDS)) prefs(context).edit().remove(KEY_ENDS).remove(KEY_ASKED).commit()
        DeepWorkNotifications.cancelQuestion(context)
        DeepWorkWidget.refresh(context)
    }

    /** The alarm and the timer in the app both end here; only the first one chimes. */
    @Synchronized
    fun onTimeUp(context: Context) {
        val current = current(context) ?: return
        if (current.phase(SystemClock.elapsedRealtime()) != DeepWorkBreak.Phase.Over) return
        if (prefs(context).getBoolean(KEY_ASKED, false)) return
        prefs(context).edit().putBoolean(KEY_ASKED, true).commit()
        unschedule(context)
        DeepWorkNotifications.showBreakOver(context)
        DeepWorkWidget.refresh(context)
    }

    private fun schedule(context: Context, endsElapsed: Long) {
        unschedule(context)
        val app = context.applicationContext
        // Without the exact-alarm permission the alarm can come minutes late. This is on time while the phone is awake.
        pending = Runnable { onTimeUp(app) }.also { handler.postDelayed(it, endsElapsed - SystemClock.elapsedRealtime() + 50) }
        val manager = app.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, endsElapsed, alarm(app))
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, endsElapsed, alarm(app))
        }
    }

    private fun unschedule(context: Context) {
        pending?.let(handler::removeCallbacks)
        pending = null
        context.getSystemService(AlarmManager::class.java).cancel(alarm(context))
    }

    private fun alarm(context: Context): PendingIntent =
        DeepWorkActionReceiver.pendingIntent(context, DeepWorkActionReceiver.ACTION_BREAK_OVER, REQUEST_CODE)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

@Composable
internal fun DeepWorkBreakScreen(current: DeepWorkBreak, onStartNext: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(current) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            if (current.phase(now) == null) onDone()
            delay(250)
        }
    }
    val running = current.phase(now) == DeepWorkBreak.Phase.Running
    Column(modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
        ) {
            if (running) {
                Text("Deep Work done", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
                Text(
                    formatDeepWorkDuration(current.remainingSeconds(now)),
                    style = MaterialTheme.typography.displayLarge,
                    fontWeight = FontWeight.Bold
                )
                Text("left of your break", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Break's over", style = MaterialTheme.typography.headlineMedium)
                Text("Start another 30 minutes?", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryPillButton(text = if (running) "Skip break, start 30 min" else "Start 30 min", onClick = onStartNext)
            SecondaryPillButton(text = "Done for now", onClick = onDone)
        }
    }
}

@Preview(showBackground = true, heightDp = 700)
@Composable
private fun DeepWorkBreakScreenPreview() {
    EarnitV2Theme(darkTheme = true, dynamicColor = false) {
        DeepWorkBreakScreen(DeepWorkBreak(SystemClock.elapsedRealtime() + 252_000L), onStartNext = {}, onDone = {})
    }
}
