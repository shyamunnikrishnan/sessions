package app.readingclock.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PageLookupTest {
    private fun book(id: Long, isbn: String?, total: Int? = null, status: String = BookStatus.READING) =
        Book(id = id, title = "Book $id", spineColor = "#A94F35", isbn = isbn, status = status, createdEpochMs = 0, totalPages = total)

    @Test fun `asks only for books being read whose total was never set`() {
        val books = listOf(
            book(1, "978-0-14-312755-0"),
            book(2, "9780143127550"), // the same edition twice
            book(3, null),
            book(4, "9780593135204", total = 496),
            book(5, "9780316129084", total = 0), // cleared by the user
            book(6, "9780394703916", status = BookStatus.FINISHED),
            book(7, "12"),
            book(8, "031612908X"),
            book(9, "9780465026562"),
        )
        assertEquals(listOf("9780143127550", "031612908X"), PageLookup.isbnsToAsk(books, setOf("9780465026562")))
    }

    @Test fun `waits after a failed round, but not for ever if the clock is set back`() {
        val failedAt = 1_000_000_000L
        val retryAt = failedAt + PageLookup.RETRY_MS
        assertEquals(true, PageLookup.waiting(failedAt, retryAt))
        assertEquals(false, PageLookup.waiting(retryAt, retryAt))
        assertEquals(false, PageLookup.waiting(failedAt - 1, retryAt))
        assertEquals(false, PageLookup.waiting(failedAt, 0))
    }
}
