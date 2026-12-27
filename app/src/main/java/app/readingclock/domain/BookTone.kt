package app.readingclock.domain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A cover's own colour in a shared picture: its strongest hue, only as strong as the cover is. Unlike
 * [CoverColour], which looks for a lively accent, every cover has one, also a faded one. [hue] is in
 * degrees and [strength] a saturation from 0 to 1 (HSL).
 */
data class BookTone(val hue: Double, val strength: Double) {

    private val grey: Boolean get() = strength < GREY

    /** What one book's picture stands on. */
    val ground: Int get() = soft(GROUND_LIGHTNESS)

    /** A piece of a month's line. */
    fun inMonth(dark: Boolean): Int = soft(lightness(dark))

    /** A piece of a year's line. No cover is there to explain a grey one, and grey stands for the rest, so there is always some colour. */
    fun inYear(dark: Boolean): Int = hsl(if (grey) 35.0 else hue, strength.coerceIn(0.22, 0.45), lightness(dark))

    /** Hardly any colour becomes a warm grey, like the app's own. */
    private fun soft(lightness: Double) = if (grey) hsl(26.0, GREY, lightness) else hsl(hue, minOf(strength, 0.5), lightness)

    companion object {
        /** The size a cover is looked at in. */
        const val WIDTH = 48
        const val HEIGHT = 72

        private const val GREY = 0.08
        private const val GROUND_LIGHTNESS = 0.22
        private const val SLOTS = 24

        /** A strong colour on a small part of a grey cover, such as a sticker, counts for no more than this many times the average. */
        private const val MOST = 4

        private fun lightness(dark: Boolean) = if (dark) 0.6 else 0.4

        /** Of a cover's [pixels]. */
        fun of(pixels: IntArray): BookTone {
            val weight = DoubleArray(SLOTS)
            val hues = DoubleArray(SLOTS)
            val strengths = DoubleArray(SLOTS)
            pixels.forEach { pixel ->
                val (hue, strength, lightness) = hslOf(pixel)
                if (lightness < 0.06 || lightness > 0.95) return@forEach
                val w = strength * (1 - abs(2 * lightness - 1))
                val slot = floor(hue * SLOTS / 360).toInt() % SLOTS
                weight[slot] += w
                hues[slot] += hue * w
                strengths[slot] += strength * w
            }
            val best = weight.indices.maxBy { weight[it] }
            if (weight[best] <= 0) return BookTone(0.0, 0.0)
            return BookTone(hues[best] / weight[best], minOf(strengths[best] / weight[best], weight.sum() / pixels.size * MOST))
        }

        /** Of a book without a picture: its spine colour, as it is. */
        fun ofSpine(colour: Int): BookTone = hslOf(colour).let { (hue, strength) -> BookTone(hue, strength) }

        /** The small text on [ground]: most of the way to [ink], which stays readable on every ground. */
        fun quietOn(ground: Int, ink: Int): Int = mix(ground, ink, 0.76)

        /** The colour [share] of the way from [a] to [b]. */
        fun mix(a: Int, b: Int, share: Double): Int {
            fun part(channel: (Int) -> Int) = (channel(a) + (channel(b) - channel(a)) * share).roundToInt()
            return Rgb.of(part(Rgb::red), part(Rgb::green), part(Rgb::blue))
        }

        /** Hue in degrees, strength and lightness from 0 to 1. */
        private fun hslOf(c: Int): Triple<Double, Double, Double> {
            val r = Rgb.red(c) / 255.0
            val g = Rgb.green(c) / 255.0
            val b = Rgb.blue(c) / 255.0
            val high = maxOf(r, g, b)
            val low = minOf(r, g, b)
            val span = high - low
            val lightness = (high + low) / 2
            if (span == 0.0) return Triple(0.0, 0.0, lightness)
            val hue = when (high) {
                r -> (g - b) / span + (if (g < b) 6 else 0)
                g -> (b - r) / span + 2
                else -> (r - g) / span + 4
            }
            return Triple(hue * 60, span / (1 - abs(2 * lightness - 1)), lightness)
        }

        private fun hsl(hue: Double, strength: Double, lightness: Double): Int {
            val a = strength * minOf(lightness, 1 - lightness)
            fun channel(n: Int): Int {
                val k = (n + hue / 30) % 12
                return ((lightness - a * maxOf(-1.0, minOf(k - 3, 9 - k, 1.0))) * 255).roundToInt()
            }
            return Rgb.of(channel(0), channel(8), channel(4))
        }
    }
}
