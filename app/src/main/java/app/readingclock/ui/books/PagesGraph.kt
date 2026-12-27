package app.readingclock.ui.books

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.readingclock.domain.GraphPoint
import app.readingclock.domain.PageGraph
import app.readingclock.domain.UsualLine
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlin.math.roundToInt

/** How tall the graph is, without the text over and under it. */
private val HEIGHT = 140.dp
private val GAP = 6.dp

/**
 * The pages of a book over time: a solid line for what was read, a dashed one from today to the
 * finish, under a faint line at the last page to read, and from the first one. Skipped pages
 * take no room, but the numbers are those printed in the book. [day] writes a date of the axis. With [usual], a thin
 * grey line shows where the usual speed would have led until today, or where it leads from there.
 */
@Composable
internal fun PagesGraph(graph: PageGraph, usual: UsualLine?, day: (GraphPoint) -> String, description: String) {
    val t = tokens
    val measurer = rememberTextMeasurer()
    fun measure(text: String) = measurer.measure(text, Type.caption, maxLines = 1)
    val now = graph.read.last()
    val from = graph.read.first().epochMs
    val second = graph.usualFinish?.takeIf { usual == UsualLine.AHEAD }
    val soFar = graph.usualSoFar?.takeIf { usual == UsualLine.SO_FAR }
    val to = maxOf(graph.finish?.epochMs ?: now.epochMs, second?.epochMs ?: now.epochMs, now.epochMs, from + 1)
    // Without a total, some room is left over the highest page.
    val bottom = graph.bottom
    val top = (graph.top ?: (bottom + (graph.read.maxOf { it.height } - bottom) * 1.2)).coerceAtLeast(bottom + 1)

    val total = graph.totalPages?.let { measure("$it") }
    val begin = graph.startPage?.let { measure("$it") }
    val here = measurer.measure("${now.page.roundToInt()}", Type.captionBold, maxLines = 1)
    val start = if (graph.read.size > 1) measure(day(graph.read.first())) else null
    val today = measurer.measure("Today", Type.captionBold, maxLines = 1)
    val ends = listOfNotNull(graph.finish, second).sortedByDescending { it.epochMs }.map { it to measure(day(it)) }
    val line = here.size.height
    val height = with(LocalDensity.current) { HEIGHT + GAP * 2 + (line * 2).toDp() }
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(height).clearAndSetSemantics { contentDescription = description },
    ) {
        val inset = 5.dp.toPx() // room for the dots at both ends
        val ceiling = line + GAP.toPx()
        val floor = size.height - line - GAP.toPx()
        val wide = 2.5.dp.toPx()
        fun at(p: GraphPoint) = Offset(
            inset + (size.width - 2 * inset) * ((p.epochMs - from).toDouble() / (to - from)).toFloat().coerceIn(0f, 1f),
            floor - (floor - ceiling) * ((p.height - bottom) / (top - bottom)).toFloat().coerceIn(0f, 1f),
        )
        fun path(points: List<GraphPoint>) = Path().apply { points.map(::at).forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        fun text(layout: TextLayoutResult, x: Float, y: Float, color: Color) =
            drawText(layout, color, Offset(x.coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f)), y))

        drawLine(t.ringTrack, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        // Over the lower line, as the last page is over the upper one.
        if (begin != null) text(begin, size.width, floor - line - 2.dp.toPx(), t.inkSecondary)
        if (total != null) {
            drawLine(t.ringTrack, Offset(0f, ceiling), Offset(size.width, ceiling), 1.dp.toPx())
            text(total, size.width, 0f, t.inkSecondary)
        }
        val here0 = at(now)
        val dots = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()))
        fun usualEnd(end: Offset) {
            drawCircle(t.surface, 3.5.dp.toPx(), end)
            drawCircle(t.inkSecondary, 3.5.dp.toPx(), end, style = Stroke(1.5.dp.toPx()))
        }
        second?.let {
            drawLine(t.inkSecondary, here0, at(it), 1.5.dp.toPx(), StrokeCap.Round, dots)
            usualEnd(at(it))
        }
        soFar?.let {
            drawPath(path(it), t.inkSecondary, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dots))
            usualEnd(at(it.last()))
        }
        graph.finish?.let {
            drawLine(
                t.accent.copy(alpha = 0.8f), here0, at(it), 2.dp.toPx(), StrokeCap.Round,
                PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx())),
            )
            drawCircle(t.surface, 4.dp.toPx(), at(it))
            drawCircle(t.accent, 4.dp.toPx(), at(it), style = Stroke(2.dp.toPx()))
        }
        drawPath(path(graph.read), t.accent, style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(t.accent, 4.5.dp.toPx(), here0)
        // Up and to the left of its dot, where neither line goes. Right under the last page there is no
        // room for that, and it goes below; at the left edge, to the right. Also to the right when the line for
        // the usual speed runs up there.
        val low = floor - line - 2.dp.toPx()
        val right = here0.x + 10.dp.toPx()
        val under = soFar != null && at(soFar.last()).y < here0.y
        val beside = here0.x - here.size.width - 8.dp.toPx()
        val above = here0.y - line - 4.dp.toPx()
        when {
            beside < 0 || (under && right + here.size.width <= size.width) -> text(here, right, (here0.y + 2.dp.toPx()).coerceAtMost(low), t.inkPrimary)
            !under && above >= ceiling + 2.dp.toPx() -> text(here, beside, above, t.inkPrimary)
            else -> text(here, here0.x - here.size.width / 2f, (here0.y + 8.dp.toPx()).coerceAtMost(low), t.inkPrimary)
        }

        // The dates at both ends come first, then "Today", then the nearer finish: each only where there is room.
        val y = floor + GAP.toPx()
        val gap = 8.dp.toPx()
        val taken = ArrayList<ClosedFloatingPointRange<Float>>()
        fun date(layout: TextLayoutResult?, x: Float, color: Color) {
            if (layout == null) return
            val left = (x - layout.size.width / 2f).coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            val right = left + layout.size.width
            if (taken.any { left < it.endInclusive + gap && right > it.start - gap }) return
            taken += left..right
            text(layout, left, y, color)
        }
        date(start, 0f, t.inkSecondary)
        date(ends.firstOrNull()?.second, size.width, t.inkSecondary)
        date(today, here0.x, t.inkPrimary)
        ends.drop(1).forEach { (point, layout) -> date(layout, at(point).x, t.inkSecondary) }
    }
}
