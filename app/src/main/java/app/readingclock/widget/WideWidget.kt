package app.readingclock.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width

/** The wide (4×2) widget: the dial on the left, the book over the controls on the right. */
class WideWidget : HomeWidget() {
    @Composable
    override fun Content(data: WidgetData) {
        val size = LocalSize.current
        val fontScale = LocalContext.current.resources.configuration.fontScale
        val d = WideDimens.of(size.width.value, size.height.value, fontScale)
        Row(
            modifier = widgetSurface().padding(start = d.padding.dp, end = WideDimens.EDGE.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dial(data.face, d.dial, DialDimens.stroke(d.dial))
            Spacer(GlanceModifier.width(WideDimens.GAP.dp))
            Column(modifier = GlanceModifier.width(d.side.dp)) {
                BookStrip(
                    data, marginDp = 0f, heightDp = d.bookHeight,
                    titleSp = WideDimens.TITLE_SP, titleLines = d.titleLines, emptyLines = 2,
                )
                Spacer(GlanceModifier.height(WideDimens.ROW_GAP.dp))
                ControlRow(data, edgeDp = 0f, stepWidthDp = d.stepWidth, fitLabels = true)
            }
        }
    }
}
