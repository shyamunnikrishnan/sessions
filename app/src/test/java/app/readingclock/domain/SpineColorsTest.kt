package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineColorsTest {
    @Test fun sameBookSameColour() {
        val a = SpineColors.forBook("Piranesi", "Susanna Clarke")
        assertEquals(a, SpineColors.forBook("Piranesi", "Susanna Clarke"))
        // Case and punctuation don't change the colour.
        assertEquals(a, SpineColors.forBook("  piranesi!", "susanna  clarke"))
    }

    @Test fun alwaysFromThePalette() {
        val titles = (1..200).map { "Book number $it" }
        titles.forEach { assertTrue(SpineColors.forBook(it, "") in SpineColors.palette) }
        // A spread of titles uses the whole palette.
        assertEquals(6, titles.map { SpineColors.forBook(it, "") }.toSet().size)
    }

    @Test fun paletteIsTheSpecsSix() {
        assertEquals(listOf("#A94F35", "#3E5B6B", "#6A5844", "#4B634E", "#7B4B52", "#8A653A"), SpineColors.palette)
    }

    /** White is an extra to pick; the automatic colours must not move because of it. */
    @Test fun whiteCanBePickedButIsNeverGiven() {
        assertEquals(SpineColors.palette + SpineColors.WHITE, SpineColors.choices)
        repeat(500) { assertTrue(SpineColors.forBook("Book $it", "") != SpineColors.WHITE) }
    }

    private val any = (0..255 step 15).flatMap { r -> (0..255 step 15).flatMap { g -> (0..255 step 15).map { b -> Rgb.of(r, g, b) } } }

    /** The built-in colours look as they always have. */
    @Test fun thePaletteNeedsNoHelp() = SpineColors.palette.map { Rgb.parse(it)!! }.forEach { c ->
        Ground.entries.forEach {
            assertEquals(false, SpineColors.needsOutline(c, it))
            assertEquals(c, SpineColors.marker(c, it))
        }
        assertEquals("#F5EFE8", Rgb.hex(SpineColors.textOn(c)))
    }

    @Test fun whiteOnlyNeedsHelpInLightMode() {
        val white = Rgb.parse(SpineColors.WHITE)!!
        assertEquals(true, SpineColors.needsOutline(white, Ground.LIGHT))
        assertEquals(false, SpineColors.needsOutline(white, Ground.DARK))
        assertEquals(white, SpineColors.marker(white, Ground.DARK))
        assertEquals("#2B211A", Rgb.hex(SpineColors.textOn(white)))
    }

    @Test fun anyColourCanBeASpine() = any.forEach { c ->
        val hex = Rgb.hex(c)
        assertTrue(hex, Rgb.contrast(SpineColors.textOn(c), c) >= 4.5)
        Ground.entries.forEach { assertTrue(hex, Rgb.contrast(SpineColors.marker(c, it), it.surface) >= 2) }
    }

    @Test fun nearBlackAndNearWhiteGetAnOutline() {
        assertEquals(true, SpineColors.needsOutline(Rgb.of(0, 0, 0), Ground.DARK))
        assertEquals(false, SpineColors.needsOutline(Rgb.of(0, 0, 0), Ground.LIGHT))
        assertEquals(true, SpineColors.needsOutline(Rgb.of(255, 250, 200), Ground.LIGHT))
    }

    @Test fun everyChoiceHasAName() = SpineColors.choices.forEach { assertTrue(it, !SpineColors.name(it).startsWith("#")) }
}
