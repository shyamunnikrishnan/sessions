package app.readingclock.widget

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import kotlin.math.roundToInt

/**
 * The cover on the large widget, scaled down to the largest it is drawn there. Only pictures that are
 * on the phone: ones picked from photos, and web covers the app has already shown. Never the network.
 */
object WidgetCovers {

    /** The last one, so that a tap on ±step doesn't decode it again. */
    @Volatile
    private var last: Pair<String, Bitmap>? = null

    suspend fun load(context: Context, url: String?): Bitmap? {
        if (url == null) return null
        last?.let { (key, bitmap) -> if (key == url) return bitmap }
        val height = (LargeDimens.MAX_BOOK * context.resources.displayMetrics.density).roundToInt()
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(height * 2 / 3, height)
            .scale(Scale.FIT)
            .precision(Precision.EXACT)
            .allowHardware(false) // a hardware bitmap can't be sent to the launcher
            .networkCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return null
        return image.toBitmap().also { last = url to it }
    }
}
