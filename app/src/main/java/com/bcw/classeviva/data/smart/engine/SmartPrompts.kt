package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.EventPhrase
import com.bcw.classeviva.data.smart.NoticeAction
import com.bcw.classeviva.data.smart.stopWords
import com.bcw.classeviva.data.smart.topicWords
import com.bcw.classeviva.data.smart.words
import com.bcw.classeviva.util.Fmt

/**
 * Le domande per i modelli che scrivono (i testi sono in `SmartTask`) e come si leggono le risposte. Le risposte sono
 * lettere, numeri o parole singole: ciò che non è nel formato chiesto si butta via, così un modello non può inventare
 * voti o date che poi BCW mostra. Le due che diventano testo si controllano: come si dice un evento (`EventPhrase.checked`, solo parole che ci
 * sono già) e i nomi delle materie, che valgono solo dopo che l'utente li ha visti.
 */
object SmartPrompts {
    private val tuning get() = SmartDebug.tuning

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim().take(tuning[SmartValue.textLength])
    private fun numbered(items: List<String>) = items.withIndex().joinToString("\n") { (i, t) -> "${i + 1}. ${clean(t)}" }
    /** La domanda con i dati al loro posto. Si riempie in un passaggio solo: una graffa in un avviso resta una graffa. */
    private fun ask(task: SmartTask, vararg data: Pair<String, String>): String {
        val values = data.toMap()
        return SmartTask.SLOT.replace(tuning.prompt(task)) { values[it.value.trim('{', '}')] ?: it.value }
    }

    /** Un avviso dell'agenda come lo legge il modello: di serie solo il testo, che basta (il resto si accende dal menu di debug). */
    fun event(e: AgendaEvent, isRemote: Boolean): String {
        fun shows(detail: SmartDetail) = tuning.shows(detail) && !(detail.local && isRemote)
        val about = listOfNotNull(
            e.subjectName?.takeIf { shows(SmartDetail.eventSubject) }, e.authorName.takeIf { shows(SmartDetail.eventTeacher) && it.isNotBlank() },
            "${Fmt.weekdayLongDay(e.day)}, ${e.timeDescription}".takeIf { shows(SmartDetail.eventTime) },
        )
        return if (about.isEmpty()) e.notes else about.joinToString(" · ", postfix = ": ") + e.notes
    }

    fun classify(notes: List<String>): String = ask(SmartTask.events, "avvisi" to numbered(notes))

    internal val eventLetters = mapOf("V" to AgendaKind.test, "C" to AgendaKind.homework, "E" to AgendaKind.event)
    private val answerLine = Regex("^\\W*(\\d{1,2})\\W+([VCE])\\b", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Le lettere, per posizione (da 0). Un numero ripetuto con due lettere diverse non vale. */
    fun readClasses(answer: String, count: Int): Map<Int, AgendaKind> {
        val found = HashMap<Int, MutableSet<AgendaKind>>()
        for (m in answerLine.findAll(answer)) {
            val i = m.groupValues[1].toInt() - 1
            if (i !in 0 until count) continue
            found.getOrPut(i) { HashSet() } += eventLetters.getValue(m.groupValues[2].uppercase())
        }
        return found.filterValues { it.size == 1 }.mapValues { it.value.first() }
    }

    fun noticeDates(title: String, sentences: List<String>): String = ask(
        SmartTask.notices, "titolo" to if (tuning.shows(SmartDetail.noticeTitle)) clean(title).replace('"', '\'') else "…", "frasi" to numbered(sentences),
    )

    internal val noticeLetters = mapOf("P" to NoticeAction.pay, "C" to NoticeAction.handIn, "I" to NoticeAction.join, "E" to NoticeAction.event)
    private val noticeLine = Regex("^\\W*(\\d{1,2})\\W+([PCIEN])\\b", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Che cosa chiede ogni frase, per posizione; "N" e le risposte doppie restano fuori. */
    fun readNoticeDates(answer: String, count: Int): Map<Int, NoticeAction> =
        noticeLine.findAll(answer).map { it.groupValues[1].toInt() - 1 to it.groupValues[2].uppercase() }.filter { it.first in 0 until count }
            .groupBy({ it.first }, { it.second }).mapNotNull { (i, letters) ->
                letters.distinct().singleOrNull()?.let(noticeLetters::get)?.let { i to it }
            }.toMap()

    fun related(query: String): String = ask(SmartTask.search, "ricerca" to clean(query).replace('"', '\''))

    /** Le parole da cercare insieme a quelle dell'utente. */
    fun readRelated(answer: String, query: String): List<String> {
        val asked = topicWords(query).toSet()
        return answer.lineSequence().filter { it.isNotBlank() }.take(12).flatMap { it.split(',', ';') }
            .map { words(it).joinToString(" ") }
            // Una spiegazione ("Ecco le parole che…") non è una parola da cercare.
            .filter { t -> t.length in 4..40 && t.count { it == ' ' } <= 2 && t !in asked && t.split(' ').any { it !in stopWords } }
            .distinct().take(10).toList()
    }

    /** Una risposta per riga: "1 testo", anche con il numero ripetuto ("1. 1. testo"). */
    private val textLine = Regex("^\\W*(\\d{1,2})\\s*[.):–-]*\\s+(?:\\1\\s*[.):–-]*\\s+)?(.+)$", RegexOption.MULTILINE)
    private fun readLines(answer: String, count: Int): Map<Int, String> =
        textLine.findAll(answer).map { it.groupValues[1].toInt() - 1 to it.groupValues[2].trim() }.filter { it.first in 0 until count }.groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }.mapValues { it.value[0] }

    fun phrases(notes: List<String>): String = ask(SmartTask.phrases, "avvisi" to numbered(notes))

    /** Le frasi, per posizione, solo se non dicono niente in più dell'avviso; "" se il modello non sa che dire. */
    fun readPhrases(answer: String, notes: List<String>): Map<Int, String> =
        readLines(answer, notes.size).mapValues { (i, text) -> EventPhrase.checked(text, notes[i])?.text.orEmpty() }

    fun subjectNames(names: List<String>): String = ask(SmartTask.subjects, "materie" to numbered(names))

    /** I nomi, per posizione: più corti di quelli del registro, di poche parole e senza doppioni. */
    fun readSubjectNames(answer: String, names: List<String>): Map<Int, String> {
        // A volte il modello ripete il nome lungo: "Lingua inglese - Inglese".
        val found = readLines(answer, names.size).mapValues { (_, t) -> t.split(" - ", " – ", "->", "→", " diventa ", ": ").last().trim(' ', '"', '«', '»', '.', '*').replaceFirstChar(Char::uppercaseChar) }
            .filter { (i, t) -> t.length in 2..24 && t.length < names[i].length && words(t).size in 1..3 && t.all { it.isLetter() || it == ' ' || it == '\'' || it == '’' || it == '.' } }
        val times = found.values.groupingBy { it.lowercase() }.eachCount()
        return found.filterValues { times[it.lowercase()] == 1 }
    }

    /** Una materia con la sua lettera e il numero (non il nome) del docente che la insegna. `isShared`: si fa nelle ore di tutti. */
    class TaughtSubject(val letter: Char, val name: String, val teacher: Int?, val isShared: Boolean)

    /**
     * Un giorno della settimana per volta: vedi `TimetableEvidence`. Le settimane vanno già contate: i modelli del telefono
     * contando le lettere di una riga sbagliano.
     */
    fun timetable(weekday: String, subjects: List<TaughtSubject>, hours: List<Pair<Int, List<String>>>): String = ask(
        SmartTask.timetable,
        "giorno" to weekday,
        "materie" to subjects.joinToString("\n") { s ->
            "${s.letter} = ${clean(s.name)}" + s.teacher?.takeIf { tuning.shows(SmartDetail.timetableTeacher) }?.let { " (docente $it)" }.orEmpty() +
                if (s.isShared && tuning.shows(SmartDetail.timetableShared)) ": attività, non è la materia dell'ora" else ""
        },
        "ore" to hours.joinToString("\n") { (hour, weeks) ->
            "ora $hour: " + weeks.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.joinToString { (l, n) -> "${if (l == "-") "nessuna lezione" else l} $n su ${weeks.size}" } +
                "; ultime 3 settimane: ${weeks.takeLast(3).joinToString(" ")}"
        },
    )

    private val hourLine = Regex("^\\W*(?:ora )?(\\d{1,2})[^\\w-]*([A-Z](?:[ ,+/&]*[A-Z])?|-)\\s*$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Le lettere per ora; vuoto = nessuna lezione. Un'ora con due risposte non vale. */
    fun readTimetable(answer: String): Map<Int, List<Char>> =
        hourLine.findAll(answer.replace('–', '-')).map { m -> m.groupValues[1].toInt() to m.groupValues[2].uppercase().filter { it in 'A'..'Z' }.toList().distinct() }
            .groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }.mapValues { it.value[0] }

    fun similar(topic: String, subject: String, past: List<String>): String = ask(
        SmartTask.similar, "materia" to if (tuning.shows(SmartDetail.similarSubject)) subject else "una materia", "argomento" to clean(topic), "prove" to numbered(past),
    )

    fun readNumbers(answer: String, count: Int): Set<Int> {
        // Una risposta che non comincia con un numero è una spiegazione: meglio non fidarsi.
        val line = answer.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return emptySet()
        if (!Regex("^\\W*\\d").containsMatchIn(line)) return emptySet()
        val numbers = Regex("\\d+").findAll(line).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..count }.map { it - 1 }.toSet()
        // "Tutte" non aiuta.
        return if (numbers.size == count && count > 2) emptySet() else numbers
    }
}
