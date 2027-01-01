package app.readingclock.domain

/** The lines under the time left in a book. */
data class GoingBy(
    /** Why there is no finish date, unless [line] says so itself. */
    val noDate: String?,
    /** What the finish date goes by. It leads to where that is chosen. */
    val line: String,
) {
    companion object {
        /** [week] is the reading time a week as it is written elsewhere, for hours the user picked. */
        fun of(basis: TimeBasis, span: TimeSpan, noDate: NoDate?, week: String): GoingBy = GoingBy(
            noDate = when (noDate) {
                NoDate.NOT_STARTED -> "Not started"
                NoDate.FAR_OFF -> "More than a year away"
                NoDate.NOT_RECENT, null -> null
            },
            line = when {
                // Names the days already.
                noDate == NoDate.NOT_RECENT -> "Nothing read in the ${span.label}"
                basis == TimeBasis.BOOK -> "Going by the ${span.label}"
                basis == TimeBasis.ALL -> "Going by all reading, ${span.label}"
                else -> "Going by $week"
            },
        )
    }
}
