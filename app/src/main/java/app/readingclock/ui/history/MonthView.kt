package app.readingclock.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.readingclock.domain.DayStat
import app.readingclock.domain.LongHistory
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** The first day of the week in the phone's region (or its regional preference). */
internal fun firstDayOfWeek(locale: Locale): DayOfWeek {
    val sundayFirst = android.icu.util.Calendar.getInstance(locale).firstDayOfWeek // Sunday = 1
    return DayOfWeek.SUNDAY.plus((sundayFirst - 1).toLong())
}

/**
 * A month as a calendar, each day shaded by how much was read. The shade is never the only sign:
 * a dot marks a met goal, and every cell says its time to a screen reader and when tapped.
 */
@Composable
internal fun MonthCalendar(
    month: YearMonth,
    days: List<DayStat>,
    todayKey: String,
    weekStart: DayOfWeek,
    selected: String?,
    onSelect: (String) -> Unit,
) {
    val t = tokens
    val weeks = remember(month, weekStart) { LongHistory.calendar(month, weekStart) }
    val shades = remember(days) { LongHistory.shades(days) }
    val stats = remember(days) { days.associateBy { it.dayKey } }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (0L..6L).forEach { i ->
                Text(
                    weekStart.plus(i).getDisplayName(TextStyle.NARROW, Locale.US),
                    style = Type.caption, color = t.inkSecondary, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(bottom = 2.dp),
                )
            }
        }
        weeks.forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { key ->
                    val cell = Modifier.weight(1f).aspectRatio(1f)
                    if (key == null) {
                        Box(cell)
                    } else {
                        DayCell(key, stats[key], shades[key] ?: 0f, key == todayKey, key == selected, cell) { onSelect(key) }
                    }
                }
            }
        }
        if (days.any { it.met }) {
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(t.inkSecondary))
                Text("Goal met", style = Type.caption, color = t.inkSecondary, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** [stat] is null for a day still to come: just its number, and not tappable. */
@Composable
private fun DayCell(
    dayKey: String,
    stat: DayStat?,
    shade: Float,
    isToday: Boolean,
    isSelected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val t = tokens
    val shape = RoundedCornerShape(8.dp)
    val number = LocalDate.parse(dayKey).dayOfMonth.toString()
    if (stat == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(number, style = Type.caption, color = t.inkSecondary.copy(alpha = 0.6f), maxLines = 1, softWrap = false)
        }
        return
    }
    val fill = lerp(t.ringTrack, t.accent, shade)
    val ink = listOf(t.inkPrimary, t.onAccent).maxBy { contrast(it, fill) }
    Box(
        modifier
            .clip(shape)
            .background(fill)
            .then(
                when {
                    isSelected -> Modifier.border(2.dp, t.inkPrimary, shape)
                    isToday -> Modifier.border(1.dp, t.inkSecondary, shape)
                    else -> Modifier
                },
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = (if (isToday) "Today, " else "") + describeDay(stat)
                selected = isSelected
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            number,
            style = if (isToday) Type.captionBold else Type.caption,
            color = ink, maxLines = 1, softWrap = false,
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (stat.met) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(5.dp).clip(CircleShape).background(ink))
        }
    }
}

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return maxOf(x, y) / minOf(x, y)
}
