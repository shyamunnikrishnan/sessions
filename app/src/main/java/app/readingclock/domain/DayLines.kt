package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session

/** The reading of single days, divided among books, as History draws it. Free of Android, so it can be unit-tested. */
object DayLines {

    /** Without a longer day or goal a full line is an hour, so that a few minutes don't look like a lot. */
    private const val LEAST_SCALE = 3600L

    /**
     * What one day's reading went to, in the order it was first read in; a null book is time without one.
     * [sessions] and [adjustments] are those of the day. The parts add up to [total], the day's time as it is
     * shown everywhere: where time taken off left a book with less than nothing, the others make up for it.
     */
    fun parts(sessions: List<Session>, adjustments: List<Adjustment>, books: Map<Long, Book>, total: Long, nowEpochMs: Long): List<TimePart> {
        val entries = sessions.map { Triple(it.startEpochMs, it.bookId, History.sessionSeconds(it, nowEpochMs)) } +
            adjustments.map { Triple(it.createdEpochMs, it.bookId, it.deltaSeconds) }
        val parts = entries.sortedBy { it.first }
            .groupBy({ (_, id) -> id?.let(books::get) }, { it.third })
            .map { (book, seconds) -> TimePart(book, seconds.sum()) }
            .filter { it.seconds > 0 }
        var over = parts.sumOf { it.seconds } - total
        if (over <= 0) return parts
        val left = parts.associateWithTo(LinkedHashMap()) { it.seconds }
        parts.sortedWith(compareBy<TimePart> { it.book != null }.thenByDescending { it.seconds }).forEach {
            val less = minOf(over, it.seconds)
            left[it] = it.seconds - less
            over -= less
        }
        return left.map { (part, seconds) -> part.copy(seconds = seconds) }.filter { it.seconds > 0 }
    }

    /** The books of several [days] with their time in them, most read first, and time without a book last. */
    fun books(days: List<List<TimePart>>): List<TimePart> =
        days.flatten().groupBy { it.book?.id }
            .map { (_, parts) -> TimePart(parts.first().book, parts.sumOf { it.seconds }) }
            .sortedWith(compareBy<TimePart> { it.book == null }.thenByDescending { it.seconds })

    /** The time a line over the whole width stands for. A goal is always a little short of the end. */
    fun scale(days: List<DayStat>): Long =
        maxOf(LEAST_SCALE, days.maxOfOrNull { it.seconds } ?: 0, (days.maxOfOrNull { it.goalSeconds } ?: 0) * 11 / 10)
}
