package app.readingclock.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TallDimensTest {

    @Test
    fun compactGridBottomRowFitsIn156dpWithFourDpEdges() {
        val d = TallDimens.of(156f, 380f)
        assertTrue(d.compact)
        assertEquals(4f, d.controlEdge)
        assertEquals(46f, d.stepHitWidth)
        // 4 + 46 + 4 + 48 + 4 + 46 + 4
        assertEquals(156f, d.controlRowMinWidth)
        assertEquals(144f, d.dial)
        assertEquals(8f, d.ringStroke)
        assertEquals(10f, d.verticalPadding)
        assertEquals(24f, d.weekBarArea)
    }

    @Test
    fun roomyGridUsesFullTargetsAndLargerDial() {
        val d = TallDimens.of(184f, 420f)
        assertFalse(d.compact)
        assertEquals(48f, d.stepHitWidth)
        assertEquals(12f, d.controlEdge)
        assertTrue(d.controlRowMinWidth <= 184f)
        assertEquals(168f, d.dial)
        assertEquals(9f, d.ringStroke)
        assertEquals(14f, d.verticalPadding)
        assertEquals(30f, d.weekBarArea)
        assertTrue(d.showWeek)
    }

    @Test
    fun splitsAt172dp() {
        assertTrue(TallDimens.of(171.9f, 400f).compact)
        assertFalse(TallDimens.of(172f, 400f).compact)
    }

    @Test
    fun weekStripHiddenBelow340dpTall() {
        assertFalse(TallDimens.of(184f, 339f).showWeek)
        assertFalse(TallDimens.of(156f, 339f).showWeek)
    }

    @Test
    fun weekStripStaysAbove340ByShrinkingTheDialALittle() {
        // Roomy at 362dp: 28 + 48 + 48 + 48 fixed and 48 for the strip leave 142dp for the dial.
        val d = TallDimens.of(184f, 362f)
        assertTrue(d.showWeek)
        assertEquals(142f, d.dial)
        // Full 168dp dial from 388dp up.
        assertEquals(168f, TallDimens.of(184f, 388f).dial)
        // Compact at 340dp keeps the strip with a 134dp dial.
        assertTrue(TallDimens.of(156f, 340f).showWeek)
        assertEquals(134f, TallDimens.of(156f, 340f).dial)
    }

    @Test
    fun dialKeepsSpecSizeWhenWeekIsHiddenAndShrinksOnlyWhenShort() {
        assertEquals(144f, TallDimens.of(156f, 320f).dial)
        val short = TallDimens.of(156f, 280f)
        assertEquals(280f - 20f - 48f * 3, short.dial)
    }

    @Test
    fun stretchedTallKeepsSpecDial() {
        val d = TallDimens.of(184f, 600f)
        assertEquals(168f, d.dial)
        assertTrue(d.showWeek)
    }

    @Test
    fun weekWidthLeavesTwelveDpMargins() {
        assertEquals(132f, TallDimens.of(156f, 400f).weekWidth)
    }
}
