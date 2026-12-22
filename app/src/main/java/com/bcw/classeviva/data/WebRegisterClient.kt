package com.bcw.classeviva.data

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
        // `id` distingue un accesso fatto sul sito (SPID o CIE) da quello che lo sostituisce: resta sempre lo stesso.
        val renewed = c.copy(session = session + c.session.filterKeys { it == Credentials.SIGN_IN })
        if (credentials != null) credentials = renewed
        onCredentialsRenewed?.invoke(renewed)
        return renewed
    }

    /** La sessione è stata rifiutata: la prossima richiesta rifà l'accesso. `used` è quella con cui si è provato. */
    protected suspend fun renewSession(used: Map<String, String>) {
        // Un'altra richiesta può averla già rinnovata.
        if (session == used) login() else ensureSession()
    }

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

    protected suspend fun markOpened(id: Long) {
        val all = opened() + id
        openedIds = all
        cache.store(JsonArray(all.map { JsonPrimitive(it) }).toString(), openedKey)
    }

    private companion object {
        /** Per quanto una risposta appena arrivata vale anche per chi la chiede dopo (es. le lezioni). */
        const val SHARED_SECONDS = 30L
    }
}
