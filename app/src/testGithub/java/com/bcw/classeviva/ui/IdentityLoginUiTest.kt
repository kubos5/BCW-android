package com.bcw.classeviva.ui

import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.test.onAllNodesWithText
import com.bcw.classeviva.data.DemoTransport
import com.bcw.classeviva.data.HttpResult
import com.bcw.classeviva.data.IdentityLogin
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.Transport
import com.bcw.classeviva.ui.screens.login.IdentityLoginActivity
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/** "Entra con SPID o CIE" (4.2): il pulsante, la pagina, l'account che ne esce e l'accesso scaduto. Tutto con un server finto. */
class IdentityLoginUiTest : AppUiHarness() {
    /** I dati della demo dietro un accesso finto con SPID: il token vale finché `expired` è falso. */
    private class FakeClasseviva : Transport {
        private val demo = DemoTransport()
        var expired = false
        var exchanges = 0

        override suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult = when {
            path == "/auth/spidlogin" || path == "/auth/login" -> {
                exchanges += 1
                expired = false
                HttpResult(200, "application/json", null,
                    """{"ident":"S1234567X","firstName":"PROVA","lastName":"STUDENTE","token":"token-$exchanges","expire":"2099-01-01T00:00:00+01:00"}""".toByteArray(),
                    mapOf("z-spid-rauth" to "rinnovo-$exchanges"))
            }
            // Una sezione che dà un altro errore non copre l'avviso dell'accesso scaduto.
            expired && path.endsWith("/periods") -> HttpResult(400, "application/json", null, """{"error":"","message":"Anno Scolastico non valido: 0"}""".toByteArray())
            path == "/auth/spidrf" -> HttpResult(422, "application/json", null, """{"error":"RFTokenNotValid"}""".toByteArray())
            expired -> HttpResult(401, "application/json", null, "{}".toByteArray())
            else -> demo.send(method, path, body, token)
        }
    }

    private val server = FakeClasseviva()
    private val pa = "token-pagina+di/prova=="
    private val resultPage = "https://web.spaggiari.eu/home/app/default/mspidauth.php"

    private fun open(): ActivityController<IdentityLoginActivity> {
        val controller = Robolectric.buildActivity(IdentityLoginActivity::class.java)
        rule.runOnUiThread { controller.setup() }
        settle(500)
        return controller
    }

    private fun web(activity: IdentityLoginActivity): WebView =
        IdentityLoginActivity::class.java.getDeclaredMethod("getWeb").apply { isAccessible = true }.invoke(activity) as WebView

    private fun request(url: String) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame() = true
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = "GET"
        override fun getRequestHeaders() = emptyMap<String, String>()
    }

    private fun follow(web: WebView, url: String): Boolean {
        var handled = false
        rule.runOnUiThread { handled = shadowOf(web).webViewClient.shouldOverrideUrlLoading(web, request(url)) }
        return handled
    }

    @Test
    fun buttonExplainsThenOpensThePage() {
        settle(3000)
        skipIntro()
        waitForText("Entra con SPID o CIE")
        shot("identity-login-button")
        click("Entra con SPID o CIE")
        waitForText("Continua")
        shot("identity-login-dialog")
        click("Continua")
        settle(300)
        val intent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(IdentityLoginActivity::class.java.name, intent.component?.className)
        assertTrue("In una scheda sua", intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun pageHandsOverToOtherAppsAndSignsIn() {
        settle(3000)
        skipIntro()
        rule.runOnUiThread { model.transport = { server } }
        val controller = open()
        val activity = controller.get()
        val web = web(activity)
        assertEquals(IdentityLogin.START_URL, shadowOf(web).lastLoadedUrl)
        shot("identity-login-page", wait = 0)

        // La lettura della carta va a CieID, e la pagina che restituisce torna qui.
        val openApp = "https://idserver.servizicie.interno.gov.it/idp/login/OpenApp?x=1"
        assertTrue(follow(web, openApp))
        val cie = shadowOf(activity).nextStartedActivityForResult
        assertEquals(IdentityLogin.CIEID_PACKAGE, cie.intent.component?.packageName)
        assertEquals(openApp, cie.intent.dataString)
        rule.runOnUiThread {
            shadowOf(activity).receiveResult(cie.intent, android.app.Activity.RESULT_OK, Intent().putExtra("URL", "https://idserver.servizicie.interno.gov.it/idp/fine"))
        }
        assertEquals("https://idserver.servizicie.interno.gov.it/idp/fine", shadowOf(web).lastLoadedUrl)

        // L'app di un gestore SPID: la pagina non può scegliere quale attività aprire.
        assertTrue(follow(web, "intent://accesso#Intent;scheme=gestore;package=it.gestore.app;component=com.bcw.classeviva/.MainActivity;end"))
        val external = shadowOf(activity).nextStartedActivity
        assertNull(external.component)
        assertEquals("it.gestore.app", external.`package`)

        // Il collegamento finale di Classeviva apre l'account; lo stesso da un altro sito no.
        val callback = "eu.spaggiari.classevivastudente://spid-callback?spidToken=$pa"
        rule.runOnUiThread { web.loadUrl("https://eid.istruzione.it/") }
        assertTrue(follow(web, callback))
        assertEquals(0, server.exchanges)
        rule.runOnUiThread { web.loadUrl(resultPage) }
        assertTrue(follow(web, callback))
        waitFor("l'account è entrato") { model.phase == Phase.signedIn && model.accounts.size == 1 }
        assertTrue("La pagina si chiude", activity.isFinishing)
        val account = model.accounts.single()
        assertEquals("S1234567X", account.credentials.ident)
        assertEquals("rinnovo-1", account.credentials.identity?.refresh)
        rule.runOnUiThread { controller.destroy() }
        waitFor("i dati") { model.lastUpdated != null }
        shot("identity-login-signed-in")
    }

    @Test
    fun passwordAccountKeepsItsPlaceAndExpiredLoginOffersANewOne() {
        settle(3000)
        skipIntro()
        rule.runOnUiThread { model.transport = { server } }
        run { model.signIn("mail@example.com", "password-di-prova") }
        waitFor("l'accesso con la password") { model.accounts.size == 1 && model.lastUpdated != null }
        val id = model.accounts.single().id

        // Lo stesso studente con SPID: stesso account (e stesso orario), senza più password.
        run { model.signInWithIdentity(pa) }
        waitFor("l'accesso con SPID") { model.client?.credentials?.identity != null && model.lastUpdated != null && !model.isRefreshing && !model.isChangingSession }
        assertEquals(id, model.accounts.single().id)
        assertEquals("", model.accounts.single().credentials.password)

        // Accesso scaduto: Classeviva non rinnova più.
        server.expired = true
        run { model.refreshAll() }
        waitFor("l'avviso") { model.identityExpired && !model.isRefreshing }
        assertTrue("${model.lastError}", model.lastError.orEmpty().startsWith("L'accesso con SPID o CIE di "))
        waitForText("Accedi di nuovo")
        shot("identity-login-expired")
        while (shadowOf(rule.activity).nextStartedActivity != null) Unit
        click("Accedi di nuovo")
        settle(300)
        assertEquals(IdentityLoginActivity::class.java.name, shadowOf(rule.activity).nextStartedActivity?.component?.className)

        // Rifatto l'accesso l'avviso sparisce; con la password si torna come prima, sempre nello stesso account.
        run { model.signInWithIdentity(pa) }
        waitFor("di nuovo dentro") { !model.identityExpired && !model.isRefreshing && !model.isChangingSession && model.lastError == null }
        settle()
        assertTrue(rule.onAllNodesWithText("Accedi di nuovo").fetchSemanticsNodes().isEmpty())
        run { model.signIn("S1234567X", "password-di-prova") }
        waitFor("la password") { model.accounts.single().credentials.identity == null }
        assertEquals(id, model.accounts.single().id)
    }

    private fun run(block: suspend () -> Unit) = rule.runOnUiThread { model.scope.launch { block() } }
}
