package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class GoingByTest {
    private fun lines(basis: TimeBasis, span: TimeSpan = TimeSpan.FOUR_WEEKS, noDate: NoDate? = null) =
        GoingBy.of(basis, span, noDate, "1h 30m a week").run { listOfNotNull(this.noDate, line) }

    @Test fun `it always says what the date goes by, the usual choice too`() {
        assertEquals(listOf("Going by the last 4 weeks"), lines(TimeBasis.BOOK))
        assertEquals(listOf("Going by the last 7 days"), lines(TimeBasis.BOOK, TimeSpan.SEVEN_DAYS))
        assertEquals(listOf("Going by all reading, last 4 weeks"), lines(TimeBasis.ALL))
        assertEquals(listOf("Going by all reading, last 7 days"), lines(TimeBasis.ALL, TimeSpan.SEVEN_DAYS))
        assertEquals(listOf("Going by 1h 30m a week"), lines(TimeBasis.CUSTOM))
    }

    @Test fun `without a date it says why`() {
        assertEquals(listOf("Not started", "Going by the last 4 weeks"), lines(TimeBasis.BOOK, noDate = NoDate.NOT_STARTED))
        assertEquals(listOf("More than a year away", "Going by 1h 30m a week"), lines(TimeBasis.CUSTOM, noDate = NoDate.FAR_OFF))
    }

    @Test fun `nothing read in those days is said once`() {
        for (basis in listOf(TimeBasis.BOOK, TimeBasis.ALL)) {
            assertEquals(listOf("Nothing read in the last 4 weeks"), lines(basis, noDate = NoDate.NOT_RECENT))
            assertEquals(listOf("Nothing read in the last 7 days"), lines(basis, TimeSpan.SEVEN_DAYS, NoDate.NOT_RECENT))
        }
    }
}
