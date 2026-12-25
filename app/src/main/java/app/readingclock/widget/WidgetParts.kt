package app.readingclock.widget

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.readingclock.MainActivity
import app.readingclock.R
import app.readingclock.domain.Accent
import app.readingclock.domain.Ground
import app.readingclock.domain.Rgb
import app.readingclock.domain.SpineColors
import app.readingclock.timer.ReadingNotification
import app.readingclock.timer.TimerActions

/** The accent this drawing uses, provided by [HomeWidget]. */
internal val LocalAccent = staticCompositionLocalOf { Accent.ORANGE }

/** Every colour the widgets use. Each is a pair for day and night, and the launcher picks. */
internal object WidgetColors {
    val accent: ColorProvider
        @Composable get() = LocalAccent.current.let { dayNight(it.light, it.dark) }
    val onAccent = ColorProvider(R.color.on_accent)
    val surface = ColorProvider(R.color.surface)
    val surfaceElevated = ColorProvider(R.color.surface_elevated)
    val ringTrack = ColorProvider(R.color.ring_track)
    val ringPaused = ColorProvider(R.color.ring_paused)
    val tickMark = ColorProvider(R.color.tick_mark)
    val inkPrimary = ColorProvider(R.color.ink_primary)
    val inkSecondary = ColorProvider(R.color.ink_secondary)
}

private fun dayNight(day: Int, night: Int): ColorProvider = ColorProvider(day = Color(day), night = Color(night))

private fun tint(color: ColorProvider) = ColorFilter.tint(color)

/** The widget's own background, filling the box the launcher gives. */
internal fun widgetSurface(): GlanceModifier = GlanceModifier
    .fillMaxSize()
    .appWidgetBackground()
    .background(WidgetColors.surface)
    .cornerRadius(android.R.dimen.system_app_widget_background_radius)

/** "Reading" or "Paused". */
@Composable
internal fun StatusLabel(running: Boolean, modifier: GlanceModifier = GlanceModifier) {
    val context = LocalContext.current
    Text(
        text = context.getString(if (running) R.string.widget_reading else R.string.widget_paused),
        maxLines = 1,
        style = TextStyle(
            color = if (running) WidgetColors.accent else WidgetColors.inkSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        ),
        modifier = modifier,
    )
}

@Composable
internal fun Dial(face: ClockFace, sizeDp: Float, strokeDp: Float) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val ring = WidgetBitmaps.ring(sizeDp, strokeDp, face.progress, density)
    val full = GlanceModifier.fillMaxSize()
    Box(
        modifier = GlanceModifier.size(sizeDp.dp).clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(ring.track), context.getString(R.string.widget_dial), full, ContentScale.FillBounds, tint(WidgetColors.ringTrack))
        Image(ImageProvider(ring.ticks), null, full, ContentScale.FillBounds, tint(WidgetColors.tickMark))
        if (face.progress > 0f) {
            val arc = if (face.ringIsAccent) WidgetColors.accent else WidgetColors.ringPaused
            Image(ImageProvider(ring.progress), null, full, ContentScale.FillBounds, tint(arc))
        }
        AndroidRemoteViews(clockViews(context, face, sizeDp, strokeDp, LocalAccent.current), full)
    }
}

/** A real Chronometer while running; fixed text in the same style while paused. */
private fun clockViews(context: Context, face: ClockFace, sizeDp: Float, strokeDp: Float, accent: Accent): RemoteViews {
    val id = R.id.widget_clock
    val views = RemoteViews(
        context.packageName,
        if (face.running) R.layout.widget_clock_live else R.layout.widget_clock_static,
    )
    if (face.running) {
        views.setChronometer(id, face.baseElapsedMs, face.format, true)
        views.setChronometerCountDown(id, face.countDown)
    } else {
        views.setTextViewText(id, face.text)
    }
    views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, digitSizeDp(context, face, sizeDp, strokeDp))
    // Set either way: the launcher keeps the view from the last redraw, with the colour it had.
    if (face.accentDigits) views.setColorInt(id, "setTextColor", accent.light, accent.dark)
    else views.setColorStateList(id, "setTextColor", R.color.ink_primary)
    return views
}

/**
 * Digit size by the dial's size (spec 4.A.2), shrunk if needed so the widest string fits inside
 * the ticks at any font scale.
 */
private fun digitSizeDp(context: Context, face: ClockFace, sizeDp: Float, strokeDp: Float): Float {
    val wanted = DialDimens.digitSp(sizeDp, face.longDigits) * context.resources.configuration.fontScale
    val paint = Paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = 100f }
    val widthPer100 = paint.measureText(face.widestText).coerceAtLeast(1f)
    return minOf(wanted, DialDimens.digitWidth(sizeDp, strokeDp) * 100f / widthPer100)
}

/** Opens the app on the Rolodex, to pick another book. */
internal fun openBooks(context: Context): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, MainActivity.OPEN_ROLODEX),
)

/** The book's spine colour and title, or "Choose a book". The defaults are the tall widget's. */
@Composable
internal fun BookStrip(
    data: WidgetData,
    marginDp: Float,
    heightDp: Float = TallDimens.ROW,
    titleSp: Float = 11f,
    titleLines: Int = 2,
    emptyLines: Int = 1,
) {
    val context = LocalContext.current
    val snap = data.snapshot
    Box(modifier = GlanceModifier.fillMaxWidth().padding(horizontal = marginDp.dp)) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clickable(openBooks(context))
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val title = snap.activeBookTitle
            if (title != null) {
                Box(
                    modifier = GlanceModifier
                        .size(4.dp, 22.dp)
                        .cornerRadius(2.dp)
                        .background(spineMarker(snap.activeBookSpineColor)),
                ) {}
                Spacer(GlanceModifier.width(8.dp))
                val views = RemoteViews(context.packageName, R.layout.widget_book_title)
                views.setTextViewText(R.id.widget_book_title, title)
                views.setTextViewTextSize(R.id.widget_book_title, TypedValue.COMPLEX_UNIT_SP, titleSp)
                views.setInt(R.id.widget_book_title, "setMaxLines", titleLines)
                AndroidRemoteViews(views, GlanceModifier.defaultWeight())
            } else {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_book_add),
                    contentDescription = null,
                    colorFilter = tint(WidgetColors.inkSecondary),
                    modifier = GlanceModifier.size(16.dp), // the glyph spans 18/24: ~12–14dp
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = context.getString(R.string.widget_choose_book),
                    maxLines = emptyLines,
                    style = TextStyle(color = WidgetColors.inkSecondary, fontSize = 13.sp),
                )
            }
        }
    }
}

/** A spine colour as a marker: darker in light mode or lighter in dark mode when it would vanish there, as white does. */
internal fun spineMarker(hex: String?): ColorProvider =
    Rgb.parse(hex).let { if (it == null) WidgetColors.ringPaused else dayNight(SpineColors.marker(it, Ground.LIGHT), SpineColors.marker(it, Ground.DARK)) }

internal fun spineColor(hex: String?): ColorProvider =
    Rgb.parse(hex).let { if (it == null) WidgetColors.ringPaused else ColorProvider(Color(it)) }

@Composable
internal fun WeekStrip(week: WeekStats, widthDp: Float, barAreaDp: Float) {
    val context = LocalContext.current
    val bars = WidgetBitmaps.bars(week, widthDp, barAreaDp, context.resources.displayMetrics.density)
    val area = GlanceModifier.size(widthDp.dp, barAreaDp.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = area) {
            Image(ImageProvider(bars.track), context.getString(R.string.widget_week), area, ContentScale.FillBounds, tint(WidgetColors.ringTrack))
            Image(ImageProvider(bars.goalLine), null, area, ContentScale.FillBounds, tint(WidgetColors.tickMark))
            Image(ImageProvider(bars.accent), null, area, ContentScale.FillBounds, tint(WidgetColors.accent))
        }
        Spacer(GlanceModifier.height(TallDimens.WEEK_GAP.dp))
        Row(modifier = GlanceModifier.width(widthDp.dp)) {
            week.days.forEach { day ->
                Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                    Text(
                        text = day.letter,
                        maxLines = 1,
                        style = TextStyle(
                            color = if (day.isToday) WidgetColors.inkPrimary else WidgetColors.inkSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
    }
}

private fun tap(context: Context, action: String): Action = actionSendBroadcast(TimerActions.intent(context, action))

@Composable
internal fun PlayButton(running: Boolean) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .size(TallDimens.CONTROL.dp)
            .cornerRadius(24.dp)
            .background(WidgetColors.accent)
            .clickable(tap(context, TimerActions.TOGGLE)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(if (running) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
            contentDescription = context.getString(if (running) R.string.widget_pause else R.string.widget_play),
            colorFilter = tint(WidgetColors.onAccent),
            modifier = GlanceModifier.size(24.dp), // the glyph spans ~19dp
        )
    }
}

/** −step, Play/Pause, +step. [fitLabels] keeps large text inside the pills; the tall widget leaves it as it is. */
@Composable
internal fun ControlRow(data: WidgetData, edgeDp: Float, stepWidthDp: Float, fitLabels: Boolean = false) {
    val context = LocalContext.current
    val step = ReadingNotification.formatStep(data.snapshot.stepSeconds)
    val label = if (fitLabels) stepLabelSize(context, "−$step", stepWidthDp) else 13.sp

    Row(
        modifier = GlanceModifier.fillMaxWidth().height(TallDimens.CONTROL.dp).padding(horizontal = edgeDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton("−$step", label, context.getString(R.string.widget_step_back, step), stepWidthDp, tap(context, TimerActions.STEP_BACK))
        Spacer(GlanceModifier.defaultWeight())
        PlayButton(data.face.running)
        Spacer(GlanceModifier.defaultWeight())
        StepButton("+$step", label, context.getString(R.string.widget_step_forward, step), stepWidthDp, tap(context, TimerActions.STEP_FORWARD))
    }
}

/** 13sp, or less at large text sizes, so that "−30s" stays inside its pill. */
private fun stepLabelSize(context: Context, text: String, widthDp: Float): TextUnit {
    val scale = context.resources.configuration.fontScale
    val paint = Paint().apply { typeface = Typeface.DEFAULT_BOLD; textSize = 100f }
    val fits = (widthDp - STEP_INSET - 8f) * 100f / paint.measureText(text).coerceAtLeast(1f)
    return (minOf(13f * scale, fits) / scale).sp
}

/** How much narrower a step pill is than its target. */
private const val STEP_INSET = 4f

/** A 48dp-tall target wrapping a 36dp pill. */
@Composable
private fun StepButton(label: String, labelSize: TextUnit, description: String, widthDp: Float, action: Action) {
    Box(
        modifier = GlanceModifier
            .size(widthDp.dp, TallDimens.CONTROL.dp)
            .clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier
                .size((widthDp - STEP_INSET).dp, 36.dp)
                .cornerRadius(18.dp)
                .background(WidgetColors.surfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(color = WidgetColors.inkSecondary, fontSize = labelSize, fontWeight = FontWeight.Bold),
            )
        }
    }
}
