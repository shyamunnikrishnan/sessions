package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverlapsTest {
    /** A session from minute [from] to minute [to], or still running. */
    private fun session(id: Long, from: Int, to: Int?, bookId: Long? = 1) =
        Session(id, "2026-12-26", bookId, from * 60_000L, to?.let { it * 60_000L })

    private val now = 1000 * 60_000L
    private fun find(all: List<Session>, from: Int, to: Int?, before: Session? = null) =
        Overlaps.find(all, from * 60_000L, to?.let { it * 60_000L }, now, before)?.id

    private val two = listOf(session(1, 100, 123), session(2, 200, 230, bookId = null))

    @Test fun `any book, the same book or none`() {
        assertEquals(1L, find(two, 110, 150))
        assertEquals(1L, find(two, 90, 101))
        assertEquals(1L, find(two, 110, 112))
        assertEquals(1L, find(two, 50, 500))
        assertEquals(2L, find(two, 150, 201))
    }

    @Test fun `touching ends are fine`() {
        assertNull(find(two, 123, 200))
        assertNull(find(two, 50, 100))
        assertNull(find(two, 230, 1000))
    }

    @Test fun `the clock that is running counts up to now`() {
        val running = session(3, 900, null)
        assertEquals(3L, find(two + running, 950, 960))
        assertNull(find(two + running, 850, 900))
        // Its own start can't go into another session either.
        assertEquals(2L, find(two + running, 229, null, before = running))
        assertNull(find(two + running, 230, null, before = running))
    }

    @Test fun `an overlap that is there already may stay or get smaller`() {
        val old = listOf(session(1, 100, 160), session(2, 150, 200), session(3, 210, 250))
        assertNull(find(old, 150, 200, before = old[1]))
        assertNull(find(old, 155, 200, before = old[1]))
        assertNull(find(old, 150, 180, before = old[1]))
        assertEquals(1L, find(old, 149, 200, before = old[1]))
        // Less with one is no licence for another.
        assertEquals(3L, find(old, 165, 215, before = old[1]))
        assertNull(find(old, 300, 310, before = old[1]))
    }

    @Test fun `seconds nobody sees are no overlap`() {
        // The clock stopped at 12:23:40, and 12:23 was picked.
        val s = listOf(Session(1, "", 1, 100 * 60_000L, 123 * 60_000L + 40_000), Session(2, "", 1, 150 * 60_000L + 5_000, 160 * 60_000L))
        val (from, to) = Overlaps.settled(s, 123 * 60_000L, 150 * 60_000L + 30_000)
        assertEquals(listOf(123 * 60_000L + 40_000, 150 * 60_000L + 5_000), listOf(from, to))
        assertNull(Overlaps.find(s, from, to, now))
        assertEquals(122 * 60_000L to 151 * 60_000L, Overlaps.settled(s, 122 * 60_000L, 151 * 60_000L))
        assertEquals(123 * 60_000L to null, Overlaps.settled(s, 123 * 60_000L, null, except = 1))
    }

    @Test fun `a free half hour to begin with`() {
        fun free(all: List<Session>, day: Int = 0) = Overlaps.free(all, day * 60_000L, now, 30 * 60_000L)?.let { it / 60_000 }
        assertEquals(970L, free(two))
        assertEquals(930L, free(two + session(3, 960, 990)))
        assertEquals(870L, free(two + session(3, 900, null)))
        assertEquals(870L, free(listOf(session(3, 940, 1000), session(4, 900, 925))))
        assertNull(free(listOf(session(3, 100, 990)), day = 80))
        assertNull(free(emptyList(), day = 990))
        // One long session around a short one.
        assertEquals(70L, free(listOf(session(3, 100, 1000), session(4, 200, 210))))
    }
}
