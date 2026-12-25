package app.readingclock.data

import app.readingclock.domain.BookKeys
import app.readingclock.domain.Languages
import app.readingclock.domain.TotalPages
import app.readingclock.timer.TimerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quietly fills in what is missing from the books here: the total pages of books being read, and the
 * language of every book. Says nothing when it finds nothing.
 */
class PageLookup(
    private val scope: CoroutineScope,
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    private val timer: TimerRepository,
    /** Called when a total was found: the large widget shows it. */
    private val onFound: suspend () -> Unit,
) {
    private var job: Job? = null

    /** Starts a round, unless one is under way. Call from the main thread. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No connection, or an answer that makes no sense: leave it for later.
                prefs.setPageLookupRetryAt(System.currentTimeMillis() + RETRY_MS)
            }
        }
    }

    private suspend fun run() {
        // Needs no connection.
        db.books().all().forEach { book ->
            if (book.language == null && Languages.ofTitle(book.title) != null) {
                timer.editBook(book.id) { Languages.filled(it, Languages.ofTitle(it.title)) }
            }
        }
        if (waiting(System.currentTimeMillis(), prefs.pageLookupRetryAt())) return
        for (isbn in isbnsToAsk(db.books().all(), prefs.isbnsWithoutPages(), prefs.isbnsWithoutLanguage())) {
            val edition = OpenLibrary.edition(isbn)
            if (edition?.totalPages == null) prefs.addIsbnWithoutPages(isbn)
            val books = db.books().all().filter { BookKeys.normalizeIsbn(it.isbn) == isbn }
            // Also when it has a language, but for an edition with another title: the answer won't change.
            if (books.none { edition?.language != null && Languages.sameTitle(it.title, edition.title) }) prefs.addIsbnWithoutLanguage(isbn)
            if (edition == null) continue
            var gotPages = false
            books.forEach { book ->
                // Checked again as stored now: it may have been typed, or the library replaced, since.
                timer.editBook(book.id) { now ->
                    val filled = if (BookKeys.normalizeIsbn(now.isbn) == isbn) filled(now, edition) else now
                    if (filled.totalPages != now.totalPages) gotPages = true
                    filled
                }
            }
            if (gotPages) onFound()
        }
    }

    companion object {
        const val RETRY_MS = 60 * 60 * 1000L

        /** The most ISBNs asked for in one round, so a long list of finished books is spread out. */
        const val MAX_PER_ROUND = 20

        /** Whether a failed round is too recent. A retry time further off means the phone's clock was changed. */
        fun waiting(now: Long, retryAt: Long): Boolean = retryAt - now in 1..RETRY_MS

        /**
         * [book] with what was missing. The language only when the edition has the book's title, as its ISBN
         * may be that of a translation. A book no longer being read isn't asked about for its pages, but
         * takes them if they come along.
         */
        fun filled(book: Book, edition: Edition): Book {
            val same = Languages.sameTitle(book.title, edition.title)
            val paged = if (same || book.status == BookStatus.READING) TotalPages.filled(book, edition.totalPages) else book
            return if (same) Languages.filled(paged, edition.language) else paged
        }

        /**
         * The ISBNs to ask for now, without those known to have no answer: first of books being read whose
         * total was never set, then of all books whose language wasn't. One answer has both. Shuffled, so one
         * ISBN that always fails can't keep the others from their turn.
         */
        fun isbnsToAsk(books: List<Book>, withoutPages: Set<String>, withoutLanguage: Set<String>): List<String> {
            fun isbns(books: List<Book>) = books.mapNotNull { BookKeys.normalizeIsbn(it.isbn) }.filter { it.length == 10 || it.length == 13 }
            val forPages = isbns(books.filter { it.status == BookStatus.READING && it.totalPages == null }) - withoutPages
            val forLanguage = isbns(books.filter { it.language == null }) - withoutLanguage
            return (forPages.shuffled() + forLanguage.shuffled()).distinct().take(MAX_PER_ROUND)
        }
    }
}
