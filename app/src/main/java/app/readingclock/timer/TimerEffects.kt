package app.readingclock.timer

import android.content.Context
import app.readingclock.domain.Accent

/** Redraws the home-screen widget. The widget code provides the real one. */
fun interface WidgetRefresher {
    suspend fun refresh(context: Context)

    companion object {
        val None = WidgetRefresher { }
    }
}

/**
 * Brings Do Not Disturb, the notification, the alarms and the widget in line with the database.
 * Call it after every change to the clock, the active book or the accent colour, and from the alarms and restore receivers.
 */
class TimerEffects(
    private val context: Context,
    private val repository: TimerRepository,
    private val notification: ReadingNotification,
    private val alarms: TimerAlarms,
    private val quiet: QuietWhileReading,
    private val accent: suspend () -> Accent,
    private val widget: () -> WidgetRefresher,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun refresh() {
        // First: whatever goes wrong below, the phone isn't left silent.
        quiet.sync()
        val snap = repository.snapshot()
        val t = now()
        notification.update(snap, t, accent())
        alarms.update(snap, t)
        widget().refresh(context)
    }
}
