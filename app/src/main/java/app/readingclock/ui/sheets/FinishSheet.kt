package app.readingclock.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.data.Book
import app.readingclock.domain.PageRange
import app.readingclock.domain.RangeProblem
import app.readingclock.domain.SkippedPages
import app.readingclock.domain.TotalPages
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/**
 * Asks for the pages that were read before [book] is finished, filled in with [range]. Closing it
 * leaves the book as it was. [reached] is the last page noted. [onSkipped] leads to where the skipped
 * stretches in between can be changed; without any, nothing is said of them.
 */
@Composable
fun FinishSheet(book: Book, range: PageRange, reached: Int?, onFinish: (PageRange) -> Unit, onSkipped: () -> Unit, onDismiss: () -> Unit) {
    var from by rememberSaveable { mutableStateOf(range.from?.toString() ?: "") }
    var to by rememberSaveable { mutableStateOf(range.to?.toString() ?: "") }
    val total = TotalPages.known(book)
    val typed = PageRange(totalPagesOf(from), totalPagesOf(to))
    val end = typed.to
    val problem = typed.problem(total)
    val tooEarly = end != null && reached != null && end < reached
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Pages you read")
        Text(book.title, style = Type.bookTitle, color = tokens.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (LocalDensity.current.fontScale >= 1.3f) {
            PageField("From", from, { from = it }, Modifier.padding(top = 8.dp))
            PageField("To", to, { to = it }, Modifier.padding(top = 8.dp))
        } else Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageField("From", from, { from = it }, Modifier.weight(1f))
            PageField("To", to, { to = it }, Modifier.weight(1f))
        }
        if (problem != null) RangeNote(problem.text(total)) else if (tooEarly) RangeNote("You noted page $reached.")
        SkippedPages.line(SkippedPages.of(book))?.let { line ->
            Row(
                Modifier.padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "change the skipped pages", onClick = onSkipped),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(line, style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.weight(1f, fill = false))
                Icon(painterResource(R.drawable.app_ic_chevron_right), null, Modifier.size(20.dp), tint = tokens.inkSecondary)
            }
        }
        SheetButtons(onDelete = null, saveLabel = "Finish", saveEnabled = problem == null && !tooEarly) { onFinish(typed) }
    }
}

internal fun RangeProblem.text(total: Int?): String = when (this) {
    RangeProblem.PAST_TOTAL -> "That's past the last page, $total."
    RangeProblem.BACKWARDS -> "It has to start before it ends."
    RangeProblem.UNFINISHED -> "Fill in both pages."
    RangeProblem.OUTSIDE -> "That's outside the pages you read."
    RangeProblem.NOTHING_LEFT -> "That leaves nothing to read."
}

@Composable
internal fun RangeNote(text: String) = Text(text, style = Type.caption, color = tokens.accent, modifier = Modifier.padding(top = 4.dp))
