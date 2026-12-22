package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.NoticeAction
import com.bcw.classeviva.data.smart.stopWords
import com.bcw.classeviva.data.smart.topicWords
import com.bcw.classeviva.data.smart.words

/**
 * Le domande per i modelli che scrivono e come si leggono le risposte. Le risposte sono sempre lettere, numeri
 * o parole singole: ciò che non è nel formato chiesto si butta via, così un modello non può inventare testi, voti
 * o date che poi BCW mostra.
 */
object SmartPrompts {
    /** Quanti avvisi stanno in una domanda. */
    const val BATCH = 12
    private const val MAX_TEXT = 300

    private fun clean(text: String) = text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT)
    private fun numbered(items: List<String>) = items.withIndex().joinToString("\n") { (i, t) -> "${i + 1}. ${clean(t)}" }

    fun classify(notes: List<String>): String =
        "Leggi gli avvisi di un registro scolastico italiano e scrivi per ognuno una lettera:\n" +
            "V se quel giorno c'è una verifica, un'interrogazione o un'altra prova valutata;\n" +
            "C se è un compito da fare a casa;\n" +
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
