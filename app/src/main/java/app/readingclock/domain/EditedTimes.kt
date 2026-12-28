package app.readingclock.domain

import app.readingclock.data.Session

/**
 * The times an edited session is stored with. Kept free of Android so it can be unit-tested.
 *
 * A session keeps the reading day it was stored with, but when that day began is worked out from the
 * reset hour and the time zone of now. After a later reset hour, or a flight west, the session can lie
 * before the start of its own day. That is no reason to move it: a time that wasn't changed stays.
 */
object EditedTimes {
    /**
     * [start] and [end] as picked for [stored], kept between [dayStart] and [now]. The end is null for a
     * running session. The start may go back as far as it already was, if that is before [dayStart].
     */
    fun of(stored: Session, start: Long, end: Long?, dayStart: Long, now: Long): Pair<Long, Long?> {
        val from = if (start == stored.startEpochMs) start else start.coerceIn(minOf(dayStart, stored.startEpochMs, now), now)
        if (stored.endEpochMs == null) return from to null
        val to = end ?: stored.endEpochMs
        return from to if (to == stored.endEpochMs && to >= from) to else to.coerceIn(from, maxOf(from, now))
    }
}
