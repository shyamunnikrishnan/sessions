package app.readingclock.widget

import android.graphics.Bitmap
import android.os.SystemClock
import app.readingclock.ReadingClockApp
import app.readingclock.data.Settings
import app.readingclock.domain.Accent
import app.readingclock.domain.BookTime
import app.readingclock.domain.GoalDays
import app.readingclock.domain.Pages
import app.readingclock.domain.TimerSnapshot

/** Everything one widget redraw needs, read once from the database. */
data class WidgetData(
    val snapshot: TimerSnapshot,
    val face: ClockFace,
    val week: WeekStats,
    val accent: Accent,
    /** Only for the large widget, and only with an active book. */
    val book: WidgetBook? = null,
)

/** What the large widget shows of the active book besides its title. */
data class WidgetBook(
    /** "Page 120 of 320" */
    val pageText: String?,
    /** "About 3h left" */
    val timeLeftText: String?,
    /** Null when there is none on this phone. */
    val cover: Bitmap?,
)

object WidgetDataLoader {

    suspend fun load(app: ReadingClockApp, withBook: Boolean): WidgetData {
        val snap = app.timerRepository.snapshot()
        val now = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val db = app.database
        val keys = WeekStats.dayKeys(snap.dayKey)
        val from = keys.first()
        val to = keys.last()

        val read = HashMap<String, Long>()
        db.sessions().closedMsByDay(from, to).forEach { read.merge(it.dayKey, it.total, Long::plus) }
        db.adjustments().secondsByDay(from, to).forEach { read.merge(it.dayKey, it.total * 1000, Long::plus) }
        // Today's total includes the running session; the snapshot already has it.
        read[snap.dayKey] = snap.readMs(now)
        // With goals switched off the strip shows none, not even on days that had one.
        val settings = app.prefs.current()
        val current = settings.effectiveGoalSeconds
        val goals = if (current > 0) GoalDays.of(db.dailyGoals().all(), snap.dayKey, current) else GoalDays.None

        return WidgetData(
            snapshot = snap,
            face = ClockFace.of(snap, now, elapsed),
            week = WeekStats.build(snap.dayKey, read, goals.byDay.mapValues { it.value * 1000 }, goals.before * 1000, snap.goalMs),
            accent = app.accents.current(),
            book = if (withBook) snap.activeBookId?.let { loadBook(app, it, settings) } else null,
        )
    }

    /** Page and time left by the same rules as on Today: from the latest read, and from finished sessions only. */
    private suspend fun loadBook(app: ReadingClockApp, id: Long, settings: Settings): WidgetBook? {
        val book = app.database.books().get(id) ?: return null
        val sessions = app.database.sessions().closedForBook(id)
        val readSeconds = BookTime.closedSeconds(sessions, app.database.adjustments().all())[id] ?: 0
        val progress = Pages.progress(book, sessions, settings.paceFrom)?.shownAfter(readSeconds, settings.timeLeftAfterSeconds)
        return WidgetBook(
            pageText = progress?.pageText,
            timeLeftText = progress?.timeLeftText?.replaceFirstChar { it.uppercase() },
            cover = WidgetCovers.load(app, book.coverUrl),
        )
    }
}
