package com.bcw.classeviva.data

import com.bcw.classeviva.data.IdentityLogin.Step
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList

/** Accesso a Classeviva con SPID o CIE: scambio e rinnovo del token, account salvati, navigazione della pagina. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class IdentityLoginTest {
    /** Server finto con i token di prova: come Classeviva, a ogni rinnovo cambia la credenziale e la vecchia non vale più. */
    private class FakeServer : Transport {
        val requests = CopyOnWriteArrayList<Triple<String, String?, String?>>()
        var logins = 0
        var refresh = ""
        val valid = mutableSetOf<String>()
        /** Risposta al posto del rinnovo (stato e corpo). */
        var refusal: Pair<Int, String>? = null
        var ident = "S1234567X"

        private fun json(status: Int, text: String, headers: Map<String, String> = emptyMap()) =
            HttpResult(status, "application/json", null, text.toByteArray(), headers)

        private fun accept(): HttpResult {
            val n = ++logins
            refresh = "rinnovo-$n"
            valid.clear()
            valid += "token-$n"
            return json(200, """{"ident":"$ident","firstName":"Prova","lastName":"Prova","token":"token-$n","expire":"2099-01-01T00:00:00+01:00"}""",
                mapOf("z-spid-rauth" to refresh))
        }

        override suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult {
            requests += Triple(path, body, token)
            delay(20)
            val sent = parseJson(body ?: "{}") as JsonObject
            return when (path) {
                "/auth/spidlogin" -> if (sent.str("pa") == PA) accept() else json(422, """{"error":"InvalidPAToken"}""")
                "/auth/spidrf" -> refusal?.let { json(it.first, it.second) }
                    ?: if (sent.str("pa") == PA && sent.str("rf") == refresh && token == null) accept() else json(422, """{"error":"RFTokenNotValid"}""")
                else -> if (token in valid) json(200, "{}") else json(401, """{"error":"token scaduto"}""")
            }
        }
    }

    private companion object { const val PA = "token-pagina+di/prova==" }

    private fun loggedIn(server: FakeServer): ClassevivaClient {
        val client = ClassevivaClient(server, "prova-spid", null)
        runBlocking { client.loginWithIdentity(PA) }
        return client
    }

    // MARK: Scambio e rinnovo

    @Test fun firstLoginKeepsIdentAndRefresh() {
        val server = FakeServer()
        val client = loggedIn(server)
        assertEquals("token-1", client.token)
        assertEquals("1234567", client.studentId)
        val identity = client.credentials!!.identity!!
        assertEquals("rinnovo-1", identity.refresh)
        assertEquals("", client.credentials!!.password)
        // La prima volta `rf` c'è ed è nullo, come nell'app ufficiale.
        assertEquals("""{"pa":"$PA","rf":null}""", server.requests.single().second)
        assertFalse("I token non finiscono nei messaggi", client.credentials.toString().contains("rinnovo-1"))
    }

    @Test fun expiredTokenIsRenewedOnceAndSaved() = runBlocking {
        val server = FakeServer()
        val client = loggedIn(server)
        val saved = mutableListOf<DigitalIdentity>()
        client.onIdentityRenewed = { saved += it }
        server.valid.clear()

        val results = (0..6).map { i -> async { client.raw("GET", "prova/$i") } }.awaitAll()

        assertTrue(results.all { it.status == 200 })
        assertEquals("Un solo rinnovo per sette richieste", 2, server.logins)
        assertEquals(listOf("rinnovo-2"), saved.map { it.refresh })
        assertEquals("token-2", saved.single().token)
        // Il rinnovo dopo usa la credenziale nuova.
        server.valid.clear()
        assertEquals(200, client.raw("GET", "prova").status)
        assertEquals("rinnovo-3", saved.last().refresh)
    }

    @Test fun refusedRenewalAsksToSignInAgain() = runBlocking {
        val server = FakeServer()
        val client = loggedIn(server)
        server.valid.clear()
        server.refusal = 422 to """{"error":"RFTokenNotValid"}"""
        val error = runCatching { client.raw("GET", "prova") }.exceptionOrNull()
        assertSame(APIError.IdentityExpired, error)
    }

    /** Un guasto o una pagina di errore della rete davanti a Classeviva non vuol dire che l'accesso è scaduto. */
    @Test fun outagesAreNotAnExpiredLogin() = runBlocking {
        val server = FakeServer()
        val client = loggedIn(server)
        for (refusal in listOf(503 to "", 403 to "<html>Access Denied</html>", 500 to """{"error":"x"}""")) {
            server.valid.clear()
            server.refusal = refusal
            assertTrue("$refusal", runCatching { client.raw("GET", "prova") }.exceptionOrNull() is APIError.Server)
        }
        server.refusal = null
        assertEquals("Passato il guasto, l'accesso è ancora buono", 200, client.raw("GET", "prova").status)
    }

    /** Nel primo minuto il rinnovo viene rifiutato: una sezione che la scuola non dà non deve far perdere le altre. */
    @Test fun earlyRenewalKeepsTheFirstToken() = runBlocking {
        val server = FakeServer()
        val client = loggedIn(server)
        server.refusal = 422 to """{"error":"PATokenNotYetExpired"}"""
        val good = server.valid.toSet()
        server.valid.clear()
        assertTrue(runCatching { client.raw("GET", "negata") }.exceptionOrNull() is APIError)
        server.valid += good
        assertEquals("token-1", client.token)
        assertEquals(200, client.raw("GET", "prova").status)
    }

    @Test fun renewalIsSavedEvenIfTheCallerLeaves() = runBlocking {
        val server = FakeServer()
        val client = loggedIn(server)
        val saved = mutableListOf<DigitalIdentity>()
        client.onIdentityRenewed = { saved += it }
        server.valid.clear()
        val job = launch(Dispatchers.Default) { client.raw("GET", "prova") }
        while (server.requests.none { it.first == "/auth/spidrf" }) delay(2)
        job.cancelAndJoin()
        assertEquals(listOf("rinnovo-2"), saved.map { it.refresh })
    }

    // MARK: Account salvati

    @Test fun savedAccountKeepsTheIdentity() {
        val identity = DigitalIdentity(PA, "rinnovo", "token", LocalDateTime.of(2026, 12, 22, 16, 30, 5))
        val account = SavedAccount("id", Credentials("S1234567X", "", "S1234567X", identity), "Prova", "Scuola")
        assertEquals(account, savedAccountFrom(parseJson(account.toJson().toString()) as JsonObject))
        val password = SavedAccount("id", Credentials("prova", "password", null), "Prova", null)
        assertEquals(password, savedAccountFrom(parseJson(password.toJson().toString()) as JsonObject))
    }

    // MARK: Navigazione

    private val page = "https://web.spaggiari.eu/home/app/default/mspidauth.php"

    @Test fun navigationSteps() {
        assertEquals(Step.Follow, IdentityLogin.step("https://posteid.poste.it/jod-fs/login?x=a|b", page))
        assertEquals(Step.Follow, IdentityLogin.step("https://eid.istruzione.it:8443/acs", page))
        assertEquals(Step.Load("https://eid.istruzione.it/acs?a=1%2B2#f"), IdentityLogin.step("http://eid.istruzione.it/acs?a=1%2B2#f", page))
        assertEquals(Step.Load("https://eid.istruzione.it/acs"), IdentityLogin.step("http://eid.istruzione.it:80/acs", page))
        val openApp = "https://idserver.servizicie.interno.gov.it/idp/login/OpenApp?SAMLRequest=x"
        assertEquals(Step.CieID(openApp), IdentityLogin.step(openApp, page))
        assertEquals("Solo il server della CIE apre CieID", Step.Follow, IdentityLogin.step("https://servizicie.interno.gov.it.example/OpenApp", page))
        assertEquals(Step.External("intent://x#Intent;scheme=spid;end"), IdentityLogin.step("intent://x#Intent;scheme=spid;end", page))
        for (url in listOf("file:///data/x", "content://com.bcw/x", "javascript:alert(1)", "bcw://voti")) assertEquals(Step.Block, IdentityLogin.step(url, page))
    }

    @Test fun callbackOnlyFromClasseviva() {
        val callback = "eu.spaggiari.classevivastudente://spid-callback?x=1&spidToken=abcdefghij+klmnop/qr=="
        assertEquals("Il + resta un +", Step.Finished("abcdefghij+klmnop/qr=="), IdentityLogin.step(callback, page))
        assertEquals(Step.Finished("abcdefghij+klmnop/qr=="), IdentityLogin.step(callback.replace("+", "%2B").replace("==", "%3D%3D"), page))
        for (other in listOf(null, "https://web.spaggiari.eu.example/", "http://web.spaggiari.eu/", "https://a@web.spaggiari.eu/", "https://eid.istruzione.it/")) {
            assertEquals("$other", Step.Block, IdentityLogin.step(callback, other))
        }
        assertEquals(Step.Block, IdentityLogin.step("eu.spaggiari.classevivastudente://spid-callback", page))
    }

    @Test fun tokenOnlyFromTheResultPage() {
        fun answer(origin: String, token: String) = "\"{\\\"origin\\\":\\\"$origin\\\",\\\"token\\\":\\\"$token\\\"}\""
        assertEquals("abcdefghij+klmnop==", IdentityLogin.tokenFromPage(answer("https://web.spaggiari.eu", "abcdefghij+klmnop==")))
        assertNull("Prima si sceglie il profilo", IdentityLogin.tokenFromPage(answer("https://web.spaggiari.eu", "")))
        assertNull(IdentityLogin.tokenFromPage(answer("https://example.com", "abcdefghij+klmnop==")))
        assertNull(IdentityLogin.tokenFromPage("null"))
        assertNull(IdentityLogin.tokenFromPage(null))
        assertTrue(IdentityLogin.isResultPage(page))
        assertFalse(IdentityLogin.isResultPage("https://web.spaggiari.eu/home/app/default/login_spid.php?mob=on"))
        assertFalse(IdentityLogin.isResultPage("https://example.com/mspidauth.php"))
    }

    @Test fun cieReturnsAnHttpsPage() {
        assertNotNull(IdentityLogin.cieResult("https://idserver.servizicie.interno.gov.it/idp/x"))
        for (url in listOf(null, "", "http://idserver.servizicie.interno.gov.it/", "javascript:alert(1)", "https://")) assertNull("$url", IdentityLogin.cieResult(url))
    }
}
