package app.readingclock.data

import android.content.Context
import androidx.core.graphics.scale
import app.readingclock.domain.BookTone
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The tone of every cover the app has shown, by the cover's address. Each is worked out once and kept.
 * They can always be worked out again, so they are no setting and in no backup.
 */
class BookTones(private val context: Context, private val db: AppDatabase, private val scope: CoroutineScope) {
    private val store by lazy { context.getSharedPreferences("tones", Context.MODE_PRIVATE) }
    private val mutex = Mutex()
    private val known by lazy { MutableStateFlow(store.all.mapNotNull { (url, text) -> (text as? String)?.let(::parse)?.let { url to it } }.toMap()) }

    val all: StateFlow<Map<String, BookTone>> get() = known

    /** Asked for while their cover wasn't on the phone. */
    private val waiting: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The app has just drawn [url], so it is on the phone now. */
    fun coverShown(url: String) {
        if (waiting.remove(url)) want(url)
    }

    /** Works out the tone of the cover at [url] unless it is known. A cover that isn't on the phone waits until it was shown. */
    fun want(url: String) {
        if (url in known.value) return
        scope.launch(Dispatchers.Default) {
            mutex.withLock {
                if (url in known.value) return@withLock
                // Before looking, so that a cover drawn at this very moment is not missed.
                waiting += url
                val image = CoverImages.load(context, url, BookTone.WIDTH, BookTone.HEIGHT) ?: return@withLock
                waiting -= url
                val pixels = IntArray(BookTone.WIDTH * BookTone.HEIGHT)
                image.scale(BookTone.WIDTH, BookTone.HEIGHT).getPixels(pixels, 0, BookTone.WIDTH, 0, 0, BookTone.WIDTH, BookTone.HEIGHT)
                val tone = BookTone.of(pixels)
                // Covers no book has any more are forgotten here.
                val inUse = db.books().all().mapNotNullTo(HashSet()) { it.coverUrl }
                if (url !in inUse) return@withLock
                store.edit().apply {
                    store.all.keys.filter { it !in inUse }.forEach(::remove)
                    putString(url, "%.2f %.4f".format(Locale.US, tone.hue, tone.strength))
                }.apply()
                known.update { it + (url to tone) }
            }
        }
    }

    private fun parse(text: String): BookTone? {
        val (hue, strength) = text.split(' ').map { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return null
        return if (hue == null || strength == null) null else BookTone(hue, strength)
    }
}
