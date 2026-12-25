package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Test

class BookTimeTest {
    private val closed = Session(id = 1, dayKey = "2026-12-01", bookId = 1, startEpochMs = 0, endEpochMs = 100_000)
    private val running = Session(id = 2, dayKey = "2026-12-01", bookId = 1, startEpochMs = 200_000)
    private fun adjust(seconds: Long) =
        Adjustment(dayKey = "2026-12-01", bookId = 1, deltaSeconds = seconds, createdEpochMs = 0)

    @Test fun `running session is added on top of the closed total`() {
        val base = BookTime.closedSeconds(listOf(closed, running), listOf(adjust(30)))
        assertEquals(mapOf(1L to 130L), base)
        assertEquals(mapOf(1L to 135L), BookTime.totals(base, running, 205_000))
        assertEquals(mapOf(1L to 130L), BookTime.totals(base, null, 205_000))
    }

    @Test fun `time taken off counts against the running session, never below zero`() {
        val base = BookTime.closedSeconds(listOf(running), listOf(adjust(-30)))
        assertEquals(mapOf(1L to 0L), BookTime.totals(base, running, 210_000))
        assertEquals(mapOf(1L to 20L), BookTime.totals(base, running, 250_000))
    }

    @Test fun `unassigned time belongs to no book`() {
        val base = BookTime.closedSeconds(listOf(closed.copy(bookId = null)), listOf(adjust(30).copy(bookId = null)))
        assertEquals(emptyMap<Long, Long>(), BookTime.totals(base, running.copy(bookId = null), 250_000))
    }
}
