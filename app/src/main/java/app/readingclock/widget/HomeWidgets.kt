package app.readingclock.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import app.readingclock.ReadingClockApp
import app.readingclock.domain.DayRules
import app.readingclock.timer.WidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * What the four home-screen widgets have in common: how they get their data and when they are drawn.
 *
 * Data is read once per redraw. A redraw comes from [HomeWidgetsRefresher], which
 * `TimerEffects.refresh()` calls after every change and from the alarms. Nothing polls.
 */
abstract class HomeWidget(
    /** Also load the active book's cover, page and time left. */
    private val withBook: Boolean = false,
) : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    @Composable
    protected abstract fun Content(data: WidgetData)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as ReadingClockApp
        val startVersion = HomeWidgetsRefresher.version.value
        val initial = WidgetDataLoader.load(app, withBook)
        HomeWidgetsRefresher.scheduleDayRollover(context)
        provideContent {
            var data by remember { mutableStateOf(initial) }
            // A Glance session outlives one update; reload when the clock changes while it runs.
            LaunchedEffect(Unit) {
                HomeWidgetsRefresher.version
                    .filter { it != startVersion }
                    .collectLatest { data = WidgetDataLoader.load(app, withBook) }
            }
            DisposableEffect(Unit) { onDispose { HomeWidgetsRefresher.onSessionEnd(app, this@HomeWidget, id) } }
            CompositionLocalProvider(LocalAccent provides data.accent) { Content(data) }
        }
    }
}

class TallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TallWidget()

    /** The rollover alarm for every kind of widget comes here, whether or not a tall one is placed. */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DAY_ROLLOVER) {
            // A new reading day began: redraw from the database (a fresh dial).
            val app = context.applicationContext as ReadingClockApp
            val pending = goAsync()
            scope.launch {
                try {
                    app.timerEffects.refresh()
                } finally {
                    pending.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_DAY_ROLLOVER = "app.readingclock.widget.DAY_ROLLOVER"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallWidget()
}

class WideWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WideWidget()
}

class LargeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LargeWidget()
}

/**
 * Redraws every placed widget, of any kind. Set as `ReadingClockApp.widgetRefresher`, so
 * `TimerEffects.refresh()` calls it after every change and from the alarms.
 */
object HomeWidgetsRefresher : WidgetRefresher {

    /** Bumped on every refresh; a running Glance session reloads its data when it changes. */
    val version = MutableStateFlow(0L)

    private val kinds: List<HomeWidget> = listOf(TallWidget(), SmallWidget(), WideWidget(), LargeWidget())

    @Volatile
    private var changedAt = Long.MIN_VALUE
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Widgets whose session has just ended. */
    private val ending: MutableSet<GlanceId> = ConcurrentHashMap.newKeySet()

    override suspend fun refresh(context: Context) {
        changedAt = SystemClock.elapsedRealtime()
        version.update { it + 1 }
        val manager = GlanceAppWidgetManager(context)
        val placed = kinds.filter { manager.getGlanceIds(it.javaClass).isNotEmpty() }
        if (placed.isEmpty()) return
        placed.forEach { it.updateAll(context) }
        scheduleDayRollover(context)
    }

    /**
     * Called when a widget's Glance session stops drawing, about 45 seconds after it began. Glance goes
     * on calling it running until its worker has closed it, and an update sent in that moment is lost:
     * the widget would show the old state until the next change. So if something changed around the
     * end, draw that widget once more, in a new session. Any other time this does nothing.
     *
     * A session ends once for each size it draws, all at the same moment; [ending] makes that one redraw.
     */
    internal fun onSessionEnd(context: Context, widget: HomeWidget, id: GlanceId) {
        if (!ending.add(id)) return
        val endedAt = SystemClock.elapsedRealtime()
        scope.launch {
            delay(CLOSING_MS)
            ending.remove(id)
            if (SessionEnd.mayHaveMissed(changedAt, endedAt)) runCatching { widget.update(context, id) }
        }
    }

    /** Long enough for Glance to have closed the session, so the next update starts a new one. */
    private const val CLOSING_MS = 1_000L

    /**
     * One non-wakeup alarm at the next day-reset hour, so a widget left paused overnight shows
     * the new day at the first screen-on after the reset. One for all widgets. Replaces itself;
     * never wakes the phone; nothing repeats.
     */
    internal suspend fun scheduleDayRollover(context: Context) {
        val app = context.applicationContext as ReadingClockApp
        val resetHour = app.prefs.current().resetHour
        val zone = ZoneId.systemDefault()
        val today = DayRules.dayKey(System.currentTimeMillis(), zone, resetHour)
        val next = DayRules.dayStartEpochMs(LocalDate.parse(today).plusDays(1).toString(), zone, resetHour)
        val intent = Intent(context, TallWidgetReceiver::class.java).setAction(TallWidgetReceiver.ACTION_DAY_ROLLOVER)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, next, pending)
    }
}
