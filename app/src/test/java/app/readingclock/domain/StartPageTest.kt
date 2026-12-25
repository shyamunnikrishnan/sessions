package app.readingclock.domain

import app.readingclock.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartPageTest {
    private fun book(start: Int?) = Book(id = 1, title = "Emma", spineColor = "#A94F35", createdEpochMs = 0, startPage = start)

    @Test fun `0 and 1 are the beginning`() {
        listOf(null, 0, 1).forEach {
            assertNull(StartPage.known(book(it)))
            assertNull(StartPage.edited(book(50), before = 50, typed = it).startPage)
        }
        assertEquals(2, StartPage.known(book(2)))
    }

    @Test fun `a typed page is stored`() {
        assertEquals(120, StartPage.edited(book(null), before = null, typed = 120).startPage)
        assertEquals(12, StartPage.edited(book(120), before = 120, typed = 12).startPage)
    }

    /** Page 1 may be the current page of a book not timed yet. */
    @Test fun `saving without a change keeps what is stored`() {
        assertEquals(1, StartPage.edited(book(1), before = null, typed = null).startPage)
        assertEquals(120, StartPage.edited(book(120), before = 120, typed = 120).startPage)
    }
}
