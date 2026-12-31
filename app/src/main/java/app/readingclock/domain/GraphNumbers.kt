package app.readingclock.domain

import kotlin.math.hypot

/** A place in a graph, in pixels from its top left. */
data class Spot(val x: Float, val y: Float)

/** A number as it is written: the size of its box, and from where to where in it the digits reach. */
data class NumberBox(val width: Float, val height: Float, val inkTop: Float, val inkBottom: Float)

/** The top left corners of the two numbers. [usual] is null when there is no good place for it. */
data class Places(val here: Spot, val usual: Spot?)

/**
 * Where to write the page numbers beside two points that share today's place in a book's graph: the page
 * reached, and the one the usual speed would have led to. The higher point has its number above and to the
 * left, the lower one below and to the right, so the two never touch, however close the points are. The lines
 * come from the left and go on up to the right, so both places are free, except at the edges of the graph:
 * there a number moves to the nearest place that is. The page reached comes first and always has its number;
 * the other goes without when that would be too far from its point. [dp] is the size of one dp in pixels.
 */
class GraphNumbers(
    private val dp: Float,
    private val width: Float,
    /** The lines at the last page and at the first one. */
    private val ceiling: Float,
    private val floor: Float,
    /** The number of the last page, at the right end over the upper line. */
    private val total: NumberBox?,
    /** The number of the page the read starts at, at the right end over the lower line. */
    private val begin: NumberBox?,
) {
    /** The part of a number that shows. */
    private class Ink(val left: Float, val top: Float, val right: Float, val bottom: Float)

    private fun ink(at: Spot, box: NumberBox) = Ink(at.x, at.y + box.inkTop, at.x + box.width, at.y + box.inkBottom)

    /** A place, and how far it is from the usual one. */
    private class Found(val at: Spot, val far: Float)

    /**
     * [lines] end at today; [finish] is where the line from [here] on leads. Without a [usualBox] only the page
     * reached is written.
     */
    fun place(here: Spot, hereBox: NumberBox, usual: Spot, usualBox: NumberBox?, lines: List<List<Spot>>, finish: Spot?): Places {
        val all = lines + listOfNotNull(finish?.let { listOf(here, it) })
        val dots = listOfNotNull(here, usual, finish)
        fun over(dot: Spot, box: NumberBox, other: Ink?) = over(dot, box, all, dots, other)
        fun under(dot: Spot, box: NumberBox, other: Ink?) = under(dot, box, all, dots, here, finish, other)
        fun near(found: Found?, box: NumberBox) = found != null && found.far <= FARTHEST * box.height
        if (usualBox != null) {
            val hereFirst = here.y <= usual.y
            val first = if (hereFirst) over(here, hereBox, null) else under(here, hereBox, null)
            if (first != null && near(first, hereBox)) {
                val other = ink(first.at, hereBox)
                val second = if (hereFirst) under(usual, usualBox, other) else over(usual, usualBox, other)
                if (near(second, usualBox)) return Places(first.at, second!!.at)
            }
        }
        val alone = listOfNotNull(over(here, hereBox, null), under(here, hereBox, null)).minByOrNull { it.far }?.at
        return Places(alone ?: Spot((here.x - LEFT * dp - hereBox.width).coerceAtLeast(0f), (here.y - hereBox.height - 4 * dp).coerceAtLeast(0f)), null)
    }

    private fun over(dot: Spot, box: NumberBox, lines: List<List<Spot>>, dots: List<Spot>, other: Ink?): Found? {
        val wish = Spot(dot.x - LEFT * dp - box.width, dot.y - box.height - 4 * dp)
        // No lower than beside its point. Over the upper line it stands level with the last page.
        val lowest = dot.y - (box.inkTop + box.inkBottom) / 2
        val rows = steps(wish.y, ceiling, lowest).filter { it + box.inkTop > ceiling } + 0f
        return nearest(wish, box, steps(wish.x, 0f, wish.x), rows, lines, dots, other) { true }
    }

    private fun under(dot: Spot, box: NumberBox, lines: List<List<Spot>>, dots: List<Spot>, here: Spot, finish: Spot?, other: Ink?): Found? {
        val wish = Spot(dot.x + RIGHT * dp, dot.y + 2 * dp)
        // Never over the line to the finish, where it would seem to belong to the higher point.
        fun underFinish(ink: Ink) = finish == null || ink.left >= finish.x ||
            here.y + (finish.y - here.y) * (ink.left - here.x) / (finish.x - here.x) < ink.top
        return nearest(wish, box, steps(wish.x, wish.x, width - box.width), steps(wish.y, ceiling, floor), lines, dots, other, ::underFinish)
    }

    /** From [wish] in both directions, a dp or two at a time, as far as [from] and [to]. */
    private fun steps(wish: Float, from: Float, to: Float): List<Float> {
        val step = 1.5f * dp
        return generateSequence(wish) { it - step }.takeWhile { it >= from }.toList() +
            generateSequence(wish + step) { it + step }.takeWhile { it <= to }
    }

    /** The free place closest to [wish], if there is one. */
    private fun nearest(
        wish: Spot, box: NumberBox, columns: List<Float>, rows: List<Float>, lines: List<List<Spot>>, dots: List<Spot>, other: Ink?, allowed: (Ink) -> Boolean,
    ): Found? {
        var best: Found? = null
        for (y in rows) for (x in columns) {
            val far = hypot(x - wish.x, y - wish.y)
            if (best != null && far >= best.far) continue
            val ink = ink(Spot(x, y), box)
            if (allowed(ink) && free(ink, lines, dots, other)) best = Found(Spot(x, y), far)
        }
        return best
    }

    private fun free(ink: Ink, lines: List<List<Spot>>, dots: List<Spot>, other: Ink?): Boolean {
        if (ink.left < 0 || ink.right > width || ink.top < 0 || ink.bottom > floor - 2.5f * dp) return false
        if (ink.top < ceiling + 2.5f * dp && ink.bottom > ceiling - 2.5f * dp) return false
        val numbers = listOfNotNull(
            other,
            total?.let { ink(Spot(width - it.width, 0f), it) },
            begin?.let { ink(Spot(width - it.width, floor - it.height - 2 * dp), it) },
        )
        if (numbers.any { ink.left < it.right + 6 * dp && ink.right > it.left - 6 * dp && ink.top < it.bottom + 3 * dp && ink.bottom > it.top - 3 * dp }) return false
        val dot = 6 * dp
        if (dots.any { it.x > ink.left - dot && it.x < ink.right + dot && it.y > ink.top - dot && it.y < ink.bottom + dot }) return false
        return lines.none { line -> line.zipWithNext().any { (a, b) -> crosses(a, b, ink, 2.5f * dp) } }
    }

    /** Whether the line from [a] to [b] comes within [pad] of [ink]: what is left of it after cutting it off at each side. */
    private fun crosses(a: Spot, b: Spot, ink: Ink, pad: Float): Boolean {
        var from = 0f
        var to = 1f
        fun cut(start: Float, way: Float, low: Float, high: Float): Boolean {
            if (way == 0f) return start in low..high
            val first = (low - start) / way
            val second = (high - start) / way
            from = maxOf(from, minOf(first, second))
            to = minOf(to, maxOf(first, second))
            return from <= to
        }
        return cut(a.x, b.x - a.x, ink.left - pad, ink.right + pad) && cut(a.y, b.y - a.y, ink.top - pad, ink.bottom + pad)
    }

    companion object {
        /** From a point to its number, in dp. */
        private const val LEFT = 8
        private const val RIGHT = 10

        /** How far from its usual place a number may be and still seem to belong to its point, in line heights. */
        private const val FARTHEST = 1.5f

        /**
         * How much to leave free at the left and right end of the graph: [inset], or as much more as the number to
         * the left of today and the one to the right of it need. [share] is how far along the graph today is, 0 to 1.
         */
        fun sides(dp: Float, width: Float, inset: Float, share: Float, toLeft: Float, toRight: Float): Pair<Float, Float> {
            val today = inset + (width - 2 * inset) * share
            val least = toLeft + LEFT * dp
            val most = width - toRight - RIGHT * dp
            return when {
                least > most -> inset to inset // narrower than two numbers
                today < least -> (least - (width - inset) * share) / (1 - share) to inset
                today > most -> inset to width - inset - (most - inset) / share
                else -> inset to inset
            }
        }
    }
}
