package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Period
import com.bcw.classeviva.data.Subject
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La ricerca a frasi: cosa si cerca, quando, di che materia, con quali voti, e gli errori di battitura. */
class SmartSearchTest {
    private val today = LocalDate.of(2026, 12, 9)
    private val subjects = listOf(
        Subject(1, "Matematica", 0, listOf("Rossi Giorgio")), Subject(2, "Storia", 1, listOf("Bianchi Anna")), Subject(3, "Lingua e cultura inglese", 2, listOf("Smith Laura")),
        Subject(4, "Scienze naturali", 3, listOf("Verdi Luca")), Subject(5, "Fisica", 4, listOf("Rossi Giorgio")),
    )
    private val periods = listOf(
        Period(1, "Q1", "Trimestre", null, false, LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 23)),
        Period(2, "Q3", "Pentamestre", null, true, LocalDate.of(2027, 1, 7), LocalDate.of(2027, 6, 8)),
    )

    private fun event(id: Long, day: LocalDate, notes: String, subject: Long?, kind: AgendaKind) = AgendaEvent(
        id, "AGNT", day.atTime(8, 0), day.atTime(9, 0), false, notes, "Rossi Giorgio", null, subject, subjects.firstOrNull { it.id == subject }?.name, null, kind,
    )

    private fun grade(id: Long, day: LocalDate, value: Double, subject: Long, notes: String? = null, component: String = "Scritto") = Grade(
        id, subject, subjects.first { it.id == subject }.name, "GRV0", day, value, value.toString(), notes, "green", false, false, 1, "Trimestre", component, null, false, null, null,
    )

    private fun lesson(id: Long, day: LocalDate, topic: String, subject: Long) = Lesson(id, day, "LSF0", 1, 1.0, null, "Bianchi Anna", subject, subjects.first { it.id == subject }.name, "Lezione", topic)

    private val index = SearchIndex(
        agenda = listOf(
            event(1, LocalDate.of(2027, 1, 14), "Verifica sui logaritmi", 1, AgendaKind.test),
            event(2, LocalDate.of(2026, 12, 15), "Verifica sulle funzioni esponenziali", 1, AgendaKind.test),
            event(3, LocalDate.of(2026, 12, 11), "Interrogazione sulla rivoluzione francese", 2, AgendaKind.test),
            event(4, LocalDate.of(2027, 1, 12), "Esercizi pag. 120", 1, AgendaKind.homework),
            event(5, LocalDate.of(2026, 11, 10), "Verifica di storia", null, AgendaKind.test),
        ),
        grades = listOf(
            grade(1, LocalDate.of(2026, 10, 5), 5.5, 1, "Verifica sulle disequazioni"), grade(2, LocalDate.of(2026, 11, 5), 7.0, 1), grade(3, LocalDate.of(2026, 11, 20), 4.0, 5),
            grade(4, LocalDate.of(2026, 10, 20), 8.5, 2, component = "Orale"), grade(5, LocalDate.of(2026, 12, 1), 6.0, 3),
        ),
        notices = emptyList(), notes = emptyList(), didactics = emptyList(),
        lessons = listOf(lesson(1, LocalDate.of(2026, 10, 14), "La rivoluzione francese: gli Stati generali", 2), lesson(2, LocalDate.of(2026, 11, 3), "Napoleone", 2)),
        absences = emptyList(), subjects = subjects, periods = periods,
    )

    private fun parse(query: String) = index.parse(query, today)
    private fun ids(query: String): List<String> = index.search(parse(query), today).values.flatten().map { it.key }

    @Test
    fun phrases() {
        assertEquals(listOf("a1"), ids("verifiche di matematica a gennaio"))
        assertEquals(listOf("a2", "a1"), ids("Verifiche di matematica"))
        assertEquals(listOf("a3"), ids("interrogazioni"))
        assertEquals(listOf("g3", "g1"), ids("voti sotto il 6"))
        assertEquals(listOf("g1"), ids("voti di matematica insufficienti"))
        assertEquals(listOf("g3", "g1"), ids("insufficienze"))
        assertEquals(listOf("g4"), ids("voti sopra l'8"))
        assertEquals(listOf("g4"), ids("voti orali"))
        assertEquals(listOf("g5", "g2"), ids("voti tra 6 e 7"))
        assertEquals(listOf("g5", "g2", "g4"), ids("voti da 6 in su"))
        assertEquals(listOf("g4", "g2", "g5", "g1", "g3"), ids("i miei voti migliori"))
        assertEquals(listOf("a4"), ids("compiti di gennaio"))
        assertEquals(listOf("a5"), ids("verifiche di storia a novembre"))
        // Quello che resta si cerca nei testi: anche al singolare, e nell'ordine che si vuole.
        assertEquals(listOf("a1"), ids("logaritmo"))
        assertEquals(listOf("a3", "l1"), ids("quando abbiamo fatto la rivoluzione francese"))
        assertEquals(listOf("l1"), ids("lezioni di storia di ottobre"))
        assertEquals(listOf("a3"), ids("verifiche di questa settimana"))
        assertEquals(listOf("a2"), ids("verifiche della prossima settimana"))
        assertTrue(ids("astronomia").isEmpty())
    }

    @Test
    fun dates() {
        fun range(q: String) = parse(q).let { it.from to it.to }
        assertEquals(LocalDate.of(2026, 10, 1) to LocalDate.of(2026, 12, 31), range("voti da ottobre a dicembre"))
        assertEquals(LocalDate.of(2026, 12, 3) to LocalDate.of(2026, 12, 10), range("compiti dal 3 al 10 dicembre"))
        assertEquals(LocalDate.of(2027, 1, 12) to LocalDate.of(2027, 1, 12), range("cosa c'è il 12 gennaio"))
        assertEquals(LocalDate.of(2026, 9, 1) to LocalDate.of(2026, 12, 23), range("voti del trimestre"))
        assertEquals(LocalDate.of(2027, 1, 7) to LocalDate.of(2027, 6, 8), range("verifiche del secondo periodo"))
        assertEquals(LocalDate.of(2026, 12, 10) to LocalDate.of(2026, 12, 10), range("compiti per domani"))
        assertEquals(LocalDate.of(2026, 11, 9) to today, range("voti dell'ultimo mese"))
        assertEquals(LocalDate.of(2026, 12, 2) to today, range("voti degli ultimi 7 giorni"))
        assertEquals(LocalDate.of(2026, 11, 1) to null, range("voti da novembre"))
        assertEquals(null to LocalDate.of(2026, 10, 31), range("voti fino a ottobre"))
        // Cercando voti "lunedì" è quello passato, cercando compiti è il prossimo.
        assertEquals(LocalDate.of(2026, 12, 7) to LocalDate.of(2026, 12, 7), range("voti di lunedì"))
        assertEquals(LocalDate.of(2026, 12, 14) to LocalDate.of(2026, 12, 14), range("compiti di lunedì"))
        assertEquals(today to null, range("prossime verifiche"))
        assertNull(parse("esercizi pagina 12").from)
    }

    @Test
    fun typos() {
        assertEquals(listOf("a1"), ids("verfiche di matemaitca a genaio"))
        assertTrue(parse("verfiche di matemaitca").corrected)
        assertEquals(listOf("a1"), ids("logarimti"))
        assertEquals(listOf("a3", "l1"), ids("rivoluzone"))
        // Una parola ancora a metà non è un errore.
        for (q in listOf("logar", "matem", "interrog", "verif", "rivol")) assertTrue(q, !parse(q).corrected)
        // E una parola che non c'è non diventa un'altra.
        assertTrue(!parse("astronomia").corrected)
    }

    @Test
    fun terms() {
        val q = parse("verifiche di matematica a gennaio")
        assertEquals(listOf("Verifiche", "Matematica", "Gennaio"), q.terms.map { it.label })
        assertEquals("verifiche di matematica", q.without(q.terms[2]))
        assertEquals("di matematica a gennaio", q.without(q.terms[0]))
        assertEquals(listOf("Voti", "Sotto il 6"), parse("voti sotto il 6").terms.map { it.label })
        // Con la ricerca a frasi spenta conta il testo com'è.
        assertEquals("sotto il 6", SmartQuery.plain(" sotto il 6 ").phrase)
        assertTrue(parse("la").phrase == "la")
    }

    @Test
    fun meaning() {
        assertEquals("Senza i pezzi capiti", "su come funziona il cuore", parse("lezioni su come funziona il cuore").meaning)
        assertEquals("Con le parole dell'utente, non con quelle corrette", "napoleon", parse("lezioni napoleon").meaning)
        assertEquals("\"Trent'anni\" non insegna la parola \"trent\"", false, SearchIndex(
            listOf(event(9, today, "La guerra dei Trent'anni", 2, AgendaKind.test)), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), subjects, periods,
        ).parse("treno a vapore", today).corrected)
        assertEquals("Solo filtri: non c'è niente da cercare per significato", "", parse("verifiche di matematica a gennaio").meaning)
        val query = parse("la caduta del re")
        assertEquals(listOf("l1", "a3"), index.byAnyWord(query, listOf("rivoluzione francese", "stati generali", "parte"), 6).map { it.key })
        assertTrue("Una parola dentro un'altra non conta", index.byAnyWord(query, listOf("arti"), 6).isEmpty())
        assertEquals("I filtri della frase restano", listOf("a3"), index.byAnyWord(parse("verifiche sulla caduta del re"), listOf("rivoluzione"), 6).map { it.key })
    }
}
