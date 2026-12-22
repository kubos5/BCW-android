package com.bcw.classeviva.data

import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.nilIfEmpty
import com.bcw.classeviva.util.parseJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/**
 * La parte comune dei registri letti dal loro sito per le famiglie (didUP, Nuvola, Axios): un accesso alla
 * volta, la sessione salvata con le credenziali, l'ultima copia dei dati e le comunicazioni già aperte in BCW.
 */
abstract class WebRegisterClient(
    final override val register: Register,
    protected val web: WebTransport,
    cacheNamespace: String,
    credentials: Credentials?,
) : RegisterClient {
    final override val cache = DiskCache(cacheNamespace)
    @Volatile final override var credentials: Credentials? = credentials
    final override var onCredentialsRenewed: ((Credentials) -> Unit)? = null
    private val loginMutex = Mutex()
    private var pendingLogin: CompletableDeferred<LoginResponse>? = null

    /** La sessione del registro (token, cookie): vive nelle credenziali, così si salva cifrata con loro. */
    protected val session: Map<String, String> get() = credentials?.session ?: emptyMap()
    /** La sessione c'è e, per quanto si sa, vale ancora. */
    protected abstract val hasSession: Boolean

    /** Entra con queste credenziali (o rinnova la loro sessione) e chiama [adopt]. */
    protected abstract suspend fun performLogin(c: Credentials): LoginResponse

    /**
     * Finisce un accesso fatto dall'utente sul sito del registro (SPID, CIE): dall'indirizzo a cui è
     * arrivato e dal segreto con cui era cominciato ricava la sessione. Vale una volta sola.
     */
    open suspend fun finishWebSignIn(address: String, secret: String): Map<String, String> = throw APIError.Unavailable("${register.title} non lo permette.")

    override suspend fun login(): LoginResponse {
        var owner = false
        val login = loginMutex.withLock {
            pendingLogin ?: CompletableDeferred<LoginResponse>().also {
                pendingLogin = it
                owner = true
            }
        }
        if (!owner) return login.await()
        // Un accesso cominciato si finisce anche se chi lo ha chiesto non c'è più: la sessione di prima può
        // già non valere, e gli altri che aspettano ricevono lo stesso risultato.
        withContext(NonCancellable) {
            try {
                login.complete(performLogin(credentials ?: throw APIError.NotAuthenticated))
            } catch (e: Throwable) {
                login.completeExceptionally(e)
            } finally {
                loginMutex.withLock { pendingLogin = null }
            }
        }
        return login.await()
    }

    final override suspend fun ensureSession() {
        if (!hasSession) login()
    }

    /** Tiene la sessione nuova di `c` e la fa salvare (anche se intanto l'utente è uscito: quella vecchia non vale più). */
    protected fun adopt(c: Credentials, session: Map<String, String>): Credentials {
        val renewed = c.with(session)
        if (credentials != null) credentials = renewed
        onCredentialsRenewed?.invoke(renewed)
        return renewed
    }

    /** Una richiesta con la sessione dell'account: se il registro la rifiuta (`NotAuthenticated`) si rientra una volta sola. */
    protected suspend fun <T> authenticated(request: suspend (Map<String, String>) -> T): T {
        ensureSession()
        val used = session
        return try {
            request(used)
        } catch (e: APIError.NotAuthenticated) {
            // Un'altra richiesta può averla già rinnovata.
            if (session == used) login() else ensureSession()
            request(session)
        }
    }

    /** Uno studente dell'account, con la sessione per leggere i suoi dati. */
    protected class Profile(val ident: String, val firstName: String?, val lastName: String?, val school: String?, val session: Map<String, String>) {
        val name: String get() = listOfNotNull(firstName, lastName).joinToString(" ").nameCased().ifEmpty { "Studente" }
    }

    /** Entra nel profilo di `c`, nell'unico che c'è o in quello che sceglierà l'utente. */
    protected fun enter(c: Credentials, profiles: List<Profile>, granted: Map<String, String>): LoginResponse {
        if (profiles.isEmpty()) throw APIError.Unavailable("In questo account di ${register.title} non c'è nessuno studente attivo.")
        val chosen = if (c.ident != null) profiles.firstOrNull { it.ident == c.ident } ?: throw APIError.Unavailable("Lo studente di questo account non è più tra quelli di ${register.title}.")
        else profiles.singleOrNull() ?: throw APIError.NeedsProfileChoice(profiles.map { LoginChoice(it.ident, it.name, it.school ?: "") }, c.with(granted))
        adopt(c.copy(ident = chosen.ident), chosen.session)
        return LoginResponse(chosen.ident, chosen.firstName, chosen.lastName, null, null, emptyList())
    }

    // Il numero di un accesso fatto sul sito (SPID o CIE) lo distingue da quello che lo sostituisce: resta sempre lo stesso.
    private fun Credentials.with(session: Map<String, String>) = copy(session = session + this.session.filterKeys { it == Credentials.SIGN_IN })

    override fun adoptSession(other: RegisterClient) {
        if (other.register == register) credentials?.let { credentials = it.copy(session = other.credentials?.session ?: emptyMap()) }
    }

    override fun signOut() { credentials = null }

    protected fun unexpected() = APIError.Unavailable("Risposta inattesa da ${register.title}.")

    /**
     * Una risposta del registro (`request`), con l'ultima copia per quando manca la rete. Spesso una sola
     * contiene i dati di più sezioni: quelle che si aggiornano nello stesso momento usano la stessa.
     */
    protected inner class Source(private val key: String, private val request: suspend () -> JsonElement) {
        private val mutex = Mutex()
        private var answer: CompletableDeferred<JsonElement>? = null
        private var goodUntil = Instant.MIN
        @Volatile private var saved: JsonElement? = null

        suspend fun load(): FetchResult<JsonElement> = try {
            FetchResult(fresh(), false)
        } catch (e: APIError.Offline) {
            FetchResult(cached() ?: throw e, true)
        }

        suspend fun fresh(): JsonElement {
            var owner = false
            val current = mutex.withLock {
                answer?.takeIf { !it.isCompleted || Instant.now().isBefore(goodUntil) } ?: CompletableDeferred<JsonElement>().also {
                    answer = it
                    owner = true
                }
            }
            // Una richiesta cominciata si finisce: la possono aspettare anche altre sezioni.
            if (owner) withContext(NonCancellable) {
                try {
                    val json = request()
                    cache.store(json.toString(), key)
                    saved = json
                    goodUntil = Instant.now().plusSeconds(SHARED_SECONDS)
                    current.complete(json)
                } catch (e: Throwable) {
                    mutex.withLock { if (answer === current) answer = null }
                    current.completeExceptionally(e)
                }
            }
            return current.await()
        }

        suspend fun cached(): JsonElement? = saved ?: cache.load(key)?.let(::parseJson)?.also { saved = it }

        fun <T> reading(parse: suspend (JsonElement) -> T) = Reading(
            load = {
                val result = load()
                FetchResult(decode { parse(result.value) }, result.fromCache)
            },
            cached = { cached()?.let { json -> runCatching { decode { parse(json) } }.getOrNull() } },
        )
    }

    protected fun <T> reading(key: String, parse: suspend (JsonElement) -> T, request: suspend () -> JsonElement) = Source(key, request).reading(parse)

    private suspend fun <T> decode(parse: suspend () -> T): T = try {
        withContext(Dispatchers.Default) { parse() }
    } catch (e: APIError) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        throw unexpected()
    }

    // MARK: Comunicazioni aperte

    // Leggere una comunicazione o una nota in BCW non lo dice al registro, che ha solo la presa visione
    // ufficiale: qui si ricorda quali sono già state aperte, così non restano da leggere per sempre.
    private val openedKey = "bcw-opened"
    private var openedIds: Set<Long>? = null

    protected suspend fun opened(): Set<Long> = openedIds
        ?: ((cache.load(openedKey)?.let(::parseJson) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toLongOrNull() }?.toSet() ?: emptySet()).also { openedIds = it }

    private suspend fun markOpened(id: Long) {
        val all = opened() + id
        openedIds = all
        cache.store(JsonArray(all.map { JsonPrimitive(it) }).toString(), openedKey)
    }

    /**
     * Una comunicazione di un registro che dà il testo già con l'elenco. `pending`: ciò che la scuola
     * chiede e che si può fare solo sul registro; finché c'è, resta da leggere.
     */
    protected fun notice(
        id: Long, date: LocalDate?, title: String, text: List<String?>, category: String, files: List<NoticeAttachment>, isRead: Boolean,
        code: String = "", validTo: LocalDate? = null, pending: List<String> = emptyList(),
    ) = Notice(
        pubId = id, publishedAt = date?.atStartOfDay(), isRead = isRead, eventCode = code, contentId = id, validFrom = null, validTo = validTo, isValid = true, status = "",
        title = if (title.length <= 160) title else title.take(159).trimEnd() + "…", category = category, hasChanged = false, hasAttachments = files.isNotEmpty(),
        needsJoin = false, needsReply = false, needsFile = false, needsSign = false, attachments = files,
        text = (text.mapNotNull { it.nilIfEmpty() } + pending).joinToString("\n\n"),
    )

    /** Il testo è già arrivato con l'elenco: si ricorda solo che è stata aperta. La presa visione ufficiale si dà sul registro. */
    override suspend fun openNotice(notice: Notice, join: Boolean?, sign: Boolean?, text: String?): NoticeDetail {
        markOpened(notice.id)
        return NoticeDetail(title = null, text = notice.text, joined = false, signed = false, replyText = null)
    }

    override suspend fun readNote(note: Note): String? {
        markOpened(note.id)
        return null
    }

    private companion object {
        /** Per quanto una risposta appena arrivata vale anche per chi la chiede dopo (es. le lezioni). */
        const val SHARED_SECONDS = 30L
    }
}

/** Il giorno scritto da un registro: `AAAA-MM-GG` (anche con l'ora) o `GG/MM/AAAA`, senza spostarlo di fuso. */
internal fun registerDay(text: String): LocalDate? {
    val value = text.trim()
    Regex("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})").find(value)?.destructured?.let { (d, m, y) -> return runCatching { LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
    return runCatching { LocalDate.parse(value.take(10)) }.getOrNull()
}

/** "08:10"; "00:00" vuol dire che l'ora non c'è. */
internal fun registerTime(text: String?): LocalTime? =
    Regex("^(\\d{1,2})[:.](\\d{2})").find(text?.trim() ?: "")?.destructured?.let { (h, m) -> runCatching { LocalTime.of(h.toInt(), m.toInt()) }.getOrNull() }?.takeIf { it != LocalTime.MIDNIGHT }

/** Il valore di un voto scritto per esteso ("7½", "8+", "6-", "6/7", "7,5"); `null` per i giudizi. */
internal fun gradeValue(text: String?): Double? {
    val match = Regex("^(\\d{1,2}(?:[.,]\\d{1,3})?)\\s*(½|/\\s*(\\d{1,2})|\\+|-|−)?\\s*$").find(text?.trim() ?: "") ?: return null
    val base = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val sign = match.groupValues[2]
    val value = when {
        sign.isEmpty() -> base
        sign == "½" -> base + 0.5
        sign == "+" -> base + 0.25
        sign.startsWith("/") -> if (match.groupValues[3].toDoubleOrNull() == base + 1) base + 0.5 else return null
        else -> base - 0.25
    }
    return value.takeIf { it in 0.0..10.0 }
}
