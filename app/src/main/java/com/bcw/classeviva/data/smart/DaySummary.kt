package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Grade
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
    /** L'orario di quel giorno, solo per dire a che ora è una prova; vuoto se non c'è o se è bloccato. */
    val entries: List<TimetableEntry> = emptyList(),
    /** Gli eventi dell'agenda di quel giorno. */
    val events: List<AgendaEvent> = emptyList(),
    val isDone: (AgendaEvent) -> Boolean = { false },
    /** Le prove dei giorni dopo, in ordine. */
    val nextTests: List<AgendaEvent> = emptyList(),
    val grades: List<Grade> = emptyList(),
    /** Come un modello racconta gli eventi che le regole non conoscono (id → frase già controllata). */
    val phrases: Map<Long, EventPhrase> = emptyMap(),
)

/**
 * Il riassunto della giornata: due o tre frasi su verifiche, compiti, eventi e voti, e nient'altro (niente assenze,
 * ritardi, numero di lezioni). Le compongono le regole; un modello può solo dire con parole sue un evento che le
 * regole non conoscono, e solo con le parole che ci sono nell'evento (`EventPhrase.checked`).
 */
object DaySummary {
    private const val MAX = 3

    fun sentences(facts: DayFacts): List<String> {
        val today = facts.now.toLocalDate()
        val out = mutableListOf<String>()
        fun add(sentence: String?) {
            if (sentence != null && out.size < MAX) out += sentence
        }
        val isPast = facts.day.isBefore(today)
        // Le verifiche di oggi, finita la scuola, sono già passate.
        val isOver = isPast || (facts.day == today && facts.entries.any { !it.isBreak } && Dates.minuteOfDay(facts.now) >= facts.entries.filter { !it.isBreak }.maxOf { it.end })
        // Il giorno si dice una volta sola, nella prima frase.
        fun day(): String? = dayName(facts.day, today).takeIf { out.isEmpty() }
        val tests = facts.events.filter { it.isActiveTest }
        if (!facts.day.isAfter(today)) add(grades(facts, day()))
        add(tests(facts, tests, day(), isOver))
        add(events(facts, day(), isOver))
        add(homework(facts, day(), today))
        if (!isPast) add(next(facts, today, tests))
        return out
    }

    /** "Domani c'è la verifica" oppure, dopo la prima frase, "C'è anche la verifica". */
    private fun opening(day: String?, verb: String, also: Boolean = false): String =
        if (day != null) "$day $verb" else verb.replaceFirstChar(Char::uppercaseChar) + if (also) " anche" else ""

    private fun tests(f: DayFacts, tests: List<AgendaEvent>, day: String?, isOver: Boolean): String? {
        if (tests.isEmpty()) return null
        val times = if (isOver) emptyMap() else matchTests(tests, f.entries).matched.flatMap { (id, list) -> list.map { it.id to f.entries.first { e -> e.id == id }.start } }.toMap()
        if (tests.size > 1) {
            return "${opening(day, if (isOver) "c'erano" else "ci sono")} ${tests.size} verifiche: ${joined(tests.map { SubjectNames.inSentence(it.title) + at(times[it.id]) })}."
        }
        val t = tests[0]
        val topic = TestTopic.written(t.notes)?.takeIf { TestTopic.isSearchable(it) && it.length <= 60 }
        return "${opening(day, if (isOver) "c'era" else "c'è")} ${noun(t)}${at(times[t.id])}${if (topic != null) ": $topic" else ""}."
    }

    private fun events(f: DayFacts, day: String?, isOver: Boolean): String? {
        val told = f.events.filter { it.kind == AgendaKind.event && it.notice == null && it.smart?.change == null }.mapNotNull { e ->
            (EventPhrase.of(e.notes) ?: f.phrases[e.id])?.of(e.subjectName)?.let { p -> p to (if (e.isFullDay || isOver) null else Dates.minuteOfDay(e.begin).takeIf { it > 0 }) }
        }.distinctBy { it.first.text }.take(2)
        if (told.isEmpty()) return null
        val isPlural = told.size > 1 || told[0].first.isPlural
        val verb = if (isOver) (if (isPlural) "c'erano" else "c'era") else if (isPlural) "ci sono" else "c'è"
        return "${opening(day, verb, also = true)} ${joined(told.map { (p, minute) -> p.text + (if (told.size == 1) at(minute) else "") })}."
    }

    private fun homework(f: DayFacts, day: String?, today: LocalDate): String? {
        val homework = f.events.filter { it.kind == AgendaKind.homework }
        val left = homework.filter { !f.isDone(it) }
        if (homework.isEmpty()) return null
        // I compiti dimenticati settimane fa non servono più a nessuno.
        if (f.day.isBefore(today)) return if (left.isEmpty() || !f.day.isAfter(today.minusDays(8))) null else
            "${if (left.size == 1) "Il compito" else "I compiti"} di ${names(left)} non ${if (left.size == 1) "è segnato come fatto" else "sono segnati come fatti"}."
        if (left.isEmpty()) return if (homework.size == 1) "Il compito${forDay(day)} è già fatto." else "I compiti${forDay(day)} sono già tutti fatti."
        val what = if (left.size == 1) "resta il compito" else "restano ${left.size} compiti"
        return "${if (day != null) "Per ${lower(day)} $what" else what.replaceFirstChar(Char::uppercaseChar)} di ${names(left)}."
    }

    private fun names(list: List<AgendaEvent>) = joined(list.map { SubjectNames.inSentence(it.title) }.distinct())
    private fun forDay(day: String?) = if (day == null) "" else " per ${lower(day)}"
    private fun lower(day: String) = day.replaceFirstChar(Char::lowercaseChar)

    private fun grades(f: DayFacts, day: String?): String? {
        val grades = f.grades.filter { !it.canceled }
        return when (grades.size) {
            0 -> null
            1 -> "${opening(day, "è arrivato")} un voto: ${grades[0].displayValue} di ${SubjectNames.inSentence(grades[0].subjectName)}."
            else -> "${opening(day, "sono arrivati")} ${grades.size} voti: ${joined(grades.take(4).map { "${it.displayValue} di ${SubjectNames.inSentence(it.subjectName)}" })}."
        }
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
        return if (soon.size == 1) "${inSentence(soon[0].day, today).replaceFirstChar(Char::uppercaseChar)} c'è ${noun(soon[0])}."
        else "Nei sette giorni dopo ci sono altre ${soon.size} verifiche."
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
