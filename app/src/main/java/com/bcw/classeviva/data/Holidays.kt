package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import java.time.LocalDate

/**
 * Vacanze e chiusure della scuola (Tu › Calendario scolastico): i giorni feriali senza lezione, uniti se in
 * mezzo c'è solo un fine settimana. Il primo e l'ultimo giorno di ogni periodo, in ordine.
 */
fun holidayPeriods(days: List<CalendarDay>): List<Pair<LocalDate, LocalDate>> {
    val periods = mutableListOf<Pair<LocalDate, LocalDate>>()
    var current: Pair<LocalDate, LocalDate>? = null
    for (d in days.sortedBy { it.date }) {
        if (!d.isHoliday || Dates.isWeekend(d.date)) continue
        val c = current
        current = if (c != null && Dates.daysBetween(c.second, d.date) <= 3) c.first to d.date
        else {
            if (c != null) periods += c
            d.date to d.date
        }
    }
    current?.let { periods += it }
    return periods
}

/**
 * È un giorno di vacanza: un giorno feriale di chiusura, o un fine settimana dentro a una vacanza. Un sabato o una
 * domenica qualsiasi no, anche se la scuola è chiusa: se l'orario ha degli eventi li ha messi l'utente. Dove di
 * sabato si va a scuola, conta come gli altri giorni.
 */
fun isSchoolHoliday(day: LocalDate, days: List<CalendarDay>): Boolean {
    val status = days.firstOrNull { it.date == day }
    if (status?.isSchoolDay == true) return false
    if (status?.isHoliday == true && (!Dates.isWeekend(day) || days.any { it.isSchoolDay && it.date.dayOfWeek == day.dayOfWeek })) return true
    return holidayPeriods(days).any { day >= it.first && day <= it.second }
}
