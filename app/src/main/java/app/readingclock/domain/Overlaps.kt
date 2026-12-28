package app.readingclock.domain

import app.readingclock.data.Session

/**
 * Nobody reads twice at the same time: what is logged or edited by hand may not overlap another session,
 * of whatever book, nor the one still running. Overlaps that are there already stay until they are
 * edited, and may get smaller. Kept free of Android so it can be unit-tested.
 */
object Overlaps {
    private const val MINUTE = 60_000L

    /** How long two stretches of time share. Null for an end is a session still running at [now]. */
    private fun shared(aStart: Long, aEnd: Long?, bStart: Long, bEnd: Long?, now: Long): Long =
        (minOf(aEnd ?: now, bEnd ?: now) - maxOf(aStart, bStart)).coerceAtLeast(0)

    /**
     * The session that [start] to [end] would overlap, or null. [before] is the session being edited, as
     * it is stored: it may keep the time it shares with others, but not share more.
     */
    fun find(sessions: List<Session>, start: Long, end: Long?, now: Long, before: Session? = null): Session? =
        sessions.filter { it.id != before?.id }.sortedBy { it.startEpochMs }.firstOrNull { other ->
            val was = if (before == null) 0 else shared(before.startEpochMs, before.endEpochMs, other.startEpochMs, other.endEpochMs, now)
            shared(start, end, other.startEpochMs, other.endEpochMs, now) > was
        }

    /**
     * [start] and [end] as picked, moved by seconds to where another session ends or begins in the same
     * minute: times are picked and shown in whole minutes, but the clock stops at any second.
     */
    fun settled(sessions: List<Session>, start: Long, end: Long?, except: Long? = null): Pair<Long, Long?> {
        val others = sessions.filter { it.id != except }
        fun minute(ms: Long) = Math.floorDiv(ms, MINUTE)
        val from = others.mapNotNull { it.endEpochMs }.filter { it > start && minute(it) == minute(start) }.maxOrNull() ?: start
        val to = end?.let { e -> (others.map { it.startEpochMs }.filter { it < e && minute(it) == minute(e) }.minOrNull() ?: e).coerceAtLeast(from) }
        return from to to
    }

    /** The start of the last free stretch of [length] between [dayStart] and [now], or null when there is none. */
    fun free(sessions: List<Session>, dayStart: Long, now: Long, length: Long): Long? {
        var end = now
        sessions.filter { it.startEpochMs < now && (it.endEpochMs ?: now) > dayStart }.sortedByDescending { it.endEpochMs ?: now }.forEach { s ->
            if (end - (s.endEpochMs ?: now) >= length) return end - length
            end = minOf(end, s.startEpochMs)
        }
        return (end - length).takeIf { it >= dayStart }
    }

    /**
     * Where a session to log on the reading day from [dayStart] to [dayEnd] begins, before anything is picked: at
     * the last free stretch of [length] up to now or, on an earlier day, up to [evening], when most reading is done.
     */
    fun opening(sessions: List<Session>, dayStart: Long, dayEnd: Long, evening: Long, now: Long, length: Long): Long {
        val limit = minOf(now, dayEnd)
        return free(sessions, dayStart, if (now < dayEnd) now else minOf(evening, limit), length)
            ?: free(sessions, dayStart, limit, length)
            ?: (limit - length).coerceAtLeast(dayStart)
    }
}
