package app.readingclock.data

import app.readingclock.domain.BookKeys
import app.readingclock.domain.TotalPages
import app.readingclock.timer.TimerRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quietly fills in the total pages of books being read that have an ISBN but no total.
 * Says nothing when it finds nothing.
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
        if (waiting(System.currentTimeMillis(), prefs.pageLookupRetryAt())) return
        // Shuffled, so one ISBN that always fails can't keep the others from their turn.
        for (isbn in isbnsToAsk(db.books().all(), prefs.isbnsWithoutPages()).shuffled()) {
            val pages = OpenLibrary.pagesByIsbn(isbn)
            if (pages == null) {
                prefs.addIsbnWithoutPages(isbn)
                continue
            }
            db.books().all().filter { BookKeys.normalizeIsbn(it.isbn) == isbn }.forEach { book ->
                // Checked again as stored now: the total may have been typed, or the library replaced, since.
                timer.editBook(book.id) {
                    if (BookKeys.normalizeIsbn(it.isbn) == isbn) TotalPages.filled(it, pages) else it
                }
            }
            onFound()
        }
    }

    companion object {
        const val RETRY_MS = 60 * 60 * 1000L

        /** Whether a failed round is too recent. A retry time further off means the phone's clock was changed. */
        fun waiting(now: Long, retryAt: Long): Boolean = retryAt - now in 1..RETRY_MS

        /** ISBNs of books being read whose total was never set, without those known to have no count. */
        fun isbnsToAsk(books: List<Book>, withoutPages: Set<String>): List<String> = books
            .filter { it.status == BookStatus.READING && it.totalPages == null }
            .mapNotNull { BookKeys.normalizeIsbn(it.isbn) }
            .filter { it.length == 10 || it.length == 13 }
            .distinct() - withoutPages
    }
}
