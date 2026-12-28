package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import java.time.LocalDate
import java.time.ZoneId

/** The day a read was finished, when it is corrected by hand. Kept free of Android so it can be unit-tested. */
object FinishDay {
    /** For a read without any time, which can have ended on any day. */
    private val EARLIEST: LocalDate = LocalDate.of(1971, 1, 1)

    /**
     * The days a read of [book] can have ended on: from the last day with time on it to today, or to the day
     * the next read began. [readId] null is the latest read. Null when that read isn't finished. The
     * lists may hold other books' entries too.
     */
    fun range(
        book: Book, readId: Long?, past: List<PastRead>, sessions: List<Session>, adjustments: List<Adjustment>,
        todayKey: String, zone: ZoneId, resetHour: Int,
    ): ClosedRange<LocalDate>? {
        val reads = Reads.of(book, past)
        val at = reads.indexOfFirst { it.readId == readId }
        if (at < 0 || (readId == null && book.status != BookStatus.FINISHED)) return null
        val lastDay = (sessions.filter { it.isOf(book.id, readId) }.map { it.dayKey } + adjustments.filter { it.isOf(book.id, readId) }.map { it.dayKey }).maxOrNull()
        val from = lastDay?.let(LocalDate::parse) ?: EARLIEST
        val next = reads.getOrNull(at + 1)?.let { DayRules.dayKey(it.book.createdEpochMs, zone, resetHour) }
        val to = LocalDate.parse(if (next == null) todayKey else minOf(next, todayKey))
        return from..maxOf(from, to)
    }

    /** Noon, so that a later change of time zone or reset hour doesn't move it to another day; today, no later than [now]. */
    fun epochMs(day: LocalDate, zone: ZoneId, now: Long): Long = minOf(day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), now)
}
