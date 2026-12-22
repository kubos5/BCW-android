package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.DidacticContent
import com.bcw.classeviva.data.DidacticTeacher
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import java.time.LocalDate

/** Che cosa cercare su un argomento, fuori dal registro. */
enum class StudySearch(val title: String, val icon: String) {
    video("Video", "film"),
    exercises("Esercizi", "edit"),
    notes("Appunti", "fileText"),
}

/** Un argomento fatto a lezione dopo l'ultima prova. `isMentioned` = il testo della prova ne parla. */
data class StudyLesson(val lesson: Lesson, val isMentioned: Boolean)

/** Un file, un link o un testo condiviso da un docente della materia. */
data class StudyMaterial(val teacher: String, val folder: String, val content: DidacticContent, val isMentioned: Boolean)

/** "Cosa studiare" per una prova: lezioni, compiti e materiale dall'ultima prova della stessa materia. */
class StudyGuide(
    val test: AgendaEvent,
    /** L'argomento scritto nel testo della prova, se c'è. */
    val topic: String?,
    /** Il giorno dell'ultima prova della materia (escluso); `null` se prima non ce n'è una. */
    val previousTest: LocalDate?,
    val from: LocalDate,
    val lessons: List<StudyLesson>,
    val homework: List<AgendaEvent>,
    val materials: List<StudyMaterial>,
    /** Voti già presi su argomenti simili. */
    val grades: List<Grade>,
    /** Le parole da cercare per trovare altro materiale (`StudySearch`): vengono dal registro. */
    val searches: List<String>,
) {
    companion object {
        private const val MAX_MATERIALS = 12
        private const val MAX_SEARCHES = 4

        fun sameSubject(event: AgendaEvent, id: Long?, name: String?): Boolean =
            if (event.subjectId != null && id != null) event.subjectId == id else name != null && event.subjectName.equals(name, ignoreCase = true)

        /** L'ultima prova della materia prima di questa: dall'agenda o, se lì non c'è, l'ultimo voto scritto. */
        fun previousTest(test: AgendaEvent, agenda: List<AgendaEvent>, grades: List<Grade>): LocalDate? {
            val inAgenda = agenda.filter { it.id != test.id && it.isActiveTest && it.day.isBefore(test.day) && sameSubject(it, test.subjectId, test.subjectName) }.maxOfOrNull { it.day }
            val graded = grades.filter { it.code == "GRV0" && !it.canceled && it.subjectId == test.subjectId && it.date.isBefore(test.day.minusDays(6)) }.maxOfOrNull { it.date }
            return listOfNotNull(inAgenda, graded).maxOrNull()
        }

        /** Da quando servono le lezioni: il giorno dopo l'ultima prova, o al massimo tre mesi. */
        fun start(test: AgendaEvent, previous: LocalDate?, yearStart: LocalDate): LocalDate =
            maxOf(previous?.plusDays(1) ?: yearStart, yearStart, test.day.minusDays(92))

        fun build(
            test: AgendaEvent, agenda: List<AgendaEvent>, lessons: List<Lesson>, didactics: List<DidacticTeacher>,
            grades: List<Grade>, subjects: List<Subject>, yearStart: LocalDate, similar: Set<Long> = emptySet(),
        ): StudyGuide {
            val previous = previousTest(test, agenda, grades)
            val from = start(test, previous, yearStart)
            val topic = TestTopic.of(test.notes)
            fun mentioned(text: String) = topic != null && TestTopic.commonStems(topic, text) > 0

            // Più ore di seguito hanno spesso lo stesso argomento, scritto due volte.
            val seen = HashSet<String>()
            val own = lessons.filter {
                !it.date.isBefore(from) && it.date.isBefore(test.day) && it.subjectId == test.subjectId && TestTopic.isStudyTopic(it.topic)
            }.sortedWith(compareByDescending<Lesson> { it.date }.thenBy { it.hour }).filter { seen.add(words(it.topic).joinToString(" ")) }
                .map { StudyLesson(it, mentioned(it.topic)) }

            val homework = agenda.filter {
                it.kind == AgendaKind.homework && !it.day.isBefore(from) && !it.day.isAfter(test.day) && sameSubject(it, test.subjectId, test.subjectName)
            }.sortedByDescending { it.day }

            val teachers = (subjects.firstOrNull { it.id == test.subjectId }?.teachers.orEmpty() + test.authorName).filter { it.isNotBlank() }.map(::personKey).toSet()
            // Un docente con più materie mette tutto insieme: senza un argomento in comune contano le date.
            // e si lascia fuori ciò che nomina un'altra delle sue ("Fisica: termodinamica" per matematica).
            val names = SchoolSubjects(subjects)
            fun isOther(text: String) = names.mentions(ruleText(text)).let { found -> found.isNotEmpty() && found.none { m -> m.subjects.any { it.id == test.subjectId } } }
            val materials = didactics.filter { personKey(it.name) in teachers }.flatMap { teacher ->
                teacher.folders.flatMap { folder ->
                    folder.contents.map { StudyMaterial(teacher.name, folder.name, it, mentioned("${it.name.replace('_', ' ')} ${folder.name}") || own.any { l -> TestTopic.commonStems(l.lesson.topic, it.name.replace('_', ' ')) > 0 }) }
                }
            }.filter { m -> m.isMentioned || !isOther("${m.content.name.replace('_', ' ')} ${m.folder}") && m.content.sharedAt?.toLocalDate()?.let { !it.isBefore(from.minusDays(7)) && !it.isAfter(test.day) } == true }
                .sortedWith(compareByDescending<StudyMaterial> { it.isMentioned }.thenByDescending { it.content.sharedAt }).take(MAX_MATERIALS)

            return StudyGuide(test, topic, previous, from, own, homework, materials, similarGrades(test, grades, similar).take(4), searches(test, topic, own))
        }

        /** I voti già presi su argomenti simili: con una parola in comune, o indicati dal modello (`suggested`). */
        fun similarGrades(test: AgendaEvent, grades: List<Grade>, suggested: Set<Long> = emptySet()): List<Grade> {
            val topic = TestTopic.of(test.notes) ?: return emptyList()
            return grades.filter { g ->
                g.subjectId == test.subjectId && !g.canceled && g.value != null && g.date.isBefore(test.day) &&
                    (g.id in suggested || listOfNotNull(g.notes, g.skillDescription).any { TestTopic.commonStems(topic, it) > 0 })
            }.sortedByDescending { it.date }
        }

        private fun personKey(name: String) = words(name).sorted().joinToString(" ")

        private fun searches(test: AgendaEvent, topic: String?, lessons: List<StudyLesson>): List<String> {
            val subject = test.subjectName?.let(SubjectNames::inSentence).orEmpty()
            val out = mutableListOf<String>()
            fun add(text: String) {
                // Lo stesso argomento detto due volte ("Logaritmi" e "Proprietà dei logaritmi") basta una volta sola, se è identico.
                val stems = topicWords(text).map(::stem).toSet()
                if (stems.isEmpty() || out.any { o -> topicWords(o).map(::stem).toSet().let { it.containsAll(stems) } }) return
                out += if (subject.isNotEmpty() && !words(text).containsAll(words(subject))) "$text $subject" else text
            }
            if (topic != null && TestTopic.isSearchable(topic)) add(topic)
            for (l in lessons.sortedByDescending { it.isMentioned }) {
                if (out.size >= MAX_SEARCHES) break
                TestTopic.ofLesson(l.lesson.topic)?.let(::add)
            }
            return out
        }

        /** Le materie in cui ci si esercita: nelle altre servono domande, non esercizi. */
        private val exercises = Regex("\\b(?:matematic|fisic|chimic|algebr|geometri|statistic|informatic|latin|grec|ingles|frances|tedesc|spagnol|economi|ragioneri|elettr|meccanic|topografi|disegn)")

        /** L'indirizzo di una ricerca, mai quello di una pagina o di un video: BCW non può sapere se esiste. */
        fun searchURL(search: String, kind: StudySearch): String {
            fun url(base: String, text: String) = base + java.net.URLEncoder.encode(text, "UTF-8")
            return when (kind) {
                StudySearch.video -> url("https://www.youtube.com/results?search_query=", "$search spiegazione")
                StudySearch.exercises -> url("https://www.google.com/search?q=", if (exercises.containsMatchIn(ruleText(search))) "$search esercizi svolti" else "$search domande e risposte verifica")
                StudySearch.notes -> url("https://www.google.com/search?q=", "$search riassunto schema pdf")
            }
        }
    }
}
