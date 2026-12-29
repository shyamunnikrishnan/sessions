package app.readingclock.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val time24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val time12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val time12Bare = DateTimeFormatter.ofPattern("h:mm", Locale.US)
private val dayHeader = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val weekday = DateTimeFormatter.ofPattern("EEE d", Locale.US)
private val weekdayName = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val monthShort = DateTimeFormatter.ofPattern("MMM", Locale.US)
private val longDay = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val monthDay = DateTimeFormatter.ofPattern("MMMM d", Locale.US)
private val monthDayYear = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
private val shortDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** "December 2026" */
internal val monthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** Set by the activity from the phone's own setting. */
val LocalHours24 = staticCompositionLocalOf { false }

/** Whether the phone shows times in 24 hours. Every time of day in the app follows it. */
val hours24: Boolean
    @Composable @ReadOnlyComposable get() = LocalHours24.current

/** "07:45", or "7:45 AM" */
fun formatTime(epochMs: Long, hours24: Boolean, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(epochMs).atZone(zone).format(if (hours24) time24 else time12)

/** "07:45 – 08:10", "7:45 – 8:10 AM" or "11:45 AM – 12:10 PM". Without an end: "7:45 AM – now". */
fun formatTimeRange(startMs: Long, endMs: Long?, hours24: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    if (endMs == null) return formatTime(startMs, hours24, zone) + " – now"
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    val sameHalf = start.toLocalDate() == end.toLocalDate() && start.hour / 12 == end.hour / 12
    val first = if (!hours24 && sameHalf) start.format(time12Bare) else formatTime(startMs, hours24, zone)
    return first + " – " + formatTime(endMs, hours24, zone)
}

/** "Tue, Dec 15" for a day key. */
fun formatDayHeader(dayKey: String): String = LocalDate.parse(dayKey).format(dayHeader)

/** "Tue 15" for a day key. */
fun formatWeekday(dayKey: String): String = LocalDate.parse(dayKey).format(weekday)

/** "Tuesday" for a day key. */
fun formatWeekdayName(dayKey: String): String = LocalDate.parse(dayKey).format(weekdayName)

/** "Dec" for a day key. */
fun formatMonthShort(dayKey: String): String = LocalDate.parse(dayKey).format(monthShort)

/** "Dec 15" for a day key. */
fun formatShortDay(dayKey: String): String = LocalDate.parse(dayKey).format(shortDay)

/** "Dec 15, 2026" for a day key. */
fun formatLongDay(dayKey: String): String = LocalDate.parse(dayKey).format(longDay)

/** "Today", "Tomorrow", "February 3", and with the year from half a year on: "August 3, 2027" */
fun formatFinishDay(day: LocalDate, today: LocalDate): String = when {
    day <= today -> "Today"
    day == today.plusDays(1) -> "Tomorrow"
    day < today.plusMonths(6) -> day.format(monthDay)
    else -> day.format(monthDayYear)
}

/** "5 of 7 days", "0 of 1 day" */
fun ofDays(some: Int, days: Int): String = "%,d of %,d %s".format(Locale.US, some, days, if (days == 1) "day" else "days")

/** "4 AM", "12 PM", or "04:00", "12:00" */
fun formatHourShort(hour: Int, hours24: Boolean): String =
    if (hours24) formatHour(hour, true) else "${if (hour % 12 == 0) 12 else hour % 12} ${if (hour % 24 < 12) "AM" else "PM"}"

/** The hour from [hour] on: "9 to 10 PM", "11 AM to 12 PM", or "21:00 to 22:00" */
fun formatHourSpan(hour: Int, hours24: Boolean): String {
    val from = formatHourShort(hour, hours24)
    val to = formatHourShort((hour + 1) % 24, hours24)
    val sameHalf = !hours24 && hour / 12 == (hour + 1) % 24 / 12
    return "${if (sameHalf) from.substringBefore(' ') else from} to $to"
}

/** "4:00 AM", "12:00 AM", or "04:00", "00:00" */
fun formatHour(hour: Int, hours24: Boolean): String {
    if (hours24) return "%02d:00".format(Locale.US, hour % 24)
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    return "$h12:00 ${if (hour < 12) "AM" else "PM"}"
}
