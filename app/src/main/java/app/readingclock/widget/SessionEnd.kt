package app.readingclock.widget

/** When a change may have been lost because a Glance session was ending. See [HomeWidgetsRefresher.onSessionEnd]. */
object SessionEnd {
    /** A change this shortly before the end may not have been drawn yet. */
    const val MARGIN_MS = 2_000L

    /** Both in elapsed real time. Changes after the end count too: Glance may still have taken the session for running. */
    fun mayHaveMissed(changedAtMs: Long, endedAtMs: Long): Boolean = changedAtMs >= endedAtMs - MARGIN_MS
}
