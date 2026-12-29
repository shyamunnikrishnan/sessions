package app.readingclock.ui.today

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.Session
import app.readingclock.data.Settings
import app.readingclock.domain.BookMove
import app.readingclock.domain.BookTime
import app.readingclock.domain.DayRules
import app.readingclock.domain.Durations
import app.readingclock.domain.GoodreadsLinks
import app.readingclock.domain.History
import app.readingclock.domain.Pages
import app.readingclock.domain.TimerSnapshot
import app.readingclock.timer.ReadingNotification
import app.readingclock.ui.BookCover
import app.readingclock.ui.BookMark
import app.readingclock.ui.Hairline
import app.readingclock.ui.Pill
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.books.AddFirstBook
import app.readingclock.ui.books.BookSheet
import app.readingclock.ui.books.BookSheets
import app.readingclock.ui.books.BookTables
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatTime
import app.readingclock.ui.formatTimeRange
import app.readingclock.ui.hours24
import app.readingclock.ui.rememberNow
import app.readingclock.ui.rememberToday
import app.readingclock.ui.sheets.AddBookSheet
import app.readingclock.ui.sheets.EditAdjustmentSheet
import app.readingclock.ui.sheets.EditSessionSheet
import app.readingclock.ui.sheets.LogSessionSheet
import app.readingclock.ui.sheets.choosableBooks
import app.readingclock.ui.sheets.clockChange
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private sealed interface TodaySheet {
    data object AddBook : TodaySheet
    data class EditSession(val session: Session) : TodaySheet
    data class EditAdjustment(val adjustment: Adjustment) : TodaySheet
    data class LogSession(val dayKey: String) : TodaySheet
    data class OfBook(val sheet: BookSheet) : TodaySheet
}

/** Index of the Rolodex header in the Today list, for the widget's book-strip deep link. */
private const val ROLODEX_INDEX = 3

/** Lets Today appear before a sheet comes up over it by itself. */
private const val ASK_AFTER_MS = 400L

/**
 * Today. Header, dial, controls and Rolodex sit above the
 * fold on a 390×844dp phone; today's log follows below a hairline.
 *
 * [rolodexPending] is set when the widget's book strip opens the app; [onRolodexHandled] clears it.
 * [showLinkMessage] is a message whose action opens a Goodreads link; [openLink] opens one directly.
 */
@Composable
fun TodayScreen(
    app: ReadingClockApp,
    rolodexPending: Boolean,
    onRolodexHandled: () -> Unit,
    showMessage: (String) -> Unit,
    showLinkMessage: (message: String, action: String, url: String) -> Unit,
    openLink: (String) -> Unit,
    offerFinish: (Book) -> Unit,
    /** Says that the running session went to another book, and offers to split it there. Null when there is nothing to split. */
    offerSplit: (BookMove?, Book) -> Unit,
    openBackupSettings: () -> Unit,
    onBook: (Long) -> Unit,
    /** Stops the clock, and asks for the page or says what became of the session. The other screens use the same one. */
    onPause: () -> Unit,
    /** Something opened by [onPause] or a message is over the screen. */
    covered: Boolean,
    modifier: Modifier = Modifier,
) {
    val settings by app.prefs.settings.collectAsState(initial = null)
    // A new reading day changes no table, so the clock is asked again then. The last snapshot shows until it answers.
    val today = rememberToday(settings?.resetHour)
    val snap by remember(today) { app.timerRepository.observe() }.collectAsState(initial = null)
    // Null until loaded, then "" when never closed, so the message can't flash up first.
    val hintClosedDay by remember { app.prefs.pagesHintClosedDay.map { it.orEmpty() } }.collectAsState(initial = null)
    val reading by remember { app.database.books().observeReading() }.collectAsState(initial = null)
    val loadedBooks by remember { app.database.books().observeAll() }.collectAsState(initial = null)
    val loadedSessions by remember { app.database.sessions().observeAll() }.collectAsState(initial = null)
    val allAdjustments by remember { app.database.adjustments().observeAll() }.collectAsState(initial = emptyList())
    val pastReads by remember { app.database.reads().observeAll() }.collectAsState(initial = emptyList())
    val now by rememberNow(1000, active = snap?.isRunning == true)
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<TodaySheet?>(null) }
    val listState = rememberLazyListState()

    // The page of a session stopped from a widget or the notification is asked for here, once. It gives way to
    // whatever the widget opened the app for, and to a sheet left open, and is then asked for the next time.
    var ledHere by remember { mutableStateOf(false) }
    val stillToOpen by rememberUpdatedState(rolodexPending)
    val coveredNow by rememberUpdatedState(covered)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                app.prefs.pageAsk.filterNotNull().collect { ask ->
                    delay(ASK_AFTER_MS)
                    if (stillToOpen || ledHere || coveredNow || sheet != null) return@collect
                    app.prefs.setPageAsk(null)
                    val session = if (app.prefs.current().pagePrompt) app.timerRepository.sessionToAskAbout(ask) else null
                    session?.bookId?.let { sheet = TodaySheet.OfBook(BookSheet.NotePage(session.id, it)) }
                }
            } finally {
                ledHere = false
            }
        }
    }

    // Widget book strip: focus the Rolodex, or add a first book.
    LaunchedEffect(rolodexPending, reading == null, snap == null) {
        val books = reading ?: return@LaunchedEffect
        val activeId = snap?.activeBookId
        if (!rolodexPending || snap == null) return@LaunchedEffect
        ledHere = true
        if (books.isEmpty()) {
            sheet = TodaySheet.AddBook
        } else {
            // In its own coroutine, so clearing the request below doesn't cancel the scroll.
            scope.launch {
                val active = books.indexOfFirst { it.id == activeId }
                listState.animateScrollToItem(if (active >= 0) ROLODEX_INDEX + 1 + active else ROLODEX_INDEX)
            }
        }
        onRolodexHandled()
    }

    // All at once: a list that starts out shorter would lose its place on the way back from a book's page.
    val s = snap ?: return
    val booksNow = reading ?: return
    val allBooks = loadedBooks ?: return
    val allSessions = loadedSessions ?: return
    val dayKey = s.dayKey
    val daySessions = allSessions.filter { it.dayKey == dayKey }
    val dayAdjustments = allAdjustments.filter { it.dayKey == dayKey }
    // The whole history is only added up when it changes; each tick just adds the running session.
    val closedSeconds = remember(allSessions, allAdjustments) { BookTime.closedSeconds(allSessions, allAdjustments) }
    val totals = BookTime.totals(closedSeconds, allSessions.lastOrNull { it.endEpochMs == null }, now)
    val paceFrom = settings?.paceFrom ?: Settings().paceFrom
    val pages = remember(allBooks, allSessions, paceFrom) {
        val byBook = allSessions.groupBy { it.bookId }
        allBooks.mapNotNull { b -> Pages.progress(b, byBook[b.id].orEmpty(), paceFrom)?.let { b.id to it } }.toMap()
    }
    val titles = allBooks.associateBy { it.id }

    // The button does what it shows.
    val onToggle: () -> Unit = { if (s.isRunning) onPause() else app.clockChange { start() } }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "header") {
            TopRow(s, noBook = booksNow.isNotEmpty() && s.activeBookId == null)
            BackupHint(app, openBackupSettings)
        }
        item(key = "dial") {
            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                Dial(s, now, onFlip = { app.clockChange { setCountUp(!s.countUp) } })
            }
        }
        item(key = "controls") {
            Controls(s, onStep = { fwd -> app.clockChange { step(fwd) } }, onToggle = onToggle)
        }
        item(key = "rolodex-header") {
            SectionHeader("Reading now", "+ Add book", { sheet = TodaySheet.AddBook }, Modifier.padding(top = 12.dp))
        }
        if (booksNow.isEmpty()) {
            item(key = "rolodex-empty") { AddFirstBook(first = allBooks.isEmpty()) { sheet = TodaySheet.AddBook } }
        }
        booksNow.forEachIndexed { i, book ->
            item(key = "b${book.id}") {
                if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                val active = book.id == s.activeBookId
                val minSeconds = settings?.timeLeftAfterSeconds ?: Long.MAX_VALUE
                val readSeconds = closedSeconds[book.id] ?: 0
                val timeLeftOn = settings?.timeLeftEnabled == true
                val hint = active && timeLeftOn && hintClosedDay.let { it != null && it != dayKey } && Pages.needsPages(book, allSessions, readSeconds, minSeconds)
                RolodexRow(
                    book = book,
                    active = active,
                    seconds = totals[book.id] ?: 0,
                    progress = pages[book.id]?.shownAfter(readSeconds, minSeconds)?.text,
                    hintBelow = hint,
                    onClick = {
                        app.appScope.launch {
                            val move = app.timerRepository.setActiveBook(book.id)
                            app.timerEffects.refresh()
                            offerSplit(move, book)
                        }
                    },
                    onProgress = { onBook(book.id) },
                    onActions = { sheet = TodaySheet.OfBook(BookSheet.Actions(book)) },
                )
                if (hint) {
                    PagesHint(
                        onAdd = { sheet = TodaySheet.OfBook(BookSheet.NotePage(null, book.id)) },
                        onDismiss = { app.appScope.launch { app.prefs.setPagesHintClosedDay(dayKey) } },
                    )
                }
            }
        }
        item(key = "log-divider") { Hairline(Modifier.padding(top = 8.dp)) }
        item(key = "log-header") {
            SectionHeader("Today's sessions", "+ Log session", {
                sheet = TodaySheet.LogSession(DayRules.dayKey(System.currentTimeMillis(), ZoneId.systemDefault(), settings?.resetHour ?: Settings.DEFAULT_RESET_HOUR))
            })
        }
        val entries = (daySessions.map { it.startEpochMs to it as Any } + dayAdjustments.map { it.createdEpochMs to it as Any })
            .sortedBy { it.first }
            .map { it.second }
        if (entries.isEmpty()) {
            item(key = "log-empty") {
                Text(
                    "No sessions yet today.",
                    style = Type.body, color = tokens.inkSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
        entries.forEachIndexed { i, entry ->
            item(key = if (entry is Session) "s${entry.id}" else "a${(entry as Adjustment).id}") {
                if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                when (entry) {
                    is Session -> SessionRow(entry, titles[entry.bookId], now) { sheet = TodaySheet.EditSession(entry) }
                    is Adjustment -> AdjustmentRow(entry, titles[entry.bookId]) { sheet = TodaySheet.EditAdjustment(entry) }
                }
            }
        }
    }

    val close = { sheet = null }
    val resetHour = settings?.resetHour ?: Settings.DEFAULT_RESET_HOUR
    when (val open = sheet) {
        null -> {}
        TodaySheet.AddBook -> AddBookSheet(
            app, allBooks, resetHour, showMessage,
            onAdded = { showLinkMessage("Added ${it.title}", "Add on Goodreads", GoodreadsLinks.book(it.title, it.author, it.isbn)) },
            onDismiss = close,
        )
        is TodaySheet.EditSession -> EditSessionSheet(app, open.session, choosableBooks(booksNow, allBooks, open.session.bookId), allBooks, pastReads, allSessions, resetHour, s.stepSeconds, onDismiss = close)
        is TodaySheet.EditAdjustment -> EditAdjustmentSheet(
            app, open.adjustment, choosableBooks(booksNow, allBooks, open.adjustment.bookId), pastReads, s.stepSeconds, close,
        )
        is TodaySheet.OfBook -> BookSheets(
            app, open.sheet, BookTables(allBooks, pastReads, allSessions, allAdjustments, resetHour, now),
            onOpen = { sheet = it?.let(TodaySheet::OfBook) }, showMessage, showLinkMessage, openLink, offerFinish, onProgress = onBook,
        )
        is TodaySheet.LogSession -> LogSessionSheet(app, open.dayKey, resetHour, allBooks, pastReads, allSessions, listOf(s.activeBookId), close)
    }
}

@Composable
private fun TopRow(s: TimerSnapshot, noBook: Boolean) {
    val t = tokens
    val status: @Composable () -> Unit = {
        Text(s.status(noBook), style = Type.bodyMedium, color = if (s.isRunning) t.accent else t.inkSecondary)
    }
    // The longer texts leave no room for the date at large text sizes, and go under it.
    val below = noBook && LocalDensity.current.fontScale >= 1.3f
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(formatDayHeader(s.dayKey), style = Type.title, color = t.inkPrimary)
            if (below) status()
        }
        if (!below) status()
    }
}

@Composable
private fun Controls(s: TimerSnapshot, onStep: (Boolean) -> Unit, onToggle: () -> Unit) {
    val t = tokens
    val step = ReadingNotification.formatStep(s.stepSeconds)
    // Grey without a session to change, for example after another book was chosen. Starting the clock brings them back.
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill("−$step", { onStep(false) }, Modifier.width(88.dp), enabled = s.canStep, horizontalPadding = 8.dp)
        Spacer(Modifier.width(24.dp))
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(t.accent)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { contentDescription = if (s.isRunning) "Pause" else "Start reading" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (s.isRunning) R.drawable.app_ic_pause else R.drawable.app_ic_play),
                contentDescription = null,
                tint = t.onAccent,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(24.dp))
        Pill("+$step", { onStep(true) }, Modifier.width(88.dp), enabled = s.canStep, horizontalPadding = 8.dp)
    }
}

/** The dot after the title of the active book. It grows with the text. */
private val DOT = 6.sp

/** Right after the end of the last line of [title], halfway up its small letters, also when it is cut off. */
private fun DrawScope.dotAfter(title: TextLayoutResult, color: Color) {
    val last = title.lineCount - 1
    val dot = DOT.toPx()
    drawCircle(color, dot / 2, Offset(title.getLineRight(last) + dot * 1.4f, title.getLineBaseline(last) - dot * 0.6f))
}

/**
 * One book in the Rolodex list: small cover, title with the time read at the end of its line, author,
 * and the page reached when known. That line always ends with the way to the book's page. At large text sizes the
 * time goes last. The active book has a dot after its title.
 * Tap makes it the active book, and changes nothing when it already is; the ⋮ button or a long-press opens finish, edit
 * and archive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RolodexRow(
    book: Book,
    active: Boolean,
    seconds: Long,
    progress: String?,
    /** The pages message follows, and belongs closer to the book than to the line under it. */
    hintBelow: Boolean,
    onClick: () -> Unit,
    onProgress: () -> Unit,
    onActions: () -> Unit,
) {
    val t = tokens
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val time: @Composable (Modifier) -> Unit = {
        Text(Durations.short(seconds), style = Type.captionMedium, color = if (active) t.accent else t.inkSecondary, modifier = it)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onActions, onLongClickLabel = "Book actions")
            .semantics {
                contentDescription = listOfNotNull(book.title, progress).joinToString()
                selected = active
            }
            .padding(start = 20.dp, top = 8.dp, bottom = if (hintBelow) 0.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 40.dp, height = 60.dp)
                .border(if (active) 1.5.dp else 0.dp, if (active) t.accent else Color.Transparent, RoundedCornerShape(4.dp))
                .clip(RoundedCornerShape(4.dp)),
        ) {
            BookCover(book.title, book.spineColor, book.coverUrl, Modifier.fillMaxSize(), showTitle = false)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row {
                var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
                Text(
                    book.title, style = Type.bookTitle, color = t.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { laidOut = it },
                    // Every title leaves room for the dot, so that none changes when another book is chosen.
                    modifier = Modifier.weight(1f).alignByBaseline()
                        .drawBehind { if (active) laidOut?.let { dotAfter(it, t.accent) } }
                        .padding(end = with(LocalDensity.current) { (DOT * 2).toDp() }),
                )
                if (!stacked) time(Modifier.padding(start = 8.dp).alignByBaseline())
            }
            Text(
                book.author.ifBlank { "Unknown author" },
                style = Type.caption, color = t.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(progress.orEmpty(), style = Type.captionMedium, color = t.inkSecondary, modifier = Modifier.weight(1f))
                ProgressButton(onProgress)
            }
            if (stacked) time(Modifier)
        }
        Box(
            Modifier
                .size(48.dp)
                .clickable(role = Role.Button, onClick = onActions)
                .semantics { contentDescription = "Book actions" },
            contentAlignment = Alignment.Center,
        ) {
            // The dots are narrow: moved a little, they end on the same line as the rest.
            Icon(painterResource(R.drawable.app_ic_more), null, tint = t.inkSecondary, modifier = Modifier.offset(x = 2.dp).size(20.dp))
        }
    }
}

/**
 * Opens the book's page, at the end of the line with the page. It takes no more room than its icon, and
 * its touch area reaches past that to the left and upwards, not into the ⋮ or the row below.
 */
@Composable
private fun ProgressButton(onClick: () -> Unit) {
    Box(
        Modifier
            .layout { measurable, _ ->
                val touch = 48.dp.roundToPx()
                // No taller than a line of text, which leaves the row as high as it was.
                val height = 16.dp.roundToPx()
                val width = 6.dp.roundToPx() + GRAPH.roundToPx()
                val placeable = measurable.measure(Constraints.fixed(touch, touch))
                layout(width, height) { placeable.place(width - touch, height + 9.dp.roundToPx() - touch) }
            }
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Open book" },
        contentAlignment = Alignment.BottomEnd,
    ) {
        // The icon has a small margin of its own: moved by it, the line ends where the time above it does.
        Icon(painterResource(R.drawable.app_ic_graph), null, tint = tokens.accent, modifier = Modifier.padding(bottom = 7.dp).offset(x = 2.dp).size(GRAPH))
    }
}

private val GRAPH = 20.dp

/** Under the book being read, once its time left could be shown but for the total or the current page. Closing it hides it until the next day. */
@Composable
private fun PagesHint(onAdd: () -> Unit, onDismiss: () -> Unit) {
    val t = tokens
    Row(Modifier.fillMaxWidth().padding(start = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onAdd).padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Add pages to see time left", style = Type.captionMedium, color = t.accent)
        }
        Box(
            Modifier.size(48.dp).clickable(role = Role.Button, onClick = onDismiss).semantics { contentDescription = "Hide until tomorrow" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.app_ic_close), null, tint = t.inkSecondary, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun LogRow(
    book: Book?,
    title: @Composable () -> Unit,
    subtitle: String,
    trailing: String?,
    onClick: () -> Unit,
    trailingAccent: Boolean = false,
    subtitleLines: Int = 1,
    action: String? = null,
) {
    val t = tokens
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookMark(book)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            title()
            Text(subtitle, style = Type.caption, color = t.inkSecondary, maxLines = subtitleLines, overflow = TextOverflow.Ellipsis)
            if (action != null) Text(action, style = Type.captionMedium, color = t.accent)
        }
        if (trailing != null) Text(trailing, style = Type.bodyBold, color = if (trailingAccent) t.accent else t.inkPrimary)
    }
}

/**
 * With [day], in a list of one book, that takes the place of its title, and [pages] are there too.
 * [addPages]: its time counts for no pages yet. Breaks and what was added or taken off by hand follow the times:
 * they are why the length at the end isn't the time between them.
 */
@Composable
fun SessionRow(session: Session, book: Book?, now: Long, day: String? = null, pages: String? = null, addPages: Boolean = false, onClick: () -> Unit) {
    val t = tokens
    val running = session.endEpochMs == null
    val adjusted = session.adjustedSeconds.takeIf { it != 0L }?.let(Durations::signed)
    val paused = pausedText(session)
    // At large text sizes the pages would be cut off at the end of the times.
    val large = LocalDensity.current.fontScale >= 1.3f
    LogRow(
        book = book,
        title = {
            if (day != null) {
                Text(day, style = Type.body, color = t.inkPrimary)
            } else if (book != null) {
                Text(book.title, style = Type.bookTitle, color = t.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text("No book", style = Type.body, color = t.inkSecondary)
            }
        },
        subtitle = listOfNotNull(formatTimeRange(session.startEpochMs, session.endEpochMs, hours24), paused, adjusted, pages).joinToString(if (large) "\n" else " · "),
        subtitleLines = (if (day == null) 1 else if (large) 3 else 2) + (if (large) listOfNotNull(paused, adjusted).size else 0),
        action = if (addPages) "Add pages" else null,
        trailing = Durations.short(History.sessionSeconds(session, now)),
        onClick = onClick,
        trailingAccent = running,
    )
}

/** "2m paused"; nothing for less than a minute, as the times are in whole minutes too. */
internal fun pausedText(session: Session): String? = session.pausedSeconds.takeIf { it >= 60 }?.let { "${Durations.short(it)} paused" }

@Composable
fun AdjustmentRow(adjustment: Adjustment, book: Book?, day: String? = null, onClick: () -> Unit) {
    LogRow(
        book = book,
        title = { Text("${Durations.signed(adjustment.deltaSeconds)} · Adjustment", style = Type.body, color = tokens.inkPrimary) },
        subtitle = if (day != null) day else formatTime(adjustment.createdEpochMs, hours24) + (book?.let { " · ${it.title}" } ?: ""),
        trailing = null,
        onClick = onClick,
    )
}
