package app.readingclock.data

import android.content.Context
import app.readingclock.domain.Accent
import app.readingclock.domain.AccentSource
import app.readingclock.domain.CoverColour
import app.readingclock.domain.Rgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The accent colour in force. The app, the widgets and the notification all ask here, so they agree.
 *
 * A cover's colour is worked out once and remembered by the cover's address, which changes whenever
 * the cover does. This can always be worked out again, so it is no setting and in no backup.
 */
class Accents(
    private val context: Context,
    private val db: AppDatabase,
    private val prefs: AppPrefs,
    /** Called when a cover that was missing has arrived, to redraw what is outside the app. */
    private val onCoverArrived: () -> Unit,
) {
    private val store = context.getSharedPreferences("accent", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    /** The active book's cover, while it isn't on the phone yet. */
    @Volatile
    private var missing: String? = null
    private val arrived = MutableStateFlow(0)

    /** The last accent there was, for the first frame, before the settings have been read. */
    val last: Accent
        get() = Accent(store.getInt(LAST_DARK, Accent.ORANGE.dark), store.getInt(LAST_LIGHT, Accent.ORANGE.light))

    /** Follows the settings, the active book, and its cover and spine colour. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<Accent> =
        combine(db.invalidationTracker.createFlow("books", emitInitialState = true), prefs.settings, arrived) { _, settings, _ -> settings }
            .conflate()
            .mapLatest { resolve(it) }
            .distinctUntilChanged()

    suspend fun current(): Accent = resolve(prefs.current())

    /** The app has just drawn [url], so it is on the phone now. */
    fun coverShown(url: String) {
        if (url != missing) return
        missing = null
        arrived.update { it + 1 }
        onCoverArrived()
    }

    private suspend fun resolve(settings: Settings): Accent {
        val accent = when (settings.accentSource) {
            AccentSource.ORANGE -> null
            AccentSource.OWN -> Rgb.parse(settings.accentColor)
            AccentSource.COVER -> settings.activeBookId?.let { db.books().get(it) }?.let { book ->
                book.coverUrl?.let { coverColour(it) } ?: Rgb.parse(book.spineColor)
            }
        }?.let(Accent::of) ?: Accent.ORANGE
        if (accent != last) store.edit().putInt(LAST_DARK, accent.dark).putInt(LAST_LIGHT, accent.light).apply()
        return accent
    }

    /** Null when the cover has no lively colour, or isn't on the phone. */
    private suspend fun coverColour(url: String): Int? = mutex.withLock {
        val key = COVER + url
        store.getString(key, null)?.let { return Rgb.parse(it) }
        // Before looking, so that a cover drawn at this very moment is not missed.
        missing = url
        withContext(Dispatchers.Default) {
            val image = CoverImages.load(context, url, CoverColour.WIDTH, CoverColour.HEIGHT) ?: return@withContext null
            missing = null
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val colour = CoverColour.of(pixels)
            // Covers no book has any more are forgotten here.
            val inUse = db.books().all().mapNotNullTo(HashSet()) { book -> book.coverUrl?.let { COVER + it } }
            store.edit().apply {
                store.all.keys.filter { it.startsWith(COVER) && it !in inUse }.forEach(::remove)
                putString(key, colour?.let(Rgb::hex) ?: NONE)
            }.apply()
            colour
        }
    }

    private companion object {
        const val LAST_DARK = "last_dark"
        const val LAST_LIGHT = "last_light"
        const val COVER = "cover:"
        const val NONE = "none"
    }
}
