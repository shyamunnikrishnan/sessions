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

/** A book read only in part: an introduction skipped at the front, notes and an index at the back. */
class PageRangeTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.parse("2026-12-26")
    private val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun book(start: Int? = null, end: Int? = null, total: Int? = 450, words: Int? = null, part: Boolean = false, status: String = BookStatus.READING, id: Long = 1) =
        Book(id, "B$id", spineColor = "#A94F35", createdEpochMs = 0, status = status, totalPages = total, startPage = start, endPage = end, wordCount = words, wordsOfPart = part)

    private var next = 1L
    private fun read(ago: Int, page: Int?, minutes: Int = 60, bookId: Long = 1, readId: Long? = null): Session {
        val day = today.minusDays(ago.toLong())
        val start = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        return Session(next++, day.toString(), bookId, start, start + minutes * 60_000L, page, readId)
    }

    // The end page

    @Test fun `the read goes towards its end, else the last page`() {
        assertEquals(350, EndPage.of(book(end = 350), 100))
        assertEquals(450, EndPage.of(book(), 100))
        assertEquals(350, EndPage.of(book(end = 350, total = null), 100))
        assertNull(EndPage.of(book(total = null), 100))
        // Past the end the rest is read after all.
        assertEquals(350, EndPage.of(book(end = 350), 350))
        assertEquals(450, EndPage.of(book(end = 350), 351))
    }

    @Test fun `an end that makes no sense is no end`() {
        assertNull(EndPage.known(book(end = 450)))
        assertNull(EndPage.known(book(end = 500)))
        assertNull(EndPage.known(book(start = 100, end = 100)))
        assertNull(EndPage.known(book(end = 0)))
        assertEquals(false, PagesToRead.isPart(book(end = 450)))
        assertEquals(true, PagesToRead.isPart(book(start = 20)))
    }

    @Test fun `editing the end leaves it alone when nothing changed`() {
        val b = book(end = 350)
        assertEquals(b, EndPage.edited(b, before = 350, typed = 350))
        assertEquals(340, EndPage.edited(b, before = 350, typed = 340).endPage)
        assertNull(EndPage.edited(b, before = 350, typed = null).endPage)
        assertNull(EndPage.edited(b, before = 350, typed = 450).endPage)
    }

    @Test fun `what is wrong with a range`() {
        assertNull(PageRange(null, null).problem(450))
        assertNull(PageRange(20, 350).problem(450))
        assertNull(PageRange(20, 350).problem(null))
        assertNull(PageRange(null, 450).problem(450))
        assertEquals(RangeProblem.PAST_TOTAL, PageRange(null, 451).problem(450))
        assertEquals(RangeProblem.BACKWARDS, PageRange(350, 350).problem(450))
        assertEquals(RangeProblem.BACKWARDS, PageRange(450, null).problem(450))
        assertEquals(RangeProblem.BACKWARDS, PageRange(null, 1).problem(450))
    }

    // Time left

    private val three = listOf(read(3, 50), read(2, 80), read(1, 110))

    @Test fun `time left goes to the end of the read`() {
        // 30 pages an hour from page 20 on.
        val s = three
        fun left(b: Book) = Pages.progress(b, s, PaceFrom.LAST_50)!!
        assertEquals("Page 110 of 450", left(book(start = 20)).pageText)
        assertEquals((340 * 120L), left(book(start = 20)).secondsLeft)
        assertEquals("Page 110 of 350", left(book(start = 20, end = 350)).pageText)
        assertEquals(240 * 120L, left(book(start = 20, end = 350)).secondsLeft)
        assertEquals(240 * 120L, left(book(end = 350)).secondsLeft)
        assertEquals(240 * 120L, left(book(end = 350, total = null)).secondsLeft)
        // Done at the end; past it, there is the rest.
        assertNull(left(book(end = 110)).secondsLeft)
        assertEquals(110, left(book(end = 110)).totalPages)
        assertEquals("Page 110 of 450", left(book(end = 100)).pageText)
        assertEquals(340 * 120L, left(book(end = 100)).secondsLeft)
    }

    @Test fun `an end page is enough without the total`() {
        assertEquals(false, Pages.needsPages(book(end = 350, total = null), three, 7200, 3600))
        assertEquals(true, Pages.needsPages(book(total = null), three, 7200, 3600))
    }

    @Test fun `the introduction read later changes nothing but the time`() {
        val s = three + read(0, 5, minutes = 30)
        val b = book(start = 20, end = 350)
        assertEquals(Pages.progress(b, three), Pages.progress(b, s))
        assertEquals(Pages.perHour(b, three), Pages.perHour(b, s))
        assertEquals(three, PageTrail.of(b, s).reached.map { it.session })
        // And reading goes on where it was.
        assertEquals(140, Pages.progress(b, s + read(-1, 140))!!.currentPage)
        assertEquals(90.0, Pages.readByDay(listOf(b), emptyList(), s).values.sum(), 1e-9)
        // A start page that was simply wrong still counts from the first page noted.
        assertEquals(110, Pages.progress(book(start = 200), three)!!.currentPage)
        assertEquals(30, Pages.perHour(book(start = 200), three))
    }

    // A finished read

    @Test fun `the pages after the last note go up to the end`() {
        // 100 pages noted in 5 hours, 5 more hours without a note.
        val s = listOf(read(3, 100, minutes = 300), read(2, null, minutes = 300))
        fun pages(b: Book) = Pages.readByDay(listOf(b), emptyList(), s)[today.minusDays(2).toString()]
        assertEquals(350.0, pages(book(status = BookStatus.FINISHED))!!, 1e-9)
        assertEquals(250.0, pages(book(end = 350, status = BookStatus.FINISHED))!!, 1e-9)
        assertEquals(250.0, pages(book(start = 20, end = 350, status = BookStatus.FINISHED))!!, 1e-9)
    }

    @Test fun `pages an hour without notes are those of the part read`() {
        val s = listOf(read(3, null, minutes = 600))
        assertEquals(45, Pages.perHour(book(status = BookStatus.FINISHED), s))
        assertEquals(35, Pages.perHour(book(end = 350, status = BookStatus.FINISHED), s))
        assertEquals(25, Pages.perHour(book(start = 200, status = BookStatus.FINISHED), s))
        assertEquals(15, Pages.perHour(book(start = 200, end = 350, status = BookStatus.FINISHED), s))
    }

    @Test fun `pages never read are no gap in the timing`() {
        val s = listOf(read(3, 350, minutes = 600))
        assertEquals(1.0, Pages.timedShare(book(end = 350, status = BookStatus.FINISHED), s, null, 36_000)!!, 1e-9)
        assertEquals(1 - 100 / 449.0, Pages.timedShare(book(status = BookStatus.FINISHED), s, null, 36_000)!!, 1e-9)
    }

    // Words

    @Test fun `a count of the whole book gives a part its share`() {
        fun words(b: Book) = WordCount.ofRead(b, b)
        assertEquals(90_000.0, words(book(words = 90_000))!!, 1e-9)
        assertEquals(70_000.0, words(book(words = 90_000, end = 350))!!, 1e-9)
        assertEquals(50_000.0, words(book(words = 90_000, start = 200))!!, 1e-9)
        assertEquals(30_000.0, words(book(words = 90_000, start = 200, end = 350))!!, 1e-9)
        assertNull(words(book(words = 90_000, end = 350, total = null)))
    }

    @Test fun `a count of the pages read is used as it is`() {
        val b = book(words = 60_000, start = 50, end = 350, part = true)
        assertEquals(60_000.0, WordCount.ofRead(b, b)!!, 1e-9)
        assertEquals(200.0, WordCount.aPage(b)!!, 1e-9)
        // Of the whole book the same number means fewer words a page.
        assertEquals(60_000 / 449.0, WordCount.aPage(b.copy(wordsOfPart = false))!!, 1e-9)
        // An earlier read of all the pages had more words, by the same words a page.
        assertEquals(60_000 * 449 / 300.0, WordCount.ofRead(b.copy(startPage = null, endPage = null), b)!!, 1e-6)
    }

    @Test fun `the reading speed leaves out what was skipped`() {
        // Two books of 90,000 words in 10 hours each; of one, only 300 of 450 pages were read.
        val books = listOf(book(words = 90_000, status = BookStatus.FINISHED), book(words = 90_000, end = 300, status = BookStatus.FINISHED, id = 2))
        val s = listOf(read(3, 450, 600), read(2, 300, 600, bookId = 2))
        assertEquals(WorkedOutSpeed(125, 2), ReadingSpeed.workedOut(books, emptyList(), s, emptyList()))
    }

    // The book's page

    private fun page(b: Book, s: List<Session>, speed: Int? = null) =
        BookPage.of(b, listOf(b), emptyList(), s, emptyList(), Settings(), speed, zone, now)

    @Test fun `dates and the graph go from the start to the end of the read`() {
        val b = book(start = 20, end = 350, words = 90_000)
        val p = page(b, three, speed = 150)
        assertEquals(240 * 120L, p.secondsLeft)
        assertEquals(350.0, p.graph!!.finish!!.page, 0.0)
        assertEquals(350, p.graph!!.totalPages)
        assertEquals(20, p.graph!!.startPage)
        assertEquals(20.0, p.graph!!.read.first().page, 0.0)
        // 240 pages of about 200 words at 150 a minute, an hour a day.
        assertEquals(240 * (90_000 / 449.0) / 150 / 60, p.usualFinish!!.days, 0.01)
        assertNull(page(book(), three).graph!!.startPage)
        assertEquals(450, page(book(end = 100), three).graph!!.totalPages)
    }

    @Test fun `before a pace exists, only the part to read is estimated`() {
        val whole = page(book(start = 50, end = 350, words = 90_000), emptyList(), speed = 200)
        assertEquals((300 * (90_000 / 449.0) / 200 * 60).toLong(), whole.secondsLeft)
        val part = page(book(start = 50, end = 350, words = 60_000, part = true), emptyList(), speed = 200)
        assertEquals(300 * 60L, part.secondsLeft)
    }

    // Finishing

    @Test fun `what is asked when a book is finished`() {
        assertEquals(PageRange(1, 450), PageRange.toAsk(book(), reached = 300))
        assertEquals(PageRange(1, 450), PageRange.toAsk(book(), reached = null))
        assertEquals(PageRange(20, 350), PageRange.toAsk(book(start = 20, end = 350), reached = 350))
        assertEquals(PageRange(20, 450), PageRange.toAsk(book(start = 20), reached = 450))
        // Past the end the rest was read after all.
        assertEquals(PageRange(1, 450), PageRange.toAsk(book(end = 350), reached = 400))
        // Read from the first page to the last, or no pages to speak of.
        assertNull(PageRange.toAsk(book(), reached = 450))
        assertNull(PageRange.toAsk(book(total = null), reached = 300))
    }

    @Test fun `the answer is kept as a range`() {
        assertEquals(book(end = 350), PageRange(1, 350).on(book(start = 20)))
        assertEquals(book(start = 20), PageRange(20, 450).on(book(end = 350)))
        assertEquals(book(), PageRange(null, null).on(book(start = 20, end = 350)))
    }

    @Test fun `reaching the end is noticed once`() {
        assertEquals(true, PageRange.reachesEnd(book(end = 350), 300, 350))
        assertEquals(true, PageRange.reachesEnd(book(end = 350), 300, 360))
        assertEquals(true, PageRange.reachesEnd(book(), null, 450))
        assertEquals(false, PageRange.reachesEnd(book(end = 350), 300, 349))
        assertEquals(false, PageRange.reachesEnd(book(end = 350), 350, 350))
        assertEquals(false, PageRange.reachesEnd(book(end = 350), 350, 400))
        assertEquals(false, PageRange.reachesEnd(book(total = null), 300, 450))
    }

    // Reading again

    @Test fun `reading again keeps the end and starts at the beginning, and can be undone`() {
        val first = book(start = 20, end = 350, status = BookStatus.FINISHED).copy(finishedEpochMs = 99)
        val kept = Reads.past(first).copy(id = 5)
        assertEquals(listOf<Int?>(20, 350), listOf(kept.startPage, kept.endPage))
        val again = Reads.startedAgain(first, page = null, nowEpochMs = 200)
        assertEquals(listOf<Int?>(null, 350), listOf(again.startPage, again.endPage))
        // The new read may end elsewhere; the old one stays as it was.
        val other = again.copy(endPage = 400)
        assertEquals(350, Reads.of(other, listOf(kept)).first().book.endPage)
        assertEquals(400, Reads.of(other, listOf(kept)).last().book.endPage)
        assertEquals(first.copy(createdEpochMs = 0), Reads.finishedAsBefore(other, kept))
    }

    @Test fun `pages of earlier reads go by their own range`() {
        val b = book(status = BookStatus.READING)
        val past = listOf(PastRead(5, 1, 0, 99, startPage = 200, endPage = 350))
        assertEquals(150.0, Pages.readByDay(listOf(b), past, listOf(read(3, null, 600, readId = 5))).values.sum(), 1e-9)
    }
}
