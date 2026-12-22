package com.bcw.classeviva.data

import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.util.StableID
import com.bcw.classeviva.util.arr
import com.bcw.classeviva.util.bool
import com.bcw.classeviva.util.child
import com.bcw.classeviva.util.dbl
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.list
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.nilIfEmpty
import com.bcw.classeviva.util.obj
import com.bcw.classeviva.util.sentenceCased
import com.bcw.classeviva.util.str
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * didUP (Argo), attraverso l'API di didUP Famiglia Web. Si entra sul portale di Argo (OAuth con PKCE) con
 * codice della scuola, nome utente e password; un secondo accesso sull'API dà un profilo per ogni figlio.
 * Quasi tutto arriva da una richiesta sola, `dashboard/dashboard`.
 *
 * Il protocollo viene da https://github.com/Rocciadura/didupapi-wrapper e da
 * https://github.com/dddevid/volta (licenza MIT), non da una documentazione di Argo.
 */
class DidupClient(web: WebTransport, cacheNamespace: String, saved: Credentials?) :
    WebRegisterClient(Register.didup, web, cacheNamespace, saved) {
    companion object {
        const val API = "https://didattica.portaleargo.it/famiglia/api/"
        const val AUTH = "https://auth.portaleargo.it/oauth2/auth"
        const val TOKEN = "https://auth.portaleargo.it/oauth2/token"
        const val LOGIN = "https://www.portaleargo.it/auth/sso/login"
        const val CLIENT_ID = "72fd6dea-d0ab-4bb9-8eaa-3ac24c84886c"
        const val REDIRECT = "it.argosoft.didup.famiglia.new://login-callback"
        /** Le comunicazioni della bacheca personale, distinte da quelle della classe. */
        private const val PERSONAL_NOTICE = "alunno"
        /** La versione che dichiara il sito di didUP Famiglia: Argo rifiuta (410) quelle troppo vecchie. */
        private const val CLIENT_VERSION = "4.3.1"
        private const val SCOPES = "openid offline profile user.roles argo"

        /** Dove comincia un accesso: `verifier` è il segreto che serve poi a finirlo (PKCE), `state` torna uguale alla fine. */
        fun authorizationURL(verifier: String, state: String = randomText(22)): String = AUTH + "?" + WebRequest.formBody(listOf(
            "redirect_uri" to REDIRECT, "client_id" to CLIENT_ID, "response_type" to "code", "prompt" to "login", "state" to state,
            "nonce" to randomText(22), "scope" to SCOPES, "code_challenge_method" to "S256",
            "code_challenge" to Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())),
        ))
        private val expiryFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }

    // MARK: Accesso

    private object Key {
        const val access = "access"; const val refresh = "refresh"; const val expires = "expires"
        const val token = "token"; const val school = "school"; const val options = "options"
    }

    private fun isValid(session: Map<String, String>) = (session[Key.expires]?.toLongOrNull() ?: 0) > Instant.now().epochSecond + 60
    override val hasSession: Boolean get() = session[Key.token] != null && isValid(session)

    override suspend fun performLogin(c: Credentials): LoginResponse {
        // Un accesso appena fatto, a cui manca solo il profilo.
        val fresh = c.session.takeIf { it[Key.access] != null && it[Key.token] == null && isValid(it) }
        val renewed = fresh ?: c.session[Key.refresh]?.let { renew(it, c) }
        if (renewed != null) try {
            return openProfile(c, renewed)
        } catch (e: APIError.NotAuthenticated) {
            // La sessione è finita prima del previsto: si rientra con la password.
        }
        if (c.password.isEmpty()) throw APIError.IdentityExpired
        return openProfile(c, authorize(c))
    }

    /** Il codice con cui il portale di Argo chiude un accesso fatto sulla sua pagina (SPID, CIE o password). */
    override suspend fun finishWebSignIn(address: String, secret: String): Map<String, String> = exchange(address, secret)

    /** Token nuovi con quello di rinnovo, che vale una volta sola; `null` se Argo non lo accetta più. */
    private suspend fun renew(refresh: String, c: Credentials): Map<String, String>? {
        val response = WebSession(web, register.title).send(WebRequest.form(TOKEN, listOf("grant_type" to "refresh_token", "refresh_token" to refresh, "client_id" to CLIENT_ID)))
        if (response.status >= 500) throw APIError.Server(response.status, "")
        val granted = grantedTokens(response, refresh) ?: return null
        // Subito: se il resto dell'accesso non riesce, quello di prima è già bruciato.
        adopt(c, granted)
        return granted
    }

    private suspend fun authorize(c: Credentials): Map<String, String> {
        val school = c.school?.trim()?.ifEmpty { null } ?: throw APIError.WrongCredentials("Scrivi il codice della scuola.")
        val site = WebSession(web, register.title)
        val verifier = randomText(64)
        val loginPage = site.send(WebRequest(authorizationURL(verifier))).location ?: throw unexpected()
        val loginChallenge = queryValue(loginPage, "login_challenge") ?: throw unexpected()
        // Dal modulo all'app passano dei reindirizzamenti e, da fine ottobre 2026, una pagina "Accesso completato"
        // da cui continuare o un consenso da confermare: può arrivare subito, come risposta alla password.
        var next: WebRequest? = WebRequest.form(LOGIN, listOf(
            "challenge" to loginChallenge, "client_id" to CLIENT_ID, "prefill" to "false", "famiglia_customer_code" to school,
            "username" to c.username, "password" to c.password, "login" to "true",
        ))
        repeat(7) {
            val (url, page) = site.follow(next ?: throw unexpected()) { it.startsWith(REDIRECT) }
            val content = page?.let { WebPage(it.text, url) }
            val callback = if (content == null) url else content.address("$REDIRECT?")
            if (callback != null) return exchange(callback, verifier)
            if (page!!.status >= 500) throw APIError.Server(page.status, "")
            if (content!!.asksPassword || page.status in setOf(400, 401, 403)) throw wrongCredentials()
            next = content.address("$AUTH?")?.takeIf { it.contains("_verifier=") }?.let { WebRequest(it) } ?: content.nextStep()
        }
        throw unexpected()
    }

    private suspend fun exchange(callback: String, verifier: String): Map<String, String> {
        val code = queryValue(callback, "code")
            ?: throw APIError.Unavailable("didUP ha rifiutato l'accesso" + (queryValue(callback, "error_description")?.let { ": $it" } ?: "."))
        val response = WebSession(web, register.title).send(WebRequest.form(TOKEN, listOf(
            "code" to code, "grant_type" to "authorization_code", "redirect_uri" to REDIRECT, "code_verifier" to verifier, "client_id" to CLIENT_ID,
        )))
        return grantedTokens(response, null) ?: throw unexpected()
    }

    private fun grantedTokens(response: WebResponse, previousRefresh: String?): Map<String, String>? {
        val json = response.json.obj?.takeIf { response.isSuccess } ?: return null
        val access = json.str("access_token") ?: return null
        val expires = Instant.now().epochSecond + (json.int("expires_in") ?: 3600)
        return buildMap {
            put(Key.access, access)
            put(Key.expires, expires.toString())
            (json.str("refresh_token") ?: previousRefresh)?.let { put(Key.refresh, it) }
        }
    }

    /** Il secondo accesso, sull'API: dà un profilo per ogni figlio e si sceglie quello dell'account. */
    private suspend fun openProfile(c: Credentials, granted: Map<String, String>): LoginResponse {
        val json = send("POST", "login", obj("lista-opzioni-notifiche" to "{}", "lista-x-auth-token" to "[]", "clientID" to randomText(163)), granted)
        val profiles = json.obj.list("data") { it }.filter { !it.bool("profiloDisabilitato") }.mapNotNull { entry ->
            val token = entry.str("token") ?: return@mapNotNull null
            val opened = granted + buildMap {
                put(Key.token, token)
                entry.str("codMin")?.let { put(Key.school, it) }
                // Le preferenze delle notifiche dell'app di Argo, che la richiesta dei dati vuole indietro.
                put(Key.options, JsonObject(entry.list("opzioni") { it }.mapNotNull { o -> o.str("chiave")?.let { it to (o["valore"] ?: JsonNull) } }.toMap()).toString())
            }
            val data = send("GET", "profilo", null, opened).obj.child("data")
            val student = data.child("alunno")
            Profile(
                student.str("alunnoPK") ?: student.str("pk") ?: "${entry.str("codMin") ?: ""}|${student.str("nominativo") ?: ""}",
                student.str("nome") ?: student.str("nominativo"), student.str("cognome"), schoolName(data), opened,
            )
        }
        return enter(c, profiles, granted)
    }

    private fun wrongCredentials() = APIError.WrongCredentials("Codice della scuola, nome utente o password non validi.")

    // MARK: Richieste

    private suspend fun send(method: String, path: String, body: JsonObject?, session: Map<String, String>): JsonElement {
        val url = API + path
        val headers = buildMap {
            put("Accept", "application/json")
            put("argo-client-version", CLIENT_VERSION)
            put("os-type", "WEB")
            session[Key.access]?.let { put("Authorization", "Bearer $it") }
            session[Key.expires]?.toLongOrNull()?.let { put("x-date-exp-auth", expiryFormat.format(Instant.ofEpochSecond(it).atZone(ZoneId.of("Europe/Rome")))) }
            session[Key.token]?.let { put("x-auth-token", it) }
            session[Key.school]?.let { put("x-cod-min", it) }
        }
        val request = WebRequest(url, method, headers, if (method == "POST") (body ?: JsonObject(emptyMap())).toString() else null, WebRequest.JSON)
        var response = WebSession(web, register.title).send(request)
        // I server di Argo a volte non rispondono al primo colpo. Qui le richieste leggono soltanto.
        if (response.status in 502..504) {
            delay(1000)
            response = WebSession(web, register.title).send(request)
        }
        val json = response.json
        val message = json.obj.str("msg")?.trim()?.ifEmpty { null }
        if (response.status == 401 || response.status == 403) throw APIError.NotAuthenticated
        if (response.status == 410) throw APIError.Unavailable("Argo non accetta più questa versione di BCW: aggiorna l'app.")
        if (!response.isSuccess) throw APIError.Server(response.status, message ?: "")
        if (json == null) throw unexpected()
        if (json.obj?.get("success").let { it is JsonPrimitive && it.content == "false" }) throw APIError.Unavailable(message ?: "didUP non ha accettato la richiesta.")
        return json
    }

    private suspend fun api(method: String, path: String, body: JsonObject? = null): JsonElement = authenticated { send(method, path, body, it) }

    // MARK: Letture

    override val card = reading("profilo", { card(it.obj.child("data")) }) { api("GET", "profilo") }

    /** Voti, assenze, registro e bacheca arrivano insieme. */
    private val dashboard = Source("dashboard") {
        authenticated { send("POST", "dashboard/dashboard", obj("dataultimoaggiornamento" to "2000-01-01 00:00:00.000", "opzioni" to (it[Key.options] ?: "{}")), it) }
            .also { if (dashboardData(it) == null) throw unexpected() }
    }

    private fun <T> fromDashboard(parse: suspend (JsonObject) -> T) = dashboard.reading { parse(dashboardData(it) ?: throw unexpected()) }

    override val periods = fromDashboard(DidupParser::periods)
    override val subjects = fromDashboard(DidupParser::subjects)
    override val grades = fromDashboard(DidupParser::grades)
    override val absences = fromDashboard(DidupParser::absences)
    override val agenda = fromDashboard(DidupParser::agenda)
    override val notices = fromDashboard { notices(it, opened()) }
    override val notes = fromDashboard { DidupParser.notes(it, opened()) }
    override fun lessons(from: LocalDate, to: LocalDate) = fromDashboard { data -> DidupParser.lessons(data).filter { it.date in from..to } }

    private fun card(data: JsonObject?): Card? {
        val student = data.child("alunno") ?: return null
        return Card(
            ident = credentials?.ident ?: "", usrType = "", firstName = student.str("nome") ?: "", lastName = student.str("cognome") ?: "",
            birthDate = null, fiscalCode = null, schoolCode = session[Key.school], schoolName = schoolName(data), schoolDedication = null,
            schoolCity = null, schoolProvince = null, miurSchoolCode = null,
        )
    }

    // MARK: Bacheca

    private fun notices(data: JsonObject, opened: Set<Long>): List<Notice> {
        val shared = data.list("bacheca") { b ->
            val files = b.list("listaAllegati") { it }.mapIndexed { index, a -> NoticeAttachment(fileName(a) ?: "Allegato ${index + 1}", index + 1, ref = a.str("pk")) }
            val until = DidupParser.day(b, "dataScadAdesione")?.let { " entro il ${Fmt.dayMonth(it)}" } ?: ""
            notice(b, "", files, opened, pending = listOfNotNull(
                "La scuola chiede la presa visione: dalla su didUP.".takeIf { b.bool("pvRichiesta") && !b.bool("isPresaVisione") },
                "La scuola chiede se aderisci$until: rispondi su didUP.".takeIf { b.bool("adRichiesta") && !b.bool("isPresaAdesioneConfermata") },
            ))
        }
        val personal = data.list("bachecaAlunno") { b ->
            val file = b.str("pk")?.let { pk -> fileName(b)?.let { NoticeAttachment(it, 1, ref = pk) } }
            notice(b, PERSONAL_NOTICE, listOfNotNull(file), opened, pending = emptyList())
        }
        return shared + personal
    }

    private fun fileName(o: JsonObject) = o.str("nomeFile").nilIfEmpty() ?: o.str("descrizioneFile").nilIfEmpty()

    private fun notice(b: JsonObject, code: String, files: List<NoticeAttachment>, opened: Set<Long>, pending: List<String>): Notice? {
        val message = DidupParser.clean(b.str("messaggio"))
        val date = DidupParser.day(b, "data", "datEvento")
        val link = b.str("url").nilIfEmpty()
        if (message.isEmpty() && files.isEmpty() && link == null) return null
        val id = DidupParser.id(b.str("pk") ?: "bacheca|$code|$date|$message|${files.firstOrNull()?.fileName}")
        return notice(
            id, date,
            // didUP non ha un titolo: si usa la prima riga, e il testo intero si legge aprendola.
            title = message.lineSequence().firstOrNull().nilIfEmpty() ?: files.firstOrNull()?.fileName ?: "Comunicazione",
            text = listOf(message, link, b.str("autore").nilIfEmpty()?.let { "Pubblicata da ${it.nameCased()}" }),
            category = b.str("categoria").nilIfEmpty()?.sentenceCased() ?: if (code == PERSONAL_NOTICE) "Bacheca personale" else "Altro",
            files = files, isRead = pending.isEmpty() || id in opened, code = code, validTo = DidupParser.day(b, "dataScadenza"), pending = pending,
        )
    }

    override suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment): DownloadedFile {
        val data = dashboardData(dashboard.load().value) ?: throw unexpected()
        val path = if (notice.eventCode == PERSONAL_NOTICE) "famiglia/downloadallegatobachecaalunno" else "famiglia/downloadallegatobacheca"
        val answer = api("POST", path, obj("uid" to attachment.ref, "pkScheda" to data.str("pk"))).obj
        val url = (answer.str("url") ?: answer.child("data").str("url"))?.trim()?.ifEmpty { null } ?: throw APIError.Unavailable("didUP non ha dato il file.")
        // L'indirizzo è firmato e vale poco: niente token di didUP, che può mandare a un altro server.
        val (_, response) = WebSession(web, register.title).follow(WebRequest(resolveURL(API, url) ?: throw unexpected()))
        if (response == null || !response.isSuccess) throw APIError.Server(response?.status ?: 0, "")
        return response.file(attachment.fileName)
    }
}

private val random = SecureRandom()
internal fun randomText(length: Int): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    return String(CharArray(length) { alphabet[random.nextInt(alphabet.length)] })
}

private fun queryValue(url: String, name: String): String? = url.substringAfter('?', "").substringBefore('#').split('&')
    .firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.ifEmpty { null }

private fun schoolName(data: JsonObject?): String? = data.child("scheda").child("scuola").str("descrizione").nilIfEmpty()

/** Il contenuto di `dashboard/dashboard`: il primo elemento di `data.dati`. */
private fun dashboardData(json: JsonElement): JsonObject? = json.obj.child("data")?.get("dati")?.arr?.firstOrNull().obj

/** Dalla risposta di didUP ai modelli di BCW. I codici (`pk…`) sono stringhe: gli id di BCW se ne ricavano. */
internal object DidupParser {
    fun id(vararg parts: String?) = StableID.make("didup", *parts.map { it ?: "" }.toTypedArray())
    fun day(o: JsonObject, vararg keys: String): LocalDate? = keys.firstNotNullOfOrNull { key -> o.str(key)?.let(::registerDay) }

    fun clean(text: String?) = (text ?: "").replace("\r", "").trim()

    private class PeriodEntry(val pk: String?, val period: Period)

    private fun periodEntries(data: JsonObject): List<PeriodEntry> = data.list("listaPeriodi") { it }
        // "Scrutinio finale" e "tutto l'anno" non sono periodi con i loro voti.
        .filter { !it.bool("isScrutinioFinale") && it.str("codPeriodo")?.trim() !in setOf("SF", "*") }
        .mapNotNull { p -> (day(p, "datInizio", "dataInizio"))?.let { it to p } }.sortedBy { it.first }
        .mapIndexed { index, (start, p) ->
            PeriodEntry(p.str("pkPeriodo"), Period(index + 1, p.str("codPeriodo") ?: "", (p.str("descrizione") ?: "Periodo ${index + 1}").sentenceCased(), null, false, start, day(p, "datFine", "dataFine")))
        }

    fun periods(data: JsonObject): List<Period> = periodEntries(data).map { it.period }

    fun subjects(data: JsonObject): List<Subject> {
        val teachers = data.list("listaDocentiClasse") { it }
        return data.list("listaMaterie") { it }.mapIndexedNotNull { index, m ->
            val pk = m.str("pk") ?: return@mapIndexedNotNull null
            val name = m.str("materia") ?: return@mapIndexedNotNull null
            val taught = teachers.filter { t -> t["materie"].arr.orEmpty().any { (it as? JsonPrimitive)?.content.let { v -> v == pk || v.equals(name, ignoreCase = true) } } }
            Subject(id(pk), name.sentenceCased(), index.toLong(), taught.map { "${it.str("desCognome") ?: ""} ${it.str("desNome") ?: ""}".trim().nameCased() })
        }
    }

    fun grades(data: JsonObject): List<Grade> {
        val names = data.list("listaMaterie") { it }.associate { it.str("pk") to it.str("materia") }
        val periods = periodEntries(data)
        return data.list("voti") { v ->
            val date = day(v, "datGiorno", "datEvento") ?: return@list null
            val subject = (v.str("desMateria").nilIfEmpty() ?: names[v.str("pkMateria")] ?: "Materia").sentenceCased()
            val period = periods.firstOrNull { it.pk != null && it.pk == v.str("pkPeriodo") }?.period ?: periods.firstOrNull { it.period.contains(date) }?.period
            // Le annotazioni ("G", "AM"…) arrivano con valore 0, che non è un voto.
            val value = v.dbl("valore")?.takeIf { v.str("codTipo")?.trim()?.uppercase() != "N" && it > 0 }
            Grade(
                id = id(v.str("pk") ?: "$subject|$date|${v.str("codCodice")}|${v.str("prgVoto")}"), subjectId = id(v.str("pkMateria") ?: subject), subjectName = subject,
                code = "", date = date, value = value,
                displayValue = v.str("codCodice").nilIfEmpty() ?: v.str("descrizioneVoto").nilIfEmpty() ?: GradeFormat.short(value),
                notes = listOfNotNull(clean(v.str("descrizioneProva")).nilIfEmpty(), clean(v.str("desCommento")).nilIfEmpty()).joinToString("\n").nilIfEmpty(),
                color = "", canceled = false, underlined = false, periodPosition = period?.position ?: 0, periodName = period?.name ?: "",
                componentName = when (v.str("codVotoPratico")?.trim()?.uppercase()) { "S" -> "Scritto"; "N", "O" -> "Orale"; "P" -> "Pratico"; else -> null },
                weight = v.dbl("numMedia")?.takeIf { it > 0 }, noAverage = v.bool("faMenoMedia"), teacherName = v.str("docente").nilIfEmpty()?.nameCased(), skillDescription = null,
            )
        }
    }

    fun absences(data: JsonObject): List<Absence> = data.list("appello") { a ->
        val date = day(a, "data", "datEvento") ?: return@list null
        val code = when (a.str("codEvento")?.trim()?.uppercase()) { "A" -> "ABA0"; "I", "R" -> "ABR0"; "U" -> "ABU0"; else -> return@list null }
        val justified = a.bool("giustificata") || (a["daGiustificare"].let { it != null && it !is JsonNull } && !a.bool("daGiustificare"))
        Absence(
            id(a.str("pk") ?: "$code|$date"), code, date, hour = null, value = null, isJustified = justified,
            justificationReason = clean(a.str("commentoGiustificazione")).nilIfEmpty() ?: clean(a.str("descrizione")).nilIfEmpty(),
        )
    }

    private class LessonEntry(val json: JsonObject, val date: LocalDate, val subject: String, val teacher: String, val subjectId: Long)

    private fun register(data: JsonObject): List<LessonEntry> = data.list("registro") { r ->
        val date = day(r, "datGiorno", "datEvento") ?: return@list null
        val subject = (r.str("materia").nilIfEmpty() ?: "Lezione").sentenceCased()
        LessonEntry(r, date, subject, r.str("docente").nameCased().trim(), id(r.str("pkMateria") ?: subject))
    }

    fun lessons(data: JsonObject): List<Lesson> = register(data).map { l ->
        val hour = (l.json.int("ora") ?: 0).toInt()
        Lesson(
            id(l.json.str("pk") ?: "${l.date}|$hour|${l.subject}"), l.date, "", hour, 1.0, classDescription = null, authorName = l.teacher,
            subjectId = l.subjectId, subjectName = l.subject, type = "", topic = clean(l.json.str("attivita")),
        )
    }

    /** I compiti, che didUP scrive nel registro il giorno in cui sono assegnati, e i promemoria della classe. */
    fun agenda(data: JsonObject): List<AgendaEvent> {
        val homework = register(data).flatMap { l ->
            l.json.list("compiti") { h ->
                val due = h.str("dataConsegna")?.let(::registerDay) ?: l.date
                val text = clean(h.str("compito")).nilIfEmpty() ?: return@list null
                AgendaEvent(
                    id("compito", l.subject, due.toString(), text), "AGHW", due.atStartOfDay(), due.atStartOfDay(), isFullDay = true, notes = text, authorName = l.teacher,
                    classDescription = null, subjectId = l.subjectId, subjectName = l.subject, homeworkId = null, kind = AgendaKind.homework,
                )
            }
        }
        val reminders = data.list("promemoria") { p ->
            val date = day(p, "datGiorno", "datEvento") ?: return@list null
            if (p.str("flgVisibileFamiglia")?.trim()?.uppercase() == "N") return@list null
            val text = clean(p.str("desAnnotazioni"))
            val start = registerTime(p.str("oraInizio"))
            val end = registerTime(p.str("oraFine"))?.takeIf { start != null && it > start }
            val begin = LocalDateTime.of(date, start ?: LocalTime.MIDNIGHT)
            AgendaEvent(
                id(p.str("pk") ?: "promemoria|$date|$text"), "AGNT", begin, if (end != null) LocalDateTime.of(date, end) else begin, isFullDay = start == null, notes = text,
                authorName = p.str("docente").nameCased().trim(), classDescription = null, subjectId = null, subjectName = null, homeworkId = null, kind = agendaKind(text, hasSubject = false),
            )
        }
        // La stessa consegna può essere scritta in più ore della stessa materia.
        return (homework + reminders).distinctBy { it.id }.sortedBy { it.begin }
    }

    fun notes(data: JsonObject, opened: Set<Long>): List<Note> = data.list("noteDisciplinari") { n ->
        if (n.bool("isAnnullata") || n.bool("flgAnnullata")) return@list null
        val date = day(n, "datNota", "datGiorno", "data", "datEvento") ?: return@list null
        val text = clean(n.str("desDescrizione").nilIfEmpty() ?: n.str("desNota").nilIfEmpty() ?: n.str("descrizione"))
        val id = id(n.str("pk") ?: "nota|$date|$text")
        Note(
            id, text, date, n.str("docente").nameCased().trim(), isRead = n.bool("isVisualizzata") || id in opened,
            category = if (n.str("flgTipo")?.trim()?.uppercase() == "G") NoteCategory.NTTE else NoteCategory.NTCL,
        )
    }.sortedByDescending { it.date }
}
