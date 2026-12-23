package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.smart.SchoolSubjects
import com.bcw.classeviva.data.smart.words
import com.bcw.classeviva.util.Dates
import java.time.LocalDate
import kotlin.math.pow

/**
 * La materia effettiva di ogni ora, prima di ricavarne l'orario (4.2, richiesta dell'utente). Una supplenza o un'attività
 * di tutti (educazione civica, orientamento, sorveglianza…) si registra nell'ora di un docente che di solito insegna altro:
 * qui quell'ora torna alla materia del suo docente. Di chi è l'ora lo dice chi ci insegna di solito la propria materia; le
 * attività di tutti si riconoscono dal nome e da come si usano: le registrano in tanti e nessuno ne fa la sua materia. Una
 * di queste resta nell'orario solo se quel docente non insegna altro e l'ora non è di nessun altro.
 */
object EffectiveSubjects {
    /** Le settimane recenti contano di più, come in `generateEntries`. */
    private const val HALF_LIFE_WEEKS = 4.0
    /** Un'attività di tutti conta meno di una lezione vera per dire di chi è l'ora. */
    private const val SHARED_WEIGHT = 0.5
    /** Sotto questa parte delle settimane una materia capitata a quell'ora è un caso, non la materia dell'ora. */
    private const val CHANCE = 0.2
    /** Da quanti docenti in su una materia può essere un'attività di tutti, e quanta parte al massimo ne fanno i primi due. */
    private const val MANY_TEACHERS = 4
    private const val FEW_HANDS = 0.6

    private class Owner {
        /** Quanto ha insegnato a quest'ora ognuna delle sue materie. */
        val own = LinkedHashMap<String, Double>()
        var shared = 0.0
        val total: Double get() = own.values.sum() + shared
        val score: Double get() = own.values.sum() + shared * SHARED_WEIGHT
    }

    fun resolve(lessons: List<Lesson>, subjects: List<Subject> = emptyList(), today: LocalDate = Dates.today()): List<Lesson> {
        val everyone = sharedSubjects(lessons, subjects)
        // In una supplenza la materia registrata può essere quella del supplente.
        val (doubtful, sure) = lessons.partition { lessonKey(it) in everyone || SchoolSubjects.isCover(it.type) }
        if (doubtful.isEmpty()) return lessons

        val examples = sure.associateBy(::lessonKey)
        val slots = HashMap<Pair<Int, Int>, LinkedHashMap<Set<String>, Owner>>()
        val taught = HashMap<Set<String>, LinkedHashMap<String, Double>>()
        val names = HashMap<Set<String>, String>()
        fun weight(l: Lesson) = 0.5.pow(maxOf(0L, Dates.daysBetween(l.date, today)) / 7.0 / HALF_LIFE_WEEKS)
        fun owners(l: Lesson, hour: Int) = slots.getOrPut(Weekday.of(l.date) to hour) { LinkedHashMap() }
        for (l in sure) {
            val teacher = teacher(l)
            names[teacher] = l.authorName
            taught.getOrPut(teacher) { LinkedHashMap() }.merge(lessonKey(l), weight(l), Double::plus)
            for (hour in hours(l)) owners(l, hour).getOrPut(teacher) { Owner() }.own.merge(lessonKey(l), weight(l), Double::plus)
        }
        for (l in doubtful) {
            names.putIfAbsent(teacher(l), l.authorName)
            for (hour in hours(l)) owners(l, hour).getOrPut(teacher(l)) { Owner() }.shared += weight(l)
        }

        val register by lazy { SchoolSubjects(subjects) }
        /** La materia di un docente nelle altre ore, o secondo il registro. */
        fun elsewhere(teacher: Set<String>): Pair<Long?, String>? {
            if (teacher.isEmpty()) return null
            taught[teacher]?.maxByOrNull { it.value }?.let { return examples.getValue(it.key).subject }
            val known = register.own(register.byTeacher(names.getValue(teacher))).firstOrNull { !SchoolSubjects.isShared(it.registerName) }
            return known?.let { it.id to it.name }
        }
        /** Di chi è un'ora e che materia è: prima chi ce l'ha davvero, poi la materia che il docente insegna altrove. */
        val decided = HashMap<Pair<Int, Int>, Pair<String, Pair<Long?, String>>?>()
        fun decide(slot: Pair<Int, Int>) = decided.getOrPut(slot) {
            val owners = slots.getValue(slot)
            val total = owners.values.sumOf { it.total }
            fun best(among: Map<Set<String>, Owner>) = among.maxByOrNull { it.value.score }?.let { (teacher, owner) ->
                names.getValue(teacher) to examples.getValue(owner.own.maxBy { it.value }.key).subject
            }
            best(owners.filterValues { it.own.isNotEmpty() && it.own.values.sum() >= CHANCE * total })
                ?: owners.entries.sortedByDescending { it.value.score }.firstNotNullOfOrNull { (teacher, _) -> elsewhere(teacher)?.let { names.getValue(teacher) to it } }
                ?: best(owners.filterValues { it.own.isNotEmpty() })
        }

        val taken = sure.flatMapTo(HashSet()) { l -> hours(l).map { l.date to it } }
        return sure + doubtful.flatMap { l ->
            // Insieme a una lezione vera (sostegno, codocenza) l'ora ha già la sua materia.
            hours(l).filter { l.date to it !in taken }.mapNotNull { hour ->
                val piece = l.copy(hour = hour, duration = 1.0)
                val slot = Weekday.of(l.date) to hour
                // Se quell'ora si è sempre fatta in supplenza, la materia registrata è l'unica che si conosce.
                if (lessonKey(l) !in everyone && slots.getValue(slot).values.none { it.own.isNotEmpty() }) return@mapNotNull piece
                val (author, subject) = decide(slot) ?: return@mapNotNull piece
                piece.copy(authorName = author, subjectId = subject.first, subjectName = subject.second)
            }
        }
    }

    /** Le materie che non sono di nessuno, per nome o perché le registrano in tanti che di solito insegnano altro. */
    internal fun sharedSubjects(lessons: List<Lesson>, subjects: List<Subject>): Set<String> {
        val registerNames = subjects.associate { it.id to it.registerName }
        val counts = lessons.filterNot { SchoolSubjects.isCover(it.type) }.groupBy(::teacher).mapValues { (_, list) -> list.groupingBy(::lessonKey).eachCount() }
        val main = counts.mapValues { (_, own) -> own.maxBy { it.value }.key }
        return lessons.groupBy(::lessonKey).filter { (key, list) ->
            val name = registerNames[list[0].subjectId] ?: list[0].subjectName
            if (SchoolSubjects.isShared(name) || SchoolSubjects.isShared(list[0].subjectName)) return@filter true
            val byTeacher = counts.mapNotNull { (teacher, own) -> own[key]?.let { teacher to it } }.sortedByDescending { it.second }
            val total = byTeacher.sumOf { it.second }
            byTeacher.size >= MANY_TEACHERS && byTeacher.take(2).sumOf { it.second } < FEW_HANDS * total &&
                byTeacher.filter { main[it.first] == key }.sumOf { it.second } * 2 < total
        }.keys
    }

    private val Lesson.subject: Pair<Long?, String> get() = subjectId to subjectName
    private fun teacher(l: Lesson): Set<String> = words(l.authorName).toSet()
    private fun hours(l: Lesson): IntRange = if (l.hour <= 0) IntRange.EMPTY else l.hour until l.hour + maxOf(1L, Math.round(l.duration)).toInt()
}
