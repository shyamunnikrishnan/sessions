package app.readingclock.domain

import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortBreakTest {
    private val minute = 60_000L
    private val day = "2026-12-29"
    private val last = Session(4, day, 1, 0, 30 * minute, fromPage = 12, adjustedSeconds = -30)
    private fun resumed(after: Long, s: Session? = last, book: Long? = 1, today: String = day, most: Int = 5) = ShortBreak.resumed(s, book, today, 30 * minute + after, most)

    @Test fun `within five minutes the session goes on, without the break`() {
        assertEquals(last.copy(endEpochMs = null, pausedSeconds = 90), resumed(90 * 1000L + 999))
        assertEquals(300L, resumed(5 * minute)?.pausedSeconds)
        assertEquals(0L, resumed(0)?.pausedSeconds)
        assertNull(resumed(5 * minute + 1))
        // Another break adds up, and the length never jumps.
        val again = resumed(2 * minute, last.copy(pausedSeconds = 60))!!
        assertEquals(180L, again.pausedSeconds)
        assertEquals(last.copy(pausedSeconds = 60).lengthMs(), again.lengthMs(32 * minute))
    }

    @Test fun `a new one begins`() {
        assertNull("a page was noted: that reading is done", resumed(minute, last.copy(endPage = 40)))
        assertNull("another book", resumed(minute, book = 2))
        assertNull("no book", resumed(minute, book = null))
        assertNull("an earlier read", resumed(minute, last.copy(readId = 3)))
        assertNull("another reading day", resumed(minute, today = "2026-12-30"))
        assertNull("the clock was set back", resumed(-1))
        assertNull("switched off", resumed(0, most = 0))
        assertNull("longer than was set", resumed(2 * minute + 1, most = 2))
        assertNull("it still runs", resumed(minute, last.copy(endEpochMs = null)))
        assertNull(resumed(minute, null))
        assertEquals("no book, twice", 4L, resumed(minute, last.copy(bookId = null), book = null)?.id)
    }
}
