package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import java.time.YearMonth
import java.time.ZoneId

/** One time a book was finished, on the reading day [dayKey]. [number] is which read of it: 2 for the second. */
data class BookFinish(val book: Book, val dayKey: String, val number: Int = 1)

/** One month of reading. Lists are empty, and [longestDay] is null, when there is nothing to say. */
data class Report(
    val month: YearMonth,
    /** The month isn't over, or is still being read. */
    val soFar: Boolean,
    val seconds: Long,
    val daysRead: Int,
    val sessions: Int,
    val goalsMet: Int,
    /** Days that had a goal: what [goalsMet] is out of. 0 while goals are off. */
    val goalDays: Int,
    /** The day with the most reading, once there is more than one to choose from. */
    val longestDay: DayStat?,
    /** Seconds in each hour of the day, or empty: see [TimeOfDay.shown]. */
    val hours: List<Long>,
    /** In the order they were finished. */
    val finishes: List<BookFinish>,
    /** Every book with time in the month, whatever its status, most read first. */
    val books: List<BookTotal>,
    val unassignedSeconds: Long,
    val unassignedDays: Int,
) {
    /** The book read most, when there was more than one. */
    val mostRead: Book? get() = books.firstOrNull()?.book?.takeIf { books.size > 1 }

    /** The one book all the time went to. */
    val onlyBook: Book? get() = books.singleOrNull()?.book?.takeIf { unassignedSeconds == 0L }
}

/** The monthly report, worked out from [History] and [LongHistory] over one month's entries. For years, see [Stats]. */
object Reports {

    /**
     * Every time a book was finished, oldest first. This is the only place that decides it.
     * A book read again has one entry per finished read, also while it is being read or archived since.
     */
    fun finishes(books: List<Book>, past: List<PastRead>, zone: ZoneId, resetHour: Int): List<BookFinish> =
        books.flatMap { book -> Reads.of(book, past) }
            .filter { it.book.status == BookStatus.FINISHED && it.book.finishedEpochMs != null }
            .sortedBy { it.book.finishedEpochMs }
            .map { BookFinish(it.book, DayRules.dayKey(it.book.finishedEpochMs!!, zone, resetHour), it.number) }

    /**
     * The report for [month], or null when nothing was read in it. [totals], [goals] and
     * [fallbackGoal] cover the whole history, as in [LongHistory.month].
     */
    fun of(
        month: YearMonth,
        todayKey: String,
        totals: Map<String, Long>,
        goals: Map<String, Long>,
        fallbackGoal: Long,
        books: List<Book>,
        sessions: List<Session>,
        adjustments: List<Adjustment>,
        finishes: List<BookFinish>,
        zone: ZoneId,
        nowEpochMs: Long,
    ): Report? {
        // Day keys are ISO dates, so a month is a prefix of its days.
        val prefix = "$month-"
        val ownSessions = sessions.filter { it.dayKey.startsWith(prefix) }
        val all = LongHistory.allTime(
            todayKey, totals.filterKeys { it.startsWith(prefix) }, books,
            ownSessions, adjustments.filter { it.dayKey.startsWith(prefix) }, nowEpochMs,
        )
        if (all.totalSeconds <= 0) return null
        val summary = LongHistory.month(month, todayKey, totals, goals, fallbackGoal)
        return Report(
            month = month,
            // A session begun before midnight on the last day can still be adding to the month before.
            soFar = todayKey.startsWith(prefix) || ownSessions.any { it.endEpochMs == null },
            seconds = all.totalSeconds,
            daysRead = all.daysRead,
            sessions = ownSessions.size,
            goalsMet = summary.goalsMet,
            goalDays = summary.goalDays,
            longestDay = all.bestDayKey?.takeIf { all.daysRead > 1 }
                ?.let { DayStat(it, all.bestSeconds, History.goalFor(it, goals, fallbackGoal)) },
            hours = TimeOfDay.shown(ownSessions, zone, nowEpochMs),
            finishes = finishes.filter { it.dayKey.startsWith(prefix) },
            books = all.books,
            unassignedSeconds = all.unassignedSeconds,
            unassignedDays = all.unassignedDays,
        )
    }
}
