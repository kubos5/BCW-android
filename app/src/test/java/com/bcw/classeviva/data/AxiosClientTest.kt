package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.int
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

/** Axios con un sito finto: accesso, sessione scaduta, scelta dello studente e lettura delle pagine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AxiosClientTest {
    /** Il sito Registro Famiglie con dati inventati. Tiene lo studente scelto nella sessione e vuole prima la pagina principale, come quello vero. */
    private class FakeAxios(private val students: List<String> = listOf("ANNA PROVA")) : WebTransport {
        private class Visit(var student: Int = 0, val parts: MutableSet<String> = mutableSetOf(), var period: String = "P1=")
        val requests = mutableListOf<WebRequest>()
        private val visits = mutableMapOf<String, Visit>()
        var signIns = 0
        var password = "password-di-prova"
        var onlyIdentity = false
        var offline = false
        var classRegister = true
        var inFlight = 0

        fun expireSessions() = visits.clear()
        fun openVisit(name: String) { visits[name] = Visit() }

        private fun page(request: WebRequest, text: String, vararg headers: Pair<String, String>) = WebResponse(request.url, 200, text, "content-type" to "text/html", *headers)
        private fun json(request: WebRequest, text: String) = WebResponse(request.url, 200, text, "content-type" to "application/json")
        private fun html(request: WebRequest, content: String) = json(request, obj("errorcode" to "0", "errormsg" to "Errore [{0}] - {1}", "html" to content).toString())
        private fun redirect(request: WebRequest, to: String, vararg headers: Pair<String, String>) = WebResponse(request.url, 302, "", "location" to to, *headers)
        private fun links(active: Int) = if (students.size < 2) "" else students.mapIndexed { i, name ->
            """<a class="change-alunno dashboard-stat ${if (i == active) "active" else ""}" href="APP_Ajax_Get.aspx" data-action="FAMILY_CHANGE_ALUNNO" data-others="cifrato$i/"><h6><b>$name</b></h6></a>"""
        }.joinToString("")

        override suspend fun send(request: WebRequest): WebResponse {
            requests += request
            assertEquals("Una richiesta alla volta", 0, inFlight)
            inFlight++
            try { delay(2); return answer(request) } finally { inFlight-- }
        }

        private fun answer(request: WebRequest): WebResponse {
            if (offline) throw APIError.Offline()
            if (request.url.startsWith("https://file.example/")) return WebResponse(request.url, 200, "%PDF", "content-type" to "application/pdf")
            val path = request.url.substringBefore('?')
            val query = request.url.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to it.substringAfter('=') }
            val cookie = request.headers["Cookie"]?.substringAfter("ASP.NET_SessionId=", "")?.substringBefore(';').orEmpty()
            val visit = visits[cookie]
            if (path == AxiosClient.LOGIN) {
                if (request.method == "GET") return page(request, LOGIN_PAGE, "set-cookie" to "ASP.NET_SessionId=vuota; path=/; HttpOnly")
                val sent = request.body!!.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                if (onlyIdentity) return page(request, LOGIN_PAGE.replace("</form>", """<div id="ServerMessage">[0011] Accesso non consentito. La scuola ha definito come obbligatorio il login solo mediante SpID/CIE</div></form>"""))
                if (sent["customerid"] != "80000000000" || sent["username"] != "prova" || sent["password"] != password) return page(request, """<div class="alert alert-danger">Credenziali non valide</div>$LOGIN_PAGE""")
                val name = "visita-${++signIns}"
                openVisit(name)
                return redirect(request, "/Pages/SD/SD_Dashboard.aspx?s=ABC%3d", "set-cookie" to "ASP.NET_SessionId=$name; path=/; HttpOnly")
            }
            if (path == AxiosClient.HOME) return if (visit == null) redirect(request, "/Pages/SD/SD_Login.aspx") else page(request, HOME_PAGE)
            // Senza sessione o senza il token della pagina il sito risponde 400 e basta.
            if (visit == null || request.headers["rvt"] != "token-pagina") return WebResponse(request.url, 400, "")
            val body = request.body?.let(::parseJson).obj
            val action = query["Action"]
            when (action) {
                "HeaderLoad" -> { visit.parts += action; return page(request, """<span class="username">PROVA MARIA</span>""") }
                "FooterLoad" -> { visit.parts += action; return page(request, "<p></p>") }
                "DashboardLoad" -> { visit.parts += action; return page(request, links(visit.student) + """<a class="family-tile" data-action="FAMILY_VOTI">Voti</a>""") }
            }
            if (visit.parts.size < 3) return WebResponse(request.url, 400, "")
            return when (action) {
                "FAMILY_CHANGE_ALUNNO" -> { visit.student = body.str("alunnoId")!!.removePrefix("cifrato").removeSuffix("/").toInt(); html(request, links(visit.student)) }
                "FAMILY_ANAGRAFICO" -> html(request, "<table><tr><td>Cognome</td><td>PROVA</td></tr><tr><td>Nome</td><td>${students[visit.student].substringBefore(' ')}</td></tr><tr><td>Data di nascita</td><td>04/05/2010</td></tr></table>")
                "FAMILY_VOTI" -> {
                    body.str("iFrazId")?.let { visit.period = it }
                    html(request, """<input type="hidden" id="frazione" value="cifrata-${visit.period}"/><select id="fiFrazId" data-action="FAMILY_VOTI">
                        <option value="P1=">PRIMO QUADRIMESTRE (09/09/2026 - 25/01/2027)</option><option value="P2=" selected>SECONDO QUADRIMESTRE (26/01/2027 - 08/06/2027)</option></select>""")
                }
                "FAMILY_VOTI_ELENCO_LISTA" -> json(request, if (body.str("frazione") == "cifrata-P1=") VOTES else """{"draw":1,"recordsTotal":0,"recordsFiltered":0,"data":[]}""")
                "FAMILY_ASSENZE" -> html(request, """
                    <div class="panel"><div class="panel-heading">Elenco assenze da giustificare</div><table class="table"><thead><tr><th>Data</th></tr></thead><tbody><tr><td>18/11/2026</td><td>Assente</td><td>SI</td></tr></tbody></table></div>
                    <div class="panel"><div class="panel-heading">Elenco assenze giustificate</div><div class="panel-body"><table class="table"><tbody>
                      <tr><td>10/11/2026</td><td>Entrata [08:35] Autobus</td><td>NO</td></tr><tr><td>05 ottobre 2026</td><td>Uscita [12:15] Motivi familiari</td><td>SI</td></tr></tbody></table></div></div>""")
                "FAMILY_REGISTRO_CLASSE_COMPITI_LISTA" -> json(request, """{"recordsFiltered":2,"data":[
                    {"giorno":"24/11/2026","materia":"STORIA","testo":"Studiare pag. 12 &egrave; importante","verifica":"","inserito":"BIANCHI ANNA il 20/11/2026 09:12:33"},
                    {"giorno":"27/11/2026","materia":"MATEMATICA","testo":"Ripassare","verifica":"Equazioni","inserito":"ROSSI MARIO il 20/11/2026 10:00:00"}]}""")
                "FAMILY_REGISTRO_CLASSE_ARGOMENTI_LISTA" -> {
                    // Due righe alla volta, qualunque sia la lunghezza chiesta.
                    val rows = listOf("20/11/2026|MATEMATICA|Ripasso|ROSSI MARIO", "20/11/2026|STORIA|La Restaurazione|BIANCHI ANNA", "21/11/2026|INGLESE|Past simple|VERDI PAOLO")
                    json(request, """{"recordsFiltered":3,"data":[${rows.drop(body.int("start")!!.toInt()).take(2).joinToString(",") { it.split('|').let { (d, m, t, p) -> """{"giorno":"$d","materia":"$m","testo":"$t","inserito":"$p il $d 10:00:00"}""" } }}]}""")
                }
                "FAMILY_ORARIO" -> html(request, """<table id="tableOrario"><tr><td colspan="6">Orario</td></tr>
                    <tr><td>STORIA</td><td></td><td></td><td></td><td>MATEMATICA</td><td></td></tr><tr><td></td><td></td><td></td><td></td><td>MATEMATICA</td><td></td></tr><tr><td></td><td></td><td></td><td></td><td>STORIA</td><td></td></tr></table>""")
                "FAMILY_REGISTRO_CLASSE" -> if (classRegister) html(request, "<div></div>") else json(request, """{"errorcode":"-1","errormsg":"Funzione non abilitata","html":""}""")
                "FAMILY_REGISTRO_CLASSE_SETTIMANA" -> html(request, week(body.str("fdData")!!))
                "FAMILY_COMUNICAZIONI" -> html(request, """<ul>${listOf(Triple(812, "Uscita didattica", "Non letta"), Triple(811, "Orario definitivo", "Letta")).joinToString("") { (id, title, state) ->
                    """<li data-post-id="$id"><div class="col-md-2"><div class="text-center"><div>15</div><div>novembre</div><div>2026</div><span class="label">CIRCOLARE</span></div></div>
                       <div class="col-md-6"><b>$title</b><small>Pubblicata da: LA PRESIDE</small></div><span class="label label-lettura">$state</span></li>"""
                }}</ul>""")
                "BACHECA_VISUALIZZA_CIRCOLARE" -> {
                    assertEquals("812|undefined|MHx8fHw=|", query["Others"])
                    page(request, """<div class="modal-title"><div class="col-md-8"><b>Uscita didattica al museo</b></div></div><div class="modal-body"><fieldset><legend class="legend-com">Testo</legend><div>Partenza alle 8.<br>Portare il pranzo.</div></fieldset></div>
                        <button type="button" title="circolare" data-root=' 80000000000 ' data-folder="SD/BACHECHE/1/" data-filetype="0" data-storage-filename="4c75.pdf" data-source-filename="${Base64.getEncoder().encodeToString("circolare.pdf".toByteArray())}">circolare</button>
                        <select class="responseType"><option>Aderisco</option></select>""")
                }
                "DOWNLOAD_PREPARE_URL" -> {
                    val asked = parseJson(String(Base64.getDecoder().decode(request.body!!))).obj
                    assertEquals(listOf("80000000000", "SD/BACHECHE/1/", "4c75.pdf"), listOf(asked.str("root"), asked.str("folder"), asked.str("filename")))
                    json(request, """{"errorcode":"0","json":"https://file.example/firmato?x=1"}""")
                }
                else -> error("Richiesta inattesa: ${request.url}")
            }
        }

        private fun week(monday: String): String {
            val note = if (monday != "16/11/2026") "" else "<tr><td>17/11/2026<br><small>martedì</small></td><td></td><td></td><td></td><td></td><td><b>Italiano:</b> Dimentica il libro</td><td><b>INGLESE:</b> Disturba la lezione<br></td></tr>"
            return "<table id='table-rcla'><thead><tr><th>Data</th><th>Argomenti<br>delle lezioni</th><th>Compiti</th><th>Verifiche</th><th>Assenze</th><th>Annotazioni<br>del giorno</th><th>Note Disciplinari</th></tr></thead><tbody>$note</tbody></table>"
        }

        fun count(action: String) = requests.count { Regex("[?&]Action=$action(&|$)").containsMatchIn(it.url) }
    }

    private companion object {
        const val LOGIN_PAGE = """<html><body><form class="login-form" method="post"><input name="customerid"/><input name="username"/><input type="password" name="password"/><input id="customeridSpid"/></form></body></html>"""
        const val HOME_PAGE = """<html><body><input type='hidden' id='_AXToken' value='token-pagina'/><input type="hidden" id="csrfToken" value="token-modulo"/>
            <div class="page-header navbar" data-action="HeaderLoad" data-href="SD_Ajax_Get.aspx"></div><div id="page-content" class="page-content" data-action="DashboardLoad" data-href="../APP/APP_Ajax_Get.aspx"></div>
            <div class="page-footer" data-action="FooterLoad" data-href="SD_Ajax_Get.aspx"></div></body></html>"""
        const val VOTES = """{"draw":1,"recordsTotal":4,"recordsFiltered":4,"data":[
            {"id":"A|1","giorno":"20/11/2026","materia":"MATEMATICA","tipo":"Scritto","voto":"<span class='label' title='Voto: 7+ <small>(scritto)</small><br>Valore: 7,25'>7+</span>","commento":"Verifica di compr&#233;hension ","docente":"ROSSI MARIO"},
            {"id":"B|1","giorno":"21/11/2026","materia":"MATEMATICA","tipo":"Orale","voto":"<span title='Voto: +<br>Valore: 0'>+</span>","commento":"","docente":"ROSSI MARIO"},
            {"id":"C|1","giorno":"22/11/2026","materia":"RELIGIONE","tipo":"Altro","voto":"<span>OTTI</span>","commento":"","docente":"Prof C"},
            {"data":"23/11/2026","materia":"STORIA","tipo":"Orale","valutazione":"6½","docente":"BIANCHI ANNA"}]}"""
        val login = Credentials("prova", "password-di-prova", null, register = Register.axios, school = " 80000000000 ")
    }

    @Before fun cache() = DiskCache.init(RuntimeEnvironment.getApplication())

    private fun client(server: FakeAxios, credentials: Credentials = login, name: String = "prova-axios-${System.nanoTime()}") = AxiosClient(server, name, credentials)

    // MARK: Accesso

    @Test fun signsInAndRemembersTheSession() = runBlocking {
        val server = FakeAxios()
        val client = client(server)
        val saved = mutableListOf<Credentials>()
        client.onCredentialsRenewed = { saved += it }
        assertEquals("prova", client.login().ident)
        val card = client.card.load().value!!
        assertEquals("Anna Prova", card.fullName)
        assertEquals(LocalDate.of(2010, 5, 4), card.birthDate)
        // Al prossimo avvio si riparte dalla sessione salvata, senza un altro accesso.
        val again = client(server, savedAccountFrom(SavedAccount("id", saved.last(), "Anna", null).toJson())!!.credentials)
        assertEquals(4, again.grades.load().value.size)
        assertEquals(1, server.signIns)
        assertEquals("La password va solo nel modulo di accesso", listOf(AxiosClient.LOGIN), server.requests.filter { it.body?.contains("password-di-prova") == true }.map { it.url })
    }

    @Test fun refusedSignInIsSaidClearly() = runBlocking {
        try {
            client(FakeAxios().apply { password = "un'altra" }).login()
            fail("Doveva rifiutare l'accesso")
        } catch (e: APIError.WrongCredentials) {
            assertEquals("Codice della scuola, nome utente o password non validi.", e.message)
        }
        try {
            client(FakeAxios().apply { onlyIdentity = true }).login()
            fail("Doveva dire che serve SPID")
        } catch (e: APIError.Unavailable) {
            assertEquals("Questa scuola fa entrare solo con SPID o CIE.", e.message)
        }
    }

    @Test fun parentChoosesTheChild() = runBlocking {
        val server = FakeAxios(listOf("ANNA PROVA", "BEA PROVA"))
        val choice = try {
            client(server).login()
            error("Doveva chiedere lo studente")
        } catch (e: APIError.NeedsProfileChoice) { e }
        assertEquals(listOf("Anna Prova", "Bea Prova"), choice.choices.map { it.name })
        val chosen = client(server, choice.credentials!!.copy(ident = choice.choices[1].ident))
        assertEquals("Prima di leggere si passa allo studente scelto", "Bea Prova", chosen.card.load().value!!.fullName)
        assertEquals("Con le credenziali dell'errore non serve un altro accesso", 1, server.signIns)
        // Scaduta la sessione, il sito riparte dal primo figlio: si torna a quello dell'account.
        server.expireSessions()
        assertEquals(4, chosen.grades.load().value.size)
        assertEquals(2, server.count("FAMILY_CHANGE_ALUNNO"))
        try {
            client(server, login.copy(ident = "CARLA PROVA")).login()
            fail("Uno studente che non c'è più non va scambiato con un altro")
        } catch (e: APIError.Unavailable) {
            assertTrue(e.message!!.contains("non è più tra quelli"))
        }
    }

    @Test fun expiredSessionIsReopenedOnce() = runBlocking {
        val server = FakeAxios()
        val client = client(server)
        client.login()
        server.expireSessions()
        listOf(async { client.grades.load() }, async { client.absences.load() }, async { client.agenda.load() }, async { client.notices!!.load() }).awaitAll()
        assertEquals("Un solo accesso", 2, server.signIns)
    }

    @Test fun siteSessionStandsInForThePassword() = runBlocking {
        val server = FakeAxios().apply { openVisit("spid") }
        val granted = client(server, login.copy(password = "")).finishWebSignIn("${AxiosClient.HOME}?s=ABC%3d", """[["registrofamiglie.axioscloud.it","1","ASP.NET_SessionId","spid"]]""")
        val client = client(server, Credentials("", "", null, register = Register.axios, session = granted + (Credentials.SIGN_IN to "1")))
        assertEquals("PROVA MARIA", client.login().ident)
        assertEquals(4, client.grades.load().value.size)
        server.expireSessions()
        try {
            client.absences.load()
            fail("L'accesso con SPID doveva scadere")
        } catch (e: APIError.IdentityExpired) {
            assertEquals(0, server.signIns)
        }
    }

    // MARK: Dati

    @Test fun readsGradesAndAbsences() = runBlocking {
        val client = client(FakeAxios())
        val periods = client.periods.load().value
        assertEquals(listOf("Primo quadrimestre", "Secondo quadrimestre"), periods.map { it.name })
        assertEquals(LocalDate.of(2027, 1, 25), periods[0].end)
        val grades = client.grades.load().value
        assertEquals(listOf(7.25, "7+", "Scritto", "Rossi Mario", "Verifica di compréhension", 1), grades[0].let { listOf(it.value, it.displayValue, it.kind, it.teacherName, it.notes, it.periodPosition) })
        assertEquals("Il segno da solo e il giudizio non fanno media", listOf(true, false, false, true), grades.map { it.countsTowardAverage })
        assertEquals(6.5, grades[3].value!!, 0.001)
        val subjects = client.subjects.load().value
        assertEquals(listOf("Inglese", "Matematica", "Religione", "Storia"), subjects.map { it.name })
        assertEquals(grades[0].subjectId, subjects[1].id)
        assertEquals(listOf("Rossi Mario"), subjects[1].teachers)
        val absences = client.absences.load().value
        assertEquals(listOf(AbsenceKind.absence, AbsenceKind.late, AbsenceKind.earlyExit), absences.map { it.kind })
        assertEquals(listOf(false, true, true), absences.map { it.isJustified })
        assertEquals(listOf(null, "08:35", "12:15"), absences.map { it.time })
        assertEquals(listOf(null, "Autobus", "Motivi familiari"), absences.map { it.justificationReason })
        assertEquals(LocalDate.of(2026, 10, 5), absences[2].date)
    }

    @Test fun readsAgendaAndLessons() = runBlocking {
        val client = client(FakeAxios())
        val agenda = client.agenda.load().value
        assertEquals(listOf(AgendaKind.homework, AgendaKind.homework, AgendaKind.test), agenda.map { it.kind })
        assertEquals("Studiare pag. 12 è importante", agenda[0].notes)
        assertEquals("Bianchi Anna", agenda[0].authorName)
        val friday = LocalDate.of(2026, 11, 20)
        val lessons = client.lessons(friday, friday.plusDays(1)).load().value
        // L'ora viene dall'orario settimanale: due ore di seguito sono una lezione sola, e senza orario l'ora non c'è.
        assertEquals(listOf("Matematica" to 1, "Storia" to 3, "Inglese" to 0), lessons.map { it.subjectName to it.hour })
        assertEquals(listOf(2.0, 1.0, 1.0), lessons.map { it.duration })
        assertEquals(2, client.lessons(friday, friday).load().value.size)
    }

    @Test fun readsNotesOneWeekAtATime() = runBlocking {
        val server = FakeAxios()
        val name = "prova-axios-note-${System.nanoTime()}"
        val notes = client(server, name = name).notes!!.load().value
        val first = server.count("FAMILY_REGISTRO_CLASSE_SETTIMANA")
        if (Dates.schoolYear().startYear == 2026) {
            assertEquals(listOf("Dimentica il libro" to NoteCategory.NTTE, "Disturba la lezione" to NoteCategory.NTCL), notes.map { it.text to it.category })
            assertEquals(listOf("Italiano", "Inglese"), notes.map { it.authorName })
        }
        val asked = server.requests.mapNotNull { it.body?.let(::parseJson).obj.str("fdData") }.map { LocalDate.parse(it, DateTimeFormatter.ofPattern("dd/MM/yyyy")) }
        assertTrue(asked.all { it.dayOfWeek == DayOfWeek.MONDAY })
        assertEquals("Dopo la prima volta bastano le ultime due settimane", notes, client(server, name = name).notes!!.load().value)
        assertTrue(server.count("FAMILY_REGISTRO_CLASSE_SETTIMANA") - first <= 2)
        assertTrue("La scuola può non mostrare il registro", client(FakeAxios().apply { classRegister = false }).notes!!.load().value.isEmpty())
    }

    @Test fun readsNoticesWithTheirFiles() = runBlocking {
        val server = FakeAxios()
        val client = client(server)
        val (trip, timetable) = client.notices!!.load().value
        assertEquals(listOf("Uscita didattica", "Circolare", LocalDate.of(2026, 11, 15)), listOf(trip.title, trip.category, trip.publishedAt!!.toLocalDate()))
        assertFalse(trip.isRead)
        assertTrue(timetable.isRead)
        val detail = client.openNotice(trip)
        assertEquals("Uscita didattica al museo", detail.title)
        assertTrue(detail.text!!, detail.text!!.startsWith("Partenza alle 8.\nPortare il pranzo.") && detail.text!!.contains("chiede una risposta"))
        assertTrue("Aperta in BCW non resta da leggere", client.notices!!.load().value.first().isRead)
        val file = client.downloadAttachment(trip, detail.attachments!!.single())
        assertEquals("circolare.pdf", file.name)
        assertNull("I cookie di Axios non vanno al server del file", server.requests.last().headers["Cookie"])
    }

    @Test fun offlineShowsTheLastCopy() = runBlocking {
        val server = FakeAxios()
        val name = "prova-axios-copia"
        val saved = client(server, name = name).let { it.grades.load(); it.agenda.load(); it.credentials!! }
        server.offline = true
        val client = client(server, saved, name)
        assertTrue(client.grades.load().fromCache)
        assertEquals(3, client.agenda.load().value.size)
        try {
            client(server).absences.load()
            fail("Senza copia doveva dire che manca la rete")
        } catch (e: APIError.Offline) {
            assertEquals("Impossibile contattare Axios.", e.message)
        }
    }
}
