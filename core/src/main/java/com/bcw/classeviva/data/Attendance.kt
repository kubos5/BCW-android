package com.bcw.classeviva.data

import java.time.LocalDate
import kotlin.math.max

/**
 * Le assenze dell'anno in Tu › Calendario scolastico (4.1.2, richiesta dell'utente): quante finora,
 * la parte dei giorni di lezione passati in classe o assenti e quante se ne possono ancora fare.
 *
 * Si contano i giorni di assenza intera (ritardi e uscite no: Classeviva non dice quante ore
 * valgono). Il limite di serie è un quarto dei giorni di lezione dell'anno: per la validità dell'anno
 * serve la frequenza di almeno tre quarti dell'orario annuale (DPR 122/2009, art. 14). La scuola può
 * prevedere un numero diverso, che si sceglie per ogni account (`absenceLimits`).
 */
data class Attendance(
    /** Giorni di assenza fino a oggi compreso. */
    val absences: Int,
    /** Giorni di lezione fino a oggi compreso. */
    val elapsed: Int,
    /** Giorni di lezione di tutto l'anno. */
    val schoolDays: Int,
    /** Assenze consentite: quelle scelte, o un quarto dei giorni di lezione. */
    val limit: Int,
    /** Il limite è stato scelto a mano. */
    val isCustomLimit: Boolean,
) {
    /** La parte dei giorni di lezione passati da assente (0…1), `null` prima del primo giorno di lezione. */
    val absentShare: Double? get() = if (elapsed > 0) (absences.toDouble() / elapsed).coerceIn(0.0, 1.0) else null

    /** La parte dei giorni di lezione passati in classe. */
    val presentShare: Double? get() = absentShare?.let { 1 - it }

    /** Assenze che si possono ancora fare (negativo: limite superato di tanto). */
    val remaining: Int get() = limit - absences

    companion object {
        /** Il limite di serie: un quarto dei giorni di lezione dell'anno. */
        fun defaultLimit(schoolDays: Int): Int = schoolDays / 4

        /** Il riepilogo, o `null` senza il calendario della scuola. */
        fun of(days: List<CalendarDay>, absences: List<Absence>, today: LocalDate, customLimit: Int? = null): Attendance? {
            val school = days.filter { it.isSchoolDay }
            if (school.isEmpty()) return null
            val absent = absences.filter { it.kind == AbsenceKind.absence && it.date <= today }.map { it.date }.toSet().size
            val elapsed = school.count { it.date <= today }
            val limit = customLimit?.takeIf { it >= 0 }
            return Attendance(absent, max(elapsed, 0), school.size, limit ?: defaultLimit(school.size), limit != null)
        }
    }
}
