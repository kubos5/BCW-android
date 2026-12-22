package com.bcw.classeviva.data

import android.content.Context
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.bool
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Errori di Classeviva, con il messaggio da mostrare. */
sealed class APIError(message: String) : Exception(message) {
    class WrongCredentials(message: String) : APIError(message)
    /** `credentials`: con cui continuare dopo la scelta, se il registro ha già dato una sessione. */
    class NeedsProfileChoice(val choices: List<LoginChoice>, val credentials: Credentials? = null) : APIError("Scegli il profilo a cui accedere.")
    object NotAuthenticated : APIError("Sessione scaduta. Accedi di nuovo.") { private fun readResolve(): Any = NotAuthenticated }
    /** L'accesso con SPID o CIE non si rinnova più (dura circa 30 giorni): va rifatto. */
    object IdentityExpired : APIError("L'accesso con SPID o CIE è scaduto. Accedi di nuovo.") { private fun readResolve(): Any = IdentityExpired }
    class Server(val code: Int, message: String) : APIError(message.ifEmpty { "Errore del server ($code)." })
    class Unavailable(message: String) : APIError(message)
    object Decoding : APIError("Risposta inattesa da Classeviva.") { private fun readResolve(): Any = Decoding }
    /** La rete non risponde. */
    class Offline(message: String = "Impossibile contattare Classeviva.") : APIError(message)
}

val Throwable.isOffline: Boolean get() = this is APIError.Offline

/** [headers]: le intestazioni della risposta, con i nomi in minuscolo. */
data class HttpResult(
    val status: Int, val contentType: String?, val fileName: String?, val data: ByteArray,
    val headers: Map<String, String> = emptyMap(),
) {
    val isJson: Boolean get() = contentType?.contains("json") == true
    val text: String get() = data.toString(Charsets.UTF_8)
}

/** Livello di trasporto: permette di sostituire il server reale con quello della demo. */
interface Transport {
    suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult
}

object Http {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}

class HttpTransport(private val baseURL: String) : Transport {
    /** Il server ufficiale dell'anno in corso (non un archivio): solo lì si prova anche il sito. */
    val isOfficial: Boolean get() = baseURL == OFFICIAL

    companion object {
        const val OFFICIAL = "https://web.spaggiari.eu/rest/v1"
        fun archive(startYear: Int) = String.format(java.util.Locale.ROOT, "https://web%02d.spaggiari.eu/rest/v1", startYear % 100)

        /** Intestazioni dell'app ufficiale di Classeviva: senza, l'API rifiuta le richieste. */
        val defaultHeaders = mapOf(
            "User-Agent" to "CVVS/std/4.2.3 Android/12",
            "Z-Dev-Apikey" to "Tg1NWEwNGIgIC0K",
            "Accept" to "application/json",
        )
        private val jsonType = "application/json".toMediaType()
    }

    override suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult = withContext(Dispatchers.IO) {
        DebugOverrides.simulateNetwork()
        val builder = Request.Builder().url(baseURL + path)
        for ((k, v) in defaultHeaders) builder.header(k, v)
        if (token != null) builder.header("Z-Auth-Token", token)
        if (method == "POST") {
            // Classeviva rifiuta il JSON vuoto `{}` ("101:CvvRestApi/invalid payload") ma accetta un
            // corpo vuoto; il CDN blocca le POST senza Content-Length, quindi il corpo c'è sempre.
            val compact = body?.filterNot { it.isWhitespace() }
            val payload = if (body == null || compact == "{}") ByteArray(0) else body.toByteArray()
            builder.post(payload.toRequestBody(jsonType))
        } else {
            builder.get()
        }
        try {
            Http.client.newCall(builder.build()).execute().use { response ->
                val bytes = response.body?.bytes() ?: ByteArray(0)
                HttpResult(
                    status = response.code,
                    contentType = response.header("Content-Type"),
                    fileName = fileName(response.header("Content-Disposition")),
                    data = bytes,
                    headers = response.headers.associate { (name, value) -> name.lowercase(java.util.Locale.ROOT) to value },
                )
            }
        } catch (e: UnknownHostException) {
            throw APIError.Offline("Nessuna connessione a Internet.")
        } catch (e: IOException) {
            throw APIError.Offline()
        }
    }
}

/** Nome del file da `Content-Disposition` (anche `filename*=UTF-8''…`). */
fun fileName(disposition: String?): String? {
    if (disposition == null) return null
    // Le intestazioni arrivano come Latin-1: i nomi in UTF-8 (es. "n°") vanno ridecodificati.
    val text = if (disposition.any { it.code in 0x80..0xFF } && disposition.all { it.code <= 0xFF }) {
        runCatching {
            val bytes = ByteArray(disposition.length) { disposition[it].code.toByte() }
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        }.getOrDefault(disposition)
    } else disposition
    for (part in text.split(';')) {
        val trimmed = part.trim()
        val lower = trimmed.lowercase()
        if (lower.startsWith("filename*=")) {
            val value = trimmed.substring("filename*=".length)
            val index = value.indexOf("''")
            if (index >= 0) runCatching { return URLDecoder.decode(value.substring(index + 2).replace("+", "%2B"), "UTF-8") }
        }
        if (lower.startsWith("filename=")) return trimmed.substring("filename=".length).trim('"')
    }
    return null
}

/** Un file scaricato, pronto per l'anteprima. */
data class DownloadedFile(val name: String, val type: String, val data: ByteArray)

fun makeFile(result: HttpResult, suggestedName: String?): DownloadedFile {
    var name = (result.fileName ?: suggestedName ?: "documento").replace('/', '-')
    val type = result.contentType?.substringBefore(';')?.trim()?.ifEmpty { null } ?: "application/octet-stream"
    if (!Regex("\\.[a-zA-Z0-9]{2,5}$").containsMatchIn(name)) {
        when {
            type.contains("pdf") -> name += ".pdf"
            type.contains("png") -> name += ".png"
            type.contains("jpeg") -> name += ".jpg"
        }
    }
    return DownloadedFile(name, type, result.data)
}

private fun errorMessage(result: HttpResult): String? {
    val json = parseJson(result.text) as? JsonObject ?: return null
    json.str("message")?.takeIf { it.isNotEmpty() }?.let { return it }
    json.str("error")?.takeIf { it.isNotEmpty() }?.let { return readable(it) }
    return null
}

/** Traduce i codici d'errore più comuni di Classeviva (es. "101:CvvRestApi/invalid payload"). */
private fun readable(error: String): String {
    val lower = error.lowercase()
    return when {
        lower.contains("must first be read") -> "Apri prima la comunicazione, poi riprova a scaricare l'allegato."
        lower.contains("invalid payload") -> "Classeviva ha rifiutato la richiesta ($error)."
        lower.contains("authentication failed") -> "Nome utente o password non validi."
        lower.contains("not found") -> "Elemento non trovato su Classeviva."
        else -> error
    }
}

// MARK: - Cache su disco

/** Cache delle risposte JSON per la modalità offline, una cartella per spazio (account, demo, archivio). */
class DiskCache(val namespace: String) {
    companion object {
        lateinit var root: File
        fun init(context: Context) { root = File(context.noBackupFilesDir, "cache") }

        private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9_.-]"), "_")

        /** Elimina del tutto una cache (es. quella di un account rimosso). */
        fun remove(namespace: String) { runCatching { File(root, safe(namespace)).deleteRecursively() } }
    }

    private val dir: File get() = File(root, safe(namespace))

    private fun file(path: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.json")
    }

    suspend fun store(text: String, path: String) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            val target = file(path)
            val temp = File(dir, target.name + ".tmp")
            temp.writeText(text)
            temp.renameTo(target)
        }
    }

    suspend fun load(path: String): String? = withContext(Dispatchers.IO) { runCatching { file(path).takeIf { it.exists() }?.readText() }.getOrNull() }

    /** Svuota la cache di questo spazio (menu di debug). */
    fun clear() { runCatching { dir.deleteRecursively() } }
}

// MARK: - Client

/** Per entrare in un registro: nome utente e password, oppure ([identity]) un accesso fatto con SPID o CIE. */
data class Credentials(
    val username: String, val password: String, val ident: String?, val identity: DigitalIdentity? = null,
    val register: Register = Register.classeviva,
    /** Il codice della scuola, nei registri che lo chiedono. */
    val school: String? = null,
    /** La sessione dei registri diversi da Classeviva (token, cookie), da riusare al prossimo avvio. */
    val session: Map<String, String> = emptyMap(),
) {
    /** Con SPID o CIE non c'è una password: quando la sessione finisce l'accesso va rifatto. */
    val usesIdentity: Boolean get() = identity != null || session[SIGN_IN] != null

    companion object {
        /** In [session], il numero di un accesso fatto sul sito del registro. */
        const val SIGN_IN = "signIn"
    }

    /** Mai le credenziali nei messaggi di errore o nei log. */
    override fun toString() = "Credentials(${register.name})"
}

/**
 * Un accesso con SPID o CIE, che non ha una password: come l'app ufficiale, BCW tiene ciò che Classeviva
 * dà alla fine dell'accesso sul suo sito e lo usa per rinnovare il token (`auth/spidrf`). SPID, CIE e i
 * loro codici non passano mai da BCW. Dopo circa 30 giorni l'accesso va rifatto.
 */
data class DigitalIdentity(
    /** Il token della pagina finale dell'accesso: serve anche a ogni rinnovo. */
    val pa: String,
    /** La credenziale di rinnovo (`Z-Spid-Rauth`), che il server può cambiare a ogni rinnovo. */
    val refresh: String?,
    /** L'ultimo token dell'API: si salva perché subito dopo l'accesso Classeviva non accetta un rinnovo. */
    val token: String?,
    val expires: LocalDateTime?,
) {
    /** Mai i token nei messaggi di errore o nei log. */
    override fun toString() = "DigitalIdentity"
}

/** Client per le API REST non ufficiali di Classeviva, le stesse dell'app ufficiale. */
class ClassevivaClient(
    private val transport: Transport,
    cacheNamespace: String,
    credentials: Credentials?,
) : RegisterClient {
    override val register get() = Register.classeviva
    override val cache = DiskCache(cacheNamespace)
    @Volatile override var credentials: Credentials? = credentials
    @Volatile var token: String? = credentials?.identity?.token
        private set
    @Volatile var tokenExpiry: LocalDateTime? = credentials?.identity?.expires
        private set
    @Volatile var ident: String? = credentials?.ident
        private set
    /** Solo per gli accessi con SPID o CIE: a ogni rinnovo la credenziale può cambiare. */
    override var onCredentialsRenewed: ((Credentials) -> Unit)? = null
    private val loginMutex = Mutex()
    private var pendingLogin: CompletableDeferred<LoginResponse>? = null

    // Compiti del modulo Compiti: l'API dell'app (con due percorsi), il sito con il token o il sito con la sua sessione.
    private enum class HomeworkRoute { app, appList, siteToken, siteSession }
    @Volatile private var homeworkRoute: HomeworkRoute? = null

    /** Da dove arrivano i compiti del modulo Compiti (`app`, `appList`, `siteToken`, `siteSession`), per il menu di debug. */
    val homeworkRouteName: String? get() = homeworkRoute?.name
    private val webSession by lazy { ClassevivaWebSession() }

    companion object {
        /** Percorso dei compiti del modulo Compiti (stesso dell'API del sito). */
        const val homeworkPath = "homeworks/index"
        private const val IDENTITY_REFRESH_HEADER = "z-spid-rauth"
        private val gradePaths = listOf("grades", "grades2324", "grades2")
    }

    /** ID numerico dello studente: "S1234567X" → "1234567". */
    val studentId: String? get() = ident?.filter { it.isDigit() }?.ifEmpty { null }

    // MARK: Autenticazione

    /** Un solo accesso alla volta: le richieste in attesa condividono lo stesso risultato. */
    override suspend fun login(): LoginResponse {
        val waiting: CompletableDeferred<LoginResponse>
        val owner: Boolean
        loginMutex.withLock {
            val existing = pendingLogin
            if (existing != null) {
                waiting = existing
                owner = false
            } else {
                waiting = CompletableDeferred()
                pendingLogin = waiting
                owner = true
            }
        }
        if (!owner) return waiting.await()
        try {
            val response = performLogin()
            waiting.complete(response)
            return response
        } catch (e: Throwable) {
            waiting.completeExceptionally(e)
            throw e
        } finally {
            loginMutex.withLock { pendingLogin = null }
        }
    }

    private suspend fun performLogin(): LoginResponse {
        val c = credentials ?: throw APIError.NotAuthenticated
        // Il rinnovo cambia la credenziale: una volta partito va finito e salvato, anche se chi lo ha chiesto non c'è più.
        if (c.identity != null) return withContext(NonCancellable) { renewIdentity(c, c.identity) }
        val body = buildJsonObject {
            put("uid", c.username)
            put("pass", c.password)
            if (c.ident != null) put("ident", c.ident) else put("ident", JsonNull)
        }.toString()
        val result = transport.send("POST", "/auth/login", body, null)
        if (result.status !in 200..299) {
            val message = errorMessage(result)
            if (result.status in setOf(400, 401, 422)) throw APIError.WrongCredentials(message ?: "Nome utente o password non validi.")
            throw APIError.Server(result.status, message ?: "")
        }
        val json = parseJson(result.text) as? JsonObject ?: throw APIError.Decoding
        val response = parseLoginResponse(json)
        if (response.token == null && response.choices.isNotEmpty()) throw APIError.NeedsProfileChoice(response.choices)
        val token = response.token ?: throw APIError.Decoding
        this.token = token
        this.tokenExpiry = response.expire ?: LocalDateTime.now().plusHours(1)
        this.ident = response.ident ?: c.ident
        return response
    }

    /**
     * Primo accesso con SPID o CIE: scambia il token della pagina finale di Classeviva ([pa], che dura
     * circa un minuto) con quello dell'API e con la credenziale per rinnovarlo.
     */
    suspend fun loginWithIdentity(pa: String): LoginResponse {
        val result = transport.send("POST", "/auth/spidlogin", identityBody(pa, null), null)
        if (result.status !in 200..299) {
            if (result.isRefusal) throw APIError.Unavailable("Classeviva non ha accettato l'accesso con SPID o CIE. Riprova.")
            throw APIError.Server(result.status, errorMessage(result) ?: "")
        }
        val response = parseLoginResponse(parseJson(result.text) as? JsonObject ?: throw APIError.Decoding)
        val ident = response.ident?.ifEmpty { null } ?: throw APIError.Decoding
        adoptIdentity(response, Credentials(ident, "", ident), pa, result.headers[IDENTITY_REFRESH_HEADER])
        return response
    }

    /** Rinnova il token di un accesso con SPID o CIE. Il token vecchio non va inviato: Classeviva lo rifiuterebbe. */
    private suspend fun renewIdentity(c: Credentials, identity: DigitalIdentity): LoginResponse {
        val refresh = identity.refresh ?: throw APIError.IdentityExpired
        val result = transport.send("POST", "/auth/spidrf", identityBody(identity.pa, refresh), null)
        if (result.status !in 200..299) {
            if (!result.text.contains("PATokenNotYetExpired")) {
                throw if (result.isRefusal) APIError.IdentityExpired else APIError.Server(result.status, errorMessage(result) ?: "")
            }
            // Nel primo minuto dopo l'accesso il rinnovo viene rifiutato, ma il token di prima vale ancora.
            if (identity.token == null || identity.expires?.isAfter(LocalDateTime.now()) != true) {
                throw APIError.Unavailable("Accesso appena fatto: riprova tra un minuto.")
            }
            token = identity.token
            tokenExpiry = identity.expires
            return LoginResponse(c.ident, null, null, identity.token, identity.expires, emptyList())
        }
        val response = parseLoginResponse(parseJson(result.text) as? JsonObject ?: throw APIError.Decoding)
        // Un rinnovo non può cambiare profilo.
        if (response.ident != null && c.ident != null && !response.ident.equals(c.ident, ignoreCase = true)) throw APIError.IdentityExpired
        adoptIdentity(response, c, identity.pa, result.headers[IDENTITY_REFRESH_HEADER] ?: refresh)
        return response
    }

    private fun adoptIdentity(response: LoginResponse, c: Credentials, pa: String, refresh: String?) {
        val token = response.token ?: throw APIError.Decoding
        val identity = DigitalIdentity(pa, refresh?.ifEmpty { null }, token, response.expire ?: LocalDateTime.now().plusHours(1))
        // Dopo `signOut` le credenziali restano vuote, ma il rinnovo va salvato lo stesso: quello vecchio non vale più.
        val renewed = c.copy(identity = identity)
        if (credentials != null || c.identity == null) {
            credentials = renewed
            this.token = token
            this.tokenExpiry = identity.expires
            this.ident = c.ident
        }
        onCredentialsRenewed?.invoke(renewed)
    }

    private fun identityBody(pa: String, refresh: String?) = buildJsonObject {
        put("pa", pa)
        if (refresh != null) put("rf", refresh) else put("rf", JsonNull)
    }.toString()

    /** Classeviva ha detto di no (in JSON): non un guasto né una pagina di errore della rete davanti al server. */
    private val HttpResult.isRefusal get() = status in setOf(400, 401, 403, 422) && parseJson(text) is JsonObject

    override fun adoptSession(other: RegisterClient) {
        if (other !is ClassevivaClient) return
        token = other.token
        tokenExpiry = other.tokenExpiry
        ident = other.ident
    }

    override suspend fun ensureSession() {
        val expiry = tokenExpiry
        if (token != null && expiry != null && java.time.Duration.between(LocalDateTime.now(), expiry).seconds > 120) return
        login()
    }

    // MARK: Richieste

    /** Richiesta autenticata su un percorso relativo allo studente; rinnova il token se scaduto. */
    suspend fun raw(method: String, studentPath: String, body: String? = null): HttpResult {
        ensureSession()
        val id = studentId ?: throw APIError.NotAuthenticated
        val path = "/students/$id/$studentPath"
        val used = token
        var result = transport.send(method, path, body, used)
        if (result.status == 401 || result.status == 403) {
            // Token rifiutato: si rinnova una volta sola. L'aggiornamento manda sette richieste insieme e
            // prima ognuna azzerava il token e rifaceva l'accesso (anche quello appena rinnovato da
            // un'altra); ora chi trova il rinnovo già fatto riprova con il token nuovo e chi lo trova in
            // corso lo aspetta (`login` unisce gli accessi contemporanei).
            val current = token
            if (current == null || current == used) {
                if (current == used) token = null
                login()
            }
            result = transport.send(method, path, body, token)
        }
        if (result.status !in 200..299) {
            if (result.status == 401) throw APIError.NotAuthenticated
            throw APIError.Server(result.status, errorMessage(result) ?: "")
        }
        return result
    }

    /** Scarica e decodifica una risposta JSON; senza rete restituisce l'ultima copia salvata. */
    suspend fun <T> fetch(
        parse: (JsonElement) -> T, studentPath: String, method: String = "GET", body: String? = null, useCache: Boolean = true,
    ): FetchResult<T> {
        try {
            val result = raw(method, studentPath, body)
            val text = result.text
            val json = parseJson(text) ?: throw APIError.Decoding
            val value = try { parse(json) } catch (e: Exception) { throw APIError.Decoding }
            if (useCache) cache.store(text, studentPath)
            return FetchResult(value, false)
        } catch (e: APIError) {
            if (useCache && e.isOffline) {
                cached(parse, studentPath)?.let { return FetchResult(it, true) }
            }
            throw e
        }
    }

    /** Prova più endpoint equivalenti (es. `grades` / `grades2324`) e usa il primo che risponde. */
    suspend fun <T> fetchFirst(parse: (JsonElement) -> T, paths: List<String>, accept: (T) -> Boolean = { true }): FetchResult<T> {
        var lastError: APIError = APIError.Decoding
        var fallback: FetchResult<T>? = null
        for (path in paths) {
            try {
                val result = fetch(parse, path)
                if (accept(result.value)) return result
                if (fallback == null) fallback = result
            } catch (e: APIError) {
                val skippable = (e is APIError.Server && e.code in setOf(400, 404, 405)) || e is APIError.Decoding
                if (!skippable) throw e
                lastError = e
            }
        }
        return fallback ?: throw lastError
    }

    // MARK: Letture

    private fun <T> reading(path: String, method: String = "GET", parse: (JsonElement) -> T) =
        Reading(load = { fetch(parse, path, method) }, cached = { cached(parse, path) })

    override val card = reading("card", parse = ::parseCardResponse)
    override val periods = reading("periods", parse = ::parsePeriodsResponse)
    override val subjects = reading("subjects", parse = ::parseSubjectsResponse)
    override val grades = Reading(
        load = { fetchFirst(::parseGradesResponse, gradePaths) { it.isNotEmpty() } },
        cached = { gradePaths.firstNotNullOfOrNull { cached(::parseGradesResponse, it) } },
    )
    override val absences = reading("absences/details", parse = ::parseAbsencesResponse)
    override val agenda: Reading<List<AgendaEvent>>
        get() {
            val year = Dates.schoolYear()
            return reading("agenda/all/${Dates.apiString(year.start)}/${Dates.apiString(year.end)}", parse = ::parseAgendaResponse)
        }
    override fun lessons(from: LocalDate, to: LocalDate) = reading("lessons/${Dates.apiString(from)}/${Dates.apiString(to)}", parse = ::parseLessonsResponse)
    override val homework = Reading(load = ::fetchHomework, cached = { cached(::parseHomeworksResponse, homeworkPath) })
    override val notices = reading("noticeboard", parse = ::parseNoticeboardResponse)
    override val notes = reading("notes/all", parse = ::parseNotesResponse)
    override val calendar = reading("calendar/all", parse = ::parseCalendarResponse)
    override val didactics = reading("didactics", parse = ::parseDidacticsResponse)
    override val documents = reading("documents", "POST", ::parseDocumentsResponse)
    override val schoolbooks = reading("schoolbooks", parse = ::parseSchoolbooksResponse)

    // MARK: Operazioni

    override suspend fun openNotice(notice: Notice, join: Boolean?, sign: Boolean?, text: String?): NoticeDetail {
        // Per la sola lettura si invia un corpo vuoto: `{}` viene rifiutato dal server.
        val pairs = buildList {
            if (join != null) add("join" to join)
            if (sign != null) add("sign" to sign)
            if (text != null) add("text" to text)
        }
        val body = if (pairs.isEmpty()) null else jsonBody(*pairs.toTypedArray())
        return fetch(::parseNoticeDetail, "noticeboard/read/${notice.eventCode}/${notice.pubId}/101", method = "POST", body = body, useCache = false).value
    }

    override suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment) =
        download("noticeboard/attach/${notice.eventCode}/${notice.pubId}/${attachment.number}", suggestedName = attachment.fileName)

    override suspend fun readNote(note: Note) =
        fetch(::parseNoteReadText, "notes/${note.category.code}/read/${note.id}", method = "POST", useCache = false).value

    override suspend fun openDidacticContent(content: DidacticContent): DidacticItem {
        val result = raw("GET", "didactics/item/${content.id}")
        if (result.isJson) {
            val json = parseJson(result.text) as? JsonObject
            if (json != null) {
                val item = json["item"] as? JsonObject ?: json
                item.str("link")?.let { return DidacticItem.Link(if (it.startsWith("http")) it else "https://$it") }
                item.str("text")?.let { return DidacticItem.Text(it) }
            }
        }
        return DidacticItem.File(makeFile(result, content.name))
    }

    override suspend fun downloadDocument(document: SchoolDocument): DownloadedFile {
        val available = fetch(::parseDocumentAvailable, "documents/check/${document.documentHash}", method = "POST", useCache = false).value
        if (!available) throw APIError.Unavailable("Il documento non è ancora disponibile.")
        return download("documents/read/${document.documentHash}", method = "POST", suggestedName = "${document.title}.pdf")
    }

    // MARK: Giustificazioni online

    /** Configurazione delle giustificazioni online ("libretto web") della scuola. */
    override suspend fun justificationConfig(): JustificationConfig {
        val result = raw("GET", "absences/librettowebconf")
        return parseJustificationConfig(parseJson(result.text)) ?: throw APIError.Decoding
    }

    /** Invia una giustificazione (account genitore): POST JSON su `absences/librettoweb`, come il sito. */
    override suspend fun justify(request: JustificationRequest) {
        raw("POST", "absences/librettoweb", request.toJson().toString())
    }

    // MARK: Compiti del modulo Compiti

    /**
     * I compiti del modulo Compiti (issue 16 di kubos5/BCW): si provano l'API dell'app, il sito con il
     * token dell'app e il sito con la sua sessione, e si ricorda la prima strada che risponde. Senza
     * rete, l'ultima copia salvata.
     */
    private suspend fun fetchHomework(): FetchResult<List<Homework>> {
        try {
            val text = homeworkData()
            val json = parseJson(text) ?: throw APIError.Decoding
            val value = try { parseHomeworksResponse(json) } catch (e: Exception) { throw APIError.Decoding }
            cache.store(text, homeworkPath)
            return FetchResult(value, false)
        } catch (e: APIError) {
            if (e.isOffline) cached(::parseHomeworksResponse, homeworkPath)?.let { return FetchResult(it, true) }
            throw e
        }
    }

    /** Il server vero dell'anno in corso (non la demo, non un archivio): solo lì si prova il sito. */
    private val usesOfficialServer: Boolean get() = (transport as? HttpTransport)?.isOfficial == true

    private suspend fun homeworkData(): String {
        ensureSession()
        val token = token ?: throw APIError.NotAuthenticated
        val id = studentId ?: throw APIError.NotAuthenticated
        val path = "/students/$id/$homeworkPath"
        val routes = homeworkRoute?.let { listOf(it) }
            ?: if (usesOfficialServer) listOf(HomeworkRoute.app, HomeworkRoute.appList, HomeworkRoute.siteToken, HomeworkRoute.siteSession)
            else listOf(HomeworkRoute.app)
        var lastError: APIError = APIError.Unavailable("I compiti di Classeviva non sono disponibili.")
        for (route in routes) {
            try {
                val text: String? = when (route) {
                    HomeworkRoute.app, HomeworkRoute.appList -> {
                        // `homeworks` è il percorso dell'app ufficiale: vale anche con SPID e CIE.
                        val result = transport.send("GET", if (route == HomeworkRoute.app) path else "/students/$id/homeworks", null, token)
                        if (result.status == 200) result.text
                        else {
                            lastError = APIError.Server(result.status, errorMessage(result) ?: "")
                            null
                        }
                    }
                    HomeworkRoute.siteToken -> webSession.getWithToken(path, token)
                    // Senza password (SPID o CIE) nel sito non si può entrare.
                    HomeworkRoute.siteSession -> credentials?.takeIf { it.identity == null }?.let { webSession.get(path, it) }
                }
                if (text != null && isValidHomeworks(parseJson(text))) {
                    if (homeworkRoute != route) homeworkRoute = route
                    return text
                }
            } catch (e: APIError.Offline) {
                throw e // senza rete le altre strade non vanno meglio
            } catch (e: Exception) {
                lastError = e as? APIError ?: APIError.Unavailable(e.message ?: "")
            }
        }
        // La strada ricordata non risponde più: la prossima volta si riprovano tutte.
        homeworkRoute = null
        throw lastError
    }

    /** Ultima risposta salvata, per mostrare subito i dati all'avvio. */
    suspend fun <T> cached(parse: (JsonElement) -> T, studentPath: String): T? {
        val text = cache.load(studentPath) ?: return null
        return runCatching { parseJson(text)?.let(parse) }.getOrNull()
    }

    /** Scarica un file. */
    suspend fun download(studentPath: String, method: String = "GET", suggestedName: String?): DownloadedFile {
        val result = raw(method, studentPath)
        // Al posto del file Classeviva può rispondere con un errore in JSON.
        if (result.isJson) errorMessage(result)?.let { throw APIError.Server(result.status, it) }
        return makeFile(result, suggestedName)
    }

    override fun signOut() {
        token = null
        tokenExpiry = null
        credentials = null
    }
}

/**
 * Le API del sito di Classeviva (`web.spaggiari.eu/rest/w1`): stessi percorsi e formati di quelle
 * dell'app (`rest/v1`), ma per il sito, che entra con il cookie di sessione (PHPSESSID) invece del
 * token. Servono solo a ciò che l'API dell'app potrebbe non dare: i compiti del modulo Compiti.
 *
 * Ogni client ha la sua sessione, con i cookie solo in memoria: gli account non si mescolano e niente
 * resta sul disco. Per entrare usa le credenziali già salvate per l'app, che vanno solo a
 * web.spaggiari.eu, come il login dell'app.
 */
class ClassevivaWebSession {
    companion object {
        const val restBase = "https://web.spaggiari.eu/rest/w1"
        private const val authURL = "https://web.spaggiari.eu/auth-p7/app/default/AuthApi4.php"
        private const val userAgent = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }

    private val cookieJar = MemoryCookieJar()
    private val client = Http.client.newBuilder().cookieJar(cookieJar).build()
    private val signInMutex = Mutex()
    @Volatile private var isSignedIn = false

    /** GET sul sito con il token dell'app (`Z-Auth-Token`, senza cookie): `null` se non risponde con un JSON. */
    suspend fun getWithToken(path: String, token: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(restBase + path).apply {
            for ((key, value) in HttpTransport.defaultHeaders) header(key, value)
            header("Z-Auth-Token", token)
        }.build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw APIError.Offline()
        }
        response.use { if (it.code == 200 && it.isJson) it.body?.string() else null }
    }

    /** GET sul sito con la sua sessione: entra (o rientra, se la sessione è scaduta) con le credenziali. */
    suspend fun get(path: String, credentials: Credentials): String = withContext(Dispatchers.IO) {
        if (!isSignedIn) signIn(credentials)
        repeat(2) { attempt ->
            val request = Request.Builder().url(restBase + path)
                .header("User-Agent", userAgent).header("Accept", "application/json").build()
            val response = try {
                client.newCall(request).execute()
            } catch (e: IOException) {
                throw APIError.Offline()
            }
            response.use { r ->
                if (r.code == 200 && r.isJson) return@withContext r.body?.string().orEmpty()
                // Sessione scaduta: il sito risponde 401/403 o rimanda alla pagina di accesso (HTML).
                val expired = r.code == 401 || r.code == 403 || !r.isJson
                if (!expired || attempt == 1) throw APIError.Server(r.code, "")
                isSignedIn = false
                signIn(credentials)
            }
        }
        throw APIError.NotAuthenticated
    }

    // MARK: Accesso

    private suspend fun signIn(credentials: Credentials) = signInMutex.withLock {
        if (isSignedIn) return@withLock
        var auth = authenticate(
            "aLoginPwd",
            listOf("cid" to "", "uid" to credentials.username, "pwd" to credentials.password, "pin" to "", "target" to ""),
        )
        // Più profili con le stesse credenziali (genitore con più figli): si sceglie quello dell'app.
        if (!auth.bool("loggedIn") && auth.bool("verified") && credentials.ident != null) {
            auth = authenticate("aLoginSam", listOf("uid" to credentials.ident))
        }
        if (!auth.bool("loggedIn")) throw APIError.Unavailable("Il sito di Classeviva non ha accettato l'accesso.")
        isSignedIn = true
    }

    /** Una richiesta ad `AuthApi4.php` (modulo, come il sito): restituisce `data.auth`. */
    private fun authenticate(action: String, fields: List<Pair<String, String>>): JsonObject {
        val form = fields.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
            .toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())
        val request = Request.Builder().url("$authURL?a=$action")
            .header("User-Agent", userAgent).header("Accept", "application/json").post(form).build()
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw APIError.Offline()
        }
        response.use { r ->
            val json = parseJson(r.body?.string().orEmpty()) as? JsonObject
            val auth = ((json?.get("data") as? JsonObject)?.get("auth")) as? JsonObject
            if (r.code !in 200..299 || auth == null) throw APIError.Unavailable("Risposta inattesa dal sito di Classeviva.")
            return auth
        }
    }

    /** Corpo `application/x-www-form-urlencoded`: tutto codificato tranne i caratteri non riservati. */
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private val Response.isJson: Boolean get() = header("Content-Type")?.contains("json") == true
}

/** Cookie solo in memoria, uno per sessione: gli account non si mescolano e niente resta sul disco. */
private class MemoryCookieJar : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        this.cookies.removeAll { old -> cookies.any { it.name == old.name && it.domain == old.domain && it.path == old.path } }
        this.cookies += cookies
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt < now }
        return cookies.filter { it.matches(url) }
    }
}

fun jsonBody(vararg pairs: Pair<String, Any?>): String = buildJsonObject {
    for ((k, v) in pairs) when (v) {
        null -> put(k, JsonNull)
        is String -> put(k, v)
        is Boolean -> put(k, v)
        is Number -> put(k, v)
        is JsonElement -> put(k, v)
        else -> put(k, JsonPrimitive(v.toString()))
    }
}.toString()
