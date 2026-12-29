package app.readingclock

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.readingclock.data.Book
import app.readingclock.data.Session
import app.readingclock.data.ThemeMode
import app.readingclock.domain.BookMove
import app.readingclock.domain.PageAsk
import app.readingclock.ui.LocalHours24
import app.readingclock.ui.SpeedMessageOnce
import app.readingclock.ui.books.BookScreen
import app.readingclock.ui.books.BookSheet
import app.readingclock.ui.books.BookSheets
import app.readingclock.ui.books.BookTables
import app.readingclock.ui.books.BooksScreen
import app.readingclock.ui.history.HistoryScreen
import app.readingclock.ui.history.rememberHistoryData
import app.readingclock.ui.openGoodreads
import app.readingclock.ui.settings.SettingsPlace
import app.readingclock.ui.settings.SettingsScreen
import app.readingclock.ui.sheets.clockChange
import app.readingclock.ui.theme.ReadingClockTheme
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.isDarkTheme
import app.readingclock.ui.theme.tokens
import app.readingclock.ui.today.RunningLine
import app.readingclock.ui.today.TodayScreen
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The app's only activity: Today, Books, History and Settings behind a bottom bar.
 *
 * The widget's book strip opens it with [EXTRA_OPEN] = [OPEN_ROLODEX], which shows Today with the
 * Rolodex in view (or the Add Book sheet when there are no books yet).
 */
class MainActivity : ComponentActivity() {

    private val requestNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshEffects() }

    /** Set when the app is asked to open the Rolodex; Today clears it once handled. */
    private var rolodexPending by mutableStateOf(false)
    private var tabRequest by mutableIntStateOf(0)

    /** The phone's 12- or 24-hour setting. Android doesn't restart the app when it changes, so it is read on every return. */
    private var phoneHours24 by mutableStateOf(false)

    /** Set when the phone's Do Not Disturb settings ask for this app's; cleared once shown. */
    private var settingsPending by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        phoneHours24 = DateFormat.is24HourFormat(this)
        enableEdgeToEdge()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { askForNotifications() } }
        if (savedInstanceState == null) handleIntent(intent)
        val app = application as ReadingClockApp
        setContent {
            val settings by app.prefs.settings.collectAsState(initial = null)
            val dark = isDarkTheme(settings?.theme ?: ThemeMode.SYSTEM)
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            ReadingClockTheme(dark) {
                CompositionLocalProvider(LocalHours24 provides phoneHours24) {
                    AppScaffold(app, rolodexPending, { rolodexPending = false }, tabRequest, settingsPending, { settingsPending = false })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        // Android 17 leaves the action out and sends only the id of the rule.
        if (intent?.action == NotificationManager.ACTION_AUTOMATIC_ZEN_RULE || intent?.hasExtra(NotificationManager.EXTRA_AUTOMATIC_RULE_ID) == true) {
            settingsPending = true
            return
        }
        tabRequest++ // any launch from the widget or notification lands on Today
        if (intent?.getStringExtra(EXTRA_OPEN) == OPEN_ROLODEX) rolodexPending = true
    }

    override fun onStart() {
        super.onStart()
        phoneHours24 = DateFormat.is24HourFormat(this)
        val app = application as ReadingClockApp
        app.pageLookup.start()
        app.appScope.launch { app.portability.backup.checkUndo() }
    }

    override fun onStop() {
        super.onStop()
        refreshEffects()
    }

    /**
     * Asks for Android's notification permission once the clock runs while the app is open, which is when it is
     * first of use: at the first start here, or the next time the app is opened after a start from a widget.
     * Asked once; a no stays a no, also one given to an earlier version, which asked at every launch.
     */
    private suspend fun askForNotifications() {
        val app = application as ReadingClockApp
        val permission = Manifest.permission.POST_NOTIFICATIONS
        fun settled() = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED || shouldShowRequestPermissionRationale(permission)
        if (settled() || app.prefs.notificationsAsked()) return
        app.timerRepository.observe().first { it.isRunning && it.showNotification }
        app.prefs.setNotificationsAsked()
        requestNotifications.launch(permission)
    }

    private fun refreshEffects() {
        val app = application as ReadingClockApp
        lifecycleScope.launch { app.timerEffects.refresh() }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_ROLODEX = "rolodex"
    }
}

private enum class Tab(val label: String, val icon: Int) {
    TODAY("Today", R.drawable.app_ic_nav_today),
    BOOKS("Books", R.drawable.app_ic_nav_books),
    HISTORY("History", R.drawable.app_ic_nav_history),
    SETTINGS("Settings", R.drawable.app_ic_nav_settings),
}

/** The message that the running session went to the book called [title] waits for an answer, however long that takes. */
private data class SplitOffer(val move: BookMove, val title: String) {
    companion object {
        /** Kept when Android rebuilds the screen, for example for dark mode in the evening. */
        val Saver = listSaver<SplitOffer?, Any>(
            save = { offer -> offer?.run { listOf(move.sessionId, move.from, move.to, move.atEpochMs, move.readMs, move.adjustedSeconds, move.pausedSeconds, title) }.orEmpty() },
            restore = { l -> if (l.isEmpty()) null else SplitOffer(BookMove(l[0] as Long, l[1] as Long, l[2] as Long, l[3] as Long, l[4] as Long, l[5] as Long, l[6] as Long), l[7] as String) },
        )
    }
}

@Composable
private fun AppScaffold(app: ReadingClockApp, rolodexPending: Boolean, onRolodexHandled: () -> Unit, tabRequest: Int, settingsPending: Boolean, onSettingsHandled: () -> Unit) {
    val t = tokens
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var settingsAt by rememberSaveable { mutableStateOf(SettingsPlace.TOP) }
    /** Stats is open in History. */
    var stats by rememberSaveable { mutableStateOf(false) }
    /** The book whose page is open, over the tab it was opened from. */
    var book by rememberSaveable { mutableStateOf<Long?>(null) }
    // Keeps the place in the list under an open book.
    val underBook = rememberSaveableStateHolder()
    val openTab: (Tab) -> Unit = {
        if (it != tab) underBook.removeState(tab)
        book = null
        stats = false
        tab = it
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // A message with an action stays up longer; a newer message replaces it instead of waiting.
    // The one about the reading speed comes only once, so others wait for it.
    var speedMessage by remember { mutableStateOf<String?>(null) }
    val clearLinkMessage = { snackbar.currentSnackbarData?.let { if (it.visuals.actionLabel != null && it.visuals.message != speedMessage) it.dismiss() } }
    val showMessage: (String) -> Unit = { msg ->
        clearLinkMessage()
        scope.launch { snackbar.showSnackbar(msg) }
    }
    val openLink: (String) -> Unit = { url ->
        if (!openGoodreads(context, url)) showMessage("Nothing on this phone can open Goodreads")
    }
    val showLinkMessage: (String, String, String) -> Unit = { msg, action, url ->
        clearLinkMessage()
        scope.launch {
            // The host stretches the 10 seconds when the phone's accessibility settings ask for more.
            val result = snackbar.showSnackbar(msg, action, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) openLink(url)
        }
    }

    /** Opened by a message or by stopping the clock, over whatever is on the screen. */
    var over by remember { mutableStateOf<BookSheet?>(null) }
    val offerFinish: (Book) -> Unit = { ended ->
        clearLinkMessage()
        scope.launch {
            val result = snackbar.showSnackbar("You're at the end of ${ended.title}", "Finish book", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) over = BookSheet.Finish(ended.id)
        }
    }
    val split = "Split here"
    fun movedTo(title: String) = "Session moved to $title"
    var splitOffer by rememberSaveable(stateSaver = SplitOffer.Saver) { mutableStateOf(null) }
    val offerSplit: (BookMove?, Book) -> Unit = { move, to ->
        // Also when the book was put right again: the message about the slip is no longer true.
        if (move != null) clearLinkMessage()
        else snackbar.currentSnackbarData?.let { if (it.visuals.actionLabel == split) it.dismiss() }
        if (move != null) {
            splitOffer = if (move.isLong) SplitOffer(move, to.title) else null
            if (!move.isLong) scope.launch {
                val result = snackbar.showSnackbar(movedTo(to.title), split, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) app.clockChange { splitAt(move) }
            }
        }
    }
    // Waiting for an answer, it goes by itself only when there is nothing left to split: the book was put
    // right, or the session deleted or changed.
    LaunchedEffect(splitOffer) {
        val move = splitOffer?.move ?: return@LaunchedEffect
        app.database.sessions().observeAll().first { all -> all.none { move.split(it, System.currentTimeMillis()) != null } }
        splitOffer = null
    }

    val runningSince by remember { app.timerRepository.observe().map { it.runningCountsFromEpochMs }.distinctUntilChanged() }.collectAsState(initial = null)
    val onToday = tab == Tab.TODAY && book == null
    val offerUndo: (Session) -> Unit = { dropped ->
        clearLinkMessage()
        scope.launch {
            val result = snackbar.showSnackbar("Under a minute, not kept", "Undo", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) app.clockChange { putBack(dropped) }
        }
    }
    // The session is stopped and saved before any page is asked for.
    val pause: () -> Unit = {
        app.appScope.launch {
            val stopped = app.timerRepository.pause()
            val bookId = stopped?.session?.bookId
            when {
                stopped == null -> {}
                !stopped.kept -> offerUndo(stopped.session)
                bookId != null && PageAsk.of(stopped.session) != null && app.prefs.current().pagePrompt -> over = BookSheet.NotePage(stopped.session.id, bookId)
                // Elsewhere the line just goes, which could also mean that only the line was closed.
                !onToday -> showMessage("Clock paused")
            }
            app.timerEffects.refresh()
        }
    }
    over?.let { open ->
        rememberHistoryData(app)?.let { data ->
            BookSheets(
                app, open, BookTables(data.books, data.reads, data.sessions, data.adjustments, data.settings.resetHour, data.now),
                { over = it }, showMessage, showLinkMessage, openLink, offerFinish,
                onPage = open is BookSheet.Finish && open.bookId == book,
            )
        }
    }

    SpeedMessageOnce(app) { speed, onVisible ->
        coroutineScope {
            val text = "Your reading speed: $speed words a minute"
            // Another message may still be there; this one then waits for its turn.
            speedMessage = text
            val watch = launch {
                snapshotFlow { snackbar.currentSnackbarData?.visuals?.message }.first { it == text }
                onVisible()
            }
            val result = snackbar.showSnackbar(text, "Change", duration = SnackbarDuration.Long)
            watch.cancel()
            if (result == SnackbarResult.ActionPerformed) {
                settingsAt = SettingsPlace.READING_SPEED
                openTab(Tab.SETTINGS)
            }
        }
    }

    LaunchedEffect(tabRequest) { if (tabRequest > 1) openTab(Tab.TODAY) }
    LaunchedEffect(settingsPending) {
        if (settingsPending) {
            settingsAt = SettingsPlace.TOP
            openTab(Tab.SETTINGS)
            onSettingsHandled()
        }
    }
    BackHandler(enabled = tab != Tab.TODAY) { openTab(Tab.TODAY) }

    Scaffold(
        containerColor = t.surface,
        contentColor = t.inkPrimary,
        snackbarHost = {
            Box(contentAlignment = Alignment.BottomCenter) {
                // Beside the others, not in their queue: they come and go over it, and none has to wait until it is answered.
                splitOffer?.takeIf { snackbar.currentSnackbarData == null }?.let { offer ->
                    MessageBar(
                        movedTo(offer.title), split, onAction = { app.clockChange { splitAt(offer.move) }; splitOffer = null },
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, onClose = { splitOffer = null },
                    )
                }
                SnackbarHost(snackbar) { data ->
                    val action = data.visuals.actionLabel
                    if (action == null) Snackbar(data) else MessageBar(data.visuals.message, action, data::performAction)
                }
            }
        },
        bottomBar = { Column {
            runningSince?.let { if (!onToday) RunningLine(it, onToday = { openTab(Tab.TODAY) }, onPause = pause) }
            NavigationBar(containerColor = t.surface, tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = {
                            // Also on the tab already open, which goes back to its first page.
                            settingsAt = SettingsPlace.TOP
                            openTab(item)
                        },
                        icon = { Icon(painterResource(item.icon), contentDescription = null) },
                        label = {
                            // Four labels side by side: larger than this, "Settings" no longer fits.
                            val density = LocalDensity.current
                            CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
                                Text(item.label, style = Type.captionMedium, maxLines = 1, softWrap = false)
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = t.onAccent,
                            selectedTextColor = t.inkPrimary,
                            indicatorColor = t.accent,
                            unselectedIconColor = t.inkSecondary,
                            unselectedTextColor = t.inkSecondary,
                        ),
                    )
                }
            }
        } },
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        book?.let {
            BookScreen(app, it, onBack = { book = null }, showMessage, showLinkMessage, openLink, offerFinish, modifier)
        } ?: underBook.SaveableStateProvider(tab) {
            when (tab) {
                Tab.TODAY -> TodayScreen(
                    app, rolodexPending, onRolodexHandled, showMessage, showLinkMessage, openLink, offerFinish, offerSplit,
                    openBackupSettings = { settingsAt = SettingsPlace.DATA; openTab(Tab.SETTINGS) },
                    onBook = { book = it }, onPause = pause, covered = over != null, modifier,
                )
                Tab.BOOKS -> BooksScreen(app, { book = it }, showMessage, showLinkMessage, openLink, modifier)
                Tab.HISTORY -> HistoryScreen(app, stats, { stats = it }, showMessage, modifier)
                Tab.SETTINGS -> SettingsScreen(app, showMessage, modifier, startAt = settingsAt)
            }
        }
    }
}

/**
 * The message bar. With an action, a long message is cut to two lines (screen readers still get all
 * of it), and with large text the action goes on its own line, so it always stays in view. One that
 * doesn't go by itself has a way to close it, [onClose].
 */
@Composable
private fun MessageBar(message: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    Snackbar(
        modifier = modifier.padding(12.dp),
        actionOnNewLine = LocalDensity.current.fontScale >= 1.3f,
        action = {
            TextButton(
                onClick = onAction,
                colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
            ) { Text(action) }
        },
        dismissAction = onClose?.let { close ->
            {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = close).semantics { contentDescription = "Close" },
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(R.drawable.app_ic_close), null, Modifier.size(16.dp)) }
            }
        },
    ) {
        Text(message, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
