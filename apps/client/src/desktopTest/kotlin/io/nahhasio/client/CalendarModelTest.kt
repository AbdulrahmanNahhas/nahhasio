package io.nahhasio.client

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CalendarModelTest {
    @Test
    fun calendarUsesSundayFirstAndGregorianLeapDays() {
        assertEquals(0, LocalDate(2026, 11, 1).sundayIndex)
        assertEquals(6, LocalDate(2026, 11, 7).sundayIndex)
        assertEquals(28, monthDays(1900, 2))
        assertEquals(29, monthDays(2000, 2))
        assertEquals(30, monthDays(2026, 11))
    }

    @Test
    fun periodNavigationClearsTheSelectedDayAndBoundsTheYear() {
        val december = CalendarSelection(year = 2026, month = 12, day = 31)
        val january = december.shiftMonths(1)
        assertEquals(2027, january.year)
        assertEquals(1, january.month)
        assertNull(january.day)
        assertEquals(1, december.copy(year = 1, month = 1).shiftMonths(-1).year)
        assertEquals(12, december.copy(year = 9999).shiftMonths(1).month)
        assertEquals(4, december.query().season)
        assertNull(december.copy(wholeYear = true).query().season)
        assertNull(december.copy(view = CalendarView.Upcoming).query().year)
    }
}
