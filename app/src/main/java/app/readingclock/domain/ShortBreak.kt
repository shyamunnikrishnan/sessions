package app.readingclock.domain

import app.readingclock.data.Session

/** Play soon after a pause goes on with the same session: the doorbell is no reason for a second one. */
object ShortBreak {
    /**
     * [last], the session that began last, running again at [atEpochMs] with the break taken out, or null when a new
     * one begins: longer than [mostMinutes] ago, with 0 always, another book, read or reading day, or a page was noted, which says that this
     * reading is done. A clock set back meanwhile also begins a new one.
     */
    fun resumed(last: Session?, activeBookId: Long?, dayKey: String, atEpochMs: Long, mostMinutes: Int): Session? {
        val end = last?.endEpochMs ?: return null
        val same = last.bookId == activeBookId && last.readId == null && last.dayKey == dayKey
        if (!same || last.endPage != null || mostMinutes <= 0 || atEpochMs - end !in 0..mostMinutes * 60_000L) return null
        // Whole seconds, rounded down: the clock goes on from where it stood, or a moment later.
        return last.copy(endEpochMs = null, pausedSeconds = last.pausedSeconds + (atEpochMs - end) / 1000)
    }
}
