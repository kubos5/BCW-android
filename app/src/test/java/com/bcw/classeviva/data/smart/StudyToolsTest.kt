package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AverageMode
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.GradeBook
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.util.Dates
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Argomenti delle prove, riassunto della giornata, piano di studio e previsione della media. */
class StudyToolsTest {
    private val monday = LocalDate.of(2027, 1, 11)

    @Before fun clock() { Dates.clock = { monday.atTime(16, 0) } }
    @After fun restore() { Dates.clock = { java.time.LocalDateTime.now() } }

    private var nextId = 1L
    private fun event(kind: AgendaKind, day: LocalDate, subject: String?, notes: String = "Verifica", id: Long = nextId++) = AgendaEvent(
        id, "AGNT", day.atTime(8, 0), day.atTime(9, 0), false, notes, "Rossi Giorgio", null, subject?.hashCode()?.toLong(), subject, null, kind,
    )
    private fun test(day: LocalDate, subject: String, notes: String = "Verifica scritta") = event(AgendaKind.test, day, subject, notes)

    @Test
    fun topics() {
        val cases = mapOf(
            "Verifica scritta: il DNA e la sintesi proteica" to "Il DNA e la sintesi proteica",
            "Compito in classe di matematica sui logaritmi" to "Logaritmi",
            "Verifica di matematica" to null,
            "Verifica di storia sulla guerra dei Trent'anni alla terza ora" to "Guerra dei Trent'anni",
            "Verifica di fisica (dinamica), portare la calcolatrice" to "Dinamica",
            "Verifica di italiano. Argomenti: Petrarca e il Canzoniere" to "Petrarca e il Canzoniere",
            "Test di inglese unit 4 and 5" to "Unit 4 and 5",
            "Verifica di storia dell'arte: Giotto" to "Giotto",
            "Verifica di matematica il 20 gennaio sulle equazioni esponenziali" to "Equazioni esponenziali",
            "Interrogazione di filosofia per tutti" to null,
            "Verifica orale su Kant" to "Kant",
            "Verifica scritta" to null,
            "Verifica di latino: versione da Cesare" to "Versione da Cesare",
            "VERIFICA SCRITTA DI CHIMICA SULLA STECHIOMETRIA" to "STECHIOMETRIA",
            "Prova comune di matematica (disequazioni e parabola) dalle 8 alle 10" to "Disequazioni e parabola",
            "Verifica scienze: apparato digerente ed escretore" to "Apparato digerente ed escretore",
            "Lunedì verifica di geografia sull'Asia orientale" to "Asia orientale",
            "Test sui verbi irregolari" to "Verbi irregolari",
            "Interrogazioni programmate (gruppo 2)" to null,
            "Verifica di diritto: art. 1-12 della Costituzione" to "Art. 1-12 della Costituzione",
            "Compito in classe di italiano: analisi del testo e tema argomentativo" to "Analisi del testo e tema argomentativo",
            "Verifica di informatica in laboratorio su array e cicli" to "Array e cicli",
        )
        val wrong = cases.filter { (notes, expected) -> TestTopic.of(notes) != expected }.map { (notes, expected) -> "$notes → ${TestTopic.of(notes)} (atteso $expected)" }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
        assertTrue(!TestTopic.isSearchable("Capitolo 3 e 4"))
        assertTrue(TestTopic.isSearchable("Equazioni esponenziali"))
        assertEquals("Logaritmi", TestTopic.ofLesson("Introduzione ai logaritmi, esercizi pag. 34 n. 5"))
        assertEquals("Equazioni logaritmiche", TestTopic.ofLesson("Spiegazione: equazioni logaritmiche. Correzione compiti."))
        assertNull(TestTopic.ofLesson("Verifica scritta di matematica"))
        assertNull(TestTopic.ofLesson("Supplenza"))
    }

    @Test
    fun subjectNames() {
        assertEquals("Inglese", SubjectNames.short("Lingua e cultura straniera (inglese)"))
        assertEquals("Italiano", SubjectNames.short("Lingua e letteratura italiana"))
        assertEquals("Educazione fisica", SubjectNames.short("Scienze motorie e sportive"))
        assertEquals("Scienze", SubjectNames.short("Scienze naturali"))
        assertEquals("storia dell'arte", SubjectNames.inSentence("Storia dell'arte"))
        assertEquals("TPSIT", SubjectNames.inSentence("Tecnologie e progettazione di sistemi informatici"))
        assertEquals("topografia", SubjectNames.inSentence("Topografia"))
        assertEquals("Arte", SubjectNames.short("DISEGNO E STORIA DELL'ARTE"))
        assertEquals("Arte", SubjectNames.short("Arte"), "Un nome già corto resta com'è")
        assertEquals("matematica o fisica", SubjectNames.inSentence("Matematica o Fisica"))
    }

    private fun subject(id: Long, name: String, chosen: String = name) = Subject(id, chosen, id, emptyList(), registerName = name)

    @Test
    fun subjectProposals() {
        val list = listOf(
            subject(1, "Lingua e letteratura italiana"), subject(2, "Matematica"), subject(3, "Scienze motorie e sportive"),
            subject(4, "Scienze naturali"), subject(5, "Scienze integrate (biologia)"), subject(6, "Disegno e storia dell'arte", "Disegno"), subject(7, "Tecniche di comunicazione e relazione"),
        )
        assertEquals(
            mapOf(1L to "Italiano", 3L to "Educazione fisica", 7L to "Comunicazione"), SubjectNames.proposals(list, mapOf(7L to "Comunicazione")),
            "Due materie non finiscono con lo stesso nome, e quelle già rinominate restano come sono",
        )
        assertEquals(setOf(1L, 3L), SubjectNames.proposals(list, mapOf(7L to "Matematica")).keys, "Nemmeno con quello di un'altra materia")
    }

    @Test
    fun chosenNames() {
        val naming = SubjectNaming(mapOf("lingua e letteratura italiana" to "Italiano"))
        assertEquals("Italiano", naming.of("LINGUA E LETTERATURA ITALIANA"))
        assertEquals("Storia", naming.of("Storia"))
        val s = naming.subjects(listOf(subject(1, "Lingua e letteratura italiana"))).single()
        assertEquals("Italiano" to "Lingua e letteratura italiana", s.name to s.registerName)
        val e = naming.agenda(listOf(test(monday, "Lingua e letteratura italiana"), test(monday, "Storia")))
        assertEquals(listOf("Italiano" to "Lingua e letteratura italiana", "Storia" to null), e.map { it.subjectName to it.registerSubject })
    }

    @Test
    fun eventPhrases() {
        val cases = mapOf(
            "ASSEMBLEA ISTITUTO" to "un'assemblea di istituto",
            "Assemblea d'istituto dalle ore 10" to "un'assemblea di istituto",
            "USCITA DIDATTICA AL MUSEO EGIZIO" to "un'uscita didattica al museo egizio",
            "Uscita didattica a Torino, ritrovo ore 7:30" to "un'uscita didattica a Torino",
            "Incontro con la Polizia postale in Aula Magna alle 11" to "un incontro con la Polizia postale in Aula Magna",
            "Scrutini primo quadrimestre" to "gli scrutini",
            "Sciopero" to "uno sciopero",
            "Prova di evacuazione" to "una prova di evacuazione",
            "Autore in biblioteca" to null,
        )
        val wrong = cases.filter { (notes, expected) -> EventPhrase.of(notes)?.text != expected }.map { (notes, expected) -> "$notes → ${EventPhrase.of(notes)?.text} (atteso $expected)" }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
        assertTrue(EventPhrase("gli scrutini").isPlural)
        // Le parole di un modello valgono solo se ci sono anche nell'evento.
        assertEquals("un autore in biblioteca", EventPhrase.checked("un autore in biblioteca", "AUTORE IN BIBLIOTECA")?.text)
        assertNull(EventPhrase.checked("un incontro con un famoso scrittore", "AUTORE IN BIBLIOTECA"))
        assertNull(EventPhrase.checked("un autore in biblioteca alle 12", "Autore in biblioteca alle 10"), "Un'ora inventata")
        assertEquals("un autore in biblioteca", EventPhrase.checked("Domani c'è un autore in biblioteca alle ore 10", "Autore in biblioteca ore 10")?.text, "L'inizio e l'ora li aggiunge BCW")
        assertNull(EventPhrase.checked("0", "Autore in biblioteca"))
        assertNull(EventPhrase.checked("Domani ci sarà un autore in biblioteca", "Autore in biblioteca"))
    }

    @Test
    fun summaryOfTomorrow() {
        val day = monday.plusDays(1)
        val entries = listOf(
            TimetableEntry(id = "A", weekday = 2, start = 480, end = 540, title = "Italiano"),
            TimetableEntry(id = "B", weekday = 2, start = 600, end = 660, title = "Matematica"),
        )
        val list = DaySummary.sentences(DayFacts(
            day, monday.atTime(16, 0), entries = entries,
            events = listOf(test(day, "Matematica", "Verifica di matematica sui logaritmi"), event(AgendaKind.homework, day, "Lingua e cultura latina", "Versione")),
            nextTests = listOf(test(monday.plusDays(3), "Storia")),
        ))
        assertEquals(listOf(
            "Domani c'è la verifica di matematica alle 10:00: logaritmi.",
            "Resta il compito di latino.",
            "Giovedì c'è la verifica di storia.",
        ), list)
    }

    /** Solo eventi, verifiche, compiti e voti, con parole di tutti i giorni. */
    @Test
    fun summaryOfEvents() {
        val day = monday.plusDays(1)
        val now = monday.atTime(16, 0)
        fun school(notes: String) = event(AgendaKind.event, day, null, notes)
        fun told(vararg events: AgendaEvent, phrases: Map<Long, EventPhrase> = emptyMap()) = DaySummary.sentences(DayFacts(day, now, events = events.toList(), phrases = phrases))
        assertEquals(listOf("Domani c'è un'assemblea di istituto alle 8:00."), told(school("ASSEMBLEA ISTITUTO")))
        assertEquals(listOf("Domani c'è un'assemblea di istituto."), told(school("ASSEMBLEA ISTITUTO").copy(isFullDay = true)))
        assertEquals(listOf("Domani c'è la verifica di storia.", "C'è anche un'assemblea di classe alle 8:00."), told(test(day, "Storia"), school("Assemblea di classe")))
        assertEquals(listOf("Domani c'è la correzione della verifica di storia alle 8:00."), told(event(AgendaKind.event, day, "Storia", "Correzione della verifica")))
        val author = school("AUTORE IN BIBLIOTECA").copy(isFullDay = true)
        assertTrue(told(author).isEmpty(), "Un evento che non si sa raccontare non si cita alla lettera")
        assertEquals(listOf("Domani c'è un autore in biblioteca."), told(author, phrases = mapOf(author.id to EventPhrase("un autore in biblioteca"))))
        assertEquals(listOf("Per domani resta il compito di latino."), told(event(AgendaKind.homework, day, "Lingua e cultura latina", "Versione")))
    }

    @Test
    fun summaryOfOtherDays() {
        val free = DaySummary.sentences(DayFacts(monday.plusDays(1), monday.atTime(16, 0), nextTests = listOf(test(monday.plusDays(3), "Storia"))))
        assertEquals(listOf("La prossima verifica è giovedì: storia."), free)
        val over = DaySummary.sentences(DayFacts(monday, monday.atTime(16, 0), entries = listOf(TimetableEntry(start = 480, end = 540, title = "Storia")), events = listOf(test(monday, "Storia"))))
        assertEquals(listOf("Oggi c'era la verifica di storia."), over)
        val past = DaySummary.sentences(DayFacts(monday.minusDays(3), monday.atTime(16, 0), grades = listOf(grade(8.0, monday.minusDays(3), "Matematica"))))
        assertEquals(listOf("Venerdì 8 è arrivato un voto: 8 di matematica."), past)
        assertTrue(DaySummary.sentences(DayFacts(monday.plusDays(1), monday.atTime(16, 0))).isEmpty())
        // Una prova annullata non si annuncia.
        val cancelled = test(monday.plusDays(1), "Storia").copy(smart = SmartInfo(AgendaKind.test, monday, change = EventChange.Cancelled))
        assertTrue(DaySummary.sentences(DayFacts(monday.plusDays(1), monday.atTime(16, 0), events = listOf(cancelled))).isEmpty())
    }

    @Test
    fun planSpreadsTheWork() {
        val tests = listOf(test(monday.plusDays(7), "Matematica"), test(monday.plusDays(8), "Storia"), test(monday.plusDays(9), "Scienze"))
        val plan = StudyPlanner.plan(tests, monday)
        for (t in tests) {
            val own = plan.sessions.filter { it.test.id == t.id }
            assertEquals(3, own.size)
            assertEquals(own.map { it.day }.distinct().size, own.size, "Una sessione al giorno per prova")
            assertTrue(own.all { it.day.isBefore(t.day) && !it.day.isBefore(monday) })
            assertEquals(StudyStep.review, own.last().step)
        }
        assertTrue(plan.byDay.values.all { it.size <= 2 }, "Troppo in un giorno: ${plan.byDay.mapValues { it.value.size }}")
        assertEquals(1, plan.heavy.size)
        assertEquals(3, plan.heavy[0].tests.size)
        // Ripeterlo dà lo stesso piano.
        assertEquals(plan.sessions, StudyPlanner.plan(tests, monday).sessions)
    }

    @Test
    fun planFollowsWhatIsDone() {
        val t = test(monday.plusDays(4), "Matematica")
        val plan = StudyPlanner.plan(listOf(t), monday, done = mapOf(t.id to setOf(monday.minusDays(1), monday)))
        assertEquals(listOf(true, false), plan.sessions.map { it.isDone })
        assertEquals(3, plan.sessions[0].total)
        assertEquals(1, plan.sessions.count { !it.isDone })
        // Il giorno prima resta comunque un ripasso, e i giorni liberi si saltano.
        val tomorrow = test(monday.plusDays(1), "Storia")
        assertEquals(listOf(monday), StudyPlanner.plan(listOf(tomorrow), monday).sessions.map { it.day })
        val rest = StudyPlanner.plan(listOf(test(monday.plusDays(8), "Storia")), monday, daysOff = setOf(6, 7))
        assertTrue(rest.sessions.none { it.day.dayOfWeek.value >= 6 })
        assertEquals(3, rest.sessions.size)
    }

    private fun grade(value: Double, day: LocalDate, subject: String = "Matematica", period: Int = 1) = Grade(
        nextId++, subject.hashCode().toLong(), subject, "GRV0", day, value, com.bcw.classeviva.util.GradeFormat.short(value), null, "green", false, false, period, "", null, null, false, null, null,
    )

    @Test
    fun forecast() {
        assertNull(AverageForecast.subject(listOf(grade(7.0, monday), grade(7.0, monday)), 1, false))
        val steady = assertNotNull(AverageForecast.subject(List(6) { grade(7.0, monday.plusDays(it.toLong())) }, 2, false))
        assertEquals(7.0, steady.expected, 0.01)
        assertEquals(0, steady.direction)
        assertTrue(steady.low < 7 && steady.high > 7 && steady.high - steady.low < 0.8, "$steady")
        val rising = assertNotNull(AverageForecast.subject(listOf(5.0, 5.5, 6.0, 7.0, 7.5, 8.0).mapIndexed { i, v -> grade(v, monday.plusDays(i.toLong())) }, 2, false))
        assertEquals(1, rising.direction)
        // Voti molto diversi: un intervallo più largo.
        val wild = assertNotNull(AverageForecast.subject(listOf(4.0, 9.0, 5.0, 9.5, 4.0, 9.0).mapIndexed { i, v -> grade(v, monday.plusDays(i.toLong())) }, 2, false))
        assertTrue(wild.high - wild.low > steady.high - steady.low)
        val book = GradeBook(List(5) { grade(7.0, monday.plusDays(it.toLong())) } + List(4) { grade(9.0, monday.plusDays(it.toLong()), "Storia") }, emptyList(), AverageMode.subjectAverages)
        val overall = assertNotNull(AverageForecast.overall(book, null, mapOf("Matematica".hashCode().toLong() to 1, "Storia".hashCode().toLong() to 1)))
        assertEquals(8.0, overall.expected, 0.01)
        assertEquals(2, overall.newGrades)
        assertNull(AverageForecast.overall(book, null, emptyMap()))
    }

    /** L'intervallo promette circa 8 volte su 10: si controlla con studenti inventati di ogni tipo. */
    @Test
    fun forecastIsHonest() {
        val random = Random(42)
        var inside = 0
        var width = 0.0
        val trials = 4000
        repeat(trials) {
            val level = 5.0 + random.nextDouble() * 4
            val sd = 0.4 + random.nextDouble() * 1.1
            val drift = random.nextGaussian() * 0.06
            val known = 3 + random.nextInt(8)
            val future = 1 + random.nextInt(4)
            val values = List(known + future) { i -> (Math.round((level + drift * i + random.nextGaussian() * sd) * 4) / 4.0).coerceIn(1.0, 10.0) }
            val f = AverageForecast.subject(values.take(known).mapIndexed { i, v -> grade(v, monday.plusDays(i.toLong())) }, future, false)!!
            if (values.average() in f.low..f.high) inside += 1
            width += f.high - f.low
        }
        val share = inside.toDouble() / trials
        println("Previsione: dentro l'intervallo $share, ampiezza media ${width / trials}")
        assertTrue(share in 0.76..0.90, "Dentro l'intervallo: $share")
    }

    @Test
    fun ricerche() {
        fun query(text: String, kind: StudySearch) = java.net.URLDecoder.decode(StudyGuide.searchURL(text, kind).substringAfterLast('='), "UTF-8")
        assertEquals("proprietà dei logaritmi matematica spiegazione", query("proprietà dei logaritmi matematica", StudySearch.video))
        assertEquals("proprietà dei logaritmi matematica esercizi svolti", query("proprietà dei logaritmi matematica", StudySearch.exercises))
        // In storia non ci sono esercizi svolti: servono domande.
        assertEquals("guerra dei Trent'anni storia domande e risposte verifica", query("guerra dei Trent'anni storia", StudySearch.exercises))
        assertEquals("guerra dei Trent'anni storia riassunto schema pdf", query("guerra dei Trent'anni storia", StudySearch.notes))
    }
}
