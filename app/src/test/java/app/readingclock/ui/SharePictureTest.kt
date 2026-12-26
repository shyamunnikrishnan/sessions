package app.readingclock.ui

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.domain.BookSummary
import app.readingclock.domain.History
import app.readingclock.domain.Pages
import app.readingclock.domain.ReadSummary
import app.readingclock.domain.Reads
import app.readingclock.domain.Reports
import app.readingclock.domain.Stats
import app.readingclock.ui.share.SharePicture
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharePictureTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = "2026-12-25"

    private fun at(day: String, hour: Int) = LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun session(id: Long, day: String, minutes: Long, book: Long? = 1) = Session(id, day, book, at(day, 12), at(day, 12) + minutes * 60_000)
    private fun book(id: Long, finished: String? = null, author: String = "", pages: Int? = null, title: String = "Book $id") = Book(
        id, title, author, spineColor = "#A94F35", status = if (finished != null) BookStatus.FINISHED else BookStatus.READING,
        createdEpochMs = id, finishedEpochMs = finished?.let { at(it, 20) }, totalPages = pages,
    )

    private fun month(sessions: List<Session>, books: List<Book>, month: String = "2026-12") = SharePicture.of(
        Reports.of(
            YearMonth.parse(month), today, History.dayTotals(sessions, emptyList(), 0), emptyMap(), 0, books, sessions, emptyList(),
            Reports.finishes(books, emptyList(), zone, 4), zone, 0,
        )!!,
    )

    private fun stats(year: Int?, sessions: List<Session>, books: List<Book>) = SharePicture.of(
        Stats.of(
            year, today, History.dayTotals(sessions, emptyList(), 0), emptyMap(), 0, books, sessions, emptyList(),
            Reports.finishes(books, emptyList(), zone, 4), Pages.readByDay(books, emptyList(), sessions), DayOfWeek.MONDAY, zone, 0,
        ),
    )

    private fun SharePicture.figures() = facts.map { it.label to it.value }

    private val summary = BookSummary(76_440, 30, 28, "2026-09-20", "2026-11-08", finished = true, pagesPerHour = 12)

    // A book

    @Test fun `a book has its time, dates, days and pages, and never the pace`() {
        val p = SharePicture.of(book(1, "2026-11-08", "Oscar Wilde", 246, "The Picture of Dorian Gray"), ReadSummary(1, 1, summary))
        assertEquals(listOf("21h", "14m"), p.time)
        assertEquals("Oscar Wilde", p.byline)
        assertEquals(listOf("Started" to "Sep 20", "Finished" to "Nov 8, 2026", "Days read" to "28", "Pages" to "246"), p.figures())
        assertEquals("the-picture-of-dorian-gray", p.fileName)
        assertEquals(
            "The Picture of Dorian Gray by Oscar Wilde. 21h 14m spent reading. Started: Sep 20. Finished: Nov 8, 2026. Days read: 28. Pages: 246.",
            p.description,
        )
    }

    @Test fun `without pages or an author there is nothing in their place`() {
        val p = SharePicture.of(book(1, "2026-11-08"), ReadSummary(1, 1, summary))
        assertEquals("Days read" to "28", p.figures().last())
        assertEquals("", p.byline)
        assertTrue(p.description.startsWith("Book 1. "))
    }

    @Test fun `a read over New Year has both years, one day has one date`() {
        val long = SharePicture.of(book(1, "2027-01-03"), ReadSummary(1, 1, summary.copy(lastDay = "2027-01-03")))
        assertEquals(listOf("Sep 20, 2026", "Jan 3, 2027"), long.facts.take(2).map { it.value })
        val short = SharePicture.of(book(1, "2026-09-20", pages = 90), ReadSummary(1, 1, summary.copy(days = 1, lastDay = "2026-09-20", seconds = 2700)))
        assertEquals(listOf("Finished" to "Sep 20, 2026", "Pages" to "90"), short.figures())
        assertEquals(listOf("45m"), short.time)
    }

    @Test fun `a book read more than once says which read it is`() {
        assertEquals("Jane Austen · 2nd read", SharePicture.of(book(1, "2026-11-08", " Jane Austen "), ReadSummary(2, 2, summary)).byline)
        assertEquals("1st read", SharePicture.of(book(1, "2026-11-08"), ReadSummary(1, 2, summary)).byline)
    }

    @Test fun `a book read in part has the pages read, each read its own`() {
        val now = book(1, "2026-11-08", pages = 783).copy(endPage = 600, skippedPages = "120-164")
        val past = listOf(PastRead(5, 1, 0, at("2026-09-01", 20), endPage = 700), PastRead(6, 1, 0, at("2026-09-10", 20)))
        fun session(id: Long, day: String, read: Long?, page: Int) = session(id, day, 60).copy(readId = read, endPage = page)
        val sessions = listOf(session(1, "2026-08-30", 5, 700), session(2, "2026-09-05", 6, 783), session(3, "2026-11-01", null, 600))
        val pictures = Reads.summaries(now, past, sessions, emptyList(), zone, 4, 0).map { SharePicture.of(now, it) }
        assertEquals(listOf("Pages read" to "700", "Pages" to "783", "Pages read" to "555"), pictures.map { it.figures().last() })
        assertTrue(pictures.last().description.endsWith("Pages read: 555."))
    }

    // A month

    @Test fun `a month has its finished books and names the one read most`() {
        val books = listOf(book(1, "2026-12-03"), book(2, "2026-12-01"), book(3))
        val p = month(listOf(session(1, "2026-12-02", 60, 1), session(2, "2026-12-03", 90, 3)), books)
        assertEquals("December" to "2026, so far", p.headline to p.caption)
        assertEquals(listOf(2L, 1L), p.covers.map { it.id })
        assertEquals("Most read" to 3L, p.named?.let { it.first to it.second.id })
        assertEquals(listOf("Books finished" to "2", "Time read" to "2h 30m", "Days read" to "2"), p.figures())
        assertEquals("reading-2026-12", p.fileName)
    }

    @Test fun `a month with nothing finished shows the book that was read`() {
        val p = month(listOf(session(1, "2026-11-02", 60, 1)), listOf(book(1)), "2026-11")
        assertEquals("2026", p.caption)
        assertEquals(listOf(1L), p.covers.map { it.id })
        assertEquals("Book read", p.named?.first)
        assertEquals(listOf("Time read" to "1h 00m", "Day read" to "1"), p.figures())
        assertTrue(p.time.isEmpty())
    }

    @Test fun `without any book the time is the picture, and is said once`() {
        val p = month(listOf(session(1, "2026-12-02", 65, null)), emptyList())
        assertTrue(p.covers.isEmpty())
        assertNull(p.named)
        assertEquals(listOf("1h", "05m"), p.time)
        assertEquals(listOf("Day read" to "1"), p.figures())
        assertTrue("1h 05m" in p.description)
    }

    // A year and all time

    @Test fun `a year has its totals and every finished book`() {
        val books = listOf(book(1, "2026-02-03", pages = 100), book(2, "2026-05-01"), book(3, "2025-05-01"))
        val p = stats(2026, listOf(session(1, "2026-02-02", 110 * 60, 1), session(2, "2026-02-03", 5, 1)), books)
        assertEquals("2026" to "so far", p.headline to p.caption)
        assertEquals(listOf(1L, 2L), p.covers.map { it.id })
        assertNull(p.named)
        assertEquals(listOf("Books finished" to "2", "Time read" to "110h", "Days read" to "2", "Pages" to "99"), p.figures())
        assertEquals("Time read", p.facts.single { it.main }.label)
    }

    @Test fun `all time says since when`() {
        val p = stats(null, listOf(session(1, "2024-03-02", 60), session(2, "2026-02-03", 60)), listOf(book(1)))
        assertEquals("All time" to "since March 2024", p.headline to p.caption)
        assertEquals("reading-all-time", p.fileName)
    }

    @Test fun `a year with nothing finished shows the book read most only when the page does`() {
        val two = stats(2026, listOf(session(1, "2026-02-02", 60, 1), session(2, "2026-02-03", 90, 2)), listOf(book(1), book(2)))
        assertEquals("Most read" to 2L, two.named?.let { it.first to it.second.id })
        val one = stats(2026, listOf(session(1, "2026-02-02", 60, 1)), listOf(book(1)))
        assertTrue(one.covers.isEmpty())
        assertEquals(listOf("1h", "00m"), one.time)
    }

    @Test fun `books finished without any time have no time to show`() {
        val p = stats(2026, emptyList(), listOf(book(1, "2026-02-03")))
        assertEquals(listOf("Book finished" to "1"), p.figures())
        assertFalse("Time" in p.description)
    }

    // Without the time

    @Test fun `the time can be left out, of the words too`() {
        val book = SharePicture.of(book(1, "2026-11-08", "Oscar Wilde"), ReadSummary(2, 2, summary))
        assertTrue("2nd read. 21h 14m spent reading" in book.description)
        assertTrue(book.withoutTime().time.isEmpty())
        assertFalse("21h" in book.withoutTime().description)
        val year = stats(2026, listOf(session(1, "2026-02-02", 110 * 60, 1)), listOf(book(1, "2026-02-03"))).withoutTime()!!
        assertEquals(listOf("Book finished" to "1", "Day read" to "1"), year.figures())
        assertEquals("2026 so far. Book finished: 1. Day read: 1. Finished: Book 1.", year.description)
    }

    @Test fun `it can't be left out when it is the picture`() {
        assertNull(month(listOf(session(1, "2026-12-02", 65, null)), emptyList()).withoutTime())
    }

    // File names

    @Test fun `file names keep letters of any script and stay short`() {
        fun name(title: String) = SharePicture.of(book(1, "2026-11-08", title = title), ReadSummary(1, 1, summary)).fileName
        assertEquals("frankenstein-or-the-modern-prometheus", name("Frankenstein; or, The Modern Prometheus"))
        assertEquals("ആടുജീവിതം", name("ആടുജീവിതം"))
        assertEquals("a-room-of-ones-own", name("A Room of One's Own"))
        assertEquals("book", name("?!"))
        assertTrue(name("very ".repeat(60)).length <= 50)
    }
}
