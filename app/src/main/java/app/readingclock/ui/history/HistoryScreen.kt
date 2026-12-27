package app.readingclock.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Adjustment
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.Session
import app.readingclock.domain.DayStat
import app.readingclock.domain.Durations
import app.readingclock.domain.History
import app.readingclock.domain.LongHistory
import app.readingclock.ui.ARROW_END
import app.readingclock.ui.ArrowAction
import app.readingclock.ui.BookCover
import app.readingclock.ui.Hairline
import app.readingclock.ui.Segmented
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.sheets.EditAdjustmentSheet
import app.readingclock.ui.sheets.EditSessionSheet
import app.readingclock.ui.sheets.choosableBooks
import app.readingclock.ui.stats.StatsScreen
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.today.AdjustmentRow
import app.readingclock.ui.today.SessionRow
import app.readingclock.ui.weekdayLetter
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Range { WEEK, MONTH }

private enum class Detail { DAILY_LOG, TIME_PER_BOOK }

private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.US)
private val monthLabel = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

/**
 * History: Week (the default) and Month, each with a summary, a chart to pick a day from, and the
 * Daily log / Time per book switcher. Week also has the consistency line, the only place streaks
 * appear. Month opens the month's report. "Detailed stats" opens Stats, with years and all time, which
 * takes the place of History until [onStats] is told otherwise.
 */
@Composable
fun HistoryScreen(app: ReadingClockApp, statsOpen: Boolean, onStats: (Boolean) -> Unit, showMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = tokens
    var range by rememberSaveable { mutableStateOf(Range.WEEK) }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var monthOffset by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableStateOf(Detail.DAILY_LOG) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    // The day tapped in the month calendar: the log then shows that day alone.
    var pickedDay by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Any?>(null) }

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
        StatsScreen(data, onBack = { onStats(false) }, showMessage, modifier)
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

    val week = remember(data, weekOffset) {
        val lastKey = LocalDate.parse(todayKey).minusWeeks(weekOffset.toLong()).toString()
        History.week(lastKey, data.totals, data.goals, data.fallbackGoal)
    }
    val shownMonth = currentMonth.minusMonths(monthOffset.toLong())
    val month = remember(data, shownMonth) {
        LongHistory.month(shownMonth, todayKey, data.totals, data.goals, data.fallbackGoal)
    }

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
                            label = if (weekOffset == 0) "This week" else "${formatShortDay(week.days.first().dayKey)} – ${formatShortDay(week.days.last().dayKey)}",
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
                    (if (c.goalDays == c.windowDays) "${c.metDays} of last ${c.windowDays} days met" else "${c.metDays} of ${c.goalDays} recent goal days met") +
                        if (c.currentStreak == 0) "" else " · ${c.currentStreak}-day streak"
                }
                StatsLink(line) { onStats(true) }
            } else {
                Summary(month.goalsMet, month.goalDays, month.daysRead, month.countedDays, month.totalSeconds, month.averageSeconds, month.bestSeconds)
                StatsLink(null) { onStats(true) }
            }
            Hairline()
        }
        item {
            if (range == Range.WEEK) {
                WeekChart(week.days, todayKey, History.goalLine(week.days, data.currentGoal), expanded) { key ->
                    detail = Detail.DAILY_LOG
                    toggle(key)
                }
            } else {
                MonthCalendar(shownMonth, month.days, todayKey, weekStart, pickedDay) { key ->
                    detail = Detail.DAILY_LOG
                    expanded = null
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
        item {
            Segmented(
                listOf(Detail.DAILY_LOG to "Daily log", Detail.TIME_PER_BOOK to "Time per book"),
                detail, { detail = it },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
        when {
            detail == Detail.TIME_PER_BOOK -> {
                if (data.bookTotals.isEmpty()) item { QuietLine("No books yet.") }
                data.bookTotals.forEachIndexed { i, bt ->
                    item(key = "book-${bt.book.id}") {
                        if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                        BookTimeRow(
                            bt.book, bt.seconds, bt.activeDays,
                            when (bt.book.status) {
                                BookStatus.FINISHED -> "Finished"
                                BookStatus.ARCHIVED -> "Archived"
                                else -> null
                            },
                        )
                    }
                }
            }
            range == Range.WEEK -> dayLog(week.days.reversed(), expanded, data, toggle, edit)
            pickedDay != null -> {
                dayLog(month.days.filter { it.dayKey == pickedDay }, pickedDay, data, { pickedDay = null }, edit)
                item(key = "all-days") {
                    TextAction("Show all days", { pickedDay = null }, Modifier.padding(horizontal = 20.dp).flushStart())
                }
            }
            else -> {
                // Only days with something logged: a month of empty rows helps no one.
                val logged = month.days.filter { it.dayKey in data.totals }.reversed()
                if (logged.isEmpty()) item { QuietLine("Nothing logged this month.") }
                dayLog(logged, expanded, data, toggle, edit)
            }
        }
    }

    EditEntrySheet(app, editing, data) { editing = null }
}

/** Edits or deletes [entry], a session or an adjustment. Nothing for null. [toPages]: opened to fill in the pages of a session. */
@Composable
internal fun EditEntrySheet(app: ReadingClockApp, entry: Any?, data: HistoryData, toPages: Boolean = false, onDismiss: () -> Unit) {
    val reading = data.books.filter { it.status == BookStatus.READING }
    when (entry) {
        is Session -> EditSessionSheet(app, entry, choosableBooks(reading, data.books, entry.bookId), data.books, data.reads, data.sessions, toPages, onDismiss)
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

/** Day rows; the [expanded] one is followed by its editable sessions and adjustments. */
private fun LazyListScope.dayLog(
    days: List<DayStat>,
    expanded: String?,
    data: HistoryData,
    onToggle: (String) -> Unit,
    onEdit: (Any) -> Unit,
) {
    days.forEachIndexed { i, day ->
        item(key = "day-${day.dayKey}") {
            if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
            DayRow(day, highlighted = expanded == day.dayKey) { onToggle(day.dayKey) }
        }
        if (expanded == day.dayKey) {
            val entries = data.entries(day.dayKey)
            if (entries.isEmpty()) {
                item(key = "day-${day.dayKey}-empty") {
                    Text(
                        "Nothing logged this day.", style = Type.caption, color = tokens.inkSecondary,
                        modifier = Modifier.padding(start = 38.dp, top = 8.dp, bottom = 12.dp),
                    )
                }
            }
            entries.forEach { e ->
                item(key = if (e is Session) "hs${e.id}" else "ha${(e as Adjustment).id}") {
                    Box(Modifier.padding(start = 18.dp)) {
                        when (e) {
                            is Session -> SessionRow(e, data.booksById[e.bookId], data.now) { onEdit(e) }
                            is Adjustment -> AdjustmentRow(e, data.booksById[e.bookId]) { onEdit(e) }
                        }
                    }
                }
            }
        }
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
 */
@Composable
internal fun BookRow(book: Book?, details: List<String>, status: String? = null, titleLines: Int = 1, name: String? = null, modifier: Modifier = Modifier, trailing: @Composable () -> Unit) {
    val t = tokens
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val detail = details.filter { it.isNotBlank() }.joinToString(" · ")
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val coverSize = Modifier.width(40.dp)
        if (book == null) {
            Box(coverSize)
        } else {
            BookCover(
                book.title, book.spineColor, book.coverUrl,
                coverSize.height(60.dp).clip(RoundedCornerShape(4.dp)),
                showTitle = false,
            )
        }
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

/** The four figures over Week and Month. With no goal day among them, days read replaces goals met. */
@Composable
private fun Summary(goalsMet: Int, goalDays: Int, daysRead: Int, days: Int, total: Long, average: Long, best: Long) {
    MetricRow {
        if (goalDays > 0) {
            Metric("Goals met", "$goalsMet of $goalDays", Modifier.weight(1f))
        } else {
            Metric("Days read", if (days > 0) "$daysRead of $days" else "0", Modifier.weight(1f))
        }
        Metric("Total read", Durations.short(total), Modifier.weight(1f))
    }
    MetricRow {
        Metric("Daily avg", Durations.short(average), Modifier.weight(1f))
        Metric("Best day", Durations.short(best), Modifier.weight(1f))
    }
}

@Composable
internal fun MetricRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), content = content)
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = Type.heading, color = tokens.inkPrimary)
        Text(label, style = Type.caption, color = tokens.inkSecondary)
    }
}

/**
 * Seven bars, today last, with a dashed line at the goal. Colours follow the widget's mini
 * chart: a dot for 0m, accent at 35% over the track for partial days, 80% for met days, full
 * accent for today. A day without a goal is neither met nor partial, so it sits between the two.
 * [goalSeconds] is 0 when there is no goal to draw a line at.
 */
@Composable
private fun WeekChart(days: List<DayStat>, todayKey: String, goalSeconds: Long, selected: String?, onSelect: (String) -> Unit) {
    val t = tokens
    // Without a goal line the longest day fills the chart, but never less than an hour does.
    val scaleMax = maxOf(if (goalSeconds > 0) goalSeconds * 5 / 4 else 3600L, days.maxOf { it.seconds })
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Box(Modifier.fillMaxWidth().height(140.dp)) {
            Canvas(Modifier.matchParentSize()) {
                val goalY = size.height * (1f - goalSeconds.toFloat() / scaleMax)
                if (goalSeconds > 0) drawLine(
                    t.tickMark.copy(alpha = 0.6f), Offset(0f, goalY), Offset(size.width, goalY),
                    strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
                val col = size.width / 7
                val barW = 18.dp.toPx()
                days.forEachIndexed { i, d ->
                    val cx = col * i + col / 2
                    val isToday = d.dayKey == todayKey
                    if (d.seconds <= 0) {
                        drawCircle(t.ringTrack, 3.dp.toPx(), Offset(cx, size.height - 3.dp.toPx()))
                    } else {
                        val h = (size.height * d.seconds / scaleMax).coerceAtLeast(barW / 2)
                        val color = when {
                            isToday -> t.accent
                            d.met -> t.accent.copy(alpha = 0.8f)
                            !d.hasGoal -> lerp(t.ringTrack, t.accent, 0.6f)
                            else -> lerp(t.ringTrack, t.accent, 0.35f)
                        }
                        drawRoundRect(
                            color, Offset(cx - barW / 2, size.height - h), Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2, barW / 2),
                        )
                    }
                    if (d.dayKey == selected) {
                        drawRoundRect(
                            t.inkSecondary.copy(alpha = 0.12f), Offset(cx - col / 2 + 2.dp.toPx(), 0f), Size(col - 4.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(8.dp.toPx()),
                        )
                    }
                }
            }
            Row(Modifier.matchParentSize()) {
                days.forEach { d ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(role = Role.Button) { onSelect(d.dayKey) }
                            .semantics { contentDescription = describeDay(d) },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            days.forEach { d ->
                val isToday = d.dayKey == todayKey
                Text(
                    weekdayLetter(d.dayKey),
                    style = if (isToday) Type.captionBold else Type.caption,
                    color = if (isToday) t.inkPrimary else t.inkSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayRow(day: DayStat, highlighted: Boolean, onClick: () -> Unit) {
    val t = tokens
    val over = if (day.hasGoal) day.seconds - day.goalSeconds else 0
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (highlighted) t.surfaceElevated else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // At large text sizes the time goes under a date it doesn't fit beside.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDayHeader(day.dayKey), style = Type.body, color = t.inkPrimary, modifier = Modifier.padding(end = 12.dp))
            Row {
                Text(Durations.short(day.seconds), style = Type.bodyBold, color = t.inkPrimary)
                if (over > 0) Text(" +${Durations.short(over)}", style = Type.bodyBold, color = t.accent)
            }
        }
        // Progress against the goal, so a day without one has no bar.
        if (day.hasGoal) Box(
            Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(t.ringTrack),
        ) {
            val f = (day.seconds.toFloat() / day.goalSeconds).coerceIn(0f, 1f)
            if (f > 0f) {
                Box(Modifier.fillMaxWidth(f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (day.met) t.accent else lerp(t.ringTrack, t.accent, 0.6f)))
            }
        }
    }
}
