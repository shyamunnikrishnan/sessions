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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import app.readingclock.data.Settings
import app.readingclock.domain.BookTime
import app.readingclock.domain.DayRules
import app.readingclock.domain.Durations
import app.readingclock.domain.GoodreadsLinks
import app.readingclock.domain.History
import app.readingclock.domain.Pages
import app.readingclock.domain.Reads
import app.readingclock.domain.StartPage
import app.readingclock.domain.TimerSnapshot
import app.readingclock.timer.ReadingNotification
import app.readingclock.ui.BookCover
import app.readingclock.ui.Hairline
import app.readingclock.ui.Pill
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.SpineBar
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatTime
import app.readingclock.ui.formatTimeRange
import app.readingclock.ui.hours24
import app.readingclock.ui.rememberNow
import app.readingclock.ui.sheets.AddBookSheet
import app.readingclock.ui.sheets.BookActionsSheet
import app.readingclock.ui.sheets.PastBooksSheet
import app.readingclock.ui.sheets.SummarySheet
import app.readingclock.ui.sheets.EditAdjustmentSheet
import app.readingclock.ui.sheets.EditBookSheet
import app.readingclock.ui.sheets.EditSessionSheet
import app.readingclock.ui.sheets.LogSessionSheet
import app.readingclock.ui.sheets.NotePageSheet
import app.readingclock.ui.sheets.OtherStart
import app.readingclock.ui.sheets.choosableBooks
import app.readingclock.ui.sheets.clockChange
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.ZoneId

private sealed interface TodaySheet {
    data object AddBook : TodaySheet
    data class Actions(val book: Book) : TodaySheet
    data class EditBook(val book: Book, val otherStart: OtherStart? = null) : TodaySheet
    data class EditSession(val session: Session) : TodaySheet
    data class EditAdjustment(val adjustment: Adjustment) : TodaySheet
    data object LogSession : TodaySheet
    data object PastBooks : TodaySheet
    data class Summary(val bookId: Long, val justFinished: Boolean) : TodaySheet
    /** [sessionId] is the session just stopped, or null when opened from the pages message. */
    data class NotePage(val sessionId: Long?, val bookId: Long) : TodaySheet
}

/** Index of the Rolodex header in the Today list, for the widget's book-strip deep link. */
private const val ROLODEX_INDEX = 3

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
    openBackupSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snap by remember { app.timerRepository.observe() }.collectAsState(initial = null)
    val settings by app.prefs.settings.collectAsState(initial = null)
    // Null until loaded, then "" when never closed, so the message can't flash up first.
    val hintClosedDay by remember { app.prefs.pagesHintClosedDay.map { it.orEmpty() } }.collectAsState(initial = null)
    val reading by remember { app.database.books().observeReading() }.collectAsState(initial = null)
    val allBooks by remember { app.database.books().observeAll() }.collectAsState(initial = emptyList())
    val allSessions by remember { app.database.sessions().observeAll() }.collectAsState(initial = emptyList())
    val allAdjustments by remember { app.database.adjustments().observeAll() }.collectAsState(initial = emptyList())
    val pastReads by remember { app.database.reads().observeAll() }.collectAsState(initial = emptyList())
    val now by rememberNow(1000, active = snap?.isRunning == true)
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<TodaySheet?>(null) }
    val listState = rememberLazyListState()

    // Widget book strip: focus the Rolodex, or add a first book.
    LaunchedEffect(rolodexPending, reading == null, snap == null) {
        val books = reading ?: return@LaunchedEffect
        val activeId = snap?.activeBookId
        if (!rolodexPending || snap == null) return@LaunchedEffect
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

    val s = snap ?: return
    val booksNow = reading ?: emptyList()
    val dayKey = s.dayKey
    val daySessions = allSessions.filter { it.dayKey == dayKey }
    val dayAdjustments = allAdjustments.filter { it.dayKey == dayKey }
    // The whole history is only added up when it changes; each tick just adds the running session.
    val closedSeconds = remember(allSessions, allAdjustments) { BookTime.closedSeconds(allSessions, allAdjustments) }
    val totals = BookTime.totals(closedSeconds, allSessions.lastOrNull { it.endEpochMs == null }, now)
    val pages = remember(allBooks, allSessions) {
        val byBook = allSessions.groupBy { it.bookId }
        allBooks.mapNotNull { b -> Pages.progress(b, byBook[b.id].orEmpty())?.let { b.id to it } }.toMap()
    }
    val titles = allBooks.associateBy { it.id }

    // The button does what it shows. The session is stopped and saved before any page is asked for.
    val onToggle: () -> Unit = {
        if (!s.isRunning) app.clockChange { start() }
        else app.appScope.launch {
            val stopped = app.timerRepository.pause()
            val bookId = stopped?.bookId
            if (bookId != null && settings?.pagePrompt == true) sheet = TodaySheet.NotePage(stopped.id, bookId)
            app.timerEffects.refresh()
        }
    }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "header") {
            TopRow(s)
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
            item(key = "rolodex-empty") { EmptyRolodex { sheet = TodaySheet.AddBook } }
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
                    onClick = { app.clockChange { setActiveBook(if (active) null else book.id) } },
                    onActions = { sheet = TodaySheet.Actions(book) },
                )
                if (hint) {
                    PagesHint(
                        onAdd = { sheet = TodaySheet.NotePage(null, book.id) },
                        onDismiss = { app.appScope.launch { app.prefs.setPagesHintClosedDay(dayKey) } },
                    )
                }
            }
        }
        item(key = "goodreads-shelf") { ShelfLink(underBooks = booksNow.isNotEmpty()) { openLink(GoodreadsLinks.SHELF_URL) } }
        val pastCount = allBooks.count { it.status != BookStatus.READING }
        if (pastCount > 0) {
            item(key = "past-books") {
                SectionHeader("Finished and archived · $pastCount", "Show", { sheet = TodaySheet.PastBooks }, Modifier.padding(top = 12.dp))
            }
        }
        item(key = "log-divider") { Hairline(Modifier.padding(top = 8.dp)) }
        item(key = "log-header") {
            SectionHeader("Today's sessions", "+ Log session", { sheet = TodaySheet.LogSession })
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
    /** [finishing]: the book is being marked as finished, which its copy here may not show yet. */
    fun summariesOf(book: Book, finishing: Boolean = false) = Reads.summaries(
        book, pastReads, allSessions, allAdjustments, ZoneId.systemDefault(), resetHour, now,
        withLatest = finishing || book.status != BookStatus.READING,
    )
    when (val open = sheet) {
        null -> {}
        TodaySheet.AddBook -> AddBookSheet(
            app, allBooks, resetHour, showMessage,
            onAdded = { showLinkMessage("Added ${it.title}", "Add on Goodreads", GoodreadsLinks.book(it.title, it.author, it.isbn)) },
            onDismiss = close,
        )
        TodaySheet.PastBooks -> PastBooksSheet(
            allBooks.filter { it.status != BookStatus.READING }.sortedByDescending { Reads.lastFinishMs(it, pastReads) ?: it.createdEpochMs },
            pastReads, totals, onOpen = { sheet = TodaySheet.Actions(it) }, onDismiss = close,
        )
        is TodaySheet.Actions -> BookActionsSheet(
            app, open.book,
            onEdit = { sheet = TodaySheet.EditBook(open.book) },
            canStopAgain = Reads.canUndo(open.book, pastReads, allSessions, allAdjustments),
            onSummary = if (summariesOf(open.book).isNotEmpty()) { { sheet = TodaySheet.Summary(open.book.id, justFinished = false) } } else null,
            onFinished = {
                val b = open.book
                // The summary has the Goodreads link; a read without any time has no summary.
                if (summariesOf(b, finishing = true).any { it.number == it.of }) sheet = TodaySheet.Summary(b.id, justFinished = true)
                else {
                    close()
                    showLinkMessage("Finished ${b.title}", "Update Goodreads", GoodreadsLinks.book(b.title, b.author, b.isbn))
                }
            },
            onDone = showMessage, onDismiss = close,
        )
        is TodaySheet.EditBook -> EditBookSheet(
            app, open.book, pages[open.book.id]?.currentPage?.takeIf { !Pages.needsCurrentPage(open.book, allSessions) }, open.otherStart, close,
        )
        is TodaySheet.EditSession -> EditSessionSheet(app, open.session, choosableBooks(booksNow, allBooks, open.session.bookId), pastReads, close)
        is TodaySheet.EditAdjustment -> EditAdjustmentSheet(
            app, open.adjustment, choosableBooks(booksNow, allBooks, open.adjustment.bookId), pastReads, s.stepSeconds, close,
        )
        is TodaySheet.NotePage -> titles[open.bookId]?.let { book ->
            // A start page is no answer to "what page are you on" once the book has been timed.
            val lastPage = pages[book.id]?.currentPage
                ?.takeIf { open.sessionId != null || !Pages.needsCurrentPage(book, allSessions) }
            // After stopping, only until the first page is noted: it would be a nag every time.
            val askStart = StartPage.known(book) == null && (open.sessionId == null || Pages.needsCurrentPage(book, allSessions))
            NotePageSheet(
                app, open.sessionId, book, lastPage,
                onOtherStart = if (askStart) { page, total -> sheet = TodaySheet.EditBook(book, OtherStart(page, total)) } else null,
                onDismiss = close,
            )
        }
        is TodaySheet.Summary -> titles[open.bookId]?.let { book ->
            summariesOf(book, finishing = open.justFinished).takeIf { it.isNotEmpty() }?.let { reads ->
                SummarySheet(
                    book, reads,
                    onGoodreads = if (open.justFinished) { { close(); openLink(GoodreadsLinks.book(book.title, book.author, book.isbn)) } } else null,
                    onDismiss = close,
                )
            }
        }
        TodaySheet.LogSession -> {
            val zone = ZoneId.systemDefault()
            val todayKey = DayRules.dayKey(System.currentTimeMillis(), zone, resetHour)
            LogSessionSheet(app, DayRules.dayStartEpochMs(todayKey, zone, resetHour), booksNow, pastReads, s.activeBookId, close)
        }
    }
}

@Composable
private fun TopRow(s: TimerSnapshot) {
    val t = tokens
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(formatDayHeader(s.dayKey), style = Type.title, color = t.inkPrimary, modifier = Modifier.weight(1f))
        Text(
            if (s.isRunning) "Reading" else "Paused",
            style = Type.bodyMedium,
            color = if (s.isRunning) t.accent else t.inkSecondary,
        )
    }
}

@Composable
private fun Controls(s: TimerSnapshot, onStep: (Boolean) -> Unit, onToggle: () -> Unit) {
    val t = tokens
    val step = ReadingNotification.formatStep(s.stepSeconds)
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill("−$step", { onStep(false) }, Modifier.width(88.dp), horizontalPadding = 8.dp)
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
        Pill("+$step", { onStep(true) }, Modifier.width(88.dp), horizontalPadding = 8.dp)
    }
}

/**
 * One book in the Rolodex list: small cover, title with the time read at the end of its line, author,
 * and the page reached when known, which gets the full width. At large text sizes the time goes last.
 * Tap makes it the active book (tap again to clear); the ⋮ button or a long-press opens finish, edit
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
            .semantics { contentDescription = listOfNotNull(book.title, if (active) "reading now" else null, progress).joinToString() }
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
                Text(
                    book.title, style = Type.bookTitle, color = t.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                if (!stacked) time(Modifier.padding(start = 8.dp).alignByBaseline())
            }
            Text(
                book.author.ifBlank { "Unknown author" },
                style = Type.caption, color = t.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (progress != null) Text(progress, style = Type.captionMedium, color = t.inkSecondary)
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
private fun EmptyRolodex(onAdd: () -> Unit) {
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
        Text("Add your first book", style = Type.body, color = t.inkPrimary)
    }
}

/**
 * Opens the user's currently-reading shelf on Goodreads. It is the last row of the book list: a line
 * above it as between books, the icon under the covers and the label under the titles. Without books
 * there is nothing to line up with, and it starts at the margin.
 */
@Composable
private fun ShelfLink(underBooks: Boolean, onClick: () -> Unit) {
    val t = tokens
    if (underBooks) Hairline(Modifier.padding(horizontal = 20.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "open your currently reading books in Goodreads", onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(if (underBooks) 40.dp else 20.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.app_ic_bookshelf), null, tint = t.accent, modifier = Modifier.offset(x = if (underBooks) 0.dp else (-2).dp).size(20.dp))
        }
        Text("Goodreads shelf", style = Type.captionMedium, color = t.accent, modifier = Modifier.padding(start = if (underBooks) 12.dp else 8.dp))
    }
}

@Composable
private fun LogRow(
    spine: String?,
    title: @Composable () -> Unit,
    subtitle: String,
    trailing: String?,
    onClick: () -> Unit,
    trailingAccent: Boolean = false,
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
        SpineBar(spine)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            title()
            Text(subtitle, style = Type.caption, color = t.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Text(trailing, style = Type.bodyBold, color = if (trailingAccent) t.accent else t.inkPrimary)
    }
}

@Composable
fun SessionRow(session: Session, book: Book?, now: Long, onClick: () -> Unit) {
    val t = tokens
    val running = session.endEpochMs == null
    LogRow(
        spine = book?.spineColor,
        title = {
            if (book != null) {
                Text(book.title, style = Type.bookTitle, color = t.inkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text("Unassigned", style = Type.body, color = t.inkSecondary)
            }
        },
        subtitle = formatTimeRange(session.startEpochMs, session.endEpochMs, hours24),
        trailing = Durations.short(History.sessionSeconds(session, now)),
        onClick = onClick,
        trailingAccent = running,
    )
}

@Composable
fun AdjustmentRow(adjustment: Adjustment, book: Book?, onClick: () -> Unit) {
    LogRow(
        spine = book?.spineColor,
        title = { Text("${Durations.signed(adjustment.deltaSeconds)} · Adjustment", style = Type.body, color = tokens.inkPrimary) },
        subtitle = formatTime(adjustment.createdEpochMs, hours24) + (book?.let { " · ${it.title}" } ?: ""),
        trailing = null,
        onClick = onClick,
    )
}
