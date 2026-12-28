package app.readingclock.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.domain.BookFinish
import app.readingclock.domain.Durations
import app.readingclock.domain.History
import app.readingclock.domain.Languages
import app.readingclock.domain.Milestone
import app.readingclock.domain.Reads
import app.readingclock.domain.Stats
import app.readingclock.domain.TotalPages
import app.readingclock.ui.BackButton
import app.readingclock.ui.BookCover
import app.readingclock.ui.DropMenu
import app.readingclock.ui.Fact
import app.readingclock.ui.Hairline
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.Segmented
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.formatWeekdayName
import app.readingclock.ui.history.BookRow
import app.readingclock.ui.history.DayTile
import app.readingclock.ui.history.BookTimeRow
import app.readingclock.ui.history.HistoryData
import app.readingclock.ui.history.Metric
import app.readingclock.ui.history.MetricRow
import app.readingclock.ui.history.NumberTile
import app.readingclock.ui.history.Pager
import app.readingclock.ui.history.QuietLine
import app.readingclock.ui.history.ReportView
import app.readingclock.ui.history.firstDayOfWeek
import app.readingclock.ui.history.rememberWorkedOut
import app.readingclock.ui.monthYear
import app.readingclock.ui.share.ShareButton
import app.readingclock.ui.share.SharePicture
import app.readingclock.ui.share.ShareSheet
import app.readingclock.ui.sheets.SummarySheet
import app.readingclock.ui.ofDays
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private const val COVERS_ACROSS = 4

/** How many books or authors are listed before "Show all". */
private const val TOP = 5

/** The list of years scrolls beyond this. Half a row shows at the end, as a sign that there is more. */
private val YEARS_HEIGHT = 336.dp

/**
 * Stats: a year on one page, this one so far to begin with, or everything ever read. Sections with
 * nothing to say are left out, so a year with little reading is a short page. Opened from History.
 */
@Composable
internal fun StatsScreen(app: ReadingClockApp, data: HistoryData, onBack: () -> Unit, showMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = tokens
    var allTime by rememberSaveable { mutableStateOf(false) }
    /** Null for this year, also after New Year. */
    var pickedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    /** The year was opened from All time, and goes back there. */
    var fromAllTime by rememberSaveable { mutableStateOf(false) }
    // A month's report, opened from its year, takes the place of the year.
    var openMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var openFinish by remember { mutableStateOf<BookFinish?>(null) }
    var sharing by remember { mutableStateOf<SharePicture?>(null) }

    val today = LocalDate.parse(data.todayKey)
    val year = if (allTime) null else pickedYear?.takeIf { it in data.years } ?: today.year
    val locale = LocalConfiguration.current.locales[0]
    val weekStart = remember(locale) { firstDayOfWeek(locale) }
    val list = key(year) { rememberLazyListState() }
    val monthList = key(openMonth) { rememberLazyListState() }

    BackHandler(onBack = onBack)
    // Later ones come first: a year opened from All time goes back there, and a month to its year.
    BackHandler(enabled = fromAllTime && !allTime) {
        allTime = true
        fromAllTime = false
    }
    openMonth?.let { month ->
        val back = { openMonth = null }
        val worked = rememberWorkedOut(data, month) { data.report(YearMonth.parse(month)) } ?: return
        if (worked.result != null) {
            BackHandler(onBack = back)
            ReportView(worked.result, monthList, onBack = back, modifier = modifier)
            return
        }
    }

    val stats = rememberWorkedOut(data, year to weekStart) { data.stats(year, weekStart) }?.result
    var allBooks by rememberSaveable(year) { mutableStateOf(false) }
    var allAuthors by rememberSaveable(year) { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "title", contentType = "title") {
            Row(Modifier.fillMaxWidth().padding(end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack)
                Text("Stats", style = Type.title, color = t.inkPrimary, modifier = Modifier.weight(1f))
                if (stats?.isEmpty == false) ShareButton({ sharing = SharePicture.of(stats) })
            }
            Segmented(
                listOf(false to "Year", true to "All time"), allTime,
                {
                    allTime = it
                    fromAllTime = false
                },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        // Null only for the frame or two until it is worked out.
        if (stats != null) statsItems(
            stats, data, today, weekStart, allBooks, { allBooks = !allBooks }, allAuthors, { allAuthors = !allAuthors },
            onYear = {
                fromAllTime = allTime
                allTime = false
                pickedYear = it.takeIf { y -> y != today.year }
            },
            onMonth = { openMonth = it.toString() },
            onFinish = { finish ->
                if (data.summaries(finish.book.id).any { it.number == finish.number }) openFinish = finish
                else showMessage("No reading time was recorded for ${finish.book.title}")
            },
        )
    }
    openFinish?.let { finish ->
        val reads = remember(data, finish) { data.summaries(finish.book.id) }
        // [finish] has the book as it stood in that read; the days it can have ended on depend on the later ones too.
        if (reads.isNotEmpty()) SummarySheet(
            app, finish.book, reads, finishDays = { readId -> data.booksById[finish.book.id]?.let { data.finishDays(it, readId) } },
            onGoodreads = null, open = finish.number, onDismiss = { openFinish = null },
        )
    }
    sharing?.let { ShareSheet(it) { sharing = null } }
}

private fun LazyListScope.statsItems(
    s: Stats,
    data: HistoryData,
    today: LocalDate,
    weekStart: DayOfWeek,
    allBooks: Boolean,
    onAllBooks: () -> Unit,
    allAuthors: Boolean,
    onAllAuthors: () -> Unit,
    onYear: (Int) -> Unit,
    onMonth: (YearMonth) -> Unit,
    onFinish: (BookFinish) -> Unit,
) {
    // "Mar 3" within a year; over all time a day needs its year.
    val day: (String) -> String = { if (s.year != null) formatShortDay(it) else formatLongDay(it) }
    item(key = "head", contentType = "head") { Head(s, data.years, data.yearsRead, onYear) }
    if (s.isEmpty) {
        item(key = "empty") { QuietLine(if (s.year == null) "Nothing read yet." else "Nothing read yet this year.") }
        return
    }

    // One bar says nothing the total does not.
    if (s.weeks.count { it.seconds > 0 } >= 2) {
        item(key = "weeks", contentType = "weeks") {
            ChartTitle("By week")
            WeeksChart(s.weeks, s.months, today, onMonth)
        }
    } else if (s.years.isNotEmpty()) {
        item(key = "years", contentType = "years") {
            ChartTitle("By year")
            TotalsChart(
                s.years.map { y ->
                    Total(
                        "${y.year}", "", y.seconds, y.year == today.year, "${y.year}, ${Durations.short(y.seconds)}",
                        if (y.year in data.years) { { onYear(y.year) } } else null,
                    )
                },
            )
        }
    } else if (s.year == null && s.months.count { it.seconds > 0 } >= 2) {
        item(key = "months", contentType = "months") {
            ChartTitle("By month")
            TotalsChart(
                s.months.map { m ->
                    Total(
                        m.month.month.getDisplayName(TextStyle.SHORT, Locale.US),
                        // The year, under January and under the first bar.
                        if (m.month.monthValue == 1 || m == s.months.first()) "${m.month.year}" else "",
                        m.seconds, m.month == YearMonth.from(today), "${m.month.format(monthYear)}, ${Durations.short(m.seconds)}",
                        if (m.seconds > 0) { { onMonth(m.month) } } else null,
                    )
                },
            )
        }
    }
    facts(
        "averages",
        s.averageMonthSeconds?.let { "Average month" to Durations.short(it) },
        s.averageWeekSeconds?.let { "Average week" to Durations.short(it) },
        if (s.sessions > 0) "Sessions" to number(s.sessions) else null,
        if (s.goalsMet > 0) "Goal met" to ofDays(s.goalsMet, s.goalDays) else null,
        s.speed?.let { "Reading speed" to "${number(it.wordsPerMinute)} words a minute" },
    )

    if (s.weekdays.isNotEmpty()) item(key = "weekdays", contentType = "weekdays") { WeekdaysChart(s.weekdays, weekStart) }
    if (s.hours.isNotEmpty()) item(key = "hours", contentType = "hours") { WhenYouRead(s.hours) }

    section("Milestones", s.milestones) { m ->
        when (m) {
            is Milestone.Finished -> BookRow(m.finish.book, listOf(if (m.first) "First book finished" else if (s.soFar || s.year == null) "Latest book finished" else "Last book finished"), titleLines = 2) {
                Caption(day(m.dayKey))
            }
            is Milestone.Hours -> BookRow(null, emptyList(), name = "Hours read", inPlace = { NumberTile(number(m.hours)) }) { Caption(day(m.dayKey)) }
        }
    }

    // With one row it would only repeat the total.
    val unassigned = s.unassignedSeconds > 0
    val bookRows = s.books.size + if (unassigned) 1 else 0
    if (bookRows > 1) {
        section("Most-read books", if (allBooks) s.books else s.books.take(TOP), if (bookRows > TOP) allBooks else null, onAllBooks) {
            BookTimeRow(it.book, it.seconds, it.activeDays, null, titleLines = 2)
        }
        if (unassigned && (allBooks || s.books.size < TOP)) item(key = "unassigned") {
            if (s.books.isNotEmpty()) Divider()
            BookTimeRow(null, s.unassignedSeconds, s.unassignedDays, null)
        }
    }
    section("Most-read authors", if (allAuthors) s.authors else s.authors.take(TOP), if (s.authors.size > TOP) allAuthors else null, onAllAuthors) {
        NameRow(it.name, books(it.books), it.seconds, share = null)
    }

    val lengths = buildList<@Composable () -> Unit> {
        s.longestBook?.let { add { BookRow(it, listOf("Longest book"), titleLines = 2) { Caption("${number(TotalPages.known(it) ?: 0)} pages") } } }
        s.shortestBook?.let { add { BookRow(it, listOf("Shortest book"), titleLines = 2) { Caption("${number(TotalPages.known(it) ?: 0)} pages") } } }
        s.longestSession?.let {
            add {
                BookRow(data.booksById[it.bookId], listOf("Longest session"), day(it.dayKey), titleLines = 2) {
                    Caption(Durations.short(History.sessionSeconds(it, data.now)))
                }
            }
        }
        s.longestDay?.let {
            add {
                BookRow(null, listOf(formatWeekdayName(it.dayKey), if (s.year == null) it.dayKey.take(4) else ""), name = "Longest day", inPlace = { DayTile(it.dayKey) }) {
                    Caption(Durations.short(it.seconds))
                }
            }
        }
    }
    section(if (s.longestBook != null) "Longest and shortest" else "Longest", lengths) { it() }

    section(if (s.readAgain.size == 1) "Book read again" else "Books read again", s.readAgain) {
        BookRow(it.book, listOf(Reads.label(it.number)), titleLines = 2) { Caption(day(it.dayKey)) }
    }

    val languageTime = s.languages.sumOf { it.seconds }.coerceAtLeast(1)
    section("Languages", s.languages) {
        NameRow(it.code?.let(Languages::name) ?: "Not set", books(it.books), it.seconds, it.seconds.toFloat() / languageTime, muted = it.code == null)
    }

    if (s.finishes.isNotEmpty()) {
        item(key = "covers", contentType = "heading") { SectionTitle("${books(s.finishes.size)} finished") }
        s.finishes.chunked(COVERS_ACROSS).forEachIndexed { i, row -> item(key = "covers-$i", contentType = "covers") { CoverRow(row, day, onFinish) } }
    }
}

/** The year in large type with arrows to the others, or "All time" with the list of [yearsRead], and what it came to. */
@Composable
private fun Head(s: Stats, years: List<Int>, yearsRead: List<Int>, onYear: (Int) -> Unit) {
    val t = tokens
    val at = years.indexOf(s.year)
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (s.year == null) {
            AllTime(s.firstKey, yearsRead, onYear, Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text("${s.year}", style = Type.dial, color = t.inkPrimary)
                if (s.soFar) Text("so far", style = Type.caption, color = t.inkSecondary)
            }
        }
        if (s.year != null && years.size > 1) {
            Pager("", "year", canGoBack = at > 0, canGoForward = at < years.lastIndex, onBack = { onYear(years[at - 1]) }, onForward = { onYear(years[at + 1]) })
        }
    }
    val figures = listOfNotNull(
        if (s.finishes.isNotEmpty()) (if (s.finishes.size == 1) "Book finished" else "Books finished") to number(s.finishes.size) else null,
        if (s.seconds > 0) "Time read" to Durations.short(s.seconds) else null,
        if (s.daysRead > 0) (if (s.daysRead == 1) "Day read" else "Days read") to number(s.daysRead) else null,
        if (s.pages > 0) (if (s.pages == 1) "Page read" else "Pages read") to number(s.pages) else null,
    )
    figures.chunked(2).forEach { pair ->
        MetricRow {
            pair.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f).semantics(mergeDescendants = true) {}) }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
    if (figures.isNotEmpty()) Hairline(Modifier.padding(top = 8.dp))
}

/** The headline of All time. With any [years], a tap on it lists them. */
@Composable
private fun AllTime(firstKey: String?, years: List<Int>, onYear: (Int) -> Unit, modifier: Modifier) {
    val t = tokens
    var open by remember { mutableStateOf(false) }
    val choose = if (years.isEmpty()) Modifier else {
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.DropdownList, onClickLabel = "Choose a year") { open = true }
    }
    Box(modifier) {
        Column(choose.heightIn(min = 48.dp).semantics(mergeDescendants = true) { heading() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("All time", style = Type.dial, color = t.inkPrimary, modifier = Modifier.weight(1f, fill = false))
                if (years.isNotEmpty()) {
                    Icon(painterResource(R.drawable.app_ic_chevron_down), null, Modifier.padding(horizontal = 4.dp), tint = t.inkSecondary)
                }
            }
            firstKey?.let { Text("since ${LocalDate.parse(it).format(monthYear)}", style = Type.caption, color = t.inkSecondary) }
        }
        DropMenu(open, { open = false }, years.map { "$it" }, Modifier.heightIn(max = YEARS_HEIGHT)) { onYear(years[it]) }
    }
}

private fun number(n: Int): String = "%,d".format(Locale.US, n)

private fun books(n: Int): String = if (n == 1) "1 book" else "${number(n)} books"

@Composable
private fun Divider() = Hairline(Modifier.padding(horizontal = 20.dp))

@Composable
private fun Caption(text: String) = Text(text, style = Type.captionMedium, color = tokens.inkSecondary)

@Composable
private fun SectionTitle(title: String, action: String? = null, onAction: () -> Unit = {}) =
    SectionHeader(title, action, onAction, Modifier.padding(top = 16.dp).semantics { heading() })

/** A heading over [rows]; nothing at all without any. With [expanded] not null it can be opened and closed. */
private fun <T> LazyListScope.section(
    title: String,
    rows: List<T>,
    expanded: Boolean? = null,
    onExpand: () -> Unit = {},
    row: @Composable (T) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = title, contentType = "heading") { SectionTitle(title, expanded?.let { if (it) "Show fewer" else "Show all" }, onExpand) }
    rows.forEachIndexed { i, r ->
        item(key = "$title-$i", contentType = title) {
            if (i > 0) Divider()
            row(r)
        }
    }
}

private fun LazyListScope.facts(key: String, vararg facts: Pair<String, String>?) {
    val known = facts.filterNotNull()
    if (known.isEmpty()) return
    item(key = key) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
            known.forEachIndexed { i, (label, value) ->
                if (i > 0) Hairline()
                Fact(label, value)
            }
        }
    }
}

/** An author or a language, with its time, and with [share] a bar of how much of the whole that is. */
@Composable
private fun NameRow(name: String, detail: String, seconds: Long, share: Float?, muted: Boolean = false) {
    val t = tokens
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val time: @Composable () -> Unit = { Text(Durations.short(seconds), style = Type.bodyBold, color = if (muted) t.inkSecondary else t.accent) }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(name, style = Type.body, color = if (muted) t.inkSecondary else t.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = Type.caption, color = t.inkSecondary)
                if (stacked) time()
            }
            if (!stacked) time()
        }
        if (share != null) {
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(t.ringTrack)) {
                if (share > 0) {
                    Box(
                        Modifier.fillMaxWidth(share.coerceIn(0.01f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (muted) t.tickMark else t.accent),
                    )
                }
            }
        }
    }
}

/** Up to four covers side by side; a last row with fewer keeps their size. */
@Composable
private fun CoverRow(finishes: List<BookFinish>, day: (String) -> String, onFinish: (BookFinish) -> Unit) {
    // Part of the picture, and read out below, so a title standing in for a cover doesn't grow with the text size.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            finishes.forEach { f ->
                val again = if (f.number > 1) ", ${Reads.label(f.number)}" else ""
                Box(
                    Modifier.weight(1f).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open summary") { onFinish(f) }
                        .semantics { contentDescription = "${f.book.title}, finished ${day(f.dayKey)}$again" },
                ) {
                    BookCover(
                        f.book.title, f.book.spineColor, f.book.coverUrl, Modifier.fillMaxSize().clearAndSetSemantics {},
                        titleStyle = Type.bookTitle.copy(fontSize = Type.caption.fontSize, lineHeight = Type.caption.lineHeight, hyphens = Hyphens.Auto),
                        fill = true,
                    )
                }
            }
            repeat(COVERS_ACROSS - finishes.size) { Box(Modifier.weight(1f)) }
        }
    }
}
