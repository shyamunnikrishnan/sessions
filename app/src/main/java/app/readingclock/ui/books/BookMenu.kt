package app.readingclock.ui.books

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.domain.DayRules
import app.readingclock.domain.FinishDay
import app.readingclock.domain.Finishing
import app.readingclock.domain.GoodreadsLinks
import app.readingclock.domain.PageRange
import app.readingclock.domain.PageTrail
import app.readingclock.domain.Pages
import app.readingclock.domain.Reads
import app.readingclock.domain.SessionPages
import app.readingclock.domain.StartPage
import app.readingclock.ui.sheets.BookActionsSheet
import app.readingclock.ui.sheets.EditBookSheet
import app.readingclock.ui.sheets.FinishSheet
import app.readingclock.ui.sheets.NotePageSheet
import app.readingclock.ui.sheets.OtherStart
import app.readingclock.ui.sheets.SummarySheet
import app.readingclock.ui.sheets.clockChange
import java.time.LocalDate
import java.time.ZoneId

/** A sheet about one book. Today and Books open the same ones. */
internal sealed interface BookSheet {
    data class Actions(val book: Book) : BookSheet
    /** [toWords]: opened to add a word count. */
    data class Edit(val book: Book, val otherStart: OtherStart? = null, val toWords: Boolean = false) : BookSheet
    /** Asks for the pages read where they aren't clear, and marks the book as finished. */
    data class Finish(val bookId: Long) : BookSheet
    data class Summary(val bookId: Long, val justFinished: Boolean) : BookSheet
    /** [sessionId] is the session just stopped, or null when it wasn't opened by stopping the clock. */
    data class NotePage(val sessionId: Long?, val bookId: Long) : BookSheet
}

/** The whole history, as the sheets need it. */
internal class BookTables(
    val books: List<Book>,
    val reads: List<PastRead>,
    val sessions: List<Session>,
    val adjustments: List<Adjustment>,
    val resetHour: Int,
    val now: Long,
) {
    /** The days a finished read can be said to have ended on; null when it isn't finished. */
    fun finishDays(book: Book, readId: Long?): ClosedRange<LocalDate>? = ZoneId.systemDefault().let { zone ->
        FinishDay.range(book, readId, reads, sessions, adjustments, DayRules.dayKey(now, zone, resetHour), zone, resetHour)
    }
}

/** Shows [sheet], and leads from one to the next through [onOpen], which gets null to close it. */
@Composable
internal fun BookSheets(
    app: ReadingClockApp,
    sheet: BookSheet?,
    tables: BookTables,
    onOpen: (BookSheet?) -> Unit,
    showMessage: (String) -> Unit,
    showLinkMessage: (message: String, action: String, url: String) -> Unit,
    openLink: (String) -> Unit,
    /** Offers to finish a book whose last page was just noted. */
    offerFinish: (Book) -> Unit,
    /** Opened on the book's own page, which has the summary of a book no longer being read. */
    onPage: Boolean = false,
    onProgress: ((Long) -> Unit)? = null,
) {
    val close = { onOpen(null) }
    val sessions = tables.sessions
    /** [finishing]: the book is being marked as finished, which its copy here may not show yet. */
    fun summariesOf(book: Book, finishing: Boolean = false) = Reads.summaries(
        book, tables.reads, sessions, tables.adjustments, ZoneId.systemDefault(), tables.resetHour, tables.now,
        withLatest = finishing || book.status != BookStatus.READING,
    )
    fun pageOf(book: Book) = Pages.progress(book, sessions)?.currentPage
    when (sheet) {
        null -> {}
        is BookSheet.Actions -> {
            val b = sheet.book
            BookActionsSheet(
                app, b,
                onEdit = { onOpen(BookSheet.Edit(b)) },
                canStopAgain = Reads.canUndo(b, tables.reads, sessions, tables.adjustments),
                onProgress = onProgress?.let { { it(b.id) } },
                onSummary = if (!(onPage && b.status != BookStatus.READING) && summariesOf(b).isNotEmpty()) { { onOpen(BookSheet.Summary(b.id, justFinished = false)) } } else null,
                onFinish = { onOpen(BookSheet.Finish(b.id)) },
                onDone = showMessage, onDismiss = close,
            )
        }
        is BookSheet.Edit -> EditBookSheet(
            app, sheet.book, pageOf(sheet.book)?.takeIf { !Pages.needsCurrentPage(sheet.book, sessions) }, sheet.otherStart, sheet.toWords,
            onReachedEnd = { if (sheet.book.status == BookStatus.READING) offerFinish(sheet.book) }, close,
        )
        is BookSheet.NotePage -> tables.books.firstOrNull { it.id == sheet.bookId }?.let { book ->
            // Play was pressed on a widget meanwhile and the session goes on: it is asked for at the next stop.
            val goesOn = sheet.sessionId != null && sessions.any { it.id == sheet.sessionId && it.endEpochMs == null }
            var stopped by remember(sheet) { mutableStateOf(false) }
            LaunchedEffect(goesOn) { if (!goesOn) stopped = true else if (stopped) close() }
            // A start page is no answer to "what page are you on" once the book has been timed.
            val lastPage = pageOf(book)?.takeIf { sheet.sessionId != null || !Pages.needsCurrentPage(book, sessions) }
            // After stopping, only until the first page is noted: it would be a nag every time.
            val askStart = StartPage.known(book) == null && (sheet.sessionId == null || Pages.needsCurrentPage(book, sessions))
            NotePageSheet(
                app, sheet.sessionId, book, PageTrail.fromAt(book, sessions, readId = null, Long.MAX_VALUE, except = sheet.sessionId), lastPage,
                onOtherStart = if (askStart) { page, total -> onOpen(BookSheet.Edit(book, OtherStart(page, total))) } else null,
                onReachedEnd = { offerFinish(book) },
                onDismiss = close,
            )
        }
        is BookSheet.Finish -> {
            val book = tables.books.firstOrNull { it.id == sheet.bookId && it.status == BookStatus.READING }
            val reached = book?.let(::pageOf)
            val ask = book?.let { Finishing.toAsk(it, sessions) }
            val finish: (Book, PageRange?, List<SessionPages>) -> Unit = { b, range, pages ->
                app.clockChange { finishBook(b.id, range, pages) }
                // The summary has the Goodreads link; a read without any time has no summary, and the book's page shows it itself.
                if (!onPage && summariesOf(b, finishing = true).any { it.number == it.of }) onOpen(BookSheet.Summary(b.id, justFinished = true))
                else {
                    close()
                    showLinkMessage("Finished ${b.title}", "Update Goodreads", GoodreadsLinks.book(b.title, b.author, b.isbn))
                }
            }
            when {
                book == null -> LaunchedEffect(Unit) { close() } // finished or deleted meanwhile
                ask == null -> LaunchedEffect(Unit) { finish(book, null, emptyList()) }
                else -> FinishSheet(book, sessions, ask, reached, { range, pages -> finish(book, range, pages) }, onSkipped = { onOpen(BookSheet.Edit(book)) }, close)
            }
        }
        is BookSheet.Summary -> tables.books.firstOrNull { it.id == sheet.bookId }?.let { book ->
            summariesOf(book, finishing = sheet.justFinished).takeIf { it.isNotEmpty() }?.let { reads ->
                SummarySheet(
                    app, book, reads, finishDays = { tables.finishDays(book, it) },
                    onGoodreads = if (sheet.justFinished) { { close(); openLink(GoodreadsLinks.book(book.title, book.author, book.isbn)) } } else null,
                    onDismiss = close,
                )
            }
        }
    }
}
