package app.readingclock

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.readingclock.data.Book
import app.readingclock.data.ThemeMode
import app.readingclock.domain.BookMove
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
import app.readingclock.ui.today.TodayScreen
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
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
        requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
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
        (application as ReadingClockApp).pageLookup.start()
    }

    override fun onStop() {
        super.onStop()
        refreshEffects()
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

    /** Finishing a book from the message below, over whatever is on the screen. */
    var finishing by remember { mutableStateOf<BookSheet?>(null) }
    val offerFinish: (Book) -> Unit = { ended ->
        clearLinkMessage()
        scope.launch {
            val result = snackbar.showSnackbar("You're at the end of ${ended.title}", "Finish book", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) finishing = BookSheet.Finish(ended.id)
        }
    }
    val offerSplit: (BookMove?, Book) -> Unit = { move, to ->
        val split = "Split here"
        // Also when the book was put right again: the message about the slip is no longer true.
        if (move != null) clearLinkMessage()
        else snackbar.currentSnackbarData?.let { if (it.visuals.actionLabel == split) it.dismiss() }
        if (move != null) scope.launch {
            val result = snackbar.showSnackbar("Session moved to ${to.title}", split, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) app.clockChange { splitAt(move) }
        }
    }
    finishing?.let { open ->
        rememberHistoryData(app)?.let { data ->
            BookSheets(
                app, open, BookTables(data.books, data.reads, data.sessions, data.adjustments, data.settings.resetHour, data.now),
                { finishing = it }, showMessage, showLinkMessage, openLink, offerFinish,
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
        snackbarHost = { SnackbarHost(snackbar) { MessageBar(it) } },
        bottomBar = {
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
        },
    ) { padding ->
        val modifier = Modifier.fillMaxSize().padding(padding)
        book?.let {
            BookScreen(app, it, onBack = { book = null }, showMessage, showLinkMessage, openLink, offerFinish, modifier)
        } ?: underBook.SaveableStateProvider(tab) {
            when (tab) {
                Tab.TODAY -> TodayScreen(
                    app, rolodexPending, onRolodexHandled, showMessage, showLinkMessage, openLink, offerFinish, offerSplit,
                    openBackupSettings = { settingsAt = SettingsPlace.DATA; openTab(Tab.SETTINGS) },
                    onBook = { book = it }, modifier,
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
 * of it), and with large text the action goes on its own line, so it always stays in view.
 */
@Composable
private fun MessageBar(data: SnackbarData) {
    val action = data.visuals.actionLabel ?: return Snackbar(data)
    Snackbar(
        modifier = Modifier.padding(12.dp),
        actionOnNewLine = LocalDensity.current.fontScale >= 1.3f,
        action = {
            TextButton(
                onClick = { data.performAction() },
                colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
            ) { Text(action) }
        },
    ) {
        Text(data.visuals.message, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
