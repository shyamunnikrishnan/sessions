package app.readingclock.timer

import android.content.Context

/** Redraws the home-screen widget. The widget code provides the real one. */
fun interface WidgetRefresher {
    suspend fun refresh(context: Context)

    companion object {
        val None = WidgetRefresher { }
    }
}

/**
 * Brings the notification, the alarms and the widget in line with the database.
 * Call it after every change to the clock, and from the alarms and restore receivers.
 */
class TimerEffects(
    private val context: Context,
    private val repository: TimerRepository,
    private val notification: ReadingNotification,
    private val alarms: TimerAlarms,
    private val widget: () -> WidgetRefresher,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun refresh() {
        val snap = repository.snapshot()
        val t = now()
        notification.update(snap, t)
        alarms.update(snap, t)
        widget().refresh(context)
    }
}
