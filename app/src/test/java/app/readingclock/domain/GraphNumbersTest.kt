package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Puts numbers into graphs laid out as on the page of a book, and looks for anything they cover. */
class GraphNumbersTest {
    private val inset = 5f

    /** [text] in the size of the graph's labels, one dp to a pixel, with the font [scale] of the phone. */
    private fun box(text: Any, scale: Float) = "$text".let { NumberBox(it.length * 8.6f * scale, 18f * scale, 3.8f * scale, 13.6f * scale) }

    /** Everything of one graph. Heights go from 0 at the first page to 1 at the last; [share] is how far along today is. */
    private inner class Graph(
        val here: Float, val usual: Float, val share: Float, val scale: Float = 1f, val width: Float = 320f, val finishes: Boolean = share < 1f,
        begin: Int? = null, pages: Int = 800, same: Boolean = false, bends: List<Pair<Float, Float>> = listOf(0.5f to 0.5f),
    ) {
        val line = 18 * scale
        val ceiling = line + 6
        val floor = ceiling + 140
        val total = box(pages, scale)
        val begin = begin?.let { box(it, scale) }
        val hereBox = box((here * pages).toInt().coerceAtLeast(1), scale)
        val usualBox = if (same) null else box((usual * pages).toInt().coerceAtLeast(1), scale)
        private val higher = if (usual > here) usualBox ?: hereBox else hereBox
        private val lower = if (usualBox == null) null else if (usual > here) hereBox else usualBox
        val sides = if (lower == null) inset to inset else GraphNumbers.sides(1f, width, inset, share, higher.width, lower.width)
        fun at(x: Float, height: Float) = Spot(sides.first + (width - sides.first - sides.second) * x, floor - (floor - ceiling) * height)
        val hereDot = at(share, here)
        val usualDot = at(share, usual)
        val finish = if (finishes) at(1f, 1f) else null
        val lines = listOf(here, usual).map { end -> listOf(at(0f, 0f)) + bends.map { (x, y) -> at(x * share, y * end) } + at(share, end) }
        val places = GraphNumbers(1f, width, ceiling, floor, total, this.begin).place(hereDot, hereBox, usualDot, usualBox, lines, finish)
        val name = "here $here, usual $usual, today $share, scale $scale, width $width, start $begin, same $same, bends $bends: $places"

        private fun rect(at: Spot, box: NumberBox) = floatArrayOf(at.x, at.y + box.inkTop, at.x + box.width, at.y + box.inkBottom)
        val hereInk = rect(places.here, hereBox)
        val usualInk = places.usual?.let { rect(it, usualBox!!) }

        fun check() {
            val inks = listOfNotNull(hereInk, usualInk)
            val others = listOfNotNull(rect(Spot(width - total.width, 0f), total), this.begin?.let { rect(Spot(width - it.width, floor - it.height - 2), it) })
            val drawn = lines + listOfNotNull(finish?.let { listOf(hereDot, it) }, listOf(Spot(0f, ceiling), Spot(width, ceiling)), listOf(Spot(0f, floor), Spot(width, floor)))
            for (ink in inks) {
                assertTrue("cut off, $name", ink[0] >= 0 && ink[1] >= 0 && ink[2] <= width && ink[3] < floor)
                for (o in others + inks.filter { it !== ink }) assertTrue("on a number, $name", ink[0] >= o[2] || ink[2] <= o[0] || ink[1] >= o[3] || ink[3] <= o[1])
                for (d in listOfNotNull(hereDot, usualDot, finish)) assertTrue("on a dot, $name", d.x + 5 < ink[0] || d.x - 5 > ink[2] || d.y + 5 < ink[1] || d.y - 5 > ink[3])
                for (l in drawn) for ((a, b) in l.zipWithNext()) for (i in 0..400) {
                    val x = a.x + (b.x - a.x) * i / 400
                    val y = a.y + (b.y - a.y) * i / 400
                    assertTrue("on a line, $name", x < ink[0] - 1 || x > ink[2] + 1 || y < ink[1] - 1 || y > ink[3] + 1)
                }
            }
        }
    }

    private fun near(expected: Float, found: Float) = assertEquals(expected, found, 0.01f)

    @Test fun `the higher one above and to the left, the lower one below and to the right`() {
        for (scale in listOf(1f, 2f)) for (usual in listOf(0.45f, 0.401f, 0.399f, 0.35f)) {
            val g = Graph(here = 0.4f, usual = usual, share = 0.4f, scale = scale)
            g.check()
            val (high, low) = if (usual > 0.4f) g.places.usual!! to g.places.here else g.places.here to g.places.usual!!
            val (highBox, lowBox) = if (usual > 0.4f) g.usualBox!! to g.hereBox else g.hereBox to g.usualBox!!
            near(g.hereDot.x - 8, high.x + highBox.width)
            near(minOf(g.hereDot.y, g.usualDot.y) - 4, high.y + highBox.height)
            near(g.hereDot.x + 10, low.x)
            near(maxOf(g.hereDot.y, g.usualDot.y) + 2, low.y)
            assertTrue(lowBox.width > 0)
        }
    }

    @Test fun `one number for the same page`() {
        for (scale in listOf(1f, 2f)) for (share in listOf(0f, 0.3f, 1f)) for (height in listOf(0f, 0.01f, 0.4f, 0.97f, 1f)) {
            val g = Graph(height, height, share, scale, same = true, finishes = height < 1f && share < 1f)
            assertNull(g.places.usual)
            g.check()
        }
    }

    @Test fun `right under the last page it goes over the line, beside the last page's number`() {
        for (scale in listOf(1f, 2f)) {
            val g = Graph(here = 0.9f, usual = 1f, share = 1f, scale = scale, finishes = false)
            g.check()
            near(0f, g.places.usual!!.y)
            assertTrue(g.usualInk!![2] <= g.width - g.total.width - 6)
        }
    }

    @Test fun `at both edges the graph makes room`() {
        assertEquals(5f to 5f, GraphNumbers.sides(1f, 320f, 5f, 0.5f, 26f, 26f))
        val (left, _) = GraphNumbers.sides(1f, 320f, 5f, 0.01f, 26f, 26f)
        near(34f, left + (315 - left) * 0.01f)
        val (_, right) = GraphNumbers.sides(1f, 320f, 5f, 0.98f, 26f, 26f)
        near(284f, 5 + (315 - right) * 0.98f)
        near(36f, GraphNumbers.sides(1f, 320f, 5f, 1f, 26f, 26f).second)
    }

    @Test fun `nothing is covered at any edge`() {
        val heights = listOf(0f, 0.004f, 0.02f, 0.05f, 0.1f, 0.2f, 0.4f, 0.7f, 0.9f, 0.96f, 0.99f, 1f)
        for (scale in listOf(1f, 1.3f, 2f)) for (share in listOf(0f, 0.02f, 0.1f, 0.5f, 0.9f, 0.98f, 1f)) for (width in listOf(280f, 320f, 372f, 700f)) {
            for (here in heights) for (usual in heights) for (begin in listOf(null, 101)) {
                Graph(here, usual, share, scale, width, begin = begin, finishes = here < 1f && share < 1f).check()
            }
        }
    }

    @Test fun `nor under lines of any shape`() {
        val random = Random(7)
        repeat(4000) {
            val x = List(4) { random.nextFloat() }.sorted()
            val y = List(4) { random.nextFloat() }.sorted()
            Graph(
                random.nextFloat(), random.nextFloat(), random.nextFloat(), listOf(1f, 1.5f, 2f).random(random), listOf(280f, 320f, 372f).random(random),
                begin = listOf(null, 12, 101).random(random), pages = listOf(90, 783, 1200).random(random), bends = x.zip(y),
            ).check()
        }
    }

    @Test fun `the page reached always has its number, and the other one unless it would be far off`() {
        // In the middle of the graph both do.
        for (scale in listOf(1f, 2f)) for (share in listOf(0.05f, 0.3f, 0.7f, 1f)) for (here in listOf(0.3f, 0.5f)) for (usual in listOf(0.3f, 0.31f, 0.5f)) {
            assertNotNull(Graph(here, usual, share, scale).places.usual)
        }
        // Lowest at the left: under the line to the finish there is no room above the floor.
        assertNull(Graph(here = 0f, usual = 0f, share = 0.02f, scale = 2f).places.usual)
    }
}
