package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Session

/**
 * Time in the latest read of each book, for a screen that ticks: [closedSeconds] goes through the whole history and only
 * changes with the data; [totals] adds the running session, and is cheap enough for every second.
 */
object BookTime {
    /** Finished sessions plus adjustments per book. Can be negative until the running session is added. */
    fun closedSeconds(sessions: List<Session>, adjustments: List<Adjustment>): Map<Long, Long> {
        val seconds = HashMap<Long, Long>()
        sessions.forEach { s ->
            if (s.bookId != null && s.readId == null && s.endEpochMs != null) seconds.merge(s.bookId, History.sessionSeconds(s, 0), Long::plus)
        }
        adjustments.forEach { a -> if (a.bookId != null && a.readId == null) seconds.merge(a.bookId, a.deltaSeconds, Long::plus) }
        return seconds
    }

    /** Seconds per book as of [nowEpochMs], never below zero. Books with no time are absent. */
    fun totals(closed: Map<Long, Long>, running: Session?, nowEpochMs: Long): Map<Long, Long> {
        val all = HashMap(closed)
        running?.bookId?.let { all.merge(it, History.sessionSeconds(running, nowEpochMs), Long::plus) }
        return all.mapValues { it.value.coerceAtLeast(0) }
    }
}
