package app.readingclock.ui.share

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.ui.Segmented
import app.readingclock.ui.SwitchRow
import app.readingclock.ui.sheets.AppSheet
import app.readingclock.ui.sheets.SheetButtons
import app.readingclock.ui.sheets.SheetTitle
import app.readingclock.ui.theme.DarkTokens
import app.readingclock.ui.theme.LightTokens
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The way to the share sheet, at the top right of a page or sheet. */
@Composable
fun ShareButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Share a picture" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.app_ic_share), null, tint = tokens.inkSecondary)
    }
}

private data class Choice(val dark: Boolean, val timed: Boolean, val signed: Boolean)

private class Drawn(val bitmap: Bitmap, val choice: Choice)

/** How often, and how long apart, covers that aren't here are looked for again: they may be loading. */
private const val COVER_TRIES = 6
private const val COVER_WAIT_MS = 500L

/**
 * [picture] as it will be sent, with the few things to choose about it. Nothing leaves the phone until
 * an app is picked in Android's own share sheet.
 */
@Composable
fun ShareSheet(picture: SharePicture, onDismiss: () -> Unit) {
    val t = tokens
    val context = LocalContext.current
    val app = context.applicationContext as ReadingClockApp
    val scope = rememberCoroutineScope()
    var dark by rememberSaveable { mutableStateOf(t.isDark) }
    var timed by rememberSaveable { mutableStateOf(true) }
    var signed by rememberSaveable { mutableStateOf(true) }
    val choice = Choice(dark, timed, signed)
    val withoutTime = remember(picture) { picture.withoutTime() }
    val shown = if (timed) picture else withoutTime ?: picture
    val accent = remember { app.accents.last }

    val painter = remember { PicturePainter(app) }
    var covers by remember { mutableStateOf<Map<String, Bitmap>?>(null) }
    var drawn by remember { mutableStateOf<Drawn?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    LaunchedEffect(picture) {
        withContext(Dispatchers.Default) {
            val wanted = painter.coversWanted(picture)
            var found = painter.covers(picture)
            covers = found
            // Drawn without them meanwhile, and again when more have arrived.
            repeat(COVER_TRIES) {
                if (found.size >= wanted) return@withContext
                delay(COVER_WAIT_MS)
                val now = painter.covers(picture, found)
                if (now.size > found.size) covers = now
                found = now
            }
        }
    }
    LaunchedEffect(picture, choice, covers) {
        val ready = covers ?: return@LaunchedEffect
        try {
            val colours = (if (dark) DarkTokens else LightTokens).with(accent)
            drawn = Drawn(withContext(Dispatchers.Default) { painter.draw(shown, colours, signed, ready) }, choice)
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Couldn't make the picture"
        }
    }

    AppSheet(onDismiss) {
        Column {
            SheetTitle("Share a picture")
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.5f).dp)
                            .aspectRatio(PicturePainter.WIDTH / PicturePainter.HEIGHT.toFloat(), matchHeightConstraintsFirst = true)
                            .clip(shape).background(t.surfaceElevated).border(1.dp, t.ringTrack, shape),
                    ) {
                        drawn?.let {
                            val image = remember(it) { it.bitmap.asImageBitmap() }
                            Image(image, contentDescription = shown.description, filterQuality = FilterQuality.Medium, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
                Segmented(listOf(true to "Dark", false to "Light"), dark, { dark = it }, Modifier.fillMaxWidth().padding(top = 16.dp))
                if (withoutTime != null) SwitchRow("Show reading time", null, timed, horizontalPadding = 0.dp) { timed = it }
                SwitchRow("Show the app's name", null, signed, horizontalPadding = 0.dp) { signed = it }
                error?.let { Text(it, style = Type.caption, color = t.inkSecondary) }
            }
            // Never one that isn't what was chosen, just after a change.
            val current = drawn?.takeIf { it.choice == choice }
            SheetButtons(onDelete = null, saveLabel = "Share", saveEnabled = current != null && !sending) {
                val bitmap = current?.bitmap ?: return@SheetButtons
                sending = true
                scope.launch {
                    try {
                        context.startActivity(app.portability.sharePicture(bitmap, shown.fileName, shown.description))
                        error = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = "Couldn't share the picture"
                    } finally {
                        sending = false
                    }
                }
            }
        }
    }
}
