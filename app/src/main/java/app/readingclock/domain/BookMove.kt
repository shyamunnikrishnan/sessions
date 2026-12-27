package app.readingclock.domain

import app.readingclock.data.Session

/** A running session that was moved [from] one book [to] another by a tap at [atEpochMs]. It can still be split there. */
data class BookMove(val sessionId: Long, val from: Long, val to: Long, val atEpochMs: Long) {

    /** The [session] as two: up to the move with the earlier book, and from then on with the later one. Null when that can't be done any more. */
    fun split(session: Session): Pair<Session, Session>? {
        val end = session.endEpochMs
        if (session.id != sessionId || session.bookId != to || session.startEpochMs >= atEpochMs || (end != null && end <= atEpochMs)) return null
        // The later part keeps its id: for the clock it is the same session, still running.
        return session.copy(id = 0, bookId = from, readId = null, endEpochMs = atEpochMs, fromPage = null, endPage = null) to session.copy(startEpochMs = atEpochMs)
    }

    companion object {
        /** Sooner than this, a tap is a correction. */
        const val SOON_MS = 60_000L

        /**
         * The move to offer to split after [session], as it was before, went to the book [to]. Null when there
         * is nothing to split: no book before, the same one, or hardly any time. [last] is the move before
         * this one: a slip put right at once counts as one move from the first book, or as none.
         */
        fun of(session: Session, to: Long, atEpochMs: Long, last: BookMove?): BookMove? {
            val slip = last?.takeIf { it.sessionId == session.id && it.to == session.bookId && it.atEpochMs > session.startEpochMs && atEpochMs - it.atEpochMs < SOON_MS }
            val from = slip?.from ?: session.bookId ?: return null
            return if (from == to || atEpochMs - session.startEpochMs < SOON_MS) null else BookMove(session.id, from, to, atEpochMs)
        }
    }
}
