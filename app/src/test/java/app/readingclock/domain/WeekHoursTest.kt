package app.readingclock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekHoursTest {
    @Test fun `a point or a comma`() {
        assertEquals(90, WeekHours.minutes("1.5"))
        assertEquals(90, WeekHours.minutes("1,5"))
        assertEquals(90, WeekHours.minutes("1.50"))
        assertEquals(135, WeekHours.minutes("2,25"))
        assertEquals(240, WeekHours.minutes("4"))
        assertEquals(240, WeekHours.minutes("04"))
        assertEquals(30, WeekHours.minutes(".5"))
        assertEquals("to the nearest minute", 80, WeekHours.minutes("1.33"))
        assertEquals("not an hour and a half", 78, WeekHours.minutes("1.30"))
    }

    @Test fun `from half an hour to 99 hours`() {
        assertEquals(30, WeekHours.minutes("0.5"))
        assertEquals(5940, WeekHours.minutes("99"))
        assertEquals(5940, WeekHours.minutes("99.00"))
        for (text in listOf("0", "0.0", "0.49", "00", "99.01", "99,5", "100")) assertNull(text, WeekHours.minutes(text))
    }

    @Test fun `no number`() {
        for (text in listOf("", ".", ",", "1.5.", "1.5.2", "1.5,2", "1.555", "-2", "+2", " 2", "2h", "1h 30", "1e1", "٣")) assertNull(text, WeekHours.minutes(text))
        assertEquals("nothing after the point yet", 60, WeekHours.minutes("1."))
        assertNull(WeekHours.minutes("0."))
    }

    @Test fun `the field refuses what doesn't fit`() {
        for (text in listOf("", "1", "12", ".", "1.", "1,5", "12.25", ".5")) assertTrue(text, WeekHours.fits(text))
        for (text in listOf("123", "1.255", "1.5,2", "1..", "-2", "1h 30", "٣")) assertFalse(text, WeekHours.fits(text))
    }

    @Test fun `shown again as it was typed, without needless zeros`() {
        for (text in listOf("0.5", "1", "1.5", "2.25", "3.1", "10", "20.75", "99")) assertEquals(text, WeekHours.text(WeekHours.minutes(text)!!))
        assertEquals("1,5", WeekHours.text(90, ','))
        assertEquals("1.5", WeekHours.text(WeekHours.minutes("1.50")!!))
    }

    @Test fun `saving again what is shown changes nothing`() {
        for (minutes in WeekHours.MINUTES) assertEquals(minutes, WeekHours.minutes(WeekHours.text(minutes)))
    }
}
