package app.readingclock.domain

import app.readingclock.data.Book
import app.readingclock.data.Session
import app.readingclock.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageProgressTest {
    private val minute = 60_000L
    private val hour = 3600L

    private fun book(total: Int? = 300, start: Int? = null) =
        Book(id = 1, title = "Middlemarch", spineColor = "#A94F35", createdEpochMs = 0, totalPages = total, startPage = start)

    /** The [n]th session of the book, [minutes] long. */
    private fun session(n: Int, minutes: Int, page: Int? = null, bookId: Long? = 1): Session {
        val start = n * 24 * 60 * minute
        return Session(
            id = n.toLong(), dayKey = "2026-12-01", bookId = bookId,
            startEpochMs = start, endEpochMs = start + minutes * minute, endPage = page,
        )
    }

    /** Time for [toGo] pages at a pace of [pages] in [minutes]. */
    private fun left(toGo: Int, pages: Int, minutes: Int) = toGo * (minutes * minute) / pages / 1000

    @Test fun `nothing known shows nothing, even with a total`() {
        assertNull(Pages.progress(book(), listOf(session(1, 60))))
    }

    @Test fun `a start page alone is progress without an estimate`() {
        assertEquals(PageProgress(120, 300, null), Pages.progress(book(start = 120), emptyList()))
    }

    @Test fun `pace runs from the start page to the first noted page`() {
        // 30 pages an hour, 150 pages to go.
        assertEquals(
            PageProgress(150, 300, 5 * hour),
            Pages.progress(book(start = 120), listOf(session(1, 60, 150))),
        )
    }

    @Test fun `without a start page the book was begun at page 1, so the first session counts`() {
        val first = session(1, 60, 50)
        assertEquals(PageProgress(50, 300, left(250, 49, 60)), Pages.progress(book(), listOf(first)))
        assertEquals(PageProgress(140, 300, left(160, 139, 120)), Pages.progress(book(), listOf(first, session(2, 60, 140))))
        assertEquals(Pages.progress(book(start = 1), listOf(first)), Pages.progress(book(), listOf(first)))
    }

    @Test fun `time without a page counts towards the next noted page`() {
        val sessions = listOf(session(1, 30, 100), session(2, 60), session(3, 60, 140))
        assertEquals(PageProgress(140, 300, left(160, 139, 150)), Pages.progress(book(), sessions))
    }

    @Test fun `time after the last noted page is not counted yet`() {
        val sessions = listOf(session(1, 30, 100), session(2, 60, 140), session(3, 500))
        assertEquals(PageProgress(140, 300, left(160, 139, 90)), Pages.progress(book(), sessions))
    }

    @Test fun `going back restarts from the new page and keeps the pace so far`() {
        val sessions = listOf(session(1, 30, 100), session(2, 60, 140), session(3, 45, 120))
        assertEquals(PageProgress(120, 300, left(180, 139, 90)), Pages.progress(book(), sessions))
    }

    @Test fun `a reopened book read again starts from the new page`() {
        val sessions = listOf(session(1, 600, 300), session(2, 30, 20), session(3, 60, 60))
        // 300 pages in 10h, then 40 in 1h: 340 pages in 11h.
        assertEquals(PageProgress(60, 300, 240 * 11 * hour / 340), Pages.progress(book(start = 0), sessions))
    }

    @Test fun `page past the total drops the total and the estimate`() {
        assertEquals(PageProgress(310, null, null), Pages.progress(book(start = 200), listOf(session(1, 60, 310))))
    }

    @Test fun `last page has nothing left`() {
        assertEquals(PageProgress(300, 300, null), Pages.progress(book(start = 200), listOf(session(1, 60, 300))))
    }

    @Test fun `no total still shows the page`() {
        assertEquals(PageProgress(150, null, null), Pages.progress(book(total = null, start = 100), listOf(session(1, 60, 150))))
    }

    @Test fun `too few pages or too little time gives no estimate`() {
        assertNull(Pages.progress(book(start = 100), listOf(session(1, 60, 109)))!!.secondsLeft)
        assertNull(Pages.progress(book(start = 100), listOf(session(1, 19, 130)))!!.secondsLeft)
        assertEquals(190L * 120, Pages.progress(book(start = 100), listOf(session(1, 20, 110)))!!.secondsLeft)
    }

    @Test fun `no pages gained is no estimate, not a division by zero`() {
        assertNull(Pages.progress(book(start = 100), listOf(session(1, 60, 100)))!!.secondsLeft)
    }

    @Test fun `other books and the running session are ignored`() {
        val running = Session(id = 9, dayKey = "2026-12-01", bookId = 1, startEpochMs = 0)
        val sessions = listOf(running, session(1, 60, 150), session(2, 60, 7, bookId = 2), session(3, 60, 8, bookId = null))
        assertEquals(PageProgress(150, 300, 5 * hour), Pages.progress(book(start = 120), sessions))
    }

    @Test fun `sessions are read in time order`() {
        val sessions = listOf(session(2, 60, 140), session(1, 30, 100))
        assertEquals(140, Pages.progress(book(), sessions)!!.currentPage)
    }

    @Test fun `the estimate waits until the book has been read long enough`() {
        val p = PageProgress(150, 300, 5 * hour)
        assertEquals(PageProgress(150, 300, null), p.shownAfter(hour - 1, hour))
        assertEquals(p, p.shownAfter(hour, hour))
    }

    @Test fun `pages are asked for while the total or the current page is missing`() {
        val noted = listOf(session(1, 60, 100))
        val unnoted = listOf(session(1, 60))
        assertEquals(true, Pages.needsPages(book(total = null), noted, hour, hour))
        assertEquals(true, Pages.needsPages(book(total = 300), unnoted, hour, hour))
        assertEquals(true, Pages.needsPages(book(total = null), unnoted, hour, hour))
        assertEquals(false, Pages.needsPages(book(total = 300), noted, 9 * hour, hour))
    }

    @Test fun `pages are not asked for before the reading time is up`() {
        assertEquals(false, Pages.needsPages(book(total = null), listOf(session(1, 60)), hour - 1, hour))
    }

    @Test fun `a cleared total counts as missing`() {
        val cleared = book(total = TotalPages.CLEARED)
        assertEquals(true, Pages.needsPages(cleared, listOf(session(1, 60, 100)), hour, hour))
        assertEquals(PageProgress(100, null, null), Pages.progress(cleared, listOf(session(1, 60, 100))))
    }

    @Test fun `a start page is not the current page once the book has been timed`() {
        assertEquals(true, Pages.needsCurrentPage(book(start = 100), listOf(session(1, 60))))
        assertEquals(false, Pages.needsCurrentPage(book(start = 100), listOf(session(1, 60, 130), session(2, 60))))
        // Time added by hand only: the sheet can only store a start page, so that has to do.
        assertEquals(false, Pages.needsCurrentPage(book(start = 100), emptyList()))
        assertEquals(true, Pages.needsCurrentPage(book(), emptyList()))
    }

    @Test fun `other books and the running session don't answer for this one`() {
        val running = Session(id = 9, dayKey = "2026-12-01", bookId = 1, startEpochMs = 0, endPage = 5)
        assertEquals(true, Pages.needsCurrentPage(book(), listOf(session(1, 60), session(2, 60, 40, bookId = 2), running)))
    }

    @Test fun `filling in the sheet gives an estimate, and the start page changes it`() {
        val filled = listOf(session(1, 30), session(2, 30, 130))
        assertEquals(170 * 2 * 60L, Pages.progress(book(start = 100), filled)!!.secondsLeft)
        assertEquals(left(170, 129, 60), Pages.progress(book(), filled)!!.secondsLeft)
    }

    @Test fun `text leaves out what is unknown`() {
        assertEquals("Page 120", PageProgress(120, null, null).text)
        assertEquals("Page 120 of 300", PageProgress(120, 300, null).text)
        assertEquals("Page 120 of 300 · about 3h left", PageProgress(120, 300, 3 * hour + 400).text)
        assertEquals("about 3h left", PageProgress(120, 300, 3 * hour + 400).timeLeftText)
        assertEquals(null, PageProgress(120, 300, null).timeLeftText)
    }

    @Test fun `the switch in Settings turns the time left off for good`() {
        assertEquals(3600L, Settings().timeLeftAfterSeconds)
        assertEquals(Long.MAX_VALUE, Settings(timeLeftEnabled = false).timeLeftAfterSeconds)
    }

    @Test fun `rough durations`() {
        assertEquals("5m", Pages.roughly(20))
        assertEquals("40m", Pages.roughly(41 * 60))
        assertEquals("55m", Pages.roughly(57 * 60))
        assertEquals("1h", Pages.roughly(58 * 60))
        assertEquals("1h 30m", Pages.roughly(80 * 60))
        assertEquals("4h 30m", Pages.roughly(4 * 3600 + 40 * 60))
        assertEquals("5h", Pages.roughly(4 * 3600 + 50 * 60))
        assertEquals("12h", Pages.roughly(12 * 3600 + 20 * 60))
    }
}
