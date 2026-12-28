package app.readingclock.timer

import android.content.Context
import app.readingclock.domain.Accent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val order = Mutex()

    suspend fun refresh() {
        // First: whatever goes wrong below, the phone isn't left silent.
        quiet.sync()
        // One at a time, or a slow call from before a pause could bring back the notification a newer one took away.
        // Not the widget: it may take a while, and reads the clock for itself.
        order.withLock {
            val snap = repository.snapshot()
            val t = now()
            notification.update(snap, t, accent())
            alarms.update(snap, t)
        }
        widget().refresh(context)
    }
}
