package app.readingclock.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val hourMinute = DateTimeFormatter.ofPattern("HH:mm")
private val dayHeader = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val longDay = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val shortDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** "December 2026" */
internal val monthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** "07:45" */
fun formatTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epochMs).atZone(zone).format(hourMinute)

/** "Tue, Dec 15" for a day key. */
fun formatDayHeader(dayKey: String): String = LocalDate.parse(dayKey).format(dayHeader)

/** "Dec 15" for a day key. */
fun formatShortDay(dayKey: String): String = LocalDate.parse(dayKey).format(shortDay)

/** "Dec 15, 2026" for a day key. */
fun formatLongDay(dayKey: String): String = LocalDate.parse(dayKey).format(longDay)

/** One-letter weekday for the bar chart: "W", "T", ... */
fun weekdayLetter(dayKey: String): String =
    LocalDate.parse(dayKey).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.US)

/** "4 AM", "12 PM" */
fun formatHourShort(hour: Int): String = "${if (hour % 12 == 0) 12 else hour % 12} ${if (hour % 24 < 12) "AM" else "PM"}"

/** "4:00 AM", "12:00 AM" */
fun formatHour(hour: Int): String {
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    return "$h12:00 ${if (hour < 12) "AM" else "PM"}"
}
