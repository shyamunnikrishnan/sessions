package app.readingclock.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.data.Book
import app.readingclock.data.Session
import app.readingclock.domain.Durations
import app.readingclock.domain.Finishing
import app.readingclock.domain.History
import app.readingclock.domain.PageRange
import app.readingclock.domain.RangeProblem
import app.readingclock.domain.SessionPages
import app.readingclock.domain.SkippedPages
import app.readingclock.domain.TotalPages
import app.readingclock.domain.WaitingLine
import app.readingclock.ui.formatDayHeader
import app.readingclock.ui.formatTimeRange
import app.readingclock.ui.hours24
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens

/**
 * Asks for the pages that were read before [book] is finished, filled in with [range], and for those of
 * [sessions] without any. The second is optional: what isn't filled in stays as it is. Closing the sheet
 * leaves the book as it was. [reached] is the furthest page noted. [onSkipped] leads to where the skipped
 * stretches in between can be changed; without any, nothing is said of them.
 */
@Composable
fun FinishSheet(book: Book, sessions: List<Session>, range: PageRange, reached: Int?, onFinish: (PageRange, List<SessionPages>) -> Unit, onSkipped: () -> Unit, onDismiss: () -> Unit) {
    var from by rememberSaveable { mutableStateOf(range.from?.toString() ?: "") }
    var to by rememberSaveable { mutableStateOf(range.to?.toString() ?: "") }
    val total = TotalPages.known(book)
    val typed = PageRange(totalPagesOf(from), totalPagesOf(to))
    val end = typed.to
    val problem = typed.problem(total)
    val tooEarly = end != null && reached != null && end < reached
    // Worked out anew from the pages above, until something is typed for a session.
    val lines = remember(book, sessions, typed) { Finishing.lines(book, sessions, typed) }
    val typedFrom = remember { mutableStateMapOf<Long, String>() }
    val typedTo = remember { mutableStateMapOf<Long, String>() }
    fun fromOf(line: WaitingLine) = typedFrom[line.sessions.first().id] ?: line.from?.toString() ?: ""
    fun toOf(line: WaitingLine) = typedTo[line.sessions.first().id] ?: line.to?.toString() ?: ""
    fun problemOf(line: WaitingLine): RangeProblem? {
        val a = totalPagesOf(fromOf(line)) ?: return null
        val b = totalPagesOf(toOf(line)) ?: return null
        return if (b < a) RangeProblem.BACKWARDS else if (total != null && b > total) RangeProblem.PAST_TOTAL else null
    }
    AppSheet(onDismiss, scrolls = true) {
        SheetTitle("Pages you read")
        Text(book.title, style = Type.bookTitle, color = tokens.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PagePair({ PageField("From page", from, { from = it }, it) }, { PageField("To page", to, { to = it }, it) })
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
        if (lines.isNotEmpty()) Text("Time without pages", style = Type.bodyMedium, color = tokens.inkPrimary, modifier = Modifier.padding(top = 20.dp))
        lines.forEach { line ->
            val first = line.sessions.first()
            Text(
                if (line.sessions.size == 1) "${formatDayHeader(first.dayKey)} · ${formatTimeRange(first.startEpochMs, first.endEpochMs, hours24)}"
                else "${line.sessions.size} sessions · ${Durations.short(line.sessions.sumOf { History.sessionSeconds(it, 0) })}",
                style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(top = 8.dp),
            )
            PagePair(
                { PageField("From page", fromOf(line), { typedFrom[first.id] = it }, it) },
                { PageField("To page", toOf(line), { typedTo[first.id] = it }, it) },
            )
            problemOf(line)?.let { RangeNote(it.text(total)) }
        }
        SheetButtons(onDelete = null, saveLabel = "Finish", saveEnabled = problem == null && !tooEarly) {
            onFinish(
                typed,
                lines.filter { problemOf(it) == null }.mapNotNull { line ->
                    val a = totalPagesOf(fromOf(line))
                    val b = totalPagesOf(toOf(line))
                    if (a == null || b == null) null else SessionPages(line.sessions.map { it.id }, a, b)
                },
            )
        }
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
