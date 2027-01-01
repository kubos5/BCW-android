package com.bcw.classeviva.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Vacanze del calendario scolastico: i periodi in Tu › Calendario scolastico e i giorni senza "Lezione in corso". */
class HolidaysTest {
    private fun day(month: Int, day: Int) = LocalDate.of(if (month > 8) 2026 else 2027, month, day)

    /** Dal 1° dicembre al 31 gennaio, con le vacanze di Natale e l'8 dicembre. */
    private fun calendar(saturdays: Boolean, weekend: String = "ND") = generateSequence(day(12, 1)) { it.plusDays(1) }.takeWhile { it <= day(1, 31) }.map {
        val weekday = it.dayOfWeek.value
        val open = weekday <= if (saturdays) 6 else 5
        val holiday = it == day(12, 8) || (it >= day(12, 23) && it <= day(1, 6))
        CalendarDay(it, if (!open) weekend else if (holiday) "HD" else "SD")
    }.toList()

    @Test
    fun periods() {
        assertEquals(listOf(day(12, 8) to day(12, 8), day(12, 23) to day(1, 6)), holidayPeriods(calendar(saturdays = false)))
    }

    @Test
    fun holidays() {
        for (weekend in listOf("ND", "NW", "HD")) {
            val days = calendar(saturdays = false, weekend)
            assertTrue(isSchoolHoliday(day(1, 1), days))
            assertTrue(isSchoolHoliday(day(12, 8), days))
            // Un sabato e una domenica dentro alle vacanze di Natale.
            assertTrue(isSchoolHoliday(day(12, 26), days))
            assertTrue(isSchoolHoliday(day(1, 3), days))
            assertFalse(isSchoolHoliday(day(1, 7), days))
            // Un fine settimana qualsiasi: gli eventi dell'orario li ha messi l'utente.
            assertFalse(isSchoolHoliday(day(1, 16), days))
            assertFalse(isSchoolHoliday(day(1, 17), days))
        }
    }

    @Test
    fun saturdaySchool() {
        // Dove di sabato si va a scuola, un sabato di chiusura è vacanza.
        val days = calendar(saturdays = true).map { if (it.date == day(1, 16)) CalendarDay(it.date, "HD") else it }
        assertTrue(isSchoolHoliday(day(1, 16), days))
        assertFalse(isSchoolHoliday(day(1, 23), days))
        assertFalse(isSchoolHoliday(day(1, 17), days))
    }

    @Test
    fun withoutCalendar() = assertFalse(isSchoolHoliday(day(1, 1), emptyList()))
}
