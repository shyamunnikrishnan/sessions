package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test

class BookLogTest {
    private fun session(id: Long, day: Int, start: Long, book: Long? = 1, read: Long? = null, end: Long? = start + 60_000) =
        Session(id, "2026-12-%02d".format(day), book, start, end, null, read)

    private fun adjustment(id: Long, day: Int, created: Long, book: Long? = 1, read: Long? = null) =
        Adjustment(id, "2026-12-%02d".format(day), book, 600, created, readId = read)

    @Test fun `one read of one book, newest first`() {
        val a = session(1, 3, 3_000)
        val b = session(2, 3, 3_500)
        val running = session(3, 9, 9_000, end = null)
        val sessions = listOf(running, a, b, session(4, 5, 5_000, book = 2), session(5, 5, 5_000, book = null), session(6, 1, 1_000, read = 7))
        assertEquals(listOf(running, b, a), BookLog.of(1, null, sessions, emptyList()))
        assertEquals(listOf(sessions.last()), BookLog.of(1, 7, sessions, emptyList()))
        assertEquals(emptyList<Any>(), BookLog.of(3, null, sessions, emptyList()))
    }

    @Test fun `time added by hand stands with its day, whenever it was typed`() {
        val s = listOf(session(1, 3, 3_000), session(2, 5, 5_000))
        val late = adjustment(1, 3, 9_000)
        val other = adjustment(2, 3, 3_200, book = 2)
        assertEquals(listOf(s[1], late, s[0]), BookLog.of(1, null, s, listOf(late, other, adjustment(3, 3, 3_300, read = 7))))
    }

    @Test fun `counts say what the list holds`() {
        val s = session(1, 3, 3_000)
        val a = adjustment(1, 3, 3_000)
        assertEquals("1 session", BookLog.counted(listOf(s)))
        assertEquals("2 sessions · 1 adjustment", BookLog.counted(listOf(s, a, s)))
        assertEquals("2 adjustments", BookLog.counted(listOf(a, a)))
    }
}
