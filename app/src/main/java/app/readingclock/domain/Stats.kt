package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** A week of a year, cut off at the year's first and last day. */
data class WeekTotal(val first: LocalDate, val last: LocalDate, val seconds: Long)

data class YearTotal(val year: Int, val seconds: Long)

data class AuthorTotal(val name: String, val seconds: Long, val books: Int)

/** [code] is null for books without a language. */
data class LanguageTotal(val code: String?, val seconds: Long, val books: Int)

/** Something reached on the day [dayKey]. */
sealed interface Milestone {
    val dayKey: String

    data class Finished(val finish: BookFinish, val first: Boolean) : Milestone {
        override val dayKey get() = finish.dayKey
    }

    /** [hours] of reading in all, counted from the start of the year, or of everything. */
    data class Hours(val hours: Int, override val dayKey: String) : Milestone
}

/** One year of reading, or all of it. What there is nothing to say about is empty, null or 0. */
data class Stats(
    /** Null for all time. */
    val year: Int?,
    /** The first day of [year] with anything logged, or of everything. */
    val firstKey: String?,
    /** The year isn't over, or is still being read. */
    val soFar: Boolean,
    val seconds: Long,
    val daysRead: Int,
    val sessions: Int,
    val pages: Int,
    val goalsMet: Int,
    /** Days that had a goal: what [goalsMet] is out of. 0 while goals are off. */
    val goalDays: Int,
    /** For a year: all its weeks. */
    val weeks: List<WeekTotal>,
    /** For a year: all twelve months. For all time: from the first with reading to this one. */
    val months: List<MonthTotal>,
    /** For all time, once two years have reading: every year from the first to this one. */
    val years: List<YearTotal>,
    /** Over the days from the first one logged to today, or to the end of the year. */
    val averageMonthSeconds: Long?,
    val averageWeekSeconds: Long?,
    /** Monday to Sunday, or empty. */
    val weekdays: List<Long>,
    /** Seconds in each hour of the day, or empty: see [TimeOfDay.shown]. */
    val hours: List<Long>,
    /** In the order they were reached. */
    val milestones: List<Milestone>,
    /** Every book with time, whatever its status, most read first. */
    val books: List<BookTotal>,
    val unassignedSeconds: Long,
    val unassignedDays: Int,
    /** Most read first. Empty when every author has one book, as it would only repeat [books]. */
    val authors: List<AuthorTotal>,
    /** By total pages, among the books finished. Both or neither. */
    val longestBook: Book?,
    val shortestBook: Book?,
    val longestSession: Session?,
    val longestDay: DayStat?,
    /** The finish of each book that was not its first; the latest one, if there were more. */
    val readAgain: List<BookFinish>,
    /** By time, once there is more than one; books without a language come last. */
    val languages: List<LanguageTotal>,
    /** In the order they were finished. */
    val finishes: List<BookFinish>,
    /** For all time, once there are books enough. */
    val speed: WorkedOutSpeed? = null,
    /** For a year: its months up to today, each with the time of its books. */
    val monthTimes: List<MonthTime> = emptyList(),
) {
    val isEmpty: Boolean get() = seconds <= 0 && finishes.isEmpty()

    companion object {
        /** Round enough to be worth a line. A year seldom reaches more than the first few. */
        val HOUR_MARKS = listOf(50, 100, 250, 500, 1000, 2000, 3000, 4000, 5000, 7500, 10_000, 15_000, 20_000)

        /** Below these an average, or a pattern over the week, is mostly chance. */
        private const val MIN_DAYS_FOR_WEEK = 14
        private const val MIN_DAYS_FOR_MONTH = 60
        private const val MIN_DAYS_READ_FOR_WEEKDAYS = 7

        private const val DAYS_A_MONTH = 365.2425 / 12

        /** Whether a day belongs to [year]; every day does to null. Day keys are ISO dates. */
        private fun inYear(year: Int?, dayKey: String) = year == null || dayKey.startsWith("%04d-".format(java.util.Locale.ROOT, year))

        /** The years to page through, oldest first: those with reading or a finished book, and always this one. */
        fun years(todayKey: String, totals: Map<String, Long>, finishes: List<BookFinish>): List<Int> =
            (yearsRead(totals, finishes) + todayKey.substring(0, 4).toInt()).distinct().sorted()

        /** The years to choose from, newest first: only those with reading or a finished book, so perhaps not this one. */
        fun yearsRead(totals: Map<String, Long>, finishes: List<BookFinish>): List<Int> =
            (totals.filterValues { it > 0 }.keys + finishes.map { it.dayKey }).map { it.substring(0, 4).toInt() }.distinct().sortedDescending()

        /** [totals], [goals], [fallbackGoal], [pagesByDay] ([Pages.readByDay]) and the lists cover the whole history. */
        fun of(
            year: Int?,
            todayKey: String,
            totals: Map<String, Long>,
            goals: Map<String, Long>,
            fallbackGoal: Long,
            books: List<Book>,
            sessions: List<Session>,
            adjustments: List<Adjustment>,
            finishes: List<BookFinish>,
            pagesByDay: Map<String, Double>,
            weekStart: DayOfWeek,
            zone: ZoneId,
            nowEpochMs: Long,
            speed: WorkedOutSpeed? = null,
        ): Stats {
            val ownTotals = totals.filterKeys { inYear(year, it) }
            val ownSessions = sessions.filter { inYear(year, it.dayKey) }
            val ownAdjustments = adjustments.filter { inYear(year, it.dayKey) }
            val ownFinishes = finishes.filter { inYear(year, it.dayKey) }
            val all = LongHistory.allTime(todayKey, ownTotals, books, ownSessions, ownAdjustments, nowEpochMs)

            val byMonth = all.months.associateBy { it.month }
            val months = if (year == null) all.months else (1..12).map { YearMonth.of(year, it) }.map { byMonth[it] ?: MonthTotal(it, 0) }
            val goalMonths = months.filter { it.month <= LongHistory.monthOf(todayKey) }
                .map { LongHistory.month(it.month, todayKey, totals, goals, fallbackGoal) }

            val firstKey = LongHistory.firstKey(totals)
            val counted = countedDays(year, firstKey, todayKey)
            fun average(days: Double, from: Int) = if (counted < from || all.totalSeconds <= 0) null else (all.totalSeconds * days / counted).toLong()

            val byLength = ownFinishes.map { it.book }.distinctBy { it.id }.filter { TotalPages.known(it) != null }.sortedBy { TotalPages.known(it) }
            val lengthsDiffer = byLength.isNotEmpty() && TotalPages.known(byLength.first()) != TotalPages.known(byLength.last())

            return Stats(
                year = year,
                firstKey = LongHistory.firstKey(ownTotals.filterValues { it > 0 }),
                // A session begun before midnight on New Year's Eve can still be adding to the old year.
                soFar = year != null && (inYear(year, todayKey) || ownSessions.any { it.endEpochMs == null }),
                seconds = all.totalSeconds,
                daysRead = all.daysRead,
                sessions = ownSessions.size,
                pages = Math.round(pagesByDay.filterKeys { inYear(year, it) }.values.sum()).toInt(),
                goalsMet = goalMonths.sumOf { it.goalsMet },
                goalDays = goalMonths.sumOf { it.goalDays },
                weeks = if (year == null) emptyList() else weeks(year, ownTotals, weekStart),
                months = months,
                years = if (year == null) allYears(all.months) else emptyList(),
                averageMonthSeconds = average(DAYS_A_MONTH, MIN_DAYS_FOR_MONTH),
                averageWeekSeconds = average(7.0, MIN_DAYS_FOR_WEEK),
                weekdays = if (all.daysRead < MIN_DAYS_READ_FOR_WEEKDAYS) emptyList() else weekdays(ownTotals),
                hours = TimeOfDay.shown(ownSessions, zone, nowEpochMs),
                milestones = milestones(ownTotals, ownFinishes),
                books = all.books,
                unassignedSeconds = all.unassignedSeconds,
                unassignedDays = all.unassignedDays,
                authors = authors(all.books),
                longestBook = byLength.lastOrNull().takeIf { lengthsDiffer },
                shortestBook = byLength.firstOrNull().takeIf { lengthsDiffer },
                longestSession = ownSessions.takeIf { it.size > 1 }?.maxByOrNull { History.sessionSeconds(it, nowEpochMs) }
                    ?.takeIf { History.sessionSeconds(it, nowEpochMs) > 0 },
                longestDay = all.bestDayKey?.takeIf { all.daysRead > 1 }
                    ?.let { DayStat(it, all.bestSeconds, History.goalFor(it, goals, fallbackGoal)) },
                readAgain = ownFinishes.filter { it.number > 1 }.asReversed().distinctBy { it.book.id }.asReversed(),
                languages = languages(all.books),
                finishes = ownFinishes,
                speed = speed,
                monthTimes = if (year == null) emptyList() else TimeLines.months(year, todayKey, totals, books, ownSessions, ownAdjustments, nowEpochMs),
            )
        }

        /** Days from the first one ever logged, within [year], up to today: neither days before nor to come count. */
        private fun countedDays(year: Int?, firstKey: String?, todayKey: String): Int {
            val first = firstKey?.let(LocalDate::parse) ?: return 0
            val today = LocalDate.parse(todayKey)
            val from = if (year == null) first else maxOf(first, LocalDate.of(year, 1, 1))
            val to = if (year == null) today else minOf(today, LocalDate.of(year, 12, 31))
            return (ChronoUnit.DAYS.between(from, to) + 1).toInt().coerceAtLeast(0)
        }

        private fun weeks(year: Int, totals: Map<String, Long>, weekStart: DayOfWeek): List<WeekTotal> {
            val end = LocalDate.of(year, 12, 31)
            return generateSequence(LocalDate.of(year, 1, 1)) { it.with(TemporalAdjusters.next(weekStart)) }
                .takeWhile { it <= end }
                .map { first ->
                    val last = minOf(first.with(TemporalAdjusters.next(weekStart)).minusDays(1), end)
                    WeekTotal(first, last, (0..ChronoUnit.DAYS.between(first, last)).sumOf { totals[first.plusDays(it).toString()] ?: 0 })
                }.toList()
        }

        private fun allYears(months: List<MonthTotal>): List<YearTotal> {
            val byYear = months.groupBy { it.month.year }.map { (y, m) -> YearTotal(y, m.sumOf { it.seconds }) }
            return if (byYear.count { it.seconds > 0 } < 2) emptyList() else byYear.sortedBy { it.year }
        }

        private fun weekdays(totals: Map<String, Long>): List<Long> {
            val days = LongArray(7)
            totals.forEach { (key, seconds) -> days[LocalDate.parse(key).dayOfWeek.value - 1] += seconds }
            return days.toList()
        }

        /** The first and last book need two finishes: one is the only cover on the page already. */
        private fun milestones(totals: Map<String, Long>, finishes: List<BookFinish>): List<Milestone> {
            val hours = ArrayList<Milestone>()
            var sum = 0L
            var next = 0
            totals.toSortedMap().forEach { (day, seconds) ->
                sum += seconds
                while (next < HOUR_MARKS.size && sum >= HOUR_MARKS[next] * 3600L) hours += Milestone.Hours(HOUR_MARKS[next++], day)
            }
            val books = if (finishes.size < 2) emptyList() else listOf(Milestone.Finished(finishes.first(), true), Milestone.Finished(finishes.last(), false))
            return (books + hours).sortedBy { it.dayKey }
        }

        private fun authors(books: List<BookTotal>): List<AuthorTotal> =
            books.filter { it.book.author.isNotBlank() }.groupBy { BookKeys.normalize(it.book.author) }.values
                .map { own -> AuthorTotal(own.first().book.author.trim(), own.sumOf { it.seconds }, own.size) }
                .sortedByDescending { it.seconds }
                .takeIf { all -> all.size > 1 && all.any { it.books > 1 } }.orEmpty()

        private fun languages(books: List<BookTotal>): List<LanguageTotal> =
            books.groupBy { Languages.known(it.book) }
                .map { (code, own) -> LanguageTotal(code, own.sumOf { it.seconds }, own.size) }
                .sortedWith(compareBy<LanguageTotal> { it.code == null }.thenByDescending { it.seconds })
                .takeIf { all -> all.count { it.code != null } > 1 }.orEmpty()
    }
}
