package app.readingclock.domain

import app.readingclock.data.Session

/**
 * A running session that was moved [from] one book [to] another by a tap at [atEpochMs], [readMs] after it began.
 * Until then [adjustedSeconds] had been added to it, or taken off, and it had been paused for [pausedSeconds]. It can still be split there.
 */
data class BookMove(val sessionId: Long, val from: Long, val to: Long, val atEpochMs: Long, val readMs: Long, val adjustedSeconds: Long = 0, val pausedSeconds: Long = 0) {

    /** So much time went along that the message about it waits for an answer. */
    val isLong: Boolean get() = readMs >= LONG_MS

    /**
     * The [session] as two: up to the move with the earlier book, and from then on with the later one. Null when
     * that can't be done any more. Breaks and time added or taken off by hand go with the part they fell in, as far as
     * that part is long enough, so that the two are as long as the one was.
     */
    fun split(session: Session, nowEpochMs: Long): Pair<Session, Session>? {
        val end = session.endEpochMs
        if (session.id != sessionId || session.bookId != to || session.startEpochMs >= atEpochMs || (end != null && end <= atEpochMs)) return null
        val before = session.copy(endEpochMs = atEpochMs, adjustedSeconds = adjustedSeconds, pausedSeconds = pausedSeconds).fitted(atEpochMs)
        val after = session.copy(
            startEpochMs = atEpochMs, adjustedSeconds = session.adjustedSeconds - before.adjustedSeconds, pausedSeconds = session.pausedSeconds - before.pausedSeconds,
        ).fitted(nowEpochMs)
        // The later part keeps its id: for the clock it is the same session, still running.
        return before.copy(
            id = 0, bookId = from, readId = null, fromPage = null, endPage = null,
            adjustedSeconds = session.adjustedSeconds - after.adjustedSeconds, pausedSeconds = session.pausedSeconds - after.pausedSeconds,
        ) to after
    }

    companion object {
        /** Sooner than this, a tap is a correction. */
        const val SOON_MS = 60_000L

        private const val LONG_MS = 5 * 60_000L

        /**
         * The move to offer to split after [session], as it was before, went to the book [to]. Null when there
         * is nothing to split: no book before, the same one, or hardly any time. [last] is the move before
         * this one: a slip put right at once counts as one move from the first book, or as none.
         */
        fun of(session: Session, to: Long, atEpochMs: Long, last: BookMove?): BookMove? {
            val slip = last?.takeIf { it.sessionId == session.id && it.to == session.bookId && it.atEpochMs > session.startEpochMs && atEpochMs - it.atEpochMs < SOON_MS }
            val from = slip?.from ?: session.bookId ?: return null
            return if (from == to || atEpochMs - session.startEpochMs < SOON_MS) null else BookMove(session.id, from, to, atEpochMs, atEpochMs - session.startEpochMs, session.adjustedSeconds, session.pausedSeconds)
        }
    }
}
