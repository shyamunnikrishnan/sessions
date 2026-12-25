package app.readingclock.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.readingclock.data.BookStatus
import app.readingclock.domain.AllTime
import app.readingclock.domain.Durations
import app.readingclock.domain.MonthTotal
import app.readingclock.domain.Reports
import app.readingclock.ui.Hairline
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthName = DateTimeFormatter.ofPattern("MMM", Locale.US)
internal val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val fullDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** Lifetime totals, reading by month, a report for each year and time per book, archived books and unassigned time included. */
internal fun LazyListScope.allTimeItems(all: AllTime, currentMonth: YearMonth, onMonth: (YearMonth) -> Unit, onYear: (Int) -> Unit) {
    item(key = "all-summary") {
        MetricRow {
            Metric("Total read", Durations.short(all.totalSeconds), Modifier.weight(1f))
            Metric("Days read", "${all.daysRead}", Modifier.weight(1f))
        }
        MetricRow {
            Metric("Avg per day read", Durations.short(all.averageSeconds), Modifier.weight(1f))
            Metric(
                all.bestDayKey?.let { "Best day · ${LocalDate.parse(it).format(fullDate)}" } ?: "Best day",
                Durations.short(all.bestSeconds), Modifier.weight(1f),
            )
        }
        Hairline(Modifier.padding(top = 8.dp))
    }
    if (all.totalSeconds == 0L) {
        item(key = "all-empty") { QuietLine("Your reading time adds up here.", Modifier.padding(top = 8.dp)) }
        return
    }
    // One bar says nothing the total does not (spec: hidden until there are two months).
    if (all.months.count { it.seconds > 0 } >= 2) {
        item(key = "all-months") { MonthsChart(all.months, currentMonth, onMonth) }
    }
    item(key = "all-years") { SectionHeader("Yearly reports", modifier = Modifier.padding(top = 8.dp)) }
    Reports.years(all.months).forEachIndexed { i, y ->
        item(key = "all-year-${y.year}") {
            if (i > 0) Hairline(Modifier.padding(horizontal = 20.dp))
            ReportRow(if (y.year == currentMonth.year) "${y.year} so far" else "${y.year}", y.seconds) { onYear(y.year) }
        }
    }
    item(key = "all-books") { SectionHeader("Time per book", modifier = Modifier.padding(top = 8.dp)) }
    val rows = all.books.size
    all.books.forEachIndexed { i, bt ->
        item(key = "all-book-${bt.book.id}") {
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
    if (all.unassignedSeconds > 0) {
        item(key = "all-unassigned") {
            if (rows > 0) Hairline(Modifier.padding(horizontal = 20.dp))
            BookTimeRow(null, all.unassignedSeconds, all.unassignedDays, null)
        }
    }
}

/**
 * One bar per month with its time on top, newest at the right. The bars share the width while
 * they fit; a longer history scrolls sideways. Tapping a bar opens that month.
 */
@Composable
private fun MonthsChart(months: List<MonthTotal>, currentMonth: YearMonth, onMonth: (YearMonth) -> Unit) {
    val t = tokens
    val max = months.maxOf { it.seconds }.coerceAtLeast(1)
    // Wide enough for "Sep" and "124h" at the user's text size.
    val minColumn = with(LocalDensity.current) { Type.caption.fontSize.toDp() * 2.9f }.coerceAtLeast(44.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        val column = maxOf(minColumn, (maxWidth - 40.dp) / months.size)
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            reverseLayout = true, // starts at the newest month
        ) {
            items(months.asReversed(), key = { it.month.toString() }) { m ->
                val isCurrent = m.month == currentMonth
                Column(
                    Modifier.width(column)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onMonth(m.month) }
                        .semantics { contentDescription = "${m.month.format(monthYear)}, ${Durations.short(m.seconds)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Column(
                        Modifier.clearAndSetSemantics {},
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            Modifier.height(150.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            if (m.seconds > 0) {
                                Text(barLabel(m.seconds), style = Type.captionMedium, color = t.inkSecondary, maxLines = 1, softWrap = false)
                            }
                            val h = if (m.seconds > 0) (110.dp * (m.seconds.toFloat() / max)).coerceAtLeast(6.dp) else 6.dp
                            Box(
                                Modifier.padding(top = 4.dp).width(if (m.seconds > 0) 18.dp else 6.dp).height(h)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        when {
                                            m.seconds <= 0 -> t.ringTrack
                                            isCurrent -> t.accent
                                            else -> t.accent.copy(alpha = 0.8f)
                                        },
                                    ),
                            )
                        }
                        Text(
                            m.month.format(monthName),
                            style = if (isCurrent) Type.captionBold else Type.caption,
                            color = if (isCurrent) t.inkPrimary else t.inkSecondary,
                            maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 6.dp),
                        )
                        // The year, under January and under the first bar.
                        Text(
                            if (m.month.monthValue == 1 || m.month == months.first().month) "${m.month.year}" else "",
                            style = Type.caption, color = t.inkSecondary, maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** "45m" under an hour, then whole hours: "12h". */
internal fun barLabel(seconds: Long): String =
    if (seconds < 3600) Durations.short(seconds) else "${(seconds + 1800) / 3600}h"
