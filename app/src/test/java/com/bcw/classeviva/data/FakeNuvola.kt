package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.obj
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.delay
import java.net.URLDecoder
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Collections

/** L'API di Nuvola con dati inventati. Il token di rinnovo vale una volta sola, come quello vero. */
internal class FakeNuvola(private val students: List<String> = listOf("Anna")) : WebTransport {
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

    companion object {
        private const val VOTES = """{"valori":[
            {"data":"2026-11-20T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"SCRITTO","valutazione":"7½","valutazioneMatematica":"7.50","faMedia":true,"peso":"50%","descrizione":"Verifica","nomeMateria":"MATEMATICA","idMateria":501,"idFrazioneTemporale":11},
            {"data":"2026-11-21T00:00:00+01:00","docente":"ROSSI MARIO","tipologia":"ORALE","valutazione":"6-","valutazioneMatematica":null,"faMedia":false,"peso":1.0,"descrizione":"","nomeMateria":"MATEMATICA","idMateria":501,"idFrazioneTemporale":11},
            {"data":"2026-11-22T00:00:00+01:00","docente":"BIANCHI ANNA","tipologia":"ORALE","valutazione":"Buono","faMedia":true,"nomeMateria":"STORIA","idMateria":502,"idFrazioneTemporale":12}]}"""
        /** Un giorno di scuola tra quelli che si aggiornano sempre. */
        val dueDay: LocalDate = Dates.today().plusDays(3).let { if (it.dayOfWeek == DayOfWeek.SUNDAY) it.plusDays(1) else it }
    }
}
