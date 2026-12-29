package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session

/**
 * The page still to be asked for after the clock was stopped outside the app, from a widget or the
 * notification. The end is kept too: after a restore the same number can be another session.
 */
data class PageAsk(val sessionId: Long, val endEpochMs: Long) {

    /**
     * The session to ask about, or null once the question has lapsed: a session was started since, this one
     * has a page or is gone, its book isn't being read any more, or a new reading day has begun.
     */
    fun due(sessions: List<Session>, books: List<Book>, todayKey: String): Session? {
        val last = sessions.maxByOrNull { it.startEpochMs } ?: return null
        return last.takeIf {
            it.id == sessionId && it.endEpochMs == endEpochMs && it.endPage == null && it.dayKey == todayKey &&
                books.any { b -> b.id == it.bookId && b.status == BookStatus.READING }
        }
    }

    companion object {
        private const val WORTH_ASKING_MS = 2 * 60_000L

        /** Null for a session without a book, or too short to have got anywhere. Also decides whether the app asks at once when it stops the clock itself. */
        fun of(stopped: Session): PageAsk? {
            val end = stopped.endEpochMs ?: return null
            return if (stopped.bookId == null || end - stopped.startEpochMs < WORTH_ASKING_MS) null else PageAsk(stopped.id, end)
        }
    }
}
