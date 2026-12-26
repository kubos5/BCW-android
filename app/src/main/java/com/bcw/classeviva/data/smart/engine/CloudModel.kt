package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.util.str
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Il servizio scelto dall'utente: indirizzo, modello e chiave. La chiave sta solo nel `SecureStore`. */
data class CloudSettings(val address: String, val model: String, val key: String) {
    /** L'indirizzo delle API fino a `/v1`, qualunque parte ne abbia incollato l'utente; solo https, perché c'è la chiave. */
    val base: HttpUrl? get() = base(address)
    val isComplete: Boolean get() = base != null && model.isNotBlank() && key.isNotBlank()
    val host: String get() = base?.host ?: address

    override fun toString() = "CloudSettings($address, $model)"

    companion object {
        fun base(address: String): HttpUrl? {
            var t = address.trim().trimEnd('/')
            if (t.isEmpty()) return null
            if (!t.contains("://")) t = "https://$t"
            t = t.removeSuffix("/chat/completions").removeSuffix("/models").trimEnd('/')
            val url = t.toHttpUrlOrNull() ?: return null
            return url.takeIf { it.isHttps && it.username.isEmpty() && it.query == null && it.host.contains('.') }
        }
    }
}

/**
 * Un servizio con le API compatibili con quelle di OpenAI (`/chat/completions`), con la chiave dell'utente. BCW
 * parla direttamente con quel servizio: nessun testo e nessuna chiave passa da un server di BCW.
 */
class CloudModel(private val settings: CloudSettings) : TextGenerator {
    override val id: String get() = "cloud-${settings.host}-${settings.model}"
    override val isRemote = true

    override suspend fun generate(prompt: String, maxTokens: Int): String {
        var answer = send(prompt, maxTokens, plain = false)
        // I modelli che ragionano rifiutano temperatura e limite: si riprova senza.
        if (answer.first == 400) answer = send(prompt, maxTokens, plain = true)
        val (code, body) = answer
        if (code != 200) throw EngineException(message(code, settings.host))
        return read(body) ?: throw EngineException("${settings.host} ha risposto in un modo che BCW non capisce: controlla l'indirizzo.")
    }

    private suspend fun send(prompt: String, maxTokens: Int, plain: Boolean): Pair<Int, String> {
        val base = settings.base ?: throw EngineException("L'indirizzo del servizio non è valido.")
        val request = Request.Builder().url(base.newBuilder().addPathSegments("chat/completions").build())
            .header("Authorization", "Bearer ${settings.key.trim()}")
            .post(body(settings.model.trim(), prompt, maxTokens, plain).toString().toRequestBody("application/json".toMediaType())).build()
        return try {
            runInterruptible(Dispatchers.IO) { client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() } }
        } catch (e: IOException) {
            throw EngineException("${settings.host} non risponde: controlla la connessione e l'indirizzo.", e)
        } catch (e: IllegalArgumentException) {
            // Una chiave con caratteri che non possono stare in un'intestazione.
            throw EngineException("La chiave non è valida.", e)
        }
    }

    companion object {
        // Niente reindirizzamenti: la chiave va solo all'indirizzo scritto dall'utente.
        private val client by lazy {
            OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(15, TimeUnit.SECONDS).readTimeout(45, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
        }

        internal fun body(model: String, prompt: String, maxTokens: Int, plain: Boolean): JsonObject = buildJsonObject {
            put("model", JsonPrimitive(model))
            put("messages", JsonArray(listOf(JsonObject(mapOf("role" to JsonPrimitive("user"), "content" to JsonPrimitive(prompt))))))
            if (!plain) {
                val tuning = SmartDebug.tuning
                put("temperature", tuning[SmartValue.temperature].let { if (it == 0) JsonPrimitive(0) else JsonPrimitive(it / 10.0) })
                if (tuning[SmartValue.topP] != SmartValue.topP.default) put("top_p", JsonPrimitive(tuning[SmartValue.topP] / 10.0))
                put("max_tokens", JsonPrimitive(maxTokens))
            }
        }

        internal fun read(body: String): String? = runCatching {
            val choice = (Json.parseToJsonElement(body).jsonObject["choices"] as JsonArray).first().jsonObject
            choice["message"]!!.jsonObject.str("content")
        }.getOrNull()

        internal fun message(code: Int, host: String): String = when (code) {
            401, 403 -> "$host non accetta la chiave."
            404 -> "$host non conosce questo modello, o l'indirizzo non è quello delle API."
            402 -> "$host chiede di ricaricare il credito."
            429 -> "Hai raggiunto il limite di richieste di $host: riprova più tardi."
            in 300..399 -> "L'indirizzo rimanda altrove: scrivi quello delle API."
            in 500..599 -> "$host ha un problema: riprova più tardi."
            else -> "$host ha risposto con un errore ($code)."
        }
    }
}
