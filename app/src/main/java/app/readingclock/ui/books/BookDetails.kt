package app.readingclock.ui.books

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.data.Settings
import app.readingclock.domain.BookPage
import app.readingclock.domain.BookSummary
import app.readingclock.domain.Durations
import app.readingclock.domain.PaceCourse
import app.readingclock.domain.Projection
import app.readingclock.domain.TimeBasis
import app.readingclock.domain.TimeSpan
import app.readingclock.domain.UsualLine
import app.readingclock.ui.DropMenu
import app.readingclock.ui.Fact
import app.readingclock.ui.Hairline
import app.readingclock.ui.LinkRow
import app.readingclock.ui.MenuText
import app.readingclock.ui.OpenFact
import app.readingclock.ui.RowSwitch
import app.readingclock.ui.Segmented
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushEnd
import app.readingclock.ui.formatFinishDay
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.formatShortDay
import app.readingclock.ui.history.HistoryData
import app.readingclock.ui.sheets.AppSheet
import app.readingclock.ui.sheets.PageField
import app.readingclock.ui.sheets.SheetButtons
import app.readingclock.ui.sheets.SheetTitle
import app.readingclock.ui.sheets.WordCountFact
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val DAY_MS = 86_400_000L

/**
 * Under a book's graph, and closed at first: everything about a book being read that its page leaves
 * out. Each section stands alone and shows only when it has something to say.
 */
@Composable
internal fun BookDetails(
    app: ReadingClockApp, book: Book, page: BookPage, data: HistoryData,
    open: Boolean, onToggle: () -> Unit, onSessions: () -> Unit, onEdit: (toWords: Boolean) -> Unit,
) {
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "arrow")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Details", style = Type.heading, color = tokens.inkPrimary)
        Icon(painterResource(R.drawable.app_ic_chevron_right), null, Modifier.padding(start = 2.dp).size(22.dp).rotate(turn), tint = tokens.inkSecondary)
    }
    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column {
            val usual = page.usualLine(data.settings.usualLine)
            if (usual != null) {
                UsualSpeed(app, usual, page, data)
                Hairline()
            } else if (page.needsWords) {
                LinkRow("At your usual speed", value = "Add a word count") { onEdit(true) }
                Hairline()
            }
            if (page.secondsLeft != null) {
                ReadingTime(app, page, data.settings)
                Hairline()
                FinishBy(page.secondsLeft, LocalDate.parse(data.todayKey))
                Hairline()
            }
            ThisBook(book, page.soFar, onSessions, onEdit)
            page.pace?.let { PaceThroughBook(app, it, page, data.settings) }
        }
    }
    Spacer(Modifier.height(24.dp))
}

/**
 * Switches the line for the usual speed in the graph above on and off, and under its name, while it is on,
 * says which of the two it is: how far the book would be by now, or when it would be finished from here.
 * Both choices are remembered, for every book.
 */
@Composable
private fun UsualSpeed(app: ReadingClockApp, line: UsualLine, page: BookPage, data: HistoryData) {
    val on = data.settings.showUsualSpeed
    val below = LocalDensity.current.fontScale >= 1.3f
    val leads = when (line) {
        UsualLine.SO_FAR -> "Page ${page.graph!!.usualSoFar!!.last().page.roundToInt()}"
        UsualLine.AHEAD -> formatShortDay(page.usualFinish!!.day.toString())
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, role = Role.Switch) { app.appScope.launch { app.prefs.setShowUsualSpeed(it) } }
            .padding(horizontal = 20.dp).padding(top = if (on) 10.dp else 4.dp, bottom = if (on) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("At your usual speed", style = Type.body, color = tokens.inkPrimary)
            if (on && below) UsualLead(leads)
            if (on) {
                val names = page.usualLines.map { if (it == UsualLine.SO_FAR) "So far" else "From today" }
                val shown = page.usualLines.indexOf(line)
                if (names.size > 1) QuietMenu(names, shown, "Choose what the line shows") { app.appScope.launch { app.prefs.setUsualLine(page.usualLines[it]) } }
                else Text(names[shown], style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
        if (on && !below) UsualLead(leads)
        Box(Modifier.padding(start = 12.dp)) { RowSwitch(on) }
    }
}

/** Where the thin line of the graph [leads], after a piece of that line. */
@Composable
private fun UsualLead(leads: String) {
    val grey = tokens.inkSecondary
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 18.dp, height = 2.dp)) {
            drawLine(grey, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx())))
        }
        Text(leads, style = Type.captionMedium, color = grey, modifier = Modifier.padding(start = 8.dp))
    }
}

/** The heading of a section, one step below "Details". */
@Composable
private fun SubHeading(title: String, caption: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodyBold, color = tokens.inkPrimary, modifier = Modifier.semantics { heading() })
            if (caption != null) Text(caption, style = Type.caption, color = tokens.inkSecondary)
        }
        if (action != null) TextAction(action, onAction, Modifier.flushEnd())
    }
}

/** "4h 10m a week" */
internal fun aWeek(seconds: Long?): String = if (seconds == null) "None" else "${Durations.short((seconds + 30) / 60 * 60)} a week"

/**
 * What finish dates go by, for every book: the reading time a week, and under it, quieter, whose it is
 * and over which days, or else that the user picked it. It is remembered, and the first view says so
 * when it isn't the usual.
 */
@Composable
private fun ReadingTime(app: ReadingClockApp, page: BookPage, st: Settings) {
    var typing by remember { mutableStateOf(false) }
    val own = page.basis == TimeBasis.CUSTOM
    val spans = TimeSpan.entries
    val periods = spans.map { it.label.replaceFirstChar(Char::uppercase) } + "My own hours"
    fun pick(basis: TimeBasis = page.basis, span: TimeSpan = st.timeSpan, hours: Int? = st.hoursAWeek) {
        app.appScope.launch { app.prefs.setReadingTime(basis, span, hours) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 2.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Reading time", style = Type.body, color = tokens.inkPrimary, modifier = Modifier.padding(end = 12.dp))
            Text(aWeek(page.weekSeconds), style = Type.bodyBold, color = tokens.inkPrimary)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            // Hours of the user's own belong to no book. Another period brings this back.
            if (!own) QuietMenu(listOf("This book", "All reading"), if (page.basis == TimeBasis.ALL) 1 else 0, "Choose whose reading time") {
                pick(basis = if (it == 1) TimeBasis.ALL else TimeBasis.BOOK)
            }
            QuietMenu(periods, if (own) periods.lastIndex else st.timeSpan.ordinal, "Choose the days") {
                // Hours always ask, so that choosing them again changes them.
                if (it == periods.lastIndex) typing = true else pick(basis = if (own) TimeBasis.BOOK else page.basis, span = spans[it])
            }
        }
    }
    if (typing) HoursSheet(st.hoursAWeek, onSave = { pick(TimeBasis.CUSTOM, hours = it) }, onDismiss = { typing = false })
}

/** A small grey choice under a row's title. Its touch area is 48dp high and reaches up over the title, to keep the two together. */
@Composable
private fun QuietMenu(options: List<String>, chosen: Int, clickLabel: String, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier
            .layout { measurable, constraints ->
                val up = 12.dp.roundToPx()
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
            }
            .heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.DropdownList, onClickLabel = clickLabel) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        MenuText(options[chosen], Type.captionMedium, tokens.inkSecondary) { DropMenu(open, { open = false }, options, chosen = chosen, onPick = onPick) }
    }
}

@Composable
private fun HoursSheet(hours: Int?, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(hours?.toString() ?: "") }
    val typed = text.toIntOrNull()?.takeIf { it in Settings.HOURS_A_WEEK }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Reading time")
        PageField("Hours a week", text, { text = it }, Modifier.focusRequester(focus), digits = 2)
        SheetButtons(onDelete = null, saveLabel = "Save", saveEnabled = typed != null) {
            typed?.let(onSave)
            onDismiss()
        }
    }
}

/** The reading a day that a date of the user's choice would take. Only worked out, never kept. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishBy(secondsLeft: Long, today: LocalDate) {
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    val by = picked?.let(LocalDate::ofEpochDay)
    val aDay = by?.let { Projection.secondsADay(secondsLeft, it, today) }
    LinkRow(
        if (by == null || aDay == null) "Finish by a date" else "Finish by ${formatFinishDay(by, today).let { if (by <= today.plusDays(1)) it.lowercase() else it }}",
        value = when {
            aDay == null -> "Pick"
            aDay > 86_400 -> "Over 24h a day"
            else -> "${Durations.short(aDay)} a day"
        },
    ) { picking = true }
    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (by?.takeIf { it >= today })?.let { it.toEpochDay() * DAY_MS },
            initialDisplayedMonthMillis = (by?.takeIf { it >= today } ?: today).toEpochDay() * DAY_MS,
            yearRange = today.year..today.year + 5,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today.toEpochDay() * DAY_MS
                override fun isSelectableYear(year: Int) = year >= today.year
            },
        )
        val colours = DatePickerDefaults.colors(containerColor = tokens.surface)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(enabled = state.selectedDateMillis != null, onClick = {
                    picked = state.selectedDateMillis?.let { it / DAY_MS }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
            colors = colours,
        ) { DatePicker(state, title = null, headline = null, showModeToggle = false, colors = colours) }
    }
}

/** What the current read has come to so far. */
@Composable
private fun ThisBook(book: Book, soFar: BookSummary?, onSessions: () -> Unit, onEdit: (toWords: Boolean) -> Unit) {
    SubHeading("This book", action = "Edit", onAction = { onEdit(false) })
    Column(Modifier.padding(horizontal = 20.dp)) {
        if (soFar != null) {
            listOfNotNull(
                "Time read" to Durations.short(soFar.seconds),
                if (soFar.sessions > 0) "Sessions" to "${soFar.sessions}" else null,
                soFar.averageSessionSeconds?.let { "Average session" to Durations.short(it) },
                "Started" to formatLongDay(soFar.firstDay),
                soFar.pagesPerHour?.let { "Pages an hour" to "$it" },
            ).forEachIndexed { i, (label, value) ->
                if (i > 0) Hairline()
                if (label == "Sessions") OpenFact(label, value, onSessions) else Fact(label, value)
            }
        }
        WordCountFact(book, line = soFar != null) { onEdit(true) }
    }
}

/** A line through the pace of each part of the book, from pages an hour or words a minute. */
@Composable
private fun PaceThroughBook(app: ReadingClockApp, course: PaceCourse, page: BookPage, st: Settings) {
    val words = page.wordsAPage != null && st.paceInWords
    val unit = if (words) "words a minute" else "pages an hour"
    SubHeading("Pace through the book", "${unit.replaceFirstChar(Char::uppercase)}, every ${course.every} pages")
    if (page.wordsAPage != null) Segmented(
        listOf(false to "Pages", true to "Words"), words, { app.appScope.launch { app.prefs.setPaceInWords(it) } },
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 8.dp),
    )
    val usual = page.usualSpeed.takeIf { words }
    PaceGraph(course, if (words) course.wordsPerMinute(page.wordsAPage!!) else course.perHour, usual, unit)
    if (usual != null) Row(Modifier.padding(horizontal = 20.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) { // the graph says it too
        Box(Modifier.size(width = 18.dp, height = 1.5.dp).background(tokens.inkSecondary))
        Text("Your usual speed: $usual", style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(start = 8.dp))
    }
}
