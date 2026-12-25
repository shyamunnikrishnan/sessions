package app.readingclock

import android.app.Application
import app.readingclock.data.AppDatabase
import app.readingclock.data.AppPrefs
import app.readingclock.timer.ReadingNotification
import app.readingclock.timer.TimerAlarms
import app.readingclock.timer.TimerEffects
import app.readingclock.timer.TimerRepository
import app.readingclock.timer.WidgetRefresher

/** Holds the app's single instances. No DI framework: the app is small. */
class ReadingClockApp : Application() {

    val database by lazy { AppDatabase.create(this) }
    val prefs by lazy { AppPrefs(this) }
    val timerRepository by lazy { TimerRepository(database, prefs) }
    /** For writes that must outlive the screen or sheet that started them. */
    val appScope = kotlinx.coroutines.MainScope()
    val portability by lazy { app.readingclock.data.Portability(this, database, prefs, timerRepository) }

    val pageLookup by lazy { app.readingclock.data.PageLookup(appScope, database, prefs, timerRepository) { timerEffects.refresh() } }

    /** Replaced by the widgets' refresher in [onCreate]. */
    @Volatile
    var widgetRefresher: WidgetRefresher = WidgetRefresher.None

    val timerEffects by lazy {
        TimerEffects(
            context = this,
            repository = timerRepository,
            notification = ReadingNotification(this),
            alarms = TimerAlarms(this),
            widget = { widgetRefresher },
        )
    }

    override fun onCreate() {
        super.onCreate()
        ReadingNotification(this).ensureChannel()
        widgetRefresher = app.readingclock.widget.HomeWidgetsRefresher
    }
}
