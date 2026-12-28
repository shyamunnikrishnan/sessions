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

    /**
     * "Page 100 – 120" for every session of one read with a page noted, and "Page 120 – ?" or "Page ? – 30"
     * for those in [PageTrail.toFill]. When a page was noted for several sessions together, the first says where
     * they began, "Page 100 – ?", the last where they ended, "Page ? – 120", and those between them nothing.
     * Sessions under a minute don't count as several: a tap on the clock taken back at once.
     */
    fun pages(trail: PageTrail): Map<Long, String> {
        val pages = HashMap<Long, String>()
        trail.reached.forEach { r -> r.session.endPage?.let { pages[r.session.id] = "Page $it" } }
        trail.noted.filter { it.from < it.to }.forEach { n ->
            val first = n.sessions.dropLast(1).firstOrNull { it.lengthMs() >= 60_000 }
            if (first != null) pages[first.id] = "Page ${n.from} – ?"
            pages[n.sessions.last().id] = "Page ${if (first == null) n.from else "?"} – ${n.to}"
        }
        trail.toFill.forEach { w -> w.sessions.forEach { pages[it.id] = "Page ${w.from ?: "?"} – ${if (w.from == null) w.to else "?"}" } }
        return pages
    }

    /** "26 sessions", "1 session · 2 adjustments": the list is longer than the number of sessions when time was added by hand. */
    fun counted(entries: List<Any>): String {
        fun some(n: Int, one: String) = if (n == 0) null else if (n == 1) "1 $one" else "$n ${one}s"
        return listOfNotNull(some(entries.count { it is Session }, "session"), some(entries.count { it is Adjustment }, "adjustment")).joinToString(" · ")
    }
}
