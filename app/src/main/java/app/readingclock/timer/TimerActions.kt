package app.readingclock.timer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Broadcast actions handled by [TimerActionReceiver]. The widget, the notification and the
 * alarms all use these, so a tap anywhere goes through the same code.
 */
object TimerActions {
    const val TOGGLE = "app.readingclock.action.TOGGLE"
    const val PAUSE = "app.readingclock.action.PAUSE"
    const val STEP_FORWARD = "app.readingclock.action.STEP_FORWARD"
    const val STEP_BACK = "app.readingclock.action.STEP_BACK"

    /** Non-wakeup alarm: redraw the ring (every 10 minutes while reading, up to the goal; never without one). */
    const val RING_TICK = "app.readingclock.action.RING_TICK"

    /** Non-wakeup alarm: the goal was reached; flip widget and notification to overtime. Only when showing time left. */
    const val GOAL_REACHED = "app.readingclock.action.GOAL_REACHED"

    /** The user swiped the ongoing notification away; re-post it if the clock is running. */
    const val NOTIFICATION_DISMISSED = "app.readingclock.action.NOTIFICATION_DISMISSED"

    private val requestCodes = mapOf(
        TOGGLE to 1, PAUSE to 2, STEP_FORWARD to 3, STEP_BACK to 4,
        RING_TICK to 5, GOAL_REACHED to 6, NOTIFICATION_DISMISSED to 7,
    )

    fun intent(context: Context, action: String): Intent =
        Intent(context, TimerActionReceiver::class.java).setAction(action)

    fun pendingIntent(context: Context, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCodes.getValue(action),
            intent(context, action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
