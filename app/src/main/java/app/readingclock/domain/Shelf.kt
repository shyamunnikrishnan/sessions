package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import java.time.LocalDate
import java.time.ZoneId

/** A finished book and the day it was last finished, if that is known. */
data class ShelvedBook(val book: Book, val dayKey: String?)

/** The books last finished in [year]; null for those without a date. */
data class ShelfYear(val year: Int?, val books: List<ShelvedBook>)

/** The finished books as they stand in Books. Kept free of Android so it can be unit-tested. */
object Shelf {
    /**
     * The finished ones of [books] by the year they were last finished, newest first, and those without a
     * date at the end. A book being read again is not among them. The year is that of the reading day.
     */
    fun of(books: List<Book>, past: List<PastRead>, zone: ZoneId, resetHour: Int): List<ShelfYear> =
        books.filter { it.status == BookStatus.FINISHED }
            .map { it to Reads.lastFinishMs(it, past) }
            .sortedWith(compareByDescending<Pair<Book, Long?>> { it.second ?: Long.MIN_VALUE }.thenByDescending { it.first.createdEpochMs })
            .map { (book, ms) -> ShelvedBook(book, ms?.let { DayRules.dayKey(it, zone, resetHour) }) }
            .groupBy { b -> b.dayKey?.let { LocalDate.parse(it).year } }
            .map { (year, shelved) -> ShelfYear(year, shelved) }
}
