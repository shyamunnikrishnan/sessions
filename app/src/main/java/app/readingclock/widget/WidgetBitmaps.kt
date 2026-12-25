package app.readingclock.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The ring, ticks and 7-day bars, drawn as static alpha masks at exact size (dp × density).
 *
 * Each colour is its own ALPHA_8 layer, tinted in the widget with a colour resource, so the
 * launcher picks the day or night token itself and a theme switch needs no redraw. ALPHA_8 is
 * a quarter of the ARGB size, which keeps the RemoteViews payload small (battery guide §4).
 * Masks are cached, so an unchanged ring or week is never redrawn.
 */
object WidgetBitmaps {

    data class Ring(val track: Bitmap, val ticks: Bitmap, val progress: Bitmap)
    data class Bars(val track: Bitmap, val goalLine: Bitmap, val accent: Bitmap)

    private val cache = LruCache<Any, Any>(20)

    private fun mask(w: Int, h: Int) = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ALPHA_8)

    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }

    // ---- Dial ----

    fun ring(sizeDp: Float, strokeDp: Float, progress: Float, density: Float): Ring {
        val sizePx = (sizeDp * density).roundToInt()
        // Ring geometry is cached by size and stroke; the arc also by a 1/1000 step of progress.
        val ringKey = Triple("ring", sizePx, strokeDp)
        @Suppress("UNCHECKED_CAST")
        val base = cache.get(ringKey) as Pair<Bitmap, Bitmap>?
            ?: Pair(drawTrack(sizePx, strokeDp * density), drawTicks(sizePx, strokeDp * density, density))
                .also { cache.put(ringKey, it) }
        val step = (progress.coerceIn(0f, 1f) * 1000).roundToInt()
        val arcKey = listOf("arc", sizePx, strokeDp, step)
        val arc = cache.get(arcKey) as Bitmap?
            ?: drawArc(sizePx, strokeDp * density, step / 1000f).also { cache.put(arcKey, it) }
        return Ring(base.first, base.second, arc)
    }

    private fun ringRect(sizePx: Int, strokePx: Float): RectF {
        val inset = strokePx / 2f
        return RectF(inset, inset, sizePx - inset, sizePx - inset)
    }

    private fun drawTrack(sizePx: Int, strokePx: Float): Bitmap = mask(sizePx, sizePx).also {
        val p = paint().apply { style = Paint.Style.STROKE; strokeWidth = strokePx }
        Canvas(it).drawOval(ringRect(sizePx, strokePx), p)
    }

    /** 12 interior radial ticks; 12, 3, 6 and 9 o'clock slightly longer. */
    private fun drawTicks(sizePx: Int, strokePx: Float, density: Float): Bitmap = mask(sizePx, sizePx).also {
        val c = Canvas(it)
        val p = paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        val center = sizePx / 2f
        val outer = center - strokePx - 3f * density
        for (i in 0 until 12) {
            val len = (if (i % 3 == 0) 7f else 4f) * density
            val a = Math.toRadians(i * 30.0 - 90.0)
            val cx = cos(a).toFloat()
            val sy = sin(a).toFloat()
            c.drawLine(center + cx * outer, center + sy * outer, center + cx * (outer - len), center + sy * (outer - len), p)
        }
    }

    /** Rounded-cap arc from 12 o'clock, clockwise. A full ring is a closed circle. */
    private fun drawArc(sizePx: Int, strokePx: Float, progress: Float): Bitmap = mask(sizePx, sizePx).also {
        if (progress <= 0f) return@also
        val c = Canvas(it)
        val p = paint().apply { style = Paint.Style.STROKE; strokeWidth = strokePx }
        val rect = ringRect(sizePx, strokePx)
        if (progress >= 1f) {
            c.drawOval(rect, p)
        } else {
            p.strokeCap = Paint.Cap.ROUND
            c.drawArc(rect, -90f, 360f * progress, false, p)
        }
    }

    // ---- 7-day bars ----

    /**
     * Three layers: ring_track (0m dots and the track under partial days), tick_mark (the dashed
     * goal line at 60%, left out without a goal), and accent (35% on partial days, 60% on days
     * without a goal, 80% on met days, 100% today).
     */
    fun bars(week: WeekStats, widthDp: Float, heightDp: Float, density: Float): Bars {
        val w = (widthDp * density).roundToInt()
        val h = (heightDp * density).roundToInt()
        val key = listOf("bars", w, h) + week.barsKey
        cache.get(key)?.let { return it as Bars }

        val track = mask(w, h)
        val line = mask(w, h)
        val accent = mask(w, h)
        val trackCanvas = Canvas(track)
        val accentCanvas = Canvas(accent)
        val fill = paint()

        val barW = TallDimens.BAR_WIDTH * density
        val radius = barW / 2f
        val dot = 4f * density
        val col = w / WeekStats.DAYS.toFloat()
        val scale = week.scaleMs.toFloat()
        // Leave half a line's height at the top so a met day's bar never touches the edge.
        val usable = h - density

        week.days.forEachIndexed { i, day ->
            val cx = col * i + col / 2f
            if (day.kind == BarKind.EMPTY) {
                trackCanvas.drawCircle(cx, h - dot / 2f, dot / 2f, fill)
                return@forEachIndexed
            }
            val barH = (usable * day.readMs / scale).coerceAtLeast(barW)
            val rect = RectF(cx - barW / 2f, h - barH, cx + barW / 2f, h.toFloat())
            val alpha = when (day.kind) {
                BarKind.PARTIAL -> 0.35f
                BarKind.NO_GOAL -> 0.60f
                BarKind.MET -> 0.80f
                else -> 1f
            }
            if (day.kind == BarKind.PARTIAL || day.kind == BarKind.NO_GOAL) trackCanvas.drawRoundRect(rect, radius, radius, fill)
            fill.alpha = (alpha * 255).roundToInt()
            accentCanvas.drawRoundRect(rect, radius, radius, fill)
            fill.alpha = 255
        }

        if (week.todayGoalMs > 0) {
            val y = (h - usable * week.todayGoalMs / scale).coerceAtLeast(density / 2f)
            val dash = paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = density
                alpha = (0.6f * 255).roundToInt()
                pathEffect = DashPathEffect(floatArrayOf(3f * density, 3f * density), 0f)
            }
            Canvas(line).drawLine(0f, y, w.toFloat(), y, dash)
        }

        return Bars(track, line, accent).also { cache.put(key, it) }
    }
}
