package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.DailyGoal
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class ReadsTest {
    private fun at(month: Int, day: Int, hour: Int) = LocalDateTime.of(2026, month, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun session(id: Long, month: Int, day: Int, minutes: Int, page: Int? = null, read: Long? = null, book: Long? = 1) = Session(
        id, "2026-%02d-%02d".format(month, day), book, at(month, day, 10), at(month, day, 10) + minutes * 60_000L, page, read,
    )

    private val book = Book(1, "Emma", "Jane Austen", spineColor = "#A94F35", isbn = "9780141439587", createdEpochMs = 0, totalPages = 401)

    /** Read in March from page 101, again in June, and now for the third time. */
    private val past = listOf(PastRead(8, 1, 0, at(6, 30, 12)), PastRead(5, 1, 0, at(3, 20, 12), startPage = 101), PastRead(6, 2, 0, at(1, 1, 1)))
    private val sessions = listOf(
        session(1, 3, 1, 600, read = 5),
        session(2, 6, 1, 300, page = 201, read = 8), session(3, 6, 2, 300, page = 401, read = 8),
        session(4, 9, 1, 60, page = 41), session(5, 9, 2, 30),
        session(6, 9, 2, 500, book = 2),
    )
    private val adjustments = listOf(Adjustment(1, "2026-03-02", 1, 600, 0, readId = 5), Adjustment(2, "2026-09-03", 1, 60, 0))

    private fun summaries(b: Book, latest: Boolean = b.status != BookStatus.READING) =
        Reads.summaries(b, past, sessions, adjustments, ZoneOffset.UTC, 4, at(12, 1, 0), latest)

    @Test fun `labels`() = assertEquals(
        listOf("1st read", "2nd read", "3rd read", "4th read", "11th read", "12th read", "21st read", "112th read"),
        listOf(1, 2, 3, 4, 11, 12, 21, 112).map(Reads::label),
    )

    @Test fun `reads are numbered in the order they happened`() {
        assertEquals(listOf(1 to 5L, 2 to 8L, 3 to null), Reads.of(book, past).map { it.number to it.readId })
        assertEquals(listOf(1), Reads.of(book, emptyList()).map { it.number })
    }

    @Test fun `each read has its own time, days, dates and pace`() {
        val all = summaries(book.copy(status = BookStatus.FINISHED, finishedEpochMs = at(9, 5, 12)))
        assertEquals(listOf(1, 2, 3), all.map { it.number })
        assertTrue(all.all { it.of == 3 })
        // 300 pages from page 101 in 10 hours; 400 in 10 hours; 40 in one hour, noted.
        assertEquals(BookSummary(36_600, 1, 2, "2026-03-01", "2026-03-20", true, 30, 36_000, pagesOfPart = 301), all[0].summary)
        assertEquals(BookSummary(36_000, 2, 2, "2026-06-01", "2026-06-30", true, 40, 18_000), all[1].summary)
        assertEquals(BookSummary(5_460, 2, 3, "2026-09-01", "2026-09-05", true, 40, 2_700), all[2].summary)
    }

    @Test fun `while a book is read again only its finished reads are summed up`() {
        assertEquals(listOf(1, 2), summaries(book).map { it.number })
        assertEquals(listOf(1, 2, 3), summaries(book, latest = true).map { it.number })
        val givenUp = summaries(book.copy(status = BookStatus.ARCHIVED)).last()
        assertFalse(givenUp.summary.finished)
        assertEquals("2026-09-03", givenUp.summary.lastDay)
    }

    @Test fun `a read without time has no summary but keeps its number`() =
        assertEquals(listOf(2), Reads.summaries(book, past, sessions.filter { it.readId != 5L }, emptyList(), ZoneOffset.UTC, 4, 0).map { it.number })

    @Test fun `time, page and time left on the book are those of the latest read`() {
        assertEquals(mapOf(1L to 5_460L, 2L to 30_000L), BookTime.closedSeconds(sessions, adjustments))
        assertEquals(PageProgress(41, 401, 9 * 3600), Pages.progress(book, sessions))
        val fresh = sessions.filter { it.readId != null }
        assertNull(Pages.progress(book, fresh))
        assertTrue(Pages.needsCurrentPage(book, fresh))
        assertFalse(Pages.needsPages(book, fresh, 0, 3600))
    }

    @Test fun `time per book adds all reads`() {
        val total = History.bookTotals(listOf(book), sessions, adjustments, 0).single()
        assertEquals((600 + 600 + 60 + 30) * 60L + 660, total.seconds)
    }

    @Test fun `starting again and taking it back gives the same book`() {
        val finished = book.copy(status = BookStatus.FINISHED, createdEpochMs = 9, finishedEpochMs = 77, startPage = 12, coverUrl = "https://x/c.jpg")
        val again = Reads.startedAgain(finished, null, 500)
        assertEquals(finished.copy(status = BookStatus.READING, createdEpochMs = 500, finishedEpochMs = null, startPage = null), again)
        assertEquals(30, Reads.startedAgain(finished, 30, 500).startPage)
        assertEquals(PastRead(0, 1, 9, 77, 12), Reads.past(finished))
        assertEquals(finished, Reads.finishedAsBefore(again, Reads.past(finished)))
    }

    @Test fun `it can be taken back only while nothing is logged`() {
        val old = sessions.filter { it.readId != null }
        val oldAdjustments = adjustments.filter { it.readId != null }
        assertTrue(Reads.canUndo(book, past, old, oldAdjustments))
        assertFalse(Reads.canUndo(book, past, sessions, oldAdjustments))
        assertFalse(Reads.canUndo(book, past, old, adjustments))
        assertFalse(Reads.canUndo(book, past, old + session(9, 9, 1, 0).copy(endEpochMs = null), oldAdjustments))
        assertFalse(Reads.canUndo(book, emptyList(), emptyList(), emptyList()))
        assertFalse(Reads.canUndo(book.copy(status = BookStatus.ARCHIVED), past, old, oldAdjustments))
    }

    @Test fun `last finish in any read`() {
        assertEquals(at(6, 30, 12), Reads.lastFinishMs(book.copy(status = BookStatus.ARCHIVED), past))
        assertEquals(5L, Reads.lastFinishMs(book.copy(status = BookStatus.FINISHED, finishedEpochMs = 5), past))
        assertNull(Reads.lastFinishMs(book, emptyList()))
    }

    @Test fun `a book being added is matched by ISBN or by title and author`() {
        fun copy(id: Long, status: String, finished: Long? = null) = book.copy(id = id, status = status, finishedEpochMs = finished)
        val books = listOf(copy(1, BookStatus.ARCHIVED), copy(2, BookStatus.FINISHED, 10), copy(3, BookStatus.FINISHED, 20), copy(4, BookStatus.READING))
        assertEquals(4L, Reads.match(books, "EMMA", "Jane Austen", null)!!.id)
        assertEquals(3L, Reads.match(books.dropLast(1), "Another edition", "", "978-0-14-143958-7")!!.id)
        assertEquals(1L, Reads.match(books.take(1), "Emma", "Jane Austen", "123")!!.id)
        assertNull(Reads.match(books, "Emma", "Someone Else", null))
        assertNull(Reads.match(listOf(book.copy(isbn = null)), "Persuasion", "Jane Austen", null))
    }

    @Test fun `an import never starts a finished book again`() {
        val finished = book.copy(status = BookStatus.FINISHED, finishedEpochMs = 5, totalPages = null)
        val plan = GoodreadsImport.plan(listOf(ImportedBook("Emma", "Jane Austen", null, 401)), listOf(finished))
        assertTrue(plan.toAdd.isEmpty())
        assertEquals(finished.copy(totalPages = 401), plan.toRestore.single())
        // Finished, with an older copy in the archive: nothing comes back.
        val both = GoodreadsImport.plan(listOf(ImportedBook("Emma", "Jane Austen", null)), listOf(book.copy(id = 9, status = BookStatus.ARCHIVED), finished))
        assertEquals(1, both.duplicates)
        assertTrue(both.toRestore.isEmpty())
    }

    @Test fun `the session export numbers the reads`() {
        val csv = Export.perSessionCsv(sessions, adjustments, listOf(book), past, listOf(DailyGoal("2026-03-01", 0)), 0, ZoneOffset.UTC)
        // Entry 1 is an adjustment made at time 0; book 2 isn't in the list, so it has no title or number.
        assertEquals(listOf("read", "1", "3", "1", "2", "2", "3", "3", ""), csv.trim().lines().map { it.substringAfterLast(',') })
    }
}
