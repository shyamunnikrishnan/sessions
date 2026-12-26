package app.readingclock.ui.sheets

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.readingclock.R
import app.readingclock.ReadingClockApp
import app.readingclock.data.Book
import app.readingclock.data.BookStatus
import app.readingclock.data.LocalCovers
import app.readingclock.data.OpenLibrary
import app.readingclock.data.SearchResult
import app.readingclock.domain.DayRules
import app.readingclock.domain.EndPage
import app.readingclock.domain.Languages
import app.readingclock.domain.PageRange
import app.readingclock.domain.PagesToRead
import app.readingclock.domain.Reads
import app.readingclock.domain.SkippedPages
import app.readingclock.domain.SpineColors
import app.readingclock.domain.StartPage
import app.readingclock.domain.TotalPages
import app.readingclock.domain.WordCount
import app.readingclock.ui.BookCover
import app.readingclock.ui.ColourChoices
import app.readingclock.ui.Hairline
import app.readingclock.ui.Segmented
import app.readingclock.ui.TextAction
import app.readingclock.ui.flushEnd
import app.readingclock.ui.flushStart
import app.readingclock.ui.formatLongDay
import app.readingclock.ui.theme.Type
import app.readingclock.ui.theme.tokens
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AddMode { SEARCH, MANUAL }

/** A book about to be added that is already here as [match], finished or archived. */
private class Known(val match: Book, val book: Book)

/**
 * Add Book: Open Library search (debounced 400ms, covers through Coil) and offline manual entry,
 * always one tap apart.
 */
@Composable
fun AddBookSheet(
    app: ReadingClockApp,
    existing: List<Book>,
    resetHour: Int,
    showMessage: (String) -> Unit,
    onAdded: (Book) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf(AddMode.SEARCH) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var pickedColor by rememberSaveable { mutableStateOf<String?>(null) } // null: automatic
    var total by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf("") }
    // Null until picked, and Languages.CLEARED once taken back to "Not set".
    var pickedLanguage by rememberSaveable { mutableStateOf<String?>(null) }
    var known by remember { mutableStateOf<Known?>(null) }

    fun insert(book: Book) {
        app.clockChange {
            addBook(book)
            if (book.language == null) app.pageLookup.start()
        }
        onAdded(book)
        onDismiss()
    }

    fun add(t: String, a: String, isbn: String?, cover: String?, color: String, totalPages: Int? = null, startPage: Int? = null, language: String? = null) {
        val dup = Reads.match(existing, t, a, isbn)
        if (dup?.status == BookStatus.READING) {
            showMessage("${dup.title} is already in your books")
            onDismiss()
            return
        }
        val book = Book(
            title = t.trim(), author = a.trim(), isbn = isbn, coverUrl = cover,
            spineColor = color, createdEpochMs = System.currentTimeMillis(),
            totalPages = totalPages, startPage = startPage, language = language,
        )
        if (dup != null) known = Known(dup, book) else insert(book)
    }

    LaunchedEffect(query, mode) {
        if (mode != AddMode.SEARCH) return@LaunchedEffect
        if (query.isBlank()) {
            results = emptyList(); status = null; return@LaunchedEffect
        }
        delay(400)
        status = SEARCHING
        status = try {
            results = OpenLibrary.search(query)
            if (results.isEmpty()) "No matches" else null
        } catch (e: Exception) {
            results = emptyList()
            "Search needs a connection"
        }
    }

    AppSheet(onDismiss) {
        known?.let { k ->
            KnownBook(
                k.match, resetHour,
                onAgain = {
                    app.clockChange {
                        if (k.match.status == BookStatus.FINISHED) readAgain(k.match.id, k.book.startPage) else continueReading(k.match.id)
                    }
                    showMessage("${k.match.title} is back in your books")
                    onDismiss()
                },
                onSeparate = { insert(k.book) },
                onCancel = { known = null },
            )
            return@AppSheet
        }
        SheetTitle("Add book")
        Segmented(
            listOf(AddMode.SEARCH to "Search", AddMode.MANUAL to "Add by hand"),
            mode, { mode = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
        )
        when (mode) {
            AddMode.SEARCH -> {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Title, author or ISBN", style = Type.body) },
                    singleLine = true,
                    textStyle = Type.body,
                    modifier = Modifier.fillMaxWidth(),
                )
                status?.let {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(it, style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.weight(1f))
                        if (it != SEARCHING) {
                            TextAction("Add by hand", { title = query; mode = AddMode.MANUAL }, Modifier.flushEnd())
                        }
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).imePadding()) {
                    items(results) { r ->
                        val finished = remember(r, existing) { Reads.match(existing, r.title, r.author, r.isbn)?.status == BookStatus.FINISHED }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { add(r.title, r.author, r.isbn, r.coverUrl, SpineColors.forBook(r.title, r.author), r.totalPages, language = r.language ?: Languages.ofTitle(r.title)) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BookCover(
                                r.title, SpineColors.forBook(r.title, r.author), r.coverUrl,
                                Modifier.size(width = 40.dp, height = 60.dp).clip(RoundedCornerShape(4.dp)),
                                showTitle = false,
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(r.title, style = Type.bookTitle, color = tokens.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (r.author.isNotBlank()) {
                                    Text(r.author, style = Type.caption, color = tokens.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (finished) Text("Finished", style = Type.captionMedium, color = tokens.inkSecondary)
                            }
                        }
                        Hairline()
                    }
                }
            }
            AddMode.MANUAL -> Column(Modifier.verticalScroll(rememberScrollState())) {
                BookFields(title, { title = it }, author, { author = it })
                PageFields(total, { total = it }, page, { page = it })
                val language = pickedLanguage ?: Languages.ofTitle(title)
                LanguageField(app, language?.ifEmpty { null }) { pickedLanguage = it ?: Languages.CLEARED }
                val color = pickedColor ?: SpineColors.forBook(title, author)
                SpineColorPicker(color, picked = pickedColor != null, earlier = null) { pickedColor = it }
                SheetButtons(onDelete = null, saveLabel = "Add book", saveEnabled = title.isNotBlank()) {
                    add(title, author, null, null, color, totalPagesOf(total), page.toIntOrNull(), language)
                }
            }
        }
    }
}

/** Asks what to do with a book that is already here, before a second copy is made of it. */
@Composable
private fun KnownBook(book: Book, resetHour: Int, onAgain: () -> Unit, onSeparate: () -> Unit, onCancel: () -> Unit) {
    val finished = book.status == BookStatus.FINISHED
    val day = book.finishedEpochMs?.let { DayRules.dayKey(it, ZoneId.systemDefault(), resetHour) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle(
            when {
                !finished -> "You archived this book"
                day != null -> "You finished this on ${formatLongDay(day)}"
                else -> "You finished this before"
            },
        )
        Text(book.title, style = Type.bookTitle, color = tokens.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (book.author.isNotBlank()) {
            Text(book.author, style = Type.caption, color = tokens.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        if (finished) ActionRow("Read again", READ_AGAIN_DETAIL, onClick = onAgain)
        else ActionRow("Continue reading", onClick = onAgain)
        Hairline()
        ActionRow("Add as a separate book", onClick = onSeparate)
        Hairline()
        ActionRow("Cancel", onClick = onCancel)
    }
}

private const val SEARCHING = "Searching…"

private const val READ_AGAIN_DETAIL = "Starts from page 1. Your earlier read is kept."

@Composable
private fun BookFields(title: String, onTitle: (String) -> Unit, author: String, onAuthor: (String) -> Unit) {
    OutlinedTextField(
        value = title, onValueChange = onTitle,
        label = { Text("Title", style = Type.caption) },
        singleLine = true, textStyle = Type.bookTitle,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = author, onValueChange = onAuthor,
        label = { Text("Author", style = Type.caption) },
        singleLine = true, textStyle = Type.body,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Optional page numbers. The total may come from book data; editions differ, so it can always be changed. */
@Composable
private fun PageFields(total: String, onTotal: (String) -> Unit, page: String, onPage: (String) -> Unit) {
    // Side by side, the labels would wrap at large text sizes and run into the field above.
    if (LocalDensity.current.fontScale >= 1.3f) {
        PageField("Total pages", total, onTotal, Modifier.padding(top = 8.dp))
        PageField("Page I'm on now", page, onPage, Modifier.padding(top = 8.dp))
    } else Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PageField("Total pages", total, onTotal, Modifier.weight(1f))
        PageField("Page I'm on now", page, onPage, Modifier.weight(1f))
    }
}

/** [selected] is the book's colour, [picked] or automatic. [onPick] gets null for automatic, else the colour as it is stored. */
@Composable
private fun SpineColorPicker(selected: String, picked: Boolean, earlier: String?, onPick: (String?) -> Unit) {
    Row(Modifier.padding(top = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Spine colour", style = Type.body, color = tokens.inkSecondary, modifier = Modifier.weight(1f))
        if (picked) TextAction("Use automatic", { onPick(null) }, Modifier.flushEnd())
    }
    ColourChoices(SpineColors.choices, SpineColors.moreChoices, selected, earlier) { onPick(SpineColors.picked(it)) }
}

/** Long-press actions for a Rolodex card. */
@Composable
fun BookActionsSheet(
    app: ReadingClockApp,
    book: Book,
    onEdit: () -> Unit,
    /** Opens the book's page; null when that is where this was opened. */
    onProgress: (() -> Unit)?,
    /** Null when no time was recorded for the book. */
    onSummary: (() -> Unit)?,
    /** The book was started again and nothing has been logged since. */
    canStopAgain: Boolean,
    /** Marks the book as finished, which may first ask for the pages. */
    onFinish: () -> Unit,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    AppSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(book.title, style = Type.bookTitle.copy(fontSize = Type.heading.fontSize), color = tokens.inkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.author.isNotBlank()) Text(book.author, style = Type.caption, color = tokens.inkSecondary)
            Spacer(Modifier.height(8.dp))
            if (onProgress != null) {
                ActionRow("Progress", onClick = onProgress)
                Hairline()
            }
            if (book.status == BookStatus.READING) {
                ActionRow("Mark as finished", onClick = onFinish)
                if (canStopAgain) {
                    Hairline()
                    ActionRow("Stop reading again", "Puts it back with your finished books") {
                        app.clockChange { undoReadAgain(book.id) }
                        onDone("${book.title} is back in your finished books")
                        onDismiss()
                    }
                }
                if (onSummary != null) {
                    Hairline()
                    ActionRow("Reading summary", onClick = onSummary)
                }
            } else {
                if (onSummary != null) {
                    ActionRow("Reading summary", onClick = onSummary)
                    Hairline()
                }
                if (book.status == BookStatus.FINISHED) {
                    ActionRow("Read again", READ_AGAIN_DETAIL) {
                        app.clockChange { readAgain(book.id) }
                        onDone("${book.title} is back in your books")
                        onDismiss()
                    }
                    Hairline()
                }
                ActionRow("Back to reading", if (book.status == BookStatus.FINISHED) "Carries on where you were" else null) {
                    app.clockChange { editBook(book.id) { it.copy(status = BookStatus.READING, finishedEpochMs = null) } }
                    onDone("${book.title} is back in your books")
                    onDismiss()
                }
            }
            Hairline()
            ActionRow("Edit book") { onEdit() }
            Hairline()
            ActionRow("Find cover", "Searches Open Library by title and author") {
                onDismiss()
                app.appScope.launch {
                    val message = try {
                        val cover = OpenLibrary.findCover(book.title, book.author, book.isbn)
                        if (cover == null) "Open Library has no cover for ${book.title}"
                        else {
                            app.clockChange { editBook(book.id) { it.copy(coverUrl = cover) } }
                            "Cover added for ${book.title}"
                        }
                    } catch (e: Exception) {
                        "Couldn't reach Open Library"
                    }
                    onDone(message)
                }
            }
            Hairline()
            val context = androidx.compose.ui.platform.LocalContext.current
            var saving by remember { mutableStateOf(false) }
            val picker = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
            ) { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                saving = true
                app.appScope.launch {
                    val message = try {
                        val cover = LocalCovers.save(context.applicationContext, book.id, uri)
                        app.clockChange { editBook(book.id) { it.copy(coverUrl = cover) } }
                        "Cover added for ${book.title}"
                    } catch (e: Exception) {
                        "Couldn't use that photo"
                    }
                    onDone(message)
                    onDismiss()
                }
            }
            ActionRow(if (saving) "Saving cover…" else "Choose cover from photos") {
                if (!saving) picker.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                    ),
                )
            }
            if (book.status == BookStatus.READING) {
                Hairline()
                ActionRow("Archive", "Its time stays in History") {
                    app.clockChange { retireBook(book.id, BookStatus.ARCHIVED) }
                    onDone("Archived ${book.title}")
                    onDismiss()
                }
            }
            Hairline()
            var confirmDelete by remember { mutableStateOf(false) }
            ActionRow(
                if (confirmDelete) "Tap again to delete" else "Delete",
                "Removes the book for good. Its time stays in History, without a book.",
                danger = true,
            ) {
                if (!confirmDelete) confirmDelete = true
                else {
                    app.clockChange { deleteBook(book.id) }
                    LocalCovers.delete(app, book.id)
                    onDone("Deleted ${book.title}")
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun ActionRow(text: String, detail: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, style = Type.body, color = if (danger) tokens.accent else tokens.inkPrimary)
        if (detail != null) Text(detail, style = Type.caption, color = tokens.inkSecondary)
    }
}

/** What was typed in the page sheet before "Did you start from a different page?" was tapped. */
data class OtherStart(val page: String, val total: String)

/** [currentPage] is the last known page. With [otherStart] the sheet opens ready for the start page. */
@Composable
fun EditBookSheet(app: ReadingClockApp, book: Book, currentPage: Int?, otherStart: OtherStart?, toWords: Boolean = false, onReachedEnd: () -> Unit = {}, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author) }
    var pickedColor by rememberSaveable { mutableStateOf(book.spineColor.takeIf { SpineColors.isPicked(book) }) } // null: automatic
    val storedLanguage = rememberSaveable { Languages.known(book).orEmpty() }
    var language by rememberSaveable { mutableStateOf(storedLanguage) }
    val storedTotal = rememberSaveable { TotalPages.known(book)?.toString() ?: "" }
    var total by rememberSaveable { mutableStateOf(otherStart?.total ?: storedTotal) }
    val storedWords = rememberSaveable { WordCount.known(book)?.toString() ?: "" }
    var words by rememberSaveable { mutableStateOf(storedWords) }
    val storedPage = rememberSaveable { currentPage?.toString() ?: "" }
    var page by rememberSaveable { mutableStateOf(otherStart?.page?.ifEmpty { null } ?: storedPage) }
    val storedStart = rememberSaveable { StartPage.known(book)?.toString() ?: "" }
    var start by rememberSaveable { mutableStateOf(storedStart) }
    val storedEnd = rememberSaveable { EndPage.known(book)?.toString() ?: "" }
    var end by rememberSaveable { mutableStateOf(storedEnd) }
    /** One "from-to" for each row, as typed. */
    var skips by rememberSaveable { mutableStateOf(SkippedPages.text(SkippedPages.of(book)).orEmpty()) }
    var partOpen by rememberSaveable { mutableStateOf(PagesToRead.isPart(book) || otherStart != null) }
    var wordsOfPart by rememberSaveable { mutableStateOf(book.wordsOfPart) }
    // Only when the field was asked for, not whenever a book with a start page is opened.
    var focusStart by remember { mutableStateOf(otherStart != null) }
    val startFocus = remember { FocusRequester() }
    val wordsFocus = remember { FocusRequester() }
    AppSheet(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SheetTitle("Edit book")
            BookFields(title, { title = it }, author, { author = it })
            PageFields(total, { total = it }, page, { page = it })
            val totalNow = totalPagesOf(total)
            val range = PageRange(totalPagesOf(start), totalPagesOf(end))
            val skipRows = if (skips.isEmpty()) emptyList() else skips.split(',').map { it.substringBefore('-') to it.substringAfter('-') }
            val skipPages = skipRows.map { (a, b) -> totalPagesOf(a) to totalPagesOf(b) }
            val rangeProblem = range.problem(totalNow)
            val problem = rangeProblem ?: range.skipProblem(skipPages, totalNow)
            val skipped = SkippedPages.joined(skipPages.mapNotNull { (a, b) -> if (a == null || b == null) null else a..b })
            ExpandRow("Skipping part of the book?", partOpen || problem != null) { partOpen = !partOpen }
            if (partOpen || problem != null) {
                PageField("Page I started at", start, { start = it }, Modifier.focusRequester(startFocus))
                PageField("Page it ends at", end, { end = it }, Modifier.padding(top = 8.dp))
                LaunchedEffect(Unit) {
                    if (focusStart) startFocus.requestFocus()
                    focusStart = false
                }
                val now = page.toIntOrNull()
                if (rangeProblem != null) RangeNote(rangeProblem.text(totalNow))
                else if (now != null && (range.from ?: 0) > now) RangeNote("That's past the page you're on, $now.")
                else if (now != null && range.to != null && now > range.to) RangeNote("You're already past that, on page $now.")
                SkipRows(skipRows) { rows -> skips = rows.joinToString(",") { (a, b) -> "$a-$b" } }
                if (rangeProblem == null && problem != null) RangeNote(problem.text(totalNow))
            }
            PageField("Word count", words, { words = it }, Modifier.padding(top = 8.dp, bottom = 8.dp).focusRequester(wordsFocus), digits = 7)
            if (toWords) LaunchedEffect(Unit) { wordsFocus.requestFocus() }
            if (words.isNotEmpty() && ((range.from ?: 0) > StartPage.FIRST || (range.to != null && range.to != totalNow) || skipped.isNotEmpty())) {
                Text("The word count covers", style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(bottom = 8.dp))
                Segmented(listOf(false to "Whole book", true to "Pages read"), wordsOfPart, { wordsOfPart = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp))
            }
            LanguageField(app, language.ifEmpty { null }) { language = it.orEmpty() }
            val color = pickedColor?.let(SpineColors::picked) ?: SpineColors.forBook(title, author)
            SpineColorPicker(color, picked = pickedColor != null, earlier = book.spineColor) { pickedColor = it }
            SheetButtons(onDelete = null, saveLabel = "Save", saveEnabled = title.isNotBlank() && problem == null) {
                val pageNow = page.toIntOrNull()
                if (page != storedPage && pageNow != null && PageRange.reachesEnd(range.on(book.copy(totalPages = totalNow, skippedPages = SkippedPages.text(skipped))), currentPage, pageNow)) onReachedEnd()
                app.clockChange {
                    editBook(book.id) {
                        val edited = Languages.edited(
                            it.copy(title = title.trim(), author = author.trim(), spineColor = color),
                            before = storedLanguage.ifEmpty { null }, picked = language.ifEmpty { null },
                        )
                        val paged = StartPage.edited(
                            TotalPages.edited(edited, totalPagesOf(storedTotal), totalPagesOf(total)),
                            before = storedStart.toIntOrNull(), typed = start.toIntOrNull(),
                        ).let { b -> EndPage.edited(b, totalPagesOf(storedEnd), range.to).copy(skippedPages = SkippedPages.text(skipped)) }
                        WordCount.edited(paged, totalPagesOf(storedWords), totalPagesOf(words))
                            .let { b -> if (wordsOfPart == book.wordsOfPart) b else b.copy(wordsOfPart = wordsOfPart) }
                    }
                    // After the start page: a book not timed yet keeps its current page there.
                    if (page != storedPage) setCurrentPage(book.id, page.toIntOrNull())
                }
                onDismiss()
            }
        }
    }
}

/** A row that shows or hides what is under it in a sheet. */
@Composable
private fun ExpandRow(title: String, open: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "arrow")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onToggle).semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Type.body, color = tokens.inkPrimary, modifier = Modifier.weight(1f, fill = false))
        Icon(painterResource(R.drawable.app_ic_chevron_right), null, Modifier.padding(start = 2.dp).size(22.dp).rotate(turn), tint = tokens.inkSecondary)
    }
}

/** The stretches of a book that are skipped, each with its two pages and a way to remove it, and one more to add. */
@Composable
private fun SkipRows(rows: List<Pair<String, String>>, onChange: (List<Pair<String, String>>) -> Unit) {
    // The keyboard goes to a row just added, not to those there from the start.
    var added by remember { mutableStateOf(false) }
    if (rows.isNotEmpty()) Text("Skipped pages", style = Type.caption, color = tokens.inkSecondary, modifier = Modifier.padding(top = 12.dp))
    rows.forEachIndexed { i, (from, to) ->
        val focus = remember { FocusRequester() }
        fun set(row: Pair<String, String>) = onChange(rows.toMutableList().also { it[i] = row })
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PageField("From", from, { set(it to to) }, Modifier.weight(1f).focusRequester(focus))
            PageField("To", to, { set(from to it) }, Modifier.weight(1f))
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { onChange(rows.filterIndexed { n, _ -> n != i }) }
                    .semantics { contentDescription = if (from.isEmpty() || to.isEmpty()) "Remove these pages" else "Don't skip pages $from to $to" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.app_ic_close), null, tint = tokens.inkSecondary, modifier = Modifier.size(16.dp))
            }
        }
        if (added && i == rows.lastIndex) LaunchedEffect(rows.size) {
            focus.requestFocus()
            added = false
        }
    }
    TextAction("+ Skip pages", { onChange(rows + ("" to "")); added = true }, Modifier.flushStart())
}
