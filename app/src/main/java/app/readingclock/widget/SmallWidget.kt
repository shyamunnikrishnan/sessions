package app.readingclock.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.height
import androidx.glance.layout.width

/** The small (2×2) widget: the ring with the time, and Play/Pause. */
class SmallWidget : HomeWidget() {
    @Composable
    override fun Content(data: WidgetData) {
        val size = LocalSize.current
        val d = SmallDimens.of(size.width.value, size.height.value)
        val dial = @Composable { Dial(data.face, d.dial, DialDimens.stroke(d.dial)) }
        if (d.sideBySide) {
            Row(
                modifier = widgetSurface(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dial()
                Spacer(GlanceModifier.width(SmallDimens.GAP.dp))
                PlayButton(data.face.running)
            }
        } else {
            Column(
                modifier = widgetSurface(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dial()
                Spacer(GlanceModifier.height(SmallDimens.GAP.dp))
                PlayButton(data.face.running)
            }
        }
    }
}
