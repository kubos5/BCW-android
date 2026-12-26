package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.util.normalized

/**
 * Riconosce le materie dell'anno nei testi ("verifica di mate", "test d'inglese") e dal docente. I nomi
 * del registro sono lunghi ("Lingua e cultura straniera (inglese)") e nessuno li scrive così.
 */
internal class SchoolSubjects(val subjects: List<Subject>) {

    /** Una materia nominata in un testo. `subjects` ne ha più di una se il nome non basta a distinguerle. */
    data class Mention(val subjects: List<Subject>, val range: IntRange, /** Dice di che materia è la prova. */ val direct: Boolean)

    private class Alias(words: String, private val names: List<String>, private val not: String? = null) {
        val regex = Regex("\\b(?:$words)\\b")
        /** Le materie con quel nome: vale il primo nome che ne trova almeno una. */
        fun matching(subjects: List<Pair<Subject, String>>): List<Subject> {
            for (name in names) {
                val found = subjects.filter { (_, n) -> n.contains(name) && (not == null || !Regex(not).containsMatchIn(n)) }
                if (found.isNotEmpty()) return found.map { it.first }
            }
            return emptyList()
        }
    }

    companion object {
        /** Un'attività di tutti (educazione civica, sostegno, orientamento…), che si registra nelle ore di un'altra materia. */
        fun isShared(name: String): Boolean = extra.containsMatchIn(normalized(name))

        /** Il tipo di lezione dice che è una supplenza: la materia registrata può non essere quella dell'ora. */
        fun isCover(type: String): Boolean = cover.containsMatchIn(normalized(type))

        /** Prima i nomi più lunghi: "storia dell'arte" non è storia, "educazione fisica" non è fisica. */
        private val aliases = listOf(
            Alias("educazione fisica|ed\\.? ?fisica|ginnastica|motoria|motorie|scienze motorie(?: e sportive)?", listOf("motori", "educazione fisica", "sportiv")),
            Alias("scienze umane|psicologia|pedagogia|sociologia|antropologia", listOf("scienze umane", "psicolog", "pedagog", "sociolog")),
            Alias("storia dell'arte|storia dell' arte|arte|disegno", listOf("arte", "disegno")),
            Alias("scienze della terra", listOf("terra", "scienze naturali", "scienze integrate", "scienze"), "motori|umane"),
            Alias("economia aziendale", listOf("aziendale", "econom")),
            Alias("educazione civica|ed\\.? ?civica|civica", listOf("civica")),
            Alias("geostoria|storia e geografia", listOf("geostoria", "storia e geografia", "storia"), "arte"),
            Alias("matematica|mate|matem|mat\\.|algebra|geometria|trigonometria|goniometria|aritmetica|probabilita|statistica", listOf("matematic")),
            Alias("fisica|fis\\.", listOf("fisica"), "motori|educazione"),
            Alias("italiano|italiana|ita|grammatica italiana|antologia|epica|promessi sposi|divina commedia", listOf("italian", "lettere", "antologia")),
            Alias("latino|latina|lat\\.", listOf("latin")),
            Alias("greco|greca", listOf("grec")),
            Alias("inglese|ing|english|ingl\\.?", listOf("ingles", "english")),
            Alias("francese|francais", listOf("frances")),
            Alias("tedesco|deutsch", listOf("tedesc")),
            Alias("spagnolo|espanol", listOf("spagnol")),
            Alias("cinese", listOf("cines")),
            Alias("russo", listOf("russ")),
            Alias("filosofia|filo", listOf("filosof")),
            Alias("storia", listOf("storia"), "arte"),
            Alias("geografia|geo", listOf("geograf", "geostoria")),
            Alias("chimica", listOf("chimic", "scienze naturali", "scienze integrate", "scienze"), "motori|umane"),
            Alias("biologia|bio|anatomia", listOf("biolog", "anatom", "scienze naturali", "scienze integrate", "scienze"), "motori|umane"),
            Alias("scienze(?: naturali)?|sc\\.", listOf("scienze naturali", "scienze integrate", "scienze"), "motori|umane"),
            Alias("informatica|info", listOf("informatic")),
            Alias("diritto", listOf("diritto", "giuridic")),
            Alias("economia", listOf("econom", "diritto")),
            Alias("religione|irc", listOf("religion")),
            Alias("musica", listOf("music")),
            Alias("tecnologia|tecnica", listOf("tecnolog", "tecnic")),
            Alias("tpsit|tps|tpsee", listOf("progettazione", "tpsit", "tps")),
            Alias("sistemi(?: e reti)?", listOf("sistemi")),
            Alias("telecomunicazioni|tlc|tele", listOf("telecomunic")),
            Alias("gpoi|gestione progetto", listOf("gestione progetto", "gpoi")),
            Alias("elettronica|elettrotecnica", listOf("elettron", "elettrotecn")),
        )
        /** Le materie che un docente ha in più della sua: contano solo se il testo le nomina. */
        private val extra = Regex(
            "\\b(?:civica|cittadinanza|sostegno|potenziament|compresenz|orientament|pcto|alternanza scuola|comportament|condotta|supplenz|sostituzion|sorveglianz|" +
                "a disposizion|coordinament|assemblea|uscita didattica|visita guidata|attivita (?:didattic|integrativ|vari[ea]|extra))",
        )
        private val cover = Regex("\\b(?:supplen|sostituzion)")
        /** Parole dei nomi delle materie che non le distinguono. */
        private val generic = setOf("lingua", "cultura", "straniera", "letteratura", "scienze", "storia", "educazione", "laboratorio", "tecnologie", "progettazione",
            "tecnica", "applicata", "applicate", "integrate", "seconda", "terza", "prima", "attivita", "alternativa", "materia", "civica", "disciplina", "naturali", "fisica", "generale", "terra")
        private val directBefore = Regex(
            "(?:^ (?:- |• )?|\\b(?:verific[ah]e?|verif\\.?|compit[oi]|test|prov[ae]|interrogazion[ei]|interrogat[oiae]|oral[ei]|scritt[oi]|simulazion[ei]|recuper[oi]|parziale|eserciz\\w+|studiare|ripass\\w+|quiz|tema|versione)" +
                "(?: (?:in classe|scritt[aeio]|oral[ei]|pratic[aeho]+|sommativ\\w+|formativ\\w+|programmat\\w+|comun[ei]|parallel\\w+|strutturat\\w+|di recupero|per casa|assenti|finale))*,? ?(?:di |d'|in |per |della |dell'|del )?)$",
        )
    }

    private val named = subjects.map { it to normalized(it.registerName).replace('’', '\'') }
    private val index: List<Pair<Regex, List<Subject>>> = buildList {
        // Il nome scelto dall'utente, se non è già quello di un'altra materia.
        for (s in subjects) if (s.name != s.registerName) normalized(s.name).let { n -> if (n.length >= 3 && aliases.none { it.regex.matches(n) }) add(Regex("\\b${Regex.escape(n)}\\b") to listOf(s)) }
        for (alias in aliases) alias.matching(named).let { if (it.isNotEmpty()) add(alias.regex to it) }
        // Le parole proprie del nome ("estimo", "topografia", "accoglienza"…), se sono di una materia sola.
        val byWord = named.flatMap { (s, n) -> words(n).filter { it.length >= 5 && it !in generic }.map { it to s } }.groupBy({ it.first }, { it.second })
        for ((word, list) in byWord) if (list.distinct().size == 1) add(Regex("\\b${Regex.escape(word)}\\b") to list.distinct())
    }

    private val teachers: Map<Set<String>, List<Subject>> = HashMap<Set<String>, MutableList<Subject>>().apply {
        for (s in subjects) for (t in s.teachers) getOrPut(teacherKey(t)) { mutableListOf() }.let { if (s !in it) it += s }
    }

    private fun teacherKey(name: String): Set<String> = words(name).toSet()

    /** Le materie di un docente. Il registro a volte scrive un secondo nome solo da una parte: basta che nome e cognome ci siano. */
    fun byTeacher(name: String): List<Subject> {
        val key = teacherKey(name)
        if (key.isEmpty()) return emptyList()
        teachers[key]?.let { return it }
        if (key.size < 2) return emptyList()
        return teachers.entries.filter { (k, _) -> k.size >= 2 && (k.containsAll(key) || key.containsAll(k)) }.singleOrNull()?.value ?: emptyList()
    }

    /** Senza educazione civica, sostegno e simili, se il docente ha anche una materia sua. */
    fun own(list: List<Subject>): List<Subject> = list.filterNot { isShared(it.registerName) }.ifEmpty { list }

    fun named(name: String): Subject? {
        val n = normalized(name)
        return subjects.firstOrNull { normalized(it.name) == n || normalized(it.registerName) == n }
    }

    /** Le materie nominate in una frase già passata da `ruleText`, senza sovrapposizioni. */
    fun mentions(text: String): List<Mention> {
        val found = mutableListOf<Mention>()
        for ((regex, list) in index) for (m in regex.findAll(text)) {
            if (found.any { it.range.first <= m.range.last && m.range.first <= it.range.last }) continue
            found += Mention(list, m.range, directBefore.containsMatchIn(text.substring(0, m.range.first)))
        }
        return found.sortedBy { it.range.first }
    }
}
