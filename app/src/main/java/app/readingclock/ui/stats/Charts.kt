package app.readingclock.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.readingclock.domain.Durations
import app.readingclock.domain.MonthTotal
import app.readingclock.domain.WeekTotal
import app.readingclock.ui.SectionHeader
import app.readingclock.ui.formatHourShort
import app.readingclock.ui.hours24
import app.readingclock.ui.monthYear
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** How tall the longest bar is. */
private val BAR_HEIGHT = 110.dp

/** Between a bar and the text over or under it. */
private val GAP = 6.dp

/** "45m" under an hour, then whole hours: "12h". */
private fun barLabel(seconds: Long): String =
    if (seconds < 3600) Durations.short(seconds) else "${(seconds + 1800) / 3600}h"

@Composable
internal fun ChartTitle(title: String, caption: String? = null) {
    if (caption == null) {
        SectionHeader(title, modifier = Modifier.padding(top = 16.dp).semantics { heading() })
    } else Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp)) {
        Text(title, style = Type.heading, color = tokens.inkPrimary, modifier = Modifier.semantics { heading() })
        Text(caption, style = Type.caption, color = tokens.inkSecondary)
    }
}

/** Text centred on [x], but kept inside the chart. */
private fun DrawScope.label(text: TextLayoutResult, x: Float, y: Float, color: androidx.compose.ui.graphics.Color) =
    drawText(text, color, Offset((x - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f)), y))

/** One bar of [TotalsChart]. [below] is the second line under it. [onClick] is null when there is nothing to open. */
internal class Total(val label: String, val below: String, val seconds: Long, val current: Boolean, val description: String, val onClick: (() -> Unit)?)

/**
 * One bar per month or year with its time on top, newest at the right. The bars share the width
 * while they fit; a longer history scrolls sideways.
 */
@Composable
internal fun TotalsChart(totals: List<Total>) {
    val t = tokens
    val max = totals.maxOf { it.seconds }.coerceAtLeast(1)
    // Wide enough for "2026" and "1240h" at the user's text size.
    val minColumn = with(LocalDensity.current) { Type.caption.fontSize.toDp() * 3.2f }.coerceAtLeast(48.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
        val column = maxOf(minColumn, (maxWidth - 40.dp) / totals.size)
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp),
            reverseLayout = true, // starts at the newest
        ) {
            items(totals.asReversed(), key = { it.description.substringBefore(',') }) { m ->
                val read = m.seconds > 0
                Column(
                    Modifier.width(column)
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (m.onClick != null) Modifier.clickable(role = Role.Button, onClick = m.onClick) else Modifier)
                        .semantics { contentDescription = m.description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(
                            // The label over the longest bar grows with the text size.
                            Modifier.height(BAR_HEIGHT + GAP + with(LocalDensity.current) { Type.captionMedium.lineHeight.toDp() }),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            if (read) Text(barLabel(m.seconds), style = Type.captionMedium, color = t.inkSecondary, maxLines = 1, softWrap = false)
                            val h = if (read) (BAR_HEIGHT * (m.seconds.toFloat() / max)).coerceAtLeast(9.dp) else 6.dp
                            Box(
                                Modifier.padding(top = 4.dp).width(if (read) 18.dp else 6.dp).height(h)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        when {
                                            !read -> t.ringTrack
                                            m.current -> t.accent
                                            else -> t.accent.copy(alpha = 0.8f)
                                        },
                                    ),
                            )
                        }
                        Text(
                            m.label,
                            style = if (m.current) Type.captionBold else Type.caption,
                            color = if (m.current) t.inkPrimary else t.inkSecondary,
                            maxLines = 1, softWrap = false, modifier = Modifier.padding(top = GAP),
                        )
                        if (totals.any { it.below.isNotEmpty() }) {
                            Text(m.below, style = Type.caption, color = t.inkSecondary, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/** How the months are written under the weeks. [size] is null for the usual caption size. */
private class MonthNames(val style: TextStyle, val size: TextUnit?)

/** "Jan" where every month's name fits in [column] with room between them, a little smaller if need be; else "J". */
@Composable
private fun monthNames(months: List<MonthTotal>, column: Dp): MonthNames {
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { (column - 3.dp).toPx() }
    fun fits(size: TextUnit?) = months.all {
        val style = if (size == null) Type.captionBold else Type.captionBold.copy(fontSize = size)
        measurer.measure(it.month.month.getDisplayName(TextStyle.SHORT, Locale.US), style, maxLines = 1).size.width <= room
    }
    return listOf(null, 12.sp, 11.sp).firstOrNull(::fits).let { size ->
        if (size == null && !fits(null)) MonthNames(TextStyle.NARROW, null) else MonthNames(TextStyle.SHORT, size)
    }
}

/**
 * A bar for each week of a year, over the names of its months; the longest carries its time, to
 * give the rest a scale. Each month is a button that opens its report, and what a screen reader
 * hears. Weeks to come have no bar.
 */
@Composable
internal fun WeeksChart(weeks: List<WeekTotal>, months: List<MonthTotal>, today: LocalDate, onMonth: (YearMonth) -> Unit) {
    val t = tokens
    val best = weeks.maxBy { it.seconds }
    val measurer = rememberTextMeasurer()
    val peak = measurer.measure(barLabel(best.seconds), Type.captionMedium, maxLines = 1)
    val peakHeight = with(LocalDensity.current) { peak.size.height.toDp() }
    // Touch areas are normally widened to 48dp. The months are narrower and touch each other, so that
    // would only push each one's area over the one before it, for a screen reader too.
    val normal = LocalViewConfiguration.current
    val exact = remember(normal) {
        object : ViewConfiguration by normal {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Column(Modifier.clearAndSetSemantics {}) {
            Canvas(Modifier.fillMaxWidth().height(BAR_HEIGHT + GAP + peakHeight)) {
                // Evenly spaced, also the short first and last weeks: at most half a week from their day.
                val slot = size.width / weeks.size
                val bar = minOf(18.dp.toPx(), slot - 2.dp.toPx())
                weeks.forEachIndexed { i, w ->
                    if (w.first > today && w.seconds <= 0) return@forEachIndexed
                    val x = slot * (i + 0.5f)
                    if (w.seconds <= 0) {
                        drawCircle(t.ringTrack, 1.5.dp.toPx(), Offset(x, size.height - 1.5.dp.toPx()))
                    } else {
                        val h = (BAR_HEIGHT.toPx() * w.seconds / best.seconds).coerceAtLeast(bar)
                        val color = if (today in w.first..w.last) t.accent else t.accent.copy(alpha = 0.8f)
                        drawRoundRect(color, Offset(x - bar / 2, size.height - h), Size(bar, h), CornerRadius(bar / 2))
                        if (w == best) label(peak, x, 0f, t.inkSecondary)
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(top = GAP)) {
                val names = monthNames(months, maxWidth / 12)
                Row(Modifier.fillMaxWidth()) {
                    months.forEach { m ->
                        val current = m.month == YearMonth.from(today)
                        Text(
                            m.month.month.getDisplayName(names.style, Locale.US),
                            style = (if (current) Type.captionBold else Type.caption).let { if (names.size == null) it else it.copy(fontSize = names.size) },
                            color = when {
                                current -> t.inkPrimary
                                m.month > YearMonth.from(today) -> t.inkSecondary.copy(alpha = 0.6f)
                                else -> t.inkSecondary
                            },
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 1, softWrap = false, modifier = Modifier.weight(m.month.lengthOfMonth().toFloat()),
                        )
                    }
                }
            }
        }
        CompositionLocalProvider(LocalViewConfiguration provides exact) {
            Row(Modifier.matchParentSize()) {
                months.forEach { m ->
                    val read = m.seconds > 0
                    Box(
                        Modifier.weight(m.month.lengthOfMonth().toFloat()).fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .then(if (read) Modifier.clickable(role = Role.Button, onClickLabel = "Open report") { onMonth(m.month) } else Modifier)
                            .then(
                                if (m.month > YearMonth.from(today) && !read) Modifier else Modifier.semantics {
                                    contentDescription = "${m.month.format(monthYear)}, ${if (read) Durations.short(m.seconds) else "nothing read"}"
                                },
                            ),
                    )
                }
            }
        }
    }
}

/**
 * Bars that always fit the width. [valued] says which carry their time; tapping a bar shows that one's
 * instead. [axis] is the text under a bar, or null; [axisFromEdge] starts it at the bar's left edge.
 */
@Composable
private fun FixedBars(values: List<Long>, valued: (Int) -> Boolean, axis: (Int) -> String?, axisFromEdge: Boolean, description: String) {
    val t = tokens
    val best = values.indices.maxBy { values[it] }
    var picked by remember { mutableStateOf<Int?>(null) }
    // Room for all its texts, so that drawing doesn't lay them out again.
    val measurer = rememberTextMeasurer(cacheSize = 32)
    fun measure(text: String) = measurer.measure(text, Type.captionMedium, maxLines = 1)
    val line = measure("0h").size.height
    val height = with(LocalDensity.current) { BAR_HEIGHT + GAP * 2 + (line * 2).toDp() }
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(height)
            .clearAndSetSemantics { contentDescription = description }
            .pointerInput(values.size) {
                detectTapGestures { at ->
                    val i = (at.x * values.size / size.width).toInt().coerceIn(values.indices)
                    picked = if (picked == i) null else i
                }
            },
    ) {
        val slot = size.width / values.size
        val bar = minOf(18.dp.toPx(), slot * 0.66f)
        val base = size.height - line - GAP.toPx()
        // At large text sizes the times no longer fit side by side; then only the longest has one.
        val crowded = values.indices.count(valued) > 1 && values.indices.any { valued(it) && measure(barLabel(values[it])).size.width > slot - 4.dp.toPx() }
        values.forEachIndexed { i, seconds ->
            val x = slot * i + slot / 2
            val h = if (seconds <= 0) 0f else (BAR_HEIGHT.toPx() * seconds / values[best]).coerceAtLeast(bar / 2)
            if (seconds <= 0) {
                drawCircle(t.ringTrack, minOf(3.dp.toPx(), bar / 4), Offset(x, base - 3.dp.toPx()))
            } else {
                val full = picked?.let { it == i } ?: (i == best)
                drawRoundRect(t.accent.copy(alpha = if (full) 1f else 0.8f), Offset(x - bar / 2, base - h), Size(bar, h), CornerRadius(minOf(bar, h) / 2))
            }
            if (picked?.let { it == i } ?: if (crowded) i == best else valued(i)) label(measure(if (seconds > 0) barLabel(seconds) else "0m"), x, base - h - GAP.toPx() - line, t.inkSecondary)
            axis(i)?.let {
                val text = measurer.measure(it, Type.caption, maxLines = 1)
                if (axisFromEdge) drawText(text, t.inkSecondary, Offset(x - bar / 2, base + GAP.toPx())) else label(text, x, base + GAP.toPx(), t.inkSecondary)
            }
        }
    }
}

/** Time read by hour of the day, drawn from [start] so that a late evening stays in one piece. */
@Composable
internal fun WhenYouRead(hours: List<Long>, start: Int = 4) {
    val best = hours.indices.maxBy { hours[it] }
    val h24 = hours24
    ChartTitle("When you read", "Most between ${formatHourShort(best, h24)} and ${formatHourShort((best + 1) % 24, h24)}")
    val order = (0 until 24).map { (it + start) % 24 }
    FixedBars(
        order.map { hours[it] },
        valued = { order[it] == best },
        axis = { i -> if (i % 6 == 0) formatHourShort(order[i], h24) else null },
        axisFromEdge = true,
        description = order.filter { hours[it] > 0 }.joinToString { "${formatHourShort(it, h24)}: ${Durations.short(hours[it])}" },
    )
}

/** Time read by day of the week, [days] being Monday to Sunday. */
@Composable
internal fun WeekdaysChart(days: List<Long>, weekStart: DayOfWeek) {
    fun name(day: DayOfWeek) = day.getDisplayName(TextStyle.FULL, Locale.US)
    val order = (0L..6L).map { weekStart.plus(it) }
    ChartTitle("By day of the week")
    FixedBars(
        order.map { days[it.value - 1] },
        valued = { days[order[it].value - 1] > 0 },
        axis = { order[it].getDisplayName(TextStyle.NARROW, Locale.US) },
        axisFromEdge = false,
        description = order.joinToString { "${name(it)}: ${Durations.short(days[it.value - 1])}" },
    )
}
