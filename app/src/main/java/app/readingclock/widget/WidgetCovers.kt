package app.readingclock.widget

import android.content.Context
import android.graphics.Bitmap
import app.readingclock.data.CoverImages
import kotlin.math.roundToInt

/**
 * The cover on the large widget, scaled down to the largest it is drawn there. Only pictures that are
 * on the phone (see [CoverImages]).
 */
object WidgetCovers {

    /** The last one, so that a tap on ±step doesn't decode it again. */
    @Volatile
    private var last: Pair<String, Bitmap>? = null

    suspend fun load(context: Context, url: String?): Bitmap? {
        if (url == null) return null
        last?.let { (key, bitmap) -> if (key == url) return bitmap }
        val height = (LargeDimens.MAX_BOOK * context.resources.displayMetrics.density).roundToInt()
        return CoverImages.load(context, url, height * 2 / 3, height)?.also { last = url to it }
    }
}
