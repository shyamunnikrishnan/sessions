package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Session

/** What was logged for one read of a book. Kept free of Android so it can be unit-tested. */
object BookLog {
    /** The sessions and adjustments of the read, newest first by reading day, then by time. [readId] null is the latest read. */
    fun of(bookId: Long, readId: Long?, sessions: List<Session>, adjustments: List<Adjustment>): List<Any> {
        class Entry(val day: String, val ms: Long, val what: Any)
        return (sessions.filter { it.isOf(bookId, readId) }.map { Entry(it.dayKey, it.startEpochMs, it) } +
            adjustments.filter { it.isOf(bookId, readId) }.map { Entry(it.dayKey, it.createdEpochMs, it) })
            .sortedWith(compareByDescending<Entry> { it.day }.thenByDescending { it.ms })
            .map { it.what }
    }

    /** "26 sessions", "1 session · 2 adjustments": the list is longer than the number of sessions when time was added by hand. */
    fun counted(entries: List<Any>): String {
        fun some(n: Int, one: String) = if (n == 0) null else if (n == 1) "1 $one" else "$n ${one}s"
        return listOfNotNull(some(entries.count { it is Session }, "session"), some(entries.count { it is Adjustment }, "adjustment")).joinToString(" · ")
    }
}
