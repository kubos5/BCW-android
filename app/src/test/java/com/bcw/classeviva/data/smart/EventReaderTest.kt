package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.parseAgendaEvent
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Le frasi dei docenti, come si trovano nell'agenda, e come devono essere lette dalle sole regole. */
class EventReaderTest {
    private val day = LocalDate.of(2027, 1, 12) // martedì

    private fun event(text: String, code: String, subject: Boolean) = parseAgendaEvent(buildJsonObject {
        put("evtId", JsonPrimitive(1)); put("evtCode", JsonPrimitive(code)); put("evtDatetimeBegin", JsonPrimitive("${day}T09:00:00+01:00"))
        put("notes", JsonPrimitive(text)); put("authorName", JsonPrimitive("ROSSI GIORGIO"))
        if (subject) { put("subjectId", JsonPrimitive(103)); put("subjectDesc", JsonPrimitive("MATEMATICA")) }
    })

    private fun verdict(text: String, code: String = "AGNT", subject: Boolean = true): EventReader.Verdict {
        val e = event(text, code, subject)
        return EventReader.verdict(EventReader.read(e.notes, e.code, e.day), e.code, e.kind, subject)
    }

    private fun check(expected: AgendaKind, vararg texts: String, code: String = "AGNT", subject: Boolean = true) {
        val wrong = texts.mapNotNull { t -> verdict(t, code, subject).let { v -> if (v.kind != expected || v.question) "«$t» → ${v.kind}${if (v.question) " (chiede)" else ""}" else null } }
        assertTrue(wrong.isEmpty(), "Attesi $expected:\n" + wrong.joinToString("\n"))
    }

    private fun checkAsks(vararg texts: String, code: String = "AGNT") {
        val wrong = texts.mapNotNull { t -> verdict(t, code).let { v -> if (!v.question) "«$t» → ${v.kind} senza chiedere" else null } }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test
    fun `verifiche e interrogazioni`() = check(
        AgendaKind.test,
        "Verifica di matematica", "VERIFICA SCRITTA: equazioni di secondo grado", "Verif. sui logaritmi", "verifica orale", "Verifiche orali",
        "Compito in classe", "Compito di matematica su cap. 3 e 4", "Tema in classe", "Versione in classe di Cicerone", "Dettato in classe",
        "Interrogazioni programmate: Rossi, Bianchi", "Interrogazione", "Interrogati: Verdi, Neri, Gialli pag. 20-30", "Interrogo i volontari",
        "Interrogherò chi manca", "Test sul capitolo 5", "Test", "TEST DI GRAMMATICA", "Test d'ingresso", "Prova scritta", "Prova orale", "Prova pratica di laboratorio",
        "Prova strutturata sui moduli 1 e 2", "Prove parallele", "Prova comune di matematica", "Prova di recupero", "Prova di matematica",
        "Simulazione prima prova", "Prima prova scritta comune", "Simulazione della seconda prova dell'esame di Stato", "Simulazione 2ª prova", "Simulazione del colloquio orale",
        "Written test unit 4", "Reading test", "Listening exam", "Klassenarbeit", "Quiz valutato sulla cellula", "Orale di storia", "Scritto di latino",
        "Studiare cap. 3 e 4\nVerifica scritta alla terza ora", "Portare la calcolatrice. Verifica", "Verifica di disegno: portare squadra e compasso",
        "Verifica: ripassare tutto il programma", "Recupero verifica di matematica per gli assenti", "Ricordo la verifica di domani, capitoli 1-3".replace("di domani, ", ""),
        "Verifica (recupero assenti)", "Verifica formativa sulle disequazioni",
        "Tema", "Tema di italiano", "TEMA ARGOMENTATIVO", "Tema su Manzoni", "Compito", "Compito matematica", "Compito sulle disequazioni", "Prova sui verbi irregolari",
        "Verifica pag. 30-45 ed esercizi", "Interrogazione da pag 20 a pag 30",
    )

    /** Pagine ed esercizi, comunque siano scritti, sono un compito: le prime due un modello le leggeva come verifiche. */
    @Test
    fun `pagine ed esercizi sono compiti`() {
        check(
            AgendaKind.homework,
            "Geometria Pag 155 ex 15,16", "Grammatica: subordinate temporali, causali e finali es. 37 p. 645 ess. 42, 43 e 49 pp. 651-653",
            "Studiare da pag 141 a pag 146\nPag 158 ex 34,37,43,44,47,55", "Esercizi in preparazione alla verifica: dal 24 al 28, 37, dal 44 al 48, 51",
            "Algebra es 12-15", "Storia cap. 5 e 6", "Unità 3 pagine 40-42", "Letteratura pp.120-125", "Analisi logica: eserc. n. 4 e 5", "Versione n. 12", "Per casa la scheda sui volumi",
            "Correzione della verifica. Per casa es. 5 pag. 90", "Tema da consegnare pag. 12", "Compito sul libro pag. 30", "Compito pag. 23 n. 4", "Ripasso cap. 3", "Argomenti da studiare: pag. 30",
        )
        // Anche se BCW non sa di che materia sono.
        check(AgendaKind.homework, "Pag 155 ex 15,16", "Es. 37 e 38 p. 645", subject = false)
        // Una lezione raccontata, un'aula o una classe non sono compiti.
        check(AgendaKind.event, "Spiegazione cap. 5, pag. 90-95", "Correzione esercizi pag. 30", "Lezione in aula 12", "Assemblea con la ex 5C", "Uscita didattica, ritrovo ore 8 al binario 3")
        checkAsks("Orale da pag. 20 a pag. 30")
    }

    @Test
    fun `eventi che nominano una verifica senza esserlo`() = check(
        AgendaKind.event,
        "Correzione della verifica", "Correzione verifica di matematica", "Riconsegna delle verifiche", "Consegna verifiche corrette", "Restituzione compiti in classe",
        "Visione della verifica", "Risultati della verifica", "Simulazione di evacuazione", "Prova di evacuazione", "Prova evacuazione ore 10",
        "Prova generale dello spettacolo di Natale", "Esame Cambridge B2 First", "Esami di certificazione DELF", "Test di ammissione all'università", "Test di orientamento",
        "Prove INVALSI", "Verificare di aver restituito i moduli", "Verifica dei documenti per la gita", "Assemblea di classe",
        "Esercitazione in vista della verifica", "Ripasso in vista della verifica", "Spiegazione per la verifica", "Riportare la verifica firmata", "Verifica da far firmare ai genitori",
        "Colloqui con i genitori", "Corso di recupero di matematica", "Sportello di recupero", "Uscita didattica: non si svolge l'interrogazione".substringBefore(":"),
        "Calendario delle verifiche del pentamestre", "Commissione d'esame: incontro informativo", "Consiglio di classe", "Tampone: test antigenico",
        subject = true,
    )

    @Test
    fun `compiti segnati come eventi o come verifiche`() = check(
        AgendaKind.homework,
        "Studiare per la verifica", "Studiare in vista della verifica di venerdì", "Ripassare per l'interrogazione", "Esercizi in preparazione alla verifica",
        "Esercizi pag. 34 n. 5, 6, 7", "Es. 12 a pag. 40", "Leggere il capitolo 5", "Compiti: pag 23", "Completare la scheda", "Portare il libro di testo",
        "Finire gli esercizi iniziati in classe", "Studiare da pag. 100 a pag. 120", "Tradurre la versione n. 12", "Consegnare la relazione di laboratorio",
        "Preparare la verifica di domani".replace("di domani", "").trim(), "Guardare il video su YouTube", "Ripassare gli argomenti della verifica", "Correggere gli errori della verifica", "Per lunedì: leggere il canto V",
        "Correzione verifica. Studiare cap. 4".split(". ").reversed().joinToString(". "),
    )

    @Test
    fun `moduli e quote restano eventi`() = check(
        AgendaKind.event,
        "Portare l'autorizzazione firmata", "Consegnare il modulo per la gita", "Consegnare la quota di 20 euro", "Portare i documenti per lo stage",
    )

    @Test
    fun `i compiti del registro diventano verifiche solo se lo sono per prima cosa`() {
        check(AgendaKind.test, "Verifica sui logaritmi", "Compito in classe di matematica", "Interrogazione", code = "AGHW")
        check(AgendaKind.homework, "Studiare per la verifica", "Esercizi pag. 30", "Correzione della verifica a casa", "Ripassare", "Studiare cap 4", code = "AGHW")
        checkAsks("Studiare cap. 3, verifica", code = "AGHW")
    }

    @Test
    fun `se non e sicura chiede`() = checkAsks(
        "Orale", "Scritto", "Recupero", "Presentazioni orali", "Esposizione dei gruppi", "Quiz", "Listening", "Valutazione", "Prova", "Compito di realtà",
        "Esame", "Simulazione", "Attività con voto", "Argomenti della verifica: cap. 1-3",
    )

    @Test
    fun `senza una materia non chiede e non inventa compiti`() {
        val v = verdict("Orale", subject = false)
        assertEquals(AgendaKind.event, v.kind)
        assertEquals(false, v.question)
        assertEquals(AgendaKind.event, verdict("Portare la merenda", subject = false).kind)
        // Una verifica scritta chiaramente lo è comunque.
        assertEquals(AgendaKind.test, verdict("Verifica di storia", subject = false).kind)
    }

    private fun change(text: String, on: LocalDate = day) = EventReader.read(text, "AGNT", on).change

    @Test
    fun `spostamenti e annullamenti`() {
        val d = { m: Int, g: Int -> LocalDate.of(2027, m, g) }
        assertEquals(TextChange(false, d(1, 12), d(1, 19)), change("La verifica del 12 è spostata al 19"))
        assertEquals(TextChange(false, d(1, 12), d(1, 19)), change("Verifica spostata dal 12 al 19 gennaio"))
        assertEquals(TextChange(false, null, d(1, 19)), change("Verifica di matematica spostata al 19/01"))
        assertEquals(TextChange(false, null, d(1, 14)), change("Verifica rinviata a giovedì"))
        assertEquals(TextChange(false, d(1, 14), d(1, 18)), change("L'interrogazione di giovedì 14 è rimandata a lunedì 18"))
        assertEquals(TextChange(false, null, null), change("Verifica rinviata a data da destinarsi"))
        assertEquals(TextChange(true, null, null), change("Verifica annullata"))
        assertEquals(TextChange(true, d(1, 14), null), change("La verifica del 14 è annullata"))
        assertEquals(TextChange(false, d(1, 14), d(1, 20)), change("La verifica del 14 non si farà ma sarà recuperata il 20"))
        assertEquals(TextChange(false, d(1, 28), d(2, 3)), change("Compito in classe del 28 posticipato al 3 febbraio"))
        assertEquals(TextChange(false, d(1, 12), d(1, 15)), change("La verifica prevista per il 12 si terrà il 15"))
        assertEquals(TextChange(false, null, d(1, 19)), change("Verifica di storia.\nRinviata al 19"))
        assertEquals(TextChange(true, null, null), change("Non ci sarà la verifica"))
    }

    @Test
    fun `non sono spostamenti`() {
        for (t in listOf(
            "Uscita anticipata alle 12, verifica di storia", "Verifica di storia", "Correzione della verifica spostata", "Lezione sospesa per sciopero",
            "Verifica sulla guerra fredda e il disarmo del 1987",
        )) assertNull(change(t), t)
    }

    @Test
    fun `la data scritta accanto alla verifica`() {
        fun announced(t: String) = EventReader.read(t, "AGNT", day).announcedDay
        assertEquals(LocalDate.of(2027, 1, 20), announced("Verifica di storia il 20 gennaio"))
        assertEquals(LocalDate.of(2027, 1, 20), announced("Mercoledì 20: verifica di storia"))
        assertNull(announced("Verifica di storia il 12 gennaio"))
        assertNull(announced("Verifica di storia: argomenti dal 15 dicembre"))
        assertNull(announced("Verifica sulla Shoah e il 27 gennaio 1945"))
        assertNull(announced("Verifica pag. 20-30, es. 3/4"))
    }

    @Test
    fun `le ore della giornata`() {
        fun hours(t: String) = SmartHours.find(ruleText(t))
        assertEquals(LessonHours(setOf(3)), hours("Verifica alla terza ora"))
        assertEquals(LessonHours(setOf(3)), hours("Verifica 3ª ora"))
        assertEquals(LessonHours(setOf(2, 3)), hours("Compito in classe 2ª e 3ª ora"))
        assertEquals(LessonHours(setOf(3)), hours("III ora: verifica"))
        assertEquals(LessonHours(setOf(1, 2)), hours("Verifica nelle prime due ore"))
        assertEquals(LessonHours(fromEnd = 2), hours("Tema nelle ultime due ore"))
        assertEquals(LessonHours(fromEnd = 1), hours("Interrogazione all'ultima ora"))
        assertEquals(LessonHours(minute = 610), hours("Verifica ore 10:10"))
        assertEquals(LessonHours(minute = 540), hours("Verifica alle 9"))
        assertNull(hours("Verifica di un'ora"))
        assertNull(hours("Verifica pag. 10"))
    }
}
