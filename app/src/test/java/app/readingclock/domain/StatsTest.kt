package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class StatsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = "2026-12-25"

    private fun at(day: String, hour: Int, minute: Int = 0, zone: ZoneId = this.zone) =
        LocalDate.parse(day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun session(id: Long, day: String, minutes: Long, book: Long? = 1, page: Int? = null, read: Long? = null) =
        Session(id, day, book, at(day, 12), at(day, 12) + minutes * 60_000, page, read)

    private fun book(id: Long, author: String = "", finished: String? = null, pages: Int? = null, language: String? = null, start: Int? = null) = Book(
        id, "Book $id", author, spineColor = "#A94F35", status = if (finished != null) BookStatus.FINISHED else BookStatus.READING,
        createdEpochMs = id, finishedEpochMs = finished?.let { at(it, 20) }, totalPages = pages, language = language, startPage = start,
    )

    private fun stats(
        year: Int?, sessions: List<Session>, books: List<Book> = listOf(book(1), book(2)), adjustments: List<Adjustment> = emptyList(),
        past: List<PastRead> = emptyList(), todayKey: String = today, weekStart: DayOfWeek = DayOfWeek.MONDAY,
    ) = Stats.of(
        year, todayKey, History.dayTotals(sessions, adjustments, 0), emptyMap(), 0, books, sessions, adjustments,
        Reports.finishes(books, past, zone, 4), Pages.readByDay(books, past, sessions), weekStart, zone, 0,
    )

    // Weeks, months, years

    @Test fun `weeks cover the year exactly, whatever day they start on`() {
        for (year in 2020..2032) for (start in DayOfWeek.entries) {
            val w = stats(year, listOf(session(1, "$year-01-01", 1), session(2, "$year-12-31", 2)), weekStart = start, todayKey = "$year-12-31").weeks
            assertEquals(LocalDate.of(year, 1, 1), w.first().first)
            assertEquals(LocalDate.of(year, 12, 31), w.last().last)
            w.zipWithNext { a, b -> assertEquals(a.last.plusDays(1), b.first) }
            assertTrue(w.drop(1).all { it.first.dayOfWeek == start })
            assertEquals(listOf(60L, 120L), listOf(w.first().seconds, w.last().seconds))
        }
    }

    @Test fun `averages start at the first day ever logged and stop today`() {
        val sessions = listOf(session(1, "2026-10-17", 700)) // 70 days up to and with 25 December
        val s = stats(2026, sessions)
        assertEquals(700 * 60 * 7 / 70L, s.averageWeekSeconds)
        assertEquals((700 * 60 * 30.436875 / 70).toLong(), s.averageMonthSeconds)
        // The next year counts from 1 January, all of it.
        val later = stats(2026, listOf(session(1, "2025-06-01", 5), session(2, "2026-06-01", 365)), todayKey = "2027-03-01")
        assertEquals(365 * 60 * 7 / 365L, later.averageWeekSeconds)
    }

    @Test fun `a few days have no averages, no weekdays and no hours`() {
        val s = stats(2026, listOf(session(1, "2026-12-20", 60), session(2, "2026-12-21", 60)))
        assertNull(s.averageWeekSeconds)
        assertNull(s.averageMonthSeconds)
        assertTrue(s.weekdays.isEmpty() && s.hours.isEmpty() && s.milestones.isEmpty() && s.languages.isEmpty() && s.authors.isEmpty())
        assertEquals(0, s.pages)
    }

    @Test fun `all time goes by month until there are two years`() {
        val one = stats(null, listOf(session(1, "2026-10-01", 5), session(2, "2026-12-01", 5)))
        assertTrue(one.years.isEmpty())
        assertEquals(3, one.months.size)
        val two = stats(null, listOf(session(1, "2024-10-01", 5), session(2, "2026-12-01", 7)))
        assertEquals(listOf(YearTotal(2024, 300), YearTotal(2025, 0), YearTotal(2026, 420)), two.years)
        assertEquals("2024-10-01", two.firstKey)
    }

    @Test fun `the years to page through have reading or a finished book, and this one`() {
        val finishes = Reports.finishes(listOf(book(1, finished = "2023-01-01")), emptyList(), zone, 4)
        assertEquals(listOf(2023, 2025, 2026), Stats.years(today, mapOf("2025-03-01" to 5L, "2024-03-01" to 0L), finishes))
    }

    @Test fun `the years to choose from are newest first, without an empty one`() {
        val finishes = Reports.finishes(listOf(book(1, finished = "2023-01-01")), emptyList(), zone, 4)
        assertEquals(listOf(2025, 2023), Stats.yearsRead(mapOf("2025-03-01" to 5L, "2025-04-01" to 5L, "2024-03-01" to 0L, "2026-01-01" to 0L), finishes))
        assertEquals(listOf(2026), Stats.yearsRead(mapOf("2026-01-01" to 1L), emptyList()))
        assertEquals(emptyList<Int>(), Stats.yearsRead(emptyMap(), emptyList()))
    }

    @Test fun `nothing at all is empty`() {
        assertTrue(stats(2026, emptyList(), books = emptyList()).isEmpty)
        assertTrue(stats(null, emptyList(), books = emptyList()).isEmpty)
        // A book finished without any time is something to show.
        val s = stats(2026, emptyList(), books = listOf(book(1, finished = "2026-02-02")))
        assertTrue(!s.isEmpty && s.finishes.size == 1)
    }

    // Days and hours

    @Test fun `weekdays add up to the total`() {
        val s = stats(2026, (14..20).map { session(it.toLong(), "2026-12-$it", it.toLong()) }, adjustments = listOf(Adjustment(1, "2026-12-14", 1, 60, 0)))
        assertEquals(15 * 60L, s.weekdays[0]) // 14 December is a Monday
        assertEquals(s.seconds, s.weekdays.sum())
    }

    @Test fun `a session is split over the hours it covers`() {
        val s = Session(1, "2026-12-01", 1, at("2026-12-01", 22, 40), at("2026-12-02", 1, 10))
        val h = TimeOfDay.byHour(listOf(s), zone, 0)
        assertEquals(listOf(1200L, 3600L, 3600L, 600L), listOf(h[22], h[23], h[0], h[1]))
        assertEquals(2 * 3600 + 1800L, h.sum())
    }

    @Test fun `hours follow the clock where it is changed`() {
        val berlin = ZoneId.of("Europe/Berlin")
        fun over(day: String, z: ZoneId, hours: Long): List<Long> {
            val start = LocalDate.parse(day).atStartOfDay(z).toInstant().toEpochMilli()
            return TimeOfDay.byHour(listOf(Session(1, day, 1, start, start + hours * 3600_000)), z, 0)
        }
        // 2 AM is skipped in spring and comes twice in autumn.
        assertEquals(listOf(3600L, 3600L, 0L, 3600L), over("2026-03-29", berlin, 3).take(4))
        assertEquals(listOf(3600L, 3600L, 7200L, 0L), over("2026-10-25", berlin, 4).take(4))
        // Half an hour back.
        assertEquals(4 * 3600L, over("2026-04-05", ZoneId.of("Australia/Lord_Howe"), 4).sum())
    }

    @Test fun `a running session counts up to now and one with its times reversed not at all`() {
        val start = at("2026-12-01", 9)
        assertEquals(1800L, TimeOfDay.byHour(listOf(Session(1, "2026-12-01", 1, start)), zone, start + 1800_000)[9])
        assertEquals(0L, TimeOfDay.byHour(listOf(Session(1, "2026-12-01", 1, start, start - 5)), zone, 0).sum())
    }

    // Milestones and lists

    @Test fun `milestones come in order, with hours counted from the start of the year`() {
        val books = listOf(book(1, finished = "2026-02-10"), book(2, finished = "2026-11-10"), book(3, finished = "2026-05-05"))
        val sessions = listOf(session(1, "2025-12-31", 49 * 60), session(2, "2026-01-01", 40 * 60), session(3, "2026-03-01", 10 * 60), session(4, "2026-06-01", 60 * 60))
        val m = stats(2026, sessions, books).milestones
        assertEquals(listOf("2026-02-10", "2026-03-01", "2026-06-01", "2026-11-10"), m.map { it.dayKey })
        assertEquals(listOf(50, 100), m.filterIsInstance<Milestone.Hours>().map { it.hours })
        assertEquals(listOf(1L to true, 2L to false), m.filterIsInstance<Milestone.Finished>().map { it.finish.book.id to it.first })
        assertEquals("2026-01-01", stats(null, sessions, books).milestones.first().dayKey)
        // One book alone is already the only cover.
        assertTrue(stats(2026, emptyList(), books.take(1)).milestones.isEmpty())
    }

    @Test fun `authors only when they say more than the books`() {
        val sessions = listOf(session(1, "2026-12-01", 30), session(2, "2026-12-01", 20, 2), session(3, "2026-12-01", 40, 3))
        assertTrue(stats(2026, sessions, listOf(book(1, "A"), book(2, "B"), book(3, "C"))).authors.isEmpty())
        val same = stats(2026, sessions, listOf(book(1, "Jane Austen"), book(2, "jane  austen"), book(3, "C"), book(4, "D"))).authors
        assertEquals(listOf(AuthorTotal("Jane Austen", 3000, 2), AuthorTotal("C", 2400, 1)), same)
    }

    @Test fun `longest and shortest need two lengths`() {
        fun pair(vararg b: Book) = stats(2026, emptyList(), b.toList()).let { it.longestBook?.id to it.shortestBook?.id }
        assertEquals(2L to 3L, pair(book(1, finished = "2026-01-01", pages = 300), book(2, finished = "2026-01-02", pages = 900), book(3, finished = "2026-01-03", pages = 90), book(4, pages = 5000)))
        assertEquals(null to null, pair(book(1, finished = "2026-01-01", pages = 300), book(2, finished = "2026-01-02")))
        assertEquals(null to null, pair(book(1, finished = "2026-01-01", pages = 300), book(2, finished = "2026-01-02", pages = 300)))
    }

    @Test fun `a book read again counts in the year it was finished again`() {
        val past = listOf(PastRead(1, 1, 0, at("2025-05-05", 12)), PastRead(2, 1, 0, at("2026-02-02", 12)))
        val books = listOf(book(1, finished = "2026-08-08"), book(2, finished = "2026-01-01"))
        assertEquals(listOf(3), stats(2026, emptyList(), books, past = past).readAgain.map { it.number })
        assertTrue(stats(2025, emptyList(), books, past = past).readAgain.isEmpty())
        assertEquals(listOf(2L to 1, 1L to 2, 1L to 3), stats(2026, emptyList(), books, past = past).finishes.map { it.book.id to it.number })
    }

    @Test fun `languages once there are two, those without one last`() {
        val sessions = (1L..4L).map { session(it, "2026-12-01", it * 10, it) }
        val books = listOf(book(1, language = "ml"), book(2, language = "en"), book(3, language = "ml"), book(4))
        assertEquals(listOf(LanguageTotal("ml", 2400, 2), LanguageTotal("en", 1200, 1), LanguageTotal(null, 2400, 1)), stats(2026, sessions, books).languages)
        assertTrue(stats(2026, sessions, listOf(book(1, language = "ml"), book(3, language = "ml"), book(2, language = ""), book(4))).languages.isEmpty())
    }

    // Pages

    private fun pages(book: Book, vararg sessions: Session, past: List<PastRead> = emptyList()) =
        Pages.readByDay(listOf(book), past, sessions.toList()).mapValues { Math.round(it.value).toInt() }

    @Test fun `noted pages are shared out by time, also over New Year`() {
        val read = pages(book(1, start = 100), session(1, "2026-12-30", 60), session(2, "2027-01-01", 30, page = 190), session(3, "2027-01-02", 30, page = 210))
        assertEquals(mapOf("2026-12-30" to 60, "2027-01-01" to 30, "2027-01-02" to 20), read)
    }

    @Test fun `a book without a start page counts from page 1, unless that can't be`() {
        assertEquals(mapOf("2026-12-01" to 40), pages(book(1), session(1, "2026-12-01", 60, page = 41)))
        // 299 pages in an hour: the reader was well into it. What follows counts.
        assertEquals(mapOf("2026-12-02" to 20), pages(book(1), session(1, "2026-12-01", 60, page = 300), session(2, "2026-12-02", 60, page = 320)))
        // Noted from page to page it isn't a guess, however fast.
        assertEquals(mapOf("2026-12-01" to 300), pages(book(1, start = 1), session(1, "2026-12-01", 60, page = 301)))
    }

    @Test fun `going back is not reading`() {
        assertEquals(mapOf("2026-12-01" to 49, "2026-12-03" to 10), pages(book(1), session(1, "2026-12-01", 60, page = 50), session(2, "2026-12-02", 60, page = 20), session(3, "2026-12-03", 60, page = 30)))
    }

    @Test fun `a finished book was read to its last page`() {
        val done = book(1, finished = "2026-12-09", pages = 201)
        assertEquals(mapOf("2026-12-01" to 100, "2026-12-02" to 100), pages(done, session(1, "2026-12-01", 120), session(2, "2026-12-02", 120)))
        assertEquals(mapOf("2026-12-01" to 150, "2026-12-02" to 50), pages(done, session(1, "2026-12-01", 120, page = 151), session(2, "2026-12-02", 120)))
        // Most of it wasn't timed, or it isn't known how long it is, or it was finished since: nothing is made up.
        assertTrue(pages(done, session(1, "2026-12-01", 30)).isEmpty())
        assertTrue(pages(done.copy(totalPages = null), session(1, "2026-12-01", 120)).isEmpty())
        assertTrue(pages(done.copy(totalPages = 0), session(1, "2026-12-01", 120)).isEmpty())
        assertTrue(pages(done.copy(status = BookStatus.READING), session(1, "2026-12-01", 120)).isEmpty())
        assertEquals(mapOf("2026-12-01" to 150), pages(done, session(1, "2026-12-01", 120, page = 151)))
    }

    @Test fun `every read of a book has its own pages`() {
        val again = book(1, pages = 201)
        val read = pages(
            again, session(1, "2025-01-01", 240, read = 7), session(2, "2026-12-01", 60, page = 31),
            past = listOf(PastRead(7, 1, 0, at("2025-01-02", 12))),
        )
        assertEquals(mapOf("2025-01-01" to 200, "2026-12-01" to 30), read)
    }

    @Test fun `years of data are quick`() {
        val books = (1L..300L).map { book(it, "Author ${it % 90}", finished = LocalDate.of(2016, 1, 1).plusDays(it * 12).toString(), pages = 300, language = if (it % 2 == 0L) "ml" else "en") }
        val sessions = (0L until 12_000L).map { session(it + 1, LocalDate.of(2016, 1, 1).plusDays(it / 3).toString(), 30, 1 + it / 40, page = null) }
        val start = System.nanoTime()
        val s = stats(null, sessions, books)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(6000 * 3600L, s.seconds)
        assertTrue("took $ms ms", ms < 3000)
    }
}
