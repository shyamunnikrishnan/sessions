package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** From and To of sessions, time without pages, and pages read twice. */
class PageTrailTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.parse("2026-12-26")
    private val now = today.atTime(23, 0).atZone(zone).toInstant().toEpochMilli()

    private fun book(total: Int? = 400, start: Int? = null, skip: String? = null, words: Int? = null, status: String = BookStatus.READING, id: Long = 1) =
        Book(id, "B$id", spineColor = "#A94F35", createdEpochMs = 0, status = status, totalPages = total, startPage = start, skippedPages = skip, wordCount = words)

    private var next = 1L
    private fun read(ago: Int, to: Int?, minutes: Int = 60, from: Int? = null, hour: Int = 8, bookId: Long = 1, readId: Long? = null): Session {
        val day = today.minusDays(ago.toLong())
        val start = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return Session(next++, day.toString(), bookId, start, start + minutes * 60_000L, to, readId, from)
    }

    private fun current(b: Book, s: List<Session>) = Pages.progress(b, s)!!.currentPage
    private fun pages(b: Book, s: List<Session>, past: List<PastRead> = emptyList()) = Pages.readByDay(listOf(b), past, s)
    private fun day(ago: Int) = today.minusDays(ago.toLong()).toString()

    // Time without pages

    @Test fun `a forgotten note counts with the next one`() {
        // At 100, no note in the morning, then 110 in the evening.
        val s = listOf(read(2, 100, 200), read(1, null, 10), read(1, 110, 20, hour = 20))
        val trail = PageTrail.of(book(), s)
        assertEquals(emptyList<Any>(), trail.waiting)
        assertEquals(listOf<Any>(100, 110, 30 * 60_000L), trail.noted.last().let { listOf<Any>(it.from, it.to, it.ms) })
        assertEquals(10.0, pages(book(), s)[day(1)]!!, 1e-9)
        assertEquals(mapOf(s[0].id to "Page 1 – 100", s[1].id to "Page 100 – ?", s[2].id to "Page ? – 110"), BookLog.pages(trail))
    }

    @Test fun `the list says where sessions with one note began and ended`() {
        val s = listOf(read(4, 25), read(3, null, 10), read(2, null, 10), read(1, 31, 10))
        fun labels(sessions: List<Session>) = BookLog.pages(PageTrail.of(book(), sessions)).let { all -> sessions.drop(1).map { all[it.id] } }
        assertEquals(listOf("Page 25 – ?", null, "Page ? – 31"), labels(s))
        // Filling one in splits them.
        assertEquals(listOf("Page 25 – 28", "Page 28 – ?", "Page ? – 31"), labels(listOf(s[0], s[1].copy(endPage = 28), s[2], s[3])))
        // A tap on the clock taken back at once is no session to speak of.
        assertEquals(listOf(null, "Page 25 – 31"), labels(listOf(s[0], read(2, null, minutes = 0), s[3])))
    }

    @Test fun `time after the last note waits for pages`() {
        val s = listOf(read(3, 300), read(2, null), read(1, null))
        val trail = PageTrail.of(book(), s)
        assertEquals(listOf(s.drop(1)), trail.toFill.map { it.sessions })
        assertEquals("Page 300 – ?", BookLog.pages(trail)[s[2].id])
        assertEquals(300, trail.next)
        // With the first of them filled in, only the other is left.
        val filled = PageTrail.of(book(), listOf(s[0], s[1].copy(endPage = 330), s[2]))
        assertEquals("Page 330 – ?", BookLog.pages(filled)[s[2].id])
        assertEquals(1, filled.toFill.size)
    }

    @Test fun `a book without any pages is not asked about, nor a tap taken back`() {
        assertEquals(0, PageTrail.of(book(), listOf(read(2, null), read(1, null))).toFill.size)
        assertEquals(1, PageTrail.of(book(start = 20), listOf(read(2, null), read(1, null))).toFill.size)
        assertEquals(0, PageTrail.of(book(), listOf(read(2, 100), read(1, null, minutes = 0))).toFill.size)
    }

    @Test fun `an introduction noted after the start page waits for its From`() {
        val s = listOf(read(2, 100), read(1, 30))
        val trail = PageTrail.of(book(start = 31), s)
        assertEquals("Page ? – 30", BookLog.pages(trail)[s[1].id])
        assertEquals(100, trail.furthest)
        // With it, the introduction counts for the pace, and the book stays where it was.
        val filled = listOf(s[0], s[1].copy(fromPage = 1))
        assertEquals(100, current(book(start = 31), filled))
        assertEquals(49, Pages.perHour(book(start = 31), filled)) // 69 and 29 pages in two hours
    }

    @Test fun `running and other books' sessions are no part of it`() {
        val running = read(0, null).copy(endEpochMs = null)
        assertEquals(0, PageTrail.of(book(), listOf(read(2, 100), read(1, null, bookId = 2), running)).toFill.size)
    }

    // Going back, and further on

    @Test fun `reading 30 to 60 again after 100`() {
        val s = listOf(read(5, 100, 198), read(4, 60, 60, from = 30), read(3, 130, 60))
        // The book: level, and on from 100.
        assertEquals(100, current(book(), s.take(2)))
        assertEquals(130, current(book(), s))
        assertEquals(listOf(100, 100, 130), PageTrail.of(book(), s).reached.map { it.page })
        // The reader: 99, 30 and 30 pages, each with its time.
        assertEquals(30.0, pages(book(), s)[day(4)]!!, 1e-9)
        assertEquals(159.0, pages(book(), s).values.sum(), 1e-9)
        assertEquals(Math.round(159 / 5.3).toInt(), Pages.perHour(book(), s))
        // Time left by all of it: 270 pages.
        assertEquals((270 * 318 * 60L) / 159, Pages.progress(book(), s)!!.secondsLeft)
        val graph = BookPage.of(book(), listOf(book()), emptyList(), s, emptyList(), Settings(), null, zone, now).graph!!
        assertEquals(listOf(1.0, 100.0, 100.0, 130.0, 130.0), graph.read.map { it.page })
    }

    @Test fun `going back without saying so corrects a slip`() {
        val s = listOf(read(3, 100, 200), read(2, 60, 60), read(1, 90, 60))
        assertEquals(60, current(book(), s.take(2)))
        assertEquals(90, current(book(), s))
        assertEquals(129.0, pages(book(), s).values.sum(), 1e-9)
        // Its time is nowhere, and the list says so.
        assertEquals("Page ? – 60", BookLog.pages(PageTrail.of(book(), s))[s[1].id])
    }

    @Test fun `going back over two sessions with one note`() {
        val s = listOf(read(4, 100, 198), read(3, null, 30, from = 30), read(2, 60, 30))
        val trail = PageTrail.of(book(), s)
        assertEquals(0, trail.toFill.size)
        assertEquals(100, trail.furthest)
        assertEquals(100, trail.next)
        assertEquals(15.0, pages(book(), s)[day(3)]!!, 1e-9)
        // Until it is noted, the list knows where it began.
        assertEquals("Page 30 – ?", BookLog.pages(PageTrail.of(book(), s.take(2)))[s[1].id])
        assertEquals(30, PageTrail.of(book(), s.take(2)).next)
    }

    @Test fun `starting further on leaves a gap that isn't timed`() {
        val s = listOf(read(3, 100, 198), read(2, 230, 60, from = 200))
        assertEquals(230, current(book(), s))
        assertEquals(129.0, pages(book(), s).values.sum(), 1e-9)
        assertEquals(30, Pages.perHour(book(), s))
        // Time before it that has no page doesn't slip into the gap by itself.
        val between = listOf(s[0], read(2, null, 60, hour = 6), s[1])
        assertEquals(30, Pages.perHour(book(), between))
        assertEquals(listOf(100, 200), PageTrail.of(book(), between).toFill.single().let { listOf(it.from, it.to) })
        // The gap is missing from what was timed.
        val done = book(status = BookStatus.FINISHED)
        assertEquals(1 - 100 / 399.0, Pages.timedShare(done, s + read(1, 400, 400), null, 658 * 60L)!!, 1e-9)
    }

    @Test fun `skipped pages are left out of all of it`() {
        val b = book(skip = "40-49")
        val s = listOf(read(3, 100, 178), read(2, 60, 40, from = 30))
        assertEquals(20.0, pages(b, s)[day(2)]!!, 1e-9)
        assertEquals(30, Pages.perHour(b, s))
        assertEquals(20 / 389.0, Pages.readTwiceShare(b, s, null), 1e-9)
        // Back into the skipped pages only: neither pages nor time.
        assertEquals(30, Pages.perHour(b, s + read(1, 48, 60, from = 41)))
    }

    @Test fun `an earlier read keeps its own pages`() {
        val past = listOf(PastRead(5, 1, 0, 99))
        val s = listOf(read(9, 400, 798, readId = 5), read(8, 60, 60, from = 30, readId = 5), read(1, 50, 98))
        assertEquals(30, Pages.perHour(Reads.of(book(), past).first().book, s, 5))
        assertEquals(50, current(book(), s))
        assertEquals(399.0 + 30 + 49, pages(book(), s, past).values.sum(), 1e-9)
    }

    // Where a session begins

    @Test fun `From is where the reader was at that time`() {
        val s = listOf(read(5, 100), read(3, 150), read(2, 60, from = 30))
        fun from(ago: Int, except: Long? = null) = PageTrail.fromAt(book(), s, null, read(ago, null, hour = 12).startEpochMs, except)
        assertEquals(1, from(6))
        assertEquals(100, from(4))
        assertEquals(150, from(1))
        assertEquals(100, from(3, except = s[1].id))
        assertEquals(31, PageTrail.fromAt(book(start = 31), emptyList(), null, 0))
    }

    @Test fun `the page I'm on now passes over what was read again`() {
        val s = listOf(read(3, 100, 198), read(2, 60, 60, from = 30))
        fun now(page: Int?, sessions: List<Session> = s) = PageTrail.withCurrentPage(book(), sessions, page)
        assertEquals(s[0].copy(endPage = 120), now(120))
        assertEquals(120, current(book(), listOf(now(120)!!, s[1])))
        assertEquals(80, current(book(), listOf(now(80)!!, s[1])))
        assertEquals(s[0].copy(endPage = null), now(null))
        // The last session, as before, when it is the furthest or has no page.
        val plain = listOf(s[0], read(1, null))
        assertEquals(plain[1].copy(endPage = 120), now(120, plain))
        assertEquals(plain[0].copy(endPage = null), now(null, plain))
        val ahead = listOf(s[0], read(1, 230, from = 200))
        assertEquals(ahead[1].copy(endPage = 210), now(210, ahead))
        assertEquals(ahead[1].copy(endPage = 90, fromPage = null), now(90, ahead))
        assertEquals(90, current(book(), listOf(ahead[0], now(90, ahead)!!)))
        assertNull(now(5, emptyList()))
    }

    // The reading speed, and one book's picture

    @Test fun `reading again counts its words, and doesn't throw the book out`() {
        // 90,000 words at 30 pages an hour each, and a third of one book read twice.
        val done = listOf(1L, 2L).map { book(total = 301, words = 90_000, status = BookStatus.FINISHED, id = it) }
        val once = listOf(read(9, 301, 600), read(8, 301, 600, bookId = 2))
        val speed = ReadingSpeed.workedOut(done, emptyList(), once, emptyList())
        assertEquals(WorkedOutSpeed(150, 2), speed)
        assertEquals(speed, ReadingSpeed.workedOut(done, emptyList(), once + read(7, 200, 200, from = 100), emptyList()))
    }

    @Test fun `one book is never more than its pages`() {
        val s = listOf(read(4, 350, 600), read(3, 60, 60, from = 30))
        fun ofPart(b: Book) = BookSummary.of(b, s, emptyList(), zone, 4, now)!!.pagesOfPart
        assertNull(ofPart(book(status = BookStatus.FINISHED)))
        assertEquals(360, ofPart(book(status = BookStatus.FINISHED).copy(endPage = 360)))
        // Read past the end, and then again from the beginning: still the whole book.
        assertNull(ofPart(book(status = BookStatus.FINISHED).copy(endPage = 300)))
    }
}
