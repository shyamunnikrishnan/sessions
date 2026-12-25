package app.readingclock.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding

/**
 * The tall (2×4) home-screen widget. It has no history view: history
 * lives in the app.
 */
class TallWidget : HomeWidget() {
    @Composable
    override fun Content(data: WidgetData) = TallContent(data)
}

@Composable
private fun TallContent(data: WidgetData) {
    val size = LocalSize.current
    val d = TallDimens.of(size.width.value, size.height.value)
    val face = data.face

    Column(
        modifier = widgetSurface().padding(vertical = d.verticalPadding.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopRow(face.running)
        Spacer(GlanceModifier.defaultWeight())
        Dial(face, d.dial, d.ringStroke)
        Spacer(GlanceModifier.defaultWeight())
        BookStrip(data, d.bookStripMargin)
        if (d.showWeek) {
            Spacer(GlanceModifier.defaultWeight())
            WeekStrip(data.week, d.weekWidth, d.weekBarArea)
        }
        Spacer(GlanceModifier.defaultWeight())
        ControlRow(data, d.controlEdge, d.stepHitWidth)
    }
}

@Composable
private fun TopRow(running: Boolean) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(TallDimens.ROW.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusLabel(running, GlanceModifier.defaultWeight().padding(start = 12.dp))
    }
}
