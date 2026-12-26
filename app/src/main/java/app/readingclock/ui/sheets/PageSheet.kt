package app.readingclock.ui.sheets

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.domain.PageRange
import app.readingclock.domain.TotalPages
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushStart
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/** Digits only, short enough to always be a valid page number. */
private fun pageDigits(text: String, most: Int = 5) = text.filter { it in '0'..'9' }.take(most)

/** A total or a word count typed by the user: blank or 0 means not set. */
fun totalPagesOf(text: String): Int? = text.toIntOrNull()?.takeIf { it > 0 }

@Composable
fun PageField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, digits: Int = 5) {
    OutlinedTextField(
        value = value, onValueChange = { onValue(pageDigits(it, digits)) },
        label = { Text(label, style = Type.caption) },
        singleLine = true, textStyle = Type.body,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Asks for the current page and the total, which is filled in when known.
 *
 * With a [sessionId] it was opened by stopping the clock: the session is already saved, so skipping
 * or swiping this away loses nothing. Without one it was opened from "Add pages to see time left",
 * and a changed page goes on the book's latest finished session. [lastPage] is the page last noted.
 *
 * [onOtherStart] is for a book not begun at the beginning; it gets what is in the two fields. Null
 * leaves that question out. [onReachedEnd] is called when the page noted is the last one to read.
 */
@Composable
fun NotePageSheet(app: ReadingClockApp, sessionId: Long?, book: Book, lastPage: Int?, onOtherStart: ((page: String, total: String) -> Unit)?, onReachedEnd: () -> Unit, onDismiss: () -> Unit) {
    // Selected, so typing replaces the last page and one tap on Save keeps it.
    var page by remember {
        val text = lastPage?.toString() ?: ""
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    // Null until the user changes it, so a total that is looked up meanwhile shows here.
    var typedTotal by remember { mutableStateOf<String?>(null) }
    val storedTotal = TotalPages.known(book)
    val total = typedTotal ?: storedTotal?.toString() ?: ""
    val focus = remember { FocusRequester() }
    val pageNow = page.text.toIntOrNull()
    val newTotal = totalPagesOf(total)
    // After stopping, the same page again says something: no progress in that session.
    val savePage = pageNow != null && (sessionId != null || pageNow != lastPage)
    val totalFirst = sessionId == null && lastPage != null && storedTotal == null
    val startAtTotal = remember { totalFirst }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("What page are you on?")
        Text(
            book.title, style = Type.bookTitle, color = tokens.inkSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp),
        )
        OutlinedTextField(
            value = page,
            onValueChange = { page = it.copy(text = pageDigits(it.text)) },
            label = { Text("Page", style = Type.caption) },
            singleLine = true, textStyle = Type.body,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().then(if (startAtTotal) Modifier else Modifier.focusRequester(focus)),
        )
        PageField(
            "Total pages", total, { typedTotal = it },
            Modifier.padding(top = 8.dp).then(if (startAtTotal) Modifier.focusRequester(focus) else Modifier),
        )
        if (pageNow != null && newTotal != null && pageNow > newTotal) {
            Text(
                "That's past the last page, $newTotal.",
                style = Type.caption, color = tokens.accent, modifier = Modifier.padding(top = 4.dp),
            )
        }
        val question = "Did you start from a different page?"
        val askStart = onOtherStart?.let { open -> { open(page.text, total) } }
        // This one comes up by itself, so it keeps a plain way out.
        if (sessionId != null && askStart != null) TextAction(question, askStart, Modifier.padding(top = 8.dp).flushStart())
        SheetButtons(
            onDelete = if (sessionId != null) onDismiss else askStart, deleteLabel = if (sessionId != null) "Skip" else question,
            saveLabel = "Save", saveEnabled = savePage || newTotal != storedTotal,
        ) {
            val counted = if (typedTotal == null) book else TotalPages.edited(book, storedTotal, newTotal)
            if (savePage && pageNow != null && PageRange.reachesEnd(counted, lastPage, pageNow)) onReachedEnd()
            app.clockChange {
                if (savePage && pageNow != null) {
                    if (sessionId != null) notePage(sessionId, pageNow) else setCurrentPage(book.id, pageNow)
                }
                if (typedTotal != null) editBook(book.id) { TotalPages.edited(it, storedTotal, newTotal) }
            }
            onDismiss()
        }
    }
}
