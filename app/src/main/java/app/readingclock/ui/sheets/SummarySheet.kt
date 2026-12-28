package app.readingclock.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.domain.Durations
import app.readingclock.domain.ReadSummary
import app.readingclock.domain.TotalPages
import app.readingclock.domain.WordCount
import app.readingclock.ui.BookCover
import app.readingclock.ui.DayPicker
import app.readingclock.ui.Fact
import app.readingclock.ui.Hairline
import app.readingclock.ui.OpenFact
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushEnd
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.share.ShareButton
import app.readingclock.ui.share.SharePicture
import app.readingclock.ui.share.ShareSheet
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.LocalDate
import java.util.Locale

/**
 * What a book's reading came to: shown once when it is finished, and from its menu afterwards.
 * [reads] has at least one read, oldest first. It opens on the one numbered [open], else on the latest.
 */
@Composable
fun SummarySheet(app: ReadingClockApp, book: Book, reads: List<ReadSummary>, finishDays: (readId: Long?) -> ClosedRange<LocalDate>?, onGoodreads: (() -> Unit)?, open: Int? = null, onDismiss: () -> Unit) {
    val t = tokens
    var picked by rememberSaveable { mutableStateOf(open) }
    val read = reads.firstOrNull { it.number == picked } ?: reads.last()
    val summary = read.summary
    var sharing by remember { mutableStateOf<SharePicture?>(null) }
    AppSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(
                    book.title, book.spineColor, book.coverUrl,
                    Modifier.size(width = 72.dp, height = 108.dp).clip(RoundedCornerShape(4.dp)), showTitle = false,
                )
                Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        book.title, style = Type.bookTitle.copy(fontSize = Type.heading.fontSize, lineHeight = Type.heading.lineHeight),
                        color = t.inkPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                    if (book.author.isNotBlank()) {
                        Text(book.author, style = Type.caption, color = t.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (summary.finished) ShareButton({ sharing = SharePicture.of(book, read) }, Modifier.align(Alignment.Top).offset(x = 16.dp, y = (-12).dp))
            }
            ReadFacts(app, book, reads, read, finishDays(read.readId)) { picked = it }
            SheetButtons(onDelete = onGoodreads, deleteLabel = "Update Goodreads", saveLabel = "Done", onSave = onDismiss)
        }
    }
    sharing?.let { ShareSheet(it) { sharing = null } }
}

/** What [read], one of [reads], came to. Also on the book's page, which can edit the book: [onEdit], told whether it is for the word count. [onSessions] lists the sessions of [read]. [finishDays] are the days it can have ended on. */
@Composable
internal fun ReadFacts(app: ReadingClockApp, book: Book, reads: List<ReadSummary>, read: ReadSummary, finishDays: ClosedRange<LocalDate>?, onEdit: ((toWords: Boolean) -> Unit)? = null, onSessions: (() -> Unit)? = null, onRead: (Int) -> Unit) {
    val t = tokens
    val summary = read.summary
    Column {
        if (reads.size > 1) {
            ReadChooser(reads.map { it.number to it.label }, read.number, onRead, Modifier.padding(top = 12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Durations.short(summary.seconds), style = Type.dial, color = t.inkPrimary, modifier = Modifier.weight(1f))
            if (onEdit != null) TextAction("Edit", { onEdit(false) }, Modifier.flushEnd())
        }
        // With only one read to show there is nothing to switch, but it still says which one it is.
        if (read.of > 1 && reads.size == 1) Text(read.label, style = Type.caption, color = t.inkSecondary, modifier = Modifier.padding(bottom = 12.dp))
        Fact("Started", formatLongDay(summary.firstDay))
        Hairline()
        if (summary.finished && finishDays != null) FinishedFact(app, book, read.readId, summary.lastDay, finishDays)
        else Fact(if (summary.finished) "Finished" else "Last read", formatLongDay(summary.lastDay))
        Hairline()
        Fact("Days read", summary.days.toString())
        if (summary.sessions > 0) {
            Hairline()
            if (onSessions == null) Fact("Sessions", summary.sessions.toString()) else OpenFact("Sessions", summary.sessions.toString(), onSessions)
        }
        TotalPages.known(book)?.let {
            Hairline()
            Fact("Pages in book", it.toString())
        }
        summary.pagesPerHour?.let {
            Hairline()
            Fact("Pages an hour", it.toString())
        }
        WordCountFact(book, onAdd = onEdit?.let { { it(true) } })
    }
}

/** The day a read was finished. The app takes the day it is told, so a tap corrects it, to one of [days]. */
@Composable
internal fun FinishedFact(app: ReadingClockApp, book: Book, readId: Long?, dayKey: String, days: ClosedRange<LocalDate>) {
    var picking by remember { mutableStateOf(false) }
    val shown = LocalDate.parse(dayKey)
    OpenFact("Finished", formatLongDay(dayKey)) { picking = true }
    if (picking) DayPicker(shown, days, onPick = { if (it != shown) app.clockChange { setFinishDay(book.id, readId, it) } }) { picking = false }
}

/** Without a count it offers to add one, or is left out where nothing can be edited. */
@Composable
internal fun WordCountFact(book: Book, line: Boolean = true, onAdd: (() -> Unit)?) {
    val words = WordCount.known(book)
    if (words == null && onAdd == null) return
    if (line) Hairline()
    if (words != null) Fact("Word count", "%,d".format(Locale.US, words)) else Fact("Word count", "Add", onAdd)
}
