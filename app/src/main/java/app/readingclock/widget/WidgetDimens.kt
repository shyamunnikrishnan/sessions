package app.readingclock.widget

import kotlin.math.floor

/*
 * The dp math of the small, wide and large widgets, from the box the launcher gives and the phone's
 * text size. The tall one has its own, from the spec (TallDimens). Pure, so it is unit tested.
 */

/** The dial's measures by its size, for every widget. */
object DialDimens {
    const val MAX = 200f

    fun stroke(dial: Float): Float = when {
        dial < 120f -> 7f
        dial < 156f -> 8f
        else -> 9f
    }

    /** 25–29sp, or 20–24sp for long strings, growing with the dial; past the tall widget's 168dp in proportion. */
    fun digitSp(dial: Float, long: Boolean): Float {
        val t = ((dial - 144f) / 24f).coerceIn(0f, 1f)
        return (if (long) 20f + 4f * t else 25f + 4f * t) * (dial / 168f).coerceAtLeast(1f)
    }

    /** The widest the digits may be: inside the ticks, with a little air. */
    fun digitWidth(dial: Float, stroke: Float): Float = dial - 2 * stroke - 2 * (3f + 7f) - 8f
}

/** −step, Play/Pause and +step in a row of a given width. */
object ControlDimens {
    const val HEIGHT = TallDimens.CONTROL
    const val GAP = TallDimens.CONTROL_GAP

    /** Three 48dp targets and the gaps between them. */
    const val MIN_WIDTH = 3 * 48f + 2 * GAP
    private const val MAX_STEP = 64f

    /** The ± targets take what room there is, so their labels can grow with the text size. */
    fun stepWidth(rowWidth: Float): Float = ((rowWidth - HEIGHT - 2 * GAP) / 2).coerceIn(48f, MAX_STEP)
}

object TextFit {
    /** Height of a title line over its text size. Generous: Malayalam lines are taller than Latin ones. */
    const val TITLE_LINE = 1.5f

    /** The same for the short lines in the system font. */
    const val LINE = 1.35f

    /** How many title lines fit in [height]: 1 to 3. */
    fun titleLines(height: Float, textSize: Float): Int =
        floor((height / (textSize * TITLE_LINE)).coerceIn(1f, 3f)).toInt()
}

/** 2×2: the ring and one button, under it or, when that gives a larger ring, beside it. */
data class SmallDimens(val dial: Float, val sideBySide: Boolean) {
    companion object {
        const val PADDING = 10f
        const val GAP = 8f
        const val BUTTON = 48f
        const val MIN_DIAL = 40f

        fun of(width: Float, height: Float): SmallDimens {
            val w = width - 2 * PADDING
            val h = height - 2 * PADDING
            val under = minOf(w, h - BUTTON - GAP)
            val beside = minOf(h, w - BUTTON - GAP)
            return SmallDimens(maxOf(under, beside).coerceIn(MIN_DIAL, DialDimens.MAX), sideBySide = beside > under)
        }
    }
}

/** 4×2: the dial on the left; the book over the controls on the right. */
data class WideDimens(
    val padding: Float,
    val dial: Float,
    /** Width of the right side. */
    val side: Float,
    val bookHeight: Float,
    val titleLines: Int,
) {
    val stepWidth: Float get() = ControlDimens.stepWidth(side)

    companion object {
        /** Between the dial and the right side. */
        const val GAP = 12f

        /** Right of the controls, whose pills are narrower than their targets. */
        const val EDGE = 8f

        /** Between the book and the controls. */
        const val ROW_GAP = 8f
        const val TITLE_SP = 14f
        const val MIN_DIAL = 72f
        private const val MAX_BOOK = 80f

        fun of(width: Float, height: Float, fontScale: Float): WideDimens {
            val pad = if (height < 160f) 10f else 12f
            val inner = height - 2 * pad
            val dial = minOf(inner, width - pad - GAP - ControlDimens.MIN_WIDTH - EDGE).coerceIn(MIN_DIAL, DialDimens.MAX)
            val book = (inner - ROW_GAP - ControlDimens.HEIGHT).coerceIn(40f, MAX_BOOK)
            return WideDimens(
                padding = pad,
                dial = dial,
                side = width - pad - dial - GAP - EDGE,
                bookHeight = book,
                titleLines = TextFit.titleLines(book, TITLE_SP * fontScale),
            )
        }
    }
}

/** 4×4: dial and controls on top, then the book with its cover, then the last 7 days. */
data class LargeDimens(
    val padding: Float,
    val dial: Float,
    /** Width of the column right of the dial. */
    val side: Float,
    /** Height of the book's row, and of its 2:3 cover. */
    val book: Float,
    val weekBarArea: Float,
    val weekWidth: Float,
    val showWeek: Boolean,
    /** The phone's text size, or less where the book's row can't hold it. */
    val textScale: Float,
) {
    val stepWidth: Float get() = ControlDimens.stepWidth(side)
    val coverWidth: Float get() = book * 2 / 3

    /** Title lines beside the cover, over [details] lines for page and time left. */
    fun titleLines(details: Int): Int =
        TextFit.titleLines(book - details * DETAIL_SP * textScale * TextFit.LINE, TITLE_SP * textScale)

    companion object {
        const val GAP = 12f
        const val EDGE = 8f
        const val TITLE_SP = 16f
        const val DETAIL_SP = 13f
        const val MAX_BOOK = 120f
        const val MIN_BOOK = 64f
        const val MIN_DIAL = 72f

        /** The 7-day strip goes when it would leave less than this for the dial. */
        const val MIN_DIAL_WITH_WEEK = 96f

        /** A title line, the page and the time left, at the normal text size. */
        const val TEXT_HEIGHT = TITLE_SP * TextFit.TITLE_LINE + 2 * DETAIL_SP * TextFit.LINE

        fun of(width: Float, height: Float, fontScale: Float): LargeDimens {
            val compact = width < 340f || height < 380f
            val pad = if (compact) 12f else 14f
            val barArea = if (compact) 24f else 30f
            val week = barArea + TallDimens.WEEK_GAP + maxOf(TallDimens.WEEK_LETTERS, 10f * TextFit.LINE * fontScale)

            val inner = height - 2 * pad
            val showWeek = inner - week - 2 * GAP - MIN_BOOK >= MIN_DIAL_WITH_WEEK
            val room = inner - GAP - (if (showWeek) week + GAP else 0f)
            // The dial comes first, but the book keeps enough for its text.
            val dialMax = minOf(width - pad - GAP - ControlDimens.MIN_WIDTH - EDGE, DialDimens.MAX)
            val bookMin = (TEXT_HEIGHT * fontScale).coerceIn(MIN_BOOK, MAX_BOOK).coerceAtMost((room - MIN_DIAL_WITH_WEEK).coerceAtLeast(MIN_BOOK))
            val book = (room - dialMax).coerceIn(bookMin, MAX_BOOK)
            val dial = minOf(dialMax, room - book).coerceAtLeast(MIN_DIAL)

            return LargeDimens(
                padding = pad,
                dial = dial,
                side = width - pad - dial - GAP - EDGE,
                book = book,
                weekBarArea = barArea,
                weekWidth = width - 2 * pad,
                showWeek = showWeek,
                textScale = minOf(fontScale, book / TEXT_HEIGHT),
            )
        }
    }
}
