package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.parseAgendaEvent
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.data.timetable.matchTests
import com.bcw.classeviva.ui.components.SmartSample
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** L'agenda letta da BCW: materie ricavate, prove spostate, giorni sbagliati e correzioni dell'utente. */
class SmartAgendaTest {
    private val italian = Subject(101, "Italiano", 1, listOf("Bianchi Laura"))
    private val latin = Subject(102, "Lingua e cultura latina", 2, listOf("Bianchi Laura"))
    private val math = Subject(103, "Matematica", 3, listOf("Rossi Giorgio"))
    private val history = Subject(106, "Storia", 4, listOf("Verdi Andrea"))
    private val art = Subject(109, "Disegno e storia dell'arte", 5, listOf("Moretti Paolo"))
    private val pe = Subject(110, "Scienze motorie e sportive", 6, listOf("Conti Marco"))
    private val subjects = listOf(italian, latin, math, history, art, pe)

    private val today = LocalDate.of(2027, 1, 11) // lunedì
    private fun day(d: Int, m: Int = 1) = LocalDate.of(2027, m, d)

    /** Orario: lunedì mate, ita, storia · martedì ita, latino, arte · mercoledì mate, mate, storia · giovedì latino, ed. fisica · venerdì arte, mate. */
    private val week = mapOf(
        1 to listOf(math, italian, history), 2 to listOf(italian, latin, art), 3 to listOf(math, math, history), 4 to listOf(latin, pe), 5 to listOf(art, math),
    )
    private fun entries(d: LocalDate): List<TimetableEntry> = week[Weekday.of(d)].orEmpty().mapIndexed { i, s ->
        TimetableEntry(id = "${Weekday.of(d)}-$i", weekday = Weekday.of(d), start = 480 + i * 60, end = 540 + i * 60, title = s.name, subjectId = s.id)
    }

    private fun event(id: Long, d: LocalDate, text: String, subject: Subject? = null, author: String = "", code: String = "AGNT", hour: Int? = null) = parseAgendaEvent(buildJsonObject {
        put("evtId", JsonPrimitive(id)); put("evtCode", JsonPrimitive(code)); put("evtDatetimeBegin", JsonPrimitive("${d}T${"%02d".format(hour ?: 0)}:00:00"))
        put("isFullDay", JsonPrimitive(hour == null)); put("notes", JsonPrimitive(text)); put("authorName", JsonPrimitive(author.uppercase()))
        if (subject != null) { put("subjectId", JsonPrimitive(subject.id)); put("subjectDesc", JsonPrimitive(subject.name.uppercase())) }
    })

    private fun read(vararg events: AgendaEvent, corrections: Map<Long, EventCorrection> = emptyMap(), guesses: Map<Long, AgendaKind> = emptyMap(), timetable: Boolean = true) =
        SmartAgenda.read(events.toList(), SmartContext(today, subjects, if (timetable) ::entries else { _ -> emptyList() }, corrections = corrections, guesses = guesses)).associateBy { it.id }

    @Test
    fun `la materia dal testo, dal docente o dall'orario`() {
        val list = read(
            event(1, day(13), "Verifica scritta", author = "Rossi Giorgio"),
            event(2, day(18), "Verifica di storia", author = "Rossi Giorgio"),
            // La docente ha due materie: martedì ha italiano e latino, giovedì solo latino.
            event(3, day(14), "Compito in classe", author = "Bianchi Laura"),
            event(4, day(12), "Compito in classe", author = "Bianchi Laura", hour = 9),
            event(5, day(12), "Compito in classe", author = "Bianchi Laura"),
            event(6, day(12), "Verifica di storia dell'arte sul Rinascimento"),
            event(7, day(14), "Verifica ed. fisica"),
            event(8, day(12), "Assemblea di classe", author = "Rossi Giorgio"),
            event(9, day(19), "Interrogazione su Cicerone, latino", author = "Bianchi Laura"),
        )
        assertEquals("Matematica", list[1]!!.subjectName)
        assertEquals("Storia", list[2]!!.subjectName)
        assertEquals(latin.id, list[3]!!.subjectId)
        assertEquals(latin.id, list[4]!!.subjectId)
        assertNull(list[5]!!.subjectName)
        assertEquals("Italiano o Latino", list[5]!!.title)
        assertEquals(art.id, list[6]!!.subjectId)
        assertEquals(pe.id, list[7]!!.subjectId)
        assertNull(list[8]!!.subjectName)
        assertEquals(latin.id, list[9]!!.subjectId)
        assertEquals(true, list[1]!!.smart!!.subjectInferred)
    }

    @Test
    fun `mai il nome del docente al posto della materia`() {
        val civics = Subject(120, "Educazione civica", 9, listOf("Rossi Giorgio", "Bianchi Laura"))
        val physics = Subject(104, "Fisica", 10, listOf("Rossi Giorgio"))
        fun title(event: AgendaEvent, subjects: List<Subject>, lessons: List<Lesson> = emptyList(), correction: EventCorrection? = null): String = SmartAgenda.read(
            listOf(event), SmartContext(today, subjects, corrections = correction?.let { mapOf(event.id to it) } ?: emptyMap(), lessons = { lessons }),
        )[0].title
        val pages = event(1, day(13), "Studiare da pag 141 a pag 146\nPag 158 ex 34,37,43", author = "Rossi Giorgio")
        // Educazione civica ce l'hanno in tanti: conta solo se il testo la nomina.
        assertEquals("Matematica", title(pages, listOf(math, civics)))
        assertEquals("Educazione civica", title(event(2, day(13), "Educazione civica: leggere pag. 30", author = "Rossi Giorgio"), listOf(math, civics)))
        // Con due materie vere e nessun indizio si mostrano tutte e due, finché l'utente non sceglie.
        assertEquals("Matematica o Fisica", title(pages, listOf(math, physics, civics)))
        assertEquals("Fisica", title(pages, listOf(math, physics, civics), correction = EventCorrection(subjectId = physics.id)))
        // "Geometria" è matematica, e ciò di cui si è parlato a lezione dice il resto.
        assertEquals("Matematica", title(event(3, day(13), "Geometria Pag 155 ex 15,16", author = "Rossi Giorgio"), listOf(math, physics)))
        val lessons = listOf(lesson(italian, "Subordinate temporali e causali"), lesson(latin, "Il participio"))
        assertEquals("Italiano", title(event(4, day(13), "Grammatica: subordinate temporali es. 37 p. 645", author = "Bianchi Laura"), listOf(italian, latin), lessons))
        // Un secondo nome scritto solo da una parte, o un docente che il registro non elenca tra quelli delle materie.
        assertEquals("Matematica", title(event(5, day(13), "Es. 3 pag. 4", author = "Rossi Giorgio Maria"), listOf(math)))
        val signed = List(2) { lesson(history, "Napoleone", author = "Neri Piero") }
        assertEquals("Storia", title(event(6, day(13), "Studiare pag. 90", author = "Neri Piero"), listOf(history), signed))
    }

    private fun lesson(subject: Subject, topic: String, author: String = subject.teachers[0]) =
        Lesson(nextLesson++, today.minusDays(3), "LSF0", 1, 1.0, null, author, subject.id, subject.name, "Lezione", topic)
    private var nextLesson = 1L

    @Test
    fun `una verifica senza materia trova la sua lezione`() {
        val test = read(event(1, day(13), "Verifica scritta", author = "Rossi Giorgio"))[1]!!
        val match = matchTests(listOf(test), entries(day(13)))
        assertEquals(listOf("3-0"), match.matched.keys.toList())
        // L'ora scritta nel testo sceglie tra le due ore di matematica.
        val second = read(event(2, day(13), "Verifica alla seconda ora", math))[2]!!
        assertEquals(listOf("3-1"), matchTests(listOf(second), entries(day(13))).matched.keys.toList())
        // Senza materia né docente basta l'ora.
        val unknown = read(event(3, day(13), "Verifica alla terza ora"))[3]!!
        assertEquals(listOf("3-2"), matchTests(listOf(unknown), entries(day(13))).matched.keys.toList())
        // Come il web quando il testo non dice nulla in più.
        val plain = event(4, day(13), "Verifica", math)
        assertEquals(listOf("3-0"), matchTests(listOf(plain), entries(day(13))).matched.keys.toList())
    }

    @Test
    fun `propone il giorno con la lezione`() {
        // Martedì non c'è matematica: il giorno più vicino è mercoledì.
        val test = read(event(1, day(12), "Verifica di matematica", math))[1]!!
        assertEquals(SmartQuestion.IsOnDay(day(13), lesson = true), test.smart!!.question)
        assertEquals(day(12), test.day)
        assertNull(read(event(1, day(13), "Verifica di matematica", math))[1]!!.smart)
        // Senza orario non propone nulla.
        assertNull(read(event(1, day(12), "Verifica di matematica", math), timetable = false)[1]!!.smart)
        // Risposte: sposta, oppure resta.
        val moved = read(event(1, day(12), "Verifica", math), corrections = mapOf(1L to EventCorrection(day = day(13))))[1]!!
        assertEquals(day(13), moved.day)
        assertEquals(EventChange.MovedFrom(day(12)), moved.smart!!.change)
        assertEquals("Spostata da te · sul registro è il 12 gennaio", moved.smart!!.caption(moved))
        val kept = read(event(1, day(12), "Verifica", math), corrections = mapOf(1L to EventCorrection(day = day(12))))[1]!!
        assertNull(kept.smart!!.question)
        assertEquals(day(12), kept.day)
    }

    @Test
    fun `una verifica spostata cambia giorno`() {
        val list = read(event(1, day(13), "Verifica di matematica", math), event(2, day(11), "La verifica del 13 è spostata al 20", math))
        assertEquals(day(20), list[1]!!.day)
        assertEquals(AgendaKind.test, list[1]!!.kind)
        assertEquals("Spostata dal 13 gennaio", list[1]!!.smart!!.caption(list[1]!!))
        assertEquals(AgendaKind.event, list[2]!!.kind)
        assertEquals(day(11), list[2]!!.day)
        assertEquals("Avviso: verifica spostata al 20 gennaio", list[2]!!.smart!!.caption(list[2]!!))
    }

    @Test
    fun `se il registro ha già la verifica nuova, la vecchia è segnata come spostata`() {
        val list = read(
            event(1, day(13), "Verifica di matematica", math), event(2, day(20), "Verifica di matematica", math), event(3, day(11), "Verifica spostata dal 13 al 20", math),
        )
        assertEquals(AgendaKind.event, list[1]!!.kind)
        assertEquals(day(13), list[1]!!.day)
        assertEquals(EventChange.MovedTo(day(20)), list[1]!!.smart!!.change)
        assertEquals(AgendaKind.test, list[2]!!.kind)
        assertEquals(EventChange.MovedFrom(day(13)), list[2]!!.smart!!.change)
        // Scritto nel giorno nuovo.
        val onNewDay = read(event(1, day(13), "Verifica di matematica", math), event(2, day(20), "Verifica di matematica spostata dal 13", math))
        assertEquals(AgendaKind.event, onNewDay[1]!!.kind)
        assertEquals(AgendaKind.test, onNewDay[2]!!.kind)
        assertEquals(day(20), onNewDay[2]!!.day)
    }

    @Test
    fun `verifica annullata, rinviata o corretta nello stesso evento`() {
        val cancelled = read(event(1, day(13), "Verifica di storia", history), event(2, day(11), "La verifica di storia è annullata", history))
        assertEquals(AgendaKind.event, cancelled[1]!!.kind)
        assertEquals(EventChange.Cancelled, cancelled[1]!!.smart!!.change)
        val self = read(event(1, day(13), "Verifica di storia ANNULLATA", history))[1]!!
        assertEquals(EventChange.Cancelled, self.smart!!.change)
        assertEquals(AgendaKind.event, self.kind)
        val postponed = read(event(1, day(13), "Verifica di storia rinviata a data da destinarsi", history))[1]!!
        assertEquals(EventChange.Postponed, postponed.smart!!.change)
        val rewritten = read(event(1, day(13), "Verifica di storia spostata al 18", history))[1]!!
        assertEquals(day(18), rewritten.day)
        assertEquals(AgendaKind.test, rewritten.kind)
    }

    @Test
    fun `con due verifiche possibili non tocca nulla`() {
        val list = read(event(1, day(13), "Verifica di matematica", math), event(2, day(15), "Interrogazioni", math), event(3, day(11), "Verifica rinviata", math))
        assertEquals(AgendaKind.test, list[1]!!.kind)
        assertEquals(AgendaKind.test, list[2]!!.kind)
        assertEquals(day(13), list[1]!!.day)
        // Un'altra materia non c'entra.
        val other = read(event(1, day(13), "Verifica di storia", history), event(2, day(11), "Verifica del 13 annullata", math))
        assertEquals(AgendaKind.test, other[1]!!.kind)
        assertNull(other[1]!!.smart)
    }

    @Test
    fun `il giorno scritto nel testo`() {
        val asks = read(event(1, day(11), "Verifica di matematica mercoledì 20", math))[1]!!
        assertEquals(SmartQuestion.IsOnDay(day(20), lesson = false), asks.smart!!.question)
        // Se quel giorno la verifica c'è già, è solo un avviso.
        val notice = read(event(1, day(11), "Verifica di matematica mercoledì 20", math), event(2, day(20), "Verifica", math))
        assertEquals(AgendaKind.event, notice[1]!!.kind)
        assertEquals(AgendaKind.test, notice[2]!!.kind)
    }

    @Test
    fun `le correzioni dell'utente vincono`() {
        val raw = event(1, day(13), "Correzione della verifica", math)
        assertEquals(AgendaKind.test, raw.kind)
        assertEquals(AgendaKind.event, read(raw)[1]!!.kind)
        val asIs = read(raw, corrections = mapOf(1L to EventCorrection(asIs = true)))[1]!!
        assertEquals(AgendaKind.test, asIs.kind)
        assertEquals("Com'è sul registro", asIs.smart!!.caption(asIs))
        val chosen = read(raw, corrections = mapOf(1L to EventCorrection(kind = AgendaKind.homework)))[1]!!
        assertEquals(AgendaKind.homework, chosen.kind)
        assertEquals("Corretto da te · sul registro è una verifica", chosen.smart!!.caption(chosen))
    }

    @Test
    fun `il modello decide solo dove le regole non sono sicure`() {
        val doubtful = event(1, day(13), "Orale", math)
        assertEquals(SmartQuestion.IsTest, read(doubtful)[1]!!.smart!!.question)
        val guessed = read(doubtful, guesses = mapOf(1L to AgendaKind.test))[1]!!
        assertEquals(AgendaKind.test, guessed.kind)
        assertEquals("Riconosciuto dal modello · sul registro è un evento", guessed.smart!!.caption(guessed))
        val sure = event(2, day(13), "Correzione della verifica", math)
        assertEquals(AgendaKind.event, read(sure, guesses = mapOf(2L to AgendaKind.test))[2]!!.kind)
    }

    @Test
    fun `chi non ha bisogno di niente resta com'era`() {
        val plain = event(1, day(13), "Verifica di matematica", math)
        val homework = event(2, day(13), "Esercizi pag. 20", math, code = "AGHW")
        val trip = event(3, day(13), "Uscita didattica", author = "Rossi Giorgio")
        val list = read(plain, homework, trip)
        assertEquals(listOf(plain, homework, trip), listOf(list[1], list[2], list[3]))
        assertNotNull(list[1])
    }

    @Test
    fun `articoli davanti ai giorni`() {
        assertEquals("Spostata dall'8 gennaio", "Spostata dal 8 gennaio".elided())
        assertEquals("spostata all'11 gennaio", "spostata al 11 gennaio".elided())
        assertEquals("Spostata dal 18 gennaio", "Spostata dal 18 gennaio".elided())
    }

    /** Gli esempi dell'introduzione li leggono le regole vere: se cambiano, l'anteprima deve ancora dire la verità. */
    @Test
    fun `esempi dell'introduzione`() {
        val hidden = SmartSample.hidden()
        assertEquals(AgendaKind.event, hidden.kind)
        val read = SmartSample.read(hidden)
        assertEquals(AgendaKind.test, read.kind)
        assertEquals("Storia", read.subjectName)
        assertEquals(listOf("Domani c'è l'interrogazione di storia: Risorgimento."), SmartSample.summary(read))
        val unclear = SmartSample.unclear()
        assertEquals(SmartQuestion.IsTest, SmartSample.read(unclear).smart?.question)
        val understood = SmartSample.read(unclear, guess = AgendaKind.test)
        assertEquals(AgendaKind.test, understood.kind)
        assertNull(understood.smart?.question)
    }
}
