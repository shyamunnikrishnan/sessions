package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BookToneTest {
    private val size = BookTone.WIDTH * BookTone.HEIGHT
    private fun cover(vararg parts: Pair<Int, Double>) = parts.flatMap { (hex, share) -> List((size * share).toInt()) { hex or (0xFF shl 24) } }.toIntArray()
    private fun hex(c: Int) = Rgb.hex(c)

    @Test fun `the hue there is most of, as strong as the cover is`() {
        val tone = BookTone.of(cover(0x3F6B5C to 0.7, 0xA94F35 to 0.2, 0xFFFFFF to 0.1))
        assertEquals(160.0, tone.hue, 0.6)
        assertEquals(0.26, tone.strength, 0.01)
    }

    @Test fun `a sticker on a grey cover doesn't count for much`() {
        val tone = BookTone.of(cover(0x777777 to 0.97, 0xE02020 to 0.03))
        assertEquals(0.0, tone.hue, 0.5)
        assertTrue(tone.strength in 0.05..0.1)
    }

    @Test fun `black and white are not colours`() {
        assertEquals(BookTone(0.0, 0.0), BookTone.of(cover(0x000000 to 0.5, 0xFFFFFF to 0.5)))
        // A deep black with a red cast, and a nearly white paper, are left out.
        assertEquals(0.0, BookTone.of(cover(0x100000 to 0.5, 0xFFFAF0 to 0.5)).strength, 0.0)
    }

    @Test fun `without a picture it is the spine colour`() {
        assertEquals(BookTone.of(cover(0xA94F35 to 1.0)).hue, BookTone.ofSpine(0xFFA94F35.toInt()).hue, 1e-9)
        assertEquals(0.522, BookTone.ofSpine(0xFFA94F35.toInt()).strength, 0.001)
    }

    @Test fun `each use has its own limits`() {
        val lively = BookTone(120.0, 0.9)
        assertEquals("#1C541C", hex(lively.ground))
        assertEquals("#66CC66", hex(lively.inMonth(dark = true)))
        assertEquals("#339933", hex(lively.inMonth(dark = false)))
        assertEquals("#6BC76B", hex(lively.inYear(dark = true)))
        val grey = BookTone(200.0, 0.03)
        assertEquals("#3D3834", hex(grey.ground))
        assertEquals(BookTone(26.0, 0.08).inMonth(true), grey.inMonth(true))
        // In a year grey is the rest, never a book.
        assertEquals(BookTone(35.0, 0.22).inYear(true), grey.inYear(true))
        assertEquals(BookTone(200.0, 0.22).inYear(true), BookTone(200.0, 0.1).inYear(true))
    }

    @Test fun `text can be read on every ground`() {
        val ink = 0xFFF5EFE8.toInt()
        for (hue in 0 until 360 step 3) for (strength in listOf(0.0, 0.08, 0.3, 0.5, 1.0)) {
            val ground = BookTone(hue.toDouble(), strength).ground
            assertTrue("$hue $strength", Rgb.contrast(ground, ink) >= 6.8)
            assertTrue("$hue $strength", Rgb.contrast(ground, BookTone.quietOn(ground, ink)) >= 4.5)
        }
    }

    @Test fun `the rest is halfway between two greys`() {
        assertEquals("#574C45", hex(BookTone.mix(0xFF3B322C.toInt(), 0xFF72665D.toInt(), 0.5)))
        assertEquals("#B9AFA3", hex(BookTone.mix(0xFFDDD4C6.toInt(), 0xFF958980.toInt(), 0.5)))
    }
}
