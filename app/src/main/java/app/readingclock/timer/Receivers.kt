package app.readingclock.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.readingclock.ReadingClockApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Runs [block] off the main thread and keeps the receiver alive until it finishes. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** Taps from the widget and notification, and the clock's own alarms. */
class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ReadingClockApp
        val repo = app.timerRepository
        runAsync {
            when (intent.action) {
                TimerActions.TOGGLE -> repo.toggle()
                TimerActions.PAUSE -> repo.pause()
                TimerActions.STEP_FORWARD -> repo.step(forward = true)
                TimerActions.STEP_BACK -> repo.step(forward = false)
                // RING_TICK, GOAL_REACHED and NOTIFICATION_DISMISSED change nothing in the
                // database: they only redraw, and re-post the notification if still running.
            }
            app.timerEffects.refresh()
        }
    }
}

/**
 * After a reboot, an app update or a clock change, rebuilds the widget, notification and alarms
 * from the database (docs/battery_optimization_guide.md section 3). Cheap when nothing is running.
 */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ReadingClockApp
        runAsync { app.timerEffects.refresh() }
    }
}
