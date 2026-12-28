package app.readingclock.domain

import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import java.time.ZoneId

/** Whether this was logged for one read of a book: a [PastRead], or with null the latest read. */
fun Session.isOf(bookId: Long, readId: Long?): Boolean = this.bookId == bookId && this.readId == readId
fun Adjustment.isOf(bookId: Long, readId: Long?): Boolean = this.bookId == bookId && this.readId == readId

/** One read of a book. [readId] is null for the latest one. [book] is the book as it stood in that read. */
data class BookRead(val number: Int, val readId: Long?, val book: Book) {
    val label: String get() = Reads.label(number)
}

/** [of] is how many times the book has been read, or is being read. [readId] as in [BookRead]. */
data class ReadSummary(val number: Int, val of: Int, val summary: BookSummary, val readId: Long? = null) {
    val label: String get() = Reads.label(number)
}

/** Books read more than once. Kept free of Android so it can be unit-tested. */
object Reads {

    /** "1st read", "2nd read", "11th read" */
    fun label(number: Int): String {
        val suffix = when {
            number % 100 in 11..13 -> "th"
            number % 10 == 1 -> "st"
            number % 10 == 2 -> "nd"
            number % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$number$suffix read"
    }

    /** Every read of [book], oldest first; the last is the latest. [past] may hold other books' reads too. */
    fun of(book: Book, past: List<PastRead>): List<BookRead> {
        val earlier = past.filter { it.bookId == book.id }.sortedBy { it.id }
        return earlier.mapIndexed { i, r -> BookRead(i + 1, r.id, finishedAsBefore(book, r)) } +
            BookRead(earlier.size + 1, null, book)
    }

    /** Summaries of the reads that have time, oldest first. The latest is left out while [book] is still being read. */
    fun summaries(
        book: Book, past: List<PastRead>, sessions: List<Session>, adjustments: List<Adjustment>,
        zone: ZoneId, resetHour: Int, nowEpochMs: Long,
        withLatest: Boolean = book.status != BookStatus.READING,
    ): List<ReadSummary> {
        val reads = of(book, past)
        return reads.filter { it.readId != null || withLatest }.mapNotNull { r ->
            BookSummary.of(r.book, sessions, adjustments, zone, resetHour, nowEpochMs, r.readId)
                ?.let { ReadSummary(r.number, reads.size, it, r.readId) }
        }
    }

    /** The finished read of [book], to be kept when it is started again. */
    fun past(book: Book) = PastRead(bookId = book.id, createdEpochMs = book.createdEpochMs, finishedEpochMs = book.finishedEpochMs, startPage = book.startPage, endPage = book.endPage, skippedPages = book.skippedPages)

    /**
     * Back at the beginning, or at [page], and at the top of the Rolodex. Title, cover, colour and total pages belong to every read; the
     * end page and the skipped stretches stay too: what was skipped once will be skipped again.
     */
    fun startedAgain(book: Book, page: Int?, nowEpochMs: Long): Book =
        book.copy(status = BookStatus.READING, createdEpochMs = nowEpochMs, finishedEpochMs = null, startPage = page)

    fun finishedAsBefore(book: Book, read: PastRead): Book =
        book.copy(status = BookStatus.FINISHED, createdEpochMs = read.createdEpochMs, finishedEpochMs = read.finishedEpochMs, startPage = read.startPage, endPage = read.endPage, skippedPages = read.skippedPages)

    /** Whether [book] was started again and nothing has been logged since, so that can still be taken back. */
    fun canUndo(book: Book, past: List<PastRead>, sessions: List<Session>, adjustments: List<Adjustment>): Boolean =
        book.status == BookStatus.READING && past.any { it.bookId == book.id } &&
            sessions.none { it.isOf(book.id, null) } && adjustments.none { it.isOf(book.id, null) }

    /** When [book] was last finished, in any read. */
    fun lastFinishMs(book: Book, past: List<PastRead>): Long? =
        book.finishedEpochMs?.takeIf { book.status == BookStatus.FINISHED }
            ?: past.filter { it.bookId == book.id }.maxByOrNull { it.id }?.finishedEpochMs

    /**
     * The book here that is the same as one being added: the same ISBN, or the same title and
     * author. With several, one being read comes first, then the one finished last, then an archived one.
     */
    fun match(books: List<Book>, title: String, author: String, isbn: String?): Book? {
        val number = BookKeys.normalizeIsbn(isbn)
        val name = BookKeys.titleAuthor(title, author)
        val order = listOf(BookStatus.READING, BookStatus.FINISHED, BookStatus.ARCHIVED)
        return books
            .filter { (number != null && BookKeys.normalizeIsbn(it.isbn) == number) || BookKeys.titleAuthor(it.title, it.author) == name }
            .sortedWith(compareBy<Book> { order.indexOf(it.status) }.thenByDescending { it.finishedEpochMs ?: it.createdEpochMs })
            .firstOrNull()
    }
}
