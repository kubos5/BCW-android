package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.DidacticContent
import com.bcw.classeviva.data.DidacticTeacher
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Note
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.Period
import com.bcw.classeviva.data.Subject
import java.time.LocalDate

/** Una cosa che si può trovare con la ricerca. */
class SearchDoc(
    val kind: SearchKind,
    /** L'evento, il voto, la lezione… */
    val item: Any,
    val key: String,
    /** Il testo che dice di cosa parla: è quello che legge anche il modello. */
    val content: String,
    /** Il resto in cui si cerca: materia, docente, categoria. */
    details: List<String?>,
    val day: LocalDate?,
    val subjectId: Long?,
    val isOral: Boolean = false,
    val value: Double? = null,
) {
    internal val text: String = SmartQuery.fold((listOf(content) + details).filterNotNull().joinToString(" \n "))
    internal val words: List<String> = words(text)
    internal val stems: Set<String> = words.mapTo(HashSet(), ::stem)
    /** Un'assenza o "vedi allegato" non parlano di niente. */
    internal val isMeaningful: Boolean = kind != SearchKind.absences && topicWords(content).isNotEmpty()
}

/** Il materiale dei docenti: un file con chi l'ha condiviso e dove. */
data class SharedFile(val teacher: DidacticTeacher, val folder: String, val content: DidacticContent)

/**
 * Tutto il registro pronto per la ricerca. Si costruisce una volta sola quando cambiano i dati, fuori dal
 * thread principale; poi ogni lettera scritta costa pochi millisecondi.
 */
class SearchIndex(
    agenda: List<AgendaEvent>, grades: List<Grade>, notices: List<Notice>, notes: List<Note>, didactics: List<DidacticTeacher>,
    lessons: List<Lesson>, absences: List<Absence>, subjects: List<Subject>, private val periods: List<Period>,
) {
    private val school = SchoolSubjects(subjects)
    val docs: List<SearchDoc>
    /** Le parole del registro e quante volte compaiono: servono a correggere gli errori di battitura. */
    val known: Map<String, Int>

    init {
        val byTeacher = didactics.associate { it.id to school.byTeacher(it.name).singleOrNull()?.id }
        docs = buildList {
            for (e in agenda) {
                val kind = when (e.kind) { AgendaKind.test -> SearchKind.tests; AgendaKind.homework -> SearchKind.homework; AgendaKind.event -> SearchKind.events }
                add(SearchDoc(kind, e, "a${e.id}", e.notes, listOf(e.subjectName, e.authorName), e.day, e.subjectId, isOral = ORAL.containsMatchIn(e.notes)))
            }
            for (g in grades) add(SearchDoc(SearchKind.grades, g, "g${g.id}", listOfNotNull(g.notes, g.skillDescription).joinToString(". "), listOf(g.subjectName, g.kind, g.teacherName, g.displayValue), g.date, g.subjectId,
                isOral = g.kind.contains("oral", ignoreCase = true), value = g.value))
            for (l in lessons.distinctBy { it.date to (it.subjectId to it.topic) }) if (l.topic.isNotBlank()) add(SearchDoc(SearchKind.lessons, l, "l${l.id}", l.topic, listOf(l.subjectName, l.authorName), l.date, l.subjectId))
            for (n in notices) if (!n.isDeleted) add(SearchDoc(SearchKind.notices, n, "n${n.id}", n.title, listOf(n.category) + n.attachments.map { it.fileName }, n.publishedAt?.toLocalDate(), null))
            for (t in didactics) for (f in t.folders) for (c in f.contents)
                add(SearchDoc(SearchKind.files, SharedFile(t, f.name, c), "f${c.id}", "${f.name}: ${c.name.replace('_', ' ')}", listOf(t.name), c.sharedAt?.toLocalDate(), byTeacher[t.id] ?: school.mentions(ruleText(f.name)).firstOrNull()?.subjects?.singleOrNull()?.id))
            for (n in notes) add(SearchDoc(SearchKind.notes, n, "o${n.category}${n.id}", n.text, listOf(n.authorName, n.category.singular), n.date, null))
            for (a in absences) add(SearchDoc(SearchKind.absences, a, "b${a.id}", "${a.kind.title} ${a.justificationReason.orEmpty()}", emptyList(), a.date, null))
        }
        val counts = HashMap<String, Int>()
        // "Trent'anni" non insegna la parola "trent": altrimenti "treno" sembrerebbe un errore.
        for (d in docs) for (m in WHOLE_WORD.findAll(d.text)) counts.merge(m.value, 1, Int::plus)
        for (s in subjects) for (w in words(s.name) + words(s.registerName) + s.teachers.flatMap(::words)) if (w.length >= 4) counts.merge(w, 1, Int::plus)
        known = counts
    }

    fun parse(query: String, today: LocalDate): SmartQuery = SmartQuery.parse(query, school, periods, today, known)

    /** Le cose trovate, per tipo e già in ordine: prima le più vicine a oggi, i voti e le lezioni dal più recente. */
    fun search(query: SmartQuery, today: LocalDate): Map<SearchKind, List<SearchDoc>> {
        val found = docs.filter { matches(it, query) }
        return found.groupBy { it.kind }.toSortedMap(compareBy { it.ordinal }).mapValues { (_, list) -> sorted(list, query, today) }
    }

    /** I filtri della frase, senza le parole: servono anche alla ricerca per significato. */
    fun passesFilters(doc: SearchDoc, q: SmartQuery): Boolean {
        if (q.kinds.isNotEmpty() && doc.kind !in q.kinds) return false
        if (q.from != null || q.to != null) {
            val day = doc.day ?: return false
            if (q.from != null && day.isBefore(q.from) || q.to != null && day.isAfter(q.to)) return false
        }
        if (q.grades != null && doc.kind == SearchKind.grades && (doc.value == null || doc.value !in q.grades)) return false
        if (q.onlyOral && (doc.kind == SearchKind.tests || doc.kind == SearchKind.grades) && !doc.isOral) return false
        if (q.subjects.isNotEmpty()) {
            val named = q.subjects.any { it.id == doc.subjectId }
            // Un evento senza materia, una circolare o una nota possono nominarla nel testo.
            if (!named && (doc.subjectId != null || school.mentions(ruleText(doc.content)).none { m -> m.subjects.any { it in q.subjects } })) return false
        }
        return true
    }

    private fun matches(doc: SearchDoc, q: SmartQuery): Boolean {
        q.phrase?.let { return doc.text.contains(SmartQuery.fold(it)) }
        return passesFilters(doc, q) && q.words.all { has(doc, it) }
    }

    private fun has(doc: SearchDoc, word: String): Boolean = doc.text.contains(word) || word.length > 4 && stem(word) in doc.stems

    /** Ciò che si può cercare per significato: i testi che dicono qualcosa, con gli stessi filtri della frase. */
    fun meaningful(q: SmartQuery): List<SearchDoc> = docs.filter { it.isMeaningful && passesFilters(it, q) }

    /**
     * Le cose che contengono almeno una delle parole suggerite da un modello. Una parola rara conta più di una comune;
     * quelle che stanno ovunque ("verifica", "libro") non dicono niente e si saltano.
     */
    fun byAnyWord(q: SmartQuery, words: List<String>, max: Int): List<SearchDoc> {
        val scores = HashMap<SearchDoc, Double>()
        for (word in words.map(SmartQuery::fold)) {
            val everywhere = docs.count { hasWord(it, word) }
            if (everywhere == 0 || everywhere > maxOf(6, docs.size / 6)) continue
            val weight = kotlin.math.ln(docs.size + 1.0) - kotlin.math.ln(everywhere.toDouble())
            for (d in docs) if (d.isMeaningful && passesFilters(d, q) && hasWord(d, word)) scores.merge(d, weight, Double::plus)
        }
        return scores.entries.sortedWith(compareByDescending<Map.Entry<SearchDoc, Double>> { it.value }.thenByDescending { it.key.day }).take(max).map { it.key }
    }

    /** La parola intera (o la stessa con un'altra desinenza), non un pezzo di un'altra: "arte" non è in "parte". */
    private fun hasWord(doc: SearchDoc, word: String): Boolean =
        if (' ' in word) " ${doc.words.joinToString(" ")} ".contains(" $word ") else word in doc.words || word.length > 4 && stem(word) in doc.stems

    /** Dello stesso tipo, o tutti dell'agenda. */
    fun sorted(list: List<SearchDoc>, q: SmartQuery, today: LocalDate): List<SearchDoc> = when {
        list[0].kind == SearchKind.grades && q.gradeOrder != 0 -> list.filter { it.value != null }.sortedByDescending { it.value!! * q.gradeOrder }
        list[0].kind <= SearchKind.events && q.from != null && q.to != null -> list.sortedBy { it.day }
        list[0].kind <= SearchKind.events -> list.sortedBy { kotlin.math.abs(it.day!!.toEpochDay() - today.toEpochDay()) }
        else -> list.sortedByDescending { it.day }
    }

    private companion object {
        val WHOLE_WORD = Regex("(?<![\\p{L}\\d])[\\p{L}\\d]{4,}(?![\\p{L}\\d'’])")
        val ORAL = Regex("interrog|\\boral", RegexOption.IGNORE_CASE)
    }
}
