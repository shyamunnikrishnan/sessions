package app.readingclock.ui.books

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.domain.BookPage
import app.readingclock.domain.DayRules
import app.readingclock.domain.Finish
import app.readingclock.domain.GoingBy
import app.readingclock.domain.GraphPoint
import app.readingclock.domain.PageGraph
import app.readingclock.domain.Pages
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.Reads
import app.readingclock.domain.UsualLine
import app.readingclock.ui.BackButton
import app.readingclock.ui.BookCover
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatFinishDay
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.history.HistoryData
import app.readingclock.ui.history.QuietLine
import app.readingclock.ui.history.rememberHistoryData
import app.readingclock.ui.history.rememberWorkedOut
import app.readingclock.ui.share.ShareButton
import app.readingclock.ui.share.SharePicture
import app.readingclock.ui.share.ShareSheet
import app.readingclock.ui.sheets.FinishedFact
import app.readingclock.ui.sheets.ReadFacts
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel

/**
 * The page of one book, opened from Books or Today. While it is being read: when it will be finished,
 * the time left, and its pages over time, with the rest under them in [BookDetails]. Finished or archived: what the reading came to.
 */
@Composable
fun BookScreen(
    app: ReadingClockApp,
    bookId: Long,
    onBack: () -> Unit,
    showMessage: (String) -> Unit,
    showLinkMessage: (message: String, action: String, url: String) -> Unit,
    openLink: (String) -> Unit,
    offerFinish: (Book) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    var sheet by remember { mutableStateOf<BookSheet?>(null) }
    /** Taps on what the finish date goes by, each of which shows the reading time in the details once. */
    val toReadingTime = remember { Channel<Unit>(Channel.CONFLATED) }
    /** The graph has the number of the page the usual speed would have led to; otherwise the details say it. */
    var usualInGraph by remember { mutableStateOf(true) }
    var details by rememberSaveable { mutableStateOf(false) }
    /** The list of sessions is open, in place of the page. */
    var sessions by rememberSaveable { mutableStateOf(false) }
    // Keeps what was picked on the page under it.
    val underSessions = rememberSaveableStateHolder()
    var sharing by remember { mutableStateOf<SharePicture?>(null) }
    var pickedRead by rememberSaveable { mutableStateOf<Int?>(null) }

    val data = rememberHistoryData(app) ?: return
    val book = data.booksById[bookId]
    if (book == null) { // deleted
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val reading = book.status == BookStatus.READING
    // Once finished, the page opens on the read that just ended, not on one picked before it.
    LaunchedEffect(reading) { if (reading) pickedRead = null }
    val reads = remember(data) { if (reading) emptyList() else data.summaries(bookId) }
    val read = reads.firstOrNull { it.number == pickedRead } ?: reads.lastOrNull()

    val scroll = rememberScrollState()
    val page = if (!reading) null else rememberWorkedOut(data, bookId) {
        BookPage.of(
            book, data.books, data.reads, data.sessions, data.adjustments, data.settings,
            ReadingSpeed.inUse(data.settings, data.workedOutSpeed), ZoneId.systemDefault(), data.now,
        )
    }?.result

    if (sessions) {
        // Of the read whose summary is on the page, or else of the one going on.
        val all = Reads.of(book, data.reads)
        val shown = all.firstOrNull { it.number == read?.number } ?: all.last()
        BookSessions(app, book, shown.readId, shown.label.takeIf { all.size > 1 }, data, onBack = { sessions = false }, modifier)
        return
    }

    underSessions.SaveableStateProvider("page") {
        Column(modifier.fillMaxSize().verticalScroll(scroll)) {
            Row(Modifier.fillMaxWidth().padding(end = 6.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack)
                Spacer(Modifier.weight(1f))
                if (read?.summary?.finished == true) ShareButton({ sharing = SharePicture.of(book, read) })
                MoreButton { sheet = BookSheet.Actions(book) }
            }
            if (reading) {
                Heading(book, page?.progress?.pageText)
                if (page != null) {
                    Projected(page, data, usual = if (details) page.usualShown(data.settings) else null, onUsualPage = { usualInGraph = it }, onGoingBy = { details = true; toReadingTime.trySend(Unit) }, onAddPages = { sheet = BookSheet.NotePage(null, book.id) })
                    BookDetails(app, book, page, data, usualInGraph, toReadingTime, details, { details = !details }, onSessions = { sessions = true }) { sheet = BookSheet.Edit(book, toWords = it) }
                }
            } else {
                Heading(book, if (book.status == BookStatus.ARCHIVED) remember(data) { Pages.progress(book, data.sessions)?.pageText } else null)
                if (read == null) {
                    QuietLine("No reading time was recorded.", Modifier.padding(top = 12.dp))
                    val days = data.finishDays(book, null)
                    if (book.finishedEpochMs != null && days != null) Column(Modifier.padding(horizontal = 20.dp)) {
                        FinishedFact(app, book, null, DayRules.dayKey(book.finishedEpochMs, ZoneId.systemDefault(), data.settings.resetHour), days)
                    }
                } else Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                    ReadFacts(app, book, reads, read, data.finishDays(book, read.readId), onEdit = { sheet = BookSheet.Edit(book, toWords = it) }, onSessions = { sessions = true }) { pickedRead = it }
                }
            }
        }
    }

    BookSheets(
        app, sheet, BookTables(data.books, data.reads, data.sessions, data.adjustments, data.settings.resetHour, data.now),
        // Finished and archived books have their summary on the page.
        { sheet = it }, showMessage, showLinkMessage, openLink, offerFinish, onPage = true,
    )
    sharing?.let { ShareSheet(it) { sharing = null } }
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = "Book actions" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.app_ic_more), null, tint = tokens.inkSecondary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Heading(book: Book, pageText: String?) {
    val t = tokens
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(
            book.title, book.spineColor, book.coverUrl,
            Modifier.size(width = 72.dp, height = 108.dp).clip(RoundedCornerShape(4.dp)), showTitle = false,
        )
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                book.title, style = Type.bookTitle.copy(fontSize = Type.heading.fontSize, lineHeight = Type.heading.lineHeight),
                color = t.inkPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
            )
            if (book.author.isNotBlank()) Text(book.author, style = Type.caption, color = t.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pageText != null) Text(pageText, style = Type.captionMedium, color = t.inkSecondary)
        }
    }
}

@Composable
private fun Projected(page: BookPage, data: HistoryData, usual: UsualLine?, onUsualPage: (Boolean) -> Unit, onGoingBy: () -> Unit, onAddPages: () -> Unit) {
    val t = tokens
    val st = data.settings
    val left = page.secondsLeft
    if (left != null) Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
        val goingBy = GoingBy.of(page.basis, st.timeSpan, page.noDate, aWeek(page.weekSeconds))
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            val timeLeft = "About ${Pages.roughly(left)} left"
            val finish = page.finish
            if (finish != null) {
                Text("Finish around", style = Type.caption, color = t.inkSecondary)
                Text(formatFinishDay(finish.day, LocalDate.parse(data.todayKey)), style = Type.dial, color = t.inkPrimary)
                Text(timeLeft, style = Type.body, color = t.inkSecondary)
            } else Text(timeLeft, style = Type.title, color = t.inkPrimary)
            goingBy.noDate?.let { Text(it, style = Type.caption, color = t.inkSecondary, modifier = Modifier.padding(top = 4.dp)) }
        }
        // Looks like the text around it. Its touch area reaches past it, but not over a button close by.
        Text(
            goingBy.line, style = Type.caption, color = t.inkSecondary,
            modifier = Modifier.padding(top = 4.dp).offset(x = -4.dp).clip(RoundedCornerShape(4.dp))
                .clickable(role = Role.Button, onClickLabel = "Change the reading time", onClick = onGoingBy).padding(horizontal = 4.dp),
        )
    }
    // Without any time left to show there is no date either, and the line stands in its place.
    if (page.asksForPages) TextAction(if (left == null) "Add pages to see when you'll finish" else "Add pages", onAddPages, Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp).flushStart())
    page.graph?.let {
        Spacer(Modifier.height(12.dp))
        BookGraph(it, page.finish, page.usualFinish, data, usual, onUsualPage)
    }
    Spacer(Modifier.height(28.dp))
}

/** [PagesGraph] with its dates and what a screen reader hears. */
@Composable
private fun BookGraph(graph: PageGraph, finish: Finish?, usualFinish: Finish?, data: HistoryData, usual: UsualLine?, onUsualPage: (Boolean) -> Unit) {
    val zone = ZoneId.systemDefault()
    fun dayKey(ms: Long) = DayRules.dayKey(ms, zone, data.settings.resetHour)
    // The finish dates also allow for the time of day.
    fun day(p: GraphPoint) = formatShortDay(
        when {
            p === graph.finish && finish != null -> finish.day.toString()
            p === graph.usualFinish && usualFinish != null -> usualFinish.day.toString()
            else -> dayKey(p.epochMs)
        },
    )
    PagesGraph(
        graph, usual, ::day,
        description = listOfNotNull(
            "Pages over time",
            graph.read.first().takeIf { graph.read.size > 1 }?.let { "page ${it.page.roundToInt()} on ${formatLongDay(dayKey(it.epochMs))}" },
            "page ${graph.read.last().page.roundToInt()} today",
            graph.finish?.let { "page ${it.page.roundToInt()} around ${day(it)}" },
            graph.usualSoFar?.takeIf { usual == UsualLine.SO_FAR }?.let { "page ${it.last().page.roundToInt()} today at your usual speed" },
            graph.usualFinish?.takeIf { usual == UsualLine.AHEAD }?.let { "page ${it.page.roundToInt()} around ${day(it)} at your usual speed" },
        ).joinToString(),
        onUsualPage = onUsualPage,
    )
}
