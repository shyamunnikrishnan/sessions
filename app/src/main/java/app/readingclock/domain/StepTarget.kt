package app.readingclock.domain

import app.readingclock.data.Session

/** Which session −30s and +30s change. The buttons and the clock ask the same rule, so they can't disagree. */
object StepTarget {
    /**
     * The one running, else the last one of the day shown, [ofDay], as long as its book is still the one chosen
     * and it is of the latest read. Null when there is none: then the buttons are grey, since the time would
     * land on reading it has nothing to do with.
     */
    fun of(ofDay: List<Session>, activeBookId: Long?): Session? =
        ofDay.firstOrNull { it.endEpochMs == null }
            ?: ofDay.maxByOrNull { it.startEpochMs }?.takeIf { it.bookId == activeBookId && it.readId == null }

    /** What to add to [target] for a tap: all of [deltaSeconds], or as much as can be taken off it and the day. */
    fun change(target: Session, deltaSeconds: Long, dayReadMs: Long, nowEpochMs: Long): Long =
        DayRules.clampAdjustment(minOf(target.lengthMs(nowEpochMs), dayReadMs) / 1000, deltaSeconds)
}
