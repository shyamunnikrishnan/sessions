package app.readingclock.domain

import app.readingclock.data.Book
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

    private val all = Accent.choices + Accent.moreChoices

    @Test fun theChoicesReadWellAndDiffer() {
        assertEquals(all.size, all.map { it.name }.toSet().size)
        Ground.entries.forEach { on ->
            val seen = all.drop(1).map { it.name to Accent.of(Rgb.parse(it.hex)!!).on(on) } + ("Orange" to Accent.ORANGE.on(on))
            seen.dropLast(1).forEach { (name, c) -> assertReadable(name, c, on) }
            seen.forEach { (a, x) -> seen.forEach { (b, y) -> if (a != b) assertTrue("$a and $b, $on", OkLab.of(x).distance(OkLab.of(y)) > 0.035) } }
        }
    }

    /** What is picked in dark mode is what the app takes. */
    @Test fun theChoicesAreNotAdjustedInDarkMode() = all.forEach { assertEquals(it.name, it.hex, Rgb.hex(Accent.of(Rgb.parse(it.hex)!!).dark)) }

    private val automatic = SpineColors.forBook("Emma", "Jane Austen")
    private fun book(spine: String = automatic, cover: String? = "file:cover") =
        Book(1, "Emma", "Jane Austen", coverUrl = cover, spineColor = spine, createdEpochMs = 0)
    private val coverColour = 0xFF2B6CB0.toInt()
    private fun follow(book: Book?, cover: Int? = coverColour) = Accent.choose(AccentSource.COVER, "#123456", book) { cover }
    private fun of(hex: String) = Accent.of(Rgb.parse(hex)!!)

    @Test fun aPickedSpineComesBeforeTheCover() {
        assertEquals(of("#266663"), follow(book(SpineColors.picked("#266663"))))
        assertEquals("picked with the wheel in 1.1", of("#13579B"), follow(book("#13579B")))
        assertEquals("the automatic colour, but picked", of(automatic), follow(book(SpineColors.picked(automatic))))
    }

    @Test fun anAutomaticSpineComesAfterTheCover() {
        assertEquals(Accent.of(coverColour), follow(book()))
        assertEquals("no lively colour, or not on the phone", of(automatic), follow(book(), cover = null))
        assertEquals(of(automatic), follow(book(cover = null)))
    }

    @Test fun withoutABookItIsOrange() = assertEquals(Accent.ORANGE, follow(null))

    @Test fun aFixedColourIgnoresTheBook() {
        val picked = book(SpineColors.picked("#266663"))
        assertEquals(Accent.ORANGE, Accent.choose(AccentSource.ORANGE, "#123456", picked) { coverColour })
        assertEquals(of("#123456"), Accent.choose(AccentSource.OWN, "#123456", picked) { coverColour })
        assertEquals(Accent.ORANGE, Accent.choose(AccentSource.OWN, null, picked) { coverColour })
    }
}
