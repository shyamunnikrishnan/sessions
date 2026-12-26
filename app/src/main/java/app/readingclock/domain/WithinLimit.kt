package app.readingclock.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads all of [keys], [atOnce] at a time, and returns those that came within [limitMs]; what is still
 * under way then is given up. One that fails is left out and holds nothing up. [onSome] gets what is
 * there so far each time another one has come.
 */
suspend fun <T : Any> loadWithin(keys: List<String>, limitMs: Long, atOnce: Int, onSome: (Map<String, T>) -> Unit = {}, load: suspend (String) -> T?): Map<String, T> {
    val here = ConcurrentHashMap<String, T>()
    withTimeoutOrNull(limitMs) {
        val slots = Semaphore(atOnce)
        coroutineScope {
            keys.distinct().forEach { key ->
                launch {
                    val loaded = try {
                        slots.withPermit { load(key) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (loaded != null) {
                        here[key] = loaded
                        onSome(here.toMap())
                    }
                }
            }
        }
    }
    return here.toMap()
}
