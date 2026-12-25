package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverColourTest {
    /** A cover with these colours in these shares, out of 1000 pixels. */
    private fun cover(vararg parts: Pair<String, Int>): IntArray {
        assertEquals(1000, parts.sumOf { it.second })
        return parts.flatMap { (hex, n) -> List(n) { Rgb.parse(hex)!! } }.toIntArray()
    }

    private fun assertLike(hex: String, c: Int?) {
        val far = OkLab.of(c!!).distance(OkLab.of(Rgb.parse(hex)!!))
        assertTrue("${Rgb.hex(c)} is not like $hex ($far)", far < 0.05)
    }

    @Test fun oneColour() = assertLike("#2B6CB0", CoverColour.of(cover("#2B6CB0" to 1000)))

    @Test fun paperAndInkDontCount() = assertLike("#C0392B", CoverColour.of(cover("#F4ECD8" to 700, "#201A17" to 200, "#C0392B" to 100)))

    @Test fun aLargeAreaBeatsASmallBrightTitle() = assertLike("#1F3A5F", CoverColour.of(cover("#1F3A5F" to 950, "#FF8C00" to 50)))

    @Test fun aLivelyColourBeatsADullerOneOfTheSameSize() = assertLike("#E0A800", CoverColour.of(cover("#6A5844" to 500, "#E0A800" to 500)))

    @Test fun shadesOfOneHueCountTogether() {
        val c = CoverColour.of(cover("#1E8449" to 300, "#27AE60" to 300, "#8E44AD" to 400))
        assertEquals(OkLab.of(Rgb.parse("#27AE60")!!).hue, OkLab.of(c!!).hue, 10.0)
    }

    @Test fun redsOnBothSidesOfZeroCountTogether() {
        assertTrue(OkLab.of(CoverColour.of(cover("#E0245E" to 400, "#D7263D" to 300, "#2471A3" to 300))!!).let { it.hue < 40 || it.hue > 340 })
    }

    @Test fun nothingLively() {
        assertNull(CoverColour.of(cover("#000000" to 500, "#FFFFFF" to 500)))
        assertNull(CoverColour.of(cover("#808080" to 1000)))
        assertNull("a small sticker", CoverColour.of(cover("#FFFFFF" to 990, "#FF0000" to 10)))
        assertNull(CoverColour.of(IntArray(0)))
        assertNull("transparent", CoverColour.of(IntArray(100)))
    }
}
