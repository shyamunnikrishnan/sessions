package app.readingclock.data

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

/** Covers that are on the phone: ones picked from photos, and web covers the app has already shown. Never the network. */
object CoverImages {

    /** The cover scaled to fit [width] by [height] pixels, or null when it isn't here. Without [enlarge], a smaller one keeps its size. */
    suspend fun load(context: Context, url: String, width: Int, height: Int, enlarge: Boolean = true): Bitmap? {
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(width, height)
            .scale(Scale.FIT)
            .precision(if (enlarge) Precision.EXACT else Precision.INEXACT)
            .allowHardware(false) // the pixels are read or drawn, or sent to the launcher
            .networkCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }
}
