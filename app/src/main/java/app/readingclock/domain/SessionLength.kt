package app.readingclock.domain

import app.readingclock.data.Session

/**
 * How long a session is: from its start to its end, without short breaks, with what was added or taken off by hand,
 * and never less than nothing. Everything that asks how long goes through here (the two sums in SessionDao do the
 * same). What asks when, such as the times of day or whether two sessions overlap, goes by the start and end alone.
 */
fun Session.lengthMs(nowEpochMs: Long): Long =
    ((endEpochMs ?: nowEpochMs) - startEpochMs + (adjustedSeconds - pausedSeconds) * 1000).coerceAtLeast(0)

/** Of a finished session; nothing for one still running. */
internal fun Session.lengthMs(): Long = if (endEpochMs == null) 0 else lengthMs(endEpochMs)

/** With no more breaks, and no more taken off by hand, than fit between its start and end. */
internal fun Session.fitted(nowEpochMs: Long): Session {
    val seconds = ((endEpochMs ?: nowEpochMs) - startEpochMs).coerceAtLeast(0) / 1000
    val paused = pausedSeconds.coerceIn(0, seconds)
    return copy(pausedSeconds = paused, adjustedSeconds = adjustedSeconds.coerceAtLeast(paused - seconds))
}
