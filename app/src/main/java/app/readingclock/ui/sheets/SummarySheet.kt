package app.readingclock.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import app.readingclock.data.Book
import app.readingclock.domain.Durations
import app.readingclock.domain.ReadSummary
import app.readingclock.domain.TotalPages
import app.readingclock.ui.BookCover
import app.readingclock.ui.Fact
import app.readingclock.ui.Hairline
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.share.ShareButton
import app.readingclock.ui.share.SharePicture
import app.readingclock.ui.share.ShareSheet
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/**
 * What a book's reading came to: shown once when it is finished, and from its menu afterwards.
 * [reads] has at least one read, oldest first. It opens on the one numbered [open], else on the latest.
 */
@Composable
fun SummarySheet(book: Book, reads: List<ReadSummary>, onGoodreads: (() -> Unit)?, open: Int? = null, onDismiss: () -> Unit) {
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
                if (summary.finished) ShareButton({ sharing = SharePicture.of(book, read) }, Modifier.align(Alignment.Top).offset(x = 12.dp, y = (-12).dp))
            }
            if (reads.size > 1) {
                ReadChooser(reads.map { it.number to it.label }, read.number, { picked = it }, Modifier.padding(top = 12.dp))
            }
            Text(Durations.short(summary.seconds), style = Type.dial, color = t.inkPrimary, modifier = Modifier.padding(top = 16.dp))
            // With only one read to show there is nothing to switch, but it still says which one it is.
            Text(if (read.of > 1 && reads.size == 1) "spent reading · ${read.label}" else "spent reading", style = Type.caption, color = t.inkSecondary, modifier = Modifier.padding(bottom = 12.dp))
            Fact("Started", formatLongDay(summary.firstDay))
            Hairline()
            Fact(if (summary.finished) "Finished" else "Last read", formatLongDay(summary.lastDay))
            Hairline()
            Fact("Days read", summary.days.toString())
            if (summary.sessions > 0) {
                Hairline()
                Fact("Sessions", summary.sessions.toString())
            }
            TotalPages.known(book)?.let {
                Hairline()
                Fact("Pages in book", it.toString())
            }
            summary.pagesPerHour?.let {
                Hairline()
                Fact("Pages an hour", it.toString())
            }
            SheetButtons(onDelete = onGoodreads, deleteLabel = "Update Goodreads", saveLabel = "Done", onSave = onDismiss)
        }
    }
    sharing?.let { ShareSheet(it) { sharing = null } }
}
