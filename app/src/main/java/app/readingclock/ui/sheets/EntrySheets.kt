package app.readingclock.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.PastRead
import app.readingclock.data.Session
import app.readingclock.domain.DayRules
import app.readingclock.domain.Durations
import app.readingclock.domain.Overlaps
import app.readingclock.domain.PageTrail
import app.readingclock.domain.PickedTimes
import app.readingclock.domain.RangeProblem
import app.readingclock.domain.Reads
import app.readingclock.domain.fitted
import app.readingclock.domain.lengthMs
import app.readingclock.timer.ReadingNotification
import app.readingclock.timer.TimerRepository
import app.readingclock.ui.Pill
import app.readingclock.ui.TextAction
import app.readingclock.ui.TimeOfDayPicker
import app.readingclock.ui.bleed
import app.readingclock.ui.bookColour
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatTime
import app.readingclock.ui.formatTimeRange
import app.readingclock.ui.hours24
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.today.pausedText
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val MINUTE = 60_000L

/** Left and right of what is in a sheet. */
private val SHEET_MARGIN = 20.dp

/**
 * Runs a clock change through [TimerRepository], then redraws the notification, alarms and widget.
 * Runs in the app's scope, so closing a sheet straight after never cancels the write.
 */
fun ReadingClockApp.clockChange(block: suspend TimerRepository.() -> Unit) = appScope.launch {
    timerRepository.block()
    timerEffects.refresh()
}

/** [scrolls] is for content that doesn't scroll by itself: on a low screen its buttons would be out of reach. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(onDismiss: () -> Unit, scrolls: Boolean = false, content: @Composable () -> Unit) {
    val t = tokens
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.surface,
        contentColor = t.inkPrimary,
        scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
    ) {
        val scroll = if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll).padding(horizontal = SHEET_MARGIN).navigationBarsPadding().padding(bottom = 16.dp)) {
            content()
        }
    }
}

@Composable
fun SheetTitle(text: String) {
    Text(text, style = Type.heading, color = tokens.inkPrimary, modifier = Modifier.padding(bottom = 8.dp))
}

/**
 * A time or duration with −5m/−1m/+1m/+5m pills, which go below it where "10:45 PM" doesn't fit beside them.
 * With [onValue] the value looks like a field, and a tap on it opens something to pick another.
 */
@Composable
fun StepperRow(label: String, value: String, onStep: (Long) -> Unit, steps: List<Pair<String, Long>> = minuteSteps, onValue: (() -> Unit)? = null) {
    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale >= 1.3f || !hours24 && (fontScale > 1f || LocalConfiguration.current.screenWidthDp < 400)
    val pills: @Composable () -> Unit = {
        steps.forEach { (text, delta) -> Pill(text, { onStep(delta) }, height = 44.dp, horizontalPadding = 8.dp) }
    }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = if (stacked && onValue == null) 48.dp else 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = Type.body, color = tokens.inkSecondary, modifier = Modifier.widthIn(min = 58.dp).padding(end = if (stacked) 12.dp else 6.dp))
            Box(Modifier.weight(1f)) {
                val field = if (onValue == null) Modifier else Modifier
                    .height(40.dp).clip(FIELD).border(1.dp, tokens.tickMark, FIELD).clickable(role = Role.Button, onClickLabel = "pick a time", onClick = onValue).padding(horizontal = 10.dp)
                Box(field, contentAlignment = Alignment.Center) { Text(value, style = Type.bodyBold, color = tokens.inkPrimary, maxLines = 1, softWrap = false) }
            }
            if (!stacked) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { pills() }
        }
        if (stacked) FlowRow(
            Modifier.padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { pills() }
    }
}

private val FIELD = RoundedCornerShape(8.dp)

private val minuteSteps = listOf("−5m" to -5 * MINUTE, "−1m" to -MINUTE, "+1m" to MINUTE, "+5m" to 5 * MINUTE)

/** Book choice: "No book" plus the given books, titles in Newsreader. */
@Composable
fun BookChooser(books: List<Book>, selected: Long?, onSelect: (Long?) -> Unit) {
    val t = tokens
    Text("Book", style = Type.body, color = t.inkSecondary, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    // The row runs to the sheet's edges, so a chip cut off there reads as more to come. It starts where the chosen book is in view.
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = books.indexOfFirst { it.id == selected } + 1
        val shown = snapshotFlow { state.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
        val chip = shown.visibleItemsInfo.firstOrNull { it.index == index }
        if (chip == null || chip.offset + chip.size > shown.viewportEndOffset - shown.afterContentPadding) state.scrollToItem(index)
    }
    LazyRow(
        Modifier.bleed(SHEET_MARGIN), state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = SHEET_MARGIN, end = SHEET_MARGIN, bottom = 8.dp),
    ) {
        item { BookChip(null, "No book", selected == null) { onSelect(null) } }
        items(books, key = { it.id }) { b -> BookChip(b, b.title, selected == b.id) { onSelect(b.id) } }
    }
}

/** Which read an entry belongs to. Nothing for a book read once. [selected] null is the latest read. */
@Composable
private fun ReadOfBook(book: Book?, past: List<PastRead>, selected: Long?, onSelect: (Long?) -> Unit) {
    if (book == null) return
    val reads = Reads.of(book, past)
    if (reads.size > 1) ReadChooser(reads.map { it.readId to it.label }, selected, onSelect)
}

/** "1st read", "2nd read" and so on in one row that scrolls when they don't fit, starting at the [selected] one. */
@Composable
fun <T> ReadChooser(reads: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberLazyListState(reads.indexOfFirst { it.first == selected }.coerceAtLeast(0))
    LazyRow(modifier.bleed(SHEET_MARGIN), state, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = SHEET_MARGIN, vertical = 4.dp)) {
        items(reads) { (value, label) -> BookChip(null, label, value == selected) { onSelect(value) } }
    }
}

@Composable
private fun BookChip(book: Book?, label: String, on: Boolean, onClick: () -> Unit) {
    val t = tokens
    Row(
        Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) t.accent else t.surfaceElevated)
            .selectable(selected = on, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (book != null) {
            Box(Modifier.padding(end = 8.dp).height(16.dp).widthIn(min = 6.dp, max = 6.dp).background(bookColour(book), RoundedCornerShape(2.dp)))
            Text(label, style = Type.bookTitle, color = if (on) t.onAccent else t.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        } else {
            Text(label, style = Type.body, color = if (on) t.onAccent else t.inkSecondary, maxLines = 1)
        }
    }
}

/** [onDelete] deletes at the second tap; with a [deleteLabel] of its own it is something harmless, done at the first. */
@Composable
fun SheetButtons(
    onDelete: (() -> Unit)?,
    saveLabel: String,
    saveEnabled: Boolean = true,
    deleteLabel: String? = null,
    onSave: () -> Unit,
) {
    var asked by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (onDelete != null) TextAction(
                deleteLabel ?: if (asked) "Tap again to delete" else "Delete",
                { if (deleteLabel != null || asked) onDelete() else asked = true },
                Modifier.flushStart(),
            )
        }
        Button(onClick = onSave, enabled = saveEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(saveLabel, style = Type.bodyMedium)
        }
    }
}

/** Books to offer for an entry: the Rolodex plus the entry's own book if it has left the Rolodex. */
fun choosableBooks(reading: List<Book>, all: List<Book>, current: Long?): List<Book> {
    val extra = all.firstOrNull { it.id == current && reading.none { r -> r.id == it.id } }
    return if (extra != null) reading + extra else reading
}

/** Books to offer for a session on a day from [dayStart] on: those being read, and those finished since, for the last pages. */
internal fun loggableBooks(all: List<Book>, dayStart: Long): List<Book> =
    all.filter { it.status == BookStatus.READING } +
        all.filter { it.status == BookStatus.FINISHED && (it.finishedEpochMs ?: 0) >= dayStart }.sortedByDescending { it.finishedEpochMs }

/** Why the times picked can't be saved: the session they would [overlap]. [books] are all books. */
@Composable
private fun OverlapNote(overlap: Session, books: List<Book>) {
    val title = books.firstOrNull { it.id == overlap.bookId }?.title ?: "a session"
    RangeNote("Overlaps $title, ${formatTimeRange(overlap.startEpochMs, overlap.endEpochMs, hours24)}")
}

/** From and To of one session. [usual] is where the reader left off before it. Returns what is wrong with them. */
@Composable
private fun SessionPageFields(typedFrom: String?, usual: Int, onFrom: (String) -> Unit, to: String, onTo: (String) -> Unit, toFocus: FocusRequester? = null): Boolean {
    PagePair(
        { FromField(typedFrom, usual, onFrom, it) },
        { PageField("To page", to, onTo, if (toFocus != null) it.focusRequester(toFocus) else it) },
    )
    val from = fromPageOf(typedFrom, usual)
    val page = to.toIntOrNull()
    val backwards = from != null && page != null && page < from
    if (backwards) RangeNote(RangeProblem.BACKWARDS.text(null))
    return backwards
}

/**
 * Edit sheet for a session: trim start/end, reassign the book, note the pages, or delete. [allBooks] and
 * [sessions] are all there are; [books] are those to choose from. [toPages]: opened to fill in the pages.
 */
@Composable
fun EditSessionSheet(
    app: ReadingClockApp,
    session: Session,
    books: List<Book>,
    allBooks: List<Book>,
    past: List<PastRead>,
    sessions: List<Session>,
    resetHour: Int,
    stepSeconds: Long,
    toPages: Boolean = false,
    onDismiss: () -> Unit,
) {
    var start by remember { mutableLongStateOf(session.startEpochMs) }
    var end by remember { mutableLongStateOf(session.endEpochMs ?: 0L) }
    var bookId by remember { mutableStateOf(session.bookId) }
    var readId by remember { mutableStateOf(session.readId) }
    val storedPage = session.endPage?.toString() ?: ""
    var page by remember { mutableStateOf(storedPage) }
    val storedFrom = session.fromPage?.toString()
    /** Null as long as it is where the reader left off. */
    var from by remember { mutableStateOf(storedFrom) }
    val running = session.endEpochMs == null
    val moved = start != session.startEpochMs || (!running && end != session.endEpochMs)
    val (startAt, endAt) = if (moved) Overlaps.settled(sessions, start, if (running) null else end, except = session.id) else session.startEpochMs to session.endEpochMs
    val overlap = if (moved) Overlaps.find(sessions, startAt, endAt, System.currentTimeMillis(), before = session) else null
    // Only by picking a time: the steps stop before that.
    val endsFirst = !running && end < start
    val toCome = moved && (if (running) start else end) > System.currentTimeMillis()
    val zone = remember { ZoneId.systemDefault() }
    val earliest = remember { minOf(DayRules.dayStartEpochMs(session.dayKey, zone, resetHour), session.startEpochMs) }
    var picking by remember { mutableStateOf<String?>(null) }
    var typedAdjusted by remember { mutableStateOf<Long?>(null) }
    /** As it would be saved: no more taken off than the times allow. */
    fun fitted(adjusted: Long) = session.copy(startEpochMs = start, endEpochMs = if (running) null else end, adjustedSeconds = adjusted).fitted(System.currentTimeMillis())
    val shown = fitted(typedAdjusted ?: session.adjustedSeconds)
    val adjusted = shown.adjustedSeconds
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle(if (running) "Edit running session" else "Edit session")
        StepperRow("Start", formatTime(start, hours24), { d ->
            val now = System.currentTimeMillis()
            start = (start + d).coerceAtMost(if (running) now else end).coerceAtLeast(earliest)
        }, onValue = { picking = START })
        if (!running) StepperRow("End", formatTime(end, hours24), { d ->
            end = (end + d).coerceAtMost(System.currentTimeMillis()).coerceAtLeast(start)
        }, onValue = { picking = END })
        // Only for a session that has some: on any other the times do the same.
        if (session.adjustedSeconds != 0L) ReadingNotification.formatStep(stepSeconds).let { step ->
            StepperRow("Adjusted", if (adjusted == 0L) "None" else Durations.signed(adjusted), { d -> typedAdjusted = fitted(adjusted + d).adjustedSeconds }, steps = listOf("−$step" to -stepSeconds, "+$step" to stepSeconds))
        }
        Text(
            when {
                endsFirst -> "Ends before it starts"
                toCome -> if (running) "${formatTime(start, hours24)} is still to come" else "${formatTime(end, hours24)} is still to come"
                running -> "Still running · pause to set an end time"
                else -> listOfNotNull("Duration ${Durations.short(shown.lengthMs(end) / 1000)}", pausedText(shown)).joinToString()
            },
            style = Type.caption, color = if (endsFirst || toCome) tokens.accent else tokens.inkSecondary,
        )
        if (overlap != null) OverlapNote(overlap, allBooks)
        BookChooser(books, bookId) {
            // The stored pages are pages of the session's own book, not of another one.
            if (it != session.bookId && page == storedPage) page = ""
            if (it == session.bookId && page.isEmpty()) page = storedPage
            if (it != bookId) from = if (it == session.bookId) storedFrom else null
            if (it != bookId) readId = if (it == session.bookId) session.readId else null
            bookId = it
        }
        // What is being read now is always the latest read.
        if (!running) ReadOfBook(books.firstOrNull { it.id == bookId }, past, readId) { readId = it }
        val book = allBooks.firstOrNull { it.id == bookId }
        val usual = remember(book, readId, start, sessions) { bookAsRead(book, past, readId)?.let { PageTrail.fromAt(it, sessions, readId, start, except = session.id) } ?: 1 }
        val toFocus = remember { FocusRequester() }
        val backwards = !running && book != null && SessionPageFields(from, usual, { from = it }, page, { page = it }, toFocus)
        if (toPages && !running && book != null) LaunchedEffect(Unit) { toFocus.requestFocus() }
        SheetButtons(
            onDelete = {
                app.clockChange { deleteSession(session.id) }
                onDismiss()
            },
            saveLabel = "Save", saveEnabled = overlap == null && !backwards && !endsFirst && !toCome,
        ) {
            val endPage = if (bookId == null) null else page.toIntOrNull()
            // One that was stored stays until it is changed, also when it is where the reader left off by now.
            val fromPage = if (bookId == null) null else if (from == storedFrom) session.fromPage else fromPageOf(from, usual)
            app.clockChange { editSession(session.id, startAt, endAt, bookId, readId, fromPage, endPage, typedAdjusted) }
            onDismiss()
        }
    }
    picking?.let { which ->
        TimeOfDayPicker(which, if (which == START) start else end, { time ->
            if (which == END) end = PickedTimes.end(start, end, time, zone)
            else {
                val before = start
                start = PickedTimes.start(start, session.dayKey, time, zone, resetHour)
                session.endEpochMs?.let { end = PickedTimes.endFor(start, before, end, usual = it - session.startEpochMs) }
            }
        }) { picking = null }
    }
}

private const val START = "Start"
private const val END = "End"

/** [book] as it stood in the read [readId], for its start page. */
private fun bookAsRead(book: Book?, past: List<PastRead>, readId: Long?): Book? =
    book?.let { b -> Reads.of(b, past).firstOrNull { it.readId == readId }?.book ?: b }

/** Edit sheet for a manual adjustment: change the amount, reassign the book, or delete. */
@Composable
fun EditAdjustmentSheet(
    app: ReadingClockApp,
    adjustment: Adjustment,
    books: List<Book>,
    past: List<PastRead>,
    stepSeconds: Long,
    onDismiss: () -> Unit,
) {
    var delta by remember { mutableLongStateOf(adjustment.deltaSeconds) }
    var bookId by remember { mutableStateOf(adjustment.bookId) }
    var readId by remember { mutableStateOf(adjustment.readId) }
    val stepLabel = ReadingNotification.formatStep(stepSeconds)
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Edit adjustment")
        Text("Made at ${formatTime(adjustment.createdEpochMs, hours24)}", style = Type.caption, color = tokens.inkSecondary)
        StepperRow(
            "Amount", Durations.signed(delta), { d -> delta += d },
            steps = listOf("−5m" to -300L, "−$stepLabel" to -stepSeconds, "+$stepLabel" to stepSeconds, "+5m" to 300L),
        )
        BookChooser(books, bookId) {
            if (it != bookId) readId = if (it == adjustment.bookId) adjustment.readId else null
            bookId = it
        }
        ReadOfBook(books.firstOrNull { it.id == bookId }, past, readId) { readId = it }
        SheetButtons(
            onDelete = {
                app.clockChange { deleteAdjustment(adjustment.id) }
                onDismiss()
            },
            saveLabel = "Save",
        ) {
            app.clockChange { editAdjustment(adjustment.id, delta, bookId, readId) }
            onDismiss()
        }
    }
}

/**
 * "+ Log session": a finished session typed in by hand, on the reading day [dayKey]. Today it opens at the last
 * half hour without one, for an earlier day in the evening. It starts with the first of [likelyBooks] that can be chosen.
 */
@Composable
fun LogSessionSheet(
    app: ReadingClockApp,
    dayKey: String,
    resetHour: Int,
    allBooks: List<Book>,
    past: List<PastRead>,
    sessions: List<Session>,
    likelyBooks: List<Long?>,
    onDismiss: () -> Unit,
) {
    val openedAt = remember { System.currentTimeMillis() }
    val zone = remember { ZoneId.systemDefault() }
    val dayStart = remember { DayRules.dayStartEpochMs(dayKey, zone, resetHour) }
    val dayEnd = remember { DayRules.dayStartEpochMs(LocalDate.parse(dayKey).plusDays(1).toString(), zone, resetHour) }
    val books = remember(allBooks) { loggableBooks(allBooks, dayStart) }
    var duration by remember { mutableLongStateOf(minOf(30 * MINUTE, openedAt - dayStart).coerceAtLeast(MINUTE)) }
    var start by remember {
        mutableLongStateOf(Overlaps.opening(sessions, dayStart, dayEnd, evening = PickedTimes.inDay(dayKey, LocalTime.of(22, 0), zone, resetHour), openedAt, duration))
    }
    var picking by remember { mutableStateOf(false) }
    var bookId by remember { mutableStateOf(likelyBooks.firstOrNull { id -> books.any { it.id == id } }) }
    var readId by remember { mutableStateOf<Long?>(null) }
    var page by remember { mutableStateOf("") }
    var from by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()
    val end = start + duration
    val (startAt, endAt) = Overlaps.settled(sessions, start, end)
    val overlap = Overlaps.find(sessions, startAt, endAt, now)
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Log session")
        if (openedAt >= dayEnd) Text(formatDayHeader(dayKey), style = Type.body, color = tokens.inkSecondary, modifier = Modifier.padding(bottom = 4.dp))
        StepperRow("Start", formatTime(start, hours24), { d -> start = (start + d).coerceAtMost(minOf(now, dayEnd) - MINUTE).coerceAtLeast(dayStart) }, onValue = { picking = true })
        StepperRow("Length", Durations.short(duration / 1000), { d -> duration = (duration + d).coerceAtLeast(MINUTE) })
        Text(
            if (end > now) "${formatTime(end, hours24)} is still to come" else "Ends ${formatTime(end, hours24)}",
            style = Type.caption,
            color = if (end > now) tokens.accent else tokens.inkSecondary,
        )
        if (overlap != null && end <= now) OverlapNote(overlap, allBooks)
        BookChooser(books, bookId) {
            if (it != bookId) {
                readId = null
                from = null
            }
            bookId = it
        }
        ReadOfBook(books.firstOrNull { it.id == bookId }, past, readId) { readId = it }
        val book = allBooks.firstOrNull { it.id == bookId }
        val usual = remember(book, readId, start, sessions) { bookAsRead(book, past, readId)?.let { PageTrail.fromAt(it, sessions, readId, start) } ?: 1 }
        val backwards = book != null && SessionPageFields(from, usual, { from = it }, page, { page = it })
        SheetButtons(onDelete = null, saveLabel = "Log session", saveEnabled = end <= now && overlap == null && !backwards) {
            val endPage = if (bookId == null) null else page.toIntOrNull()
            val fromPage = if (bookId == null) null else fromPageOf(from, usual)
            app.clockChange { logSession(startAt, endAt ?: end, bookId, readId, fromPage, endPage) }
            onDismiss()
        }
    }
    if (picking) TimeOfDayPicker(START, start, { start = PickedTimes.start(start, dayKey, it, zone, resetHour) }) { picking = false }
}
