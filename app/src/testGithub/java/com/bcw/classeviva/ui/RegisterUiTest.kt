package com.bcw.classeviva.ui

import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.bcw.classeviva.data.FakeNuvola
import com.bcw.classeviva.data.IdentityLogin
import com.bcw.classeviva.data.NuvolaClient
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.Register
import com.bcw.classeviva.ui.nav.sectionGroups
import com.bcw.classeviva.ui.screens.login.IdentityLoginActivity
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Gli altri registri (4.2, in beta): la scelta nell'accesso, SPID con più figli e le sezioni che restano. Tutto con un server finto. */
class RegisterUiTest : AppUiHarness() {
    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun choosesTheRegisterAndSignsIn() {
        settle(3000)
        skipIntro()
        val server = FakeNuvola()
        rule.runOnUiThread { model.web = { server } }
        waitForText("Registro elettronico")
        shot("register-login")
        click("Classeviva")
        settle()
        shot("register-menu")
        for (name in listOf("didUP", "Nuvola", "Axios")) assertTrue(name, shown(name))
        click("Axios")
        settle()
        waitForText("Codice fiscale della scuola")
        shot("register-axios")
        click("Axios")
        settle()
        click("Nuvola")
        settle()
        assertTrue("Nuvola non chiede la scuola", !shown("Codice fiscale della scuola"))

        // Una password sbagliata resta qui, con il motivo.
        rule.onNodeWithText("Nome utente").performTextInput("prova")
        val password = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        password.performTextInput("sbagliata")
        click("Accedi")
        waitForText("Nome utente o password non validi.")
        shot("register-error")
        password.performTextReplacement("password-di-prova")
        click("Accedi")
        waitFor("l'accesso") { model.phase == Phase.signedIn && model.lastUpdated != null && !model.isRefreshing }
        assertEquals(Register.nuvola, model.register)
        assertEquals("Tutto si è aggiornato", null, model.refreshMessage)
        settle(1500)
        shot("register-dashboard")

        // In Tu solo ciò che Nuvola ha.
        click("Tu")
        settle(1500)
        shot("register-you")
        assertTrue(shown("Bacheca") && shown("Note e annotazioni"))
        assertTrue("Nuvola non ha gli scrutini", !shown("Scrutini e pagelle"))
        assertEquals(listOf("noticeboard", "notes", "absences", "lessons", "agenda", "subjects"), sectionGroups(Register.nuvola).flatMap { it.second }.map { it.name })
        click("Gestisci account")
        waitForText("Liceo Di Prova · Nuvola (beta)")
        assertTrue("Gli account BCW solo con Classeviva", !shown("Mostra gli account BCW abbinati"))
        shot("register-account")
    }

    @Test
    fun identityLoginAsksWhichChild() {
        settle(3000)
        skipIntro()
        val server = FakeNuvola(listOf("Anna", "Marco"))
        rule.runOnUiThread { model.web = { server } }
        val controller = Robolectric.buildActivity(IdentityLoginActivity::class.java, android.content.Intent().putExtra("register", "nuvola"))
        rule.runOnUiThread { controller.setup() }
        settle(500)
        val activity = controller.get()
        val web = IdentityLoginActivity::class.java.getDeclaredMethod("getWeb").apply { isAccessible = true }.invoke(activity) as WebView
        assertEquals(NuvolaClient.IDENTITY_LOGIN, shadowOf(web).lastLoadedUrl)
        // La pagina di Nuvola dopo l'accesso con SPID: il suo cookie basta a entrare.
        rule.runOnUiThread {
            CookieManager.getInstance().setCookie("https://nuvola.madisoft.it/", "nuvola=sito-1")
            shadowOf(web).webViewClient.onPageFinished(web, "https://nuvola.madisoft.it/area-tutore")
        }
        waitForText("Scegli il profilo")
        shot("register-children")
        click("Marco Prova")
        waitFor("l'account è entrato") { model.phase == Phase.signedIn && model.accounts.size == 1 }
        val account = model.accounts.single()
        assertEquals("2", account.credentials.ident)
        assertEquals("", account.credentials.password)
        assertTrue(account.credentials.usesIdentity)
        assertTrue("La pagina si chiude", activity.isFinishing)
        rule.runOnUiThread { controller.destroy() }
        waitFor("i dati") { model.lastUpdated != null && !model.isRefreshing }

        // Rifare l'accesso resta nello stesso account, senza chiedere di nuovo quale figlio.
        val id = account.id
        val cookies = """[["nuvola.madisoft.it","1","nuvola","sito-1"]]"""
        rule.runOnUiThread { model.scope.launch { model.signInWithIdentity(Register.nuvola, IdentityLogin.Step.Finished("https://nuvola.madisoft.it/area-tutore", cookies), "2") } }
        waitFor("di nuovo dentro") { model.identitySignIns == 2 && !model.isRefreshing && !model.isChangingSession }
        assertEquals(id, model.accounts.single().id)
    }
}
