package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import java.time.ZoneId

/**
 * What one read of a book came to. Days are reading days. [lastDay] is the day it was marked as
 * finished, or the last day it was read when it wasn't. [pagesPerHour] is null when unknown.
 */
data class BookSummary(
    val seconds: Long,
    val sessions: Int,
    val days: Int,
    val firstDay: String,
    val lastDay: String,
    val finished: Boolean,
    val pagesPerHour: Int?,
    /** Over the sessions that are over; null without one. */
    val averageSessionSeconds: Long? = null,
    /** How many pages this read covered, when it wasn't the whole book. */
    val pagesOfPart: Int? = null,
) {
    companion object {
        /**
         * Null when no time was recorded: there is nothing to sum up. For an earlier read, [book] is
         * the book as it stood then ([BookRead.book]); see [Reads.summaries].
         */
        fun of(
            book: Book, sessions: List<Session>, adjustments: List<Adjustment>,
            zone: ZoneId, resetHour: Int, nowEpochMs: Long, readId: Long? = null,
        ): BookSummary? {
            val own = sessions.filter { it.isOf(book.id, readId) }
            val extra = adjustments.filter { it.isOf(book.id, readId) }
            val seconds = own.sumOf { History.sessionSeconds(it, nowEpochMs) } + extra.sumOf { it.deltaSeconds }
            val days = History.dayTotals(own, extra, nowEpochMs).filterValues { it > 0 }.keys
            if (seconds <= 0 || days.isEmpty()) return null
            val over = own.filter { it.endEpochMs != null }
            val finishedMs = book.finishedEpochMs?.takeIf { book.status == BookStatus.FINISHED }
            return BookSummary(
                seconds = seconds,
                sessions = own.size,
                days = days.size,
                firstDay = days.min(),
                lastDay = finishedMs?.let { DayRules.dayKey(it, zone, resetHour) } ?: days.max(),
                finished = finishedMs != null,
                pagesPerHour = Pages.perHour(book, sessions, readId),
                averageSessionSeconds = if (over.isEmpty()) null else over.sumOf { History.sessionSeconds(it, nowEpochMs) } / over.size,
                pagesOfPart = PagesToRead.countOfPart(book, over.filter { it.endPage != null }.maxByOrNull { it.startEpochMs }?.endPage),
            )
        }
    }
}
