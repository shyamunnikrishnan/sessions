package app.readingclock.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.data.Book
import app.readingclock.domain.BookFinish
import app.readingclock.domain.Durations
import app.readingclock.domain.MonthTotal
import app.readingclock.domain.Report
import app.readingclock.ui.Fact
import app.readingclock.ui.Hairline
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * One month or year of reading, opened from History in its place. Facts with nothing to say are
 * left out, so a quiet month is a short page.
 */
@Composable
internal fun ReportView(
    report: Report,
    currentMonth: YearMonth,
    listState: LazyListState,
    onBack: () -> Unit,
    onMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = tokens
    val period = report.period
    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = "Back" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.app_ic_chevron_left), null, tint = t.inkSecondary)
                }
                Text(
                    if (period.month == null) "${period.year}" else period.months.single().format(monthYear),
                    style = Type.title, color = t.inkPrimary, modifier = Modifier.semantics { heading() },
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics(mergeDescendants = true) {}) {
                Text(Durations.short(report.seconds), style = Type.dial, color = t.inkPrimary, modifier = Modifier.padding(top = 8.dp))
                Text(if (report.soFar) "spent reading so far" else "spent reading", style = Type.caption, color = t.inkSecondary)
            }
        }
        // One bar says nothing the total does not, as in All time.
        if (report.months.count { it.seconds > 0 } >= 2) {
            item(key = "months") {
                // Touch areas are normally widened to 48dp. The columns are narrower and touch each other, so
                // that would only push each month's area over the one before it, for TalkBack too.
                val normal = LocalViewConfiguration.current
                val exact = remember(normal) {
                    object : ViewConfiguration by normal {
                        override val minimumTouchTargetSize = DpSize.Zero
                    }
                }
                CompositionLocalProvider(LocalViewConfiguration provides exact) { YearChart(report.months, currentMonth, onMonth) }
            }
        }
        item(key = "facts") { Facts(report) }
        if (report.finishes.isNotEmpty()) {
            item(key = "finished") {
                SectionHeader(
                    if (report.finishes.size == 1) "1 book finished" else "${report.finishes.size} books finished",
                    modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                )
            }
            report.finishes.forEachIndexed { i, finish ->
                item(key = "finish-$i") {
                    if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                    FinishRow(finish)
                }
            }
        }
        // With one row it would only repeat the total.
        val unassigned = report.unassignedSeconds > 0
        if (report.books.size + (if (unassigned) 1 else 0) > 1) {
            item(key = "books") { SectionHeader("Time per book", modifier = Modifier.padding(top = 16.dp).semantics { heading() }) }
            report.books.forEachIndexed { i, bt ->
                item(key = "book-${bt.book.id}") {
                    if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
                    BookTimeRow(bt.book, bt.seconds, bt.activeDays, null, titleLines = 2)
                }
            }
            if (unassigned) {
                item(key = "unassigned") {
                    Hairline(Modifier.padding(horizontal = 20.dp))
                    BookTimeRow(null, report.unassignedSeconds, report.unassignedDays, null)
                }
            }
        }
    }
}

@Composable
private fun Facts(report: Report) {
    val facts = buildList<@Composable () -> Unit> {
        if (report.goalsMet > 0) add { Fact("Goals met", "${report.goalsMet} of ${report.goalDays}") }
        add { Fact("Days read", "${report.daysRead}") }
        if (report.sessions > 0) add { Fact("Sessions", "${report.sessions}") }
        report.longestDay?.let { add { Fact("Longest day", "${formatShortDay(it.dayKey)} · ${Durations.short(it.seconds)}") } }
        report.mostRead?.let { add { BookFact("Most read", it) } }
        // Named here only when no list below does.
        report.onlyBook?.takeIf { only -> report.finishes.none { it.book.id == only.id } }?.let { add { BookFact("Book", it) } }
    }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
        facts.forEachIndexed { i, fact ->
            if (i > 0) Hairline()
            fact()
        }
    }
}

/** A [Fact] whose value is a title, which may need two lines. */
@Composable
private fun BookFact(label: String, book: Book) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 4.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body, color = tokens.inkSecondary, modifier = Modifier.weight(0.4f))
        Text(
            book.title, style = Type.bookTitle, color = tokens.inkPrimary, textAlign = TextAlign.End,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(0.6f),
        )
    }
}

@Composable
private fun FinishRow(finish: BookFinish) {
    BookRow(finish.book, listOf(finish.book.author), titleLines = 2) {
        Text(formatShortDay(finish.dayKey), style = Type.captionMedium, color = tokens.inkSecondary)
    }
}

/**
 * Twelve bars in the style of the week chart; the longest carries its time, to give the rest a
 * scale. Tapping a month with reading opens its report. Months to come have only their letter.
 */
@Composable
private fun YearChart(months: List<MonthTotal>, currentMonth: YearMonth, onMonth: (YearMonth) -> Unit) {
    val t = tokens
    val best = months.maxBy { it.seconds }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        months.forEach { m ->
            val read = m.seconds > 0
            val isCurrent = m.month == currentMonth
            val isFuture = m.month > currentMonth && !read
            Box(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(
                        Modifier.height(150.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        if (m == best) {
                            Text(
                                barLabel(m.seconds), style = Type.captionMedium, color = t.inkSecondary, maxLines = 1, softWrap = false,
                                modifier = Modifier.wrapContentWidth(unbounded = true),
                            )
                        }
                        val h = if (read) (110.dp * (m.seconds.toFloat() / best.seconds)).coerceAtLeast(9.dp) else 6.dp
                        if (!isFuture) Box(
                            Modifier.padding(top = 4.dp).width(if (read) 18.dp else 6.dp).height(h)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    when {
                                        !read -> t.ringTrack
                                        isCurrent -> t.accent
                                        else -> t.accent.copy(alpha = 0.8f)
                                    },
                                ),
                        )
                    }
                    Text(
                        m.month.month.getDisplayName(TextStyle.NARROW, Locale.US),
                        style = if (isCurrent) Type.captionBold else Type.caption,
                        color = when {
                            isCurrent -> t.inkPrimary
                            isFuture -> t.inkSecondary.copy(alpha = 0.6f)
                            else -> t.inkSecondary
                        },
                        maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                // Over the bar rather than around it: the time on the longest bar can be wider than its column.
                if (!isFuture) Box(
                    Modifier.matchParentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (read) Modifier.clickable(role = Role.Button, onClickLabel = "Open report") { onMonth(m.month) } else Modifier,
                        )
                        .semantics {
                            contentDescription = "${m.month.format(monthYear)}, ${if (read) Durations.short(m.seconds) else "nothing read"}"
                        },
                )
            }
        }
    }
}

/** The way into a report from History: its name, its time when given, and a chevron. */
@Composable
internal fun ReportRow(label: String, seconds: Long?, onClick: () -> Unit) {
    val t = tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = "Open report", onClick = onClick)
            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body, color = t.inkPrimary, modifier = Modifier.weight(1f))
        if (seconds != null) Text(Durations.short(seconds), style = Type.bodyBold, color = t.inkPrimary)
        Icon(painterResource(R.drawable.app_ic_chevron_right), null, tint = t.inkSecondary, modifier = Modifier.padding(start = 4.dp))
    }
}
