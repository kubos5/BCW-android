package com.bcw.classeviva.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Nuvola con un server finto: accesso con password e dal sito, rinnovo della sessione, più figli e lettura dei dati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NuvolaClientTest {
    private companion object {
        val login = Credentials("prova", "password-di-prova", null, register = Register.nuvola)
    }

    @Before fun cache() = DiskCache.init(RuntimeEnvironment.getApplication())

    private fun client(server: FakeNuvola, credentials: Credentials = login, name: String = "prova-nuvola-${System.nanoTime()}") = NuvolaClient(server, name, credentials)

    // MARK: Accesso

    @Test fun signsInAndRemembersTheSession() = runBlocking {
        val server = FakeNuvola()
        val client = client(server)
        val saved = mutableListOf<Credentials>()
        client.onCredentialsRenewed = { saved += it }
        assertEquals("1", client.login().ident)
        val card = client.card.load().value!!
        assertEquals("Anna Prova", card.fullName)
        assertEquals(LocalDate.of(2010, 5, 4), card.birthDate)
        // Al prossimo avvio si riparte dalla sessione salvata, senza un altro accesso.
        val again = client(server, savedAccountFrom(SavedAccount("id", saved.last(), "Anna", null).toJson())!!.credentials)
        assertEquals(3, again.grades.load().value.size)
        assertEquals(1, server.signIns)
        assertEquals("La password va solo nella richiesta di accesso", 1, server.requests.count { it.body?.contains("password-di-prova") == true })
    }

    @Test fun refusedSignInIsSaidClearly() = runBlocking {
        try {
            client(FakeNuvola().apply { password = "un'altra" }).login()
            fail("Doveva rifiutare l'accesso")
        } catch (e: APIError.WrongCredentials) {
            assertEquals("Nome utente o password non validi.", e.message)
        }
        try {
            client(FakeNuvola().apply { asksCode = true }).login()
            fail("Doveva dire che serve un secondo codice")
        } catch (e: APIError.Unavailable) {
            assertTrue(e.message!!.contains("secondo codice"))
        }
    }

    @Test fun parentChoosesTheChild() = runBlocking {
        val server = FakeNuvola(listOf("Anna", "Bea"))
        val choice = try {
            client(server).login()
            error("Doveva chiedere il profilo")
        } catch (e: APIError.NeedsProfileChoice) { e }
        assertEquals("Solo gli studenti di quest'anno", listOf("Anna Prova", "Bea Prova"), choice.choices.map { it.name })
        val chosen = client(server, choice.credentials!!.copy(ident = "2"))
        assertEquals("Bea Prova", chosen.card.load().value!!.fullName)
        chosen.absences.load()
        assertTrue(server.requests.last().url.contains("alunno/2/assenze?contextAlunno=2"))
        assertEquals("Con le credenziali dell'errore non serve un altro accesso", 1, server.signIns)
    }

    @Test fun rejectedSessionIsRenewedOnce() = runBlocking {
        val server = FakeNuvola()
        val client = client(server)
        client.login()
        server.token = "scaduto"
        listOf(async { client.grades.load() }, async { client.absences.load() }, async { client.agenda.load() }, async { client.notes!!.load() }).awaitAll()
        assertEquals("Un solo rinnovo", 2, server.signIns)
        assertEquals("Con il token, senza la password", 1, server.count("v1/login"))
        // Il rinnovo è già stato usato da un altro: si rientra con la password.
        server.token = "scaduto"
        server.refresh = "un altro"
        client(server, client.credentials!!).card.load()
        assertEquals(2, server.count("v1/login"))
    }

    @Test fun siteSessionStandsInForThePassword() = runBlocking {
        val server = FakeNuvola()
        val cookies = """[["nuvola.madisoft.it","1","nuvola","sito-1"]]"""
        val session = client(server, login.copy(password = "")).finishWebSignIn("https://nuvola.madisoft.it/area-tutore", cookies)
        val client = client(server, login.copy(password = "", session = session + (Credentials.SIGN_IN to "1")))
        assertEquals("1", client.login().ident)
        // Finito il rinnovo si torna alla sessione del sito, e finita anche quella serve un altro accesso.
        server.token = "scaduto"
        server.refresh = "un altro"
        assertEquals(3, client.grades.load().value.size)
        assertEquals("1", client.credentials!!.session[Credentials.SIGN_IN])
        server.token = "scaduto"
        server.refresh = "un altro"
        server.siteCookie = null
        try {
            client.absences.load()
            fail("L'accesso con SPID doveva scadere")
        } catch (e: APIError.IdentityExpired) {
            assertEquals(0, server.count("v1/login?"))
        }
    }

    // MARK: Dati

    @Test fun readsGradesAndAbsences() = runBlocking {
        val client = client(FakeNuvola())
        assertEquals(listOf("1° quadrimestre", "2° quadrimestre"), client.periods.load().value.map { it.name })
        val subjects = client.subjects.load().value
        assertEquals(listOf("Matematica", "Storia"), subjects.map { it.name })
        val (written, excluded, judgment) = client.grades.load().value
        assertEquals(listOf(7.5, "7½", "Scritto", 0.5, "Rossi Mario", "Verifica", 1, subjects[0].id), listOf(written.value, written.displayValue, written.kind, written.weight, written.teacherName, written.notes, written.periodPosition, written.subjectId))
        assertEquals(LocalDate.of(2026, 11, 20), written.date)
        assertEquals(5.75, excluded.value!!, 0.001)
        assertFalse(excluded.countsTowardAverage)
        assertNull(judgment.value)
        assertEquals("Buono", judgment.displayValue)
        assertEquals(2, judgment.periodPosition)
        val absences = client.absences.load().value
        assertEquals(listOf(AbsenceKind.absence, AbsenceKind.late, AbsenceKind.earlyExit), absences.map { it.kind })
        assertEquals(listOf(false, true, true), absences.map { it.isJustified })
        assertEquals("08:35", absences[1].time)
        assertEquals("Autobus", absences[1].justificationReason)
        val notes = client.notes!!.load().value
        assertEquals(listOf(NoteCategory.NTTE, NoteCategory.NTCL), notes.map { it.category })
    }

    @Test fun gradesAreReadAsWritten() {
        assertEquals(listOf(7.5, 8.25, 5.75, 6.5, 7.5, 10.0, null, null, null, null), listOf("7½", "8+", "6-", "6/7", "7,5", "10", "Buono", "", "6/10", "12").map(::gradeValue))
    }

    @Test fun readsAgendaAndLessons() = runBlocking {
        val server = FakeNuvola()
        val name = "prova-nuvola-agenda-${System.nanoTime()}"
        val agenda = client(server, name = name).agenda.load().value
        assertEquals(listOf(AgendaKind.homework, AgendaKind.test), agenda.map { it.kind })
        assertEquals("Studiare pag. 12\nDomande 1-3", agenda[0].notes)
        assertEquals("Storia", agenda[0].title)
        assertEquals(FakeNuvola.dueDay, agenda[0].day)
        assertEquals("09:15 – 10:15", agenda[1].timeDescription)
        // Dopo la prima volta si chiedono meno giorni, e un compito tolto dal docente sparisce.
        val first = server.count("compito/elenco")
        server.homework.clear()
        assertEquals(listOf(AgendaKind.test), client(server, name = name).agenda.load().value.map { it.kind })
        assertTrue("$first", server.count("compito/elenco") - first < first)

        val old = LocalDate.of(2026, 11, 20)
        val client = client(server)
        val lessons = client.lessons(old, old.plusDays(2)).load().value
        assertEquals("Venerdì e sabato, non domenica", listOf(old, old.plusDays(1)), lessons.map { it.date })
        assertEquals(listOf(1, "Matematica", "Ripasso", "Rossi Mario"), lessons[0].let { listOf(it.hour, it.subjectName, it.topic, it.authorName) })
        assertEquals("La stessa materia dei voti", client.subjects.load().value[0].id, lessons[0].subjectId)
        client.lessons(old, old).load()
        assertEquals("Un giorno passato da tempo non si richiede", 2, server.count("argomento-lezione"))
    }

    @Test fun readsNoticesWithTheirFiles() = runBlocking {
        val server = FakeNuvola()
        val client = client(server)
        val notices = client.notices!!.load().value
        assertEquals("Tutte le pagine", 26, notices.size)
        assertEquals("Circolari", notices[0].category)
        assertEquals(listOf(false, false, true), notices.take(3).map { it.isRead })
        assertTrue(client.openNotice(notices[0]).text!!.contains("entro il"))
        client.openNotice(notices[1])
        assertTrue("Aperte in BCW non restano da leggere", client.notices!!.load().value.all { it.isRead })
        val file = client.downloadAttachment(notices[0], notices[0].attachments.single())
        assertEquals("circolare-0.pdf", file.name)
        assertNull("Il token di Nuvola non va al server del file", server.requests.last().headers["Authorization"])
    }

    @Test fun offlineShowsTheLastCopy() = runBlocking {
        val server = FakeNuvola()
        val name = "prova-nuvola-copia"
        client(server, name = name).let { it.grades.load(); it.agenda.load() }
        server.offline = true
        val saved = client(server, name = name)
        assertTrue(saved.grades.load().fromCache)
        assertEquals("I periodi dei voti restano", 1, saved.grades.load().value.first().periodPosition)
        assertEquals(2, saved.agenda.load().value.size)
    }
}
