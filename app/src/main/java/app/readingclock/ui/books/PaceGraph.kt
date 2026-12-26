package app.readingclock.ui.books

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.readingclock.domain.PaceCourse
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlin.math.roundToInt

private val HEIGHT = 110.dp
private val GAP = 6.dp

/**
 * The pace through a book, in [unit]: a point in the middle of each part of [course], at its height in
 * [values]. The scale starts at zero, so that small differences look small. Parts without a pace break
 * the line. [usual] is a thin level line to compare with. The highest, the lowest and the latest pace
 * are written at their points.
 */
@Composable
internal fun PaceGraph(course: PaceCourse, values: List<Double?>, usual: Int?, unit: String) {
    val t = tokens
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val known = values.indices.filter { values[it] != null }
    val latest = known.last()
    val highest = known.maxBy { values[it]!! }
    val lowest = known.minBy { values[it]!! }
    val level = values[highest]!!.roundToInt() == values[lowest]!!.roundToInt()
    val numbers = (if (level) listOf(latest) else listOf(highest, lowest, latest).distinct()).associateWith {
        measurer.measure("${values[it]!!.roundToInt()}", if (it == latest) Type.captionBold else Type.captionMedium, maxLines = 1)
    }
    val first = measurer.measure("Page ${course.firstPage}", Type.caption, maxLines = 1)
    val last = measurer.measure("${course.lastPage}", Type.caption, maxLines = 1)
    val line = first.size.height
    val top = maxOf(values[highest]!!, usual?.toDouble() ?: 0.0)
    val height = with(LocalDensity.current) { HEIGHT + GAP * 2 + (line * 2).toDp() }
    val description = "Pace through the book, in $unit, from page ${course.firstPage} to ${course.lastPage}: " +
        values.joinToString { it?.roundToInt()?.toString() ?: "not known" } + if (usual != null) ". Your usual speed is $usual." else ""
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(height).clearAndSetSemantics { contentDescription = description }) {
        val inset = 5.dp.toPx()
        val ceiling = line + GAP.toPx()
        val floor = size.height - line - GAP.toPx()
        val span = (course.to - course.from).toDouble()
        fun y(value: Double) = floor - (floor - ceiling) * (value / top).toFloat()
        val points = values.mapIndexed { i, v -> v?.let { Offset(inset + (size.width - 2 * inset) * ((course.middles[i] - course.from) / span).toFloat(), y(it)) } }

        drawLine(t.ringTrack, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        if (usual != null) y(usual.toDouble()).let { drawLine(t.inkSecondary, Offset(0f, it), Offset(size.width, it), 1.dp.toPx()) }
        for (i in 1..points.lastIndex) {
            val a = points[i - 1] ?: continue
            val b = points[i] ?: continue
            drawLine(t.accent, a, b, 2.5.dp.toPx(), StrokeCap.Round)
        }
        points.forEachIndexed { i, p -> if (p != null) drawCircle(t.accent, (if (i == latest) 4.5.dp else 3.dp).toPx(), p) }

        /** Whether the line of the pace or the level one runs through [box]. */
        fun crossed(box: Rect): Boolean = (usual != null && y(usual.toDouble()) in box.top..box.bottom) || (1..points.lastIndex).any { i ->
            val a = points[i - 1]
            val b = points[i]
            a != null && b != null && (0..20).any { box.contains(a + (b - a) * (it / 20f)) }
        }

        // Above its point, or below it for the lowest; on the other side where a line is in the way, if there is room.
        val taken = ArrayList<Rect>()
        numbers.forEach { (i, number) ->
            val p = points[i]!!
            val x = (p.x - number.size.width / 2f).coerceIn(0f, size.width - number.size.width)
            val above = Offset(x, p.y - number.size.height - GAP.toPx())
            val below = Offset(x, p.y + GAP.toPx())
            val room = Size(number.size.width.toFloat(), number.size.height.toFloat())
            val free = (if (i == lowest && i != highest) listOf(below, above) else listOf(above, below)).map { Rect(it, room) }
                .filter { it.top >= 0 && it.bottom <= floor && taken.none(it::overlaps) }
            val box = free.firstOrNull { !crossed(it) } ?: free.firstOrNull() ?: return@forEach
            taken += box
            if (crossed(box)) drawRect(t.surface, box.topLeft, box.size)
            drawText(number, if (i == latest) t.inkPrimary else t.inkSecondary, box.topLeft)
        }
        val y = floor + GAP.toPx()
        drawText(first, t.inkSecondary, Offset(0f, y))
        drawText(last, t.inkSecondary, Offset(size.width - last.size.width, y))
    }
}
