package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FinishDayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(day: String, hour: Int) = LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val today = "2027-01-02"
    private val book = Book(1, "Emma", spineColor = "#000000", status = BookStatus.FINISHED, createdEpochMs = at("2026-12-20", 9), finishedEpochMs = at(today, 10))
    private fun read(day: String, readId: Long? = null, bookId: Long = 1) = Session(0, day, bookId, at(day, 21), at(day, 22), readId = readId)
    private fun range(b: Book = book, readId: Long? = null, past: List<PastRead> = emptyList(), sessions: List<Session> = emptyList(), extra: List<Adjustment> = emptyList()) =
        FinishDay.range(b, readId, past, sessions, extra, today, zone, 4)?.let { "${it.start}..${it.endInclusive}" }

    @Test fun `from the last day it was read to today`() {
        val sessions = listOf(read("2026-12-28"), read("2026-12-31"), read("2027-01-01", bookId = 2))
        assertEquals("2026-12-31..2027-01-02", range(sessions = sessions))
        assertEquals("2027-01-01..2027-01-02", range(sessions = sessions, extra = listOf(Adjustment(1, "2027-01-01", 1, 60, 0))))
        assertEquals("the day alone", "2027-01-02..2027-01-02", range(sessions = listOf(read(today))))
        assertEquals("a clock that was ahead", "2027-01-05..2027-01-05", range(sessions = listOf(read("2027-01-05"))))
    }

    @Test fun `any past day without a session`() = assertEquals("1971-01-01..2027-01-02", range())

    @Test fun `an earlier read ends before the next begins`() {
        val past = listOf(PastRead(7, 1, at("2026-03-01", 9), at("2026-03-20", 9)))
        val sessions = listOf(read("2026-03-15", readId = 7), read("2026-12-31"))
        assertEquals("2026-03-15..2026-12-20", range(readId = 7, past = past, sessions = sessions))
        assertEquals("2026-12-31..2027-01-02", range(past = past, sessions = sessions))
        assertEquals("also while it is read again", "2026-03-15..2026-12-20", range(book.copy(status = BookStatus.READING, finishedEpochMs = null), 7, past, sessions))
    }

    @Test fun `nothing for a read that isn't finished or isn't there`() {
        assertNull(range(book.copy(status = BookStatus.READING, finishedEpochMs = null)))
        assertNull(range(book.copy(status = BookStatus.ARCHIVED)))
        assertNull(range(readId = 9))
    }

    @Test fun `it is stored as noon, but never in the future`() {
        val now = at(today, 9)
        assertEquals(at("2026-12-31", 12), FinishDay.epochMs(LocalDate.parse("2026-12-31"), zone, now))
        assertEquals(now, FinishDay.epochMs(LocalDate.parse(today), zone, now))
        // Eight hours west, or with another reset hour, it is still that day.
        assertEquals("2026-12-31", DayRules.dayKey(at("2026-12-31", 12), ZoneId.of("Europe/London"), 5))
    }
}
