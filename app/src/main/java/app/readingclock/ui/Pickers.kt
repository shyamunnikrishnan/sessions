package app.readingclock.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private const val DAY_MS = 86_400_000L

/** A calendar to pick one of [days] from. It opens on [chosen], or on the month of [near] with nothing picked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPicker(chosen: LocalDate?, days: ClosedRange<LocalDate>, near: LocalDate = chosen ?: days.start, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = chosen?.takeIf { it in days }?.let { it.toEpochDay() * DAY_MS },
        initialDisplayedMonthMillis = near.coerceIn(days).toEpochDay() * DAY_MS,
        yearRange = days.start.year..days.endInclusive.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = LocalDate.ofEpochDay(Math.floorDiv(utcTimeMillis, DAY_MS)) in days
            override fun isSelectableYear(year: Int) = year in days.start.year..days.endInclusive.year
        },
    )
    val colours = DatePickerDefaults.colors(containerColor = tokens.surface)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        colors = colours,
    ) { DatePicker(state, title = null, headline = null, showModeToggle = false, colors = colours) }
}

/** A clock face, or fields to type in, for the time of day of [epochMs]. Large text leaves no room for the face. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeOfDayPicker(title: String, epochMs: Long, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val t = tokens
    val shown = remember { Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()) }
    val state = rememberTimePickerState(shown.hour, shown.minute, is24Hour = hours24)
    val roomForFace = LocalDensity.current.fontScale < 1.3f && LocalConfiguration.current.screenHeightDp.dp >= TimePickerDialogDefaults.MinHeightForTimePicker
    var mode by remember { mutableStateOf(if (roomForFace) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input) }
    val colours = TimePickerDefaults.colors(
        clockDialColor = t.surfaceElevated, clockDialSelectedContentColor = t.onAccent, clockDialUnselectedContentColor = t.inkPrimary, selectorColor = t.accent,
        periodSelectorBorderColor = t.tickMark, periodSelectorSelectedContainerColor = t.accent, periodSelectorUnselectedContainerColor = t.surface,
        periodSelectorSelectedContentColor = t.onAccent, periodSelectorUnselectedContentColor = t.inkSecondary,
        timeSelectorSelectedContainerColor = t.accent, timeSelectorUnselectedContainerColor = t.surfaceElevated,
        timeSelectorSelectedContentColor = t.onAccent, timeSelectorUnselectedContentColor = t.inkPrimary,
    )
    // The dialog mixes some of the accent into its background, which turns the whole of it brown or pink.
    MaterialTheme(MaterialTheme.colorScheme.copy(surfaceTint = t.surface)) { TimePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onPick(LocalTime.of(state.hour, state.minute))
                onDismiss()
            }) { Text("OK") }
        },
        title = { Text(title, style = Type.heading, color = t.inkPrimary, modifier = Modifier.padding(bottom = 16.dp)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modeToggleButton = if (!roomForFace) null else {
            {
                TimePickerDialogDefaults.DisplayModeToggle(
                    onDisplayModeChange = { mode = if (mode == TimePickerDisplayMode.Picker) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker },
                    displayMode = mode,
                )
            }
        },
        containerColor = t.surface,
    ) { if (mode == TimePickerDisplayMode.Picker) TimePicker(state, colors = colours) else TimeInput(state, colors = colours) } }
}
