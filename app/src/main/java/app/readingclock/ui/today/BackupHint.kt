package app.readingclock.ui.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import app.readingclock.ReadingClockApp
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import kotlinx.coroutines.launch

/** Shown after an automatic backup failed. Closing it hides it until a later run fails too. */
@Composable
fun BackupHint(app: ReadingClockApp, onOpen: () -> Unit) {
    val state by app.prefs.autoBackup.collectAsState(initial = null)
    if (state?.showOnToday != true) return
    val t = tokens
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = "open Settings", onClick = onOpen).padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("Automatic backup didn't save. See Settings.", style = Type.captionMedium, color = t.accent)
        }
        Box(
            Modifier.size(48.dp).clickable(role = Role.Button) { app.appScope.launch { app.prefs.closeAutoBackupFailure() } }
                .semantics { contentDescription = "Hide this message" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.app_ic_close), null, tint = t.inkSecondary, modifier = Modifier.size(16.dp))
        }
    }
}
