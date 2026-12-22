package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.AbsenceKind
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.isAwaitingApproval
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.data.timetable.matchTests
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.time.LocalDate
import java.time.LocalDateTime

/** Una prova che si farà davvero: non annullata, non rinviata e non spostata a un altro giorno. */
val AgendaEvent.isActiveTest: Boolean
    get() = kind == AgendaKind.test && smart?.change.let { it != EventChange.Cancelled && it != EventChange.Postponed && it !is EventChange.MovedTo }

/** Ciò che serve per raccontare una giornata. */
class DayFacts(
    val day: LocalDate,
    val now: LocalDateTime,
    /** L'orario di quel giorno; vuoto se non c'è o se è bloccato. */
    val entries: List<TimetableEntry> = emptyList(),
    val isHoliday: Boolean = false,
    /** Gli eventi dell'agenda di quel giorno. */
    val events: List<AgendaEvent> = emptyList(),
    val isDone: (AgendaEvent) -> Boolean = { false },
    /** Le prove dei giorni dopo, in ordine. */
    val nextTests: List<AgendaEvent> = emptyList(),
    val absences: List<Absence> = emptyList(),
    /** Ore di lezione firmate sul registro (giorni passati). */
    val registeredHours: Int = 0,
    val grades: List<Grade> = emptyList(),
)

/**
 * Il riassunto della giornata: due o tre frasi composte dai dati del registro e dell'orario, mai generate
 * da un modello, quindi non può dire cose che sul registro non ci sono.
 */
object DaySummary {
    private const val MAX = 3

    fun sentences(facts: DayFacts): List<String> {
        val today = facts.now.toLocalDate()
        return if (facts.day.isBefore(today)) past(facts) else upcoming(facts, today)
    }

    private fun upcoming(f: DayFacts, today: LocalDate): List<String> {
        val out = mutableListOf<String>()
        school(f, today)?.let { out += it }
        val tests = f.events.filter { it.isActiveTest }
        val times = matchTests(tests, f.entries).matched.flatMap { (id, list) -> list.map { it.id to f.entries.first { e -> e.id == id }.start } }.toMap()
        when (tests.size) {
            0 -> Unit
            1 -> {
                val t = tests[0]
                val topic = TestTopic.written(t.notes)?.takeIf { TestTopic.isSearchable(it) && it.length <= 60 }
                out += "C'è ${noun(t)}${at(times[t.id])}${if (topic != null) ": $topic" else ""}."
            }
            else -> out += "Ci sono ${tests.size} verifiche: ${joined(tests.map { SubjectNames.inSentence(it.title) + at(times[it.id]) })}."
        }
        val homework = f.events.filter { it.kind == AgendaKind.homework }
        if (homework.isNotEmpty()) {
            val left = homework.filter { !f.isDone(it) }
            out += if (left.isEmpty()) (if (homework.size == 1) "Il compito è già fatto." else "I compiti sono già tutti fatti.")
            else "${if (left.size == 1) "Resta il compito" else "Restano ${left.size} compiti"} di ${joined(left.map { SubjectNames.inSentence(it.title) }.distinct())}."
        }
        val reminders = f.events.mapNotNull { it.notice }
        if (reminders.isNotEmpty() && out.size < MAX) out += "Dalla Bacheca: ${joined(reminders.map { listOfNotNull(it.date.title.replaceFirstChar(Char::lowercase), it.date.amount).joinToString(" ") })}."
        val event = f.events.firstOrNull { it.kind == AgendaKind.event && it.notice == null && it.smart?.change == null && it.notes.isNotEmpty() }
        if (event != null && out.size < MAX) {
            val text = com.bcw.classeviva.data.smart.sentences(event.notes).firstOrNull().orEmpty()
            if (text.length in 4..70) out += "In agenda c'è anche: $text."
        }
        if (out.size < MAX) next(f, today, tests)?.let { out += it }
        return out.take(MAX)
    }

    private fun school(f: DayFacts, today: LocalDate): String? {
        val name = dayName(f.day, today)
        if (f.isHoliday) return "$name è vacanza."
        val lessons = f.entries.filter { !it.isBreak }
        if (lessons.isEmpty()) return null
        val start = lessons.minOf { it.start }
        val end = lessons.maxOf { it.end }
        val count = if (lessons.size == 1) "1 lezione" else "${lessons.size} lezioni"
        if (f.day == today) {
            val minute = Dates.minuteOfDay(f.now)
            if (minute >= end) return "Per oggi le lezioni sono finite."
            if (minute >= start) return "Oggi hai lezione fino ${at(end).trim()}."
        }
        return "$name hai $count, ${from(start)} ${at(end).trim()}."
    }

    private fun next(f: DayFacts, today: LocalDate, tests: List<AgendaEvent>): String? {
        val next = f.nextTests.filter { it.isActiveTest && it.day.isAfter(f.day) }
        if (next.isEmpty()) return null
        if (tests.isEmpty()) {
            val first = next[0]
            val same = next.filter { it.day == first.day }
            val whenText = inSentence(first.day, today)
            return if (same.size == 1) "La prossima verifica è $whenText: ${SubjectNames.inSentence(first.title)}."
            else "Le prossime verifiche sono $whenText: ${joined(same.map { SubjectNames.inSentence(it.title) })}."
        }
        val soon = next.filter { !it.day.isAfter(f.day.plusDays(7)) }
        if (soon.isEmpty()) return null
        return if (soon.size == 1) "Poi c'è ${SubjectNames.inSentence(soon[0].title)}, ${inSentence(soon[0].day, today)}."
        else "Nei sette giorni dopo ci sono altre ${soon.size} verifiche."
    }

    private fun past(f: DayFacts): List<String> {
        val today = f.now.toLocalDate()
        val out = mutableListOf<String>()
        val name = dayName(f.day, today)
        val full = f.absences.firstOrNull { it.kind == AbsenceKind.absence }
        if (full != null) out += "$name risulta un'assenza${if (!full.isJustified && !full.isAwaitingApproval) " da giustificare" else ""}."
        else {
            if (f.registeredHours > 0) out += "$name hai avuto ${if (f.registeredHours == 1) "1 ora" else "${f.registeredHours} ore"} di lezione."
            f.absences.firstOrNull()?.let {
                val what = if (it.kind == AbsenceKind.earlyExit) "un'uscita anticipata" else "un ritardo"
                out += "Risulta $what${if (!it.isJustified && !it.isAwaitingApproval) " da giustificare" else ""}."
            }
        }
        val grades = f.grades.filter { !it.canceled }
        if (grades.isNotEmpty()) out += when (grades.size) {
            1 -> "È arrivato un voto: ${grades[0].displayValue} di ${SubjectNames.inSentence(grades[0].subjectName)}."
            else -> "Sono arrivati ${grades.size} voti: ${joined(grades.take(4).map { "${it.displayValue} di ${SubjectNames.inSentence(it.subjectName)}" })}."
        }
        val tests = f.events.filter { it.isActiveTest }
        if (tests.isNotEmpty()) out += if (tests.size == 1) "C'era ${noun(tests[0])}." else "C'erano ${tests.size} verifiche: ${joined(tests.map { SubjectNames.inSentence(it.title) })}."
        val left = f.events.filter { it.kind == AgendaKind.homework && !f.isDone(it) }
        if (left.isNotEmpty() && out.size < MAX && f.day.isAfter(today.minusDays(8))) {
            out += "${if (left.size == 1) "Il compito" else "I compiti"} di ${joined(left.map { SubjectNames.inSentence(it.title) }.distinct())} non ${if (left.size == 1) "è segnato come fatto" else "sono segnati come fatti"}."
        }
        return out.take(MAX)
    }

    // MARK: Pezzi di frase

    private val oral = Regex("\\b(?:interrog|oral)", RegexOption.IGNORE_CASE)

    private fun noun(t: AgendaEvent): String {
        val isOral = oral.containsMatchIn(t.notes) && !Regex("\\b(?:verific|scritt)", RegexOption.IGNORE_CASE).containsMatchIn(t.notes)
        val subject = if (t.subjectName != null) " di ${SubjectNames.inSentence(t.subjectName)}" else ""
        return (if (isOral) "l'interrogazione" else "la verifica") + subject
    }

    /** " alle 10:00", " all'1:00" non capita mai a scuola; mezzogiorno si dice in cifre come il resto. */
    private fun at(minute: Int?): String = if (minute == null) "" else " alle ${TimeOfDay.string(minute).removePrefix("0")}"
    private fun from(minute: Int): String = "dalle ${TimeOfDay.string(minute).removePrefix("0")}"

    private fun dayName(day: LocalDate, today: LocalDate): String = when (Dates.daysBetween(today, day)) {
        0L -> "Oggi"
        1L -> "Domani"
        -1L -> "Ieri"
        in 2L..6L -> Fmt.weekdayLong(day)
        else -> Fmt.weekdayLongDay(day)
    }

    /** Il giorno dentro a una frase: "domani", "giovedì", "giovedì 14 gennaio". */
    internal fun inSentence(day: LocalDate, today: LocalDate): String = when (Dates.daysBetween(today, day)) {
        0L -> "oggi"
        1L -> "domani"
        in 2L..6L -> Fmt.weekdayLong(day).lowercase()
        else -> Fmt.longDay(day).lowercase()
    }

    internal fun joined(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + (if (items.last().firstOrNull()?.lowercaseChar() == 'e') " ed " else " e ") + items.last()
    }
}
