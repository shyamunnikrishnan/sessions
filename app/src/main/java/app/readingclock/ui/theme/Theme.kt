package app.readingclock.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.readingclock.R
import app.readingclock.data.ThemeMode

/** Colour tokens shared with the tall widget. */
@Immutable
data class Tokens(
    val surface: Color,
    val surfaceElevated: Color,
    val ringTrack: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val tickMark: Color,
    val accent: Color,
    val onAccent: Color,
    val ringPaused: Color,
    val isDark: Boolean,
)

val DarkTokens = Tokens(
    surface = Color(0xFF1C1714),
    surfaceElevated = Color(0xFF2A231F),
    ringTrack = Color(0xFF3B322C),
    inkPrimary = Color(0xFFF5EFE8),
    inkSecondary = Color(0xFFABA097),
    tickMark = Color(0xFF72665D),
    accent = Color(0xFFEC7854),
    onAccent = Color(0xFF1C1714),
    ringPaused = Color(0xFF7A6D63),
    isDark = true,
)

val LightTokens = Tokens(
    surface = Color(0xFFF6F2EB),
    surfaceElevated = Color(0xFFEAE2D6),
    ringTrack = Color(0xFFDDD4C6),
    inkPrimary = Color(0xFF2B211A),
    inkSecondary = Color(0xFF665A51),
    tickMark = Color(0xFF9B8E83),
    accent = Color(0xFFBD4B26),
    onAccent = Color(0xFFFDFBF8),
    ringPaused = Color(0xFF968A7E),
    isDark = false,
)

private val LocalTokens = staticCompositionLocalOf { DarkTokens }

/** The current colour tokens. */
val tokens: Tokens
    @Composable @ReadOnlyComposable get() = LocalTokens.current

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Inter for everything. Tabular numbers (tnum) only on the numeric styles, so hyphens stay narrow. */
val Inter = FontFamily(
    variable(R.font.inter, 400),
    variable(R.font.inter, 500),
    variable(R.font.inter, 600),
    variable(R.font.inter, 700),
)

/** Newsreader, for book titles only. */
val Newsreader = FontFamily(
    variable(R.font.newsreader, 400),
    variable(R.font.newsreader, 500),
    variable(R.font.newsreader, 600),
)

private const val TNUM = "tnum"

/**
 * The type scale: 18/15/13sp body sizes, plus the
 * 20sp screen title and the 36/30sp dial digits. Nothing smaller than 13sp.
 */
object Type {
    val title = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp)
    val heading = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp)
    val bodyMedium = body.copy(fontWeight = FontWeight.Medium)
    val bodyBold = body.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = TNUM)
    val caption = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val captionMedium = caption.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = TNUM)
    val captionBold = caption.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = TNUM)
    val bookTitle = TextStyle(fontFamily = Newsreader, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp)
    val dial = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 36.sp, fontFeatureSettings = TNUM)
}

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun ReadingClockTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = if (dark) DarkTokens else LightTokens
    val scheme = if (dark) {
        darkColorScheme(
            primary = t.accent, onPrimary = t.onAccent,
            secondary = t.accent, onSecondary = t.onAccent,
            background = t.surface, onBackground = t.inkPrimary,
            surface = t.surface, onSurface = t.inkPrimary,
            surfaceVariant = t.surfaceElevated, onSurfaceVariant = t.inkSecondary,
            surfaceContainer = t.surface, surfaceContainerLow = t.surface,
            surfaceContainerHigh = t.surfaceElevated, surfaceContainerHighest = t.surfaceElevated,
            surfaceContainerLowest = t.surface,
            outline = t.tickMark, outlineVariant = t.ringTrack,
            secondaryContainer = t.surfaceElevated, onSecondaryContainer = t.inkPrimary,
            inverseSurface = t.inkPrimary, inverseOnSurface = t.surface,
            inversePrimary = LightTokens.accent,
        )
    } else {
        lightColorScheme(
            primary = t.accent, onPrimary = t.onAccent,
            secondary = t.accent, onSecondary = t.onAccent,
            background = t.surface, onBackground = t.inkPrimary,
            surface = t.surface, onSurface = t.inkPrimary,
            surfaceVariant = t.surfaceElevated, onSurfaceVariant = t.inkSecondary,
            surfaceContainer = t.surface, surfaceContainerLow = t.surface,
            surfaceContainerHigh = t.surfaceElevated, surfaceContainerHighest = t.surfaceElevated,
            surfaceContainerLowest = t.surface,
            outline = t.tickMark, outlineVariant = t.ringTrack,
            secondaryContainer = t.surfaceElevated, onSecondaryContainer = t.inkPrimary,
            inverseSurface = t.inkPrimary, inverseOnSurface = t.surface,
            inversePrimary = DarkTokens.accent,
        )
    }
    // Every Material style maps onto the three body sizes, so stock components never go below 13sp.
    val typography = Typography(
        displayLarge = Type.title, displayMedium = Type.title, displaySmall = Type.title,
        headlineLarge = Type.title, headlineMedium = Type.title, headlineSmall = Type.title,
        titleLarge = Type.title, titleMedium = Type.heading, titleSmall = Type.bodyMedium,
        bodyLarge = Type.body, bodyMedium = Type.body, bodySmall = Type.caption,
        labelLarge = Type.bodyMedium, labelMedium = Type.captionMedium, labelSmall = Type.captionMedium,
    )
    CompositionLocalProvider(LocalTokens provides t) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
