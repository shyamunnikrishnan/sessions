package app.readingclock.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PageLookupTest {
    private fun book(id: Long, isbn: String?, total: Int? = null, status: String = BookStatus.READING, language: String? = "en") =
        Book(id = id, title = "Book $id", spineColor = "#A94F35", isbn = isbn, status = status, createdEpochMs = 0, totalPages = total, language = language)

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
        assertEquals(listOf("9780143127550", "031612908X"), ask(books, setOf("9780465026562")))
    }

    private fun ask(books: List<Book>, withoutPages: Set<String> = emptySet(), withoutLanguage: Set<String> = emptySet()) =
        PageLookup.isbnsToAsk(books, withoutPages, withoutLanguage).sorted().reversed()

    @Test fun `asks for the language of every book, once`() {
        val books = listOf(
            book(1, "9780143127550", total = 5, status = BookStatus.FINISHED, language = null),
            book(2, "9780593135204", total = 5, status = BookStatus.ARCHIVED, language = null),
            book(3, "9780316129084", total = 5, status = BookStatus.FINISHED, language = ""), // cleared by the user
            book(4, "9780394703916", total = 5, language = "ml"),
            book(5, "9780465026562", language = null), // needs both
        )
        assertEquals(listOf("9780593135204", "9780465026562", "9780143127550"), ask(books))
        assertEquals(listOf("9780465026562"), ask(books, withoutLanguage = setOf("9780143127550", "9780593135204", "9780465026562")))
        assertEquals(emptyList<String>(), ask(books, setOf("9780465026562"), setOf("9780143127550", "9780593135204", "9780465026562")))
    }

    @Test fun `a long list is spread over rounds, books being read first`() {
        val finished = (100L..160L).map { book(it, "9780000000$it", total = 5, status = BookStatus.FINISHED, language = null) }
        val asked = PageLookup.isbnsToAsk(finished + book(1, "9780143127550"), emptySet(), emptySet())
        assertEquals(PageLookup.MAX_PER_ROUND, asked.size)
        assertEquals("9780143127550", asked.first())
    }

    @Test fun `an answer fills only what was never set`() {
        val edition = Edition("Book 1", 310, "ml")
        fun result(b: Book) = PageLookup.filled(b, edition).let { it.totalPages to it.language }
        assertEquals(310 to "ml", result(book(1, null, language = null)))
        assertEquals(310 to "ml", result(book(1, null, language = null, status = BookStatus.FINISHED)))
        assertEquals(0 to "", result(book(1, null, total = 0, language = "")))
        assertEquals(12 to "en", result(book(1, null, total = 12)))
        // The ISBN is that of a translation: pages as before, for a book being read, but no language.
        assertEquals(310 to null, result(book(22, null, language = null)))
        assertEquals(null to null, result(book(22, null, language = null, status = BookStatus.FINISHED)))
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
