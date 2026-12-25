package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * One month up to today. The averages and "of" counts only cover [countedDays]: from the first
 * day ever logged to today, so neither days still to come nor days before the user started count.
 */
data class MonthSummary(
    val days: List<DayStat>,
    val countedDays: Int,
    val goalsMet: Int,
    val goalDays: Int,
    val daysRead: Int,
    val totalSeconds: Long,
    val averageSeconds: Long,
    val bestSeconds: Long,
)

data class MonthTotal(val month: YearMonth, val seconds: Long)

data class AllTime(
    val totalSeconds: Long,
    val daysRead: Int,
    val averageSeconds: Long,
    /** The day with the most reading, the latest one on a tie. Null when nothing was read. */
    val bestDayKey: String?,
    val bestSeconds: Long,
    /** Every month from the first with reading to the current one, empty months included. */
    val months: List<MonthTotal>,
    /** Every book with time, whatever its status, most read first. */
    val books: List<BookTotal>,
    val unassignedSeconds: Long,
    val unassignedDays: Int,
)

/** Month and all-time arithmetic. Like [History], free of Android and unit-tested. */
object LongHistory {

    /** Shading on a day without a goal is full at the month's longest such day, or this if longer. */
    private const val MIN_NO_GOAL_SCALE = 3600L

    /** The least shading for a day with any reading, so it never looks like an empty one. */
    private const val MIN_SHADE = 0.15f

    fun monthOf(dayKey: String): YearMonth = YearMonth.from(LocalDate.parse(dayKey))

    /** The first day with anything logged, or null for an empty history. */
    fun firstKey(totals: Map<String, Long>): String? = totals.keys.minOrNull()

    /** How many months back from today's month the pager may go: to the first one logged. */
    fun monthsBack(todayKey: String, totals: Map<String, Long>): Int {
        val first = firstKey(totals) ?: return 0
        return ChronoUnit.MONTHS.between(monthOf(first), monthOf(todayKey)).toInt().coerceAtLeast(0)
    }

    /**
     * Calendar cells for [month] in rows of seven starting on [firstDayOfWeek]; null pads the
     * days before the 1st and after the last.
     */
    fun calendar(month: YearMonth, firstDayOfWeek: DayOfWeek): List<List<String?>> {
        val lead = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        val cells = List<String?>(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it).toString() }
        return (cells + List((7 - cells.size % 7) % 7) { null }).chunked(7)
    }

    fun month(
        month: YearMonth,
        todayKey: String,
        totals: Map<String, Long>,
        goals: Map<String, Long>,
        fallbackGoal: Long,
    ): MonthSummary {
        // Day keys are ISO dates, so they sort and compare as text.
        val keys = (1..month.lengthOfMonth()).map { month.atDay(it).toString() }.filter { it <= todayKey }
        val days = History.dayStats(keys, totals, goals, fallbackGoal)
        val first = firstKey(totals)
        val counted = if (first == null) emptyList() else days.filter { it.dayKey >= first }
        val total = counted.sumOf { it.seconds }
        return MonthSummary(
            days = days,
            countedDays = counted.size,
            goalsMet = counted.count { it.met },
            goalDays = counted.count { it.hasGoal },
            daysRead = counted.count { it.seconds > 0 },
            totalSeconds = total,
            averageSeconds = if (counted.isEmpty()) 0 else total / counted.size,
            bestSeconds = counted.maxOfOrNull { it.seconds } ?: 0,
        )
    }

    /**
     * Heatmap shading per day key, 0 (nothing read) to 1. A day with a goal is shaded by how much
     * of it was read; a day without one, against the longest no-goal day in [days].
     */
    fun shades(days: List<DayStat>): Map<String, Float> {
        val noGoalScale = maxOf(MIN_NO_GOAL_SCALE, days.filter { !it.hasGoal }.maxOfOrNull { it.seconds } ?: 0)
        return days.associate { d ->
            val scale = if (d.hasGoal) d.goalSeconds else noGoalScale
            d.dayKey to if (d.seconds <= 0) 0f else (d.seconds.toFloat() / scale).coerceIn(MIN_SHADE, 1f)
        }
    }

    fun allTime(
        todayKey: String,
        totals: Map<String, Long>,
        books: List<Book>,
        sessions: List<Session>,
        adjustments: List<Adjustment>,
        nowEpochMs: Long,
    ): AllTime {
        val read = totals.filterValues { it > 0 }
        val total = read.values.sum()
        val best = read.entries.maxWithOrNull(compareBy({ it.value }, { it.key }))

        val byMonth = HashMap<YearMonth, Long>()
        read.forEach { (key, seconds) -> byMonth.merge(monthOf(key), seconds, Long::plus) }
        val months = byMonth.keys.minOrNull()?.let { first ->
            val last = maxOf(monthOf(todayKey), byMonth.keys.max())
            generateSequence(first) { it.plusMonths(1) }.takeWhile { it <= last }
                .map { MonthTotal(it, byMonth[it] ?: 0) }.toList()
        }.orEmpty()

        val looseSessions = sessions.filter { it.bookId == null }
        val looseAdjustments = adjustments.filter { it.bookId == null }
        return AllTime(
            totalSeconds = total,
            daysRead = read.size,
            averageSeconds = if (read.isEmpty()) 0 else total / read.size,
            bestDayKey = best?.key,
            bestSeconds = best?.value ?: 0,
            months = months,
            books = History.bookTotals(books, sessions, adjustments, nowEpochMs).filter { it.seconds > 0 },
            unassignedSeconds = (
                looseSessions.sumOf { History.sessionSeconds(it, nowEpochMs) } + looseAdjustments.sumOf { it.deltaSeconds }
                ).coerceAtLeast(0),
            unassignedDays = (
                looseSessions.map { it.dayKey } + looseAdjustments.filter { it.deltaSeconds > 0 }.map { it.dayKey }
                ).distinct().size,
        )
    }
}
