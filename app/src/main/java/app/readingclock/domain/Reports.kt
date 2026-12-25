package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import java.time.YearMonth
import java.time.ZoneId

/** What a report covers: a year, or one [month] (1 to 12) of it. */
data class ReportPeriod(val year: Int, val month: Int? = null) {
    constructor(month: YearMonth) : this(month.year, month.monthValue)

    val months: List<YearMonth> get() = if (month != null) listOf(YearMonth.of(year, month)) else (1..12).map { YearMonth.of(year, it) }

    /** Day keys are ISO dates, so a period is a prefix of its days. */
    private val prefix = if (month != null) "%04d-%02d-".format(java.util.Locale.ROOT, year, month) else "%04d-".format(java.util.Locale.ROOT, year)

    operator fun contains(dayKey: String): Boolean = dayKey.startsWith(prefix)
}

/** One time a book was finished, on the reading day [dayKey]. */
data class BookFinish(val book: Book, val dayKey: String)

data class YearTotal(val year: Int, val seconds: Long)

/** One month or year of reading. Lists are empty, and [longestDay] is null, when there is nothing to say. */
data class Report(
    val period: ReportPeriod,
    /** The period isn't over, or is still being read. */
    val soFar: Boolean,
    val seconds: Long,
    val daysRead: Int,
    val sessions: Int,
    val goalsMet: Int,
    /** Days that had a goal: what [goalsMet] is out of. 0 while goals are off. */
    val goalDays: Int,
    /** The day with the most reading, once there is more than one to choose from. */
    val longestDay: DayStat?,
    /** In the order they were finished. */
    val finishes: List<BookFinish>,
    /** Every book with time in the period, whatever its status, most read first. */
    val books: List<BookTotal>,
    val unassignedSeconds: Long,
    val unassignedDays: Int,
    /** For a year: all twelve months. */
    val months: List<MonthTotal>,
) {
    /** The book read most, when there was more than one. */
    val mostRead: Book? get() = books.firstOrNull()?.book?.takeIf { books.size > 1 }

    /** The one book all the time went to. */
    val onlyBook: Book? get() = books.singleOrNull()?.book?.takeIf { unassignedSeconds == 0L }
}

/** Monthly and yearly reports, worked out from [History] and [LongHistory] over one period's entries. */
object Reports {

    /**
     * Every time a book was finished, oldest first. This is the only place that decides it.
     * A book read again has one entry per finished read, also while it is being read or archived since.
     */
    fun finishes(books: List<Book>, past: List<PastRead>, zone: ZoneId, resetHour: Int): List<BookFinish> =
        books.flatMap { book -> Reads.of(book, past).map { it.book } }
            .filter { it.status == BookStatus.FINISHED && it.finishedEpochMs != null }
            .sortedBy { it.finishedEpochMs }
            .map { BookFinish(it, DayRules.dayKey(it.finishedEpochMs!!, zone, resetHour)) }

    /** The years with reading, newest first. */
    fun years(months: List<MonthTotal>): List<YearTotal> =
        months.groupBy { it.month.year }.map { (year, m) -> YearTotal(year, m.sumOf { it.seconds }) }
            .filter { it.seconds > 0 }.sortedByDescending { it.year }

    /**
     * The report for [period], or null when nothing was read in it. [totals], [goals] and
     * [fallbackGoal] cover the whole history, as in [LongHistory.month].
     */
    fun of(
        period: ReportPeriod,
        todayKey: String,
        totals: Map<String, Long>,
        goals: Map<String, Long>,
        fallbackGoal: Long,
        books: List<Book>,
        sessions: List<Session>,
        adjustments: List<Adjustment>,
        finishes: List<BookFinish>,
        nowEpochMs: Long,
    ): Report? {
        val ownSessions = sessions.filter { it.dayKey in period }
        val all = LongHistory.allTime(
            todayKey, totals.filterKeys { it in period }, books,
            ownSessions, adjustments.filter { it.dayKey in period }, nowEpochMs,
        )
        if (all.totalSeconds <= 0) return null
        val monthly = period.months.map { LongHistory.month(it, todayKey, totals, goals, fallbackGoal) }
        val byMonth = all.months.associateBy { it.month }
        return Report(
            period = period,
            // A session begun before midnight on New Year's Eve can still be adding to the old year.
            soFar = todayKey in period || ownSessions.any { it.endEpochMs == null },
            seconds = all.totalSeconds,
            daysRead = all.daysRead,
            sessions = ownSessions.size,
            goalsMet = monthly.sumOf { it.goalsMet },
            goalDays = monthly.sumOf { it.goalDays },
            longestDay = all.bestDayKey?.takeIf { all.daysRead > 1 }
                ?.let { DayStat(it, all.bestSeconds, History.goalFor(it, goals, fallbackGoal)) },
            finishes = finishes.filter { it.dayKey in period },
            books = all.books,
            unassignedSeconds = all.unassignedSeconds,
            unassignedDays = all.unassignedDays,
            months = if (period.month != null) emptyList() else period.months.map { byMonth[it] ?: MonthTotal(it, 0) },
        )
    }
}
