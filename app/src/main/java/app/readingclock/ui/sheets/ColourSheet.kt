package app.readingclock.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.domain.Accent
import app.readingclock.domain.Hsv
import app.readingclock.domain.Rgb
import app.readingclock.ui.BookCover
import app.readingclock.ui.SwatchFrame
import app.readingclock.ui.parseHex
import app.readingclock.ui.theme.DarkTokens
import app.readingclock.ui.theme.LightTokens
import app.readingclock.ui.theme.Tokens
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Any colour at all: hue and saturation on a wheel, brightness on a slider, or typed as hex.
 * [initial] and what [onSave] gets are "#RRGGBB". [preview] shows the colour in use.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColourSheet(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit, preview: @Composable (String) -> Unit) {
    val t = tokens
    val start = rememberSaveable { Rgb.parse(initial) ?: Accent.ORANGE.dark }
    var hue by rememberSaveable { mutableFloatStateOf(Hsv.of(start).hue) }
    var saturation by rememberSaveable { mutableFloatStateOf(Hsv.of(start).saturation) }
    var value by rememberSaveable { mutableFloatStateOf(Hsv.of(start).value) }
    // Six digits without the #. While a new one is being typed, the wheel stays at the last whole colour.
    var digits by rememberSaveable { mutableStateOf(Rgb.hex(start).drop(1)) }

    val hsv = Hsv(hue, saturation, value)
    fun set(new: Hsv) {
        hue = new.hue; saturation = new.saturation; value = new.value
    }
    fun pick(new: Hsv) {
        set(new)
        digits = Rgb.hex(new.toRgb()).drop(1)
    }

    AppSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
            SheetTitle(title)
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                ColourWheel(hsv, ::pick, Modifier.widthIn(max = 232.dp).fillMaxWidth().aspectRatio(1f))
            }
            Text("Brightness", style = Type.body, color = t.inkSecondary, modifier = Modifier.padding(top = 8.dp))
            val full = Color(hsv.copy(value = 1f).toRgb())
            Slider(
                value = value,
                onValueChange = { pick(hsv.copy(value = it)) },
                colors = SliderDefaults.colors(thumbColor = t.inkPrimary),
                track = {
                    Box(
                        Modifier.fillMaxWidth().height(16.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Black, full)), CircleShape)
                            .border(1.dp, t.tickMark, CircleShape),
                    )
                },
                modifier = Modifier.semantics {
                    contentDescription = "Brightness"
                    stateDescription = "${(value * 100).roundToInt()} percent"
                },
            )
            OutlinedTextField(
                value = digits,
                onValueChange = { text ->
                    digits = text.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                    typed(digits)?.let { set(Hsv.of(it, like = hsv)) }
                },
                label = { Text("Hex code", style = Type.caption) },
                prefix = { Text("#", style = Type.body) },
                singleLine = true,
                textStyle = Type.body,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
            )
            preview(Rgb.hex(hsv.toRgb()))
            SheetButtons(onDelete = null, saveLabel = "Save", saveEnabled = typed(digits) != null) {
                onSave("#$digits")
                onDismiss()
            }
        }
    }
}

private fun typed(digits: String): Int? = digits.takeIf { it.length == 6 }?.let(Rgb::parse)

/**
 * Hue goes round from red on the right, saturation from the middle outwards. A screen reader gets
 * it as a slider for the hue, with actions for the saturation.
 */
@Composable
private fun ColourWheel(hsv: Hsv, onPick: (Hsv) -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(hsv)
    val pick by rememberUpdatedState(onPick)
    val markerRadius = 12.dp
    val hues = (0..6).map { Color(Hsv(it * 60f, 1f, 1f).toRgb()) }

    fun saturate(by: Float): Boolean {
        pick(latest.copy(saturation = (latest.saturation + by).coerceIn(0f, 1f)))
        return true
    }
    Canvas(
        modifier
            .semantics {
                contentDescription = "Colour wheel, hue"
                stateDescription = "${hsv.hue.roundToInt()} degrees, saturation ${(hsv.saturation * 100).roundToInt()} percent"
                progressBarRangeInfo = ProgressBarRangeInfo(hsv.hue, 0f..360f, steps = 35)
                setProgress { pick(latest.copy(hue = it.coerceIn(0f, 360f))); true }
                customActions = listOf(
                    CustomAccessibilityAction("More saturated") { saturate(0.1f) },
                    CustomAccessibilityAction("Less saturated") { saturate(-0.1f) },
                )
            }
            .pointerInput(Unit) {
                val radius = min(size.width, size.height) / 2f - markerRadius.toPx()
                fun at(p: Offset): Hsv {
                    val from = p - Offset(size.width / 2f, size.height / 2f)
                    val angle = (atan2(from.y, from.x) * 180 / PI.toFloat() + 360) % 360
                    return latest.copy(hue = angle, saturation = (from.getDistance() / radius).coerceAtMost(1f))
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // The corners are outside the wheel; a swipe there still scrolls the sheet.
                    if ((down.position - Offset(size.width / 2f, size.height / 2f)).getDistance() > size.width / 2f) return@awaitEachGesture
                    down.consume()
                    pick(at(down.position))
                    drag(down.id) { it.consume(); pick(at(it.position)) }
                }
            },
    ) {
        val radius = size.minDimension / 2 - markerRadius.toPx()
        drawCircle(Brush.sweepGradient(hues, center), radius)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, radius), radius)
        drawCircle(Color.Black.copy(alpha = 1 - hsv.value), radius)

        val angle = hsv.hue * PI.toFloat() / 180
        val marker = center + Offset(cos(angle), sin(angle)) * (hsv.saturation * radius)
        // White in a dark rim shows on any colour.
        drawCircle(Color(hsv.toRgb()), markerRadius.toPx() - 2.dp.toPx(), marker)
        drawCircle(Color.White, markerRadius.toPx() - 2.5.dp.toPx(), marker, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black.copy(alpha = 0.6f), markerRadius.toPx() - 0.5.dp.toPx(), marker, style = Stroke(1.dp.toPx()))
    }
}

/** The accent as it will look in both modes: a ring, a button and text. */
@Composable
fun AccentPreview(hex: String) {
    val picked = Rgb.parse(hex) ?: return
    val accent = Accent.of(picked)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentSample("Dark", DarkTokens.with(accent), Modifier.weight(1f))
        AccentSample("Light", LightTokens.with(accent), Modifier.weight(1f))
    }
    val changed = accent.dark != picked || accent.light != picked
    // Always there, so the sheet doesn't jump while the wheel is dragged.
    Text(
        if (changed) "Adjusted where needed to stay readable" else "Shown as picked",
        style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun AccentSample(label: String, t: Tokens, modifier: Modifier) {
    Row(
        modifier.background(t.surface, RoundedCornerShape(12.dp)).border(1.dp, tokens.ringTrack, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                drawCircle(t.ringTrack, (size.minDimension - stroke) / 2, style = Stroke(stroke))
                drawArc(
                    t.accent, -90f, 240f, false, Offset(stroke / 2, stroke / 2),
                    Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Box(Modifier.size(30.dp).background(t.accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.app_ic_play), null, tint = t.onAccent, modifier = Modifier.size(16.dp))
            }
        }
        Text(label, style = Type.captionMedium, color = t.accent, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
    }
}

/** The last swatch in a row of spine colours: opens the wheel. [picked] is the chosen colour when it isn't one of the others. */
@Composable
fun AnyColourSwatch(picked: String?, current: String, bookTitle: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) ColourSheet("Spine colour", current, onPick, { open = false }) { hex ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            BookCover(bookTitle.ifBlank { "Title" }, hex, null, Modifier.size(width = 96.dp, height = 144.dp))
        }
    }
    val hues = (0..6).map { Color(Hsv(it * 60f, 0.55f, 0.85f).toRgb()) }
    SwatchFrame(if (picked == null) "Any colour" else "Any colour, $picked", picked != null, modifier, { open = true }) {
        Box(Modifier.fillMaxSize().background(Brush.sweepGradient(hues), CircleShape), contentAlignment = Alignment.Center) {
            if (picked != null) Box(Modifier.size(20.dp).background(parseHex(picked, tokens.surface), CircleShape))
        }
    }
}
