package app.readingclock.widget

import java.time.DayOfWeek
import java.time.LocalDate

/** How one day's bar is drawn. */
enum class BarKind {
    /** 0m: a 4dp dot in ring_track. */
    EMPTY,

    /** Some reading, goal not met: accent at 35% over ring_track. */
    PARTIAL,

    /** Some reading on a day without a goal, neither met nor partial: accent at 60% over ring_track. */
    NO_GOAL,

    /** Goal met: accent at 80%. */
    MET,

    /** Today, with some reading: full accent. */
    TODAY,
}

data class DayBar(
    val dayKey: String,
    /** One-letter weekday, e.g. "W". */
    val letter: String,
    val readMs: Long,
    val goalMs: Long,
    val isToday: Boolean,
) {
    val goalMet: Boolean get() = goalMs > 0 && readMs >= goalMs

    /** Whole minutes, the unit the bars bitmap is dirty-checked on. */
    val minutes: Long get() = readMs / 60_000

    val kind: BarKind
        get() = when {
            readMs < 60_000 -> BarKind.EMPTY
            isToday -> BarKind.TODAY
            goalMs <= 0 -> BarKind.NO_GOAL
            goalMet -> BarKind.MET
            else -> BarKind.PARTIAL
        }
}

/** The last seven reading days, today last. Pure. */
data class WeekStats(val days: List<DayBar>, val todayGoalMs: Long) {

    val totalMs: Long get() = days.sumOf { it.readMs }
    val goalsMet: Int get() = days.count { it.goalMet }
    val averageMs: Long get() = if (days.isEmpty()) 0 else totalMs / days.size
    val best: DayBar? get() = days.filter { it.minutes > 0 }.maxByOrNull { it.readMs }

    /** Reading at the top of the strip: the goal or the longest day. Without a goal, at least an hour. */
    val scaleMs: Long get() = maxOf(if (todayGoalMs > 0) todayGoalMs else 3_600_000L, days.maxOf { it.readMs })

    /** Everything the bars bitmap depends on, at minute precision. */
    val barsKey: List<Any> get() = days.map { "${it.minutes}:${it.kind}" } + todayGoalMs / 60_000

    companion object {
        const val DAYS = 7

        /** The seven day keys ending at [todayKey], oldest first. */
        fun dayKeys(todayKey: String): List<String> {
            val today = LocalDate.parse(todayKey)
            return (DAYS - 1 downTo 0).map { today.minusDays(it.toLong()).toString() }
        }

        /**
         * Builds the week from per-day totals. [readMsByDay] holds days with reading, [goalMsByDay]
         * the goal each day had (0 = none); other days use [defaultGoalMs]. Totals never go below zero.
         */
        fun build(
            todayKey: String,
            readMsByDay: Map<String, Long>,
            goalMsByDay: Map<String, Long>,
            defaultGoalMs: Long,
            todayGoalMs: Long,
        ): WeekStats {
            val days = dayKeys(todayKey).map { key ->
                val isToday = key == todayKey
                DayBar(
                    dayKey = key,
                    letter = letter(LocalDate.parse(key).dayOfWeek),
                    readMs = (readMsByDay[key] ?: 0L).coerceAtLeast(0),
                    goalMs = if (isToday) todayGoalMs else goalMsByDay[key] ?: defaultGoalMs,
                    isToday = isToday,
                )
            }
            return WeekStats(days, todayGoalMs)
        }

        fun letter(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "M"
            DayOfWeek.TUESDAY -> "T"
            DayOfWeek.WEDNESDAY -> "W"
            DayOfWeek.THURSDAY -> "T"
            DayOfWeek.FRIDAY -> "F"
            DayOfWeek.SATURDAY -> "S"
            DayOfWeek.SUNDAY -> "S"
        }

        /** "12h 04m", or "45m" under an hour. */
        fun formatTotal(ms: Long): String {
            val minutes = ms.coerceAtLeast(0) / 60_000
            val h = minutes / 60
            val m = minutes % 60
            return if (h > 0) "%dh %02dm".format(h, m) else "${m}m"
        }
    }
}
