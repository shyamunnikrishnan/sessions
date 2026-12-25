package app.readingclock.domain

import kotlin.math.abs

/** Picks the colour that stands for a cover: the liveliest one there is a fair amount of. */
object CoverColour {
    /** A small copy of the cover is enough, and evens out print grain and thin letters. */
    const val WIDTH = 48
    const val HEIGHT = 72

    /** Below this strength it is paper, ink or a grey photo rather than a colour. */
    private const val MIN_CHROMA = 0.045

    /** The share of the cover that must have some colour. Less is a sticker or a logo. */
    private const val MIN_SHARE = 0.02

    private const val HUES = 36

    /** Null when the cover has no real colour, such as a black and white one. */
    fun of(pixels: IntArray): Int? {
        val colours = pixels.filter { it ushr 24 > 127 }.map(OkLab::of).filter { it.chroma >= MIN_CHROMA }
        if (colours.isEmpty() || colours.size < pixels.size * MIN_SHARE) return null

        // Squared, so that a strong colour counts for more than a large area of a dull one.
        val weights = DoubleArray(HUES)
        fun slot(c: OkLab) = (c.hue / 360 * HUES).toInt() % HUES
        colours.forEach { weights[slot(it)] += it.chroma * it.chroma }

        // With its neighbours, or a hue on the border between two slots would count for half.
        fun around(i: Int) = weights[(i + HUES - 1) % HUES] + weights[i] + weights[(i + 1) % HUES]
        val best = (0 until HUES).maxBy(::around)
        val group = colours.filter { c -> abs(slot(c) - best).let { minOf(it, HUES - it) } <= 1 }

        // The average leans to the stronger pixels too, so shadows don't make it muddy.
        val total = group.sumOf { it.chroma * it.chroma }
        fun mean(part: (OkLab) -> Double) = group.sumOf { part(it) * it.chroma * it.chroma } / total
        return OkLab(mean { it.l }, mean { it.a }, mean { it.b }).toRgb()
    }
}
