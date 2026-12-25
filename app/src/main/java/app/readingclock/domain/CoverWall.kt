package app.readingclock.domain

/**
 * How finished covers are laid out in a shared picture: rows of equal covers in the shape of a book
 * (2:3), filled from the left, from one edge of the space to the other where that can be done. All sizes are in the picture's pixels.
 */
data class CoverWall(
    /** How many covers fit, and how many books are left over for "and 24 more". */
    val shown: Int,
    val more: Int,
    val columns: Int,
    val rows: Int,
    val coverWidth: Int,
    val gap: Int,
) {
    val coverHeight: Int get() = heightOf(coverWidth)
    val width: Int get() = columns * coverWidth + (columns - 1) * gap
    val height: Int get() = rows * coverHeight + (rows - 1) * gap

    /** The left and top edge of cover [index], from the wall's own corner. */
    fun left(index: Int): Int = index % columns * (coverWidth + gap)
    fun top(index: Int): Int = index / columns * (coverHeight + gap)

    companion object {
        /** Narrower than this, a cover is only a speck when the picture is seen in a chat. */
        const val MIN_COVER = 76

        private const val GAP = 14
        /** Between small covers, where the usual gap would look wide. */
        private const val SMALL_GAP = 10
        private const val SMALL_COVER = 120
        /** How much smaller, at most, covers get to fill the width. */
        private const val WORTH_FILLING = 0.7

        private fun heightOf(width: Int) = width * 3 / 2

        /**
         * The wall for [count] books in a space of [width] by [height]. Only when they don't all fit
         * at [MIN_COVER] are some left out, and then [moreLine] of the height is kept free for saying so.
         */
        fun fit(count: Int, width: Int, height: Int, moreLine: Int): CoverWall {
            require(count > 0)
            whole(count, width, height)?.let { return it }
            val room = height - moreLine
            // The most columns that keep the smallest size; then as many full rows as there is room for.
            val columns = ((width + SMALL_GAP) / (MIN_COVER + SMALL_GAP)).coerceAtLeast(1)
            val cover = (width - (columns - 1) * SMALL_GAP) / columns
            val rows = ((room + SMALL_GAP) / (heightOf(cover) + SMALL_GAP)).coerceAtLeast(1)
            // A wall that is only just too small for every book can have room for them all here.
            val shown = minOf(count, columns * rows)
            return CoverWall(shown, count - shown, columns, (shown + columns - 1) / columns, cover, SMALL_GAP)
        }

        private fun whole(count: Int, width: Int, height: Int): CoverWall? {
            val usual = best(count, width, height, GAP)
            val best = if (usual.coverWidth >= SMALL_COVER) usual else best(count, width, height, SMALL_GAP)
            return best.takeIf { it.coverWidth >= MIN_COVER }
        }

        /**
         * Among the numbers of columns that fill the width and leave the last row at least half full, the one with
         * the largest covers. When that makes them much smaller than they could be, simply the largest covers.
         */
        private fun best(count: Int, width: Int, height: Int, gap: Int): CoverWall {
            val all = (1..count).map { columns ->
                val rows = (count + columns - 1) / columns
                val wide = (width - (columns - 1) * gap) / columns
                val high = (height - (rows - 1) * gap) / rows * 2 / 3
                CoverWall(count, 0, columns, rows, minOf(wide, high), gap)
            }
            // Of equal ones the first, with the fewest columns, which leaves the fewest holes.
            val largest = all.maxBy { it.coverWidth }
            return all.filter { wall ->
                val lastRow = count - (wall.rows - 1) * wall.columns
                // Whole pixels leave up to one a column over.
                width - wall.width < wall.columns && lastRow * 2 >= wall.columns && wall.coverWidth >= maxOf(largest.coverWidth * WORTH_FILLING, MIN_COVER.toDouble())
            }.maxByOrNull { it.coverWidth } ?: largest
        }
    }
}

/** A row of figures side by side: how much smaller than designed they have to be, and the space between them. */
data class FactRow(val scale: Float, val gap: Float) {
    companion object {
        /** [widths] are those at full size. They spread out up to [maxGap], and shrink rather than come closer than [minGap]. */
        fun fit(widths: List<Float>, width: Float, minGap: Float, maxGap: Float): FactRow {
            val gaps = widths.size - 1
            val sum = widths.sum()
            if (gaps < 1) return FactRow(if (sum > width) width / sum else 1f, 0f)
            val room = width - gaps * minGap
            return if (sum > room) FactRow(room / sum, minGap) else FactRow(1f, minOf(maxGap, (width - sum) / gaps))
        }
    }
}
