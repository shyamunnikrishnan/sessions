package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColoursTest {
    /** Every corner and a spread of the inside. */
    private val many = (0..255 step 51).flatMap { r -> (0..255 step 51).flatMap { g -> (0..255 step 51).map { b -> Rgb.of(r, g, b) } } }

    @Test fun hexIsReadAndWritten() {
        assertEquals(0xFFA94F35.toInt(), Rgb.parse("#A94F35"))
        assertEquals(0xFFA94F35.toInt(), Rgb.parse(" a94f35 "))
        assertEquals(0xFFA94F35.toInt(), Rgb.parse("#80A94F35"))
        listOf(null, "", "#", "#12345", "#1234567", "red", "#GGGGGG").forEach { assertNull(Rgb.parse(it)) }
        assertEquals("#00000A", Rgb.hex(Rgb.of(0, 0, 10)))
    }

    @Test fun contrastRunsFrom1To21() {
        assertEquals(21.0, Rgb.contrast(Rgb.of(0, 0, 0), Rgb.of(255, 255, 255)), 0.001)
        assertEquals(1.0, Rgb.contrast(Rgb.of(9, 9, 9), Rgb.of(9, 9, 9)), 0.001)
    }

    @Test fun okLabThereAndBack() = many.forEach { assertEquals(Rgb.hex(it), Rgb.hex(OkLab.of(it).toRgb())) }

    @Test fun lighterKeepsTheHue() {
        val navy = OkLab.of(Rgb.of(0, 0, 128))
        val light = OkLab.of(navy.copy(l = 0.7).toRgb())
        assertEquals(navy.hue, light.hue, 3.0)
        assertTrue(light.chroma > 0.1)
    }
}
