package app.readingclock.ui.share

import android.graphics.Bitmap
import android.os.SystemClock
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
import androidx.compose.runtime.mutableStateMapOf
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

private data class Choice(val ground: PictureGround, val timed: Boolean, val signed: Boolean, val covered: Boolean)

/** The covers there are so far. [all] once no more will come. */
private class Covers(val here: Map<String, Bitmap>, val all: Boolean)

private class Drawn(val bitmap: Bitmap, val choice: Choice, val covers: Covers)

/** While covers come in, the picture is drawn again at most this often. */
private const val REDRAW_MS = 700L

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
    var ground by rememberSaveable { mutableStateOf(if (t.isDark) PictureGround.DARK else PictureGround.LIGHT) }
    var timed by rememberSaveable { mutableStateOf(true) }
    var signed by rememberSaveable { mutableStateOf(true) }
    var covered by rememberSaveable { mutableStateOf(true) }
    val choice = Choice(ground, timed, signed, covered)
    val withoutCovers = remember(picture) { (picture as? SharePicture.OfPeriod)?.withoutCovers() }
    // The time is all there is without the covers, so then it has no switch.
    val whole = if (covered) picture else withoutCovers ?: picture
    val withoutTime = remember(whole) { whole.withoutTime() }
    val shown = if (timed) whole else withoutTime ?: whole
    val accent = remember { app.accents.last }

    val painter = remember { PicturePainter(app) }
    // Apart for the picture with its covers and the one without, which needs other books' colours.
    val coversOf = remember { mutableStateMapOf<Boolean, Covers>() }
    val covers = coversOf[covered]
    var drawn by remember { mutableStateOf<Drawn?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }

    LaunchedEffect(picture, covered) {
        if (coversOf[covered]?.all == true) return@LaunchedEffect
        withContext(Dispatchers.Default) {
            val here = painter.covers(whole)
            // At once with what is on the phone, and again as the others come.
            val all = painter.missing(whole, here) == 0
            coversOf[covered] = Covers(here, all)
            if (all) return@withContext
            var last = SystemClock.elapsedRealtime()
            val found = painter.fetchMissing(whole, here) { some ->
                val now = SystemClock.elapsedRealtime()
                if (now - last >= REDRAW_MS) {
                    last = now
                    coversOf[covered] = Covers(some, all = false)
                }
            }
            coversOf[covered] = Covers(found, all = true)
        }
    }
    LaunchedEffect(picture, choice, covers) {
        val ready = covers ?: return@LaunchedEffect
        try {
            val bitmap = withContext(Dispatchers.Default) {
                val colours = if (ground == PictureGround.BOOK && shown is SharePicture.OfBook) painter.onOwnGround(shown, ready.here)
                else (if (ground == PictureGround.LIGHT) LightTokens else DarkTokens).with(accent)
                painter.draw(shown, colours, signed, ready.here)
            }
            drawn = Drawn(bitmap, choice, ready)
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
                            // With three switches a little lower, so that they all fit under it on most phones.
                            .heightIn(max = (LocalConfiguration.current.screenHeightDp * if (withoutCovers != null) 0.46f else 0.5f).dp)
                            .aspectRatio(PicturePainter.WIDTH / PicturePainter.HEIGHT.toFloat(), matchHeightConstraintsFirst = true)
                            .clip(shape).background(t.surfaceElevated).border(1.dp, t.ringTrack, shape),
                    ) {
                        drawn?.let {
                            val image = remember(it) { it.bitmap.asImageBitmap() }
                            Image(image, contentDescription = shown.description, filterQuality = FilterQuality.Medium, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
                Segmented(
                    listOfNotNull(PictureGround.DARK to "Dark", PictureGround.LIGHT to "Light", if (picture is SharePicture.OfBook) PictureGround.BOOK to "Book" else null),
                    ground, { ground = it }, Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                if (withoutCovers != null) SwitchRow("Show covers", null, covered, horizontalPadding = 0.dp) { covered = it }
                if (withoutTime != null) SwitchRow("Show reading time", null, timed, horizontalPadding = 0.dp) { timed = it }
                SwitchRow("Show the app's name", null, signed, horizontalPadding = 0.dp) { signed = it }
                error?.let { Text(it, style = Type.caption, color = t.inkSecondary) }
            }
            // Never one that isn't what was chosen, just after a change, or that waits for covers.
            val current = drawn?.takeIf { it.choice == choice && it.covers === covers && it.covers.all }
            SheetButtons(onDelete = null, saveLabel = if (covers?.all == false) "Loading covers…" else "Share", saveEnabled = current != null && !sending) {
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
