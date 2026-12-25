package app.readingclock.domain

import app.readingclock.data.Book

/** Where the accent colour comes from (Settings > Appearance). The names are stored, also in backups. */
enum class AccentSource {
    ORANGE,

    /** From the current book: the spine colour picked for it, or else its cover. */
    COVER,

    /** Another colour, the same for every book. */
    OWN,
}

/**
 * The accent colour, as shown in dark and in light mode. The app takes the one for its theme; the
 * widgets get both, and the launcher picks.
 */
data class Accent(val dark: Int, val light: Int) {

    fun on(ground: Ground): Int = if (ground == Ground.DARK) dark else light

    companion object {
        /** The app's own accent, which is never adjusted. Also in res/values/colors.xml, for the widget previews. */
        val ORANGE = Accent(dark = 0xFFEC7854.toInt(), light = 0xFFBD4B26.toInt())

        /** What the user can pick from, as they look in dark mode; [of] makes them darker for light mode. */
        val choices = listOf(
            NamedColour("Orange", Rgb.hex(ORANGE.dark)),
            NamedColour("Gold", "#DEAF56"),
            NamedColour("Green", "#8DB983"),
            NamedColour("Teal", "#67B8B3"),
            NamedColour("Blue", "#73ABDA"),
            NamedColour("Rose", "#E28A9E"),
        )

        /** Behind "More options". */
        val moreChoices = listOf(
            NamedColour("Red", "#DE6771"),
            NamedColour("Sand", "#D1BA9B"),
            NamedColour("Olive", "#ACB165"),
            NamedColour("Sky blue", "#8AC9DD"),
            NamedColour("Lavender", "#AFA0DE"),
            NamedColour("Orchid", "#CC8BC5"),
        )

        /**
         * The accent for these settings and the current [book]. [own] is the user's fixed colour and
         * [coverColour] the lively colour of a cover, if there is one.
         *
         * Following the book, a spine colour the user picked comes before the cover, and an
         * automatic one after it.
         */
        inline fun choose(source: AccentSource, own: String?, book: Book?, coverColour: (String) -> Int?): Accent {
            val color = when (source) {
                AccentSource.ORANGE -> null
                AccentSource.OWN -> Rgb.parse(own)
                AccentSource.COVER -> book?.let {
                    val spine = Rgb.parse(it.spineColor)
                    if (spine != null && SpineColors.isPicked(it)) spine else it.coverUrl?.let(coverColour) ?: spine
                }
            }
            return if (color == null) ORANGE else of(color)
        }

        private const val TEXT = 4.5
        private const val SHAPE = 3.0

        /** How far, in [OkLab], the ring of a running clock stays from that of a paused one. */
        private const val APART_FROM_PAUSED = 0.12

        /** [color] made lighter or darker where that is needed to read it. A colour that reads well is left as it is. */
        fun of(color: Int) = Accent(
            dark = Ground.DARK.adjust(color) { reads(it, Ground.DARK) },
            light = Ground.LIGHT.adjust(color) { reads(it, Ground.LIGHT) },
        )

        /**
         * As text on the surface and on raised rows, under text on a button, as a ring on its track, and as a running
         * ring that can't be taken for a paused one, which matters for greys.
         *
         * [Ground.onAccent] is the surface colour or a shade beyond it, so whatever stands out as
         * text can also carry text, and one `onAccent` a mode is enough for every accent.
         */
        fun reads(c: Int, on: Ground): Boolean =
            Rgb.contrast(c, on.surface) >= TEXT &&
                Rgb.contrast(c, on.surfaceElevated) >= TEXT &&
                Rgb.contrast(c, on.onAccent) >= TEXT &&
                Rgb.contrast(c, on.ringTrack) >= SHAPE &&
                OkLab.of(c).distance(OkLab.of(on.ringPaused)) >= APART_FROM_PAUSED
    }
}
