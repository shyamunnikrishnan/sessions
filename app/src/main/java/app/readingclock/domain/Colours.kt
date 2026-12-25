package app.readingclock.domain

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Colour arithmetic on opaque ARGB ints. No Android here, so all of it can be unit-tested. */
object Rgb {
    private val pattern = Regex("#?(?:[0-9A-Fa-f]{2})?([0-9A-Fa-f]{6})")

    fun of(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    fun red(c: Int) = c shr 16 and 0xFF
    fun green(c: Int) = c shr 8 and 0xFF
    fun blue(c: Int) = c and 0xFF

    /** "#RRGGBB", also without the # or with an alpha in front, which is dropped. Null for anything else. */
    fun parse(hex: String?): Int? =
        hex?.let { pattern.matchEntire(it.trim()) }?.let { it.groupValues[1].toInt(16) or (0xFF shl 24) }

    fun hex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

    /** Relative luminance, 0 to 1 (WCAG). */
    fun luminance(c: Int): Double = 0.2126 * linear(red(c)) + 0.7152 * linear(green(c)) + 0.0722 * linear(blue(c))

    /** Contrast ratio, 1 to 21 (WCAG). */
    fun contrast(a: Int, b: Int): Double {
        val x = luminance(a) + 0.05
        val y = luminance(b) + 0.05
        return maxOf(x, y) / minOf(x, y)
    }

    internal fun linear(channel: Int): Double {
        val v = channel / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    internal fun encode(linear: Double): Int {
        val v = if (linear <= 0.0031308) linear * 12.92 else 1.055 * linear.pow(1 / 2.4) - 0.055
        return (v * 255).roundToInt().coerceIn(0, 255)
    }
}

/** What the colour wheel works in: [hue] 0–360, [saturation] and [value] (brightness) 0–1. */
data class Hsv(val hue: Float, val saturation: Float, val value: Float) {

    fun toRgb(): Int {
        fun channel(n: Int): Int {
            val k = (n + hue / 60f) % 6f
            return ((value - value * saturation * minOf(k, 4f - k).coerceIn(0f, 1f)) * 255).roundToInt()
        }
        return Rgb.of(channel(5), channel(3), channel(1))
    }

    companion object {
        /** A grey has no hue and black no saturation either; those are taken from [like], so the wheel's marker stays put. */
        fun of(c: Int, like: Hsv? = null): Hsv {
            val r = Rgb.red(c) / 255f
            val g = Rgb.green(c) / 255f
            val b = Rgb.blue(c) / 255f
            val max = maxOf(r, g, b)
            val range = max - minOf(r, g, b)
            val hue = when {
                range == 0f -> like?.hue ?: 0f
                max == r -> (60 * ((g - b) / range) + 360) % 360
                max == g -> 60 * ((b - r) / range) + 120
                else -> 60 * ((r - g) / range) + 240
            }
            return Hsv(hue, if (max == 0f) like?.saturation ?: 0f else range / max, max)
        }
    }
}

/**
 * OKLab: like RGB, but equal steps look equal. [l] is lightness from 0 to 1, [a] and [b] are the
 * tint, so lightness can change while the colour stays recognisably the same.
 */
data class OkLab(val l: Double, val a: Double, val b: Double) {
    val chroma: Double get() = hypot(a, b)

    /** In degrees, 0–360. */
    val hue: Double get() = (atan2(b, a) * 180 / PI + 360) % 360

    fun distance(other: OkLab): Double = hypot(hypot(l - other.l, a - other.a), b - other.b)

    /** The nearest colour a screen can show with this lightness and hue: only its strength gives way. */
    fun toRgb(): Int {
        linearRgb(1.0).let { if (it.fits()) return it.encoded() }
        var low = 0.0
        var high = 1.0
        repeat(20) {
            val mid = (low + high) / 2
            if (linearRgb(mid).fits()) low = mid else high = mid
        }
        return linearRgb(low).encoded()
    }

    private fun linearRgb(strength: Double): DoubleArray {
        val a = a * strength
        val b = b * strength
        val x = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val y = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val z = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z,
            -1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z,
            -0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z,
        )
    }

    private fun DoubleArray.fits() = all { it in -0.0005..1.0005 }
    private fun DoubleArray.encoded() = Rgb.of(Rgb.encode(this[0]), Rgb.encode(this[1]), Rgb.encode(this[2]))

    companion object {
        fun of(c: Int): OkLab {
            val r = Rgb.linear(Rgb.red(c))
            val g = Rgb.linear(Rgb.green(c))
            val b = Rgb.linear(Rgb.blue(c))
            val x = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val y = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val z = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            return OkLab(
                0.2104542553 * x + 0.7936177850 * y - 0.0040720468 * z,
                1.9779984951 * x - 2.4285922050 * y + 0.4505937099 * z,
                0.0259040371 * x + 0.7827717662 * y - 0.8086757660 * z,
            )
        }

        fun ofHue(l: Double, chroma: Double, hue: Double) = OkLab(l, chroma * cos(hue * PI / 180), chroma * sin(hue * PI / 180))
    }
}

/** What accent and spine colours are drawn on, in dark and in light mode. The theme takes these from here. */
enum class Ground(val surface: Int, val surfaceElevated: Int, val ringTrack: Int, val ringPaused: Int, val onAccent: Int) {
    DARK(0xFF1C1714.toInt(), 0xFF2A231F.toInt(), 0xFF3B322C.toInt(), 0xFF7A6D63.toInt(), 0xFF1C1714.toInt()),
    LIGHT(0xFFF6F2EB.toInt(), 0xFFEAE2D6.toInt(), 0xFFDDD4C6.toInt(), 0xFF968A7E.toInt(), 0xFFFDFBF8.toInt());

    /** [c] if it is [ok] here; else made lighter (in dark mode) or darker (in light mode) just until it is. */
    fun adjust(c: Int, ok: (Int) -> Boolean): Int {
        if (ok(c)) return c
        var lab = OkLab.of(c)
        val step = if (this == DARK) 0.005 else -0.005
        while (lab.l + step in 0.0..1.0) {
            lab = lab.copy(l = lab.l + step)
            lab.toRgb().let { if (ok(it)) return it }
        }
        return if (this == DARK) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    }
}
