package app.readingclock.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.floor

/** How many of the last pages read a pace is taken from; null for all of them. */
enum class PaceFrom(val pages: Int?) { LAST_50(50), LAST_100(100), LAST_200(200), ALL(null) }

/** Whose reading time a finish date goes by: this book's, all reading as if it went to this book, or hours the user picks. */
enum class TimeBasis { BOOK, ALL, CUSTOM }

/** The days reading time is averaged over. */
enum class TimeSpan(val days: Int, val label: String) { FOUR_WEEKS(28, "last 4 weeks"), SEVEN_DAYS(7, "last 7 days") }

/** Reading time an average day. */
data class DailyTime(val seconds: Double) {
    val weekSeconds: Long get() = Math.round(seconds * 7)

    companion object {
        /**
         * From [totals], the seconds read on each reading day. The days before the first one read don't
         * count, so a book begun last week is not averaged over four. Nor does today until something has
         * been read on it. Null when nothing was read in the [span].
         */
        fun recent(totals: Map<String, Long>, todayKey: String, span: TimeSpan): DailyTime? {
            val first = totals.filterValues { it > 0 }.keys.minOrNull()?.let(LocalDate::parse) ?: return null
            val today = LocalDate.parse(todayKey)
            val last = if ((totals[todayKey] ?: 0) > 0) today else today.minusDays(1)
            val from = maxOf(first, last.minusDays(span.days - 1L))
            val days = (0..ChronoUnit.DAYS.between(from, last)).map { (totals[from.plusDays(it).toString()] ?: 0).coerceAtLeast(0) }
            if (days.sum() <= 0) return null
            return DailyTime(days.average())
        }
    }
}

/** When a book will be finished. [days] is how far off that is, counted in average days of reading. */
data class Finish(val day: LocalDate, val days: Double)

/** Finish dates, kept free of Android so they can be unit-tested. */
object Projection {
    /** Further away than this, a date says nothing. */
    const val MAX_DAYS = 365.0

    /**
     * The reading a day it takes to finish on [by], today and that day included, rounded up to 5
     * minutes. Null for a day that is over.
     */
    fun secondsADay(secondsLeft: Long, by: LocalDate, today: LocalDate): Long? {
        val days = ChronoUnit.DAYS.between(today, by) + 1
        if (days < 1) return null
        val step = days * 300
        return (secondsLeft + step - 1) / step * 300
    }

    /**
     * Null when it is more than [MAX_DAYS] away. [hours] is when the user usually reads
     * ([TimeOfDay.shown]), or empty when that isn't known: it says how much of today's reading is still
     * to come. When it isn't known, today is over once something was read on it ([readToday]).
     */
    fun finish(secondsLeft: Long, daily: DailyTime, hours: List<Long>, readToday: Boolean, nowEpochMs: Long, zone: ZoneId, resetHour: Int): Finish? {
        if (daily.seconds <= 0) return null
        val days = secondsLeft / daily.seconds
        if (days > MAX_DAYS) return null
        val today = LocalDate.parse(DayRules.dayKey(nowEpochMs, zone, resetHour))
        val clock = Instant.ofEpochMilli(nowEpochMs).atZone(zone)
        val order = (0 until 24).map { (it + resetHour) % 24 }
        val total = hours.sum().toDouble()
        val doneToday = if (total <= 0) (if (readToday) 1.0 else 0.0) else {
            val passed = order.indexOf(clock.hour)
            (order.take(passed).sumOf { hours[it] } + hours[clock.hour] * clock.minute / 60.0) / total
        }
        // A little less than whole, so that what is left at the end of a day is still read on it.
        return Finish(today.plusDays(floor(doneToday + days - 1e-9).toLong().coerceAtLeast(0)), days)
    }
}
