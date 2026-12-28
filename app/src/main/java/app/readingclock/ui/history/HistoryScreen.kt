package app.readingclock.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import app.readingclock.domain.DayLines
import app.readingclock.domain.DayStat
import app.readingclock.domain.Durations
import app.readingclock.domain.History
import app.readingclock.domain.LongHistory
import app.readingclock.domain.TimePart
import app.readingclock.ui.ARROW_END
import app.readingclock.ui.ArrowAction
import app.readingclock.ui.BookCover
import app.readingclock.ui.BookMark
import app.readingclock.ui.Hairline
import app.readingclock.ui.Segmented
import app.readingclock.ui.TextAction
import app.readingclock.ui.bookColour
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.formatMonthShort
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.formatWeekday
import app.readingclock.ui.ofDays
import app.readingclock.ui.sheets.EditAdjustmentSheet
import app.readingclock.ui.sheets.EditSessionSheet
import app.readingclock.ui.sheets.LogSessionSheet
import app.readingclock.ui.sheets.choosableBooks
import app.readingclock.ui.stats.StatsScreen
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.today.AdjustmentRow
import app.readingclock.ui.today.SessionRow
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Range { WEEK, MONTH }

private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.US)
private val monthLabel = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

/**
 * History: Week (the default) and Month, each with a summary, its days, and under them the books read in
 * them. A week has a line for each day, a month a calendar; a tap on a day shows its sessions. Week also has the consistency line, the only place streaks
 * appear. Month opens the month's report. "Detailed stats" opens Stats, with years and all time, which
 * takes the place of History until [onStats] is told otherwise.
 */
@Composable
fun HistoryScreen(app: ReadingClockApp, statsOpen: Boolean, onStats: (Boolean) -> Unit, showMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = tokens
    var range by rememberSaveable { mutableStateOf(Range.WEEK) }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    // The day tapped in the month calendar: its sessions then take the place of the month's books.
    var pickedDay by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Any?>(null) }
    /** The day a session is being logged for. */
    var logging by remember { mutableStateOf<String?>(null) }

    // An open report takes the place of History.
    var openMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val historyList = rememberLazyListState()
    val monthList = key(openMonth) { rememberLazyListState() }

    val data = rememberHistoryData(app) ?: return
    val todayKey = data.todayKey
    val currentMonth = LongHistory.monthOf(todayKey)
    val locale = LocalConfiguration.current.locales[0]
    val weekStart = remember(locale) { firstDayOfWeek(locale) }

    if (statsOpen) {
        StatsScreen(app, data, onBack = { onStats(false) }, showMessage, modifier)
        return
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

    fun showMonth(offset: Int) {
        monthOffset = offset
        pickedDay = null
        expanded = null
    }
    val toggle: (String) -> Unit = { expanded = if (expanded == it) null else it }
    val edit: (Any) -> Unit = { editing = it }
    val log: (String) -> Unit = { logging = it }

    val week = remember(data, weekOffset) {
        val lastKey = LocalDate.parse(todayKey).minusWeeks(weekOffset.toLong()).toString()
        History.week(lastKey, data.totals, data.goals, data.fallbackGoal)
    }
    val shownMonth = currentMonth.minusMonths(monthOffset.toLong())
    val month = remember(data, shownMonth) {
        LongHistory.month(shownMonth, todayKey, data.totals, data.goals, data.fallbackGoal)
    }
    val shownDays = if (range == Range.WEEK) week.days else month.days
    val parts = remember(data, shownDays) { shownDays.associate { it.dayKey to data.parts(it.dayKey) } }
    val books = remember(parts) { DayLines.books(parts.values.toList()) }

    LazyColumn(modifier.fillMaxSize(), state = historyList, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            // At large text sizes the pager drops to a second line.
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.heightIn(min = 56.dp), contentAlignment = Alignment.CenterStart) {
                    Text("History", style = Type.title, color = t.inkPrimary)
                }
                Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (range) {
                        Range.WEEK -> Pager(
                            label = if (weekOffset == 0) "Last 7 days" else "${formatShortDay(week.days.first().dayKey)} – ${formatShortDay(week.days.last().dayKey)}",
                            unit = "week",
                            canGoBack = true,
                            canGoForward = weekOffset > 0,
                            onBack = { weekOffset++ },
                            onForward = { weekOffset-- },
                        )
                        Range.MONTH -> Pager(
                            label = shownMonth.format(monthLabel),
                            unit = "month",
                            canGoBack = monthOffset < LongHistory.monthsBack(todayKey, data.totals),
                            canGoForward = monthOffset > 0,
                            onBack = { showMonth(monthOffset + 1) },
                            onForward = { showMonth(monthOffset - 1) },
                        )
                    }
                }
            }
            Segmented(
                listOf(Range.WEEK to "Week", Range.MONTH to "Month"),
                range,
                {
                    range = it
                    pickedDay = null
                    expanded = null
                },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item {
            if (range == Range.WEEK) {
                Summary(week.goalsMet, week.goalDays, week.daysRead, 7, week.totalSeconds, week.averageSeconds, week.bestSeconds)
                val c = data.consistency
                // With goals switched off there are no goal days, so no line.
                val line = if (c.goalDays == 0) null else {
                    (if (c.goalDays == c.windowDays) "${c.metDays} of ${c.windowDays} days met" else "${c.metDays} of ${c.goalDays} goal days met") +
                        if (c.currentStreak == 0) "" else " · ${c.currentStreak}-day streak"
                }
                StatsLink(line) { onStats(true) }
            } else {
                Summary(month.goalsMet, month.goalDays, month.daysRead, month.countedDays, month.totalSeconds, month.averageSeconds, month.bestSeconds)
                StatsLink(null) { onStats(true) }
            }
            Hairline()
        }
        val day = pickedDay?.takeIf { range == Range.MONTH }?.let { key -> month.days.firstOrNull { it.dayKey == key } }
        if (range == Range.WEEK) {
            item { Spacer(Modifier.height(8.dp)) }
            val scale = DayLines.scale(week.days)
            week.days.reversed().forEach { d ->
                item(key = "day-${d.dayKey}") { DayLine(d, parts[d.dayKey].orEmpty(), scale, d.dayKey == todayKey, expanded == d.dayKey) { toggle(d.dayKey) } }
                if (expanded == d.dayKey) entries(d.dayKey, data, edit, log)
            }
            item { Spacer(Modifier.height(8.dp)) }
        } else {
            item {
                MonthCalendar(shownMonth, month.days, todayKey, weekStart, pickedDay) { key ->
                    pickedDay = if (pickedDay == key) null else key
                }
                if (month.totalSeconds > 0) {
                    Hairline(Modifier.padding(horizontal = 20.dp))
                    ReportRow("${shownMonth.format(monthName)} report") {
                        openMonth = shownMonth.toString()
                    }
                }
            }
        }
        if (day != null) {
            item(key = "picked-${day.dayKey}") {
                Hairline()
                FlowRow(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDayHeader(day.dayKey), style = Type.heading, color = t.inkPrimary, modifier = Modifier.padding(end = 12.dp))
                    Text(Durations.short(day.seconds), style = Type.heading, color = t.inkPrimary)
                }
            }
            entries(day.dayKey, data, edit, log)
            item(key = "whole-month") {
                TextAction("Show the whole month", { pickedDay = null }, Modifier.padding(horizontal = 20.dp).flushStart())
            }
        } else if (books.isNotEmpty()) {
            item(key = "books-line") { Hairline() }
            books.forEachIndexed { i, b ->
                item(key = "book-${b.book?.id}") {
                    if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                    PeriodBookRow(b)
                }
            }
        } else if (range == Range.MONTH) item { QuietLine("Nothing read this month.") }
    }

    EditEntrySheet(app, editing, data) { editing = null }
    logging?.let { day ->
        // More of what was read that day is the likeliest, else the book on the clock.
        val likely = data.sessionsByDay[day].orEmpty().map { it.bookId }.reversed() + data.settings.activeBookId
        LogSessionSheet(app, day, data.settings.resetHour, data.books, data.reads, data.sessions, likely) { logging = null }
    }
}

/** Edits or deletes [entry], a session or an adjustment. Nothing for null. [toPages]: opened to fill in the pages of a session. */
@Composable
internal fun EditEntrySheet(app: ReadingClockApp, entry: Any?, data: HistoryData, toPages: Boolean = false, onDismiss: () -> Unit) {
    val reading = data.books.filter { it.status == BookStatus.READING }
    when (entry) {
        is Session -> EditSessionSheet(app, entry, choosableBooks(reading, data.books, entry.bookId), data.books, data.reads, data.sessions, data.settings.resetHour, toPages, onDismiss)
        is Adjustment -> EditAdjustmentSheet(app, entry, choosableBooks(reading, data.books, entry.bookId), data.reads, data.settings.stepSeconds, onDismiss)
        else -> {}
    }
}

/** "Tue, Dec 15, 1h 05m, goal met", for screen readers. Says nothing of a goal on a day without one. */
internal fun describeDay(day: DayStat): String =
    "${formatDayHeader(day.dayKey)}, ${Durations.short(day.seconds)}" + when {
        day.met -> ", goal met"
        day.hasGoal -> ", goal ${Durations.short(day.goalSeconds)}"
        else -> ""
    }

/** The sessions and adjustments of one day, to edit, and after them the way to add one. */
private fun LazyListScope.entries(dayKey: String, data: HistoryData, onEdit: (Any) -> Unit, onLog: (String) -> Unit) {
    val entries = data.entries(dayKey)
    if (entries.isEmpty()) item(key = "day-$dayKey-empty") { QuietLine("Nothing logged this day.") }
    entries.forEach { e ->
        item(key = if (e is Session) "hs${e.id}" else "ha${(e as Adjustment).id}") {
            when (e) {
                is Session -> SessionRow(e, data.booksById[e.bookId], data.now) { onEdit(e) }
                is Adjustment -> AdjustmentRow(e, data.booksById[e.bookId]) { onEdit(e) }
            }
        }
    }
    item(key = "log-$dayKey") { TextAction("+ Log session", { onLog(dayKey) }, Modifier.padding(horizontal = 20.dp).flushStart()) }
}

/** What a book got in the week or month shown, with the colour it has in the lines. */
@Composable
private fun PeriodBookRow(part: TimePart) {
    val book = part.book
    BookRow(book, listOf(book?.author.orEmpty()), titleLines = 2, mark = true) {
        Text(Durations.short(part.seconds), style = Type.bodyBold, color = tokens.inkPrimary)
    }
}

/** "Detailed stats" at the end of the row under the four figures, after [line] if there is one. */
@Composable
private fun StatsLink(line: String?, onClick: () -> Unit) {
    val t = tokens
    if (line != null && LocalDensity.current.fontScale >= 1.3f) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Text(line, style = Type.caption, color = t.inkSecondary, modifier = Modifier.padding(top = 8.dp))
        ArrowAction("Detailed stats", onClick, Modifier.flushStart())
    } else Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = ARROW_END), verticalAlignment = Alignment.CenterVertically) {
        Text(line.orEmpty(), style = Type.caption, color = t.inkSecondary, modifier = Modifier.weight(1f))
        ArrowAction("Detailed stats", onClick)
    }
}

@Composable
internal fun QuietLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = Type.body, color = tokens.inkSecondary,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

/** One Time per book row; a null [book] is time not assigned to any. */
@Composable
internal fun BookTimeRow(book: Book?, seconds: Long, activeDays: Int, status: String?, titleLines: Int = 1) {
    val t = tokens
    val days = if (activeDays == 1) "1 day" else "$activeDays days"
    BookRow(book, listOf(book?.author.orEmpty(), days), status, titleLines) {
        Text(Durations.short(seconds), style = Type.bodyBold, color = t.accent)
    }
}

/**
 * A cover, title and [details], with [trailing] on the right, or below them at large text sizes.
 * Without a [book] it says [name], or "Unassigned", in line with the titles of the rows around it.
 * [mark] shows the colour that stands for the book, and [inPlace] stands where its cover would be.
 */
@Composable
internal fun BookRow(book: Book?, details: List<String>, status: String? = null, titleLines: Int = 1, name: String? = null, mark: Boolean = false, inPlace: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, trailing: @Composable () -> Unit) {
    val t = tokens
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val detail = details.filter { it.isNotBlank() }.joinToString(" · ")
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val coverSize = Modifier.width(40.dp)
        if (book == null) {
            Box(coverSize) { inPlace?.invoke() }
        } else {
            BookCover(
                book.title, book.spineColor, book.coverUrl,
                coverSize.height(60.dp).clip(RoundedCornerShape(4.dp)),
                showTitle = false,
            )
        }
        if (mark) BookMark(book, Modifier.padding(start = 12.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (book == null) {
                Text(name ?: "Unassigned", style = Type.body, color = if (name == null) t.inkSecondary else t.inkPrimary)
            } else {
                Text(book.title, style = Type.bookTitle, color = t.inkPrimary, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
            }
            if (detail.isNotEmpty()) Text(detail, style = Type.caption, color = t.inkSecondary, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (status != null) Text(status, style = Type.caption, color = t.inkSecondary)
            if (stacked) trailing()
        }
        if (!stacked) trailing()
    }
}

/** A day the size of a cover, like a page of a calendar: "Dec" over "23". */
@Composable
internal fun DayTile(dayKey: String) = Tile(Modifier.clearAndSetSemantics { contentDescription = formatLongDay(dayKey) }) {
    Text(formatMonthShort(dayKey), style = Type.caption, color = tokens.inkSecondary, maxLines = 1, softWrap = false)
    Text(LocalDate.parse(dayKey).dayOfMonth.toString(), style = Type.heading, color = tokens.inkPrimary, maxLines = 1, softWrap = false)
}

/** A [number] the size of a cover. A long one gets smaller to fit. */
@Composable
internal fun NumberTile(number: String) = Tile {
    Text(
        number, style = Type.heading, color = tokens.inkPrimary, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 3.dp),
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = Type.heading.fontSize),
    )
}

@Composable
private fun Tile(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    // Larger than this, the month no longer fits in the width of a cover.
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Column(
            modifier.size(width = 40.dp, height = 60.dp).background(tokens.surfaceElevated, RoundedCornerShape(4.dp)),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
internal fun Pager(
    label: String,
    unit: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
) {
    val t = tokens
    @Composable
    fun Arrow(icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
        Box(
            Modifier.size(48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, tint = if (enabled) t.inkSecondary else t.inkSecondary.copy(alpha = 0.3f))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Arrow(R.drawable.app_ic_chevron_left, "Previous $unit", canGoBack, onBack)
        Text(label, style = Type.caption, color = t.inkSecondary)
        Arrow(R.drawable.app_ic_chevron_right, "Next $unit", canGoForward, onForward)
    }
}

/** The four figures over Week and Month. With no goal day among them, days read takes the place of the goal. */
@Composable
private fun Summary(goalsMet: Int, goalDays: Int, daysRead: Int, days: Int, total: Long, average: Long, best: Long) {
    MetricRow {
        if (goalDays > 0) {
            Metric("Goal met", ofDays(goalsMet, goalDays), Modifier.weight(1f))
        } else {
            Metric("Days read", if (days > 0) "$daysRead of $days" else "0", Modifier.weight(1f))
        }
        Metric("Time read", Durations.short(total), Modifier.weight(1f))
    }
    MetricRow {
        Metric("Average day", Durations.short(average), Modifier.weight(1f))
        Metric("Longest day", Durations.short(best), Modifier.weight(1f))
    }
}

@Composable
internal fun MetricRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), content = content)
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    // One thing to a screen reader: a figure says nothing without its label.
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = Type.heading, color = tokens.inkPrimary)
        Text(label, style = Type.caption, color = tokens.inkSecondary)
    }
}

/**
 * One day of the week: a line as long as its time, where the whole width is [scale] seconds, divided among
 * its books in their colours. The goal is a dashed line across; the rows leave no gap, so it runs through
 * all days that had the same one. At large text sizes the line goes under the day and its time.
 */
@Composable
private fun DayLine(day: DayStat, parts: List<TimePart>, scale: Long, isToday: Boolean, open: Boolean, onClick: () -> Unit) {
    val t = tokens
    val fontScale = LocalDensity.current.fontScale
    val stacked = fontScale >= 1.3f
    val colours = parts.map { bookColour(it.book) }
    val description = describeDay(day) + parts.joinToString("") { ", ${it.book?.title ?: "without a book"} ${Durations.short(it.seconds)}" }
    val label: @Composable (Modifier) -> Unit = {
        Text(formatWeekday(day.dayKey), style = if (isToday) Type.captionBold else Type.caption, color = if (isToday) t.inkPrimary else t.inkSecondary, maxLines = 1, softWrap = false, modifier = it.clearAndSetSemantics {})
    }
    val time: @Composable (Modifier) -> Unit = {
        Text(if (day.seconds > 0) Durations.short(day.seconds) else "–", style = Type.captionBold, color = if (day.seconds > 0) t.inkPrimary else t.inkSecondary, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = it.clearAndSetSemantics {})
    }
    val line: @Composable (Modifier) -> Unit = {
        Canvas(it) {
            val y = size.height / 2
            if (day.seconds > 0) {
                val thick = LINE.toPx()
                val length = (size.width * day.seconds / scale).coerceIn(thick, size.width)
                val whole = Path().apply { addRoundRect(RoundRect(Rect(0f, y - thick / 2, length, y + thick / 2), CornerRadius(thick / 2))) }
                clipPath(whole) {
                    val all = parts.sumOf { p -> p.seconds }.coerceAtLeast(1)
                    var before = 0L
                    parts.forEachIndexed { i, p ->
                        val left = length * before / all
                        before += p.seconds
                        // To the end each time, and the next one over it: no hairline shows between two.
                        drawRect(colours[i], Offset(left, y - thick / 2), Size(length - left, thick))
                    }
                }
            }
            if (day.hasGoal) {
                val x = size.width * day.goalSeconds / scale
                val dash = 4.dp.toPx()
                drawLine(t.tickMark, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), dash / 2))
            }
        }
    }
    val row = Modifier
        .fillMaxWidth()
        .background(if (open) t.surfaceElevated else Color.Transparent)
        .clickable(role = Role.Button, onClickLabel = if (open) "Hide sessions" else "Show sessions", onClick = onClick)
        .semantics { contentDescription = description }
        .padding(horizontal = 20.dp)
    if (stacked) Column(row.padding(vertical = 8.dp)) {
        Row {
            label(Modifier.weight(1f))
            time(Modifier)
        }
        line(Modifier.fillMaxWidth().height(24.dp))
    } else Row(row.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        label(Modifier.width((58 * fontScale).dp))
        line(Modifier.weight(1f).fillMaxHeight())
        time(Modifier.width((68 * fontScale).dp))
    }
}

private val LINE = 10.dp
