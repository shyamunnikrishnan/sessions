package app.readingclock.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.domain.runningLine
import app.readingclock.ui.Hairline
import app.readingclock.ui.rememberNow
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/**
 * Says on the other screens that the clock runs, since the session that began at [sinceEpochMs], and stops it.
 * The words lead to Today.
 */
@Composable
fun RunningLine(sinceEpochMs: Long, onToday: () -> Unit, onPause: () -> Unit) {
    val t = tokens
    val now by rememberNow(60_000, from = sinceEpochMs)
    Column(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal))) {
        Hairline()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(onClickLabel = "Go to Today", role = Role.Button, onClick = onToday)
                    .padding(start = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(runningLine(sinceEpochMs, now), style = Type.captionMedium, color = t.accent, maxLines = 1)
            }
            Box(
                Modifier.padding(end = 6.dp).size(48.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onPause)
                    .semantics { contentDescription = "Pause" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.app_ic_pause), null, tint = t.accent, modifier = Modifier.size(20.dp))
            }
        }
    }
}
