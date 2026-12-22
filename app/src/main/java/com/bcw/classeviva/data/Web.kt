package com.bcw.classeviva.data

import com.bcw.classeviva.util.parseJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/** Una richiesta a un sito: i registri diversi da Classeviva si leggono dai loro siti per le famiglie. */
class WebRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val bodyType: String = FORM,
) {
    companion object {
        const val FORM = "application/x-www-form-urlencoded"
        const val JSON = "application/json; charset=utf-8"

        /** Un modulo compilato, come lo manda un browser. */
        fun form(url: String, fields: List<Pair<String, String>>, headers: Map<String, String> = emptyMap()) =
            WebRequest(url, "POST", headers, formBody(fields))

        fun formBody(fields: List<Pair<String, String>>) =
            fields.joinToString("&") { (key, value) -> "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}" }
    }
}

/** [headers]: nomi in minuscolo, anche ripetuti (`set-cookie`). */
class WebResponse(val url: String, val status: Int, val headers: List<Pair<String, String>>, val data: ByteArray) {
    constructor(url: String, status: Int, text: String, vararg headers: Pair<String, String>) : this(url, status, headers.toList(), text.toByteArray())

    val text: String get() = data.toString(Charsets.UTF_8)
    val json: JsonElement? get() = parseJson(text)?.takeIf { it is JsonObject || it is JsonArray }
    val isSuccess: Boolean get() = status in 200..299
    fun header(name: String): String? = headers.firstOrNull { it.first == name }?.second
    /** Dove manda un reindirizzamento, come indirizzo completo. */
    val location: String? get() = if (status in 300..399) header("location")?.let { resolveURL(url, it) } else null
    /** Il file, per l'anteprima. */
    fun file(name: String?) = makeFile(HttpResult(status, header("content-type"), fileName(header("content-disposition")), data), name)
}

/** L'indirizzo a cui porta un collegamento di una pagina (`null` se non è un indirizzo). */
fun resolveURL(base: String, link: String): String? = when {
    // Gli schemi delle app (`it.argosoft.didup…://`) non sono pagine web, ma dicono che l'accesso è finito.
    Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(link) -> link
    else -> base.toHttpUrlOrNull()?.resolve(link)?.toString()
}

/** Chi manda le richieste: la rete o, nelle prove, un sito finto. I reindirizzamenti non si seguono. */
fun interface WebTransport {
    suspend fun send(request: WebRequest): WebResponse
}

object NetworkWeb : WebTransport {
    /** Come il browser di un telefono: i portali rispondono a quello. */
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private val client by lazy { Http.client.newBuilder().followRedirects(false).followSslRedirects(false).build() }

    override suspend fun send(request: WebRequest): WebResponse = withContext(Dispatchers.IO) {
        DebugOverrides.simulateNetwork()
        val builder = Request.Builder().url(request.url).header("User-Agent", USER_AGENT).header("Accept-Language", "it-IT,it;q=0.9")
        for ((key, value) in request.headers) builder.header(key, value)
        // Come byte: con una stringa OkHttp aggiungerebbe il charset al tipo del modulo.
        if (request.method == "GET") builder.get()
        else builder.method(request.method, (request.body ?: "").toByteArray().toRequestBody(request.bodyType.toMediaType()))
        try {
            client.newCall(builder.build()).execute().use { response ->
                WebResponse(request.url, response.code, response.headers.map { (name, value) -> name.lowercase(java.util.Locale.ROOT) to value }, response.body?.bytes() ?: ByteArray(0))
            }
        } catch (e: IOException) {
            throw APIError.Offline()
        }
    }
}

/**
 * Una visita a un sito, con i suoi cookie: ognuno torna solo all'host (o al dominio) che l'ha dato. Solo
 * indirizzi https: credenziali e cookie non viaggiano mai in chiaro.
 */
class WebSession(private val transport: WebTransport, private val siteName: String, saved: String? = null) {
    private class Cookie(val domain: String, val hostOnly: Boolean, val name: String, val value: String)
    private val cookies = mutableListOf<Cookie>()

    init {
        for (item in (saved?.let(::parseJson) as? JsonArray).orEmpty()) {
            val fields = (item as? JsonArray)?.map { (it as? JsonPrimitive)?.content ?: "" } ?: continue
            if (fields.size == 4) cookies += Cookie(fields[0], fields[1] == "1", fields[2], fields[3])
        }
    }

    /** I cookie, da salvare con le credenziali (sono una chiave di accesso). */
    @Synchronized
    fun save(): String = JsonArray(cookies.map { c -> JsonArray(listOf(c.domain, if (c.hostOnly) "1" else "0", c.name, c.value).map(::JsonPrimitive)) }).toString()

    @Synchronized
    fun cookie(name: String): String? = cookies.lastOrNull { it.name == name }?.value

    suspend fun send(request: WebRequest): WebResponse {
        if (!request.url.startsWith("https://", ignoreCase = true)) throw APIError.Unavailable("Accesso interrotto: $siteName ha mandato a una pagina non sicura.")
        val cookie = cookieHeader(request.url)
        val sent = if (cookie.isEmpty()) request
        else WebRequest(request.url, request.method, request.headers + ("Cookie" to cookie), request.body, request.bodyType)
        val response = try {
            transport.send(sent)
        } catch (e: APIError.Offline) {
            throw APIError.Offline("Impossibile contattare $siteName.")
        }
        collect(response)
        return response
    }

    /**
     * Segue i reindirizzamenti come un browser, fino a una pagina o a un indirizzo per cui `stop` è vero
     * (che non si apre: la risposta è `null`, l'indirizzo è il primo valore).
     */
    suspend fun follow(request: WebRequest, stop: (String) -> Boolean = { false }): Pair<String, WebResponse?> {
        var next = request
        repeat(MAX_REDIRECTS) {
            if (stop(next.url)) return next.url to null
            val response = send(next)
            val location = response.location ?: return next.url to response
            // 307 e 308 ripetono la richiesta com'era, gli altri la pagina nuova la leggono.
            next = if (response.status == 307 || response.status == 308) WebRequest(location, next.method, next.headers, next.body, next.bodyType)
            else WebRequest(location, headers = next.headers)
        }
        throw APIError.Unavailable("Accesso interrotto: $siteName continua a cambiare pagina.")
    }

    @Synchronized
    private fun cookieHeader(url: String): String {
        val host = url.toHttpUrlOrNull()?.host ?: return ""
        return cookies.filter { host == it.domain || (!it.hostOnly && host.endsWith("." + it.domain)) }.joinToString("; ") { "${it.name}=${it.value}" }
    }

    @Synchronized
    private fun collect(response: WebResponse) {
        val host = response.url.toHttpUrlOrNull()?.host ?: return
        for ((key, header) in response.headers) {
            if (key != "set-cookie") continue
            val parts = header.split(';').map { it.trim() }
            val name = parts[0].substringBefore('=', "").ifEmpty { null } ?: continue
            val value = parts[0].substringAfter('=')
            var domain = host
            var hostOnly = true
            var expired = value.isEmpty()
            for (part in parts.drop(1)) {
                val attribute = part.substringAfter('=', "").trim()
                when (part.substringBefore('=').trim().lowercase()) {
                    "domain" -> attribute.trimStart('.').lowercase().takeIf { it.contains('.') && (host == it || host.endsWith(".$it")) }?.let {
                        domain = it
                        hostOnly = false
                    }
                    "max-age" -> if ((attribute.toLongOrNull() ?: 1) <= 0) expired = true
                }
            }
            cookies.removeAll { it.domain == domain && it.name == name }
            if (!expired) cookies += Cookie(domain, hostOnly, name, value)
        }
    }

    private companion object { const val MAX_REDIRECTS = 20 }
}

/** Quanto basta di una pagina HTML per andare avanti in un accesso: moduli, collegamenti e reindirizzamenti. */
class WebPage(html: String, private val url: String) {
    class Button(val name: String?, val value: String, val label: String)
    class Form(val action: String, val method: String, val fields: List<Pair<String, String>>, val buttons: List<Button>, val hasPassword: Boolean) {
        fun field(name: String): String? = fields.firstOrNull { it.first == name }?.second
    }

    private val source = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL).replace(html, "")
    val title: String = Regex("<title[^>]*>(.*?)</title>", dotAll).find(source)?.groupValues?.get(1)?.let(::plainText) ?: ""
    val forms: List<Form> = Regex("<form\\b([^>]*)>(.*?)(?:</form>|$)", dotAll).findAll(source).map { match ->
        val form = attributes(match.groupValues[1])
        val content = match.groupValues[2]
        val inputs = Regex("<input\\b([^>]*)>", dotAll).findAll(content).map { attributes(it.groupValues[1]) }.toList()
        val fields = inputs.filter {
            val type = it["type"]?.lowercase() ?: "text"
            // Le caselle non spuntate un browser non le manda; quelle degli "scope" sono i permessi che chiediamo noi.
            !it["name"].isNullOrEmpty() && type !in setOf("submit", "image", "button", "reset", "file", "password") &&
                (type !in setOf("checkbox", "radio") || "checked" in it || it.getValue("name").contains("scope", ignoreCase = true))
        }.map { it.getValue("name") to (it["value"] ?: if (it["type"]?.lowercase() in setOf("checkbox", "radio")) "on" else "") }
        val buttons = inputs.filter { it["type"]?.lowercase() in setOf("submit", "image") }.map { Button(it["name"], it["value"] ?: "", it["value"] ?: "") } +
            Regex("<button\\b([^>]*)>(.*?)</button>", dotAll).findAll(content)
                .map { attributes(it.groupValues[1]) to plainText(it.groupValues[2]) }
                .filter { (button, _) -> (button["type"] ?: "submit").equals("submit", ignoreCase = true) }
                .map { (button, label) -> Button(button["name"], button["value"] ?: "", label) }
        Form(
            action = form["action"].takeUnless { it.isNullOrEmpty() }?.let { resolveURL(url, it) } ?: url,
            method = (form["method"] ?: "get").uppercase(java.util.Locale.ROOT), fields = fields, buttons = buttons.toList(),
            hasPassword = inputs.any { it["type"].equals("password", ignoreCase = true) },
        )
    }.toList()
    val links: List<Pair<String, String>> = Regex("<a\\b([^>]*)>(.*?)</a>", dotAll).findAll(source)
        .mapNotNull { match -> attributes(match.groupValues[1])["href"]?.let { it to plainText(match.groupValues[2]) } }.toList()

    fun hidden(name: String): String? = forms.firstNotNullOfOrNull { it.field(name) }

    /** Un indirizzo che comincia così, ovunque nella pagina (anche dentro uno script). */
    fun address(prefix: String): String? = Regex(Regex.escape(prefix) + "[^\\s\"'<>\\\\`]*").find(unescape(source))?.value

    /**
     * Il passo con cui un browser andrebbe avanti da questa pagina senza che l'utente scriva niente: un
     * reindirizzamento, un modulo da confermare (es. il consenso) o un collegamento "Continua".
     */
    fun nextStep(): WebRequest? {
        val refresh = Regex("<meta\\b([^>]*)>", dotAll).findAll(source).map { attributes(it.groupValues[1]) }
            .firstOrNull { it["http-equiv"].equals("refresh", ignoreCase = true) }
            ?.get("content")?.let { Regex("url\\s*=\\s*['\"]?([^'\";]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.trim() }
        val script = Regex("location(?:\\.href)?\\s*=\\s*[\"'`]([^\"'`]+)[\"'`]|location\\.(?:replace|assign)\\(\\s*[\"'`]([^\"'`]+)[\"'`]", RegexOption.IGNORE_CASE)
            .find(unescape(source))?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        for (target in listOf(refresh, script)) {
            if (target == null || target.startsWith("#") || target.startsWith("javascript:")) continue
            resolveURL(url, target)?.let { return WebRequest(it) }
        }
        for (form in forms) {
            // Di nuovo il modulo di accesso: mandarlo vuoto non serve.
            if (form.hasPassword) continue
            val accepted = form.buttons.firstOrNull { !NEGATIVE.containsMatchIn("${it.name ?: ""} ${it.value} ${it.label}") }
            if (form.buttons.isNotEmpty() && accepted == null) continue
            val fields = form.fields + listOfNotNull(accepted?.name?.takeIf { it.isNotEmpty() }?.let { it to accepted.value })
            if (fields.isEmpty()) continue
            return if (form.method == "POST") WebRequest.form(form.action, fields)
            else WebRequest(form.action.substringBefore('?') + "?" + WebRequest.formBody(fields))
        }
        return links.firstOrNull { (href, label) -> !href.startsWith("#") && !href.startsWith("javascript:") && FORWARD.containsMatchIn(label) }
            ?.let { resolveURL(url, it.first) }?.let { WebRequest(it) }
    }

    companion object {
        private val dotAll = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        private val NEGATIVE = Regex("rifiut|nega|deny|reject|annull|cancel|indietro", RegexOption.IGNORE_CASE)
        private val FORWARD = Regex("continu|prosegui|avanti|accedi all'app|apri", RegexOption.IGNORE_CASE)
        private val ATTRIBUTE = Regex("([a-zA-Z_:][-a-zA-Z0-9_:.]*)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+)))?")

        private fun attributes(text: String): Map<String, String> = ATTRIBUTE.findAll(text).associate { match ->
            match.groupValues[1].lowercase(java.util.Locale.ROOT) to decodeEntities(match.groupValues.drop(2).firstOrNull { it.isNotEmpty() } ?: "")
        }

        /** Il testo che si legge in un pezzo di HTML, con gli a capo. */
        fun plainText(html: String): String {
            val broken = html.replace(Regex("<br\\s*/?>|</(?:p|div|li|h\\d|tr)>", RegexOption.IGNORE_CASE), "\n")
            return decodeEntities(broken.replace(Regex("<[^>]*>"), "")).lines().joinToString("\n") { it.trim().replace(Regex("[ \\t\\u00A0]+"), " ") }
                .replace(Regex("\n{3,}"), "\n\n").trim()
        }

        private val named = mapOf(
            "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "agrave" to "à", "egrave" to "è", "eacute" to "é",
            "igrave" to "ì", "ograve" to "ò", "ugrave" to "ù", "Agrave" to "À", "Egrave" to "È", "Eacute" to "É", "Igrave" to "Ì", "Ograve" to "Ò", "Ugrave" to "Ù",
            "deg" to "°", "ordf" to "ª", "ordm" to "º", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“", "laquo" to "«", "raquo" to "»",
            "ndash" to "–", "mdash" to "–", "hellip" to "…", "euro" to "€", "frac12" to "½",
        )

        fun decodeEntities(text: String): String = Regex("&(#[xX]?[0-9a-fA-F]+|[a-zA-Z0-9]+);").replace(text) { match ->
            val name = match.groupValues[1]
            val code = when {
                name.startsWith("#x", ignoreCase = true) -> name.drop(2).toIntOrNull(16)
                name.startsWith("#") -> name.drop(1).toIntOrNull()
                else -> null
            }
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else named[name] ?: match.value
        }

        /** Toglie entità ed escape di JavaScript, per trovare gli indirizzi dentro gli script. */
        private fun unescape(text: String) = decodeEntities(text).replace("\\/", "/").replace("\\u0026", "&").replace("\\u003d", "=").replace("\\x26", "&")
    }
}
