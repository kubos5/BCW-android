package com.bcw.classeviva.data.smart

import com.bcw.classeviva.util.normalized

/** I nomi delle materie come si dicono a voce: "Inglese", non "Lingua e cultura straniera (inglese)". */
object SubjectNames {
    private val rules: List<Pair<Regex, String>> = listOf(
        "italian.*(?:latin)" to "Italiano e latino", "storia e geografia|geostoria" to "Geostoria",
        "italian|lettere" to "Italiano", "latin" to "Latino", "grec" to "Greco", "ingles|english" to "Inglese", "frances" to "Francese",
        "tedesc" to "Tedesco", "spagnol" to "Spagnolo", "cines" to "Cinese", "russ" to "Russo",
        "disegno.*arte" to "Disegno e arte", "arte" to "Storia dell'arte", "motori|educazione fisica|sportiv" to "Educazione fisica",
        "scienze umane" to "Scienze umane", "scienze della terra" to "Scienze della terra", "scienze (?:naturali|integrate)" to "Scienze",
        "matematic" to "Matematica", "progettazione di sistemi|tpsit" to "TPSIT", "gestione (?:del )?progett" to "GPOI",
        "sistemi e reti" to "Sistemi e reti", "religion" to "Religione", "educazione civica" to "Educazione civica",
        "economia aziendale" to "Economia aziendale", "diritto.*economia" to "Diritto ed economia",
    ).map { (pattern, name) -> Regex("\\b(?:$pattern)") to name }

    fun short(name: String): String {
        val n = normalized(name)
        rules.firstOrNull { it.first.containsMatchIn(n) }?.let { return it.second }
        return name.substringBefore('(').trim().ifEmpty { name }
    }

    /** Il nome dentro a una frase: "la verifica di storia", ma "la verifica di TPSIT". */
    fun inSentence(name: String): String = short(name).let { if (it.length > 1 && it[1].isUpperCase()) it else it.replaceFirstChar(Char::lowercaseChar) }
}

/** L'argomento di una prova o di una lezione, tolto tutto ciò che non serve per studiarlo. */
object TestTopic {
    private val options = setOf(RegexOption.IGNORE_CASE)
    private const val QUALIFIER =
        "(?:in classe|in (?:laboratorio|palestra|aula)|scritt[aeio]|oral[ei]|pratic[aeho]+|sommativ\\w+|formativ\\w+|programmat\\w+|comun[ei]|parallel\\w+|strutturat\\w+|semistrutturat\\w+|di recupero|d'ingresso|finale|valutat\\w+|con voto|a crocette|a risposta \\w+|grafic\\w+|(?:e|ed|/|\\+) (?:oral[ei]|scritt[aeio]|pratic\\w+))"
    private val test = Regex(
        "\\b(?:verific(?:a|he)|verif\\.?|compit[oi] in classe|compito|test|prov[ae]|interrogazion[ei]|interrogh?\\w*|oral[ei]|scritt[oi]|simulazion[ei]|recuper[oi]|tema|versione|quiz|parziale|esame|colloquio)\\b\\.?(?:\\s+$QUALIFIER)*",
        options,
    )
    private const val SUBJECT =
        "(?:lingua e \\w+ \\w+(?: \\([^)]*\\))?|storia dell'arte|educazione fisica|educazione civica|scienze (?:naturali|umane|motorie|della terra)|economia aziendale|sistemi e reti|matematica|mate|italiano|latino|greco|inglese|francese|tedesco|spagnolo|cinese|russo|storia|geografia|geostoria|filosofia|fisica|chimica|biologia|scienze|informatica|diritto|economia|arte|disegno|musica|religione|tecnologia|elettronica|elettrotecnica|telecomunicazioni|tpsit?|sistemi)"
    /** Il nome della materia si toglie solo se dopo comincia altro: "storia dell'arte" e "geometria analitica" restano argomenti. */
    private val subject = Regex(
        "^[\\s:,.–-]*(?:(?:di|d'|in|per|del|della)\\s*)?$SUBJECT(?=\\s*(?:$|[:,;.(–-]|su\\b|sul\\b|sui\\b|sugli\\b|sull|con\\b|cap\\b|capitol|unit|pag\\b|dal?\\b|relativ|riguard|inerent|argoment|scritt|oral|previst|programmat|fissat|per\\b|in\\b|alla\\b|alle\\b|nella\\b|durante\\b))",
        options,
    )
    private val qualifier = Regex("^[\\s,(–-]*$QUALIFIER\\b\\)?", options)
    private val connector = Regex(
        "^[\\s:,;.(–-]*(?:sull'\\s*|(?:su(?:l|i|gli|lla|lle|llo)?|riguardant[ei]|relativ\\w+ (?:a\\w*|al\\w*)|inerent[ei] (?:a\\w*)?|(?:sugli |gli )?argoment\\w+(?: (?:della verifica|trattati|da studiare))?|programma|contenuti|con)(?=[\\s:'])\\s*)+",
        options,
    )
    private val hours = Regex(
        "\\s*\\(?\\b(?:(?:alla|nella|durante la|alle|nelle|in)\\s+)?(?:prima|seconda|terza|quarta|quinta|sesta|ultima|ultime|prime|[1-8] ?[ª°a^]|i{1,3}|iv|vi?)(?:\\s*(?:e|,|-)\\s*(?:prima|seconda|terza|quarta|quinta|sesta|[1-8] ?[ª°a^]))*(?:\\s+(?:due|tre))?\\s+or[ae]\\b\\)?" +
            "|\\s*\\(?\\b(?:dalle(?: ore)?|alle(?: ore)?|ore|h)\\s*\\d{1,2}(?:[:.,]\\d{2})?(?:\\s*(?:alle|-|–)\\s*(?:ore )?\\d{1,2}(?:[:.,]\\d{2})?)?\\)?",
        options,
    )
    private val tail = Regex(
        "\\s*[(,;.–-]?\\s*\\b(?:portare|ricordar\\w*|per (?:tutti|gli assenti|i ragazzi|chi|il gruppo|gli alunni|la classe)|assenti|gruppo [a-z0-9]\\b|solo (?:gli|i|per)|durata|con (?:l'uso |uso )?(?:della |la )?calcolatrice|valida per|con voto|buono studio|buon lavoro|prevista?|programmata|fissata)\\b.*$",
        options,
    )
    private val declared = Regex("^\\s*(?:gli )?(?:argoment\\w+|programma|contenuti)(?: (?:della verifica|della prova|da studiare))?\\s*[:–-]\\s*(.+)$", options)
    private val generic = setOf(
        "capitolo", "capitoli", "unita", "unit", "modulo", "pagina", "pagine", "programma", "argomenti", "argomento", "svolti", "svolto", "spiegati", "trattati", "fatti", "fatto", "tutto",
        "tutti", "tutta", "classe", "libro", "appunti", "ultimi", "ultima", "ultimo", "lezione", "lezioni", "parte", "prima", "seconda", "terza", "primo", "secondo", "esercizi", "esercizio",
        "scritta", "scritto", "orale", "verifica", "prova", "recupero", "test", "compito", "oggi", "domani", "materia", "teoria", "generale", "voto", "studenti", "alunni", "gruppo", "quadrimestre", "trimestre", "periodo",
    )

    /** Le parole di un argomento che si possono cercare: non "capitolo 3", "tutto il programma". */
    fun isSearchable(topic: String): Boolean = topicWords(topic).any { it.length >= 3 && it !in generic }

    /** L'argomento scritto nel testo di una prova ("Verifica di matematica sui logaritmi" → "Logaritmi"), se c'è. */
    fun of(notes: String): String? = written(notes)?.replaceFirstChar(Char::uppercaseChar)

    /** Lo stesso, con le maiuscole e le minuscole del docente: serve dentro a una frase. */
    fun written(notes: String): String? {
        val sentences = sentences(notes)
        for (s in sentences) declared.find(s)?.let { m -> clean(m.groupValues[1])?.let { return it } }
        for (s in sentences) {
            val m = test.find(s) ?: continue
            clean(s.substring(m.range.last + 1))?.let { return it }
        }
        // "Verifica di storia. Rivoluzione francese e Napoleone."
        val first = sentences.indexOfFirst { test.containsMatchIn(it) }
        if (first >= 0) sentences.getOrNull(first + 1)?.takeIf { !tail.matchesAt(it, 0) }?.let { next -> clean(next)?.takeIf(::isSearchable)?.let { return it } }
        return null
    }

    private fun clean(text: String): String? {
        var t = hours.replace(withoutDates(text), "").replace(Regex("\\s+"), " ").trim()
        repeat(2) {
            t = qualifier.replaceFirst(t, "")
            t = subject.replaceFirst(t, "")
        }
        t = connector.replaceFirst(t, "")
        t = tail.replaceFirst(t, "")
        t = t.trim().trim(':', ',', ';', '.', '-', '–', '•', '*').trim()
        if (t.startsWith('(') && t.endsWith(')')) t = t.drop(1).dropLast(1).trim()
        if (t.count { it == '(' } != t.count { it == ')' }) t = t.replace("(", "").replace(")", "").trim()
        // Resta il nome di una persona o una parola sola senza significato: non è un argomento.
        if (topicWords(t).isEmpty() && !Regex("\\d").containsMatchIn(t)) return null
        if (Regex("^(?:di|d'|a|al|alla|in|il|la|per|e|con|da|dal)?\\s*$", options).matches(t)) return null
        if (t.length < 3 || topicWords(t).all { it in setOf("scritta", "scritto", "orale", "orali", "verifica", "prova", "classe") } && !Regex("\\d").containsMatchIn(t)) return null
        t = Regex("^(?:(?:di|del|della|dello|dei|degli|delle)\\s+|dell'|d')(?=\\S)", options).replaceFirst(t, "")
        return shortened(t)
    }

    private fun withoutDates(text: String): String {
        val collapsed = text.replace(Regex("\\s+"), " ").trim()
        val rules = ruleText(collapsed)
        // Le posizioni valgono solo se togliere gli accenti non ha cambiato la lunghezza.
        if (rules.length != collapsed.length + 2) return collapsed
        val base = com.bcw.classeviva.util.Dates.today()
        var out = collapsed
        for (d in SmartDates.find(rules, base).sortedByDescending { it.range.first }) {
            var from = d.range.first - 1
            val to = d.range.last
            val before = out.substring(0, from.coerceIn(0, out.length))
            Regex("(?:\\b(?:del|di|il|per il|per|al|dal|in data|giorno|fissata|prevista)\\s*)+$", options).find(before)?.let { from = it.range.first }
            out = out.removeRange(from.coerceIn(0, out.length), to.coerceIn(from.coerceIn(0, out.length), out.length))
        }
        return out
    }

    /** Un argomento lungo si ferma alla prima pausa utile. */
    internal fun shortened(text: String, max: Int = 90): String {
        if (text.length <= max) return text
        val cut = text.lastIndexOfAny(charArrayOf(',', ';', '.', ':'), max)
        return if (cut > max / 3) text.substring(0, cut).trim() else text.take(max).substringBeforeLast(' ').trim() + "…"
    }

    // MARK: Lezioni

    private val notStudy = Regex(
        "^\\s*(?:verific(?:a|he)\\b|compito in classe|test\\b|interrogazion|interrogh|assemblea|sorveglianza|supplenza|sostituzione|uscita|viaggio|consegna|correzione (?:della |delle |del |dei )?(?:verific|compit|test)|vacanz|sciopero|simulazion|prova|lezione non svolta|(?:ripasso|esercitazion[ei]|esercizi|preparazione)(?: generale)? (?:in vista|in preparazione|per|alla|della|pre)\\b.{0,12}(?:verific|compit|test|prova|interrog)|-+\\s*$|\\.+\\s*$)",
        options,
    )
    private val lessonLead = Regex("^\\s*(?:spiegazione|introduzione|ripasso|lezione frontale|lezione|continuazione|approfondimento|inizio|fine|conclusione|completamento|esercizi|esercitazione)\\s*(?:(?:su|sul|sui|sugli|sulla|sulle|di|del|della|dei|degli|delle|ai|al|alla|alle|agli|a)\\b\\s*|(?:sull'|dell'|all')|[:–-]\\s*)+", options)
    private val exercises = Regex("\\s*[,;.(–-]?\\s*\\b(?:eserciz\\w*|ess?\\.|pagg?\\.?|pagin[ae]|n\\.|compiti|correzione)\\b.*$", options)

    /** La lezione ha un argomento da studiare (non una verifica, un'assemblea o una supplenza). */
    fun isStudyTopic(topic: String): Boolean = topic.isNotBlank() && !notStudy.containsMatchIn(topic) && topicWords(topic).isNotEmpty()

    /** L'argomento di una lezione, pronto per una ricerca: senza "Spiegazione:", pagine ed esercizi. */
    fun ofLesson(topic: String): String? {
        if (!isStudyTopic(topic)) return null
        var t = sentences(topic).firstOrNull { isStudyTopic(it) } ?: return null
        t = lessonLead.replaceFirst(t, "")
        t = exercises.replaceFirst(t, "").trim().trim(':', ',', ';', '.', '-', '–').trim()
        return shortened(t.replaceFirstChar(Char::uppercaseChar), 70).takeIf { isSearchable(it) }
    }

    /** Due testi parlano della stessa cosa: quante radici hanno in comune. */
    internal fun commonStems(a: String, b: String): Int {
        val first = topicWords(a).filter { it !in generic }.map(::stem).toSet()
        return topicWords(b).filter { it !in generic }.map(::stem).toSet().count { it in first }
    }
}
