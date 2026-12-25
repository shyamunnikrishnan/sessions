package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class ReportsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = "2026-12-25"
    private val december = YearMonth.of(2026, 12)

    private fun at(year: Int, month: Int, day: Int, hour: Int) =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun session(id: Long, day: String, minutes: Long, book: Long? = 1) = Session(id, day, book, 0L, minutes * 60_000)

    private fun book(id: Long, finished: Long? = null, status: String = if (finished != null) BookStatus.FINISHED else BookStatus.READING) =
        Book(id, "Book $id", spineColor = "#A94F35", status = status, createdEpochMs = id, finishedEpochMs = finished)

    private fun report(
        month: YearMonth,
        sessions: List<Session>,
        adjustments: List<Adjustment> = emptyList(),
        books: List<Book> = listOf(book(1), book(2)),
        goals: Map<String, Long> = emptyMap(),
        goal: Long = 0,
        todayKey: String = today,
        now: Long = 0,
        past: List<PastRead> = emptyList(),
    ) = Reports.of(
        month, todayKey, History.dayTotals(sessions, adjustments, now), goals, goal, books, sessions, adjustments,
        Reports.finishes(books, past, zone, 4), zone, now,
    )

    private fun stats(year: Int?, sessions: List<Session>, books: List<Book> = listOf(book(1), book(2)), goals: Map<String, Long> = emptyMap(), goal: Long = 0, todayKey: String = today, now: Long = 0) =
        Stats.of(
            year, todayKey, History.dayTotals(sessions, emptyList(), now), goals, goal, books, sessions, emptyList(),
            Reports.finishes(books, emptyList(), zone, 4), emptyMap(), DayOfWeek.MONDAY, zone, now,
        )

    @Test fun `a month adds up only its own days`() {
        val r = report(
            december,
            listOf(
                session(1, "2026-11-30", 500), session(2, "2026-12-01", 30), session(3, "2026-12-01", 30, book = 2),
                session(4, "2026-12-31", 20, book = 2), session(5, "2027-01-01", 500), session(6, "2025-12-05", 500),
            ),
            listOf(Adjustment(1, "2026-12-01", 2, 600, 0), Adjustment(2, "2026-11-01", 2, 6000, 0)),
            todayKey = "2027-01-05",
        )!!
        assertEquals(90 * 60L, r.seconds)
        assertEquals(2, r.daysRead)
        assertEquals(3, r.sessions)
        assertEquals("2026-12-01", r.longestDay!!.dayKey)
        assertEquals(70 * 60L, r.longestDay!!.seconds)
        assertEquals(listOf(2L to 60 * 60L, 1L to 30 * 60L), r.books.map { it.book.id to it.seconds })
        assertEquals(2L, r.mostRead!!.id)
        assertFalse(r.soFar)
    }

    @Test fun `a year has twelve months that add up to it`() {
        val r = stats(2026, listOf(session(1, "2025-12-31", 9), session(2, "2026-02-01", 60), session(3, "2026-12-24", 30)))
        assertEquals((1..12).map { YearMonth.of(2026, it) }, r.months.map { it.month })
        assertEquals(r.seconds, r.months.sumOf { it.seconds })
        assertEquals(3600L, r.months[1].seconds)
        assertTrue(r.soFar)
    }

    @Test fun `no reading, no report`() {
        assertNull(report(december, emptyList()))
        assertNull(report(december, listOf(session(1, "2026-11-30", 5))))
        // Taken back to nothing, and a finish alone, are not reading.
        assertNull(report(december, listOf(session(1, "2026-12-01", 5)), listOf(Adjustment(1, "2026-12-01", 1, -300, 0)), listOf(book(1, at(2026, 12, 9, 12)))))
    }

    @Test fun `one day or one book has nothing to compare`() {
        val r = report(december, listOf(session(1, "2026-12-01", 5)))!!
        assertNull(r.longestDay)
        assertNull(r.mostRead)
        assertEquals(1L, r.onlyBook!!.id)
        assertTrue(r.finishes.isEmpty())
        assertNull(report(december, listOf(session(1, "2026-12-01", 5), session(2, "2026-12-01", 5, book = null)))!!.onlyBook)
    }

    @Test fun `time without a book, or of a deleted one, still counts`() {
        val r = report(december, listOf(session(1, "2026-12-01", 5, book = null), session(2, "2026-12-02", 10)), books = listOf(book(1)))!!
        assertEquals(900L, r.seconds)
        assertEquals(300L, r.unassignedSeconds)
        assertEquals(1, r.unassignedDays)
    }

    @Test fun `archived books keep their time but are not finished`() {
        val r = report(december, listOf(session(1, "2026-12-01", 5)), books = listOf(book(1, status = BookStatus.ARCHIVED)))!!
        assertEquals(listOf(1L), r.books.map { it.book.id })
        assertTrue(r.finishes.isEmpty())
    }

    @Test fun `a book counts as finished in a month it was not read in`() {
        val r = report(december, listOf(session(1, "2026-11-01", 50), session(2, "2026-12-01", 5, book = 2)), books = listOf(book(1, at(2026, 12, 3, 12)), book(2)))!!
        assertEquals(listOf("2026-12-03"), r.finishes.map { it.dayKey })
        assertEquals(listOf(2L), r.books.map { it.book.id })
    }

    @Test fun `finishes are in order and follow the reset hour across New Year`() {
        val books = listOf(book(1, at(2027, 1, 1, 5)), book(2, at(2027, 1, 1, 2)), book(3), book(4, status = BookStatus.FINISHED))
        assertEquals(listOf(2L to "2026-12-31", 1L to "2027-01-01"), Reports.finishes(books, emptyList(), zone, 4).map { it.book.id to it.dayKey })
        assertEquals(listOf("2027-01-01", "2027-01-01"), Reports.finishes(books, emptyList(), zone, 0).map { it.dayKey })
        val sessions = listOf(session(1, "2026-12-31", 60), session(2, "2027-01-01", 10))
        assertEquals(listOf(2L), stats(2026, sessions, books = books, todayKey = "2027-01-01").finishes.map { it.book.id })
        assertEquals(listOf(1L), report(YearMonth.of(2027, 1), sessions, books = books, todayKey = "2027-01-01")!!.finishes.map { it.book.id })
    }

    @Test fun `every finish of a book counts, in the month and year it happened`() {
        val past = listOf(PastRead(1, 1, 0, at(2025, 5, 3, 12)), PastRead(2, 1, 0, at(2026, 12, 2, 12)), PastRead(3, 2, 0, at(2026, 1, 9, 12)), PastRead(4, 3, 0))
        // 1 is finished a third time, 2 is being read again, 3 has no date for its finish and was given up since.
        val books = listOf(book(1, at(2026, 12, 20, 12)), book(2), book(3, status = BookStatus.ARCHIVED))
        assertEquals(
            listOf(1L to "2025-05-03", 2L to "2026-01-09", 1L to "2026-12-02", 1L to "2026-12-20"),
            Reports.finishes(books, past, zone, 4).map { it.book.id to it.dayKey },
        )
        val sessions = listOf(session(1, "2026-12-01", 30).copy(readId = 2), session(2, "2026-12-10", 20), session(3, "2026-12-11", 40, book = 2))
        val r = report(december, sessions, books = books, past = past)!!
        assertEquals(listOf("2026-12-02", "2026-12-20"), r.finishes.map { it.dayKey })
        assertEquals(1L, r.mostRead!!.id) // 50 minutes over two reads, against 40
        assertEquals(listOf(3000L, 2400L), r.books.map { it.seconds })
    }

    @Test fun `a running session counts, and keeps the old year going past the reset hour`() {
        val start = at(2027, 1, 1, 1)
        val running = Session(1, "2026-12-31", 1, start, null)
        val r = report(december, listOf(running), todayKey = "2027-01-01", now = start + 4 * 3600_000L)!!
        assertEquals(4 * 3600L, r.seconds)
        assertTrue(r.soFar)
        assertNull(report(YearMonth.of(2027, 1), listOf(running), todayKey = "2027-01-01", now = start + 4 * 3600_000L))
        assertTrue(stats(2026, listOf(running), todayKey = "2027-01-01", now = start + 4 * 3600_000L).soFar)
        assertTrue(stats(2027, listOf(running), todayKey = "2027-01-01", now = start + 4 * 3600_000L).isEmpty)
    }

    @Test fun `goals count only days that had one`() {
        val sessions = listOf(session(1, "2026-11-29", 60), session(2, "2026-12-24", 60))
        val r = stats(2026, sessions, goals = mapOf("2026-12-25" to 0L), goal = 3600)
        assertEquals(2, r.goalsMet)
        assertEquals(26, r.goalDays) // 29 November to 24 December
        assertEquals(0, stats(2026, sessions).goalDays)
    }

    @Test fun `a month says when it was read, once there are enough sessions`() {
        val evenings = (1..5).map { Session(it.toLong(), "2026-12-0$it", 1, at(2026, 12, it, 21), at(2026, 12, it, 22)) }
        assertEquals(5 * 3600L, report(december, evenings)!!.hours[21])
        assertTrue(report(december, evenings.take(4))!!.hours.isEmpty())
    }
}
