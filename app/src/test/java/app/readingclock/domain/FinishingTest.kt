package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishingTest {
    private fun book(total: Int? = 400, start: Int? = 31, skip: String? = null, id: Long = 1) =
        Book(id, "B$id", spineColor = "#A94F35", createdEpochMs = 0, totalPages = total, startPage = start, skippedPages = skip, wordCount = 100_000)

    private var next = 1L
    private fun read(hours: Double, to: Int?, from: Int? = null, bookId: Long = 1): Session {
        val start = next * 86_400_000L
        return Session(next++, "2026-12-%02d".format(next), bookId, start, start + (hours * 3_600_000).toLong(), to, null, from)
    }

    private fun lines(b: Book, s: List<Session>, range: PageRange) =
        Finishing.lines(b, s, range).map { listOf<Any?>(it.sessions.map { x -> s.indexOf(x) }, it.from, it.to) }

    /** The book and its sessions after finishing it with [range] and the lines as they were filled in. */
    private fun finished(b: Book, s: List<Session>, range: PageRange, fill: Boolean = true): Pair<Book, List<Session>> {
        val done = range.on(b).copy(status = BookStatus.FINISHED, finishedEpochMs = 1)
        val pages = if (!fill) emptyList() else Finishing.lines(b, s, range).mapNotNull { l -> if (l.from == null || l.to == null) null else SessionPages(l.sessions.map { it.id }, l.from!!, l.to!!) }
        val changed = Finishing.changed(b, done, s, pages).associateBy { it.id }
        return done to s.map { changed[it.id] ?: it }
    }

    /** 20 pages an hour, and the book counts for the reading speed. */
    private fun assertRight(b: Book, s: List<Session>) {
        assertEquals(20, Pages.perHour(b, s))
        val other = b.copy(id = 2, startPage = null)
        val all = s + read(20.0, 400, bookId = 2)
        assertEquals(2, ReadingSpeed.workedOut(listOf(b, other), emptyList(), all, emptyList())!!.books)
    }

    private val whole = PageRange(1, 400)
    private val main get() = listOf(read(8.5, 200), read(10.0, 400))

    @Test fun `the introduction read last, in a session of its own`() {
        for (noted in listOf(30, null, 400)) {
            val s = main + read(1.5, noted)
            // Only once From says that it was read.
            assertEquals("$noted", if (noted == 400) 0 else 1, lines(book(), s, PageRange(31, 400)).size)
            assertEquals("$noted", listOf(listOf(listOf(2), 1, 30)), lines(book(), s, whole))
            val (b, after) = finished(book(), s, whole)
            assertRight(b, after)
            assertEquals("$noted", listOf(31, null, 1), after.map { it.fromPage })
            assertEquals("$noted", 398.0, Pages.readByDay(listOf(b), emptyList(), after).values.sum(), 1e-9)
            assertEquals(1.0, Pages.timedShare(b, after, null, 72_000)!!, 0.01)
        }
    }

    @Test fun `the introduction read last, right after the ending`() {
        for (noted in listOf(30, null, 400)) {
            val s = listOf(read(8.5, 200), read(9.0, 380), read(2.5, noted))
            assertEquals("$noted", if (noted == 400) emptyList<Any>() else listOf(listOf(listOf(2), 380, 400)), lines(book(), s, whole))
            val (b, after) = finished(book(), s, whole)
            assertRight(b, after)
            assertEquals("$noted", 399.0, Pages.readByDay(listOf(b), emptyList(), after).values.sum(), 1e-9)
        }
    }

    @Test fun `what isn't filled in stays without pages`() {
        val s = main + read(1.5, null)
        val (b, after) = finished(book(), s, whole, fill = false)
        assertEquals(20, Pages.perHour(b, after)) // 369 pages in 18.5 hours
        assertEquals(listOf(31, null, null), after.map { it.fromPage })
    }

    @Test fun `a book added halfway keeps its pace`() {
        val s = listOf(read(2.5, 225), read(2.5, 300))
        val b = book(total = 300, start = 150)
        assertEquals(emptyList<Any>(), lines(b, s, PageRange(1, 300)))
        val (done, after) = finished(b, s, PageRange(1, 300))
        assertEquals(30, Pages.perHour(done, after))
        assertEquals(150.0, Pages.readByDay(listOf(done), emptyList(), after).values.sum(), 1e-9)
        assertEquals(150 / 299.0, Pages.timedShare(done, after, null, 18_000)!!, 1e-9)
        // Without a single page noted, the time still goes from 150 on.
        val none = listOf(read(2.5, null), read(2.5, null))
        assertEquals(emptyList<Any>(), lines(b, none, PageRange(150, 300)))
        assertEquals(listOf(listOf(listOf(0, 1), 150, 300)), lines(b, none, PageRange(1, 300)))
        for (fill in listOf(true, false)) finished(b, none, PageRange(1, 300), fill).let { (d, a) -> assertEquals(30, Pages.perHour(d, a)) }
    }

    @Test fun `what is left at the end is filled in`() {
        val s = listOf(read(14.0, 280), read(1.0, null), read(1.0, null))
        val b = book(start = null)
        assertEquals(listOf(listOf(listOf(1, 2), 280, 300)), lines(b, s, PageRange(1, 300)))
        // The two share it by time.
        val (done, after) = finished(b, s, PageRange(1, 300))
        assertEquals(listOf(null, 280, null), after.map { it.fromPage })
        assertEquals(listOf(280, null, 300), after.map { it.endPage })
        assertEquals(10.0, Pages.readByDay(listOf(done), emptyList(), after)[s[1].dayKey]!!, 1e-9)
        assertEquals(emptyList<Any>(), PageTrail.of(done, after).waiting)
        // More than anyone reads in that time: not all of it was timed.
        assertEquals(listOf(listOf(listOf(1), 100, null)), lines(b, listOf(read(5.0, 100), read(1.0, null)), PageRange(1, 400)))
    }

    @Test fun `time in the middle has its gap, and no pages of others`() {
        val s = listOf(read(5.0, 100), read(2.0, null), read(5.0, 250, from = 150), read(7.5, 400))
        assertEquals(listOf(listOf(listOf(1), 100, 150)), lines(book(start = null), s, whole))
        val (b, after) = finished(book(start = null), s, whole)
        assertEquals(399.0, Pages.readByDay(listOf(b), emptyList(), after).values.sum(), 1e-9)
    }

    @Test fun `two sessions with the introduction share it`() {
        val s = main + listOf(read(1.0, null), read(0.5, 30))
        assertEquals(listOf(listOf(listOf(2, 3), 1, 30)), lines(book(), s, whole))
        finished(book(), s, whole).let { (b, after) -> assertRight(b, after) }
    }

    @Test fun `the ending without a note, and then the introduction with one`() {
        val s = listOf(read(8.5, 200), read(9.0, 380), read(1.0, null), read(1.5, 30))
        assertEquals(listOf(listOf(listOf(2), 380, 400), listOf(listOf(3), 1, 30)), lines(book(), s, whole))
        finished(book(), s, whole).let { (b, after) -> assertRight(b, after) }
    }

    @Test fun `with skipped pages`() {
        val b = book(skip = "100-139")
        val s = listOf(read(8.0, 231), read(8.5, 400), read(1.5, null))
        assertEquals(listOf(listOf(listOf(2), 1, 30)), lines(b, s, whole))
        val (done, after) = finished(b, s, whole)
        assertEquals(20, Pages.perHour(done, after)) // 329 and 29 pages in 18 hours
        assertEquals(358.0, Pages.readByDay(listOf(done), emptyList(), after).values.sum(), 1e-9)
    }

    @Test fun `it asks when there is time without pages and nothing else`() {
        val plain = book(start = null)
        assertNull(Finishing.toAsk(plain, main))
        assertEquals(whole, Finishing.toAsk(plain, main + read(1.0, null)))
        // A book without a total, once pages were noted.
        val open = book(total = null, start = null)
        assertNull(Finishing.toAsk(open, main))
        assertEquals(PageRange(1, null), Finishing.toAsk(open, main + read(1.0, null)))
        assertEquals(listOf(listOf(listOf(2), 400, 420)), lines(open, main + read(1.0, null), PageRange(1, 420)))
        assertNull(Finishing.toAsk(open, listOf(read(1.0, null), read(1.0, null))))
    }

    @Test fun `an unchanged start changes nothing`() {
        val s = main + read(1.0, null)
        assertTrue(Finishing.changed(book(), book(), s, emptyList()).isEmpty())
        assertTrue(Finishing.changed(book(), book(start = 50), s, emptyList()).isEmpty())
        assertTrue(Finishing.changed(book(start = null), book(start = null), s, emptyList()).isEmpty())
    }
}
