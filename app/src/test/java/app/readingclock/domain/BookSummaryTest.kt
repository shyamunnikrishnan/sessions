package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class BookSummaryTest {
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun session(day: Int, minutes: Int?, page: Int? = null, bookId: Long? = 1) = Session(
        id = day.toLong(), dayKey = "2026-12-%02d".format(day), bookId = bookId, startEpochMs = at(day, 10),
        endEpochMs = minutes?.let { at(day, 10) + it * 60_000L }, endPage = page,
    )

    private fun book(total: Int? = null, status: String = BookStatus.FINISHED, finished: Long? = at(20, 12), start: Int? = null) =
        Book(1, "Emma", spineColor = "#A94F35", createdEpochMs = 0, status = status, finishedEpochMs = finished, totalPages = total, startPage = start)

    private fun of(book: Book, sessions: List<Session>, adjustments: List<Adjustment> = emptyList(), now: Long = at(21, 0)) =
        BookSummary.of(book, sessions, adjustments, ZoneOffset.UTC, 4, now)

    @Test fun `adds up time, sessions and days of this book only`() {
        val sessions = listOf(session(3, 30), session(3, 30).copy(id = 99), session(7, 60), session(8, 600, bookId = 2), session(9, 600, bookId = null))
        val added = listOf(Adjustment(1, "2026-12-01", 1, 600, 0), Adjustment(2, "2026-12-02", 2, 600, 0))
        assertEquals(
            BookSummary(2 * 3600 + 600, sessions = 3, days = 3, firstDay = "2026-12-01", lastDay = "2026-12-20", finished = true, pagesPerHour = null, averageSessionSeconds = 2400),
            of(book(), sessions, added),
        )
    }

    @Test fun `finishing after midnight belongs to the reading day before`() {
        assertEquals("2026-12-19", of(book(finished = at(20, 2)), listOf(session(3, 30)))!!.lastDay)
    }

    @Test fun `an archived book shows when it was last read`() {
        val s = of(book(status = BookStatus.ARCHIVED, finished = null), listOf(session(3, 30), session(7, 60)))!!
        assertEquals("2026-12-07", s.lastDay)
        assertEquals(false, s.finished)
    }

    @Test fun `no time, no summary`() {
        assertNull(of(book(), emptyList()))
        assertNull(of(book(), listOf(session(3, 30, bookId = 2))))
        assertNull(of(book(), listOf(session(3, 10)), listOf(Adjustment(1, "2026-12-03", 1, -600, 0))))
    }

    @Test fun `a session still running counts up to now`() {
        assertEquals(1800L, of(book(), listOf(session(3, null)), now = at(3, 10, 30))!!.seconds)
    }

    @Test fun `a finished book was read to its last page`() {
        // Never noted: pages 1 to 301 in 10 hours.
        assertEquals(30, of(book(total = 301), listOf(session(3, 600)))!!.pagesPerHour)
        // Begun later in the book.
        assertEquals(20, of(book(total = 301, start = 101), listOf(session(3, 600)))!!.pagesPerHour)
    }

    /** Seen on the emulator as 1292 pages an hour. */
    @Test fun `pages not timed after the last note don't count`() {
        assertEquals(64, of(book(total = 700, start = 50), listOf(session(3, 30, 82), session(4, 1)))!!.pagesPerHour)
    }

    @Test fun `a guess too fast to be reading is left out`() {
        assertNull(of(book(total = 700), listOf(session(3, 30)))!!.pagesPerHour)
    }

    @Test fun `pages skipped at the end don't speed up the pace`() {
        assertEquals(30, of(book(total = 400), listOf(session(3, 600, 301)))!!.pagesPerHour)
    }

    @Test fun `an archived book's pace stops at the last noted page`() {
        val archived = book(total = 301, status = BookStatus.ARCHIVED)
        assertNull(of(archived, listOf(session(3, 600)))!!.pagesPerHour)
        assertEquals(30, of(archived, listOf(session(3, 300, 151), session(4, 300)))!!.pagesPerHour)
    }

    @Test fun `too little noted reading gives no pace`() {
        assertNull(of(book(total = 301), listOf(session(3, 19)))!!.pagesPerHour)
        assertNull(of(book(), listOf(session(3, 600)))!!.pagesPerHour)
    }
}
