package app.readingclock.widget

import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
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
import androidx.glance.unit.ColorProvider
import app.readingclock.R
import app.readingclock.domain.Ground
import app.readingclock.domain.Rgb
import app.readingclock.domain.SpineColors

/**
 * The large (4×4) widget: dial and controls, the current book with its cover, page and time left,
 * and the last 7 days. The only widget with a cover or time left.
 */
class LargeWidget : HomeWidget(withBook = true) {
    @Composable
    override fun Content(data: WidgetData) {
        val size = LocalSize.current
        val fontScale = LocalContext.current.resources.configuration.fontScale
        val d = LargeDimens.of(size.width.value, size.height.value, fontScale)
        Column(
            modifier = widgetSurface().padding(vertical = d.padding.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(start = d.padding.dp, end = LargeDimens.EDGE.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Dial(data.face, d.dial, DialDimens.stroke(d.dial))
                Spacer(GlanceModifier.width(LargeDimens.GAP.dp))
                Column(modifier = GlanceModifier.width(d.side.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    StatusLabel(data.face.running)
                    Spacer(GlanceModifier.height(8.dp))
                    ControlRow(data, edgeDp = 0f, stepWidthDp = d.stepWidth, fitLabels = true)
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            BookRow(data, d)
            if (d.showWeek) {
                Spacer(GlanceModifier.defaultWeight())
                WeekStrip(data.week, d.weekWidth, d.weekBarArea)
            }
        }
    }
}

/** Cover, title, page and time left; without a book, the same strip as on the other widgets. */
@Composable
private fun BookRow(data: WidgetData, d: LargeDimens) {
    val context = LocalContext.current
    val title = data.snapshot.activeBookTitle
    if (title == null) {
        BookStrip(data, marginDp = d.padding, heightDp = d.book, emptyLines = 2)
        return
    }
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(horizontal = d.padding.dp)
            .height(d.book.dp)
            .clickable(openBooks(context)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(data, d)
        Spacer(GlanceModifier.width(LargeDimens.GAP.dp))
        val lines = listOf(R.id.widget_book_page to data.book?.pageText, R.id.widget_book_left to data.book?.timeLeftText)
        val views = RemoteViews(context.packageName, R.layout.widget_book_details)
        views.setTextViewText(R.id.widget_book_title, title)
        views.setTextViewTextSize(R.id.widget_book_title, TypedValue.COMPLEX_UNIT_DIP, LargeDimens.TITLE_SP * d.textScale)
        views.setInt(R.id.widget_book_title, "setMaxLines", d.titleLines(details = lines.count { it.second != null }))
        lines.forEach { (id, text) ->
            views.setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
            views.setTextViewText(id, text)
            views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, LargeDimens.DETAIL_SP * d.textScale)
        }
        AndroidRemoteViews(views, GlanceModifier.defaultWeight())
    }
}

/** The cover over the book's spine colour, as in the app's list; the colour alone when there is no picture on the phone. */
@Composable
private fun Cover(data: WidgetData, d: LargeDimens) {
    val color = Rgb.parse(data.snapshot.activeBookSpineColor)
    // A very light or very dark colour gets an outline. It shows only in the mode that needs it: in the other it is the same colour.
    val outlined = color != null && Ground.entries.any { SpineColors.needsOutline(color, it) }
    val outline = if (outlined) 1f else 0f
    val edge = color?.let { dayNight(SpineColors.outline(it, Ground.LIGHT), SpineColors.outline(it, Ground.DARK)) } ?: WidgetColors.ringPaused
    val fill = color?.let { ColorProvider(Color(it)) } ?: WidgetColors.ringPaused
    Box(
        modifier = GlanceModifier
            .size(d.coverWidth.dp, d.book.dp)
            .cornerRadius(4.dp)
            .background(edge)
            .padding(outline.dp),
    ) {
        Box(
            modifier = GlanceModifier.fillMaxSize().cornerRadius((4f - outline).dp).background(fill),
            contentAlignment = Alignment.Center,
        ) {
            data.book?.cover?.let { Image(ImageProvider(it), null, GlanceModifier.fillMaxSize(), ContentScale.Fit) }
        }
    }
}
