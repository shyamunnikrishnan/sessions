package app.readingclock.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.domain.Languages
import app.readingclock.ui.Hairline
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/** The language of a book; null is not set. Tapping it opens the list. */
@Composable
fun LanguageField(app: ReadingClockApp, language: String?, onPick: (String?) -> Unit) {
    val t = tokens
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Change language") { open = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Language", style = Type.body, color = t.inkSecondary, modifier = Modifier.padding(end = 12.dp))
        Text(
            language?.let(Languages::name) ?: "Not set", style = Type.body, textAlign = TextAlign.End,
            color = if (language == null) t.inkSecondary else t.inkPrimary, modifier = Modifier.weight(1f),
        )
        // The arrow itself, not the empty edge of its icon, ends on the margin.
        Icon(painterResource(R.drawable.app_ic_chevron_right), null, tint = t.inkSecondary, modifier = Modifier.offset(x = 8.dp))
    }
    if (open) {
        LanguageDialog(app, language, onDismiss = { open = false }) {
            onPick(it)
            open = false
        }
    }
}

/** All languages, those of the books already here first, with a search field over them. */
@Composable
private fun LanguageDialog(app: ReadingClockApp, selected: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val t = tokens
    var query by rememberSaveable { mutableStateOf("") }
    val used by produceState(emptyList<String>()) {
        value = app.database.books().all().mapNotNull(Languages::known).groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }
    }
    Dialog(onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = t.surface, contentColor = t.inkPrimary) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                SheetTitle("Language")
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text("Search", style = Type.body) },
                    singleLine = true, textStyle = Type.body, modifier = Modifier.fillMaxWidth(),
                )
                val found = Languages.search(query)
                val shortcuts = if (query.isBlank()) found.filter { it.code in used }.sortedBy { used.indexOf(it.code) } else emptyList()
                LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp).height(360.dp)) {
                    if (query.isBlank()) item { Choice("Not set", selected == null) { onPick(null) } }
                    items(shortcuts) { Choice(it.name, it.code == selected) { onPick(it.code) } }
                    if (query.isBlank()) item { Hairline() }
                    items(found - shortcuts.toSet()) { Choice(it.name, it.code == selected) { onPick(it.code) } }
                    if (found.isEmpty()) item {
                        Text("No language by that name.", style = Type.body, color = t.inkSecondary, modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(name: String, on: Boolean, onClick: () -> Unit) {
    val t = tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = on },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = if (on) Type.bodyMedium else Type.body, color = t.inkPrimary, modifier = Modifier.weight(1f))
        if (on) Icon(painterResource(R.drawable.app_ic_check), null, tint = t.accent, modifier = Modifier.size(20.dp))
    }
}
