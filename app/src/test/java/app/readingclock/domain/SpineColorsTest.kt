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
        repeat(500) { assertEquals(false, SpineColors.isWhite(SpineColors.forBook("Book $it", ""))) }
        assertEquals(true, SpineColors.isWhite("#f5efe8"))
        assertEquals(false, SpineColors.isWhite(null))
    }
}
