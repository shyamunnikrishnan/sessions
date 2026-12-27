package app.readingclock.ui.books

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import app.readingclock.domain.BookLog
import app.readingclock.domain.PageTrail
import app.readingclock.domain.Reads
import app.readingclock.ui.BackButton
import app.readingclock.ui.Hairline
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.history.EditEntrySheet
import app.readingclock.ui.history.HistoryData
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.today.AdjustmentRow
import app.readingclock.ui.today.SessionRow

/**
 * What was logged for one read of [book], newest first; a tap edits or deletes an entry, as in History.
 * [readLabel] is there when the book was read more than once.
 */
@Composable
internal fun BookSessions(app: ReadingClockApp, book: Book, readId: Long?, readLabel: String?, data: HistoryData, onBack: () -> Unit, modifier: Modifier) {
    BackHandler(onBack = onBack)
    val t = tokens
    var editing by remember { mutableStateOf<Any?>(null) }
    val entries = remember(data, readId) { BookLog.of(book.id, readId, data.sessions, data.adjustments) }
    val trail = remember(data, readId) {
        PageTrail.of(Reads.of(book, data.reads).firstOrNull { it.readId == readId }?.book ?: book, data.sessions, readId)
    }
    val pages = remember(trail) { BookLog.pages(trail) }
    val waiting = remember(trail) { trail.toFill.flatMap { it.sessions }.mapTo(HashSet()) { it.id } }
    // The last one was deleted, or moved to another book.
    if (entries.isEmpty()) LaunchedEffect(Unit) { onBack() }

    /** The year only where it isn't this one. */
    fun day(key: String) = if (key.take(4) == data.todayKey.take(4)) formatDayHeader(key) else formatLongDay(key)

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(end = 20.dp, bottom = 8.dp)) {
                BackButton(onBack)
                Column(Modifier.weight(1f).padding(top = 11.dp)) {
                    Text("Sessions", style = Type.title, color = t.inkPrimary, modifier = Modifier.semantics { heading() })
                    Text(
                        book.title, style = Type.bookTitle, color = t.inkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    )
                    Text(listOfNotNull(readLabel, BookLog.counted(entries)).joinToString(" · "), style = Type.caption, color = t.inkSecondary)
                }
            }
        }
        itemsIndexed(entries, key = { _, e -> if (e is Session) "s${e.id}" else "a${(e as Adjustment).id}" }) { i, e ->
            if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
            when (e) {
                is Session -> SessionRow(e, book, data.now, day(e.dayKey), pages[e.id], addPages = e.id in waiting) { editing = e }
                is Adjustment -> AdjustmentRow(e, book, day(e.dayKey)) { editing = e }
            }
        }
    }
    EditEntrySheet(app, editing, data, toPages = (editing as? Session)?.id in waiting) { editing = null }
}
