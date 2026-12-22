package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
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
class DidupClient(web: WebTransport, cacheNamespace: String, credentials: Credentials?) :
    WebRegisterClient(Register.didup, web, cacheNamespace, credentials) {
    companion object {
        const val API = "https://didattica.portaleargo.it/famiglia/api/"
        const val AUTH = "https://auth.portaleargo.it/oauth2/auth"
        const val TOKEN = "https://auth.portaleargo.it/oauth2/token"
        const val LOGIN = "https://www.portaleargo.it/auth/sso/login"
        const val CLIENT_ID = "72fd6dea-d0ab-4bb9-8eaa-3ac24c84886c"
        const val REDIRECT = "it.argosoft.didup.famiglia.new://login-callback"
        private const val SCOPES = "openid offline profile user.roles argo"

        /** Dove comincia un accesso: `verifier` è il segreto che serve poi a finirlo (PKCE). */
        fun authorizationURL(verifier: String): String = AUTH + "?" + WebRequest.formBody(listOf(
            "redirect_uri" to REDIRECT, "client_id" to CLIENT_ID, "response_type" to "code", "prompt" to "login", "state" to randomText(22),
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
        val answer = site.send(WebRequest.form(LOGIN, listOf(
            "challenge" to loginChallenge, "client_id" to CLIENT_ID, "prefill" to "false", "famiglia_customer_code" to school,
            "username" to c.username, "password" to c.password, "login" to "true",
        )))
        if (answer.status >= 500) throw APIError.Server(answer.status, "")
        var next: WebRequest? = answer.location?.let { WebRequest(it) } ?: throw wrongCredentials()
        // Dal portale all'app passano altri reindirizzamenti e, a volte, una pagina con il consenso da confermare.
        repeat(6) {
            val (url, page) = site.follow(next ?: throw unexpected()) { it.startsWith(REDIRECT) }
            val callback = if (page == null) url else WebPage(page.text, url).address("$REDIRECT?")
            if (callback != null) return exchange(callback, verifier)
            if (page!!.status >= 500) throw APIError.Server(page.status, "")
            val content = WebPage(page.text, url)
            if (content.forms.any { it.hasPassword }) throw wrongCredentials()
            next = content.nextStep()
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
        class Profile(val session: Map<String, String>, val data: JsonObject?) {
            val student = data.child("alunno")
            val id get() = student.str("alunnoPK") ?: student.str("pk") ?: "${session[Key.school] ?: ""}|${student.str("nominativo") ?: ""}"
            val name get() = studentName(student)
        }
        val json = send("POST", "login", obj("lista-opzioni-notifiche" to "{}", "lista-x-auth-token" to "[]", "clientID" to randomText(163)), granted)
        val profiles = json.child("root").list("data") { it }.filter { !it.bool("profiloDisabilitato") }.mapNotNull { entry ->
            val token = entry.str("token") ?: return@mapNotNull null
            val opened = granted + buildMap {
                put(Key.token, token)
                entry.str("codMin")?.let { put(Key.school, it) }
                // Le preferenze delle notifiche dell'app di Argo, che la richiesta dei dati vuole indietro.
                put(Key.options, JsonObject(entry.list("opzioni") { it }.mapNotNull { o -> o.str("chiave")?.let { it to (o["valore"] ?: JsonNull) } }.toMap()).toString())
            }
            Profile(opened, send("GET", "profilo", null, opened)["root"].obj.child("data"))
        }
        if (profiles.isEmpty()) throw APIError.Unavailable("In questo account di didUP non c'è nessuno studente attivo.")
        val chosen = if (c.ident != null) profiles.firstOrNull { it.id == c.ident } ?: throw APIError.Unavailable("Lo studente di questo account non è più tra quelli di didUP.")
        else profiles.singleOrNull() ?: throw APIError.NeedsProfileChoice(profiles.map { LoginChoice(it.id, it.name, schoolName(it.data) ?: "") }, c.copy(session = granted + c.session.filterKeys { it == Credentials.SIGN_IN }))
        adopt(c.copy(ident = chosen.id), chosen.session)
        return LoginResponse(chosen.id, chosen.student.str("nome"), chosen.student.str("cognome"), null, null, emptyList())
    }

    private fun wrongCredentials() = APIError.WrongCredentials("Codice della scuola, nome utente o password non validi.")

    // MARK: Richieste

    /** Una richiesta all'API: `{"root": …}` con la risposta, che può anche essere un elenco. */
    private suspend fun send(method: String, path: String, body: JsonObject?, session: Map<String, String>): JsonObject {
        val url = API + path
        val headers = buildMap {
            put("Accept", "application/json")
            put("argo-client-version", "4.1.0")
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
        if (!response.isSuccess) throw APIError.Server(response.status, message ?: "")
        if (json == null) throw unexpected()
        if (json.obj?.get("success").let { it is JsonPrimitive && it.content == "false" }) throw APIError.Unavailable(message ?: "didUP non ha accettato la richiesta.")
        return JsonObject(mapOf("root" to json))
    }

    /** Una richiesta con la sessione dell'account: se viene rifiutata si rientra una volta sola. */
    private suspend fun api(method: String, path: String, body: JsonObject? = null): JsonElement {
        ensureSession()
        val used = session
        return try {
            send(method, path, body, used)
        } catch (e: APIError.NotAuthenticated) {
            renewSession(used)
            send(method, path, body, session)
        }.getValue("root")
    }

    // MARK: Letture

    override val card = reading("profilo", { card(it.obj.child("data")) }) { api("GET", "profilo") }

    /** Voti, assenze, registro e bacheca arrivano insieme. */
    private val dashboard = Source("dashboard") {
        ensureSession()
        api("POST", "dashboard/dashboard", obj("dataultimoaggiornamento" to "2000-01-01 00:00:00.000", "opzioni" to (session[Key.options] ?: "{}")))
            .also { if (dashboardData(it) == null) throw unexpected() }
    }

    private fun <T> fromDashboard(parse: suspend (JsonObject) -> T) = dashboard.reading { parse(dashboardData(it) ?: throw unexpected()) }

    override val periods = fromDashboard(DidupParser::periods)
    override val subjects = fromDashboard(DidupParser::subjects)
    override val grades = fromDashboard(DidupParser::grades)
    override val absences = fromDashboard(DidupParser::absences)
    override val agenda = fromDashboard(DidupParser::agenda)
    override val notices = fromDashboard { DidupParser.notices(it, opened()) }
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

    // MARK: Operazioni

    override suspend fun openNotice(notice: Notice, join: Boolean?, sign: Boolean?, text: String?): NoticeDetail {
        // Il testo è già arrivato con l'elenco. La presa visione ufficiale si dà solo su didUP.
        markOpened(notice.id)
        return NoticeDetail(title = null, text = notice.text, joined = false, signed = false, replyText = null)
    }

    override suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment): DownloadedFile {
        val data = dashboardData(dashboard.load().value) ?: throw unexpected()
        val path = if (notice.eventCode == DidupParser.PERSONAL_NOTICE) "famiglia/downloadallegatobachecaalunno" else "famiglia/downloadallegatobacheca"
        val answer = api("POST", path, obj("uid" to attachment.ref, "pkScheda" to data.str("pk"))).obj
        val url = (answer.str("url") ?: answer.child("data").str("url"))?.trim()?.ifEmpty { null } ?: throw APIError.Unavailable("didUP non ha dato il file.")
        // L'indirizzo è firmato e vale poco: niente token di didUP, che può mandare a un altro server.
        val (_, response) = WebSession(web, register.title).follow(WebRequest(resolveURL(API, url) ?: throw unexpected()))
        if (response == null || !response.isSuccess) throw APIError.Server(response?.status ?: 0, "")
        return response.file(attachment.fileName)
    }

    override suspend fun readNote(note: Note): String? {
        markOpened(note.id)
        return null
    }
}

private val random = SecureRandom()
private fun randomText(length: Int): String {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    return String(CharArray(length) { alphabet[random.nextInt(alphabet.length)] })
}

private fun queryValue(url: String, name: String): String? = url.substringAfter('?', "").substringBefore('#').split('&')
    .firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.ifEmpty { null }

private fun studentName(student: JsonObject?): String =
    listOfNotNull(student.str("nome"), student.str("cognome")).joinToString(" ").trim().ifEmpty { student.str("nominativo") ?: "" }.nameCased()

private fun schoolName(data: JsonObject?): String? = data.child("scheda").child("scuola").str("descrizione").nilIfEmpty()

/** Il contenuto di `dashboard/dashboard`: il primo elemento di `data.dati`. */
private fun dashboardData(json: JsonElement): JsonObject? = json.obj.child("data")?.get("dati")?.arr?.firstOrNull().obj

/** Dalla risposta di didUP ai modelli di BCW. I codici (`pk…`) sono stringhe: gli id di BCW se ne ricavano. */
internal object DidupParser {
    /** Le comunicazioni della bacheca personale, distinte da quelle della classe. */
    const val PERSONAL_NOTICE = "alunno"

    private fun id(vararg parts: String?) = StableID.make("didup", *parts.map { it ?: "" }.toTypedArray())
    private fun flag(o: JsonObject, key: String) = o.bool(key)
    private fun day(o: JsonObject, vararg keys: String): LocalDate? = keys.firstNotNullOfOrNull { key -> o.str(key)?.let(::day) }

    /** `AAAA-MM-GG` (anche con l'ora) e, in qualche campo, `GG/MM/AAAA`. */
    fun day(text: String): LocalDate? {
        val value = text.trim()
        Regex("^(\\d{1,2})/(\\d{1,2})/(\\d{4})").find(value)?.destructured?.let { (d, m, y) -> return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
        return runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
    }

    private fun clean(text: String?) = (text ?: "").replace("\r", "").trim()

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
                weight = v.dbl("numMedia")?.takeIf { it > 0 }, noAverage = flag(v, "faMenoMedia"), teacherName = v.str("docente").nilIfEmpty()?.nameCased(), skillDescription = null,
            )
        }
    }

    fun absences(data: JsonObject): List<Absence> = data.list("appello") { a ->
        val date = day(a, "data", "datEvento") ?: return@list null
        val code = when (a.str("codEvento")?.trim()?.uppercase()) { "A" -> "ABA0"; "I", "R" -> "ABR0"; "U" -> "ABU0"; else -> return@list null }
        val justified = flag(a, "giustificata") || (a["daGiustificare"].let { it != null && it !is JsonNull } && !flag(a, "daGiustificare"))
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
                val due = h.str("dataConsegna")?.let(::day) ?: l.date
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
            val start = time(p.str("oraInizio"))
            val end = time(p.str("oraFine"))?.takeIf { start != null && it > start }
            val begin = LocalDateTime.of(date, start ?: LocalTime.MIDNIGHT)
            AgendaEvent(
                id(p.str("pk") ?: "promemoria|$date|$text"), "AGNT", begin, if (end != null) LocalDateTime.of(date, end) else begin, isFullDay = start == null, notes = text,
                authorName = p.str("docente").nameCased().trim(), classDescription = null, subjectId = null, subjectName = null, homeworkId = null, kind = agendaKind(text, hasSubject = false),
            )
        }
        // La stessa consegna può essere scritta in più ore della stessa materia.
        return (homework + reminders).distinctBy { it.id }.sortedBy { it.begin }
    }

    /** "08:10"; "00:00" vuol dire che l'ora non c'è. */
    private fun time(text: String?): LocalTime? = text?.trim()?.take(5)?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() }?.takeIf { it != LocalTime.MIDNIGHT }

    fun notices(data: JsonObject, opened: Set<Long>): List<Notice> {
        val shared = data.list("bacheca") { b ->
            val files = b.list("listaAllegati") { it }.mapIndexed { index, a -> NoticeAttachment(fileName(a) ?: "Allegato ${index + 1}", index + 1, ref = a.str("pk")) }
            val asksToJoin = flag(b, "adRichiesta") && !flag(b, "isPresaAdesioneConfermata")
            notice(b, "", files, opened, pending = listOfNotNull(
                "La scuola chiede la presa visione: dalla su didUP.".takeIf { flag(b, "pvRichiesta") && !flag(b, "isPresaVisione") },
                ("La scuola chiede se aderisci" + (day(b, "dataScadAdesione")?.let { " entro il ${com.bcw.classeviva.util.Fmt.dayMonth(it)}" } ?: "") + ": rispondi su didUP.").takeIf { asksToJoin },
            ))
        }
        val personal = data.list("bachecaAlunno") { b ->
            val file = NoticeAttachment(fileName(b) ?: "Allegato", 1, ref = b.str("pk")).takeIf { b.str("pk") != null && fileName(b) != null }
            notice(b, PERSONAL_NOTICE, listOfNotNull(file), opened, pending = emptyList())
        }
        return shared + personal
    }

    private fun fileName(o: JsonObject) = o.str("nomeFile").nilIfEmpty() ?: o.str("descrizioneFile").nilIfEmpty()

    private fun notice(b: JsonObject, code: String, files: List<NoticeAttachment>, opened: Set<Long>, pending: List<String>): Notice? {
        val message = clean(b.str("messaggio"))
        val date = day(b, "data", "datEvento")
        val link = b.str("url").nilIfEmpty()
        if (message.isEmpty() && files.isEmpty() && link == null) return null
        val id = id(b.str("pk") ?: "bacheca|$code|$date|$message|${files.firstOrNull()?.fileName}")
        // didUP non ha un titolo: si usa la prima riga, e il testo intero si legge aprendola.
        val title = message.lineSequence().firstOrNull()?.trim()?.ifEmpty { null } ?: files.firstOrNull()?.fileName ?: "Comunicazione"
        val author = b.str("autore").nilIfEmpty()?.nameCased()
        return Notice(
            pubId = id, publishedAt = date?.atStartOfDay(), isRead = pending.isEmpty() || id in opened, eventCode = code, contentId = id, validFrom = null,
            validTo = day(b, "dataScadenza"), isValid = true, status = "", title = shortened(title),
            category = b.str("categoria").nilIfEmpty()?.sentenceCased() ?: if (code == PERSONAL_NOTICE) "Bacheca personale" else "Altro",
            hasChanged = false, hasAttachments = files.isNotEmpty(), needsJoin = false, needsReply = false, needsFile = false, needsSign = false, attachments = files,
            text = (listOfNotNull(message.nilIfEmpty(), link, author?.let { "Pubblicata da $it" }) + pending).joinToString("\n\n"),
        )
    }

    private fun shortened(title: String) = if (title.length <= 160) title else title.take(159).trimEnd() + "…"

    fun notes(data: JsonObject, opened: Set<Long>): List<Note> = data.list("noteDisciplinari") { n ->
        if (flag(n, "isAnnullata") || flag(n, "flgAnnullata")) return@list null
        val date = day(n, "datNota", "datGiorno", "data", "datEvento") ?: return@list null
        val text = clean(n.str("desDescrizione").nilIfEmpty() ?: n.str("desNota").nilIfEmpty() ?: n.str("descrizione"))
        val id = id(n.str("pk") ?: "nota|$date|$text")
        Note(
            id, text, date, n.str("docente").nameCased().trim(), isRead = flag(n, "isVisualizzata") || id in opened,
            category = if (n.str("flgTipo")?.trim()?.uppercase() == "G") NoteCategory.NTTE else NoteCategory.NTCL,
        )
    }.sortedByDescending { it.date }
}
