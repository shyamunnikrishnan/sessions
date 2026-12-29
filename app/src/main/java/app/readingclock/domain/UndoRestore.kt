package app.readingclock.domain

import java.util.concurrent.TimeUnit

/** How long a restore can be undone. */
object UndoRestore {
    private val WEEK_MS = TimeUnit.DAYS.toMillis(7)

    /** Until when, if what was there before was kept at [keptEpochMs]. */
    fun until(keptEpochMs: Long): Long = keptEpochMs + WEEK_MS

    /** Whether that is over. A clock that was put back since only makes it later: too long is better than too short. */
    fun over(keptEpochMs: Long, nowEpochMs: Long): Boolean = nowEpochMs >= until(keptEpochMs)
}
