package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.obj
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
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
import java.net.URLDecoder
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Collections

/** Nuvola con un server finto: accesso con password e dal sito, rinnovo della sessione, più figli e lettura dei dati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NuvolaClientTest {
    /** L'API di Nuvola con dati inventati. Il token di rinnovo vale una volta sola, come quello vero. */
    private inner class FakeNuvola(private val students: List<String> = listOf("Anna")) : WebTransport {
        val requests: MutableList<WebRequest> = Collections.synchronizedList(mutableListOf())
        var signIns = 0
        var token = ""
        var refresh = ""
        var siteCookie: String? = "sito-1"
        var password = "password-di-prova"
        var asksCode = false
        var offline = false
        val homework = mutableMapOf(dueDay to """{"id":70,"docente":"BIANCHI ANNA","materia":"STORIA","dataConsegna":"${dueDay}T00:00:00+01:00","descrizioneCompito":["Studiare pag. 12","Domande 1-3"],"allegati":[{"id":1}],"classe":"3A"}""")

        private fun json(request: WebRequest, text: String, status: Int = 200) = WebResponse(request.url, status, text, "content-type" to "application/json")
        private fun grant(request: WebRequest): WebResponse {
            val n = ++signIns
            val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"exp":${Instant.now().epochSecond + 1800},"n":$n}""".toByteArray())
            token = "intestazione.$payload.firma"
            refresh = "rinnovo-$n"
            return json(request, """{"token":"$token","refreshToken":"$refresh","nome":"GENITORE","richiesto2FA":false}""")
        }

        override suspend fun send(request: WebRequest): WebResponse {
            requests += request
            delay(2)
            if (offline) throw APIError.Offline()
            if (request.url.startsWith("https://file.example/")) return WebResponse(request.url, 200, "%PDF", "content-type" to "application/pdf")
            val path = request.url.substringBefore('?').removePrefix(NuvolaClient.API)
            val query = request.url.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { p -> p.substringBefore('=').let { URLDecoder.decode(it, "UTF-8") } to URLDecoder.decode(p.substringAfter('='), "UTF-8") }
            val body = request.body?.let(::parseJson).obj
            when (path) {
                "login" -> return if (asksCode) json(request, """{"richiesto2FA":true}""")
                    else if (body.str("username") == "prova" && body.str("password") == password) grant(request) else json(request, """{"code":401,"message":"Username o password errate"}""", 401)
                "refresh-token" -> return if (body.str("refresh_token") == refresh) grant(request) else json(request, """{"code":401,"message":"JWT Refresh Token Not Found"}""", 401)
                "login-from-web" -> return if (siteCookie != null && request.headers["Cookie"] == "nuvola=$siteCookie") grant(request) else WebResponse(request.url, 302, "", "location" to "/login")
            }
            if (request.headers["Authorization"] != "Bearer $token") return json(request, """{"code":401,"message":"Expired JWT Token"}""", 401)
            if (path == "alunni") return json(request, """{"valori":[${students.mapIndexed { i, s -> """{"id":${i + 1},"nome":"${s.uppercase()}","cognome":"PROVA","attivoInAnnoScolasticoCorrente":true,"classe":"3A","scuola":"LICEO DI PROVA","dataNascita":"2010-05-04T00:00:00+02:00"}""" }.joinToString(",")},{"id":99,"nome":"EX","cognome":"PROVA","attivoInAnnoScolasticoCorrente":false}]}""")
            val student = query["contextAlunno"] ?: error("Manca lo studente: ${request.url}")
            val day = path.substringAfterLast('/').let { runCatching { LocalDate.parse(it, DateTimeFormatter.ofPattern("dd-MM-yyyy")) }.getOrNull() }
            return when {
                path == "alunno/$student/frazioni-temporali" -> json(request, """{"valori":[{"id":11,"nome":"1° QUADRIMESTRE","corrente":true},{"id":12,"nome":"2° QUADRIMESTRE","corrente":false},{"id":13,"nome":"INTERO ANNO","corrente":false}]}""")
                path == "alunno/$student/frazione-temporale/13/voti/materie" -> json(request, """{"valori":[{"id":501,"materia":"MATEMATICA","media":7.5,"voti":[]},{"id":502,"materia":"STORIA","media":null,"voti":[]}]}""")
                path == "alunno/$student/voti" -> json(request, VOTES)
                path == "alunno/$student/assenze" -> json(request, """{"valori":[
                    {"id":1,"data":"2026-11-18T00:00:00+01:00","tipo":"ASSENZA","giustificata":false,"motivazione":null,"ora":null},
                    {"id":2,"data":"2026-11-10T00:00:00+01:00","tipo":"ritardo","giustificata":true,"motivazione":"Autobus","ora":"08:35"},
                    {"id":3,"data":"2026-11-11T00:00:00+01:00","tipo":"USCITA_ANTICIPATA","giustificata":true,"ora":"12:10"}]}""")
                path == "alunno/$student/note" -> json(request, """{"valori":[{"id":5,"data":"2026-11-03T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"Nota disciplinare","descrizione":"Disturba"},{"id":6,"data":"2026-11-04T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"Annotazione","descrizione":"Senza libro"}]}""")
                path == "alunno/$student/eventi-classe" -> json(request, """{"valori":[{"id":80,"tipo":"Evento","nome":"Verifica di matematica","descrizione":"Equazioni","dataInizio":"${dueDay}T00:00:00+01:00","oraInizio":"09:15","dataFine":"${dueDay}T00:00:00+01:00","oraFine":"10:15","docente":"ROSSI MARIO"}]}""")
                path == "alunno/$student/eventi-classe-materia" -> json(request, """{"code":403,"message":"Non abilitato"}""", 403)
                path == "alunno/$student/eventi-alunno" -> json(request, """{"valori":[]}""")
                path.startsWith("alunno/$student/compito/elenco/") -> json(request, """{"valori":[${homework[day] ?: ""}]}""")
                path.startsWith("alunno/$student/argomento-lezione/elenco/") -> json(request, """{"valori":[{"classe":"3A","ore":[
                    {"numeroOra":1,"inizioOra":"08:15","fineOra":"09:15","argomenti":[{"id":${day!!.dayOfYear * 10},"materia":"MATEMATICA","docente":"ROSSI MARIO","tipo":"LEZIONE","nomeArgomento":"Ripasso","annotazioni":null}]},
                    {"numeroOra":2,"inizioOra":"09:15","fineOra":"10:15","argomenti":[]}]}]}""")
                path == "bacheche-digitali" -> json(request, """{"data":[{"id":3,"nome":"CIRCOLARI"}],"count":1}""")
                path == "bacheche-digitali/3/documenti" -> {
                    val offset = query["offset"]!!.toInt()
                    json(request, """{"count":26,"data":[${(offset until minOf(26, offset + 25)).joinToString(",") { n ->
                        """{"id":${900 - n},"oggetto":"Circolare ${26 - n}","dataPubblicazione":"2026-11-15T10:00:00+01:00","note":"Testo $n","adesioneRichiesta":${n == 0},"dataScadenzaAdesione":"2026-11-30T00:00:00+01:00","metadata":{"isRead":${n > 1}},"allegati":[{"id":"f$n","nome":"circolare-$n.pdf"}]}"""
                    }}]}""")
                }
                path == "alunno/$student/file-preview/f0" -> WebResponse(request.url, 302, "", "location" to "https://file.example/firmato?x=1")
                else -> error("Richiesta inattesa: ${request.url}")
            }
        }

        fun count(path: String) = requests.count { it.url.substringBefore('?').contains(path) }
    }

    private companion object {
        const val VOTES = """{"valori":[
            {"data":"2026-11-20T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"SCRITTO","valutazione":"7½","valutazioneMatematica":"7.50","faMedia":true,"peso":"50%","descrizione":"Verifica","nomeMateria":"MATEMATICA","idMateria":501,"idFrazioneTemporale":11},
            {"data":"2026-11-21T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"ORALE","valutazione":"6-","valutazioneMatematica":null,"faMedia":false,"peso":1.0,"descrizione":"","nomeMateria":"MATEMATICA","idMateria":501,"idFrazioneTemporale":11},
            {"data":"2026-11-22T00:00:00+01:00","docente":"BIANCHI ANNA","tipologia":"ORALE","valutazione":"Buono","faMedia":true,"nomeMateria":"STORIA","idMateria":502,"idFrazioneTemporale":12}]}"""
        val login = Credentials("prova", "password-di-prova", null, register = Register.nuvola)
        /** Un giorno di scuola tra quelli che si aggiornano sempre. */
        val dueDay: LocalDate = Dates.today().plusDays(3).let { if (it.dayOfWeek == DayOfWeek.SUNDAY) it.plusDays(1) else it }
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
        assertEquals(listOf("Matematica", "Storia"), client.subjects.load().value.map { it.name })
        val (written, excluded, judgment) = client.grades.load().value
        assertEquals(listOf(7.5, "7½", "Scritto", 0.5, "Rossi Mario", "Verifica", 1, 501L), listOf(written.value, written.displayValue, written.kind, written.weight, written.teacherName, written.notes, written.periodPosition, written.subjectId))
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
        assertEquals(dueDay, agenda[0].day)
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
