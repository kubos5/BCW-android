package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.EventPhrase
import com.bcw.classeviva.data.smart.NoticeAction
import com.bcw.classeviva.data.smart.stopWords
import com.bcw.classeviva.data.smart.topicWords
import com.bcw.classeviva.data.smart.words

/**
 * Le domande per i modelli che scrivono e come si leggono le risposte. Le risposte sono lettere, numeri o parole
 * singole: ciò che non è nel formato chiesto si butta via, così un modello non può inventare voti o date che poi BCW
 * mostra. Le due che diventano testo si controllano: come si dice un evento (`EventPhrase.checked`, solo parole che ci
 * sono già) e i nomi delle materie, che valgono solo dopo che l'utente li ha visti.
 */
object SmartPrompts {
    /** Quanti avvisi stanno in una domanda. */
    const val BATCH = 12
    private const val MAX_TEXT = 300

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT)
    private fun numbered(items: List<String>) = items.withIndex().joinToString("\n") { (i, t) -> "${i + 1}. ${clean(t)}" }

    fun classify(notes: List<String>): String =
        "Leggi gli avvisi di un registro scolastico italiano. Per ognuno scegli che cosa succede quel giorno e scrivi una lettera:\n" +
            "V = quel giorno gli studenti vengono valutati: verifica, compito in classe, interrogazione (anche \"volontari\" o \"sentirò chi manca\"), prova scritta o orale, recupero, simulazione;\n" +
            "C = per quel giorno c'è un lavoro da fare a casa: esercizi, pagine da leggere o studiare, video da guardare, file o schede da completare, relazioni da finire, anche se serve a preparare una verifica;\n" +
            "E = tutto il resto: uscite, incontri, riunioni, verifiche già fatte che vengono corrette o riconsegnate, prove rinviate, moduli da riportare, cose da portare.\n" +
            "Rispondi solo con una riga per avviso, numero e lettera, per esempio \"1 V\". Non spiegare.\n\n" + numbered(notes)

    private val answerLine = Regex("^\\W*(\\d{1,2})\\W+([VCE])\\b", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Le lettere, per posizione (da 0). Un numero ripetuto con due lettere diverse non vale. */
    fun readClasses(answer: String, count: Int): Map<Int, AgendaKind> {
        val found = HashMap<Int, MutableSet<AgendaKind>>()
        for (m in answerLine.findAll(answer)) {
            val i = m.groupValues[1].toInt() - 1
            if (i !in 0 until count) continue
            found.getOrPut(i) { HashSet() } += when (m.groupValues[2].uppercase()) { "V" -> AgendaKind.test; "C" -> AgendaKind.homework; else -> AgendaKind.event }
        }
        return found.filterValues { it.size == 1 }.mapValues { it.value.first() }
    }

    fun noticeDates(title: String, sentences: List<String>): String =
        "Queste frasi vengono dalla circolare di una scuola italiana intitolata \"${clean(title).replace('"', '\'')}\". Ognuna contiene una data. Scrivi per ognuna che cosa bisogna fare o che cosa succede quel giorno, con una lettera:\n" +
            "P = scadenza per pagare;\n" +
            "C = scadenza per consegnare o firmare qualcosa;\n" +
            "I = scadenza per iscriversi, aderire o rispondere;\n" +
            "E = quel giorno c'è un evento: uno spettacolo, un'uscita, un ritrovo, una riunione, un cambio d'orario;\n" +
            "N = la data è solo un riferimento a un altro documento o a qualcosa di già successo (una delibera, una circolare precedente).\n" +
            "Rispondi solo con una riga per frase, numero e lettera, per esempio \"1 E\". Non spiegare.\n\n" + numbered(sentences)

    private val noticeLine = Regex("^\\W*(\\d{1,2})\\W+([PCIEN])\\b", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Che cosa chiede ogni frase, per posizione; "N" e le risposte doppie restano fuori. */
    fun readNoticeDates(answer: String, count: Int): Map<Int, NoticeAction> =
        noticeLine.findAll(answer).map { it.groupValues[1].toInt() - 1 to it.groupValues[2].uppercase() }.filter { it.first in 0 until count }
            .groupBy({ it.first }, { it.second }).mapNotNull { (i, letters) ->
                when (letters.distinct().singleOrNull()) { "P" -> NoticeAction.pay; "C" -> NoticeAction.handIn; "I" -> NoticeAction.join; "E" -> NoticeAction.event; else -> null }?.let { i to it }
            }.toMap()

    fun related(query: String): String =
        "Uno studente cerca \"${clean(query).replace('"', '\'')}\" nel suo registro scolastico, dove i professori scrivono gli argomenti delle lezioni, le verifiche e i compiti.\n" +
            "Scrivi 10 parole o nomi propri che un professore scriverebbe parlando proprio di questo: argomenti vicini, persone, luoghi, termini tecnici, sinonimi. Niente parole generiche come \"lezione\" o \"analisi\".\n" +
            "Rispondi solo con le parole, in italiano, separate da virgole."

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

    fun phrases(notes: List<String>): String =
        "Questi sono avvisi del registro di una scuola italiana. Riscrivi ognuno come una cosa che succede, con l'articolo davanti, con le maiuscole solo per nomi propri e sigle, al massimo 8 parole.\n" +
            "Usa solo le parole dell'avviso, senza aggiungere niente. Scrivi 0 se non si capisce che cosa succede.\n" +
            "Esempi: \"INCONTRO ESPERTO DROGHE\" diventa \"un incontro con un esperto sulle droghe\"; \"Foto annuario palestra\" diventa \"le foto per l'annuario in palestra\".\n" +
            "Rispondi con una riga per avviso, numero e testo. Non spiegare.\n\n" + numbered(notes)

    /** Le frasi, per posizione, solo se non dicono niente in più dell'avviso; "" se il modello non sa che dire. */
    fun readPhrases(answer: String, notes: List<String>): Map<Int, String> =
        readLines(answer, notes.size).mapValues { (i, text) -> EventPhrase.checked(text, notes[i])?.text.orEmpty() }

    fun subjectNames(names: List<String>): String =
        "Queste sono le materie di una scuola superiore italiana, con i nomi lunghi del registro. Scrivi per ognuna il nome breve che userebbe uno studente: una o due parole, o la sigla se tutti la chiamano così.\n" +
            "Esempi: \"Lingua e letteratura italiana\" diventa \"Italiano\", \"Disegno e storia dell'arte\" diventa \"Arte\", \"Lingua e cultura straniera (Francese)\" diventa \"Francese\".\n" +
            "Rispondi con una riga per materia: il numero e solo il nome breve, senza ripetere quello lungo. Per esempio \"1 Italiano\".\n\n" + numbered(names)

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
    fun timetable(weekday: String, subjects: List<TaughtSubject>, hours: List<Pair<Int, List<String>>>): String =
        "Queste sono le materie che una classe italiana ha avuto di $weekday. Ogni lettera è una materia:\n" +
            subjects.joinToString("\n") { s -> "${s.letter} = ${clean(s.name)}" + s.teacher?.let { " (docente $it)" }.orEmpty() + if (s.isShared) ": attività, non è la materia dell'ora" else "" } +
            "\n\nQuante volte c'è stata ogni materia, ora per ora:\n" + hours.joinToString("\n") { (hour, weeks) ->
                "ora $hour: " + weeks.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.joinToString { (l, n) -> "${if (l == "-") "nessuna lezione" else l} $n su ${weeks.size}" } +
                    "; ultime 3 settimane: ${weeks.takeLast(3).joinToString(" ")}"
            } +
            "\n\nScrivi l'orario di $weekday che vale adesso: per ogni ora la materia più frequente, o quella nuova se nelle ultime 3 settimane c'è sempre lei. Una materia che c'è una volta sola è una supplenza e non conta. " +
            "Se la più frequente è un'attività che si fa nelle ore di altre materie (educazione civica, orientamento, sostegno, assemblee, progetti), scrivi la seconda più frequente.\n" +
            "Rispondi con una riga per ora: numero, spazio e lettera (\"A+B\" se sono due insieme, \"-\" se di solito non c'è lezione), per esempio \"1 A\". Non spiegare."

    private val hourLine = Regex("^\\W*(?:ora )?(\\d{1,2})[^\\w-]*([A-Z](?:[ ,+/&]*[A-Z])?|-)\\s*$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Le lettere per ora; vuoto = nessuna lezione. Un'ora con due risposte non vale. */
    fun readTimetable(answer: String): Map<Int, List<Char>> =
        hourLine.findAll(answer.replace('–', '-')).map { m -> m.groupValues[1].toInt() to m.groupValues[2].uppercase().filter { it in 'A'..'Z' }.toList().distinct() }
            .groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }.mapValues { it.value[0] }

    fun similar(topic: String, subject: String, past: List<String>): String =
        "La prossima verifica di $subject è su: ${clean(topic)}.\nQuesti sono gli argomenti delle prove già fatte:\n" + numbered(past) +
            "\nSe uno studente è andato male in una di queste prove, quali argomenti deve ripassare per la prossima, perché ne sono la base o ne fanno parte? " +
            "Scegli al massimo i tre più vicini. Rispondi solo con i numeri separati da virgole, oppure 0 se nessuno."

    fun readNumbers(answer: String, count: Int): Set<Int> {
        // Una risposta che non comincia con un numero è una spiegazione: meglio non fidarsi.
        val line = answer.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return emptySet()
        if (!Regex("^\\W*\\d").containsMatchIn(line)) return emptySet()
        val numbers = Regex("\\d+").findAll(line).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..count }.map { it - 1 }.toSet()
        // "Tutte" non aiuta.
        return if (numbers.size == count && count > 2) emptySet() else numbers
    }
}
