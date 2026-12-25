package app.readingclock.timer

import android.app.AlarmManager
import android.content.Context
import android.os.SystemClock
import app.readingclock.domain.TimerSnapshot

/**
 * The two alarms the clock uses (docs/battery_optimization_guide.md section 2). When each is
 * needed is worked out in [TimerSnapshot.redrawPlan].
 *
 * Both are ELAPSED_REALTIME, never *_WAKEUP: they never wake a sleeping phone. With the screen
 * off they fire at the next wake, which is when anyone could look at the widget anyway.
 */
class TimerAlarms(private val context: Context) {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun update(snap: TimerSnapshot, nowEpochMs: Long) {
        val ringTick = TimerActions.pendingIntent(context, TimerActions.RING_TICK)
        val goal = TimerActions.pendingIntent(context, TimerActions.GOAL_REACHED)
        alarmManager.cancel(ringTick)
        alarmManager.cancel(goal)

        val plan = snap.redrawPlan(nowEpochMs, RING_TICK_MS)
        val elapsedNow = SystemClock.elapsedRealtime()
        plan.ringTickInMs?.let { alarmManager.set(AlarmManager.ELAPSED_REALTIME, elapsedNow + it, ringTick) }

        val goalAt = elapsedNow + (plan.goalFlipInMs ?: return)
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExact(AlarmManager.ELAPSED_REALTIME, goalAt, goal)
        } else {
            alarmManager.setWindow(AlarmManager.ELAPSED_REALTIME, goalAt, INEXACT_WINDOW_MS, goal)
        }
    }

    companion object {
        /** One tick mark on a 2-hour goal. */
        const val RING_TICK_MS = 10 * 60 * 1000L
        const val INEXACT_WINDOW_MS = 60 * 1000L
    }
}
