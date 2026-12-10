package com.bcw.classeviva.widget

import androidx.compose.ui.graphics.Color
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.timetable.EntryTint
import com.bcw.classeviva.data.timetable.matchTests
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.util.Dates
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs

/** Colore di una materia nei widget: il tono per il tema chiaro e quello per lo scuro. */
data class WidgetTint(val light: Color, val dark: Color)

/**
 * Ciò che mostrano i widget, come `WidgetSnapshot` di iOS: i dati già pronti, presi dall'app
 * (`from`), d'esempio (`sample`) o vuoti. Le viste dei widget leggono solo questo, così la galleria
 * del menu di debug mostra gli stessi widget con qualsiasi dato e a qualsiasi ora.
 */
class WidgetSnapshot(
    val signedIn: Boolean,
    /** L'istante a cui si riferisce (l'ora vera, o quella simulata nella galleria). */
    val now: LocalDateTime,
    val hasTimetable: Boolean = false,
    /** Da oggi, `DAY_COUNT` giorni con gli eventi dell'orario. */
    val days: List<Day> = emptyList(),
    /** Compiti, verifiche ed eventi dei prossimi `AGENDA_DAYS` giorni, in ordine. */
    val agenda: List<AgendaItem> = emptyList(),
    val grades: Grades? = null,
    /** Build del Play Store senza BCW+: i widget invitano a sbloccarli (`LockedContent`). */
    val locked: Boolean = false,
    val price: String = PlusStore.fallbackPrice,
) {
    val today: LocalDate get() = now.toLocalDate()
    val minute: Int get() = Dates.minuteOfDay(now)

    /** Gli eventi dell'orario di un giorno (vuoto oltre i giorni dell'istantanea). */
    fun events(day: LocalDate): List<Event> = days.firstOrNull { it.date == day }?.events.orEmpty()

    fun isHoliday(day: LocalDate): Boolean = days.firstOrNull { it.date == day }?.isHoliday == true

    class Day(val date: LocalDate, val events: List<Event>, val isHoliday: Boolean = false)

    /** Un evento dell'orario, con l'ora in minuti dalla mezzanotte. */
    data class Event(
        val id: String, val title: String, val room: String = "", val teacher: String = "",
        val start: Int, val end: Int, val isBreak: Boolean = false, val isTest: Boolean = false, val tint: WidgetTint,
    )

    class AgendaItem(
        val id: Long, val kind: AgendaKind, val begin: LocalDateTime, val end: LocalDateTime, val isFullDay: Boolean,
        val title: String, val text: String, val author: String = "", val isDone: Boolean = false, val tint: WidgetTint,
    ) {
        val day: LocalDate get() = begin.toLocalDate()
    }

    class Grades(
        val average: Double?,
        /** Il periodo in corso, o l'ultimo con dei voti. */
        val current: PeriodAverage?,
        val periods: List<PeriodAverage>,
        /** Quanti voti fanno media. */
        val counting: Int,
        /** Gli ultimi voti (solo Android: nel widget Media ingrandito). */
        val recent: List<RecentGrade> = emptyList(),
    )

    class PeriodAverage(val position: Int, val name: String, val average: Double?)

    /** Un voto recente: `value` è nullo se non fa media (grigio). */
    class RecentGrade(val subject: String, val display: String, val date: LocalDate, val value: Double?)

    companion object {
        /** I giorni dell'orario nell'istantanea (come su iOS). */
        const val DAY_COUNT = 8

        /** I giorni dell'agenda (come su iOS). */
        const val AGENDA_DAYS = 14

        fun signedOut(now: LocalDateTime = Dates.now()) = WidgetSnapshot(signedIn = false, now = now)

        /** Con l'account ma senza orario, compiti, verifiche e voti. */
        fun empty(now: LocalDateTime = Dates.now()) = WidgetSnapshot(signedIn = true, now = now)

        /**
         * I dati dell'app adesso. Nella build del Play Store senza BCW+ niente dati: i widget invitano
         * a sbloccarli. Con "Lezione in corso nei widget" (menu di debug) gli orari si spostano in modo
         * che la prima lezione di oggi sia cominciata da 20 minuti, come su iOS.
         */
        fun from(model: AppModel, light: BCWColors, dark: BCWColors, now: LocalDateTime = Dates.now()): WidgetSnapshot {
            if (!PlusStore.isUnlocked) return WidgetSnapshot(signedIn = model.phase == Phase.signedIn, now = now, locked = true, price = PlusStore.price)
            if (model.phase != Phase.signedIn) return signedOut(now)
            val today = now.toLocalDate()
            val store = model.timetable
            val prefs = model.preferences
            // Come nella vista Lista: le verifiche si segnano solo con "Mostra le verifiche".
            val showsTests = prefs.timetableShowsTests
            fun tint(t: EntryTint) = WidgetTint(t.color(light), t.color(dark))
            var days = (0 until DAY_COUNT).map { offset ->
                val day = today.plusDays(offset.toLong())
                val entries = store.entriesOn(day, includingDraft = false)
                // Verifiche segnate a mano o di Classeviva (non nascoste), collegate come nell'orario.
                val tests = entries.filter { store.isManualTest(it, day) }.map { it.id }.toMutableSet()
                val match = matchTests(model.events(day).filter { it.kind == AgendaKind.test }, entries)
                for ((id, list) in match.matched) if (list.any { store.hiddenReason(it, false) == null }) tests += id
                Day(
                    day,
                    entries.map {
                        Event(it.id, it.displayTitle, it.room, it.teacher, it.start, it.end, it.isBreak, showsTests && it.id in tests, tint(store.tint(it)))
                    },
                    isHoliday = model.calendarStatus(day)?.isHoliday == true,
                )
            }
            if (DebugOverrides.widgetNowLesson) days = shifted(days, Dates.minuteOfDay(now))

            val end = today.plusDays(AGENDA_DAYS.toLong())
            val agenda = model.agenda
                .filter { !it.day.isBefore(today) && it.day.isBefore(end) }
                .filter { !(prefs.hideCompletedHomework && prefs.isCompleted(it)) }
                .sortedBy { it.begin }
                .take(60)
                .map {
                    val subject = it.subjectId
                    AgendaItem(
                        it.id, it.kind, it.begin, it.end, it.isFullDay, it.title, it.notes, it.authorName,
                        isDone = it.kind == AgendaKind.homework && prefs.isCompleted(it),
                        tint = if (subject == null) WidgetTint(light.scheme.onSurfaceVariant, dark.scheme.onSurfaceVariant)
                        else WidgetTint(light.subject((abs(subject) % 12).toInt()).color, dark.subject((abs(subject) % 12).toInt()).color),
                    )
                }

            return WidgetSnapshot(
                signedIn = true, now = now, hasTimetable = !store.isEmpty, days = days, agenda = agenda,
                grades = grades(model, today),
            )
        }

        /** Medie come nei Voti (stesso modo di calcolo scelto nelle Impostazioni). */
        private fun grades(model: AppModel, today: LocalDate): Grades? {
            if (model.grades.isEmpty()) return null
            val book = model.gradeBook
            val periods = book.activePeriods
            val current = periods.firstOrNull { it.contains(today) } ?: periods.lastOrNull()
            fun average(position: Int, name: String) = PeriodAverage(position, name, book.average(position))
            return Grades(
                average = book.average(),
                current = current?.let { average(it.position, it.name) },
                periods = periods.map { average(it.position, it.name) },
                counting = model.grades.count { it.countsTowardAverage },
                recent = book.grades.sortedByDescending { it.date }.take(16).map {
                    RecentGrade(it.subjectName, it.displayValue, it.date, if (it.countsTowardAverage) it.value else null)
                },
            )
        }

        /** Gli orari spostati: la prima lezione di oggi comincia 20 minuti fa (menu di debug). */
        private fun shifted(days: List<Day>, minute: Int): List<Day> {
            val first = days.firstOrNull()?.events?.filter { !it.isBreak }?.minOfOrNull { it.start } ?: return days
            val shift = minute - 20 - first
            return days.map { day ->
                Day(day.date, day.events.mapNotNull {
                    val start = (it.start + shift).coerceIn(0, 24 * 60)
                    val end = (it.end + shift).coerceIn(0, 24 * 60)
                    if (end > start) it.copy(start = start, end = end) else null
                }, day.isHoliday)
            }
        }

        /**
         * L'esempio della galleria dei widget (come su iOS): cinque lezioni nei giorni di scuola con
         * l'intervallo, una verifica tra due giorni, compiti, un'uscita e una media del 7,42. Il giorno di
         * oggi, se è sabato o domenica, prende le lezioni del lunedì: così la lezione in corso si vede sempre.
         */
        fun sample(now: LocalDateTime = Dates.now()): WidgetSnapshot {
            val today = now.toLocalDate()
            fun tint(light: Int, dark: Int) = WidgetTint(Color(0xFF000000.toInt() or light), Color(0xFF000000.toInt() or dark))
            val math = tint(0x5357A0, 0xBFC1FF)
            val italian = tint(0x9E412B, 0xFFB4A3)
            val english = tint(0x29685F, 0x94D2C7)
            val history = tint(0x7C5808, 0xEFBF6A)
            val science = tint(0x306388, 0x9CCCF6)
            val art = tint(0x854A78, 0xF8B0E4)
            val pe = tint(0x4C671D, 0xB1D27B)
            val pause = tint(0x9A8C78, 0xB8AC98)
            val rows = listOf(
                listOf("Matematica", "2B", "Rossi Giorgio") to math, listOf("Italiano", "2B", "Bianchi Laura") to italian,
                listOf("Inglese", "Lab 1", "Smith Anna") to english, listOf("Storia", "2B", "Verdi Andrea") to history,
                listOf("Scienze", "Lab 2", "Neri Paola") to science, listOf("Arte", "Aula disegno", "Gallo Marco") to art,
                listOf("Educazione fisica", "Palestra", "Fontana Luca") to pe,
            )
            val week = (1..7).map { weekday ->
                if (weekday > 5) return@map emptyList()
                buildList {
                    for (hour in 0 until 5) {
                        val (texts, color) = rows[(hour + weekday * 2) % rows.size]
                        val start = 8 * 60 + hour * 60 + if (hour >= 3) 10 else 0
                        add(Event("$weekday-$hour", texts[0], texts[1], texts[2], start, start + 60, tint = color))
                        if (hour == 2) add(Event("$weekday-b", "Intervallo", start = 11 * 60, end = 11 * 60 + 10, isBreak = true, tint = pause))
                    }
                }
            }
            val days = (0 until DAY_COUNT).map { offset ->
                val day = today.plusDays(offset.toLong())
                var events = week[day.dayOfWeek.value - 1]
                if (offset == 0 && events.isEmpty()) events = week[0]
                if (offset == 2) {
                    val index = events.indexOfFirst { !it.isBreak }
                    if (index >= 0) events = events.toMutableList().also { it[index] = it[index].copy(isTest = true) }
                }
                Day(day, events)
            }
            fun at(offset: Long, hour: Long = 0) = today.plusDays(offset).atStartOfDay().plusHours(hour)
            val agenda = listOf(
                AgendaItem(1, AgendaKind.homework, at(1), at(1), true, "Matematica", "Esercizi 12–18 a pagina 154", tint = math),
                AgendaItem(2, AgendaKind.homework, at(1), at(1), true, "Inglese", "Leggere il capitolo 4 e rispondere alle domande", tint = english),
                AgendaItem(3, AgendaKind.test, at(2, 9), at(2, 10), false, "Storia", "Verifica scritta sulla Rivoluzione francese", "Verdi Andrea", tint = history),
                AgendaItem(4, AgendaKind.event, at(3, 10), at(3, 12), false, "Uscita didattica", "Visita al museo di scienze naturali", tint = science),
                AgendaItem(5, AgendaKind.homework, at(4), at(4), true, "Italiano", "Tema: un viaggio che ricordi", tint = italian),
                AgendaItem(6, AgendaKind.test, at(6, 8), at(6, 9), false, "Matematica", "Verifica su equazioni di secondo grado", "Rossi Giorgio", tint = math),
            )
            val recent = listOf(
                RecentGrade("Matematica", "8", today.minusDays(1), 8.0), RecentGrade("Inglese", "7½", today.minusDays(3), 7.5),
                RecentGrade("Storia", "6-", today.minusDays(4), 5.75), RecentGrade("Italiano", "7+", today.minusDays(6), 7.25),
                RecentGrade("Scienze", "9", today.minusDays(8), 9.0), RecentGrade("Arte", "8", today.minusDays(9), 8.0),
                RecentGrade("Matematica", "5½", today.minusDays(11), 5.5), RecentGrade("Educazione fisica", "8½", today.minusDays(12), 8.5),
            )
            val period = PeriodAverage(1, "Trimestre", 7.42)
            return WidgetSnapshot(
                signedIn = true, now = now, hasTimetable = true, days = days, agenda = agenda,
                grades = Grades(7.42, period, listOf(period), 18, recent),
            )
        }
    }
}

/** Il colore di una tinta dell'orario nel tema dato. */
fun EntryTint.color(c: BCWColors): Color = when (this) {
    is EntryTint.Subject -> c.subject(index).color
    EntryTint.Break -> c.breakTint
    is EntryTint.Hex -> Color(0xFF000000.toInt() or hex)
}
