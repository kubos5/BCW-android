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
        "Leggi gli avvisi di un registro scolastico italiano e scrivi per ognuno una lettera:\n" +
            "V solo se il testo dice chiaramente che quel giorno c'è una verifica, un'interrogazione, un tema o un'altra prova valutata;\n" +
            "C se è un compito o qualcosa da studiare a casa (pagine, esercizi, argomenti), anche in preparazione a una verifica;\n" +
            "E per tutto il resto (uscite, riunioni, correzioni di verifiche, prove rinviate, moduli, cose da portare).\n" +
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
        "Queste frasi vengono dalla circolare di una scuola italiana intitolata \"${clean(title).replace('"', '\'')}\". Ognuna contiene una data. Scrivi per ognuna una lettera:\n" +
            "P se entro quel giorno bisogna pagare;\n" +
            "C se entro quel giorno bisogna consegnare o firmare qualcosa;\n" +
            "I se entro quel giorno bisogna iscriversi, aderire o rispondere;\n" +
            "E se quel giorno succede qualcosa che riguarda studenti o famiglie;\n" +
            "N in tutti gli altri casi, anche se la data è solo un riferimento.\n" +
            "Rispondi solo con una riga per frase, numero e lettera, per esempio \"1 E\". Non spiegare.\n\n" + numbered(sentences)

    private val noticeLine = Regex("^\\W*(\\d{1,2})\\W+([PCIEN])\\b", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Che cosa chiede ogni frase, per posizione; "N" e le risposte doppie restano fuori. */
    fun readNoticeDates(answer: String, count: Int): Map<Int, NoticeAction> =
        noticeLine.findAll(answer).map { it.groupValues[1].toInt() - 1 to it.groupValues[2].uppercase() }.filter { it.first in 0 until count }
            .groupBy({ it.first }, { it.second }).mapNotNull { (i, letters) ->
                when (letters.distinct().singleOrNull()) { "P" -> NoticeAction.pay; "C" -> NoticeAction.handIn; "I" -> NoticeAction.join; "E" -> NoticeAction.event; else -> null }?.let { i to it }
            }.toMap()

    fun related(query: String): String =
        "Uno studente cerca \"${clean(query).replace('"', '\'')}\" nel suo registro scolastico (argomenti delle lezioni, verifiche, compiti, circolari).\n" +
            "Scrivi fino a 10 parole che potrebbero comparire nei testi giusti al posto di quelle cercate: argomenti della stessa materia, persone, sinonimi.\n" +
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

    /** Una risposta per riga: "1 testo". */
    private val textLine = Regex("^\\W*(\\d{1,2})\\s*[.):–-]*\\s+(.+)$", RegexOption.MULTILINE)
    private fun readLines(answer: String, count: Int): Map<Int, String> =
        textLine.findAll(answer).map { it.groupValues[1].toInt() - 1 to it.groupValues[2].trim() }.filter { it.first in 0 until count }.groupBy({ it.first }, { it.second })
            .filterValues { it.size == 1 }.mapValues { it.value[0] }

    fun phrases(notes: List<String>): String =
        "Questi sono avvisi del registro di una scuola italiana. Per ognuno completa la frase \"Domani c'è …\": scrivi solo la parte che manca, con l'articolo, in minuscolo, al massimo 8 parole.\n" +
            "Usa solo ciò che c'è scritto nell'avviso, senza aggiungere niente. Scrivi 0 se non si capisce che cosa succede.\n" +
            "Per esempio \"INCONTRO ESPERTO BULLISMO\" diventa \"un incontro con un esperto sul bullismo\".\n" +
            "Rispondi con una riga per avviso, numero e testo. Non spiegare.\n\n" + numbered(notes)

    /** Le frasi, per posizione, solo se non dicono niente in più dell'avviso; "" se il modello non sa che dire. */
    fun readPhrases(answer: String, notes: List<String>): Map<Int, String> =
        readLines(answer, notes.size).mapValues { (i, text) -> EventPhrase.checked(text, notes[i])?.text.orEmpty() }

    fun subjectNames(names: List<String>): String =
        "Queste sono le materie di una scuola superiore italiana, con i nomi lunghi del registro. Scrivi per ognuna il nome breve che userebbe uno studente: una o due parole, o la sigla se tutti la chiamano così.\n" +
            "Per esempio \"Lingua e letteratura italiana\" diventa \"Italiano\" e \"Disegno e storia dell'arte\" diventa \"Arte\".\n" +
            "Rispondi con una riga per materia, numero e nome. Non spiegare.\n\n" + numbered(names)

    /** I nomi, per posizione: più corti di quelli del registro, di poche parole e senza doppioni. */
    fun readSubjectNames(answer: String, names: List<String>): Map<Int, String> {
        val found = readLines(answer, names.size).mapValues { (_, t) -> t.trim(' ', '"', '«', '»', '.', '*').replaceFirstChar(Char::uppercaseChar) }
            .filter { (i, t) -> t.length in 2..24 && t.length < names[i].length && words(t).size in 1..3 && t.all { it.isLetter() || it == ' ' || it == '\'' || it == '’' || it == '.' } }
        val times = found.values.groupingBy { it.lowercase() }.eachCount()
        return found.filterValues { times[it.lowercase()] == 1 }
    }

    /** Una materia con la sua lettera e il numero (non il nome) del docente che la insegna. */
    class TaughtSubject(val letter: Char, val name: String, val teacher: Int?)

    /** Un giorno della settimana per volta: vedi `TimetableEvidence`. */
    fun timetable(weekday: String, subjects: List<TaughtSubject>, hours: List<Pair<Int, String>>): String =
        "Queste sono le lezioni che una classe italiana ha avuto di $weekday nelle ultime settimane, ora per ora, dalla più vecchia alla più recente. Ogni lettera è una materia, \"-\" vuol dire nessuna lezione:\n" +
            subjects.joinToString("\n") { s -> "${s.letter} = ${clean(s.name)}" + s.teacher?.let { " (docente $it)" }.orEmpty() } + "\n\n" + hours.joinToString("\n") { "ora ${it.first}: ${it.second}" } +
            "\n\nScrivi l'orario di $weekday che vale adesso: per ogni ora la materia che il docente di quell'ora insegna di solito. " +
            "Prima capisci di chi è l'ora: il docente che c'è quasi ogni settimana. Se qualche volta c'è un altro docente è una supplenza o uno scambio: non conta. " +
            "Attività che si fanno nelle ore di qualsiasi docente, come educazione civica, orientamento, sostegno, assemblee o progetti, non sono la materia dell'ora: scegli quella del docente. " +
            "Se da qualche settimana docente e materia sono cambiati vale la materia nuova. " +
            "Scrivi due lettere solo se le due materie ci sono insieme quasi sempre, \"-\" se di solito a quell'ora non c'è lezione.\n" +
            "Rispondi solo con una riga per ora, numero e lettera, per esempio \"1 A\". Non spiegare."

    private val hourLine = Regex("^\\W*(?:ora )?(\\d{1,2})\\W+([A-Z](?:[ ,+/&]*[A-Z])?|-)\\s*$", setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE))

    /** Le lettere per ora; vuoto = nessuna lezione. Un'ora con due risposte non vale. */
    fun readTimetable(answer: String): Map<Int, List<Char>> =
        hourLine.findAll(answer.replace('–', '-')).map { m -> m.groupValues[1].toInt() to m.groupValues[2].uppercase().filter { it in 'A'..'Z' }.toList().distinct() }
            .groupBy({ it.first }, { it.second }).filterValues { it.size == 1 }.mapValues { it.value[0] }

    fun similar(topic: String, subject: String, past: List<String>): String =
        "La prossima verifica di $subject è su: ${clean(topic)}.\nQuesti sono gli argomenti delle prove già fatte:\n" + numbered(past) +
            "\nQuali richiedono le stesse conoscenze della prossima? Rispondi solo con i numeri separati da virgole, oppure 0 se nessuna."

    fun readNumbers(answer: String, count: Int): Set<Int> {
        // Una risposta che non comincia con un numero è una spiegazione: meglio non fidarsi.
        val line = answer.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return emptySet()
        if (!Regex("^\\W*\\d").containsMatchIn(line)) return emptySet()
        val numbers = Regex("\\d+").findAll(line).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..count }.map { it - 1 }.toSet()
        // "Tutte" non aiuta.
        return if (numbers.size == count && count > 2) emptySet() else numbers
    }
}
