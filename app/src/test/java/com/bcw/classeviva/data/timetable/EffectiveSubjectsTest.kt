package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDate

/** L'orario generato usa sempre la materia del docente di quell'ora, non l'attività registrata al suo posto. Nomi inventati. */
class EffectiveSubjectsTest {
    private val monday = LocalDate.of(2026, 11, 30)
    private var nextId = 1L
    private val ids = HashMap<String, Long>()

    private fun lesson(week: Int, hour: Int, teacher: String, subject: String, day: Int = 0, type: String = "Lezione", hours: Double = 1.0) = Lesson(
        nextId++, monday.minusWeeks(week.toLong()).plusDays(day.toLong()), "LSF0", hour, hours, null, teacher, ids.getOrPut(subject) { 100L + ids.size }, subject, type, "",
    )

    private fun weeks(count: Int, hour: Int, teacher: String, subject: String, day: Int = 0) = (1..count).map { lesson(it, hour, teacher, subject, day) }

    /** Le materie dell'orario per giorno e ora ("1.2" = lunedì, seconda ora). */
    private fun timetable(lessons: List<Lesson>, subjects: List<Subject> = emptyList()): Map<String, String> =
        generateEntries(EffectiveSubjects.resolve(lessons, subjects, monday), GenerationSettings(480, 60, 6), monday).entries
            .groupBy { "${it.weekday}.${(it.start - 480) / 60 + 1}" }.mapValues { (_, list) -> list.map { it.title }.sorted().joinToString("+") }

    @Test
    fun ownSubjectAtThatHour() {
        // Lunedì alla prima il docente di matematica ha fatto educazione civica quattro volte su sei.
        val lessons = (1..6).map { lesson(it, 1, "Bianchi Anna", if (it <= 4) "Educazione civica" else "Matematica") } + weeks(6, 2, "Verdi Luca", "Storia")
        assertEquals(mapOf("1.1" to "Matematica", "1.2" to "Storia"), timetable(lessons))
    }

    @Test
    fun ownSubjectElsewhere() {
        // Sempre educazione civica a quell'ora, ma la docente nelle altre insegna italiano (e qualche volta storia).
        val lessons = weeks(6, 1, "Bianchi Anna", "Educazione civica") + weeks(6, 1, "Bianchi Anna", "Italiano", day = 1) + weeks(6, 2, "Bianchi Anna", "Italiano", day = 1) +
            weeks(6, 1, "Bianchi Anna", "Storia", day = 2)
        assertEquals("Italiano", timetable(lessons)["1.1"])
        // Senza altre lezioni nel periodo lo dice l'elenco delle materie del registro.
        val subjects = listOf(Subject(1, "Educazione civica", 0, listOf("Bianchi Anna")), Subject(2, "Fisica", 1, listOf("Bianchi Anna")))
        assertEquals(mapOf("1.1" to "Fisica"), timetable(weeks(6, 1, "Bianchi Anna", "Educazione civica"), subjects))
    }

    @Test
    fun replacedTeacher() {
        // La docente di storia è stata sostituita quattro volte su sei: due supplenze con la materia del supplente, due con civica.
        val lessons = listOf(5, 6).map { lesson(it, 3, "Verdi Luca", "Storia") } + listOf(1, 2).map { lesson(it, 3, "Neri Carlo", "Diritto", type = "Supplenza") } +
            listOf(3, 4).map { lesson(it, 3, "Neri Carlo", "Educazione civica") } + weeks(6, 1, "Neri Carlo", "Diritto", day = 1)
        val resolved = EffectiveSubjects.resolve(lessons, today = monday)
        assertEquals(mapOf("1.3" to "Storia", "2.1" to "Diritto"), timetable(lessons))
        assertEquals(setOf("Verdi Luca"), resolved.filter { it.subjectName == "Storia" }.map { it.authorName }.toSet())
    }

    @Test
    fun activityRecognizedByUse() {
        // "Settimana della memoria" non è in nessun elenco: la registrano cinque docenti che insegnano altro.
        val names = listOf("Italiano", "Matematica", "Inglese", "Scienze", "Arte")
        val regular = names.flatMapIndexed { i, s -> weeks(6, 1, "Docente $s", s, day = i).drop(3) }
        val common = names.flatMapIndexed { i, s -> weeks(3, 1, "Docente $s", "Settimana della memoria", day = i) }
        assertEquals(names.mapIndexed { i, s -> "${i + 1}.1" to s }.toMap(), timetable(regular + common))
        // Una materia vera resta sua anche se qualche supplente l'ha registrata.
        val math = weeks(6, 1, "Docente Matematica", "Matematica") + listOf("Italiano", "Inglese", "Arte").mapIndexed { i, s -> lesson(i + 1, 4, "Docente $s", "Matematica", day = 3) }
        assertEquals(emptySet<String>(), EffectiveSubjects.sharedSubjects(math + regular, emptyList()))
    }

    @Test
    fun untouched() {
        val lessons = weeks(6, 1, "Bianchi Anna", "Italiano") + weeks(6, 2, "Bianchi Anna", "Storia") + weeks(6, 3, "Verdi Luca", "Religione")
        assertSame("Senza attività di tutti le lezioni restano come sono", lessons, EffectiveSubjects.resolve(lessons, today = monday))
        // Un docente che ha solo educazione civica, in un'ora che non è di nessun altro.
        assertEquals(mapOf("1.1" to "Educazione civica"), timetable(weeks(6, 1, "Neri Carlo", "Educazione civica")))
        // Il sostegno insieme alla lezione non aggiunge una materia; con una lezione di due ore resta la prima, l'altra è della sua materia.
        val support = weeks(6, 1, "Bianchi Anna", "Italiano") + (1..6).map { lesson(it, 1, "Gialli Eva", "Sostegno") }
        assertEquals(mapOf("1.1" to "Italiano"), timetable(support))
        val long = weeks(6, 1, "Bianchi Anna", "Italiano") + weeks(2, 2, "Bianchi Anna", "Italiano") + (3..6).map { lesson(it, 2, "Bianchi Anna", "Educazione civica", hours = 2.0) }
        assertEquals(mapOf("1.1" to "Italiano", "1.2" to "Italiano", "1.3" to "Italiano"), timetable(long))
    }

    @Test
    fun onlySubstitutions() {
        // Un'ora sempre fatta in supplenza: la materia registrata è l'unica che si conosce.
        assertEquals(mapOf("1.1" to "Latino"), timetable((1..6).map { lesson(it, 1, "Neri Carlo", "Latino", type = "Supplenza") }))
    }
}
