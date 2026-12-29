package app.readingclock.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.readingclock.domain.DayRules
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneId

/**
 * The current time, updated every [periodMs] on the period boundary, and only while the screen
 * is started (battery guide section 4). Pass `active = false` to stop ticking, for example while
 * the clock is paused. The periods are counted from [from]: with the start of a session, its minutes
 * change when they are full.
 */
@Composable
fun rememberNow(periodMs: Long = 1000, active: Boolean = true, from: Long = 0): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, periodMs, active, from) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            now.longValue = System.currentTimeMillis()
            while (active) {
                delay(periodMs - Math.floorMod(System.currentTimeMillis() - from, periodMs))
                now.longValue = System.currentTimeMillis()
            }
        }
    }
    return now
}

/** The reading day it is, looked at again each time the screen is started and when the next one begins. Null until [resetHour] is known. */
@Composable
fun rememberToday(resetHour: Int?): String? {
    val today = remember { mutableStateOf<String?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, resetHour) {
        if (resetHour == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val day = DayRules.dayKey(now, zone, resetHour)
                today.value = day
                val next = DayRules.dayStartEpochMs(LocalDate.parse(day).plusDays(1).toString(), zone, resetHour)
                // At least a minute: on the days the clocks change, a day can begin an hour off.
                delay((next - now).coerceAtLeast(60_000))
            }
        }
    }
    return today.value
}
