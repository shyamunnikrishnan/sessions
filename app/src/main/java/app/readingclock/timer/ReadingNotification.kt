package app.readingclock.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.readingclock.MainActivity
import app.readingclock.R
import app.readingclock.domain.Accent
import app.readingclock.domain.Ground
import app.readingclock.domain.MainNumber
import app.readingclock.domain.TimerSnapshot

/**
 * The ongoing notification while reading (docs/battery_optimization_guide.md section 1).
 *
 * A plain notification, not a foreground service. Android's own chronometer in the notification
 * counts the seconds, so the app does nothing while you read.
 */
class ReadingNotification(private val context: Context) {

    /**
     * [passesDnd] lets the reading timer through Do Not Disturb, for users who hide notifications
     * then; it is silent anyway. Android accepts it only with Do Not Disturb access. Null keeps it as it is.
     */
    fun ensureChannel(passesDnd: Boolean? = null) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_reading),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_reading_description)
            setShowBadge(false)
            setBypassDnd(passesDnd ?: (manager.getNotificationChannel(CHANNEL_ID)?.canBypassDnd() ?: false))
        }
        manager.createNotificationChannel(channel)
    }

    /** Posts or updates the notification while running; removes it when paused or switched off. */
    fun update(snap: TimerSnapshot, nowEpochMs: Long, accent: Accent) {
        val manager = NotificationManagerCompat.from(context)
        if (!snap.isRunning || !snap.showNotification) {
            // A programmatic cancel does not fire the delete intent, so it is never re-posted.
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (!manager.areNotificationsEnabled()) return

        val number = snap.mainNumber(nowEpochMs)
        // Only overtime needs the words: time read says nothing about the goal.
        val pastGoal = number.kind == MainNumber.Kind.PAST_GOAL
        val book = snap.activeBookTitle
        val title = when {
            pastGoal && book != null -> "Past goal · $book"
            pastGoal -> "Past goal"
            else -> book ?: "Reading"
        }
        // Where the number is (or was) zero: the chronometer counts down to it or up from it.
        val whenMs = if (number.countsDown) nowEpochMs + number.ms else nowEpochMs - number.ms

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reading)
            .setContentTitle(title)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(number.countsDown)
            .setWhen(whenMs)
            .setContentIntent(openAppIntent())
            .setDeleteIntent(TimerActions.pendingIntent(context, TimerActions.NOTIFICATION_DISMISSED))
            .addAction(0, "Pause", TimerActions.pendingIntent(context, TimerActions.PAUSE))
            .addAction(0, "+${formatStep(snap.stepSeconds)}", TimerActions.pendingIntent(context, TimerActions.STEP_FORWARD))
            .apply { if (accent != Accent.ORANGE) setColor(accent.on(systemGround())) }
            .build()

        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notification permission was revoked; the widget still works.
        }
    }

    /** The notification shade follows the phone's theme, not the one picked in the app. */
    private fun systemGround(): Ground {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return if (night == Configuration.UI_MODE_NIGHT_YES) Ground.DARK else Ground.LIGHT
    }

    private fun openAppIntent(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val CHANNEL_ID = "reading"
        const val NOTIFICATION_ID = 1

        fun formatStep(seconds: Long): String =
            if (seconds % 60 == 0L) "${seconds / 60}m" else "${seconds}s"
    }
}
