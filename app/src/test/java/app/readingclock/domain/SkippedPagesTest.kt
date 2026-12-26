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

/** Stretches skipped in the middle of a book. */
class SkippedPagesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.parse("2026-12-26")
    private val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

    private fun book(skip: String? = "120-164", start: Int? = null, end: Int? = null, total: Int? = 450, words: Int? = null, part: Boolean = false, status: String = BookStatus.READING, id: Long = 1) =
        Book(id, "B$id", spineColor = "#A94F35", createdEpochMs = 0, status = status, totalPages = total, startPage = start, endPage = end, skippedPages = skip, wordCount = words, wordsOfPart = part)

    private var next = 1L
    private fun read(ago: Int, page: Int?, minutes: Int = 60, bookId: Long = 1, readId: Long? = null): Session {
        val day = today.minusDays(ago.toLong())
        val start = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        return Session(next++, day.toString(), bookId, start, start + minutes * 60_000L, page, readId)
    }

    // The type

    @Test fun `going over a skipped stretch counts only what was read`() {
        val p = PagesToRead.of(book())
        assertEquals(7, p.between(118, 170))
        assertEquals(18, p.between(100, 118))
        assertEquals(30, p.between(170, 200))
        // From or to a page inside it, it is as if the reader stood before it.
        assertEquals(1, p.between(118, 140))
        assertEquals(6, p.between(140, 170))
        assertEquals(0, p.between(130, 150))
        assertEquals(0, p.between(170, 118))
        assertEquals(52, PagesToRead.of(book(skip = null)).between(118, 170))
    }

    @Test fun `several stretches, and with a start and an end`() {
        val b = book(skip = "120-164,200-209", start = 20, end = 350)
        assertEquals(330 - 45 - 10, PagesToRead.inAll(b))
        assertEquals(449 - 45, PagesToRead.inAll(book()))
        assertEquals(449, PagesToRead.inAll(book(skip = null)))
        assertNull(PagesToRead.inAll(book(total = null)))
        assertEquals(132 - 45 - 10, PagesToRead.of(b).between(118, 250))
    }

    @Test fun `a stretch at the start or the end`() {
        assertEquals(449 - 13, PagesToRead.inAll(book(skip = "1-14")))
        assertEquals(449 - 100, PagesToRead.inAll(book(skip = "351-450")))
        assertEquals(0, PagesToRead.of(book(skip = "351-450")).between(350, 450))
    }

    @Test fun `a page at each place, as printed in the book`() {
        val p = PagesToRead.of(book(skip = "120-164,200-209"))
        for (page in listOf(1, 119, 165, 199, 210, 400)) assertEquals(page, p.pageAt(p.place(page)))
        assertEquals(119, p.pageAt(p.place(140)))
    }

    @Test fun `stretches are put in order and joined`() {
        assertEquals(listOf(10..20), SkippedPages.joined(listOf(15..20, 10..14)))
        assertEquals(listOf(10..30, 40..40), SkippedPages.joined(listOf(40..40, 10..30, 12..18)))
        assertEquals(listOf(10..20, 22..25), SkippedPages.joined(listOf(22..25, 10..20)))
        assertEquals(listOf(5..6), SkippedPages.joined(listOf(9..3, 5..6, -2..4)))
        assertEquals("10-20,22-25", SkippedPages.text(listOf(22..25, 10..20)))
        assertNull(SkippedPages.text(emptyList()))
        assertEquals(listOf(120..164, 200..209), SkippedPages.parse("120-164,200-209"))
        assertEquals(listOf(120..164), SkippedPages.parse(" 120-164,x-3,7,,5-,9-8-7"))
        assertEquals(emptyList<IntRange>(), SkippedPages.parse(null))
    }

    @Test fun `what is wrong with a stretch`() {
        fun problem(vararg rows: Pair<Int?, Int?>, range: PageRange = PageRange(20, 350)) = range.skipProblem(rows.toList(), 450)
        assertNull(problem(120 to 164))
        assertNull(problem(120 to 120, 20 to 30, 340 to 350))
        assertNull(problem())
        assertNull(problem(null to null))
        assertNull(problem(400 to 420, range = PageRange(null, null)))
        assertEquals(RangeProblem.UNFINISHED, problem(120 to null))
        assertEquals(RangeProblem.UNFINISHED, problem(null to 164))
        assertEquals(RangeProblem.BACKWARDS, problem(164 to 120))
        assertEquals(RangeProblem.OUTSIDE, problem(10 to 30))
        assertEquals(RangeProblem.OUTSIDE, problem(340 to 351))
        assertEquals(RangeProblem.OUTSIDE, problem(440 to 451, range = PageRange(null, null)))
        assertEquals(RangeProblem.NOTHING_LEFT, problem(20 to 200, 201 to 350))
        assertEquals(RangeProblem.NOTHING_LEFT, problem(21 to 350))
    }

    @Test fun `in words`() {
        assertNull(SkippedPages.line(emptyList()))
        assertEquals("Skipping pages 120 to 164", SkippedPages.line(listOf(120..164)))
        assertEquals("Skipping page 120", SkippedPages.line(listOf(120..120)))
        assertEquals("Skipping pages 120 to 164 and 200", SkippedPages.line(listOf(120..164, 200..200)))
        assertEquals("Skipping 3 parts of the book", SkippedPages.line(listOf(1..2, 4..5, 7..8)))
    }

    // Time left and pace

    private fun left(b: Book, s: List<Session>) = Pages.progress(b, s)!!

    @Test fun `time left leaves out only what is still ahead`() {
        // 30 pages an hour up to page 91.
        val s = listOf(read(3, 31), read(2, 61), read(1, 91))
        assertEquals(359 * 120L, left(book(skip = null), s).secondsLeft)
        assertEquals((359 - 45) * 120L, left(book(), s).secondsLeft)
        assertEquals((359 - 45 - 10) * 120L, left(book(skip = "120-164,200-209"), s).secondsLeft)
        assertEquals((259 - 45) * 120L, left(book(end = 350), s).secondsLeft)
        // As printed in the book.
        assertEquals("Page 91 of 450", left(book(), s).pageText)
        // One wholly behind takes its pages off the pace instead: 80 pages in 3 hours.
        assertEquals(359 * 3 * 3600L / 80, left(book(skip = "40-49"), s).secondsLeft)
        // All the rest is skipped: nothing left.
        assertNull(left(book(skip = "92-450"), s).secondsLeft)
    }

    @Test fun `pace over a stretch, and a page noted inside it`() {
        // Pages 2 to 119 in four hours, then 165 to 170 in twelve minutes: 30 an hour throughout.
        val over = listOf(read(3, 119, minutes = 236), read(2, 170, minutes = 12))
        assertEquals(30, Pages.perHour(book(), over))
        assertEquals(280 * 120L, left(book(), over).secondsLeft)
        val inside = listOf(read(3, 119, minutes = 236), read(2, 140, minutes = 0), read(1, 170, minutes = 12))
        assertEquals(30, Pages.perHour(book(), inside))
        assertEquals(280 * 120L, left(book(), inside).secondsLeft)
        // Standing inside it: what comes after is still to go.
        assertEquals(286 * 120L, left(book(), inside.take(2)).secondsLeft)
        assertEquals("Page 140 of 450", left(book(), inside.take(2)).pageText)
    }

    @Test fun `time spent inside a stretch is no part of the pace`() {
        // 30 pages an hour to page 119, then an hour of leafing through the notes, and on from there.
        val s = listOf(read(5, 60, minutes = 118), read(4, 119, minutes = 118), read(3, 140), read(2, 160), read(1, 194, minutes = 60))
        assertEquals(30, Pages.perHour(book(), s))
        assertEquals((450 - 194) * 120L, left(book(), s).secondsLeft)
        // Page 119 to 140 is 21 pages inside; one page before it takes its share of the time.
        val p = PagesToRead.of(book())
        assertEquals(1 / 22.0, p.timeShare(118, 140), 1e-9)
        assertEquals(0.0, p.timeShare(119, 140), 1e-9)
        assertEquals(0.0, p.timeShare(130, 164), 1e-9)
        assertEquals(1.0, p.timeShare(118, 170), 1e-9)
        assertEquals(1.0, p.timeShare(140, 170), 1e-9)
        // Staying on a page is time without getting further, there as anywhere.
        assertEquals(1.0, p.timeShare(140, 140), 1e-9)
    }

    @Test fun `a stretch added later recalculates what was read`() {
        val s = listOf(read(3, 119, minutes = 236), read(2, 170, minutes = 12))
        assertEquals(41, Pages.perHour(book(skip = null), s))
        assertEquals(30, Pages.perHour(book(), s))
        assertEquals(169.0, Pages.readByDay(listOf(book(skip = null)), emptyList(), s).values.sum(), 1e-9)
        assertEquals(124.0, Pages.readByDay(listOf(book()), emptyList(), s).values.sum(), 1e-9)
    }

    @Test fun `the pace chart has no hole where pages were skipped`() {
        // 30 pages an hour; the third session goes over the skipped pages.
        val s = listOf(read(5, 61, 120), read(4, 111, 100), read(3, 176, 40), read(2, 206), read(1, 236))
        val course = Pages.paceCourse(book(), s)!!
        assertEquals(List(course.perHour.size) { 30L }, course.perHour.map { Math.round(it!!) })
        // Page 236 is the 190th to be read, after page 1.
        assertEquals(1 to 191, course.from to course.to)
        assertEquals(1 to 236, course.firstPage to course.lastPage)
        // Pages read without the clock still leave one: 61 to 111 in a minute.
        assertEquals(true, null in Pages.paceCourse(book(), listOf(s[0], read(4, 111, 1)) + s.drop(2))!!.perHour)
    }

    // A finished read

    @Test fun `a finished read without notes`() {
        val s = listOf(read(3, null, minutes = 600))
        assertEquals(40, Pages.perHour(book(status = BookStatus.FINISHED), s))
        assertEquals(26, Pages.perHour(book(start = 20, end = 325, status = BookStatus.FINISHED), s))
        assertEquals(404.0, Pages.readByDay(listOf(book(status = BookStatus.FINISHED)), emptyList(), s).values.sum(), 1e-9)
        assertEquals(1.0, Pages.timedShare(book(status = BookStatus.FINISHED), s, null, 36_000)!!, 1e-9)
    }

    @Test fun `an earlier read goes by its own stretches`() {
        val past = listOf(PastRead(5, 1, 0, 99, endPage = 350, skippedPages = "101-200"))
        val s = listOf(read(9, null, 600, readId = 5))
        assertEquals(249.0, Pages.readByDay(listOf(book(skip = null)), past, s).values.sum(), 1e-9)
        assertEquals("101-200", Reads.of(book(), past).first().book.skippedPages)
        assertEquals("120-164", Reads.of(book(), past).last().book.skippedPages)
    }

    @Test fun `reading again keeps them, and undoing it brings the old ones back`() {
        val first = book(status = BookStatus.FINISHED).copy(finishedEpochMs = 99)
        val again = Reads.startedAgain(first, page = null, nowEpochMs = 200)
        assertEquals("120-164", again.skippedPages)
        assertEquals("120-164", Reads.finishedAsBefore(again.copy(skippedPages = null), Reads.past(first)).skippedPages)
    }

    // Words

    @Test fun `the words of a stretch come off`() {
        fun words(b: Book) = WordCount.ofRead(b, b)!!
        assertEquals(90_000 * 0.9, words(book(words = 90_000)), 1e-9)
        assertEquals(90_000 * (350 - 20 - 45) / 450.0, words(book(words = 90_000, start = 20, end = 350)), 1e-9)
        assertEquals(60_000.0, words(book(words = 60_000, part = true)), 1e-9)
        assertEquals(60_000 / 404.0, WordCount.aPage(book(words = 60_000, part = true))!!, 1e-9)
        assertEquals(90_000 / 449.0, WordCount.aPage(book(words = 90_000))!!, 1e-9)
    }

    // How many pages were read, as one would count them

    @Test fun `the pages of a part`() {
        fun count(b: Book, reached: Int? = null) = PagesToRead.countOfPart(b, reached)
        assertNull(count(book(skip = null)))
        assertNull(count(book(skip = null, total = null)))
        assertNull(count(book(skip = null, end = 450)))
        assertEquals(405, count(book()))
        assertEquals(350, count(book(skip = null, end = 350)))
        assertEquals(431, count(book(skip = null, start = 20)))
        assertEquals(331 - 45, count(book(start = 20, end = 350)))
        assertEquals(350, count(book(skip = null, end = 350, total = null)))
        assertEquals(436, count(book(skip = "1-14")))
        assertEquals(350, count(book(skip = "351-450")))
        // Whoever read on past the end read the rest too.
        assertNull(count(book(skip = null, end = 350), reached = 400))
        assertEquals(405, count(book(end = 350), reached = 400))
    }

    // The book's page

    @Test fun `the graph takes the skipped pages out and keeps their numbers`() {
        val s = listOf(read(3, 119), read(2, 170), read(1, 200))
        val b = book(start = 20, end = 350)
        val g = BookPage.of(b, listOf(b), emptyList(), s, emptyList(), Settings(), null, zone, now).graph!!
        assertEquals(listOf(20.0, 119.0, 170.0, 200.0, 200.0), g.read.map { it.page })
        assertEquals(listOf(20.0, 119.0, 125.0, 155.0, 155.0), g.read.map { it.height })
        assertEquals(350.0 to 305.0, g.finish!!.page to g.finish!!.height)
        assertEquals(20.0 to 305.0, g.bottom to g.top)
        assertEquals(20 to 350, g.startPage to g.totalPages)
    }

    // Finishing

    @Test fun `the end is reached before skipped pages at the back`() {
        val b = book(skip = "351-450")
        assertEquals(false, PageRange.reachesEnd(b, 300, 349))
        assertEquals(true, PageRange.reachesEnd(b, 300, 350))
        assertEquals(false, PageRange.reachesEnd(b, 350, 450))
        assertEquals(true, PageRange.reachesEnd(book(), 100, 450))
    }

    @Test fun `another range when finishing keeps the stretches inside it`() {
        assertEquals("120-164", PageRange(1, 450).on(book()).skippedPages)
        assertEquals("120-150", PageRange(1, 150).on(book(skip = "120-164,200-209")).skippedPages)
        assertNull(PageRange(170, null).on(book()).skippedPages)
        // Read from the first page to the last: nothing to ask, whatever was skipped.
        assertNull(PageRange.toAsk(book(), reached = 450))
        assertEquals(PageRange(1, 450), PageRange.toAsk(book(), reached = 300))
    }
}
