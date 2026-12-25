package app.readingclock.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDimensTest {

    private val scales = listOf(1f, 1.3f, 1.5f, 2f)

    @Test
    fun digitsKeepTheTallWidgetsSizesAndGrowPastThem() {
        assertEquals(25f, DialDimens.digitSp(144f, long = false))
        assertEquals(29f, DialDimens.digitSp(168f, long = false))
        assertEquals(20f, DialDimens.digitSp(144f, long = true))
        assertEquals(24f, DialDimens.digitSp(168f, long = true))
        assertEquals(29f * 200f / 168f, DialDimens.digitSp(200f, long = false), 0.01f)
        // As it was written out in the tall widget: 144 − 16 − 20 − 8.
        assertEquals(100f, DialDimens.digitWidth(144f, 8f))
    }

    // ---- Small ----

    @Test
    fun smallPutsTheButtonUnderTheRing() {
        val roomy = SmallDimens.of(184f, 210f)
        assertFalse(roomy.sideBySide)
        assertEquals(210f - 20f - 48f - 8f, roomy.dial)
        assertFalse(SmallDimens.of(156f, 190f).sideBySide)
    }

    @Test
    fun smallPutsTheButtonBesideTheRingWhenWideAndShort() {
        val d = SmallDimens.of(280f, 140f)
        assertTrue(d.sideBySide)
        assertEquals(120f, d.dial)
    }

    @Test
    fun smallAlwaysFits() {
        for (w in 130..500 step 5) for (h in 130..500 step 5) {
            val d = SmallDimens.of(w.toFloat(), h.toFloat())
            val across = d.dial + if (d.sideBySide) 56f else 0f
            val down = d.dial + if (d.sideBySide) 0f else 56f
            assertTrue("$w×$h: $d", across <= w - 20f && down <= h - 20f && d.dial <= DialDimens.MAX)
        }
    }

    // ---- Wide ----

    @Test
    fun wideOnBothGrids() {
        val roomy = WideDimens.of(380f, 200f, 1f)
        assertEquals(176f, roomy.dial) // the full height
        assertEquals(3, roomy.titleLines)
        val compact = WideDimens.of(320f, 190f, 1f)
        assertEquals(136f, compact.dial) // what three 48dp targets leave
        assertEquals(ControlDimens.MIN_WIDTH, compact.side)
        assertEquals(48f, compact.stepWidth)
    }

    @Test
    fun wideShowsFewerTitleLinesAtLargeText() {
        assertEquals(1, WideDimens.of(380f, 200f, 2f).titleLines)
        assertEquals(1, WideDimens.of(380f, 130f, 2f).titleLines)
    }

    @Test
    fun wideAlwaysFits() {
        for (w in 270..600 step 5) for (h in 130..500 step 5) for (s in scales) {
            val d = WideDimens.of(w.toFloat(), h.toFloat(), s)
            val at = "$w×$h at $s: $d"
            assertEquals(at, w.toFloat(), d.padding + d.dial + WideDimens.GAP + d.side + WideDimens.EDGE, 0.01f)
            assertTrue(at, d.side >= ControlDimens.MIN_WIDTH && d.stepWidth >= 48f)
            assertTrue(at, 2 * d.stepWidth + 48f + 2 * ControlDimens.GAP <= d.side + 0.01f)
            assertTrue(at, d.dial <= h - 2 * d.padding)
            assertTrue(at, d.bookHeight + WideDimens.ROW_GAP + ControlDimens.HEIGHT <= h - 2 * d.padding)
        }
    }

    // ---- Large ----

    @Test
    fun largeOnBothGrids() {
        val roomy = LargeDimens.of(380f, 420f, 1f)
        assertTrue(roomy.showWeek)
        assertEquals(194f, roomy.dial)
        assertEquals(120f, roomy.book)
        assertEquals(3, roomy.titleLines(details = 2))
        val compact = LargeDimens.of(320f, 390f, 1f)
        assertTrue(compact.showWeek)
        assertEquals(136f, compact.dial)
        assertEquals(80f, compact.coverWidth)
    }

    @Test
    fun largeDropsTheWeekWhenShort() {
        assertTrue(LargeDimens.of(380f, 310f, 1f).showWeek)
        assertFalse(LargeDimens.of(380f, 230f, 1f).showWeek)
    }

    @Test
    fun largeMakesRoomForTheBooksTextAtLargeSizes() {
        val d = LargeDimens.of(380f, 420f, 2f)
        assertEquals(2f, d.textScale, 0.01f)
        assertTrue(d.book >= LargeDimens.TEXT_HEIGHT * 2f - 0.01f)
        assertEquals(1, d.titleLines(details = 2))
        assertTrue(d.titleLines(details = 0) > 1)
    }

    @Test
    fun largeAlwaysFits() {
        for (w in 270..600 step 5) for (h in 250..700 step 5) for (s in scales) {
            val d = LargeDimens.of(w.toFloat(), h.toFloat(), s)
            val at = "$w×$h at $s: $d"
            val week = if (d.showWeek) LargeDimens.GAP + d.weekBarArea + 4f + maxOf(14f, 13.5f * s) else 0f
            assertTrue(at, 2 * d.padding + d.dial + LargeDimens.GAP + d.book + week <= h + 0.01f)
            assertTrue(at, d.side >= ControlDimens.MIN_WIDTH && d.dial >= LargeDimens.MIN_DIAL)
            assertTrue(at, d.book in LargeDimens.MIN_BOOK..LargeDimens.MAX_BOOK)
            assertTrue(at, LargeDimens.TEXT_HEIGHT * d.textScale <= d.book + 0.01f)
        }
    }
}
