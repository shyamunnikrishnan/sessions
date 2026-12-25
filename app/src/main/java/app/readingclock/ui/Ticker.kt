package app.readingclock.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * The current time, updated every [periodMs] on the period boundary, and only while the screen
 * is started (battery guide section 4). Pass `active = false` to stop ticking, for example while
 * the clock is paused.
 */
@Composable
fun rememberNow(periodMs: Long = 1000, active: Boolean = true): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, periodMs, active) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now.longValue = System.currentTimeMillis()
            while (active) {
                delay(periodMs - System.currentTimeMillis() % periodMs)
                now.longValue = System.currentTimeMillis()
            }
        }
    }
    return now
}
