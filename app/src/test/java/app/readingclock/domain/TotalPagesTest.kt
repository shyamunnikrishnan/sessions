package app.readingclock.domain

import app.readingclock.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TotalPagesTest {
    private fun book(total: Int?) = Book(id = 1, title = "Emma", spineColor = "#A94F35", createdEpochMs = 0, totalPages = total)

    @Test fun `book data fills only a total that was never set`() {
        assertEquals(300, TotalPages.filled(book(null), 300).totalPages)
        assertEquals(320, TotalPages.filled(book(320), 300).totalPages)
        assertEquals(TotalPages.CLEARED, TotalPages.filled(book(TotalPages.CLEARED), 300).totalPages)
        assertNull(TotalPages.filled(book(null), null).totalPages)
        assertNull(TotalPages.filled(book(null), TotalPages.CLEARED).totalPages)
    }

    @Test fun `a total typed while a lookup runs wins, whichever is stored first`() {
        val typedFirst = TotalPages.filled(TotalPages.edited(book(null), before = null, typed = 320), 300)
        val lookupFirst = TotalPages.edited(TotalPages.filled(book(null), 300), before = null, typed = 320)
        assertEquals(320, typedFirst.totalPages)
        assertEquals(320, lookupFirst.totalPages)
    }

    @Test fun `saving a sheet without touching the total keeps one filled in meanwhile`() {
        val filled = TotalPages.filled(book(null), 300)
        assertEquals(300, TotalPages.edited(filled, before = null, typed = null).totalPages)
    }

    @Test fun `emptying a total clears it for good`() {
        val cleared = TotalPages.edited(book(300), before = 300, typed = null)
        assertNull(TotalPages.known(cleared))
        assertNull(TotalPages.known(TotalPages.filled(cleared, 300)))
        assertEquals(310, TotalPages.known(TotalPages.edited(cleared, before = null, typed = 310)))
    }

    @Test fun `a book left without a total can still be filled`() {
        assertEquals(300, TotalPages.filled(TotalPages.edited(book(null), null, null), 300).totalPages)
    }

    @Test fun `counts that can't be pages are ignored`() {
        assertEquals(224, TotalPages.fromData(224))
        assertEquals(224, TotalPages.fromData(224, "Paperback"))
        assertEquals(224, TotalPages.fromData(224, ""))
        listOf(null, 0, 1, -5, 100_000).forEach { assertNull(TotalPages.fromData(it)) }
        listOf("Audio CD", "audio cd", "Audiobook", "Audible Audio", "MP3 CD", "Audio Cassette").forEach {
            assertNull(it, TotalPages.fromData(224, it))
        }
    }
}
