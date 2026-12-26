package app.readingclock.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.readingclock.ReadingClockApp
import app.readingclock.domain.ReadingSpeed
import app.readingclock.domain.TellOnce
import app.readingclock.domain.WorkedOutSpeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

/** The user's reading speed over all finished books, as it changes; null while there are too few of them. */
fun workedOutSpeed(app: ReadingClockApp): Flow<WorkedOutSpeed?> = app.database.let { db ->
    combine(db.books().observeAll(), db.reads().observeAll(), db.sessions().observeAll(), db.adjustments().observeAll(), ReadingSpeed::workedOut)
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
}

/**
 * Shows the first reading speed that is ever worked out, once ([TellOnce]). [show] shows the message,
 * calls its second argument when it is on the screen, and returns once it is gone.
 */
@Composable
fun SpeedMessageOnce(app: ReadingClockApp, show: suspend (wordsPerMinute: Int, onVisible: () -> Unit) -> Unit) {
    // A sheet is a window of its own, which takes the focus.
    val focused = rememberUpdatedState(LocalWindowInfo.current.isWindowFocused)
    val latestShow = rememberUpdatedState(show)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (app.prefs.speedTold()) return@repeatOnLifecycle
            TellOnce(
                news = combine(workedOutSpeed(app), app.prefs.settings) { speed, settings ->
                    ReadingSpeed.message(app.prefs.speedTold(), settings, speed) to speed?.wordsPerMinute
                },
                covered = snapshotFlow { !focused.value },
                show = { speed, onVisible -> latestShow.value(speed, onVisible) },
                setTold = { app.prefs.setSpeedTold(true) },
            ).run()
        }
    }
}
