package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentTest {
    private val extremes = mapOf(
        "black" to "#000000", "white" to "#FFFFFF", "grey" to "#808080", "yellow" to "#FFFF00", "navy" to "#000080",
        "red" to "#FF0000", "green" to "#00FF00", "blue" to "#0000FF", "cyan" to "#00FFFF", "pink" to "#FFC0CB",
        "dark surface" to "#1C1714", "light surface" to "#F6F2EB", "paused dark" to "#7A6D63", "paused light" to "#968A7E",
    ).mapValues { Rgb.parse(it.value)!! }

    private val spread = (0..255 step 15).flatMap { r -> (0..255 step 15).flatMap { g -> (0..255 step 15).map { b -> Rgb.of(r, g, b) } } }

    private fun assertReadable(name: String, c: Int, on: Ground) {
        val at = "$name as ${Rgb.hex(c)} in ${on.name}"
        assertTrue("text, $at", Rgb.contrast(c, on.surface) >= 4.5)
        assertTrue("text on raised rows, $at", Rgb.contrast(c, on.surfaceElevated) >= 4.5)
        assertTrue("text on a button, $at", Rgb.contrast(on.onAccent, c) >= 4.5)
        assertTrue("ring on its track, $at", Rgb.contrast(c, on.ringTrack) >= 3)
        assertTrue("running or paused, $at", OkLab.of(c).distance(OkLab.of(on.ringPaused)) >= 0.12)
    }

    @Test fun orangeIsExactlyTheOriginal() {
        assertEquals("#EC7854", Rgb.hex(Accent.ORANGE.dark))
        assertEquals("#BD4B26", Rgb.hex(Accent.ORANGE.light))
        for (on in Ground.entries) {
            // In light mode 4.48: just under the 4.5 asked of other colours, and kept as designed.
            assertTrue(Rgb.contrast(Accent.ORANGE.on(on), on.surface) >= 4.45)
            assertTrue(Rgb.contrast(Accent.ORANGE.on(on), on.onAccent) >= 4.5)
            assertTrue(Rgb.contrast(Accent.ORANGE.on(on), on.ringTrack) >= 3)
        }
    }

    @Test fun anyColourIsReadableInBothModes() {
        extremes.forEach { (name, c) -> Ground.entries.forEach { assertReadable(name, Accent.of(c).on(it), it) } }
        spread.forEach { c -> Ground.entries.forEach { assertReadable(Rgb.hex(c), Accent.of(c).on(it), it) } }
    }

    @Test fun aColourThatReadsWellIsLeftAlone() {
        assertEquals("#EC7854", Rgb.hex(Accent.of(0xFFEC7854.toInt()).dark))
        assertEquals("#FFFF00", Rgb.hex(Accent.of(extremes.getValue("yellow")).dark))
        assertEquals("#000080", Rgb.hex(Accent.of(extremes.getValue("navy")).light))
    }

    @Test fun aChangedColourKeepsItsHue() {
        val navy = OkLab.of(extremes.getValue("navy"))
        assertEquals(navy.hue, OkLab.of(Accent.of(extremes.getValue("navy")).dark).hue, 4.0)
        val yellow = OkLab.of(extremes.getValue("yellow"))
        assertEquals(yellow.hue, OkLab.of(Accent.of(extremes.getValue("yellow")).light).hue, 4.0)
    }
}
