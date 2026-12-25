package app.readingclock.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.readingclock.domain.Durations
import app.readingclock.domain.MainNumber
import app.readingclock.domain.TimerSnapshot
import app.readingclock.ui.formatClock
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlin.math.cos
import kotlin.math.sin

/**
 * The dial, in the widget's grammar: transparent
 * interior, track, 12 interior ticks, a rounded arc from 12 o'clock, digits only.
 * The accent ring means "clock running", nothing else. Without a goal the ring is an empty track.
 *
 * With a goal, tapping it switches the number between time left and time read ([onFlip]).
 */
@Composable
fun Dial(snap: TimerSnapshot, now: Long, onFlip: () -> Unit, modifier: Modifier = Modifier) {
    val t = tokens
    val progress = snap.progress(now)
    val number = snap.mainNumber(now)
    val overtime = number.kind == MainNumber.Kind.PAST_GOAL
    val arcColor = if (snap.isRunning) t.accent else t.ringPaused
    val text = (if (overtime) "+" else "") + formatClock(number.ms)
    val spoken = when {
        overtime -> "$text past goal"
        number.countsDown -> "$text to goal"
        !snap.hasGoal -> "$text read"
        snap.isPastGoal(now) -> "$text read, goal met"
        else -> "$text read, goal ${Durations.short(snap.goalSeconds)}"
    }
    val flip = if (!snap.hasGoal) Modifier else Modifier.clip(CircleShape).clickable(
        onClickLabel = if (snap.countUp) "Show time left" else "Show time read",
        role = Role.Button,
        onClick = onFlip,
    )
    Box(modifier.size(188.dp).then(flip).semantics { contentDescription = spoken }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(188.dp)) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(t.ringTrack, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            if (progress > 0f) {
                drawArc(
                    arcColor, -90f, 360f * progress, false, Offset(inset, inset), arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            val outer = size.minDimension / 2 - stroke - 3.dp.toPx()
            for (i in 0 until 12) {
                val long = i % 3 == 0
                val len = (if (long) 6 else 4).dp.toPx()
                val a = Math.toRadians(i * 30.0 - 90)
                val c = center
                drawLine(
                    t.tickMark,
                    Offset(c.x + (outer * cos(a)).toFloat(), c.y + (outer * sin(a)).toFloat()),
                    Offset(c.x + ((outer - len) * cos(a)).toFloat(), c.y + ((outer - len) * sin(a)).toFloat()),
                    strokeWidth = (if (long) 2f else 1.5f).dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        Text(
            text,
            style = Type.dial.copy(fontSize = if (text.length >= 8) 30.sp else 36.sp),
            color = if (overtime) t.accent else t.inkPrimary,
            maxLines = 1,
        )
    }
}
