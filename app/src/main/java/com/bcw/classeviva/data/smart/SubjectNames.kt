package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.util.normalized
import java.util.concurrent.ConcurrentHashMap

/** I nomi delle materie come li dice uno studente: "Lingua e letteratura italiana" è "Italiano". */
object SubjectNames {
    /** Il più lungo che si può scrivere. */
    const val MAX_LENGTH = 40

    private val rules: List<Pair<Regex, String>> = listOf(
        "conversazion\\w*.*(?:ingles)" to "Conversazione inglese", "conversazion\\w*.*(?:frances)" to "Conversazione francese",
        "conversazion\\w*.*(?:tedesc)" to "Conversazione tedesca", "conversazion\\w*.*(?:spagnol)" to "Conversazione spagnola",
        "italian.*latin" to "Italiano e latino", "italian.*\\bstoria" to "Italiano e storia", "matematic\\w* e fisic" to "Matematica e fisica", "latin.*grec" to "Latino e greco", "storia e geografia|geostoria" to "Geostoria",
        "italian|lettere" to "Italiano", "latin" to "Latino", "grec" to "Greco", "ingles|english" to "Inglese", "frances" to "Francese",
        "tedesc" to "Tedesco", "spagnol" to "Spagnolo", "cines" to "Cinese", "russ" to "Russo",
        "disegno.*arte" to "Arte", "arte" to "Storia dell'arte", "motori|educazione fisica|sportiv" to "Educazione fisica",
        "scienze umane" to "Scienze umane", "scienze integrate.*fisic" to "Fisica", "scienze integrate.*chimic" to "Chimica", "scienze della terra" to "Scienze della terra",
        "scienze (?:naturali|integrate)" to "Scienze", "scienze e tecnologie applicate" to "STA",
        "matematic" to "Matematica", "progettazione di sistemi|tpsit" to "TPSIT", "progettazione (?:di|dei) (?:sistemi )?elettr\\w*" to "TPSEE", "gestione (?:del )?progett" to "GPOI",
        "rappresentazion\\w* grafic" to "TTRG", "sistemi e reti" to "Sistemi e reti", "religion" to "Religione", "educazione civica" to "Educazione civica",
        "economia aziendale" to "Economia aziendale", "diritto.*economia" to "Diritto ed economia", "storia,? (?:e )?cittadinanza" to "Storia",
        "fisica e laboratorio" to "Fisica", "chimica e laboratorio" to "Chimica", "informatica e laboratorio" to "Informatica",
    ).map { (pattern, name) -> Regex("\\b(?:$pattern)") to name }

    /** Un nome di una parola sola (anche scelto dall'utente) resta com'è, e così quelli per cui non ce n'è uno più corto. */
    fun short(name: String): String {
        val plain = name.trim()
        if (' ' !in plain || alternatives(plain) != null) return plain.ifEmpty { name }
        val n = normalized(plain)
        rules.firstOrNull { it.first.containsMatchIn(n) }?.let { if (it.second.length <= plain.length) return it.second }
        return plain.substringBefore('(').trim().ifEmpty { plain }
    }

    /** Il nome dentro a una frase: "la verifica di storia", ma "la verifica di TPSIT". */
    fun inSentence(name: String): String = alternatives(name.trim())?.joinToString(OR, transform = ::inSentence)
        ?: short(name).let { if (it.length > 1 && it[1].isUpperCase()) it else it.replaceFirstChar(Char::lowercaseChar) }

    /** "Matematica o Fisica", quando il docente ne ha più di una e non si capisce quale. */
    fun either(subjects: List<Subject>): String = subjects.map { short(it.name) }.distinct().joinToString(OR)

    private const val OR = " o "
    /** I nomi di un `either` ("Religione cattolica o attività alternative" non lo è). */
    private fun alternatives(name: String): List<String>? = if (OR !in name) null else name.split(OR).takeIf { parts -> parts.all { it.isNotEmpty() && short(it) == it } }

    /**
     * Un nome più corto, se c'è, per le materie a cui l'utente non ne ha già dato uno (`extra`: quelli di un modello);
     * quelle che finirebbero per chiamarsi allo stesso modo restano come sono.
     */
    fun proposals(subjects: List<Subject>, extra: Map<Long, String> = emptyMap()): Map<Long, String> {
        fun proposal(s: Subject): String = if (s.name != s.registerName) s.name else short(s.name).takeIf { it != s.name } ?: extra[s.id] ?: s.name
        val all = subjects.associate { it.id to proposal(it) }
        val times = all.values.groupingBy { normalized(it) }.eachCount()
        return subjects.filter { s -> all.getValue(s.id).let { it != s.name && times[normalized(it)] == 1 } }.associate { it.id to all.getValue(it.id) }
    }
}

/**
 * I nomi scelti dall'utente per le materie (`Preferences.subjectNames`), messi al posto di quelli del registro in
 * tutto ciò che BCW mostra: voti, agenda, lezioni, notifiche, widget e ricerca. Chi deve riconoscere una materia nei
 * testi dei docenti usa ancora il nome del registro (`Subject.registerName`, `AgendaEvent.registerSubject`).
 */
class SubjectNaming(/** Nome del registro, normalizzato → nome scelto. */ val names: Map<String, String>) {
    private val known = ConcurrentHashMap<String, String>()

    fun of(registerName: String): String = if (names.isEmpty()) registerName else known.getOrPut(registerName) { names[normalized(registerName)] ?: registerName }

    fun subjects(list: List<Subject>): List<Subject> = if (names.isEmpty()) list else list.map { s -> of(s.registerName).let { if (it == s.name) s else s.copy(name = it) } }
    fun grades(list: List<Grade>): List<Grade> = if (names.isEmpty()) list else list.map { g -> of(g.subjectName).let { if (it == g.subjectName) g else g.copy(subjectName = it) } }
    fun lessons(list: List<Lesson>): List<Lesson> = if (names.isEmpty()) list else list.map { l -> of(l.subjectName).let { if (it == l.subjectName) l else l.copy(subjectName = it) } }
    fun agenda(list: List<AgendaEvent>): List<AgendaEvent> = if (names.isEmpty()) list else list.map { e ->
        val name = e.subjectName ?: return@map e
        of(name).let { if (it == name) e else e.copy(subjectName = it, registerSubject = name) }
    }
}
