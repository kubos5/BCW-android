package com.bcw.classeviva.data

import android.net.Uri
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * L'accesso a Classeviva con SPID o CIE, cioè la pagina del sito di Classeviva che apre l'app ufficiale.
 * Qui ci sono solo le regole della navigazione; la pagina la mostra `IdentityLoginActivity`. BCW legge
 * soltanto il token che Classeviva scrive nell'ultima pagina, mai quelle di SPID, CIE o del Ministero.
 */
object IdentityLogin {
    const val START_URL = "https://web.spaggiari.eu/home/app/default/login_spid.php?mob=on"
    const val PORTAL_HOST = "web.spaggiari.eu"
    const val CIEID_PACKAGE = "it.ipzs.cieid"
    const val CIEID_ACTIVITY = "it.ipzs.cieid.BaseActivity"
    private const val CIE_DOMAIN = "servizicie.interno.gov.it"
    private const val CALLBACK_SCHEME = "eu.spaggiari.classevivastudente"
    private val tokenPattern = Regex("[A-Za-z0-9._~+/=-]{16,8192}")

    /**
     * Legge il token dalla pagina finale, che serve anche (prima) a scegliere il profilo: senza token non
     * è un errore. L'origine si controlla insieme al token, perché nel frattempo la pagina può cambiare.
     */
    const val READ_TOKEN = "(function(){var e=document.getElementById('spid-patoken')||document.getElementsByName('spid-patoken')[0];" +
        "return JSON.stringify({origin:location.origin,token:e&&e.value?e.value:''});})()"

    /** Cosa fare quando la pagina vuole andare a un altro indirizzo. */
    sealed interface Step {
        /** La pagina ci va da sola. */
        data object Follow : Step
        /** Si carica al suo posto quest'altro indirizzo. */
        data class Load(val url: String) : Step
        /** La lettura della carta con l'app CieID, che restituisce l'indirizzo da cui continuare. */
        data class CieID(val url: String) : Step
        /** L'app di un gestore SPID (es. `intent://…`). */
        data class External(val url: String) : Step
        /** Accesso finito: il token da scambiare subito. */
        data class Finished(val pa: String) : Step {
            override fun toString() = "Finished"
        }
        data object Block : Step
    }

    /** `page` è l'indirizzo della pagina che chiede di andare a `url`. */
    fun step(url: String, page: String?): Step {
        val uri = Uri.parse(url)
        return when (uri.scheme?.lowercase()) {
            "https" -> if (isCie(uri.host) && url.contains("/OpenApp")) Step.CieID(url) else Step.Follow
            // Niente pagine in chiaro: Android le rifiuterebbe comunque.
            "http" -> Step.Load(uri.buildUpon().scheme("https").apply { if (uri.port == 80) encodedAuthority(uri.host) }.build().toString())
            // Il collegamento che tornerebbe all'app ufficiale: vale solo se lo apre Classeviva.
            CALLBACK_SCHEME -> token(uri)?.takeIf { isPortal(page) }?.let(Step::Finished) ?: Step.Block
            "about", "data", "blob" -> Step.Follow
            null, "", "file", "content", "javascript", "bcw" -> Step.Block
            else -> Step.External(url)
        }
    }

    /** Il "+" del token è un più, non uno spazio. */
    private fun token(uri: Uri): String? = uri.encodedQuery?.split('&')
        ?.firstOrNull { it.startsWith("spidToken=") }?.substringAfter('=')?.let(Uri::decode)?.takeIf(tokenPattern::matches)

    fun host(url: String?): String? = url?.let { Uri.parse(it).host?.lowercase()?.ifEmpty { null } }

    fun isPortal(url: String?): Boolean = url != null && Uri.parse(url).let {
        it.scheme.equals("https", ignoreCase = true) && it.host.equals(PORTAL_HOST, ignoreCase = true) && it.port in setOf(-1, 443) && it.userInfo == null
    }

    /** La pagina di Classeviva in cui, alla fine, compare il token. */
    fun isResultPage(url: String?): Boolean = isPortal(url) && Uri.parse(url).path.orEmpty().endsWith("/mspidauth.php")

    /** Il token dalla risposta di [READ_TOKEN] (una stringa JSON dentro una stringa JSON), solo se viene da Classeviva. */
    fun tokenFromPage(result: String?): String? {
        val text = (parseJson(result ?: return null) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val page = parseJson(text) as? JsonObject ?: return null
        if (page.str("origin") != "https://$PORTAL_HOST") return null
        return page.str("token")?.takeIf(tokenPattern::matches)
    }

    /** L'indirizzo restituito da CieID dopo la lettura della carta. */
    fun cieResult(url: String?): String? = url?.takeIf { Uri.parse(it).scheme.equals("https", ignoreCase = true) && host(it) != null }

    private fun isCie(host: String?) = host != null && (host.lowercase() == CIE_DOMAIN || host.lowercase().endsWith(".$CIE_DOMAIN"))
}
