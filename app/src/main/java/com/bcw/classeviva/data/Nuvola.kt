package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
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
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.sentenceCased
import com.bcw.classeviva.util.str
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Nuvola (Madisoft), attraverso l'API della sua app per tutori e studenti. Si entra con nome utente e
 * password; la sessione dura mezz'ora e si rinnova con un token che vale una volta sola. Chi entra dal
 * sito (SPID, CIE) lascia invece il cookie del sito, che dà lo stesso token finché dura.
 *
 * Il protocollo viene da https://github.com/dddevid/volta e https://github.com/Gianlu1107/nuvolaMadisoftAPI
 * (licenza MIT) e, per le bacheche, da https://github.com/damjj/ha-nuvola, non da una documentazione di
 * Madisoft.
 */
class NuvolaClient(web: WebTransport, cacheNamespace: String, saved: Credentials?) :
    WebRegisterClient(Register.nuvola, web, cacheNamespace, saved) {
    companion object {
        const val SITE = "https://nuvola.madisoft.it"
        const val API = "$SITE/api-studente/v1/"
        /** Dove il sito fa scegliere come entrare con SPID, CIE o gli altri accessi esterni. */
        const val IDENTITY_LOGIN = "$SITE/connect/authentication-service"
        /** Le pagine a cui il sito porta una famiglia dopo l'accesso. */
        fun isHome(path: String) = path.startsWith("/area-tutore") || path.startsWith("/area-studente")
        private val pathDay = DateTimeFormatter.ofPattern("dd-MM-yyyy")
        /** Compiti e lezioni si chiedono un giorno alla volta: poche richieste insieme. */
        private const val PARALLEL = 6
        /** Dopo tanti giorni un argomento di lezione non cambia più: basta la copia salvata. */
        private const val SETTLED_DAYS = 14L
        private const val PAGE = 25
        private const val MAX_PAGES = 8
    }

    // MARK: Accesso

    private object Key { const val token = "token"; const val refresh = "refresh"; const val expires = "expires"; const val cookies = "cookies" }

    override val hasSession: Boolean
        get() = session[Key.token] != null && credentials?.ident != null && (session[Key.expires]?.toLongOrNull() ?: 0) > Instant.now().epochSecond + 60

    override suspend fun performLogin(c: Credentials): LoginResponse {
        val ways = listOf<suspend () -> Map<String, String>?>(
            { c.session[Key.refresh]?.let { refresh -> granted("refresh-token", obj("refresh_token" to refresh), c.session) }?.also { adopt(c, it) } },
            { c.session[Key.cookies]?.let { fromSite(it) } },
            { if (c.password.isEmpty()) null else granted("login", obj("username" to c.username, "password" to c.password), emptyMap()) ?: throw APIError.WrongCredentials("Nome utente o password non validi.") },
        )
        for (way in ways) try {
            return openProfile(c, way() ?: continue)
        } catch (e: APIError.NotAuthenticated) {
            // Sessione finita prima del previsto: si prova il modo successivo.
        }
        throw if (c.password.isEmpty()) APIError.IdentityExpired else APIError.NotAuthenticated
    }

    /** I token nuovi, o `null` se Nuvola non accetta le credenziali (o il token di rinnovo). */
    private suspend fun granted(path: String, body: JsonObject, previous: Map<String, String>): Map<String, String>? {
        val response = WebSession(web, register.title).send(WebRequest(API + path, "POST", mapOf("Accept" to "application/json"), body.toString(), WebRequest.JSON))
        if (response.status in setOf(400, 401, 403, 422)) return null
        if (!response.isSuccess) throw APIError.Server(response.status, response.json.obj.str("message") ?: "")
        return tokens(response, previous) ?: throw if (response.json.obj.bool("richiesto2FA")) APIError.Unavailable("Nuvola chiede un secondo codice per questo account e BCW non lo gestisce ancora: entra con SPID o CIE.") else unexpected()
    }

    private fun tokens(response: WebResponse, previous: Map<String, String>): Map<String, String>? {
        val json = parseJson(response.text)
        val token = (json.obj?.let { it.str("token") ?: it.str("access_token") } ?: (json as? JsonPrimitive)?.takeIf { it.isString }?.content)?.takeIf { it.count { c -> c == '.' } == 2 } ?: return null
        // La scadenza è scritta nel token; se non si legge si conta mezz'ora, come le altre.
        val expires = runCatching { parseJson(String(Base64.getUrlDecoder().decode(token.split('.')[1]))).obj.int("exp") }.getOrNull() ?: (Instant.now().epochSecond + 25 * 60)
        return previous + buildMap {
            put(Key.token, token)
            put(Key.expires, expires.toString())
            json.obj.str("refreshToken")?.let { put(Key.refresh, it) }
        }
    }

    /** Il token dell'API da una sessione del sito, aperta dall'utente con SPID o CIE. */
    private suspend fun fromSite(cookies: String): Map<String, String>? {
        val site = WebSession(web, register.title, cookies)
        val response = site.send(WebRequest(API + "login-from-web", headers = mapOf("Accept" to "application/json", "Referer" to "$SITE/area-tutore")))
        // Con una sessione finita il sito manda alla pagina di accesso.
        if (response.status in 300..399 || response.status in setOf(401, 403)) return null
        if (!response.isSuccess) throw APIError.Server(response.status, "")
        return tokens(response, mapOf(Key.cookies to site.save()))
    }

    override suspend fun finishWebSignIn(address: String, secret: String): Map<String, String> = fromSite(secret) ?: throw APIError.Unavailable("Nuvola non ha confermato l'accesso. Riprova.")

    private suspend fun openProfile(c: Credentials, granted: Map<String, String>): LoginResponse {
        val students = values(send("alunni", emptyMap(), granted))
        val active = students.filter { it["attivoInAnnoScolasticoCorrente"] == null || it.bool("attivoInAnnoScolasticoCorrente") }.ifEmpty { students }
        return enter(c, active.mapNotNull { s -> s.str("id")?.let { Profile(it, s.str("nome") ?: s.str("nomeCompleto"), s.str("cognome"), s.str("scuola"), granted) } }, granted)
    }

    // MARK: Richieste

    private suspend fun send(path: String, query: Map<String, Any>, session: Map<String, String>): JsonElement {
        val url = API + path + if (query.isEmpty()) "" else "?" + WebRequest.formBody(query.map { it.key to it.value.toString() })
        val response = WebSession(web, register.title).send(WebRequest(url, headers = mapOf("Accept" to "application/json", "Authorization" to "Bearer ${session[Key.token] ?: ""}")))
        if (response.status == 401) throw APIError.NotAuthenticated
        if (!response.isSuccess) throw APIError.Server(response.status, response.json.obj.str("message") ?: "")
        return response.json ?: throw unexpected()
    }

    /** Una richiesta sullo studente dell'account, che va detto anche in `contextAlunno`. */
    private suspend fun student(path: String, query: Map<String, Any> = emptyMap()): JsonElement = authenticated { session ->
        val id = credentials?.ident ?: throw APIError.NotAuthenticated
        send(path.replace("{id}", id), query + ("contextAlunno" to id), session)
    }

    private fun values(json: JsonElement): List<JsonObject> =
        (json.arr ?: listOf("valori", "data", "items").firstNotNullOfOrNull { json.obj?.get(it).arr } ?: JsonArray(emptyList())).mapNotNull { it.obj }

    // MARK: Letture

    override val card = reading("alunni", { json ->
        val student = values(json).firstOrNull { it.str("id") == credentials?.ident } ?: return@reading null
        Card(
            ident = credentials?.ident ?: "", usrType = "", firstName = student.str("nome") ?: "", lastName = student.str("cognome") ?: "", birthDate = student.str("dataNascita")?.let(::registerDay),
            fiscalCode = student.str("codiceFiscale"), schoolCode = null, schoolName = student.str("scuola"), schoolDedication = null, schoolCity = null, schoolProvince = null, miurSchoolCode = null,
        )
    }) { authenticated { send("alunni", emptyMap(), it) } }

    /** Quadrimestri o trimestri e "intero anno", che non è un periodo ma serve per le materie. */
    private val terms = Source("frazioni-temporali") { student("alunno/{id}/frazioni-temporali") }
    private fun isWholeYear(term: JsonObject) = term.str("nome").orEmpty().uppercase().contains("ANNO")
    override val periods = terms.reading { json ->
        values(json).filterNot(::isWholeYear).mapIndexed { index, p -> Period(index + 1, p.str("id") ?: "", (p.str("nome") ?: "Periodo ${index + 1}").sentenceCased(), null, false, null, null) }
    }

    override val subjects = reading("materie", { json ->
        values(json).mapIndexedNotNull { index, m -> m.str("materia")?.let { Subject(subjectID(it), it.sentenceCased(), index.toLong(), emptyList()) } }
    }) {
        val all = values(terms.fresh())
        val term = all.firstOrNull(::isWholeYear) ?: all.firstOrNull { it.bool("corrente") } ?: all.lastOrNull()
        term?.str("id")?.let { student("alunno/{id}/frazione-temporale/$it/voti/materie") } ?: obj("valori" to emptyList<Any>())
    }

    override val grades = reading("voti", { json ->
        val periods = terms.cached()?.let { values(it) }.orEmpty().filterNot(::isWholeYear)
        values(json).mapNotNull { v -> grade(v, periods) }
    }) {
        terms.fresh()
        student("alunno/{id}/voti")
    }

    /** Compiti e lezioni dicono solo il nome della materia: è quello che unisce le sezioni. */
    private fun subjectID(name: String) = StableID.make("nuvola", name.trim().uppercase())

    private fun grade(v: JsonObject, periods: List<JsonObject>): Grade? {
        val date = v.str("data")?.let(::registerDay) ?: return null
        val subject = (v.str("nomeMateria") ?: v.str("materia") ?: "Materia").sentenceCased()
        val display = v.str("valutazione").nilIfEmpty() ?: v.str("valutazioneMatematica").nilIfEmpty() ?: "–"
        val period = periods.indexOfFirst { it.str("id") == v.str("idFrazioneTemporale") }
        val weight = v.str("peso")?.trim()
        return Grade(
            id = v.int("id") ?: StableID.make("nuvola", subject, date.toString(), display, v.str("tipologia") ?: "", v.str("descrizione") ?: ""),
            subjectId = subjectID(subject), subjectName = subject, code = "", date = date,
            value = v.dbl("valutazioneMatematica") ?: gradeValue(display), displayValue = display,
            notes = listOf(v.str("descrizione"), v.str("nomeObiettivo")).mapNotNull { it.nilIfEmpty() }.joinToString("\n").nilIfEmpty(),
            color = "", canceled = false, underlined = false, periodPosition = period + 1, periodName = periods.getOrNull(period)?.str("nome").sentenceCased(),
            componentName = v.str("tipologia").nilIfEmpty()?.sentenceCased(),
            weight = (if (weight?.endsWith("%") == true) weight.dropLast(1).trim().replace(',', '.').toDoubleOrNull()?.div(100) else v.dbl("peso"))?.takeIf { it > 0 },
            noAverage = v["faMedia"] != null && !v.bool("faMedia"), teacherName = v.str("docente").nilIfEmpty()?.nameCased(), skillDescription = null,
        )
    }

    override val absences = reading("assenze", { json ->
        values(json).mapNotNull { a ->
            val date = a.str("data")?.let(::registerDay) ?: return@mapNotNull null
            val type = a.str("tipo").orEmpty().uppercase()
            val code = when { type.startsWith("RITARDO") -> "ABR0"; type.startsWith("USCITA") -> "ABU0"; else -> "ABA0" }
            Absence(
                a.int("id") ?: StableID.make("nuvola", code, date.toString()), code, date, hour = null, value = null, isJustified = a.bool("giustificata"),
                justificationReason = a.str("motivazione").nilIfEmpty() ?: a.str("tipoAssenza").nilIfEmpty()?.sentenceCased(), time = registerTime(a.str("ora"))?.toString(),
            )
        }
    }) { student("alunno/{id}/assenze") }

    override val notes = reading("note", { json ->
        values(json).mapNotNull { n ->
            val date = n.str("data")?.let(::registerDay) ?: return@mapNotNull null
            val text = n.str("descrizione").orEmpty().trim()
            val type = (n.str("tipologia") ?: n.str("tipo")).orEmpty()
            Note(
                n.int("id") ?: StableID.make("nuvola", date.toString(), text), text, date, n.str("docente").nameCased(),
                // Nuvola non dice quali sono già state lette.
                isRead = true, category = if (type.contains("disciplinar", ignoreCase = true)) NoteCategory.NTCL else NoteCategory.NTTE,
            )
        }.sortedByDescending { it.date }
    }) { student("alunno/{id}/note") }

    // MARK: Compiti ed eventi

    private val gate = Semaphore(PARALLEL)
    private fun schoolDays(from: LocalDate, to: LocalDate) = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.filter { it.dayOfWeek != DayOfWeek.SUNDAY }.toList()

    /** I compiti si chiedono un giorno di consegna alla volta: i vicini a ogni aggiornamento, gli altri restano dall'ultima volta. */
    private val planner: Source = Source("agenda") {
        val today = Dates.today()
        val year = Dates.schoolYear()
        val saved = savedHomework().filterKeys { key -> registerDay(key)?.let { !it.isBefore(year.start) } == true }
        val from = maxOf(today.minusDays(if (saved.isEmpty()) 14 else 2), year.start)
        val days = schoolDays(from, minOf(today.plusDays(if (saved.isEmpty()) 28 else 14), year.end))
        coroutineScope {
            val events = listOf("eventi-classe", "eventi-classe-materia", "eventi-alunno").map { path ->
                async {
                    try {
                        gate.withPermit { values(student("alunno/{id}/$path")) }
                    } catch (e: APIError.Server) {
                        // Una scuola può non usare tutti i calendari.
                        if (path == "eventi-classe") throw e else emptyList()
                    }
                }
            }
            val homework = days.map { day -> async { day.toString() to gate.withPermit { JsonArray(values(student("alunno/{id}/compito/elenco/${pathDay.format(day)}"))) } } }.awaitAll()
            obj("compiti" to JsonObject(saved + homework), "eventi" to JsonArray(events.awaitAll().flatten()))
        }
    }

    private suspend fun savedHomework(): Map<String, JsonElement> = planner.cached().obj?.child("compiti") ?: emptyMap()

    override val agenda = planner.reading { json ->
        val homework = json.obj.child("compiti")?.entries.orEmpty().flatMap { (day, items) -> values(items).mapNotNull { homework(it, registerDay(day)) } }
        (homework + json.obj.list("eventi", ::event)).distinctBy { it.id }.sortedBy { it.begin }
    }

    private fun homework(h: JsonObject, asked: LocalDate?): AgendaEvent? {
        val due = h.str("dataConsegna")?.let(::registerDay) ?: asked ?: return null
        val lines = h["descrizioneCompito"].arr?.mapNotNull { (it as? JsonPrimitive)?.content } ?: listOfNotNull(h.str("descrizioneCompito") ?: h.str("descrizione"))
        val text = lines.joinToString("\n") { it.trim() }.trim()
        val subject = h.str("materia").nilIfEmpty()?.sentenceCased()
        val files = h["allegati"].arr?.size ?: 0
        if (text.isEmpty() && files == 0) return null
        return AgendaEvent(
            // Compiti ed eventi sono numerati a parte: gli identificativi non devono confondersi.
            StableID.make("nuvola", "compito", h.str("id") ?: "$subject|$due|$text"), "AGHW", due.atStartOfDay(), due.atStartOfDay(), isFullDay = true, notes = text,
            authorName = h.str("docente").nameCased(), classDescription = h.str("classe").nilIfEmpty(), subjectId = subject?.let(::subjectID), subjectName = subject, homeworkId = null, kind = AgendaKind.homework, attachments = files,
        )
    }

    private fun event(e: JsonObject): AgendaEvent? {
        val day = e.str("dataInizio")?.let(::registerDay) ?: return null
        val last = e.str("dataFine")?.let(::registerDay) ?: day
        val start = registerTime(e.str("oraInizio"))
        val begin = LocalDateTime.of(day, start ?: LocalTime.MIDNIGHT)
        val end = LocalDateTime.of(last, registerTime(e.str("oraFine")) ?: start ?: LocalTime.MIDNIGHT)
        val name = e.str("nome").nilIfEmpty()
        val text = listOf(e.str("descrizione"), e.str("annotazioni")).mapNotNull { it.nilIfEmpty() }.joinToString("\n")
        val type = e.str("tipo").orEmpty()
        return AgendaEvent(
            StableID.make("nuvola", "evento", e.str("id") ?: "$begin|$text"), "AGNT", begin, maxOf(begin, end), isFullDay = start == null, notes = text.ifEmpty { name ?: type },
            authorName = e.str("docente").nameCased(), classDescription = null, subjectId = null, subjectName = name?.sentenceCased()?.takeIf { text.isNotEmpty() }, homeworkId = null,
            kind = agendaKind("$type $name $text", hasSubject = false), attachments = e["allegati"].arr?.size ?: 0,
        )
    }

    // MARK: Lezioni

    private val lessonDays = ConcurrentHashMap<LocalDate, Source>()
    private fun lessonDay(day: LocalDate) = lessonDays.getOrPut(day) { Source("lezioni-$day") { student("alunno/{id}/argomento-lezione/elenco/${pathDay.format(day)}") } }

    override fun lessons(from: LocalDate, to: LocalDate): Reading<List<Lesson>> {
        val days = schoolDays(from, to)
        val settled = Dates.today().minusDays(SETTLED_DAYS)
        return Reading(
            load = {
                val answers = coroutineScope {
                    days.map { day ->
                        async {
                            val source = lessonDay(day)
                            source.takeIf { day.isBefore(settled) }?.cached()?.let { day to FetchResult(it, false) } ?: (day to gate.withPermit { source.load() })
                        }
                    }.awaitAll()
                }
                FetchResult(answers.flatMap { (day, answer) -> lessons(answer.value, day) }, answers.any { it.second.fromCache })
            },
            cached = { days.mapNotNull { day -> lessonDay(day).cached()?.let { lessons(it, day) } }.flatten() },
        )
    }

    private fun lessons(json: JsonElement, day: LocalDate): List<Lesson> = values(json).flatMap { group ->
        group.list("ore") { it }.flatMap { hour ->
            val number = (hour.int("numeroOra") ?: 0).toInt()
            hour.list("argomenti") { t ->
                val subject = t.str("materia").nilIfEmpty()?.sentenceCased() ?: return@list null
                Lesson(
                    t.int("id") ?: StableID.make("nuvola", day.toString(), number.toString(), subject), day, "", number, 1.0, classDescription = group.str("classe").nilIfEmpty(),
                    authorName = t.str("docente").nameCased(), subjectId = subjectID(subject), subjectName = subject, type = t.str("tipo").sentenceCased(),
                    topic = listOf(t.str("nomeArgomento"), t.str("descrizioneEstesa"), t.str("annotazioni")).mapNotNull { it.nilIfEmpty() }.joinToString("\n"),
                )
            }
        }
    }

    // MARK: Bacheche

    /** Tutte le pagine di un elenco delle bacheche. */
    private suspend fun pages(path: String, query: Map<String, Any>): List<JsonObject> {
        val all = LinkedHashMap<String, JsonObject>()
        for (page in 0 until MAX_PAGES) {
            val json = student(path, query + mapOf("limit" to PAGE, "offset" to page * PAGE))
            val before = all.size
            val items = values(json)
            for (item in items) all[item.str("id") ?: item.toString()] = item
            if (items.size < PAGE || all.size == before || all.size >= (json.obj.int("count") ?: Long.MAX_VALUE)) break
        }
        return all.values.toList()
    }

    override val notices = reading("bacheche", { json -> opened().let { opened -> json.obj.list("documenti") { notice(it, opened) } } }) {
        val fields = "id,adesioneRichiesta,dataScadenzaAdesione,metadata{isRead},oggetto,nomeVoceTitolario,dataPubblicazione,dataArchiviazione,note,numeroRegistro,dataNumeroRegistro"
        val documents = pages("bacheche-digitali", mapOf("fields" to "id,nome", "metadata" to "count,actions")).flatMap { board ->
            val id = board.str("id") ?: return@flatMap emptyList()
            pages("bacheche-digitali/$id/documenti", mapOf("fields" to fields, "metadata" to "count", "orderBy[id]" to "desc", "enumSerializationMethod" to "object"))
                .map { JsonObject(it + ("bacheca" to (board["nome"] ?: JsonPrimitive("Altro")))) }
        }
        obj("documenti" to JsonArray(documents))
    }

    private fun notice(d: JsonObject, opened: Set<Long>): Notice? {
        val title = d.str("oggetto").nilIfEmpty() ?: return null
        val date = d.str("dataPubblicazione")?.let(::registerDay)
        val id = d.int("id") ?: StableID.make("nuvola", title, date.toString())
        val until = d.str("dataScadenzaAdesione")?.let(::registerDay)?.let { " entro il ${Fmt.dayMonth(it)}" } ?: ""
        val files = d.list("allegati") { it }.mapIndexedNotNull { index, a -> a.str("id")?.let { NoticeAttachment(a.str("nome") ?: "Allegato ${index + 1}", index + 1, ref = it) } }
        return notice(
            id, date, title, text = listOf(title.takeIf { it.length > 160 }, d.str("note")), category = d.str("bacheca").nilIfEmpty()?.sentenceCased() ?: "Altro", files = files,
            isRead = d.child("metadata").bool("isRead") || id in opened,
            pending = listOfNotNull("La scuola chiede se aderisci$until: rispondi su Nuvola.".takeIf { d.bool("adesioneRichiesta") }),
        )
    }

    override suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment): DownloadedFile = authenticated { session ->
        val id = credentials?.ident ?: throw APIError.NotAuthenticated
        val url = API + "alunno/$id/file-preview/${attachment.ref}?contextAlunno=$id"
        val response = WebSession(web, register.title).send(WebRequest(url, headers = mapOf("Authorization" to "Bearer ${session[Key.token] ?: ""}")))
        // Il file può stare su un altro server, con un indirizzo firmato: lì il token di Nuvola non va mandato.
        val file = response.location?.let { WebSession(web, register.title).follow(WebRequest(it)).second } ?: response
        if (file.status == 401) throw APIError.NotAuthenticated
        if (!file.isSuccess) throw APIError.Server(file.status, "")
        file.file(attachment.fileName)
    }
}
