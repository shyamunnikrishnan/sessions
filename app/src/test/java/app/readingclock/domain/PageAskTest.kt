package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageAskTest {
    private val minute = 60_000L
    private val today = "2026-12-28"
    private val books = listOf(Book(1, "Emma", spineColor = "#000000", createdEpochMs = 0))
    private val stopped = Session(5, today, 1, 100 * minute, 130 * minute)
    private val before = Session(4, today, 1, 10 * minute, 20 * minute)
    private val ask = PageAsk.of(stopped)!!

    @Test fun `only a session with a book that lasted a little is worth a question`() {
        assertEquals(PageAsk(5, 130 * minute), ask)
        assertNull(PageAsk.of(stopped.copy(bookId = null)))
        assertNull(PageAsk.of(stopped.copy(endEpochMs = 101 * minute)))
        assertEquals(5L, PageAsk.of(stopped.copy(endEpochMs = 102 * minute))?.sessionId)
        assertNull(PageAsk.of(stopped.copy(endEpochMs = null)))
    }

    @Test fun `it asks about the last session`() = assertEquals(stopped, ask.due(listOf(stopped, before), books, today))

    @Test fun `it lapses`() {
        fun gone(vararg sessions: Session, books: List<Book> = this.books, day: String = today) = assertNull(ask.due(sessions.toList(), books, day))
        gone(before, stopped, Session(6, today, 1, 140 * minute)) // the clock runs again
        gone(before, stopped, Session(6, today, 1, 140 * minute, 150 * minute)) // or ran
        gone(before, stopped.copy(endPage = 30))
        gone(before) // deleted
        gone()
        gone(before, stopped, day = "2026-12-29")
        gone(before, stopped, books = emptyList())
        gone(before, stopped, books = listOf(books[0].copy(status = BookStatus.FINISHED)))
        gone(before, stopped.copy(startEpochMs = 200 * minute, endEpochMs = 230 * minute)) // another one with its number, from a backup
    }
}
