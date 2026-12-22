package com.bcw.classeviva.data

import android.net.Uri
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Un accesso con SPID o CIE, cioè la pagina del sito di un registro che manda al gestore scelto. Qui ci sono
 * solo le regole della navigazione; la pagina la mostra `IdentityLoginActivity`. BCW legge soltanto ciò con
 * cui il registro chiude l'accesso (un token, un codice o i cookie del suo sito), mai le pagine di SPID, CIE
 * o del Ministero. Vale per un accesso solo: ricominciando se ne crea un altro.
 */
class IdentityLogin(val register: Register, school: String? = null) {
    /** Il segreto che lega la fine dell'accesso al suo inizio (didUP, PKCE). */
    private val verifier = randomText(64)
    private val state = randomText(22)
    private val school = school?.trim()?.takeIf { it.matches(Regex("[A-Za-z0-9]{2,20}")) }

    val startURL: String = when (register) {
        Register.classeviva -> "https://web.spaggiari.eu/home/app/default/login_spid.php?mob=on"
        Register.didup -> DidupClient.authorizationURL(verifier, state)
        Register.nuvola -> NuvolaClient.IDENTITY_LOGIN
        Register.axios -> AxiosClient.LOGIN
    }
    val startHost: String = host(startURL).orEmpty()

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
        /**
         * Accesso finito, da usare subito: dove è arrivato e ciò che lo apre (il token di Classeviva, il
         * segreto di didUP, i cookie di Nuvola e Axios).
         */
        data class Finished(val address: String, val secret: String) : Step {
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
            // I collegamenti che tornerebbero alle app ufficiali. Quello di Classeviva vale solo se lo apre il
            // suo sito, quello di didUP solo con il codice di questo accesso (ci arriva dalla pagina del gestore).
            CLASSEVIVA_CALLBACK -> token(uri)?.takeIf { register == Register.classeviva && isPortal(page) }?.let { Step.Finished("", it) } ?: Step.Block
            DIDUP_CALLBACK -> if (register == Register.didup && url.startsWith(DidupClient.REDIRECT) && uri.getQueryParameter("state") == state) Step.Finished(url, verifier) else Step.Block
            "about", "data", "blob" -> Step.Follow
            null, "", "file", "content", "javascript", "bcw" -> Step.Block
            else -> Step.External(url)
        }
    }

    /** La pagina aperta è quella in cui un sito fa entrare (Nuvola, Axios): bastano i suoi cookie. */
    fun finishedAt(url: String?, cookies: (String) -> String?): Step.Finished? {
        val arrived = when (register) {
            Register.nuvola -> isPortal(url) && NuvolaClient.isHome(Uri.parse(url).path.orEmpty())
            Register.axios -> isPortal(url) && url!!.startsWith(AxiosClient.HOME, ignoreCase = true)
            else -> false
        }
        if (!arrived) return null
        return Step.Finished(url!!, WebSession.saved(startHost, cookies("https://$startHost/") ?: return null))
    }

    /** Prepara la prima pagina del registro: per Axios apre "Accesso con SPID/CIE" con il codice della scuola già scritto. */
    fun preparation(url: String?): String? {
        if (register != Register.axios || !isPortal(url) || !url!!.startsWith(AxiosClient.LOGIN, ignoreCase = true)) return null
        val fill = school?.let { "var e=document.getElementById('customeridSpid');if(e&&!e.value){e.value='$it';e.setAttribute('value','$it');}" }.orEmpty()
        return "(function(){var t=document.querySelector('a[href=\"#login_spid\"]');if(t)t.click();$fill})()"
    }

    /** Il sito del registro da cui è cominciato l'accesso, in https. */
    fun isPortal(url: String?): Boolean = url != null && Uri.parse(url).let {
        it.scheme.equals("https", ignoreCase = true) && it.host.equals(startHost, ignoreCase = true) && it.port in setOf(-1, 443) && it.userInfo == null
    }

    /** La pagina di Classeviva in cui, alla fine, compare il token. */
    fun isResultPage(url: String?): Boolean = register == Register.classeviva && isPortal(url) && Uri.parse(url).path.orEmpty().endsWith("/mspidauth.php")

    /** Il token dalla risposta di [READ_TOKEN] (una stringa JSON dentro una stringa JSON), solo se viene da Classeviva. */
    fun tokenFromPage(result: String?): Step.Finished? {
        val text = (parseJson(result ?: return null) as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val page = parseJson(text) as? JsonObject ?: return null
        if (register != Register.classeviva || page.str("origin") != "https://$startHost") return null
        return page.str("token")?.takeIf(tokenPattern::matches)?.let { Step.Finished("", it) }
    }

    companion object {
        const val CIEID_PACKAGE = "it.ipzs.cieid"
        const val CIEID_ACTIVITY = "it.ipzs.cieid.BaseActivity"
        private const val CIE_DOMAIN = "servizicie.interno.gov.it"
        private const val CLASSEVIVA_CALLBACK = "eu.spaggiari.classevivastudente"
        private const val DIDUP_CALLBACK = "it.argosoft.didup.famiglia.new"
        private val tokenPattern = Regex("[A-Za-z0-9._~+/=-]{16,8192}")

        /**
         * Legge il token dalla pagina finale, che serve anche (prima) a scegliere il profilo: senza token non
         * è un errore. L'origine si controlla insieme al token, perché nel frattempo la pagina può cambiare.
         */
        const val READ_TOKEN = "(function(){var e=document.getElementById('spid-patoken')||document.getElementsByName('spid-patoken')[0];" +
            "return JSON.stringify({origin:location.origin,token:e&&e.value?e.value:''});})()"

        /** Il "+" del token è un più, non uno spazio. */
        private fun token(uri: Uri): String? = uri.encodedQuery?.split('&')
            ?.firstOrNull { it.startsWith("spidToken=") }?.substringAfter('=')?.let(Uri::decode)?.takeIf(tokenPattern::matches)

        fun host(url: String?): String? = url?.let { Uri.parse(it).host?.lowercase()?.ifEmpty { null } }

        /** L'indirizzo restituito da CieID dopo la lettura della carta. */
        fun cieResult(url: String?): String? = url?.takeIf { Uri.parse(it).scheme.equals("https", ignoreCase = true) && host(it) != null }

        private fun isCie(host: String?) = host != null && (host.lowercase() == CIE_DOMAIN || host.lowercase().endsWith(".$CIE_DOMAIN"))
    }
}
