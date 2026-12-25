package app.readingclock.ui

/**
 * Clock text the way Android's Chronometer shows it, so the app and the widget match:
 * "45:00" under an hour, "1:18:00" from an hour up.
 */
fun formatClock(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000 // whole seconds, truncated, as Chronometer does
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
