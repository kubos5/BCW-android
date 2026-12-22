package com.bcw.classeviva.data

import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import java.time.LocalDate

/** didUP (Argo) con un portale finto: accesso, rinnovo della sessione, più figli e lettura dei dati. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class DidupClientTest {
    /** Il portale di Argo e l'API di didUP, con dati inventati. Il token di rinnovo vale una volta sola, come quello vero. */
    private class FakeArgo(private val students: List<String> = listOf("Anna")) : WebTransport {
        val requests = mutableListOf<WebRequest>()
        var signIns = 0
        var refresh = ""
        val valid = mutableSetOf<String>()
        var offline = false
        /** Una pagina di consenso al posto del ritorno diretto all'app. */
        var asksConsent = false
        /** Alla password risponde con una pagina da cui continuare, senza reindirizzamento (visto da fine ottobre 2026). */
        var answersWithPage = false
        var rejectsVersion = false
        var password = "password-di-prova"

        private fun fields(request: WebRequest) = (request.body ?: request.url.substringAfter('?', "")).split('&').filter { it.contains('=') }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        private fun redirect(request: WebRequest, to: String, vararg cookies: String) =
            WebResponse(request.url, 302, "", *(listOf("location" to to) + cookies.map { "set-cookie" to it }).toTypedArray())
        private fun json(request: WebRequest, text: String, status: Int = 200) = WebResponse(request.url, status, text, "content-type" to "application/json")
        private fun grant(request: WebRequest): WebResponse {
            val n = ++signIns
            refresh = "rinnovo-$n"
            valid.clear()
            valid += "accesso-$n"
            return json(request, """{"access_token":"accesso-$n","refresh_token":"$refresh","expires_in":3600,"token_type":"bearer"}""")
        }

        override suspend fun send(request: WebRequest): WebResponse {
            requests += request
            delay(5)
            if (offline) throw APIError.Offline()
            val sent = fields(request)
            val path = request.url.substringBefore('?')
            return when {
                path == DidupClient.AUTH -> if (sent["login_verifier"] == null) redirect(request, "https://www.portaleargo.it/auth/sso/login?login_challenge=sfida", "oauth=1; Path=/; Secure")
                    else if (asksConsent) redirect(request, "https://www.portaleargo.it/auth/sso/consent?consent_challenge=c")
                    else redirect(request, "${DidupClient.REDIRECT}?code=codice&state=x")
                path == DidupClient.LOGIN && request.method == "POST" && answersWithPage -> WebResponse(request.url, 200,
                    if (sent["password"] == password) """<h1>Accesso completato</h1><form method="post"><button name="login" value="false">Torna indietro</button></form>
                        <a href="https://www.portaleargo.it/aiuto">Apri la guida</a><a class="btn" href="${DidupClient.AUTH}?client_id=x&amp;consent_verifier=v&amp;login_verifier=v">Continua</a>"""
                    else """<p>Credenziali errate</p><form method="post"><input name="username"><input type="password" name="password"></form>""")
                path == DidupClient.LOGIN && request.method == "POST" ->
                    if (sent["famiglia_customer_code"] == "SC1" && sent["username"] == "prova" && sent["password"] == password && sent["challenge"] == "sfida") redirect(request, "${DidupClient.AUTH}?login_verifier=v")
                    else redirect(request, "https://www.portaleargo.it/auth/sso/login?login_challenge=sfida&error=1")
                path == DidupClient.LOGIN -> WebResponse(request.url, 200, """<form method="post"><input name="username"><input type="password" name="password"></form>""")
                path.endsWith("/auth/sso/consent") && request.method == "GET" -> WebResponse(request.url, 200,
                    """<form action="/auth/sso/consent" method="post"><input type="hidden" name="challenge" value="c"><input type="checkbox" name="grant_scope" value="openid">
                       <button type="submit" name="consent" value="Rifiuta">Rifiuta</button><button type="submit" name="consent" value="Accetta">Accetta</button></form>""")
                path.endsWith("/auth/sso/consent") -> if (sent["consent"] == "Accetta" && sent["grant_scope"] == "openid") redirect(request, "${DidupClient.REDIRECT}?code=codice&state=x") else error("consenso: $sent")
                path == DidupClient.TOKEN -> when {
                    sent["grant_type"] == "authorization_code" && sent["code"] == "codice" && (sent["code_verifier"]?.length ?: 0) >= 43 -> grant(request)
                    sent["grant_type"] == "refresh_token" && sent["refresh_token"] == refresh -> grant(request)
                    else -> json(request, """{"error":"invalid_grant"}""", 400)
                }
                path == "https://file.example/firmato" -> WebResponse(request.url, 200, "%PDF", "content-type" to "application/pdf")
                request.headers["Authorization"]?.removePrefix("Bearer ") !in valid -> json(request, """{"success":false,"msg":"Non autorizzato"}""", 401)
                rejectsVersion -> json(request, "{}", 410)
                path == DidupClient.API + "login" -> json(request, """{"success":true,"data":[${students.joinToString(",") { """{"token":"x-$it","codMin":"SC1","opzioni":[{"chiave":"VOTI","valore":true}]}""" }}]}""")
                path == DidupClient.API + "profilo" -> {
                    val name = request.headers["x-auth-token"]!!.removePrefix("x-")
                    json(request, """{"success":true,"data":{"alunno":{"alunnoPK":"pk-$name","nome":"${name.uppercase()}","cognome":"PROVA"},"scheda":{"pk":"s","scuola":{"descrizione":"LICEO DI PROVA"}}}}""")
                }
                path == DidupClient.API + "dashboard/dashboard" -> json(request, DASHBOARD)
                path == DidupClient.API + "famiglia/downloadallegatobacheca" -> json(request, """{"success":true,"url":"https://file.example/firmato?x=1"}""")
                else -> error("Richiesta inattesa: ${request.url}")
            }
        }

        fun count(path: String) = requests.count { it.url.substringBefore('?').endsWith(path) }
    }

    private companion object {
        const val DASHBOARD = """{"success":true,"data":{"dati":[{"pk":"scheda-1",
            "voti":[
              {"pk":"v1","datGiorno":"2026-11-20","valore":8.0,"codCodice":"8--","codVotoPratico":"S","docente":"ROSSI MARIO","pkMateria":"101","desMateria":"MATEMATICA","descrizioneProva":"Verifica","desCommento":"Bene","numMedia":0.5,"pkPeriodo":"p1","faMenoMedia":"N","codTipo":"V"},
              {"pk":"v2","datGiorno":"21/11/2026","valore":0,"codCodice":"G","codVotoPratico":"N","pkMateria":"101","pkPeriodo":null,"codTipo":"N"},
              {"pk":"v3","datGiorno":"2026-11-22","valore":5,"codCodice":"5","codVotoPratico":"N","pkMateria":"102","faMenoMedia":"S","codTipo":"V"}],
            "appello":[
              {"pk":"a1","codEvento":"A","data":"2026-11-18","giustificata":"N","daGiustificare":true},
              {"pk":"a2","codEvento":"I","data":"2026-11-10","giustificata":"S","daGiustificare":true,"commentoGiustificazione":"Autobus"},
              {"pk":"a3","codEvento":"U","data":"2026-11-11","giustificata":"N","daGiustificare":false}],
            "registro":[
              {"pk":"r1","datGiorno":"2026-11-20","docente":"ROSSI MARIO","materia":"MATEMATICA","pkMateria":"101","ora":1,"attivita":"Ripasso","compiti":[{"compito":"Esercizi pag. 50","dataConsegna":"2026-11-24"}]},
              {"pk":"r2","datGiorno":"2026-11-20","docente":"ROSSI MARIO","materia":"MATEMATICA","pkMateria":"101","ora":2,"attivita":"","compiti":[{"compito":"Esercizi pag. 50","dataConsegna":"2026-11-24"}]},
              {"pk":"r3","datGiorno":"2026-11-23","docente":"BIANCHI ANNA","materia":"STORIA","pkMateria":"102","ora":3,"attivita":"La Restaurazione","compiti":null}],
            "promemoria":[
              {"pk":"m1","datGiorno":"2026-11-27","desAnnotazioni":"Verifica di storia","docente":"BIANCHI ANNA","oraInizio":"09:10","oraFine":"10:10","flgVisibileFamiglia":"S"},
              {"pk":"m2","datGiorno":"2026-11-28","desAnnotazioni":"Assemblea","docente":"BIANCHI ANNA","oraInizio":"00:00","oraFine":"00:00"}],
            "noteDisciplinari":[{"pk":"n1","datNota":"2026-11-03","docente":"ROSSI MARIO","desDescrizione":"Disturba","flgTipo":"C"},{"pk":"n2","datNota":"2026-11-04","desNota":"Tolta","isAnnullata":true}],
            "bacheca":[
              {"pk":"b1","data":"2026-11-15","messaggio":"Uscita didattica\nPartenza alle 8.","autore":"LA PRESIDE","categoria":"CIRCOLARI","pvRichiesta":true,"isPresaVisione":false,"listaAllegati":[{"nomeFile":"circolare.pdf","pk":"f1"}]},
              {"pk":"b2","data":"2026-11-16","messaggio":"Orario definitivo","pvRichiesta":false}],
            "bachecaAlunno":[],
            "listaMaterie":[{"pk":"101","materia":"MATEMATICA"},{"pk":"102","materia":"STORIA"}],
            "listaDocentiClasse":[{"desNome":"MARIO","desCognome":"ROSSI","materie":["MATEMATICA"]}],
            "listaPeriodi":[
              {"pkPeriodo":"p2","codPeriodo":"2Q","descrizione":"SECONDO QUADRIMESTRE","datInizio":"2027-02-01","datFine":"2027-06-08"},
              {"pkPeriodo":"p1","codPeriodo":"1Q","descrizione":"PRIMO QUADRIMESTRE","datInizio":"2026-09-10","datFine":"2027-01-31"},
              {"pkPeriodo":"p3","codPeriodo":"SF","descrizione":"SCRUTINIO FINALE","datInizio":"2026-09-10","datFine":"2027-06-08","isScrutinioFinale":true}]}]}}"""
        val login = Credentials("prova", "password-di-prova", null, register = Register.didup, school = "SC1")
    }

    @Before fun cache() = DiskCache.init(RuntimeEnvironment.getApplication())

    private fun client(server: FakeArgo, credentials: Credentials = login, name: String = "prova-didup-${System.nanoTime()}") = DidupClient(server, name, credentials)

    // MARK: Accesso

    @Test fun signsInAndRemembersTheSession() = runBlocking {
        val server = FakeArgo()
        val client = client(server)
        val saved = mutableListOf<Credentials>()
        client.onCredentialsRenewed = { saved += it }
        val response = client.login()
        assertEquals("pk-Anna", response.ident)
        assertEquals("Anna Prova", client.card.load().value!!.fullName)
        assertEquals("Liceo Di Prova", client.card.load().value!!.schoolDescription)
        // I cookie del portale tornano solo al portale; password e codice vanno solo nel modulo di accesso.
        assertTrue(server.requests.filter { it.body?.contains("password-di-prova") == true }.all { it.url == DidupClient.LOGIN })
        assertTrue(server.requests.filter { it.headers["Cookie"] != null }.all { it.url.startsWith("https://auth.portaleargo.it/") })
        // Al prossimo avvio si riparte dalla sessione salvata, senza un altro accesso.
        val again = client(server, savedAccountFrom(SavedAccount("id", saved.last(), "Anna", null).toJson())!!.credentials)
        assertEquals(3, again.grades.load().value.size)
        assertEquals(1, server.signIns)
        assertFalse(saved.last().toString().contains("password"))
    }

    @Test fun consentPageIsConfirmed() = runBlocking {
        val server = FakeArgo().apply { asksConsent = true }
        assertEquals("pk-Anna", client(server).login().ident)
    }

    @Test fun signInGoesOnFromAPageWithoutRedirects() = runBlocking {
        val server = FakeArgo().apply { answersWithPage = true }
        assertEquals("pk-Anna", client(server).login().ident)
        val refused = runCatching { client(server, login.copy(password = "sbagliata")).login() }.exceptionOrNull()
        assertTrue("$refused", refused is APIError.WrongCredentials)
    }

    @Test fun refusedVersionAsksToUpdate() = runBlocking {
        val refused = runCatching { client(FakeArgo().apply { rejectsVersion = true }).login() }.exceptionOrNull()
        assertTrue("$refused", refused?.message.orEmpty().contains("aggiorna"))
    }

    @Test fun wrongPasswordIsSaidClearly() = runBlocking {
        val server = FakeArgo().apply { password = "un'altra" }
        try {
            client(server).login()
            fail("Doveva rifiutare l'accesso")
        } catch (e: APIError.WrongCredentials) {
            assertEquals("Codice della scuola, nome utente o password non validi.", e.message)
        }
    }

    @Test fun parentChoosesTheChild() = runBlocking {
        val server = FakeArgo(listOf("Anna", "Bea"))
        val choice = try {
            client(server).login()
            error("Doveva chiedere il profilo")
        } catch (e: APIError.NeedsProfileChoice) { e }
        assertEquals(listOf("Anna Prova", "Bea Prova"), choice.choices.map { it.name })
        // Con le credenziali dell'errore non serve un altro accesso.
        val chosen = client(server, choice.credentials!!.copy(ident = "pk-Bea"))
        assertEquals("pk-Bea", chosen.login().ident)
        assertEquals(1, server.signIns)
        chosen.grades.load()
        assertEquals("x-Bea", server.requests.last { it.url.endsWith("dashboard/dashboard") }.headers["x-auth-token"])
    }

    @Test fun rejectedSessionIsRenewedOnce() = runBlocking {
        val server = FakeArgo()
        val client = client(server)
        client.login()
        server.valid.clear()
        listOf(async { client.grades.load() }, async { client.absences.load() }, async { client.card.load() }, async { client.agenda.load() }).awaitAll()
        assertEquals("Un solo rinnovo", 2, server.signIns)
        assertEquals("Una sola richiesta dei dati riuscita per tutte le sezioni", 2, server.count("dashboard/dashboard"))
        // Il rinnovo è già stato usato da un altro: si rientra con la password.
        server.valid.clear()
        server.refresh = "un altro"
        client(server, client.credentials!!).card.load()
        assertEquals(3, server.signIns)
    }

    @Test fun withoutPasswordTheSignInExpires() = runBlocking {
        val server = FakeArgo()
        val expired = client(server, login.copy(password = "", session = mapOf("refresh" to "vecchio", Credentials.SIGN_IN to "1")))
        try {
            expired.grades.load()
            fail("L'accesso con SPID doveva scadere")
        } catch (e: APIError.IdentityExpired) {
            assertEquals(0, server.signIns)
        }
    }

    // MARK: Dati

    @Test fun readsGradesAndAbsences() = runBlocking {
        val client = client(FakeArgo())
        val periods = client.periods.load().value
        assertEquals(listOf("Primo quadrimestre", "Secondo quadrimestre"), periods.map { it.name })
        assertEquals(listOf("Matematica", "Storia"), client.subjects.load().value.map { it.name })
        assertEquals(listOf("Rossi Mario"), client.subjects.load().value[0].teachers)
        val (written, note, excluded) = client.grades.load().value
        assertEquals(listOf(8.0, "8--", "Scritto", 0.5, "Rossi Mario", "Verifica\nBene", 1), listOf(written.value, written.displayValue, written.kind, written.weight, written.teacherName, written.notes, written.periodPosition))
        assertTrue(written.countsTowardAverage)
        assertNull(note.value)
        assertEquals(LocalDate.of(2026, 11, 21), note.date)
        assertEquals("Matematica", note.subjectName)
        assertFalse(excluded.countsTowardAverage)
        assertEquals(client.subjects.load().value[1].id, excluded.subjectId)
        val absences = client.absences.load().value
        assertEquals(listOf(AbsenceKind.absence, AbsenceKind.late, AbsenceKind.earlyExit), absences.map { it.kind })
        assertEquals(listOf(false, true, true), absences.map { it.isJustified })
        assertEquals("Autobus", absences[1].justificationReason)
    }

    @Test fun readsAgendaAndLessons() = runBlocking {
        val client = client(FakeArgo())
        val agenda = client.agenda.load().value
        // I compiti vanno nel giorno di consegna, una volta sola anche se scritti in due ore.
        assertEquals(listOf(AgendaKind.homework, AgendaKind.test, AgendaKind.event), agenda.map { it.kind })
        assertEquals(LocalDate.of(2026, 11, 24), agenda[0].day)
        assertEquals("Matematica", agenda[0].title)
        assertEquals("09:10 – 10:10", agenda[1].timeDescription)
        assertTrue(agenda[2].isFullDay)
        val lessons = client.lessons(LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 20)).load().value
        assertEquals(listOf(1, 2), lessons.map { it.hour })
        assertEquals("Ripasso", lessons[0].topic)
    }

    @Test fun readsNoticesAndNotes() = runBlocking {
        val server = FakeArgo()
        val client = client(server)
        val (trip, timetable) = client.notices!!.load().value
        assertEquals("Uscita didattica", trip.title)
        assertFalse("La scuola chiede la presa visione", trip.isRead)
        assertTrue(timetable.isRead)
        val detail = client.openNotice(trip)
        assertTrue(detail.text!!, detail.text!!.contains("Partenza alle 8.") && detail.text!!.contains("dalla su didUP"))
        assertTrue("Aperta in BCW non resta da leggere", client.notices!!.load().value.first().isRead)
        val file = client.downloadAttachment(trip, trip.attachments.single())
        assertEquals("circolare.pdf", file.name)
        assertNull("Il token di didUP non va al server del file", server.requests.last().headers["Authorization"])
        assertEquals("f1", (parseJson(server.requests.first { it.url.endsWith("downloadallegatobacheca") }.body!!) as JsonObject).str("uid"))
        val note = client.notes!!.load().value.single()
        assertEquals(NoteCategory.NTCL, note.category)
        assertEquals("Disturba", note.text)
    }

    @Test fun offlineShowsTheLastCopy() = runBlocking {
        val server = FakeArgo()
        val name = "prova-didup-copia"
        client(server, name = name).let { it.login(); it.grades.load() }
        server.offline = true
        val saved = client(server, name = name)
        assertNotNull(saved.grades.cached())
        assertTrue(saved.grades.load().fromCache)
        assertEquals(3, saved.agenda.load().value.size)
        try {
            client(server).grades.load()
            fail("Senza copia doveva dire che manca la rete")
        } catch (e: APIError.Offline) {
            assertEquals("Impossibile contattare didUP.", e.message)
        }
    }
}
