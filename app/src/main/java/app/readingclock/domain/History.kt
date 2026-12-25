package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.DailyGoal
import app.readingclock.data.Session
import java.time.LocalDate

/** One reading day: effective seconds read against that day's goal. */
data class DayStat(val dayKey: String, val seconds: Long, val goalSeconds: Long) {
    /** False on a day read without a goal (stored as 0). */
    val hasGoal: Boolean get() = goalSeconds > 0
    val met: Boolean get() = goalSeconds > 0 && seconds >= goalSeconds
}

data class WeekSummary(
    val days: List<DayStat>,
    val goalsMet: Int,
    /** Days that had a goal: what [goalsMet] is out of. */
    val goalDays: Int,
    val daysRead: Int,
    val totalSeconds: Long,
    val averageSeconds: Long,
    val bestSeconds: Long,
)

/** [goalDays] is how many of the last [windowDays] days had a goal; the rest are neither met nor missed. */
data class Consistency(val metDays: Int, val goalDays: Int, val windowDays: Int, val currentStreak: Int)

data class BookTotal(val book: Book, val seconds: Long, val activeDays: Int)

/**
 * History arithmetic, kept free of Android so it can be unit-tested.
 * A running session counts up to [nowEpochMs].
 */
object History {

    fun sessionSeconds(session: Session, nowEpochMs: Long): Long =
        ((session.endEpochMs ?: nowEpochMs) - session.startEpochMs).coerceAtLeast(0) / 1000

    /** Effective seconds per day: sessions plus adjustments, never below zero. */
    fun dayTotals(sessions: List<Session>, adjustments: List<Adjustment>, nowEpochMs: Long): Map<String, Long> {
        val raw = HashMap<String, Long>()
        sessions.forEach { raw.merge(it.dayKey, sessionSeconds(it, nowEpochMs), Long::plus) }
        adjustments.forEach { raw.merge(it.dayKey, it.deltaSeconds, Long::plus) }
        return raw.mapValues { it.value.coerceAtLeast(0) }
    }

    /**
     * The goal in force on [dayKey]: its entry in [goals], else [fallbackGoal]. 0, from either,
     * means the day had no goal. [GoalDays] works out both for days with no stored row.
     */
    fun goalFor(dayKey: String, goals: Map<String, Long>, fallbackGoal: Long): Long =
        goals[dayKey] ?: fallbackGoal

    /** The seven day keys ending on [lastDayKey], oldest first. */
    fun weekKeys(lastDayKey: String): List<String> {
        val last = LocalDate.parse(lastDayKey)
        return (6 downTo 0).map { last.minusDays(it.toLong()).toString() }
    }

    fun dayStats(keys: List<String>, totals: Map<String, Long>, goals: Map<String, Long>, fallbackGoal: Long) =
        keys.map { DayStat(it, totals[it] ?: 0, goalFor(it, goals, fallbackGoal)) }

    fun week(lastDayKey: String, totals: Map<String, Long>, goals: Map<String, Long>, fallbackGoal: Long): WeekSummary {
        val days = dayStats(weekKeys(lastDayKey), totals, goals, fallbackGoal)
        val total = days.sumOf { it.seconds }
        return WeekSummary(
            days = days,
            goalsMet = days.count { it.met },
            goalDays = days.count { it.hasGoal },
            daysRead = days.count { it.seconds > 0 },
            totalSeconds = total,
            averageSeconds = total / days.size,
            bestSeconds = days.maxOf { it.seconds },
        )
    }

    /**
     * Days met in the last [window] days ending today, and the current streak. Today only adds
     * to the streak once met; an unfinished today never breaks it. A day without a goal is
     * passed over: it neither adds to the streak nor breaks it.
     */
    fun consistency(
        todayKey: String,
        totals: Map<String, Long>,
        goals: Map<String, Long>,
        fallbackGoal: Long,
        window: Int = 14,
    ): Consistency {
        val today = LocalDate.parse(todayKey)
        fun stat(day: LocalDate): DayStat {
            val key = day.toString()
            return DayStat(key, totals[key] ?: 0, goalFor(key, goals, fallbackGoal))
        }
        val recent = (0 until window).map { stat(today.minusDays(it.toLong())) }

        var streak = if (recent.firstOrNull()?.met == true) 1 else 0
        // No day before the first logged one can be met, so the walk back ends there.
        val first = totals.keys.minOrNull()?.let(LocalDate::parse) ?: today
        var day = today.minusDays(1)
        while (day >= first) {
            val s = stat(day)
            if (s.met) streak++ else if (s.hasGoal) break
            day = day.minusDays(1)
        }
        return Consistency(recent.count { it.met }, recent.count { it.hasGoal }, window, streak)
    }

    /**
     * Where the week chart draws its goal line: the current goal, or with goals switched off, the
     * goal the shown days had. 0 = no line.
     */
    fun goalLine(days: List<DayStat>, currentGoal: Long): Long {
        val lastGoal = days.lastOrNull { it.hasGoal }?.goalSeconds ?: return 0
        return if (currentGoal > 0) currentGoal else lastGoal
    }

    /** Time per book, all its reads together, most read first. Books with no time still appear, at the end. */
    fun bookTotals(books: List<Book>, sessions: List<Session>, adjustments: List<Adjustment>, nowEpochMs: Long): List<BookTotal> {
        val seconds = HashMap<Long, Long>()
        val days = HashMap<Long, MutableSet<String>>()
        sessions.forEach { s ->
            val id = s.bookId ?: return@forEach
            seconds.merge(id, sessionSeconds(s, nowEpochMs), Long::plus)
            days.getOrPut(id) { HashSet() }.add(s.dayKey)
        }
        adjustments.forEach { a ->
            val id = a.bookId ?: return@forEach
            seconds.merge(id, a.deltaSeconds, Long::plus)
            if (a.deltaSeconds > 0) days.getOrPut(id) { HashSet() }.add(a.dayKey)
        }
        return books
            .map { BookTotal(it, (seconds[it.id] ?: 0).coerceAtLeast(0), days[it.id]?.size ?: 0) }
            .sortedWith(compareByDescending<BookTotal> { it.seconds }.thenByDescending { it.book.createdEpochMs })
    }

    fun goalsMap(goals: List<DailyGoal>): Map<String, Long> = goals.associate { it.dayKey to it.goalSeconds }
}
