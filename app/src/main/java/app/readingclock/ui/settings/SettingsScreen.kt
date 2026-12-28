package app.readingclock.ui.settings

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.readingclock.ReadingClockApp
import app.readingclock.data.AutoBackupState
import app.readingclock.data.Backup
import app.readingclock.data.BackupException
import app.readingclock.data.Portability
import app.readingclock.data.Settings
import app.readingclock.data.ThemeMode
import app.readingclock.domain.Accent
import app.readingclock.domain.AccentSource
import app.readingclock.domain.BackupFailure
import app.readingclock.domain.Durations
import app.readingclock.domain.GoodreadsImport
import app.readingclock.domain.PaceFrom
import app.readingclock.domain.QuietStatus
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.Rgb
import app.readingclock.ui.ChoiceRow
import app.readingclock.ui.ColourChoices
import app.readingclock.ui.DropMenu
import app.readingclock.ui.Hairline
import app.readingclock.ui.LinkRow
import app.readingclock.ui.Segmented
import app.readingclock.ui.SwitchRow
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatHour
import app.readingclock.ui.formatTime
import app.readingclock.ui.hours24
import app.readingclock.ui.openWebPage
import app.readingclock.ui.sheets.AppSheet
import app.readingclock.ui.sheets.PageField
import app.readingclock.ui.sheets.SheetButtons
import app.readingclock.ui.sheets.SheetTitle
import app.readingclock.ui.sheets.clockChange
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.workedOutSpeed
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val MIN_GOAL_MIN = 30
private const val MAX_GOAL_MIN = 240
private const val GOAL_STEP_MIN = 15
private const val RELEASES = "https://github.com/shyamunnikrishnan/sessions/releases"

/** Rows have less room above and below their text than a [Group] has. This makes up for it next to a line. */
private val ROW_EDGE = 6.dp

/** Where Settings can be opened: at its beginning, or at the section in place [index] of the list. */
enum class SettingsPlace(internal val index: Int) { TOP(0), READING_SPEED(6), DATA(7) }

/**
 * Settings:
 * no goal chime, no long-session check-in, no Quick Settings tile. Backup and restore came with the 0.7 plan.
 *
 * [startAt] is for messages that lead here: about a backup, and about the reading speed.
 */
@Composable
fun SettingsScreen(app: ReadingClockApp, showMessage: (String) -> Unit, modifier: Modifier = Modifier, startAt: SettingsPlace = SettingsPlace.TOP) {
    val t = tokens
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by app.prefs.settings.collectAsState(initial = null)
    val autoBackup by app.prefs.autoBackup.collectAsState(initial = null)
    val listState = rememberLazyListState(startAt.index)
    val speedRow = remember { BringIntoViewRequester() }
    LaunchedEffect(startAt, settings != null && autoBackup != null) {
        if (startAt != SettingsPlace.READING_SPEED || settings == null || autoBackup == null) return@LaunchedEffect
        // Also when Settings was open already. The row is a few below the start of its section.
        listState.scrollToItem(startAt.index)
        withFrameNanos {}
        speedRow.bringIntoView()
    }
    val st = settings ?: return
    val auto = autoBackup ?: return

    val goalSeconds = st.goalSeconds
    var dragging by remember { mutableStateOf<Float?>(null) }
    var exactAllowed by remember { mutableStateOf(false) }
    // Counts the moments when Do Not Disturb access or the app's rule may have changed.
    var quietChecks by remember { mutableIntStateOf(0) }
    val quiet = remember(st.quietWhileReading, quietChecks) { app.quiet.status(st.quietWhileReading) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            exactAllowed = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
            quietChecks++
            app.timerEffects.refresh() // the goal alarm may switch between exact and inexact; Do Not Disturb access may be new
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = try {
                app.portability.importGoodreads(uri).message.also { app.pageLookup.start() }
            } catch (e: GoodreadsImport.FormatException) {
                e.message ?: "Couldn't read that file"
            } catch (e: Exception) {
                "Couldn't read that file"
            }
            showMessage(message)
        }
    }

    var editingTimeLeft by remember { mutableStateOf(false) }
    if (editingTimeLeft) TimeLeftSheet(
        st.timeLeftAfterMinutes,
        onSave = { app.appScope.launch { app.prefs.setTimeLeftAfterMinutes(it); app.timerEffects.refresh() } },
        onDismiss = { editingTimeLeft = false },
    )

    /** Null until it is worked out, and while there are too few books to do so. */
    val workedOut by remember { workedOutSpeed(app) }.collectAsState(initial = null)
    var editingSpeed by remember { mutableStateOf(false) }
    fun setSpeed(typed: Int?, own: Boolean) = app.appScope.launch { app.prefs.setReadingSpeed(typed, own) }
    if (editingSpeed) SpeedSheet(
        st.readingSpeed, standIn = workedOut == null,
        // Typed while there was nothing else, it stays a stand-in for the figure from the books.
        onSave = { setSpeed(it, own = workedOut != null) },
        onDismiss = { editingSpeed = false },
    )

    fun setQuiet(on: Boolean) {
        app.appScope.launch {
            app.prefs.setQuietWhileReading(on)
            if (on) app.quiet.switchedOn() else app.quiet.sync()
            app.timerEffects.refresh()
            quietChecks++
        }
    }

    var askingQuiet by rememberSaveable { mutableStateOf(false) }
    if (askingQuiet) QuietAccessSheet(
        onOpen = {
            askingQuiet = false
            setQuiet(true) // takes effect once access is given
            if (!openDndAccess(context)) showMessage("Couldn't open the phone's settings")
        },
        onCancel = { askingQuiet = false; setQuiet(false) },
        onDismiss = { askingQuiet = false },
    )

    val backup = app.portability.backup
    // One backup or restore at a time. They run in the app's scope, so leaving Settings never cuts one short.
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Backup.Pending?>(null) }

    fun runBackup(failure: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        app.appScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                showMessage(e.message ?: failure)
            } catch (e: Exception) {
                showMessage(failure)
            } finally {
                busy = false
            }
        }
    }

    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runBackup("Couldn't save the backup") {
            val saved = backup.save(uri)
            showMessage("Backup saved · ${describe(saved.holds)}")
        }
    }
    val backupOpener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runBackup("Couldn't read that file") { pending = backup.open(uri) }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runBackup("Couldn't use that folder") {
            showMessage(if (app.portability.autoBackup.turnOn(uri)) "Automatic backup is on" else "Couldn't save the backup")
        }
    }

    pending?.let { p ->
        RestoreSheet(
            p,
            onDismiss = { pending = null; if (!busy) backup.discard() },
            onConfirm = {
                pending = null
                runBackup("Couldn't restore. Nothing was changed.") {
                    backup.restore(p)
                    showMessage("Restored ${describe(p.holds)}")
                    app.timerEffects.refresh()
                }
            },
        )
    }

    fun share(kind: Portability.Kind) = scope.launch {
        try {
            context.startActivity(app.portability.shareIntent(kind))
        } catch (e: Exception) {
            showMessage("Couldn't export: ${e.message}")
        }
    }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = Type.title, color = t.inkPrimary)
            }
        }

        item {
            SwitchRow(
                title = "Daily goal",
                caption = null,
                checked = st.goalEnabled,
            ) { on -> app.clockChange { setGoalEnabled(on) } }
            if (st.goalEnabled) Group("Time per day", value = Durations.short(((dragging?.toLong() ?: (goalSeconds / 60)) * 60))) {
                Slider(
                    value = dragging ?: (goalSeconds / 60f),
                    onValueChange = { dragging = (Math.round(it / GOAL_STEP_MIN) * GOAL_STEP_MIN).toFloat() },
                    onValueChangeFinished = {
                        val minutes = dragging?.toLong() ?: return@Slider
                        app.clockChange { setGoal(minutes * 60) }.invokeOnCompletion { dragging = null }
                    },
                    valueRange = MIN_GOAL_MIN.toFloat()..MAX_GOAL_MIN.toFloat(),
                    steps = (MAX_GOAL_MIN - MIN_GOAL_MIN) / GOAL_STEP_MIN - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = t.accent, activeTrackColor = t.accent, inactiveTrackColor = t.ringTrack,
                        activeTickColor = t.onAccent.copy(alpha = 0.4f), inactiveTickColor = t.tickMark,
                    ),
                )
                Caption("Past days keep their goal.")
            }
            if (st.goalEnabled) Group("Main number") {
                Segmented(
                    listOf(false to "Time left", true to "Time read"),
                    st.countUp,
                    { up -> app.clockChange { setCountUp(up) } },
                    Modifier.fillMaxWidth(),
                )
            }
            Hairline()
        }

        item {
            Group("Day resets at", value = formatHour(st.resetHour, hours24)) {
                Segmented(
                    (0..5).map { it to if (it == 0 && !hours24) "12" else "$it" },
                    st.resetHour,
                    { h -> app.clockChange { setResetHour(h) } },
                    Modifier.fillMaxWidth(),
                )
                Caption("Reading before this hour counts for the day before.")
            }
            Hairline()
        }

        item {
            Group("Quick-adjust step") {
                Segmented(
                    listOf(30L to "30s", 60L to "1m", 300L to "5m", 600L to "10m"),
                    st.stepSeconds,
                    { s -> app.clockChange { setStepSeconds(s) } },
                    Modifier.fillMaxWidth(),
                )
            }
            Hairline()
        }

        item {
            // "More options" has room of its own under its text.
            Group("Appearance", bottom = 4.dp) {
                Segmented(
                    listOf(ThemeMode.SYSTEM to "System", ThemeMode.DARK to "Dark", ThemeMode.LIGHT to "Light"),
                    st.theme,
                    { mode -> scope.launch { app.prefs.setTheme(mode); app.timerEffects.refresh() } },
                    Modifier.fillMaxWidth(),
                )
                AccentChoice(st) { source, color ->
                    app.appScope.launch { app.prefs.setAccent(source, color); app.timerEffects.refresh() }
                }
            }
            Hairline()
        }

        item {
            Spacer(Modifier.height(ROW_EDGE))
            SwitchRow(
                title = "Notification while reading",
                caption = null,
                checked = st.ongoingNotification,
            ) { on -> scope.launch { app.prefs.setOngoingNotification(on); app.timerEffects.refresh() } }
            SwitchRow(
                title = "Quiet while reading",
                caption = when (quiet) {
                    QuietStatus.OFF, QuietStatus.WORKING -> "Do Not Disturb while the clock runs"
                    QuietStatus.NEEDS_ACCESS -> "Not working · Sessions needs Do Not Disturb access"
                    QuietStatus.RULE_DISABLED -> "Not working · Sessions is off in the phone's Do Not Disturb settings"
                },
                checked = quiet == QuietStatus.WORKING,
            ) { on -> if (on && !app.quiet.hasAccess()) askingQuiet = true else setQuiet(on) }
            // Only the turn from time left to overtime needs one.
            if (st.goalEnabled && !st.countUp) LinkRow(
                title = "Exact alarms",
                caption = if (exactAllowed) "Allowed" else "Not allowed · overtime can show up to 10 minutes late",
            ) {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                )
            }
            Hairline(Modifier.padding(top = ROW_EDGE))
        }

        item {
            Text("Books", style = Type.heading, color = t.inkPrimary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp))
            SwitchRow(
                title = "Ask for my page when I stop",
                caption = null,
                checked = st.pagePrompt,
            ) { on -> scope.launch { app.prefs.setPagePrompt(on) } }
            SwitchRow(
                title = "Time left in book",
                caption = null,
                checked = st.timeLeftEnabled,
            ) { on -> scope.launch { app.prefs.setTimeLeftEnabled(on); app.timerEffects.refresh() } }
            if (st.timeLeftEnabled) LinkRow(
                title = "Show time left after",
                caption = "Needs the total pages and the page you're on",
                value = Durations.short(st.timeLeftAfterMinutes * 60L),
            ) { editingTimeLeft = true }
            Group("Pace from", value = st.paceFrom.pages?.let { "Last $it pages" } ?: "All pages", bottom = 8.dp) {
                Segmented(
                    PaceFrom.entries.map { it to (it.pages?.toString() ?: "All") },
                    st.paceFrom,
                    { from -> scope.launch { app.prefs.setPaceFrom(from); app.timerEffects.refresh() } },
                    Modifier.fillMaxWidth(),
                )
            }
            val fromBooks = workedOut?.let { "From your books · ${it.wordsPerMinute}" }
            Box(Modifier.bringIntoViewRequester(speedRow)) {
                if (fromBooks == null) LinkRow("Reading speed", "Words a minute", st.readingSpeed?.toString() ?: "Not set") { editingSpeed = true }
                else {
                    val mine = "My own" + st.readingSpeed?.let { " · $it" }.orEmpty()
                    val own = st.ownReadingSpeed && st.readingSpeed != null
                    var choosing by remember { mutableStateOf(false) }
                    LinkRow(
                        "Reading speed", "Words a minute", if (own) mine else fromBooks,
                        menu = {
                            DropMenu(choosing, { choosing = false }, listOf(fromBooks, mine), chosen = if (own) 1 else 0) {
                                if (it == 0) setSpeed(st.readingSpeed, own = false) else editingSpeed = true
                            }
                        },
                    ) { choosing = true }
                }
            }
            Hairline(Modifier.padding(top = ROW_EDGE))
        }

        item {
            Text("Data", style = Type.heading, color = t.inkPrimary, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp))
            LinkRow("Save a backup", "Books, history, covers and settings") {
                if (!busy) backupSaver.launch(backup.suggestedName())
            }
            LinkRow("Restore a backup", "Replaces everything in the app") {
                // Any type: some file apps don't label a zip as one. The file is checked before anything changes.
                if (!busy) backupOpener.launch(arrayOf("*/*"))
            }
            SwitchRow(
                title = "Automatic backup",
                caption = if (auto.folder == null) "About once a week, to a folder you choose"
                else "About once a week. The newest 4 are kept.",
                checked = auto.folder != null,
            ) { on ->
                if (busy) return@SwitchRow
                if (on) folderPicker.launch(null) else runBackup("Couldn't turn it off") { app.portability.autoBackup.turnOff() }
            }
            auto.folder?.let { folder ->
                LinkRow("Backup folder", folderCaption(auto, hours24)) { if (!busy) folderPicker.launch(Uri.parse(folder)) }
                if (auto.failure != null) LinkRow("Try the backup again") {
                    runBackup("Couldn't save the backup") {
                        showMessage(if (app.portability.autoBackup.run()) "Automatic backup is working again" else "Couldn't save the backup")
                    }
                }
            }
            LinkRow("Export days as CSV") { share(Portability.Kind.PER_DAY) }
            LinkRow("Export sessions as CSV") { share(Portability.Kind.PER_SESSION) }
            LinkRow("Copy daily summary") {
                scope.launch { app.portability.copyPerDayText(); showMessage("Daily summary copied") }
            }
            LinkRow("Import from Goodreads", "Your currently-reading shelf, from a library export") {
                importer.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
            }
        }

        item {
            // Where new versions come out. The app never looks for one by itself.
            val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "open its releases") {
                    if (!openWebPage(context, RELEASES)) showMessage("Nothing on this phone can open the page")
                }.padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text("Sessions $version", style = Type.caption, color = t.inkSecondary) }
        }
    }
}

/** Why the phone's settings are about to open. "Not now" also forgets a switch that came with a backup. */
@Composable
private fun QuietAccessSheet(onOpen: () -> Unit, onCancel: () -> Unit, onDismiss: () -> Unit) {
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Allow Do Not Disturb access")
        Text(
            "Sessions needs it to keep the phone quiet while you read.",
            style = Type.body, color = tokens.inkSecondary,
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextAction("Not now", onCancel, Modifier.flushStart())
            Spacer(Modifier.weight(1f))
            Button(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Open settings", style = Type.bodyMedium)
            }
        }
    }
}

/** The app's own page for this access where the phone has one, else the list of all apps. */
private fun openDndAccess(context: Context): Boolean {
    val pages = listOf(
        Intent("android.settings.NOTIFICATION_POLICY_ACCESS_DETAIL_SETTINGS", Uri.parse("package:${context.packageName}")),
        Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
    )
    return pages.any { runCatching { context.startActivity(it) }.isSuccess }
}

/** One colour for the whole app, or one that follows the current book. */
@Composable
private fun AccentChoice(st: Settings, onChange: (AccentSource, String?) -> Unit) {
    val ground = tokens.ground
    val orange = Rgb.hex(Accent.ORANGE.dark)
    val followsBook = st.accentSource == AccentSource.COVER
    val color = st.accentColor?.takeIf { st.accentSource != AccentSource.ORANGE } ?: orange
    fun pick(hex: String) = if (hex == orange) onChange(AccentSource.ORANGE, null) else onChange(AccentSource.OWN, hex)

    Text("Accent colour", style = Type.body, color = tokens.inkPrimary, modifier = Modifier.padding(top = 24.dp, bottom = 10.dp))
    Column(Modifier.selectableGroup()) {
        ChoiceRow(followsBook, "From the book", "The colour you picked, or its cover's") { onChange(AccentSource.COVER, st.accentColor) }
        ChoiceRow(!followsBook, "One colour", "For every book") { if (followsBook) pick(color) }
    }
    ColourChoices(
        Accent.choices, Accent.moreChoices, color, earlier = st.accentColor, active = !followsBook,
        shown = { hex -> Rgb.hex((if (hex == orange) Accent.ORANGE else Accent.of(Rgb.parse(hex)!!)).on(ground)) },
        onPick = ::pick,
    )
}

private fun describe(c: Backup.Counts) = "${plural(c.books, "book")} and ${plural(c.sessions, "session")}"

private val backupDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** Where the copies go and when the last one was saved, after what went wrong, if anything did. */
private fun folderCaption(s: AutoBackupState, hours24: Boolean): String {
    val name = s.folderName ?: "Folder"
    val saved = s.savedAtEpochMs?.let {
        "last saved ${Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(backupDate)} at ${formatTime(it, hours24)}"
    } ?: "nothing saved yet"
    val problem = when (s.failure) {
        null -> return "$name · $saved"
        BackupFailure.FOLDER -> "Can't open $name. Choose a folder again."
        BackupFailure.SPACE -> "Not enough space to save in $name."
        BackupFailure.OTHER -> "Couldn't save in $name. Check that it has free space."
    }
    return "$problem ${saved.replaceFirstChar { it.uppercase() }}."
}

/** What the chosen backup holds and what it will replace. Nothing changes until the button is tapped. */
@Composable
private fun RestoreSheet(pending: Backup.Pending, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val date = Instant.ofEpochMilli(pending.createdEpochMs).atZone(ZoneId.systemDefault()).format(backupDate)
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Restore this backup?")
        Text("Saved $date at ${formatTime(pending.createdEpochMs, hours24)}", style = Type.body, color = tokens.inkPrimary)
        Text("It holds ${describe(pending.holds)}.", style = Type.body, color = tokens.inkPrimary)
        Text(
            "Your current data will be replaced: ${describe(pending.current)}, with goals, covers and settings. " +
                (if (pending.timerRunning) "The running timer will stop and its time will be lost. " else "") +
                "This can't be undone.",
            style = Type.body, color = tokens.inkSecondary, modifier = Modifier.padding(top = 12.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextAction("Cancel", onDismiss, Modifier.flushStart())
            Spacer(Modifier.weight(1f))
            Button(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Replace my data", style = Type.bodyMedium)
            }
        }
    }
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

@Composable
private fun Group(title: String, value: String? = null, bottom: Dp = 16.dp, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.body, color = tokens.inkPrimary, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = Type.bodyBold, color = tokens.accent)
        }
        content()
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(top = 8.dp))
}

/** Any number of minutes from [Settings.MIN_TIME_LEFT_AFTER_MIN] up. */
@Composable
private fun TimeLeftSheet(minutes: Int, onSave: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(minutes.toString()) }
    val value = text.toIntOrNull() ?: 0
    val ok = value >= Settings.MIN_TIME_LEFT_AFTER_MIN
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Show time left after")
        PageField("Minutes of reading in a book", text, { text = it.take(4) })
        if (!ok) Text(
            "At least ${Settings.MIN_TIME_LEFT_AFTER_MIN} minutes",
            style = Type.caption, color = tokens.accent, modifier = Modifier.padding(top = 8.dp),
        )
        SheetButtons(onDelete = null, saveLabel = "Save", saveEnabled = ok) { onSave(value); onDismiss() }
    }
}

/** The user's own words a minute. As a [standIn] until one is worked out it can also be taken away, with an empty field. */
@Composable
private fun SpeedSheet(speed: Int?, standIn: Boolean, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(speed?.toString() ?: "") }
    val typed = text.toIntOrNull()
    val fits = typed == null || typed in ReadingSpeed.PLAUSIBLE
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Reading speed")
        PageField("Words a minute", text, { text = it }, Modifier.focusRequester(focus), digits = 4)
        if (!fits) Text(
            "Between ${ReadingSpeed.PLAUSIBLE.first} and ${ReadingSpeed.PLAUSIBLE.last}",
            style = Type.caption, color = tokens.accent, modifier = Modifier.padding(top = 8.dp),
        )
        if (standIn) Text(
            "Used until two finished books with a word count give your real speed. You can switch back here.",
            style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(top = 8.dp),
        )
        SheetButtons(onDelete = null, saveLabel = "Save", saveEnabled = fits && (standIn || typed != null)) {
            onSave(typed)
            onDismiss()
        }
    }
}
