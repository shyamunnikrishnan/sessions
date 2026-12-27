package app.readingclock.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.graphics.fonts.FontStyle
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withTranslation
import app.readingclock.R
import app.readingclock.data.Book
import app.readingclock.data.CoverImages
import app.readingclock.domain.BookTone
import app.readingclock.domain.CoverWall
import app.readingclock.domain.FactRow
import app.readingclock.domain.Rgb
import app.readingclock.domain.LinePiece
import app.readingclock.domain.SpineColors
import app.readingclock.domain.TimeLines
import app.readingclock.domain.loadWithin
import app.readingclock.ui.theme.DarkTokens
import app.readingclock.ui.theme.Tokens
import kotlin.math.roundToInt

/** What a picture is drawn on: the app's dark or light, or, for one book, the colour of its cover. */
enum class PictureGround { DARK, LIGHT, BOOK }

/**
 * Draws a [SharePicture]. Everything is in the picture's own pixels on a plain canvas, so neither the
 * phone's density nor its text size changes it, and it can be drawn on any thread.
 *
 * One idea for all pictures: covers stand on a row of figures, under a large headline. The app's mark
 * is at the top right. A month has a line of its books' time and a year a bar for each month; a year
 * without its covers is a line for each month.
 */
class PicturePainter(private val context: Context) {

    private val boldFace by lazy { face(R.font.inter, 700, 32, "sans-serif") }
    private val plainFace by lazy { face(R.font.inter, 400, 24, "sans-serif") }
    private val titleFace by lazy { face(R.font.newsreader, 500, 72, "serif") }
    private val coverFace by lazy { face(R.font.newsreader, 500, 18, "serif") }

    /** The app's font, with the phone's own for scripts it doesn't have. [opticalSize] picks the cut drawn for large or small type. */
    private fun face(font: Int, weight: Int, opticalSize: Int, fallback: String): Typeface {
        val variation = "'wght' $weight, 'opsz' $opticalSize"
        val family = FontFamily.Builder(Font.Builder(context.resources, font).setFontVariationSettings(variation).setWeight(weight).build()).build()
        return Typeface.CustomFallbackBuilder(family).setSystemFallback(fallback).setStyle(FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT)).build()
    }

    /**
     * The addresses of the covers [picture] needs, each with the width to load it in: about what it is drawn
     * at, or a small copy where only its colour is used.
     */
    private fun wanted(picture: SharePicture): Map<String, Int> {
        // A little over the size, as a cover that isn't quite 2:3 is cropped to it.
        fun sized(books: List<Book>, width: Int) = books.mapNotNull { it.coverUrl }.associateWith { (width * 1.2f).roundToInt() }
        return when (picture) {
            is SharePicture.OfBook -> sized(listOf(picture.book), COVER_WIDTH)
            is SharePicture.OfPeriod -> {
                val pieces = if (picture.asLines) lines(picture).flatten() else TimeLines.ofMonth(picture.line, SPAN)
                val colours = pieces.mapNotNull { it.book?.coverUrl }.associateWith { BookTone.WIDTH }
                colours + (wall(picture)?.let { sized(shown(picture, it), it.coverWidth) }.orEmpty())
            }
        }
    }

    /**
     * The covers of [picture] that are on the phone, by address, each scaled down. One after the other, so that a
     * long wall takes no more memory than a short one.
     */
    suspend fun covers(picture: SharePicture): Map<String, Bitmap> {
        return wanted(picture).mapNotNull { (url, size) -> CoverImages.load(context, url, size, size * 3 / 2, enlarge = false)?.let { url to it } }.toMap()
    }

    /** How many covers of [picture] aren't in [covers]. */
    fun missing(picture: SharePicture, covers: Map<String, Bitmap>): Int = wanted(picture).keys.count { it !in covers }

    /**
     * [covers] and those still missing, from the web. It takes no longer than [FETCH_MS]: what hasn't come by then,
     * or can't be had, stays out. [onSome] gets them as they come.
     */
    suspend fun fetchMissing(picture: SharePicture, covers: Map<String, Bitmap>, onSome: (Map<String, Bitmap>) -> Unit): Map<String, Bitmap> {
        val wanted = wanted(picture)
        return covers + loadWithin(wanted.keys.filter { it !in covers }, FETCH_MS, FETCH_AT_ONCE, { onSome(covers + it) }) { url ->
            val size = wanted.getValue(url)
            CoverImages.load(context, url, size, size * 3 / 2, enlarge = false, fetch = true)
        }
    }

    /** With [signed], the app's logo and name in the corner. */
    fun draw(picture: SharePicture, colours: Tokens, signed: Boolean, covers: Map<String, Bitmap>): Bitmap {
        val bitmap = createBitmap(WIDTH, HEIGHT)
        Page(Canvas(bitmap), colours, covers).run {
            canvas.drawColor(colours.surface.toArgb())
            if (signed) signature()
            when (picture) {
                is SharePicture.OfBook -> book(picture)
                is SharePicture.OfPeriod -> period(picture)
            }
        }
        bitmap.setHasAlpha(false) // a smaller file
        return bitmap
    }

    /** The colours for a book's own ground. Nothing on it is in the accent, which could clash with it. */
    fun onOwnGround(picture: SharePicture.OfBook, covers: Map<String, Bitmap>): Tokens {
        val ground = tone(picture.book, covers).ground
        val ink = DarkTokens.inkPrimary
        return DarkTokens.copy(surface = Color(ground), inkSecondary = Color(BookTone.quietOn(ground, ink.toArgb())), accent = ink)
    }

    private fun tone(book: Book, covers: Map<String, Bitmap>): BookTone {
        val image = book.coverUrl?.let(covers::get) ?: return BookTone.ofSpine(Rgb.parse(book.spineColor) ?: DarkTokens.tickMark.toArgb())
        val pixels = IntArray(BookTone.WIDTH * BookTone.HEIGHT)
        image.scale(BookTone.WIDTH, BookTone.HEIGHT).getPixels(pixels, 0, BookTone.WIDTH, 0, 0, BookTone.WIDTH, BookTone.HEIGHT)
        return BookTone.of(pixels)
    }

    /** The lines of a year without covers, one for each month up to today; empty for one without reading. */
    private fun lines(picture: SharePicture.OfPeriod): List<List<LinePiece>> {
        val longest = picture.months.maxOf { it.seconds }
        return picture.months.map { TimeLines.ofYear(it, longest, SPAN) }
    }

    /** Fitted as if the figures ended a little higher than they do, which leaves some room under the headline. */
    private fun wall(picture: SharePicture.OfPeriod): CoverWall? {
        if (picture.covers.isEmpty()) return null
        // Clear of the bars, also where there happen to be none: only a very full wall is that high.
        val bars = if (picture.captionBeside && picture.covers.size > 1) UNDER_BARS else 0
        val top = MARGIN + (if (picture.captionBeside) YEAR_HEAD else CAPTION_HEAD) + SECTION
        return CoverWall.fit(picture.covers.size, SPAN.toInt(), (floor(picture) - WALL_ROOM - top).toInt() - bars, MORE_LINE)
    }

    /** What the covers stand on: over the figures, and over the named book when there is one. */
    private fun floor(picture: SharePicture.OfPeriod): Float =
        BOTTOM - FACT_HEIGHT - SECTION - if (picture.named != null) NAMED_HEIGHT else 0f

    /** Those finished last, when they don't all fit; still in the order they were finished. */
    private fun shown(picture: SharePicture.OfPeriod, wall: CoverWall): List<Book> = picture.covers.takeLast(wall.shown)

    private inner class Page(val canvas: Canvas, val t: Tokens, val covers: Map<String, Bitmap>) {
        private val ink = t.inkPrimary.toArgb()
        private val quiet = t.inkSecondary.toArgb()
        private val accent = t.accent.toArgb()

        private fun paint(face: Typeface, size: Float, colour: Int, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = face
            textSize = size
            color = colour
            letterSpacing = spacing
        }

        fun plain(size: Float) = paint(plainFace, size, quiet)

        /** The logo, centred over the app's name. */
        fun signature() {
            val name = plain(SIGNATURE_SIZE)
            text(SIGNATURE, RIGHT, SIGNATURE_LINE, name, Paint.Align.RIGHT)
            val logo = context.getDrawable(R.drawable.ic_launcher_monochrome)?.mutate() ?: return
            // The drawing takes up the middle of the icon's own square.
            val size = LOGO * LOGO_SQUARE / LOGO_INK
            logo.setTint(quiet)
            logo.setBounds(0, 0, size.roundToInt(), size.roundToInt())
            canvas.withTranslation(RIGHT - name.measureText(SIGNATURE) / 2 - size / 2, MARGIN + LOGO / 2 - size / 2) { logo.draw(this) }
        }

        private fun bar(left: Float, top: Float, width: Float, height: Float, radius: Float, colour: Int) =
            canvas.drawRoundRect(left, top, left + width, top + height, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour })

        /** The time of a month's books, in the colours of their covers. */
        private fun monthLine(p: SharePicture.OfPeriod, top: Float) = TimeLines.ofMonth(p.line, SPAN).forEach {
            bar(MARGIN + it.left, top, it.width, MONTH_LINE, PIECE_RADIUS, it.book?.let { b -> tone(b, covers).inMonth(t.isDark) } ?: t.tickMark.toArgb())
        }

        /** The time of each month, as wide as the year over it. */
        private fun yearBars(p: SharePicture.OfPeriod, bottom: Float, width: Float) {
            val step = (width - BAR_WIDTH) / 11
            TimeLines.bars(p.months, BAR_HEIGHT).forEachIndexed { i, height ->
                val left = MARGIN + p.months[i].month.monthValue.minus(1) * step
                if (height > 0) bar(left, bottom - height, BAR_WIDTH, height, PIECE_RADIUS, accent)
                else bar(left, bottom - STUB, BAR_WIDTH, STUB, STUB / 2, t.tickMark.toArgb())
            }
        }

        /** A line with round ends, in which the colours meet. Everything is on whole pixels, or a hairline would show between two pieces. */
        private fun line(pieces: List<LinePiece>, top: Float, height: Float, colour: (LinePiece) -> Int) = pieces.forEachIndexed { i, piece ->
            val left = MARGIN + piece.left
            val start = if (i == 0) height / 2 else 0f
            val end = if (i == pieces.lastIndex) height / 2 else 0f
            val shape = Path().apply { addRoundRect(left, top, left + piece.width, top + height, floatArrayOf(start, start, end, end, end, end, start, start), Path.Direction.CW) }
            canvas.drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour(piece) })
        }

        /** Each month a line, as long as its time and divided among its books. */
        private fun yearLines(p: SharePicture.OfPeriod, top: Float) {
            val rest = BookTone.mix(t.ringTrack.toArgb(), t.tickMark.toArgb(), 0.5)
            // A book can be in many lines.
            val tones = HashMap<Long, Int>()
            lines(p).forEachIndexed { i, pieces ->
                val y = top.roundToInt() + (p.months[i].month.monthValue - 1) * YEAR_LINE_STEP
                if (pieces.isEmpty()) bar(MARGIN, y, STUB, YEAR_LINE, STUB / 2, t.tickMark.toArgb())
                line(pieces, y, YEAR_LINE) { it.book?.let { b -> tones.getOrPut(b.id) { tone(b, covers).inYear(t.isDark) } } ?: rest }
            }
        }

        fun text(text: String, x: Float, baseline: Float, paint: TextPaint, align: Paint.Align = Paint.Align.LEFT) {
            paint.textAlign = align
            canvas.drawText(text, x, baseline, paint)
        }

        /** Its ink begins at [x]: the space a letter has beside it would show at this size, and differs from letter to letter. */
        private fun large(text: String, x: Float, baseline: Float, paint: TextPaint) {
            val ink = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
            text(text, x - ink.left, baseline, paint)
        }

        private fun layout(text: String, paint: TextPaint, width: Int, lines: Int, spacing: Float = 1f, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL, hyphens: Boolean = false) =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
                .setAlignment(align).setIncludePad(false)
                .setLineSpacing(0f, spacing)
                .setUseLineSpacingFromFallbacks(true) // scripts such as Malayalam need taller lines
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(if (hyphens) Layout.HYPHENATION_FREQUENCY_FULL else Layout.HYPHENATION_FREQUENCY_NONE)
                .build()

        private fun draw(layout: Layout, x: Float, y: Float) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }

        fun book(p: SharePicture.OfBook) {
            facts(p.facts)
            // The largest size at which the title takes two lines; a very long one gets three smaller ones.
            val title = fitted(p.book.title, listOf(84f, 76f, 68f, 60f), 2) ?: fitted(p.book.title, listOf(60f, 54f, 48f), 3)
                ?: titleLayout(p.book.title, 48f, 3)
            val byline = p.byline.takeIf { it.isNotEmpty() }?.let { layout(it, plain(40f), SPAN.toInt(), 2) }
            val words = title.height + (byline?.let { it.height + 16 } ?: 0)

            val room = BOTTOM - FACT_HEIGHT - SECTION - words - WORDS_GAP - MARGIN
            val image = p.book.coverUrl?.let(covers::get)
            // A cover keeps its own shape here, unless it is a very odd one.
            val shape = image?.let { it.width / it.height.toFloat() }?.takeIf { it in 0.5f..1.1f } ?: (2 / 3f)
            val height = minOf(room, COVER_WIDTH * 1.5f, COVER_WIDTH / shape)
            val box = RectF(MARGIN, MARGIN, MARGIN + height * shape, MARGIN + height)
            cover(p.book, box, 12f)

            val left = box.right + 56
            var y = box.bottom - 4
            if (p.time.isNotEmpty()) {
                text(TIME_CAPTION, left, y, plain(LABEL))
                val size = fit(p.time, 150f, RIGHT - left)
                y -= 62
                p.time.asReversed().forEach {
                    large(it, left, y, paint(boldFace, size, accent, TIGHT))
                    y -= size
                }
            }

            val wordsTop = box.bottom + WORDS_GAP
            draw(title, MARGIN, wordsTop)
            byline?.let { draw(it, MARGIN, wordsTop + title.height + 16) }
        }

        private fun titleLayout(title: String, size: Float, lines: Int) = layout(title, paint(titleFace, size, ink, -0.01f), SPAN.toInt(), lines, 0.94f)

        private fun fitted(title: String, sizes: List<Float>, lines: Int): StaticLayout? =
            sizes.firstNotNullOfOrNull { size -> titleLayout(title, size, lines).takeIf { it.getEllipsisCount(it.lineCount - 1) == 0 && it.lineCount <= lines } }

        /** The size, at most [size], at which the widest of [lines] fits in [width]. */
        private fun fit(lines: List<String>, size: Float, width: Float): Float {
            val paint = paint(boldFace, size, ink, TIGHT)
            return minOf(size, size * width / lines.maxOf { paint.measureText(it) })
        }

        fun period(p: SharePicture.OfPeriod) {
            val size = fit(listOf(p.headline), if (p.captionBeside) YEAR_SIZE else HEAD_SIZE, SPAN)
            val head = paint(boldFace, size, ink, TIGHT)
            val baseline = MARGIN + size * CAP
            large(p.headline, MARGIN, baseline, head)
            p.caption?.let {
                if (p.captionBeside) text(it, MARGIN + head.measureText(p.headline) + 16, baseline, plain(CAPTION))
                else text(it, MARGIN, baseline + CAPTION_DROP, plain(CAPTION))
            }

            facts(p.facts)
            if (p.asLines) return yearLines(p, baseline + UNDER_HEAD)
            if (p.bars) yearBars(p, baseline + UNDER_HEAD + BAR_HEIGHT, Rect().also { head.getTextBounds(p.headline, 0, p.headline.length, it) }.width().toFloat())
            if (p.line.isNotEmpty()) monthLine(p, baseline + CAPTION_DROP + UNDER_HEAD)
            val floor = floor(p)
            p.named?.let { (label, book) ->
                val y = BOTTOM - FACT_HEIGHT - 66
                text(label, MARGIN, y, plain(LABEL))
                val title = layout(book.title.replace('\n', ' '), paint(titleFace, 56f, ink, -0.005f), SPAN.toInt(), 1)
                draw(title, MARGIN, y - LABEL - 14 - title.height + (title.height - title.getLineBaseline(0)) * 0.5f)
            }
            val wall = wall(p) ?: return time(p.time, floor)
            val shelf = if (wall.more > 0) floor - MORE_LINE else floor
            if (wall.more > 0) text("and ${wall.more} more", MARGIN, floor - 2, plain(LABEL))
            val top = shelf - wall.height
            shown(p, wall).forEachIndexed { i, book ->
                val x = MARGIN + wall.left(i)
                val y = top + wall.top(i)
                cover(book, RectF(x, y, x + wall.coverWidth, y + wall.coverHeight), (wall.coverWidth * 0.03f).coerceIn(5f, 12f))
            }
        }

        /** With no book to show, the time is the picture. */
        private fun time(lines: List<String>, floor: Float) {
            val size = fit(lines, 300f, SPAN)
            text(TIME_CAPTION, MARGIN, floor, plain(CAPTION))
            lines.asReversed().forEachIndexed { i, line ->
                large(line, MARGIN, floor - 84 - i * size * 0.95f, paint(boldFace, size, accent, TIGHT))
            }
        }

        private fun facts(facts: List<PictureFact>) {
            if (facts.isEmpty()) return
            val value = paint(boldFace, VALUE, ink, -0.015f)
            val label = plain(LABEL)
            val widths = facts.map { maxOf(value.measureText(it.value), label.measureText(it.label)) }
            val row = FactRow.fit(widths, SPAN, 40f, 88f)
            value.textSize = VALUE * row.scale
            label.textSize = LABEL * row.scale
            var x = MARGIN
            facts.forEachIndexed { i, fact ->
                value.color = if (fact.main) accent else ink
                text(fact.value, x, BOTTOM - 50, value)
                text(fact.label, x, BOTTOM, label)
                x += widths[i] * row.scale + row.gap
            }
        }

        /** A cover as the app shows it: the picture, or the spine colour with the title. */
        private fun cover(book: Book, box: RectF, radius: Float) {
            val spine = Rgb.parse(book.spineColor) ?: t.ringTrack.toArgb()
            val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val image = book.coverUrl?.let(covers::get)
            val shape = image?.let { it.width / it.height.toFloat() } ?: 0f
            val whole = image != null && shape / (box.width() / box.height()) in 0.85f..1.17f
            if (!whole) {
                fill.color = spine
                canvas.drawRoundRect(box, radius, radius, fill)
            }
            if (image == null) {
                coverTitle(book.title, box, SpineColors.textOn(spine))
            } else {
                // Almost the shape of a book: it fills the box and loses a thin edge. Others are shown whole on the spine colour.
                val across = box.width() / image.width
                val down = box.height() / image.height
                val scale = if (whole) maxOf(across, down) else minOf(across, down)
                val w = image.width * scale
                val h = image.height * scale
                fill.shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(box.centerX() - w / 2, box.centerY() - h / 2) })
                }
                if (whole) canvas.drawRoundRect(box, radius, radius, fill)
                else canvas.drawRect(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2, fill)
            }
            // A thin edge, so that a white cover keeps its shape on a light page and a black one on a dark page.
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = if (!whole && SpineColors.needsOutline(spine, t.ground)) t.tickMark.toArgb() else ColorUtils.setAlphaComponent(ink, 36)
            }
            canvas.drawRoundRect(RectF(box).apply { inset(1f, 1f) }, radius - 1, radius - 1, edge)
        }

        private fun coverTitle(title: String, box: RectF, colour: Int) {
            val width = (box.width() * 0.84f).toInt()
            val paint = paint(coverFace, box.width() * 0.135f, colour)
            val usual = paint.textSize
            // A long word or a long title makes it smaller, down to a point. Only then is a word divided, or the end left out.
            val word = title.split(Regex("\\s+")).maxOf { paint.measureText(it) }
            val divide = word * SMALLEST > width * 0.95f
            if (word > width * 0.95f) paint.textSize = usual * (width * 0.95f / word).coerceAtLeast(SMALLEST)
            fun lay() = layout(title, paint, width, 6, align = Layout.Alignment.ALIGN_CENTER, hyphens = divide)
            var layout = lay()
            while (layout.getEllipsisCount(layout.lineCount - 1) > 0 && paint.textSize > usual * SMALLEST) {
                paint.textSize *= 0.94f
                layout = lay()
            }
            draw(layout, box.centerX() - width / 2f, box.centerY() - layout.height / 2f)
        }
    }

    companion object {
        /** The longest a picture waits for covers from the web, and how many come at once. */
        private const val FETCH_MS = 15_000L
        private const val FETCH_AT_ONCE = 5

        const val WIDTH = 1080
        const val HEIGHT = 1350

        private const val MARGIN = 88f
        private const val RIGHT = WIDTH - MARGIN
        private const val SPAN = RIGHT - MARGIN

        private const val SIGNATURE = "Sessions"
        private const val TIME_CAPTION = "spent reading"

        /** The logo at the top right, and the app's name under it. [LOGO_INK] is how much of the icon's [LOGO_SQUARE] it fills. */
        private const val LOGO = 82f
        private const val LOGO_SQUARE = 108f
        private const val LOGO_INK = 57f
        private const val SIGNATURE_SIZE = 24f
        private const val SIGNATURE_LINE = 201f

        /** Where the figures end. */
        private const val BOTTOM = HEIGHT - MARGIN

        /** How much higher the wall could be than it gets. */
        private const val WALL_ROOM = 50

        private const val YEAR_SIZE = 260f

        /** A long month leaves room for the logo beside it. */
        private const val HEAD_SIZE = 156f
        private const val CAPTION = 40f
        private const val CAPTION_DROP = 74f
        private const val VALUE = 60f
        private const val LABEL = 36f

        /** The height of a capital or a digit in Inter, as a part of the text size. */
        private const val CAP = 0.727f

        /** How much smaller the title on a cover gets, at most, to fit. */
        private const val SMALLEST = 0.68f

        /** Letter spacing for large type. */
        private const val TIGHT = -0.025f

        /** The height of the headline: with its caption beside it, and with the caption under it. */
        private const val YEAR_HEAD = YEAR_SIZE * CAP
        private const val CAPTION_HEAD = HEAD_SIZE * CAP + CAPTION_DROP

        /** Between the headline, the covers and the figures. */
        private const val SECTION = 56f

        /** From the headline to the line, the bars or the lines under it. */
        private const val UNDER_HEAD = 52f
        private const val PIECE_RADIUS = 4f
        private const val MONTH_LINE = 16f
        private const val BAR_WIDTH = 24f
        private const val BAR_HEIGHT = 64f

        /** What stands for a month without reading. */
        private const val STUB = 6f
        private const val YEAR_LINE = 28f
        private const val YEAR_LINE_STEP = 68f

        /** How much lower a year's covers begin, so that they stay clear of the bars. */
        private const val UNDER_BARS = 23

        /** From the top of a figure to the bottom of its label. */
        private const val FACT_HEIGHT = 50 + VALUE * CAP
        /** Between a book's cover and its title. */
        private const val WORDS_GAP = 52f
        private const val NAMED_HEIGHT = 174f
        private const val MORE_LINE = 60

        /** The widest a book's own cover gets. Web covers are 180 pixels wide, so larger only looks softer. */
        private const val COVER_WIDTH = 480
    }
}
