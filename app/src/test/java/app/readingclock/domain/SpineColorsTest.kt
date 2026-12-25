package app.readingclock.domain

import app.readingclock.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineColorsTest {
    private val palette = SpineColors.choices.map { it.hex }
    private val white = Rgb.parse("#F5EFE8")!!

    @Test fun sameBookSameColour() {
        val a = SpineColors.forBook("Piranesi", "Susanna Clarke")
        assertEquals(a, SpineColors.forBook("Piranesi", "Susanna Clarke"))
        // Case and punctuation don't change the colour.
        assertEquals(a, SpineColors.forBook("  piranesi!", "susanna  clarke"))
    }

    @Test fun alwaysFromThePalette() {
        val titles = (1..200).map { "Book number $it" }
        titles.forEach { assertTrue(SpineColors.forBook(it, "") in palette) }
        // A spread of titles uses the whole palette.
        assertEquals(6, titles.map { SpineColors.forBook(it, "") }.toSet().size)
    }

    /** Another order would give books other colours. */
    @Test fun paletteIsTheSpecsSix() {
        assertEquals(listOf("#A94F35", "#3E5B6B", "#6A5844", "#4B634E", "#7B4B52", "#8A653A"), palette)
    }

    private fun book(color: String, title: String = "Emma") = Book(1, title, "Jane Austen", spineColor = color, createdEpochMs = 0)

    @Test fun anAutomaticColourIsNotAPick() = (1..200).forEach { assertFalse(SpineColors.isPicked(book(SpineColors.forBook("Book $it", "Jane Austen"), "Book $it"))) }

    /** Also the one the book would have got by itself. */
    @Test fun everyPickIsAPick() = (SpineColors.choices + SpineColors.moreChoices).forEach { (name, hex) ->
        assertTrue(name, SpineColors.isPicked(book(SpineColors.picked(hex))))
        assertEquals(name, Rgb.parse(hex), Rgb.parse(SpineColors.picked(hex)))
    }

    /** Needs a letter in each colour a book can get by itself. */
    @Test fun aPickOfTheAutomaticColourCanBeMarked() = palette.forEach { assertTrue(it, SpineColors.picked(it) != it) }

    /** Before 1.2 a pick was stored in capitals. */
    @Test fun anOlderPickIsAPickWhenItIsAnotherColour() {
        val automatic = SpineColors.forBook("Emma", "Jane Austen")
        (palette - automatic + "#123456" + "#808080" + "#F5EFE8").forEach { assertTrue(it, SpineColors.isPicked(book(it))) }
    }

    private val any = (0..255 step 15).flatMap { r -> (0..255 step 15).flatMap { g -> (0..255 step 15).map { b -> Rgb.of(r, g, b) } } }

    /** The built-in colours look as they always have. */
    @Test fun thePaletteNeedsNoHelp() = palette.map { Rgb.parse(it)!! }.forEach { c ->
        Ground.entries.forEach {
            assertEquals(false, SpineColors.needsOutline(c, it))
            assertEquals(c, SpineColors.outline(c, it))
        }
        assertEquals("#F5EFE8", Rgb.hex(SpineColors.textOn(c)))
    }

    @Test fun whiteOnlyNeedsHelpInLightMode() {
        assertEquals(true, SpineColors.needsOutline(white, Ground.LIGHT))
        assertEquals(false, SpineColors.needsOutline(white, Ground.DARK))
        assertEquals(white, SpineColors.outline(white, Ground.DARK))
        assertEquals("#2B211A", Rgb.hex(SpineColors.textOn(white)))
    }

    @Test fun anyColourCanBeASpine() = any.forEach { c ->
        val hex = Rgb.hex(c)
        assertTrue(hex, Rgb.contrast(SpineColors.textOn(c), c) >= 4.5)
        Ground.entries.forEach { assertTrue(hex, Rgb.contrast(SpineColors.outline(c, it), it.surface) >= 2) }
    }

    @Test fun nearBlackAndNearWhiteGetAnOutline() {
        assertEquals(true, SpineColors.needsOutline(Rgb.of(0, 0, 0), Ground.DARK))
        assertEquals(false, SpineColors.needsOutline(Rgb.of(0, 0, 0), Ground.LIGHT))
        assertEquals(true, SpineColors.needsOutline(Rgb.of(255, 250, 200), Ground.LIGHT))
    }

    @Test fun choicesDiffer() {
        val all = SpineColors.choices + SpineColors.moreChoices
        assertEquals(all.size, all.map { it.name }.toSet().size)
        assertEquals(all.size, all.map { it.hex }.toSet().size)
    }
}
