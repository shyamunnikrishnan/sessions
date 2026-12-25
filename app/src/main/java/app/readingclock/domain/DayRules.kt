package app.readingclock.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Rules for which reading day a moment belongs to.
 *
 * A reading day runs from the reset hour (default 4:00 AM) to the same hour the next morning,
 * so reading at 1:00 AM counts for the evening before. A session belongs to the day it started
 * in and is never split.
 */
object DayRules {

    /** The `YYYY-MM-DD` key of the reading day that [epochMs] falls in. */
    fun dayKey(epochMs: Long, zone: ZoneId, resetHour: Int): String =
        Instant.ofEpochMilli(epochMs)
            .atZone(zone)
            .minusHours(resetHour.toLong())
            .toLocalDate()
            .toString()

    /** When the reading day [dayKey] starts, in epoch milliseconds. */
    fun dayStartEpochMs(dayKey: String, zone: ZoneId, resetHour: Int): Long =
        LocalDate.parse(dayKey)
            .atStartOfDay(zone)
            .plusHours(resetHour.toLong())
            .toInstant()
            .toEpochMilli()

    /**
     * The adjustment to store when the user taps ±step.
     *
     * The day's total never goes below zero: a −30s tap with 10s logged stores −10s, and a tap
     * with nothing logged stores nothing (returns 0).
     */
    fun clampAdjustment(rawReadSeconds: Long, deltaSeconds: Long): Long {
        if (deltaSeconds >= 0) return deltaSeconds
        val available = rawReadSeconds.coerceAtLeast(0)
        return if (available + deltaSeconds < 0) -available else deltaSeconds
    }
}
