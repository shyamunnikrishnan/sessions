package app.readingclock.widget

/**
 * The tall widget's dp math, from the box the launcher gives.
 *
 * Two size classes: compact (`5×5` grid, ~156dp wide) and roomy (`4×5` grid, ~184dp wide),
 * split at 172dp, where three 48dp targets plus 12dp edges stop fitting. Pure, so it is unit tested.
 */
data class TallDimens(
    val widthDp: Float,
    val heightDp: Float,
    val compact: Boolean,
    val verticalPadding: Float,
    val dial: Float,
    val ringStroke: Float,
    val bookStripMargin: Float,
    val weekBarArea: Float,
    val showWeek: Boolean,
    /** Outer padding of the bottom control row. */
    val controlEdge: Float,
    /** Width of the −step and +step hitboxes (46dp compact, 48dp roomy). */
    val stepHitWidth: Float,
) {
    /** Width of the 7-day strip's drawing area (the widget less its 12dp side margins). */
    val weekWidth: Float get() = (widthDp - 2 * WEEK_MARGIN).coerceAtLeast(7 * BAR_WIDTH)

    /** Minimum width of the bottom row: edges, two step targets, Play/Pause and two 4dp gaps. */
    val controlRowMinWidth: Float get() = 2 * controlEdge + 2 * stepHitWidth + CONTROL + 2 * CONTROL_GAP

    companion object {
        const val COMPACT_BELOW = 172f
        const val HIDE_WEEK_BELOW = 340f

        const val ROW = 48f
        const val CONTROL = 48f
        const val CONTROL_GAP = 4f
        const val WEEK_MARGIN = 12f
        const val BAR_WIDTH = 8f
        const val WEEK_LETTERS = 14f
        const val WEEK_GAP = 4f
        const val MIN_DIAL = 96f
        const val MIN_DIAL_WITH_WEEK = 128f

        fun of(widthDp: Float, heightDp: Float): TallDimens {
            val compact = widthDp < COMPACT_BELOW
            val vPad = if (compact) 10f else 14f
            val specDial = if (compact) 144f else 168f
            val barArea = if (compact) 24f else 30f
            val weekBlock = barArea + WEEK_GAP + WEEK_LETTERS

            // Top row + book strip + controls are fixed; the dial and the 7-day strip flex. The strip
            // stays from 340dp up: the dial gives up a little size first, down to
            // MIN_DIAL_WITH_WEEK; only below that, or below 340dp, does the strip go.
            val fixed = 2 * vPad + ROW + ROW + CONTROL
            val showWeek = heightDp >= HIDE_WEEK_BELOW && heightDp - fixed - weekBlock >= MIN_DIAL_WITH_WEEK
            val room = heightDp - fixed - (if (showWeek) weekBlock else 0f)
            val dial = room.coerceIn(MIN_DIAL, specDial).coerceAtMost(widthDp - 8f).coerceAtLeast(MIN_DIAL)

            return TallDimens(
                widthDp = widthDp,
                heightDp = heightDp,
                compact = compact,
                verticalPadding = vPad,
                dial = dial,
                ringStroke = if (compact) 8f else 9f,
                bookStripMargin = if (compact) 10f else 12f,
                weekBarArea = barArea,
                showWeek = showWeek,
                controlEdge = if (compact) 4f else 12f,
                stepHitWidth = if (compact) 46f else 48f,
            )
        }
    }
}
