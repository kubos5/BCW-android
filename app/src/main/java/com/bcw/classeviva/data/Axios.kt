package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.StableID
import com.bcw.classeviva.util.arr
import com.bcw.classeviva.util.child
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.list
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.nilIfEmpty
import com.bcw.classeviva.util.obj
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.sentenceCased
import com.bcw.classeviva.util.str
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import org.jsoup.nodes.Element
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * Axios, attraverso il sito Registro Famiglie: non ha un'API per le famiglie, quindi BCW legge le stesse
 * pagine e gli stessi elenchi del sito. Si entra con il codice fiscale della scuola, il nome utente e la
 * password; chi entra con SPID o CIE lascia i cookie del sito, che valgono finché la sessione resta aperta
 * (scade da sola se non si usa).
 *
 * Il sito ricorda nella sessione lo studente scelto, quindi le richieste vanno una alla volta e, prima di
 * tutto, bisogna aprire la pagina principale con le sue parti: senza, rifiuta ogni altra richiesta.
 *
 * Il protocollo viene da https://github.com/fede87GitHub/ha-axios-famiglia (licenza MIT) e
 * https://github.com/andrea-ghezzi/ha-axios-registro (licenza Apache 2.0), non da una documentazione di Axios.
 */
class AxiosClient(web: WebTransport, cacheNamespace: String, saved: Credentials?) :
    WebRegisterClient(Register.axios, web, cacheNamespace, saved) {
    companion object {
        const val SITE = "https://registrofamiglie.axioscloud.it/Pages/"
        const val LOGIN = "${SITE}SD/SD_Login.aspx"
        const val HOME = "${SITE}SD/SD_Dashboard.aspx"
        const val DATA = "${SITE}APP/APP_Ajax_Get.aspx"
        private const val NOTICE = "${SITE}SD/SD_Ajax_Get.aspx"
        private const val FILE = "${SITE}COMMON/COMMON_Ajax_Get.aspx"
        private val day = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        private const val PAGE = 500
        private const val MAX_PAGES = 10
        /** Una sessione ferma da più tempo può essere scaduta: conviene riaprirla prima di chiedere i dati. */
        private const val IDLE_MINUTES = 15L
        private val WEEK = listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
        private val MONTHS = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic")
    }

    // MARK: Accesso

    /** `home` è la pagina principale (con SPID ha un suo parametro); `student` quello scelto nella sessione. */
    private object Key { const val cookies = "cookies"; const val home = "home"; const val rvt = "rvt"; const val csrf = "csrf"; const val student = "student"; const val opened = "opened" }

    @Volatile private var lastUse = 0L

    override val hasSession: Boolean
        get() = session[Key.cookies] != null && credentials?.ident.let { it != null && it == session[Key.student] } &&
            maxOf(lastUse, session[Key.opened]?.toLongOrNull() ?: 0) > Instant.now().epochSecond - IDLE_MINUTES * 60

    override suspend fun performLogin(c: Credentials): LoginResponse {
        c.session[Key.cookies]?.let { cookies ->
            openHome(c, WebSession(web, register.title, cookies), c.session[Key.home] ?: HOME)?.let { return it }
        }
        if (c.password.isEmpty()) throw APIError.IdentityExpired
        val school = c.school?.trim()?.ifEmpty { null } ?: throw APIError.WrongCredentials("Scrivi il codice fiscale della scuola.")
        val site = WebSession(web, register.title)
        site.send(WebRequest(LOGIN))
        val answer = site.send(WebRequest.form(LOGIN, listOf("customerid" to school, "username" to c.username, "password" to c.password, "customeridSpid" to "")))
        if (answer.status >= 500) throw APIError.Server(answer.status, "")
        val home = answer.location?.takeIf { it.startsWith(HOME) } ?: throw refusal(answer)
        return openHome(c, site, home) ?: throw refusal(answer)
    }

    /** Il motivo del rifiuto, che il sito scrive nella pagina di accesso. */
    private fun refusal(answer: WebResponse): APIError {
        val page = WebPage(answer.text, LOGIN)
        val message = page.document.select("#ServerMessage, .alert").map { it.text() }.firstOrNull { it.isNotBlank() }
            ?: Regex("SweetMessage\\.\\w+\\(\\s*['\"]([^'\"]{3,300})").find(page.document.select("script").joinToString("\n") { it.data() })?.groupValues?.get(1)
        return if (message?.contains(Regex("\\b(spid|cie)\\b", RegexOption.IGNORE_CASE)) == true) APIError.Unavailable("Questa scuola fa entrare solo con SPID o CIE.")
        else APIError.WrongCredentials("Codice della scuola, nome utente o password non validi.")
    }

    override suspend fun finishWebSignIn(address: String, secret: String): Map<String, String> =
        mapOf(Key.cookies to secret, Key.home to address.takeIf { it.startsWith(HOME) }.orEmpty().ifEmpty { HOME })

    private class Student(val name: String, val id: String, val action: String, val isActive: Boolean) {
        /** L'identificativo del sito è cifrato e può cambiare: resta il nome. */
        val ident = name.uppercase()
    }

    private fun students(page: Element) = page.select(".change-alunno[data-others]").filter { it.attr("data-others").isNotBlank() && it.text().isNotBlank() }
        .map { Student(it.text().trim(), it.attr("data-others").trim(), it.attr("data-action").ifEmpty { "FAMILY_CHANGE_ALUNNO" }, it.hasClass("active")) }.distinctBy { it.ident }

    /** Apre la pagina principale come un browser e ci mette lo studente dell'account; `null` se la sessione non vale più. */
    private suspend fun openHome(c: Credentials, site: WebSession, address: String): LoginResponse? {
        val (url, response) = site.follow(WebRequest(address, headers = mapOf("Referer" to LOGIN))) { it.startsWith(LOGIN) }
        if (response == null) return null
        if (response.status >= 500) throw APIError.Server(response.status, "")
        val page = WebPage(response.text, url)
        if (!response.isSuccess || page.asksPassword) return null
        val document = page.document
        fun token(vararg queries: String) = queries.firstNotNullOfOrNull { query -> document.selectFirst(query)?.let { it.attr("value").ifEmpty { it.attr("content") } }.nilIfEmpty() }
        val opened = buildMap {
            put(Key.home, url)
            token("#_AXToken", "[name=_AXToken]", "#rvt, [name=rvt]")?.let { put(Key.rvt, it) }
            token("#csrfToken")?.let { put(Key.csrf, it) }
        }
        // Intestazione, piè di pagina e contenuto arrivano a parte, con l'indirizzo scritto nella pagina.
        val parts = listOf("page-header" to "HeaderLoad", "page-footer" to "FooterLoad", "page-content" to "DashboardLoad").map { (name, action) ->
            val place = document.selectFirst(".$name[data-href][data-action]")
            val from = place?.absUrl("data-href")?.takeIf { it.startsWith(SITE) } ?: DATA
            val answer = site.send(ajax(from, place?.attr("data-action") ?: action, null, opened))
            if (answer.location != null || answer.status in setOf(400, 401, 403)) return null
            if (!answer.isSuccess) throw APIError.Server(answer.status, "")
            fragment(answer.json.obj.str("html") ?: answer.text)
        }
        val students = students(parts.last())
        // Con un solo studente il sito può non elencarlo: l'account è quello del nome utente.
        val chosen = students.firstOrNull { it.ident == c.ident } ?: students.singleOrNull() ?: students.firstOrNull { it.isActive && c.ident == c.username }
        if (chosen != null && !chosen.isActive) call(site, opened, DATA, chosen.action, obj("alunnoId" to chosen.id).toString())
        val granted = opened + mapOf(Key.cookies to site.save(), Key.opened to Instant.now().epochSecond.toString())
        fun profile(ident: String, name: String) = Profile(ident, name, null, null, granted + (Key.student to ident))
        val person = parts.first().selectFirst(".username")?.text().nilIfEmpty()
        return when {
            students.isEmpty() -> enter(c, listOf(profile(c.ident ?: c.username.ifEmpty { person ?: "Studente" }, person ?: "Studente")), granted)
            chosen != null -> enter(c.copy(ident = c.ident ?: chosen.ident), listOf(profile(c.ident ?: chosen.ident, chosen.name)), granted)
            else -> enter(c, students.map { profile(it.ident, it.name) }, granted)
        }
    }

    // MARK: Richieste

    private fun ajax(address: String, action: String, body: String?, session: Map<String, String>, extra: String = ""): WebRequest {
        val headers = buildMap {
            put("Accept", "application/json, text/javascript, */*; q=0.01")
            put("X-Requested-With", "XMLHttpRequest")
            put("Referer", session[Key.home] ?: HOME)
            session[Key.rvt]?.let { put("rvt", it) }
            session[Key.csrf]?.let { put("RequestVerificationToken", it) }
        }
        val url = "$address?Action=$action$extra"
        return if (body == null) WebRequest("$url&_=${System.currentTimeMillis()}", headers = headers)
        else WebRequest(url, "POST", headers, body, "application/x-www-form-urlencoded; charset=UTF-8")
    }

    /** Una risposta del sito: un oggetto, con la pagina (o il suo pezzo) in `html`. */
    private suspend fun call(site: WebSession, session: Map<String, String>, address: String, action: String, body: String?, extra: String = ""): JsonObject {
        val response = site.send(ajax(address, action, body, session, extra))
        // Senza una sessione il sito manda alla pagina di accesso, o risponde 400 e basta.
        if (response.location != null || response.status in setOf(400, 401, 403)) throw APIError.NotAuthenticated
        if (!response.isSuccess) throw APIError.Server(response.status, "")
        lastUse = Instant.now().epochSecond
        val text = response.text.trim()
        val json = parseJson(text).obj
        if (json == null) {
            if (WebPage(text, address).asksPassword) throw APIError.NotAuthenticated
            if (text.startsWith("Errore")) throw refused(text)
            return obj("html" to text)
        }
        if ((json.str("errorcode") ?: "0") !in setOf("0", "")) throw refused(json.str("errormsg") ?: "")
        return json
    }

    private fun refused(message: String): APIError {
        val text = WebPage.plainText(message).take(200)
        return if (text.contains("session", ignoreCase = true)) APIError.NotAuthenticated else APIError.Unavailable("Axios risponde: ${text.ifEmpty { "errore" }}")
    }

    private val turn = Mutex()

    /** Più richieste di fila nella sessione dell'account. Il sito le vuole una alla volta. */
    private suspend fun <T> visit(requests: suspend (Visit) -> T): T = turn.withLock {
        authenticated { session ->
            val site = WebSession(web, register.title, session[Key.cookies])
            requests(Visit(site, session)).also {
                // Il sito può rinnovare i cookie mentre risponde.
                val cookies = site.save()
                if (cookies != session[Key.cookies]) credentials?.let { adopt(it, session + mapOf(Key.cookies to cookies, Key.opened to Instant.now().epochSecond.toString())) }
            }
        }
    }

    private inner class Visit(val site: WebSession, private val session: Map<String, String>) {
        suspend fun call(action: String, body: JsonObject? = null, address: String = DATA, extra: String = "") = call(site, session, address, action, body?.toString(), extra)
        suspend fun send(action: String, body: String, address: String) = call(site, session, address, action, body)

        /** Un elenco del sito, una pagina alla volta. */
        suspend fun list(action: String, extra: JsonObject = obj()): JsonArray {
            val all = mutableListOf<JsonElement>()
            for (page in 1..MAX_PAGES) {
                val json = call(action, JsonObject(obj(
                    "draw" to page, "columns" to obj(), "order" to emptyList<Any>(), "start" to all.size, "length" to PAGE, "search" to obj("value" to "", "regex" to false), "iMatId" to "",
                ) + extra))
                val rows = json["data"].arr ?: throw unexpected()
                all.addAll(rows)
                if (rows.isEmpty() || all.size >= (json.int("recordsFiltered") ?: json.int("recordsTotal") ?: 0)) break
            }
            return JsonArray(all)
        }
    }

    private fun fragment(html: String): Element = WebPage(html, HOME).document.body()
    private fun JsonObject?.text(vararg keys: String) = keys.firstNotNullOfOrNull { key -> this.str(key)?.let(WebPage::plainText).nilIfEmpty() } ?: ""

    // MARK: Letture

    override val card: Reading<Card?> = reading("anagrafico", { json ->
        val cells = fragment(json.obj.str("html") ?: "").select("td").map { it.text().trim() }.filter { it.isNotEmpty() }
        fun field(label: String) = cells.indexOfFirst { it.trimEnd(':').equals(label, ignoreCase = true) }.takeIf { it >= 0 }?.let { cells.getOrNull(it + 1) }
        Card(
            ident = credentials?.ident ?: "", usrType = "", firstName = field("Nome") ?: json.obj.str("nome") ?: "", lastName = field("Cognome") ?: "",
            birthDate = field("Data di nascita")?.let(::registerDay), fiscalCode = field("Codice fiscale"),
            schoolCode = null, schoolName = null, schoolDedication = null, schoolCity = null, schoolProvince = null, miurSchoolCode = null,
        )
    }) {
        val page = try {
            visit { it.call("FAMILY_ANAGRAFICO") }
        } catch (e: APIError.Unavailable) {
            // Una scuola può non mostrare questa pagina: resta il nome dell'accesso.
            obj()
        }
        obj("html" to (page.str("html") ?: ""), "nome" to (credentials?.ident?.takeIf { it != credentials?.username } ?: ""))
    }

    /** I voti si leggono un periodo alla volta, scegliendolo dal menu della pagina. */
    private val marks = Source("voti") {
        visit { visit ->
            val page = fragment(visit.call("FAMILY_VOTI").str("html") ?: "")
            val menu = page.selectFirst("select#fiFrazId")
            val options = menu?.select("option")?.filter { it.attr("value").isNotBlank() }.orEmpty().map { it.attr("value") to it.text().trim() }.ifEmpty { listOf(null to "") }
            obj("periodi" to options.map { (value, name) ->
                val chosen = if (value == null) page else fragment(visit.call(menu!!.attr("data-action").ifEmpty { "FAMILY_VOTI" }, obj("iFrazId" to value)).str("html") ?: "")
                val key = chosen.selectFirst("#frazione, [name=frazione]")?.attr("value").nilIfEmpty()
                obj("nome" to name, "voti" to (key?.let { visit.list("FAMILY_VOTI_ELENCO_LISTA", obj("frazione" to it)) } ?: emptyList<Any>()))
            })
        }
    }

    // "PRIMO QUADRIMESTRE (09/09/2026 - 25/01/2027)"
    override val periods = marks.reading { json ->
        json.obj.list("periodi") { it.str("nome").orEmpty() }.mapIndexed { index, label ->
            val dates = Regex("\\d{1,2}/\\d{1,2}/\\d{4}").findAll(label).mapNotNull { registerDay(it.value) }.toList()
            Period(index + 1, "", label.substringBefore('(').trim().sentenceCased().ifEmpty { "Anno in corso" }, null, false, dates.getOrNull(0), dates.getOrNull(1))
        }
    }

    override val grades = marks.reading { json ->
        val periods = json.obj.list("periodi") { it }
        periods.flatMapIndexed { index, period -> period.list("voti") { grade(it, index + 1, period.str("nome")?.substringBefore('(')?.trim().sentenceCased()) } }.distinctBy { it.id }
    }

    private fun grade(v: JsonObject, period: Int, periodName: String): Grade? {
        val date = registerDay(v.text("giorno", "data")) ?: return null
        val subject = v.text("materia").ifEmpty { "Materia" }
        val display = v.text("voto", "valutazione").ifEmpty { "–" }
        // Accanto al voto, nel testo che compare sul sito, c'è il valore usato per la media ("Valore: 7,25"); i "+" e i "-" da soli hanno zero.
        val stated = Regex("Valore:\\s*(\\d+(?:[.,]\\d+)?)").find(v.str("voto") ?: "")?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        return Grade(
            id = StableID.make("axios", v.str("id").nilIfEmpty() ?: "$date|$subject|$display|${v.text("tipo")}|${v.text("commento")}"), subjectId = subjectID(subject), subjectName = subject.sentenceCased(), code = "", date = date,
            value = stated?.takeIf { it > 0 || display.startsWith("0") } ?: gradeValue(display), displayValue = display,
            notes = v.text("commento", "osservazioni").nilIfEmpty(), color = "", canceled = false, underlined = false, periodPosition = period, periodName = periodName,
            componentName = v.text("tipo").nilIfEmpty()?.sentenceCased(), weight = null, noAverage = false, teacherName = v.text("docente").nilIfEmpty()?.nameCased(), skillDescription = null,
        )
    }

    private fun subjectID(name: String) = StableID.make("axios", name.trim().uppercase())

    // Axios non ha un elenco delle materie: sono quelle dei voti, dei compiti e delle lezioni.
    override val subjects: Reading<List<Subject>> = Reading(
        load = { listOf(marks.load(), assignments.load(), topics.load()).let { all -> FetchResult(subjects(all.map { it.value }), all.any { it.fromCache }) } },
        cached = { listOfNotNull(marks.cached(), assignments.cached(), topics.cached()).takeIf { it.isNotEmpty() }?.let(::subjects) },
    )

    private fun subjects(sources: List<JsonElement>): List<Subject> {
        val rows = sources.flatMap { json -> json.obj.list("periodi") { it }.flatMap { period -> period.list("voti") { it } } + json.obj.list("righe") { it } }
        return rows.groupBy { it.text("materia").uppercase() }.filterKeys { it.isNotEmpty() }.toSortedMap().entries.mapIndexed { index, (name, rows) ->
            Subject(subjectID(name), name.sentenceCased(), index.toLong(), rows.map { teacher(it.text("docente", "inserito")) }.filter { it.isNotEmpty() }.distinct())
        }
    }

    /** "ROSSI MARIO il 14/12/2026 09:12:33": chi ha scritto e quando. */
    private fun teacher(text: String) = text.replace(Regex("\\s+il\\s+\\d{1,2}/\\d{1,2}/\\d{4}.*$", RegexOption.DOT_MATCHES_ALL), "").trim().nameCased()

    override val absences = reading("assenze", { json ->
        fragment(json.obj.str("html") ?: "").select("table").flatMap { table ->
            val toJustify = heading(table)?.contains("da giustificare", ignoreCase = true) == true
            table.select("tbody tr").mapNotNull { row ->
                val cells = row.select("td").map { it.text().trim() }
                val date = cells.getOrNull(0)?.let(::longDay) ?: return@mapNotNull null
                val what = cells.getOrNull(1) ?: return@mapNotNull null
                // "Assente Visita medica", "Uscita [12:15] Motivi familiari"
                val parts = Regex("^(\\S+(?:\\s+anticipata)?)\\s*(?:\\[([^\\]]*)\\])?\\s*(.*)$", RegexOption.IGNORE_CASE).find(what)?.groupValues ?: return@mapNotNull null
                val code = when { parts[1].startsWith("Uscita", ignoreCase = true) -> "ABU0"; parts[1].startsWith("Assen", ignoreCase = true) -> "ABA0"; else -> "ABR0" }
                Absence(StableID.make("axios", date.toString(), what), code, date, hour = null, value = null, isJustified = !toJustify, justificationReason = parts[3].nilIfEmpty(), time = registerTime(parts[2])?.toString())
            }
        }.distinctBy { it.id }
    }) { visit { it.call("FAMILY_ASSENZE") } }

    /** Il titolo del riquadro di una tabella ("Elenco assenze da giustificare"). */
    private fun heading(table: Element): String? = (listOf(table) + table.parents()).firstNotNullOfOrNull { element ->
        element.previousElementSiblings().map { it.text() }.firstOrNull { it.contains("giustific", ignoreCase = true) }
    }

    /** Un giorno anche a parole ("05 ottobre 2026"). */
    private fun longDay(text: String): LocalDate? = registerDay(text) ?: Regex("^(\\d{1,2})\\s+(\\p{L}{3})\\p{L}*\\.?\\s+(\\d{4})").find(text.trim())?.destructured?.let { (d, month, y) ->
        val m = MONTHS.indexOf(month.lowercase()) + 1
        if (m == 0) null else runCatching { LocalDate.of(y.toInt(), m, d.toInt()) }.getOrNull()
    }

    // MARK: Registro di classe

    private fun register(name: String, action: String) = Source(name) { visit { obj("righe" to it.list(action)) } }
    private val assignments = register("compiti", "FAMILY_REGISTRO_CLASSE_COMPITI_LISTA")
    private val topics = register("argomenti", "FAMILY_REGISTRO_CLASSE_ARGOMENTI_LISTA")

    override val agenda = assignments.reading { json ->
        json.obj.list("righe") { it }.flatMap { row ->
            val date = registerDay(row.text("giorno")) ?: return@flatMap emptyList()
            listOf("testo" to AgendaKind.homework, "verifica" to AgendaKind.test).mapNotNull { (field, kind) ->
                val text = row.text(field).nilIfEmpty() ?: return@mapNotNull null
                val subject = row.text("materia")
                AgendaEvent(
                    StableID.make("axios", field, date.toString(), subject, text), if (kind == AgendaKind.homework) "AGHW" else "AGNT", date.atStartOfDay(), date.atStartOfDay(), isFullDay = true, notes = text,
                    authorName = teacher(row.text("inserito")), classDescription = null, subjectId = subject.nilIfEmpty()?.let(::subjectID), subjectName = subject.nilIfEmpty()?.sentenceCased(), homeworkId = null, kind = kind,
                )
            }
        }.distinctBy { it.id }.sortedBy { it.begin }
    }

    /** L'orario settimanale: una riga per ora, una colonna per giorno. Serve solo a sapere l'ora delle lezioni. */
    private val hours = Source("orario") {
        try {
            visit { it.call("FAMILY_ORARIO") }
        } catch (e: APIError.Unavailable) {
            obj()
        }
    }

    override fun lessons(from: LocalDate, to: LocalDate) = Reading(
        load = {
            val rows = topics.load()
            val timetable = try { hours.load().value } catch (e: APIError.Server) { JsonNull }
            FetchResult(lessons(rows.value, timetable, from, to), rows.fromCache)
        },
        cached = { topics.cached()?.let { lessons(it, hours.cached() ?: JsonNull, from, to) } },
    )

    private fun lessons(json: JsonElement, timetable: JsonElement, from: LocalDate, to: LocalDate): List<Lesson> {
        val week = fragment(timetable.obj.str("html") ?: "").select("table#tableOrario tr").map { row -> row.select("td").map { it.text().trim().uppercase() } }.filter { it.size == WEEK.size }
        return json.obj.list("righe") { it }.flatMap { row ->
            val date = registerDay(row.text("giorno"))?.takeIf { it in from..to } ?: return@flatMap emptyList()
            val subject = row.text("materia")
            val column = WEEK.indexOf(date.dayOfWeek)
            val slots = week.indices.filter { hour -> column >= 0 && subject.isNotEmpty() && week[hour][column].startsWith(subject.uppercase()) }.map { it + 1 }
            // Le ore di seguito sono una lezione sola; senza orario la lezione resta senza ora.
            val blocks = slots.filter { it - 1 !in slots }.map { first -> first to generateSequence(first) { it + 1 }.takeWhile { it in slots }.count() }.ifEmpty { listOf(0 to 1) }
            blocks.map { (hour, length) ->
                Lesson(
                    StableID.make("axios", date.toString(), subject, row.text("testo"), hour.toString()), date, "", hour, length.toDouble(), classDescription = null, authorName = teacher(row.text("inserito")),
                    subjectId = subjectID(subject), subjectName = subject.ifEmpty { "Lezione" }.sentenceCased(), type = "", topic = row.text("testo"),
                )
            }
        }.distinctBy { it.id }
    }

    /** Note e annotazioni stanno nel registro di classe, che si apre una settimana alla volta: le settimane passate restano dalla volta prima. */
    private val classRegister: Source = Source("registro") {
        val start = Dates.schoolYear().start
        val monday = Dates.today().with(DayOfWeek.MONDAY)
        val saved = classRegister.cached().obj?.child("settimane").orEmpty().filterKeys { registerDay(it)?.isBefore(start.with(DayOfWeek.MONDAY)) == false }
        val weeks = generateSequence(monday) { it.minusWeeks(1) }.takeWhile { !it.plusDays(6).isBefore(start) }.filter { it.toString() !in saved || it >= monday.minusWeeks(1) }.toList()
        try {
            visit { it.call("FAMILY_REGISTRO_CLASSE") }
            obj("settimane" to JsonObject(saved + weeks.associate { week -> week.toString() to visit { obj("html" to (it.call("FAMILY_REGISTRO_CLASSE_SETTIMANA", obj("fdData" to day.format(week))).str("html") ?: "")) } }))
        } catch (e: APIError.Unavailable) {
            // Una scuola può non mostrare il registro di classe.
            obj("settimane" to JsonObject(saved))
        }
    }

    override val notes = classRegister.reading { json ->
        val opened = opened()
        json.obj.child("settimane").orEmpty().values.flatMap { week ->
            val table = fragment(week.obj.str("html") ?: "").selectFirst("table#table-rcla") ?: return@flatMap emptyList()
            val titles = table.select("thead th").map { it.text().lowercase() }
            fun column(name: String, usual: Int) = titles.indexOfFirst { name in it }.takeIf { it >= 0 } ?: usual
            val columns = listOf(column("annotaz", 5) to NoteCategory.NTTE, column("disciplin", 6) to NoteCategory.NTCL)
            table.select("tbody tr").flatMap { row ->
                val cells = row.select("td")
                val date = cells.getOrNull(0)?.text()?.let(::registerDay) ?: return@flatMap emptyList()
                columns.flatMap { (index, category) ->
                    // Una riga per nota: "MATERIA: testo".
                    WebPage.plainText(cells.getOrNull(index)?.html() ?: "").lines().filter { it.isNotBlank() }.map { line ->
                        val subject = line.substringBefore(':', "").trim()
                        val text = line.substringAfter(':').trim()
                        val id = StableID.make("axios", "nota", date.toString(), line)
                        Note(id, text, date, subject.sentenceCased(), isRead = id in opened, category = category)
                    }
                }
            }
        }.distinctBy { it.id }.sortedByDescending { it.date }
    }

    // MARK: Bacheca

    override val notices = reading("comunicazioni", { json ->
        val opened = opened()
        fragment(json.obj.str("html") ?: "").select("li[data-post-id]").mapNotNull { row ->
            val title = row.selectFirst("[class*=col-md] b")?.text().nilIfEmpty() ?: return@mapNotNull null
            val id = row.attr("data-post-id").trim().toLongOrNull() ?: return@mapNotNull null
            val side = row.selectFirst(".col-md-2 .text-center")
            notice(
                id, side?.children()?.take(3)?.joinToString(" ") { it.text() }?.let(::longDay), title, text = listOf(author(row)), category = side?.selectFirst(".label")?.text().nilIfEmpty()?.sentenceCased() ?: "Comunicazioni",
                files = emptyList(), isRead = row.selectFirst(".label-lettura")?.text()?.contains("non letta", ignoreCase = true) != true || id in opened,
            )
        }
    }) { visit { it.call("FAMILY_COMUNICAZIONI") } }

    private fun author(page: Element) = page.select("small").map { it.text().trim() }.firstOrNull { it.startsWith("Pubblicata da", ignoreCase = true) }

    /** Testo e allegati arrivano solo aprendola. Per la scuola la lettura si conferma sul sito. */
    override suspend fun openNotice(notice: Notice, join: Boolean?, sign: Boolean?, text: String?): NoticeDetail {
        val page = fragment(visit { it.call("BACHECA_VISUALIZZA_CIRCOLARE", obj(), NOTICE, "&Others=${notice.id}|undefined|MHx8fHw=|") }.str("html") ?: "")
        super.openNotice(notice, join, sign, text)
        val body = page.selectFirst(".modal-body .legend-com + div")?.html()?.let(WebPage::plainText)
        val asks = "La scuola chiede una risposta: dalla sul sito di Axios.".takeIf { page.selectFirst("select.responseType:not([disabled])") != null }
        val files = page.select("[data-storage-filename][data-root][data-folder]").distinctBy { it.attr("data-folder") + it.attr("data-storage-filename") }.mapIndexed { index, button ->
            val source = button.attr("data-source-filename").trim()
            val name = runCatching { String(Base64.getDecoder().decode(source)).trim() }.getOrNull().nilIfEmpty() ?: button.attr("title").trim().ifEmpty { button.text().trim() }.ifEmpty { "Allegato ${index + 1}" }
            NoticeAttachment(name, index + 1, ref = obj(
                "url" to "../../Handlers/SD_UploadDownloadHandler.aspx", "root" to button.attr("data-root").trim(), "folder" to button.attr("data-folder").trim(), "filename" to button.attr("data-storage-filename").trim(),
                "SourceFileName" to source.ifEmpty { Base64.getEncoder().encodeToString(name.toByteArray()) }, "fileType" to button.attr("data-filetype").trim().ifEmpty { "0" },
            ).toString())
        }
        return NoticeDetail(title = page.selectFirst(".modal-title b")?.text().nilIfEmpty(), text = listOfNotNull(body.nilIfEmpty(), notice.text, asks).joinToString("\n\n"), joined = false, signed = false, replyText = null, attachments = files)
    }

    override suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment): DownloadedFile {
        val request = Base64.getEncoder().encodeToString((attachment.ref ?: throw unexpected()).toByteArray())
        val address = visit { it.send("DOWNLOAD_PREPARE_URL", request, FILE) }.str("json").nilIfEmpty() ?: throw unexpected()
        // Il file sta su un altro server, con un indirizzo firmato: lì i cookie di Axios non vanno.
        val file = WebSession(web, register.title).follow(WebRequest(address)).second ?: throw unexpected()
        if (!file.isSuccess) throw APIError.Server(file.status, "")
        return file.file(attachment.fileName)
    }
}
