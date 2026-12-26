package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingSpeedTest {
    private val hour = 3_600_000L
    private fun book(id: Long, words: Int?, pages: Int? = 300, status: String = BookStatus.FINISHED, start: Int? = null) =
        Book(id = id, title = "B$id", spineColor = "#A94F35", createdEpochMs = 0, totalPages = pages, startPage = start, status = status, wordCount = words)

    private var next = 1L
    private fun read(bookId: Long, hours: Double, page: Int? = null, readId: Long? = null) =
        Session(next, "2026-12-01", bookId, next * 100 * hour, next++ * 100 * hour + (hours * hour).toLong(), page, readId)

    private fun speed(books: List<Book>, sessions: List<Session>, past: List<PastRead> = emptyList(), adjustments: List<Adjustment> = emptyList()) =
        ReadingSpeed.workedOut(books, past, sessions, adjustments)

    @Test fun `all words over all minutes, from two books on`() {
        // 90,000 words in 5 hours and 60,000 in 5: 250 words a minute.
        val books = listOf(book(1, 90_000), book(2, 60_000))
        val sessions = listOf(read(1, 5.0), read(2, 5.0))
        assertEquals(WorkedOutSpeed(250, 2), speed(books, sessions))
        assertNull(speed(books.take(1), sessions))
        assertNull(speed(listOf(books[0], book(2, null)), sessions))
        assertNull(speed(listOf(books[0], book(2, 60_000, status = BookStatus.READING)), sessions))
        assertNull(speed(listOf(books[0], book(2, 60_000, status = BookStatus.ARCHIVED)), sessions))
    }

    @Test fun `two reads of one book are one book`() {
        val books = listOf(book(1, 90_000), book(2, 60_000))
        val past = listOf(PastRead(4, 1, 0, 1))
        val twice = listOf(read(1, 5.0, readId = 4), read(1, 5.0))
        assertNull(speed(books, twice, past))
        assertEquals(WorkedOutSpeed(267, 2), speed(books, twice + read(2, 5.0), past)) // 240,000 in 15 hours
    }

    @Test fun `a book mostly read without the clock doesn't count`() {
        val two = listOf(book(1, 90_000), book(2, 60_000))
        val sessions = listOf(read(1, 5.0), read(2, 5.0))
        // 300 pages in an hour and a half is over 150 an hour.
        assertEquals(2, speed(two + book(3, 60_000), sessions + read(3, 1.5))!!.books)
        // Without pages, 90,000 words in two hours is over 700 a minute.
        assertEquals(2, speed(two + book(3, 90_000, pages = null), sessions + read(3, 2.0))!!.books)
        assertEquals(3, speed(two + book(3, 90_000, pages = null), sessions + read(3, 5.0))!!.books)
        // Nor one that was never timed.
        assertEquals(2, speed(two + book(3, 90_000), sessions)!!.books)
    }

    @Test fun `noted pages show what was read without the clock`() {
        val two = listOf(book(1, 90_000), book(2, 60_000), book(3, 90_000))
        val sessions = listOf(read(1, 5.0), read(2, 5.0))
        // From page 100 to 200 in ten minutes: a third of the book is missing, though 300 in 4 hours looks right.
        val gap = listOf(read(3, 2.0, 100), read(3, 10 / 60.0, 200), read(3, 2.0, 300))
        assertEquals(2, speed(two, sessions + gap)!!.books)
        // Unless that time was added by hand.
        assertEquals(3, speed(two, sessions + gap, adjustments = listOf(Adjustment(1, "2026-12-01", 3, 5400, 0)))!!.books)
        // A small gap is let pass.
        val small = listOf(read(3, 2.0, 100), read(3, 5 / 60.0, 140), read(3, 3.0, 300))
        assertEquals(3, speed(two, sessions + small)!!.books)
    }

    @Test fun `a book begun further on counts from there`() {
        // Half of 120,000 words in 4 hours.
        val books = listOf(book(1, 60_000), book(2, 120_000, start = 150))
        assertEquals(WorkedOutSpeed(250, 2), speed(books, listOf(read(1, 4.0), read(2, 4.0))))
        assertNull(speed(listOf(books[0], book(2, 120_000, pages = null, start = 150)), listOf(read(1, 4.0), read(2, 4.0))))
    }

    @Test fun `the typed figure stands in, and stays the user's choice`() {
        val worked = WorkedOutSpeed(243, 2)
        assertNull(ReadingSpeed.inUse(Settings(), null))
        assertEquals(300, ReadingSpeed.inUse(Settings(readingSpeed = 300), null))
        assertEquals(243, ReadingSpeed.inUse(Settings(readingSpeed = 300), worked))
        assertEquals(300, ReadingSpeed.inUse(Settings(readingSpeed = 300, ownReadingSpeed = true), worked))
        assertEquals(243, ReadingSpeed.inUse(Settings(ownReadingSpeed = true), worked))
    }

    @Test fun `the message comes once, with the first figure`() {
        val worked = WorkedOutSpeed(243, 2)
        assertEquals(SpeedMessage.WAIT, ReadingSpeed.message(told = false, Settings(), null))
        assertEquals(SpeedMessage.SHOW, ReadingSpeed.message(told = false, Settings(), worked))
        // A typed figure was only a stand-in.
        assertEquals(SpeedMessage.SHOW, ReadingSpeed.message(told = false, Settings(readingSpeed = 300), worked))
        // Not again with another figure, nor after there was none for a while.
        assertEquals(SpeedMessage.OVER, ReadingSpeed.message(told = true, Settings(), WorkedOutSpeed(250, 3)))
        assertEquals(SpeedMessage.OVER, ReadingSpeed.message(told = true, Settings(), null))
    }

    @Test fun `no message for a figure the user already passed over`() {
        val worked = WorkedOutSpeed(243, 2)
        assertEquals(SpeedMessage.OVER, ReadingSpeed.message(told = false, Settings(readingSpeed = 300, ownReadingSpeed = true), worked))
        assertEquals(SpeedMessage.WAIT, ReadingSpeed.message(told = false, Settings(readingSpeed = 300, ownReadingSpeed = true), null))
        // Their own, but no figure: the worked-out one is in use.
        assertEquals(SpeedMessage.SHOW, ReadingSpeed.message(told = false, Settings(ownReadingSpeed = true), worked))
    }

    @Test fun `a word count is only written when it was changed`() {
        val b = book(1, 5000)
        assertEquals(b, WordCount.edited(b, before = null, typed = null))
        assertEquals(6000, WordCount.edited(b, before = 5000, typed = 6000).wordCount)
        assertNull(WordCount.edited(b, before = 5000, typed = null).wordCount)
    }
}
