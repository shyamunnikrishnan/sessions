package app.readingclock.domain

import app.readingclock.data.Session
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** When reading happens. Only sessions count: an adjustment has a length but no time of day. */
object TimeOfDay {
    /** Fewer sessions than this say little about a habit. */
    const val MIN_SESSIONS = 5

    /** Seconds read in each hour of the clock, 0 to 23. A session is split over the hours it covers. */
    fun byHour(sessions: List<Session>, zone: ZoneId, nowEpochMs: Long): List<Long> {
        val ms = LongArray(24)
        sessions.forEach { s ->
            val end = s.endEpochMs ?: nowEpochMs
            var from = s.startEpochMs
            while (from < end) {
                val local = Instant.ofEpochMilli(from).atZone(zone)
                // The next full hour of the clock, which is not always one of the epoch: India is 5:30 ahead.
                val next = local.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                // Never standing still: where clocks go back by half an hour, that hour can lie behind.
                val to = minOf(end, if (next > from) next else from + 60_000)
                ms[local.hour] += to - from
                from = to
            }
        }
        return ms.map { it / 1000 }
    }

    /** [byHour], or an empty list when there are too few [sessions] to show. */
    fun shown(sessions: List<Session>, zone: ZoneId, nowEpochMs: Long): List<Long> =
        if (sessions.size < MIN_SESSIONS) emptyList() else byHour(sessions, zone, nowEpochMs).takeIf { h -> h.any { it > 0 } }.orEmpty()
}
