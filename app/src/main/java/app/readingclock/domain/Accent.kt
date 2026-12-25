package app.readingclock.domain

/** Where the accent colour comes from (Settings > Appearance). */
enum class AccentSource { ORANGE, COVER, OWN }

/**
 * The accent colour, as shown in dark and in light mode. The app takes the one for its theme; the
 * widgets get both, and the launcher picks.
 */
data class Accent(val dark: Int, val light: Int) {

    fun on(ground: Ground): Int = if (ground == Ground.DARK) dark else light

    companion object {
        /** The app's own accent, which is never adjusted. Also in res/values/colors.xml, for the widget previews. */
        val ORANGE = Accent(dark = 0xFFEC7854.toInt(), light = 0xFFBD4B26.toInt())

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
