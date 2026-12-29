package app.readingclock.ui.books

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.domain.BookTime
import app.readingclock.domain.Durations
import app.readingclock.domain.GoodreadsLinks
import app.readingclock.domain.Pages
import app.readingclock.domain.Shelf
import app.readingclock.ui.ARROW_END
import app.readingclock.ui.ArrowAction
import app.readingclock.ui.COVERS_ACROSS
import app.readingclock.ui.CoverRow
import app.readingclock.ui.Hairline
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.history.BookRow
import app.readingclock.ui.history.rememberHistoryData
import app.readingclock.ui.sheets.AddBookSheet
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.ZoneId

/** Books: those being read, in the order of Today, then the covers of the finished ones by year, and the archived ones. Tapping one opens its page. */
@Composable
fun BooksScreen(
    app: ReadingClockApp,
    onBook: (Long) -> Unit,
    showMessage: (String) -> Unit,
    showLinkMessage: (message: String, action: String, url: String) -> Unit,
    openLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = tokens
    val list = rememberLazyListState()
    var adding by remember { mutableStateOf(false) }
    val data = rememberHistoryData(app) ?: return
    val seconds = remember(data) {
        BookTime.totals(BookTime.closedSeconds(data.sessions, data.adjustments), data.sessions.lastOrNull { it.endEpochMs == null }, data.now)
    }
    val byBook = remember(data) { data.sessions.groupBy { it.bookId } }
    val reading = data.books.filter { it.status == BookStatus.READING }
    val finished = remember(data) { Shelf.of(data.books, data.reads, ZoneId.systemDefault(), data.settings.resetHour) }
    // Three covers to a row at the largest text sizes, so that a title standing in for one can grow a little too.
    val large = LocalDensity.current.fontScale >= 1.6f
    val across = if (large) COVERS_ACROSS - 1 else COVERS_ACROSS
    val archived = data.books.filter { it.status == BookStatus.ARCHIVED }

    @Composable
    fun row(i: Int, book: Book, status: String?) {
        if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
        BookRow(book, listOf(book.author), status, titleLines = 2, modifier = Modifier.clickable(role = Role.Button) { onBook(book.id) }) {
            Text(Durations.short(seconds[book.id] ?: 0), style = Type.captionMedium, color = t.inkSecondary)
        }
    }

    LazyColumn(modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Books", style = Type.title, color = t.inkPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                TextAction("+ Add book", { adding = true })
            }
        }
        item(key = "reading") { ReadingNow { openLink(GoodreadsLinks.SHELF_URL) } }
        if (reading.isEmpty()) item(key = "empty") { AddFirstBook(first = data.books.isEmpty()) { adding = true } }
        reading.forEachIndexed { i, book ->
            item(key = "b${book.id}") { row(i, book, remember(data) { Pages.progress(book, byBook[book.id].orEmpty())?.pageText }) }
        }
        if (finished.isNotEmpty()) item(key = "finished") { SectionHeader("Finished", modifier = Modifier.padding(top = 12.dp)) }
        finished.forEach { (year, books) ->
            // Said only in contrast to the years.
            if (year != null || finished.size > 1) item(key = "year-$year", contentType = "year") {
                Text(
                    year?.toString() ?: "No date", style = Type.captionMedium, color = t.inkSecondary,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp).semantics { heading() },
                )
            }
            books.chunked(across).forEachIndexed { i, row ->
                item(key = "covers-$year-$i", contentType = "covers") {
                    CoverRow(
                        row, { it.book },
                        { (book, day) -> listOfNotNull(book.title, book.author.ifBlank { null }, day?.let { "finished ${formatLongDay(it)}" }).joinToString() },
                        clickLabel = "Open book", across = across, titleScale = if (large) 1.3f else 1f,
                    ) { onBook(it.book.id) }
                }
            }
        }
        if (archived.isNotEmpty()) item(key = "archived") { SectionHeader("Archived", modifier = Modifier.padding(top = 12.dp)) }
        archived.forEachIndexed { i, book ->
            item(key = "b${book.id}") { row(i, book, if (data.reads.any { it.bookId == book.id }) "Finished before" else null) }
        }
    }

    if (adding) AddBookSheet(
        app, data.books, data.settings.resetHour, showMessage,
        onAdded = { showLinkMessage("Added ${it.title}", "Add on Goodreads", GoodreadsLinks.book(it.title, it.author, it.isbn)) },
        onDismiss = { adding = false },
    )
}

/** In place of the books being read while there are none. */
@Composable
internal fun AddFirstBook(first: Boolean, onAdd: () -> Unit) {
    val t = tokens
    Box(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(t.surfaceElevated)
            .clickable(role = Role.Button, onClick = onAdd)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(if (first) "Add your first book" else "Add a book", style = Type.body, color = t.inkPrimary)
    }
}

/** The heading of the books being read, with the way to the same shelf on Goodreads. */
@Composable
private fun ReadingNow(onGoodreads: () -> Unit) {
    val link: @Composable (Modifier) -> Unit = { ArrowAction("Goodreads", onGoodreads, it, clickLabel = "open your currently reading books in Goodreads") }
    val title: @Composable (Modifier) -> Unit = { Text("Reading now", style = Type.heading, color = tokens.inkPrimary, modifier = it.padding(vertical = 8.dp)) }
    // Side by side, the heading would break in two at the largest text sizes.
    if (LocalDensity.current.fontScale >= 1.6f) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        title(Modifier)
        link(Modifier.flushStart())
    } else Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = ARROW_END), verticalAlignment = Alignment.CenterVertically) {
        title(Modifier.weight(1f))
        link(Modifier)
    }
}
