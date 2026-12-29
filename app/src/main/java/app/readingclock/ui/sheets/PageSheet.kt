package app.readingclock.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.domain.PageRange
import app.readingclock.domain.RangeProblem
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
fun PageField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, digits: Int = 5, quiet: Boolean = false) {
    OutlinedTextField(
        value = value, onValueChange = { onValue(pageDigits(it, digits)) },
        label = { Text(label, style = Type.caption) },
        singleLine = true, textStyle = if (quiet) Type.body.copy(color = tokens.inkSecondary) else Type.body,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.fillMaxWidth(),
    )
}

/** Two page fields beside each other. At large text sizes, where their labels would wrap, one goes under the other. */
@Composable
fun PagePair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    if (LocalDensity.current.fontScale >= 1.3f) {
        first(Modifier.padding(top = 8.dp))
        second(Modifier.padding(top = 8.dp))
    } else Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        first(Modifier.weight(1f))
        second(Modifier.weight(1f))
    }
}

/**
 * From for one session. [typed] is null until the user changes it, and until then [usual], where the
 * reader left off, shows in grey: whoever just reads on has nothing to do here.
 */
@Composable
fun FromField(typed: String?, usual: Int, onTyped: (String) -> Unit, modifier: Modifier = Modifier) =
    PageField("From page", typed ?: "$usual", onTyped, modifier, quiet = typed == null)

/** The From to store: null as long as it is where the reader left off anyway. */
fun fromPageOf(typed: String?, usual: Int): Int? = typed?.let(::totalPagesOf)?.takeIf { it != usual }

/**
 * Asks for the current page and the total, which is filled in when known.
 *
 * With a [sessionId] it was opened by stopping the clock: the session is already saved, so skipping
 * or swiping this away loses nothing. Without one it was opened from "Add pages to see time left",
 * and a changed page goes on the book's latest finished session. [lastPage] is the furthest page noted,
 * and [from] where the session just stopped began, unless the user says otherwise.
 *
 * [onOtherStart] is for a book not begun at the beginning; it gets what is in the two fields. Null
 * leaves that question out. [onReachedEnd] is called when the page noted is the last one to read.
 */
@Composable
fun NotePageSheet(app: ReadingClockApp, sessionId: Long?, book: Book, from: Int, lastPage: Int?, onOtherStart: ((page: String, total: String) -> Unit)?, onReachedEnd: () -> Unit, onDismiss: () -> Unit) {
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
    var typedFrom by remember { mutableStateOf<String?>(null) }
    val fromPage = fromPageOf(typedFrom, from)
    // The page filled in belongs to the From filled in: with another one it has to be typed.
    var typedPage by remember { mutableStateOf(false) }
    val shownPage = if (fromPage != null && !typedPage) TextFieldValue("") else page
    val pageNow = shownPage.text.toIntOrNull()
    val backwards = fromPage != null && pageNow != null && pageNow < fromPage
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
        // With a page noted the session is over; without one, play goes on with it for a few minutes.
        val settings by app.prefs.settings.collectAsState(initial = null)
        if (sessionId != null && settings?.shortBreakMinutes != 0) Text("Skip for a short break", style = Type.caption, color = tokens.inkSecondary)
        val pageField: @Composable (Modifier) -> Unit = {
            OutlinedTextField(
                value = shownPage,
                onValueChange = { new ->
                    val text = pageDigits(new.text)
                    if (text != shownPage.text) typedPage = true
                    if (text != shownPage.text || shownPage === page) page = new.copy(text = text)
                },
                label = { Text(if (sessionId != null) "To page" else "Page", style = Type.caption) },
                singleLine = true, textStyle = Type.body,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = it.fillMaxWidth().then(if (startAtTotal) Modifier else Modifier.focusRequester(focus)),
            )
        }
        if (sessionId != null) PagePair({ FromField(typedFrom, from, { typed -> typedFrom = typed }, it) }, pageField) else pageField(Modifier)
        PageField(
            "Total pages", total, { typedTotal = it },
            Modifier.padding(top = 8.dp).then(if (startAtTotal) Modifier.focusRequester(focus) else Modifier),
        )
        if (backwards) RangeNote(RangeProblem.BACKWARDS.text(newTotal))
        else if (pageNow != null && newTotal != null && pageNow > newTotal) RangeNote(RangeProblem.PAST_TOTAL.text(newTotal))
        val question = "Started on another page?"
        val askStart = onOtherStart?.let { open -> { open(shownPage.text, total) } }
        // This one comes up by itself, so it keeps a plain way out.
        if (sessionId != null && askStart != null) TextAction(question, askStart, Modifier.padding(top = 8.dp).flushStart())
        SheetButtons(
            onDelete = if (sessionId != null) onDismiss else askStart, deleteLabel = if (sessionId != null) "Skip" else question,
            saveLabel = "Save", saveEnabled = !backwards && (savePage || newTotal != storedTotal),
        ) {
            val counted = if (typedTotal == null) book else TotalPages.edited(book, storedTotal, newTotal)
            if (savePage && pageNow != null && PageRange.reachesEnd(counted, lastPage, pageNow)) onReachedEnd()
            app.clockChange {
                if (savePage && pageNow != null) {
                    if (sessionId != null) notePage(sessionId, fromPage, pageNow) else setCurrentPage(book.id, pageNow)
                }
                if (typedTotal != null) editBook(book.id) { TotalPages.edited(it, storedTotal, newTotal) }
            }
            onDismiss()
        }
    }
}
