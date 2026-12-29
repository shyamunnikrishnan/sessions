package app.readingclock.domain

import app.readingclock.data.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookColourTest {
    private val automatic = Book(id = 1, title = "Walden", author = "Henry David Thoreau", spineColor = SpineColors.forBook("Walden", "Henry David Thoreau"), createdEpochMs = 0)
    private val violet = BookTone(260.0, 0.5)

    @Test fun aPickedSpineColourComesFirst() {
        val picked = automatic.copy(spineColor = SpineColors.picked("#F5EFE8"))
        assertEquals(Rgb.parse("#F5EFE8"), BookColour.of(picked, violet, Ground.DARK))
    }

    @Test fun thenTheCover() {
        assertEquals(violet.inYear(dark = true), BookColour.of(automatic, violet, Ground.DARK))
        assertEquals(violet.inYear(dark = false), BookColour.of(automatic, violet, Ground.LIGHT))
    }

    @Test fun theSwatchForNoPickIsTheColourInHistory() {
        Ground.entries.forEach { assertEquals(BookColour.of(automatic, violet, it), BookColour.unpicked(automatic.title, automatic.author, violet, it)) }
    }

    @Test fun withoutACoverTheSwatchIsTheAutomaticColour() {
        assertEquals(Rgb.parse(automatic.spineColor), BookColour.unpicked(automatic.title, automatic.author, null, Ground.DARK))
    }

    @Test fun everyColourShowsInBothModes() {
        val spines = (SpineColors.choices + SpineColors.moreChoices).map { automatic.copy(spineColor = SpineColors.picked(it.hex)) } + automatic
        Ground.entries.forEach { on ->
            spines.forEach { assertTrue(it.spineColor, Rgb.contrast(BookColour.of(it, null, on), on.surface) >= 2.5) }
            (0..345 step 15).forEach { hue ->
                listOf(0.0, 0.3, 1.0).forEach { strength ->
                    assertTrue("$hue $strength", Rgb.contrast(BookColour.of(automatic, BookTone(hue.toDouble(), strength), on), on.surface) >= 2.5)
                }
            }
        }
    }
}
