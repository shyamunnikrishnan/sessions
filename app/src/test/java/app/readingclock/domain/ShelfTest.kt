package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun ms(time: String) = LocalDateTime.parse(time).atZone(zone).toInstant().toEpochMilli()

    private fun book(id: Long, finished: String?, status: String = BookStatus.FINISHED, created: Long = id) =
        Book(id = id, title = "Book $id", spineColor = "#A94F35", status = status, createdEpochMs = created, finishedEpochMs = finished?.let(::ms))

    private fun shelf(books: List<Book>, past: List<PastRead> = emptyList()) =
        Shelf.of(books, past, zone, resetHour = 4).map { y -> y.year to y.books.map { it.book.id } }

    @Test fun newestYearAndNewestBookFirst() {
        val books = listOf(book(1, "2025-03-01T12:00"), book(2, "2026-02-01T12:00"), book(3, "2026-11-01T12:00"), book(4, "2023-05-01T12:00"))
        assertEquals(listOf(2026 to listOf(3L, 2L), 2025 to listOf(1L), 2023 to listOf(4L)), shelf(books))
    }

    @Test fun booksWithoutADateComeLast() {
        assertEquals(listOf(2025 to listOf(2L), null to listOf(3L, 1L)), shelf(listOf(book(1, null), book(2, "2025-03-01T12:00"), book(3, null))))
    }

    @Test fun onlyFinishedBooks() {
        val books = listOf(book(1, null, BookStatus.READING), book(2, null, BookStatus.ARCHIVED))
        assertEquals(emptyList<Any>(), shelf(books, listOf(PastRead(id = 1, bookId = 1, createdEpochMs = 0, finishedEpochMs = ms("2025-03-01T12:00")))))
    }

    @Test fun aBookReadAgainStandsOnceUnderItsLatestFinish() {
        val past = listOf(PastRead(id = 1, bookId = 1, createdEpochMs = 0, finishedEpochMs = ms("2024-03-01T12:00")))
        assertEquals(listOf(2026 to listOf(1L)), shelf(listOf(book(1, "2026-03-01T12:00")), past))
    }

    @Test fun theYearEndsWithItsLastReadingDay() {
        // At one in the morning on January 1 it is still December 31, as in Stats.
        val shelf = Shelf.of(listOf(book(1, "2026-01-01T01:00"), book(2, "2026-01-01T05:00")), emptyList(), zone, resetHour = 4)
        assertEquals(listOf(2026, 2025), shelf.map { it.year })
        assertEquals("2025-12-31", shelf[1].books.single().dayKey)
    }

    @Test fun finishedOnTheSameDayTheOneBegunLastComesFirst() {
        assertEquals(listOf(2026 to listOf(1L, 2L)), shelf(listOf(book(2, "2026-03-01T12:00", created = 5), book(1, "2026-03-01T12:00", created = 9))))
    }
}
