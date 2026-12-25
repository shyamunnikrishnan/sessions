package app.readingclock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.readingclock.ReadingClockApp
import app.readingclock.domain.NamedColour
import app.readingclock.domain.Rgb
import app.readingclock.domain.SpineColors
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import coil3.compose.AsyncImage

fun parseHex(hex: String?, fallback: Color): Color = Rgb.parse(hex)?.let { Color(it) } ?: fallback

/** A spine colour as a background. One that would vanish, such as white in light mode, gets an outline. */
@Composable
fun Modifier.spineFill(hex: String?, shape: Shape): Modifier {
    val t = tokens
    val outlined = Rgb.parse(hex)?.let { SpineColors.needsOutline(it, t.ground) } == true
    return background(parseHex(hex, t.ringTrack), shape)
        .then(if (outlined) Modifier.border(1.dp, t.tickMark, shape) else Modifier)
}

/** A title, an optional caption and a switch; the whole row toggles it. */
@Composable
fun SwitchRow(title: String, caption: String?, checked: Boolean, horizontalPadding: Dp = 20.dp, onChange: (Boolean) -> Unit) {
    val t = tokens
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (caption == null) 56.dp else 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = Type.body, color = t.inkPrimary)
            if (caption != null) Text(caption, style = Type.caption, color = t.inkSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = t.onAccent, checkedTrackColor = t.accent,
                uncheckedThumbColor = t.inkSecondary, uncheckedTrackColor = t.surfaceElevated, uncheckedBorderColor = t.tickMark,
            ),
        )
    }
}

/** A 1dp `ring_track` divider: the only way sections are separated. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(tokens.ringTrack))
}

/** One line of a summary or report: what it is, and its value in bold. */
@Composable
fun Fact(label: String, value: String) {
    // A value that doesn't fit beside its label, at large text sizes, goes under it.
    FlowRow(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.body, color = tokens.inkSecondary, modifier = Modifier.padding(end = 12.dp))
        Text(value, style = Type.bodyBold, color = tokens.inkPrimary)
    }
}

/** 18sp heading on the left, optional 13sp accent text action on the right. */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}, modifier: Modifier = Modifier) {
    Row(
        // The action's own padding reaches past the margin, so that its text ends on it.
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp, end = if (action == null) 20.dp else 20.dp - ACTION_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Type.heading, color = tokens.inkPrimary, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        if (action != null) TextAction(action, onAction)
    }
}

/** Room round the text of a [TextAction], for its touch area. */
private val ACTION_PADDING = 8.dp

/** Lines the text of a [TextAction] up with what is above and below it on the left; its touch area reaches past that. */
fun Modifier.flushStart(): Modifier = offset(x = -ACTION_PADDING)

/** The same on the right. */
fun Modifier.flushEnd(): Modifier = offset(x = ACTION_PADDING)

@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ACTION_PADDING),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.captionMedium, color = tokens.accent)
    }
}

/** Muted pill button (`surface_elevated`), as used for ±step. */
@Composable
fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    selected: Boolean = false,
    enabled: Boolean = true,
    horizontalPadding: Dp = 16.dp,
) {
    val t = tokens
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(if (selected) t.accent else t.surfaceElevated)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = Type.captionBold,
            color = when {
                selected -> t.onAccent
                enabled -> t.inkSecondary
                else -> t.inkSecondary.copy(alpha = 0.4f)
            },
            maxLines = 1,
        )
    }
}

/** Connected segmented control. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val t = tokens
    val density = LocalDensity.current
    Row(
        modifier
            .height(40.dp)
            // Not clipped: that would also cut the options' touch areas, which are taller than the control.
            .background(t.surfaceElevated, RoundedCornerShape(20.dp))
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(17.dp))
                    .background(if (on) t.accent else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                // Larger than this, "Time per book" no longer fits in half the width.
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.6f))) {
                    Text(label, style = Type.captionMedium, color = if (on) t.onAccent else t.inkSecondary, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The 6×24dp book spine bar in log rows. */
@Composable
fun SpineBar(color: String?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 6.dp, height = 24.dp)
            .spineFill(color, RoundedCornerShape(2.dp)),
    )
}

/**
 * A book's cover: the cached Open Library image when there is one, over a generated literary
 * cover (spine colour plus the title in Newsreader) that shows offline or while loading.
 * With [fill], an image that has almost the shape of a book loses a thin edge rather than leaving one.
 */
@Composable
fun BookCover(title: String, spineColor: String, coverUrl: String?, modifier: Modifier = Modifier, showTitle: Boolean = true, titleStyle: TextStyle = Type.bookTitle, fill: Boolean = false) {
    // The generated title hides once a real cover has loaded, so it never peeks out beside it.
    var loaded by remember(coverUrl) { mutableStateOf(false) }
    var bookShaped by remember(coverUrl) { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext as ReadingClockApp
    Box(modifier.spineFill(spineColor, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
        if (showTitle && !loaded) {
            Text(
                title,
                style = titleStyle,
                color = Rgb.parse(spineColor)?.let { Color(SpineColors.textOn(it)) } ?: tokens.inkPrimary,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = if (titleStyle == Type.bookTitle) 10.dp else 4.dp),
            )
        }
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = if (fill && bookShaped) ContentScale.Crop else ContentScale.Fit,
                onSuccess = {
                    loaded = true
                    val size = it.painter.intrinsicSize
                    bookShaped = size.isSpecified && size.width / size.height in 0.57f..0.78f
                    app.accents.coverShown(coverUrl)
                },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** A row of three cells used in sheets: label, value and controls. */
@Composable
fun SheetRow(label: String, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, style = Type.body, color = tokens.inkSecondary, modifier = Modifier.width(72.dp))
        content()
    }
}

/**
 * Ready-made colours, six in a row, with "More options" for [more]. [chosen] is the current colour
 * and has the ring, unless none is in use: then [active] is false. [earlier] is the colour before
 * any change here: one picked in 1.1, which had a colour wheel, is in neither list and gets a
 * swatch of its own.
 * [shown] turns a colour into what its swatch looks like.
 */
@Composable
fun ColourChoices(
    main: List<NamedColour>,
    more: List<NamedColour>,
    chosen: String,
    earlier: String?,
    active: Boolean = true,
    shown: (String) -> String = { it },
    onPick: (String) -> Unit,
) {
    fun List<NamedColour>.has(hex: String) = any { it.hex.equals(hex, ignoreCase = true) }
    var opened by rememberSaveable { mutableStateOf(false) }
    // Kept after another colour is picked, so there is a way back to it.
    var kept by rememberSaveable { mutableStateOf<String?>(null) }
    val own = listOfNotNull(chosen, earlier).firstOrNull { !main.has(it) && !more.has(it) } ?: kept
    val open = opened || (active && !main.has(chosen))
    val colours = main + if (open) more + listOfNotNull(own?.let { NamedColour("Your own colour", it) }) else emptyList()

    // The circles, not their touch areas, start and end where the text above them does.
    Column(Modifier.widthIn(max = 400.dp).bleed((SWATCH_TOUCH - SWATCH) / 2).selectableGroup()) {
        colours.chunked(PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { (name, hex) ->
                    Swatch(name, shown(hex), active && hex.equals(chosen, ignoreCase = true), Modifier.width(SWATCH_TOUCH)) {
                        opened = open
                        kept = own
                        onPick(hex)
                    }
                }
                repeat(PER_ROW - row.size) { Spacer(Modifier.width(SWATCH_TOUCH)) }
            }
        }
    }
    if (!open) TextAction("More options", { opened = true }, Modifier.flushStart())
}

private const val PER_ROW = 6
private val SWATCH = 32.dp
private val SWATCH_TOUCH = 48.dp

/** Makes something wider than its place by [by] on both sides, over the margins around it. */
fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout((placeable.width - extra).coerceAtLeast(0), placeable.height) { placeable.place(-extra / 2, 0) }
}

/** A small round swatch for picking a colour. */
@Composable
private fun Swatch(name: String, hex: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // The ring round the chosen one is the ink colour. A swatch much like it gets a gap, or the ring wouldn't show.
    val ink = tokens.inkPrimary
    val gap = selected && Rgb.parse(hex)?.let { Rgb.contrast(it, ink.toArgb()) < 1.5 } == true
    Box(
        modifier
            .height(SWATCH_TOUCH)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(SWATCH)) {
            Box(Modifier.fillMaxSize().padding(if (gap) 5.dp else 0.dp).spineFill(hex, CircleShape))
            if (selected) Box(Modifier.fillMaxSize().border(2.dp, ink, CircleShape))
        }
    }
}
