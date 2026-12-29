package app.readingclock.domain

import app.readingclock.data.Session

/**
 * A clock stopped within a minute was nearly always started by accident, so that session isn't kept. Only for
 * stopping the clock: sessions that were logged, edited or restored are never judged by it.
 */
object ShortSession {
    /** Shorter than this isn't kept. */
    const val LEAST_MS = 60_000L

    /**
     * Whether [running], stopped at [atEpochMs], is kept. Always when dropping it could lose more than a slip:
     * a page is noted on it, time was added or taken off by hand, it went on after a break,
     * or it carries on another session that was split where it begins. Also when the phone's clock
     * was set back meanwhile, as nobody knows how long it really was.
     */
    fun isKept(running: Session, atEpochMs: Long, sessions: List<Session>): Boolean =
        atEpochMs - running.startEpochMs !in 0 until LEAST_MS ||
            running.fromPage != null || running.endPage != null ||
            running.adjustedSeconds != 0L || running.pausedSeconds != 0L ||
            sessions.any { it.id != running.id && it.endEpochMs == running.startEpochMs }
}
