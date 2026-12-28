package app.readingclock.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * What a time of day picked for a session means: a clock face says nothing about the date. A time that
 * is shown already changes nothing, so its seconds stay. Kept free of Android so it can be unit-tested.
 */
object PickedTimes {
    private const val HALF_DAY_MS = 12 * 3_600_000L
    private const val DAY_MS = 24 * 3_600_000L

    private fun shows(epochMs: Long, time: LocalTime, zone: ZoneId): Boolean =
        Instant.ofEpochMilli(epochMs).atZone(zone).let { it.hour == time.hour && it.minute == time.minute }

    /** [time] in the reading day [dayKey]. Before the reset hour that is the next morning. */
    fun inDay(dayKey: String, time: LocalTime, zone: ZoneId, resetHour: Int): Long =
        LocalDate.parse(dayKey).plusDays(if (time.hour < resetHour) 1 else 0).atTime(time).atZone(zone).toInstant().toEpochMilli()

    /**
     * A new start for a session of [dayKey] that begins at [current]. One that lies outside its own day, from
     * before the reset hour or the time zone changed, stays near where it is.
     */
    fun start(current: Long, dayKey: String, time: LocalTime, zone: ZoneId, resetHour: Int): Long {
        if (shows(current, time, zone)) return current
        val dayStart = DayRules.dayStartEpochMs(dayKey, zone, resetHour)
        if (current in dayStart until dayStart + DAY_MS) return inDay(dayKey, time, zone, resetHour)
        val date = Instant.ofEpochMilli(current).atZone(zone).toLocalDate()
        return (-1L..1L).map { date.plusDays(it).atTime(time).atZone(zone).toInstant().toEpochMilli() }.minBy { kotlin.math.abs(it - current) }
    }

    /**
     * The end once the start was moved from [before] to [start]. A start after the end takes the end along: the
     * session was at another time, not backwards. It keeps its length, or gets its [usual] one if [end] came
     * before the start already.
     */
    fun endFor(start: Long, before: Long, end: Long, usual: Long): Long =
        if (start <= end) end else start + (if (end >= before) end - before else usual.coerceAtLeast(0))

    /**
     * A new end after [start], also past midnight. A time that would come more than half a day later was
     * meant before the start, and is given as such: the sheet says that it can't be.
     */
    fun end(start: Long, current: Long, time: LocalTime, zone: ZoneId): Long {
        if (shows(current, time, zone)) return current
        if (shows(start, time, zone)) return start
        val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        fun on(plus: Long) = date.plusDays(plus).atTime(time).atZone(zone).toInstant().toEpochMilli()
        val next = if (on(0) >= start) on(0) else on(1)
        return if (next - start <= HALF_DAY_MS) next else if (on(0) < start) on(0) else on(-1)
    }
}
