package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverWallTest {
    private val width = 904
    private val height = 729
    private fun fit(count: Int, w: Int = width, h: Int = height) = CoverWall.fit(count, w, h, moreLine = 60)

    @Test fun `every wall stays inside its space and accounts for every book`() {
        for (h in listOf(500, 560, 729, 900)) for (n in 1..400) {
            val w = fit(n, h = h)
            val at = "$n books in $h: $w"
            assertEquals(at, n, w.shown + w.more)
            assertTrue(at, w.width <= width)
            assertTrue(at, w.height <= if (w.more > 0) h - 60 else h)
            assertTrue(at, w.coverWidth >= CoverWall.MIN_COVER)
            assertTrue(at, w.shown in (w.rows - 1) * w.columns + 1..w.rows * w.columns)
            assertEquals(at, w.width, w.left(w.columns - 1) + w.coverWidth)
            assertEquals(at, w.height, w.top(w.shown - 1) + w.coverHeight)
        }
    }

    @Test fun `one or two books are as large as the space allows`() {
        assertEquals(1 to 1, fit(1).let { it.columns to it.rows })
        assertEquals(486, fit(1).coverWidth)
        assertEquals(2 to 1, fit(2).let { it.columns to it.rows })
        assertEquals(445, fit(2).coverWidth)
    }

    @Test fun `from two books on, a wall fills the width where that is worth it`() {
        fun shape(n: Int) = fit(n).let { it.columns to it.rows }
        assertEquals(listOf(3 to 1, 4 to 1, 5 to 1, 4 to 2, 4 to 2, 4 to 2), (3..8).map(::shape))
        assertEquals(6 to 2, shape(12))
        for (h in listOf(700, 729)) for (n in 2..40) {
            val w = fit(n, h = h)
            assertTrue("$n books in $h: $w", width - w.width < w.columns)
            assertTrue("$n books in $h: $w", (n - (w.rows - 1) * w.columns) * 2 >= w.columns)
        }
    }

    @Test fun `books are left out only when the covers would get too small`() {
        assertEquals(0, fit(30).more)
        val many = fit(80)
        assertTrue(many.more > 0)
        // What is shown fills whole rows.
        assertEquals(0, many.shown % many.columns)
        // Once some are left out, how many more there are changes nothing else.
        assertEquals(many.copy(more = 0), fit(1000).copy(more = 0))
    }

    @Test fun `covers are placed row by row`() {
        val w = fit(7)
        assertEquals(0 to 0, w.left(0) to w.top(0))
        assertEquals(w.coverWidth + w.gap to 0, w.left(1) to w.top(1))
        assertEquals(0 to w.coverHeight + w.gap, w.left(4) to w.top(4))
    }

    @Test fun `figures spread out, move closer and only then shrink`() {
        assertEquals(FactRow(1f, 88f), FactRow.fit(listOf(100f, 100f), 904f, 40f, 88f))
        assertEquals(FactRow(1f, 52f), FactRow.fit(listOf(200f, 200f, 200f, 148f), 904f, 40f, 88f))
        assertEquals(FactRow(0.5f, 40f), FactRow.fit(listOf(864f, 864f), 904f, 40f, 88f))
        assertEquals(FactRow(1f, 0f), FactRow.fit(listOf(100f), 904f, 40f, 88f))
        assertEquals(FactRow(0.5f, 0f), FactRow.fit(listOf(1808f), 904f, 40f, 88f))
    }
}
