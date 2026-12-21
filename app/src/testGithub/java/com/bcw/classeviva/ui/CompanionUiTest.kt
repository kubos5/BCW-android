package com.bcw.classeviva.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.companion.CompanionPayload
import com.bcw.classeviva.data.companion.CompanionStatus
import com.bcw.classeviva.data.companion.CompanionTransport
import org.junit.After
import org.junit.Test

/**
 * BCW Companion vista dal telefono (4.2): Impostazioni › Companion senza orologio e con un orologio finto, la
 * richiesta degli account e la sezione del menu di debug. Screenshot `companion-…`.
 */
class CompanionUiTest : AppUiHarness() {
    /** Un orologio con BCW Companion installata: tiene ciò che riceve e non risponde. */
    private class FakeWatch : CompanionTransport {
        val received = ArrayList<CompanionPayload>()
        override suspend fun status() = CompanionStatus(isAvailable = true, isPaired = true, isInstalled = true, isReachable = true)
        override suspend fun publish(name: String, bytes: ByteArray) { CompanionPayload.from(bytes)?.let(received::add) }
        override suspend fun documents(): List<ByteArray> = emptyList()
        override suspend fun send(bytes: ByteArray): Boolean { CompanionPayload.from(bytes)?.let(received::add); return true }
    }

    @After
    fun reset() = rule.runOnUiThread { DebugOverrides.reset(); DebugOverrides.menuVisible = false }

    private fun openSettings() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
    }

    /**
     * Nella pagina Companion e nel menu di debug una sezione è una voce sola della lista, più alta dello schermo:
     * si trascina finché la riga non è nella metà alta (`performScrollTo` con il tempo fermo non finisce).
     */
    private fun bringUp(text: String) {
        waitForText(text)
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        repeat(12) {
            val top = rule.onAllNodesWithText(text).fetchSemanticsNodes().first().positionInRoot.y
            if (top < root.height * 0.55f) return
            rule.onRoot().performTouchInput { swipe(Offset(center.x, height * 0.7f), Offset(center.x, height * 0.45f), 500) }
            settle(600)
        }
        error("«$text» non sale")
    }

    private fun exists(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun companionSettings() {
        openSettings()
        scrollTo("Companion")
        shot("companion-voce")
        click("Companion")
        waitForText("Account")
        shot("companion-senza")
        check(exists("Non disponibile") || exists("Nessun orologio")) { "Senza orologio lo stato non lo dice" }

        val watch = FakeWatch()
        rule.runOnUiThread { model.companion.replaceTransport(watch) }
        settle()
        waitForText("Collegata")
        shot("companion-collegata")
        click("Impostazioni uguali al telefono")
        settle()
        check(!model.preferences.companionSharesSettings)
        bringUp("Mostra le verifiche")
        shot("companion-separate")
        bringUp("Nuovi voti")
        shot("companion-notifiche")
        click("Nuovi voti")
        waitFor("la modifica arriva all'orologio") { watch.received.any { "grades" in it.watch?.values?.get("newsNotifications").toString() } }

        // "Accedi con il telefono" sull'orologio: nella demo non ci sono account da mandare.
        rule.runOnUiThread { model.companion.receive(CompanionPayload(request = CompanionPayload.REQUEST_ACCOUNTS).toBytes()) }
        waitForText("Accedere sull'orologio?")
        shot("companion-richiesta")
        click("Chiudi")
        waitFor("il rifiuto arriva all'orologio") { watch.received.any { it.declined } }
        check(!exists("Accedere sull'orologio?")) { "Il dialogo resta aperto" }
    }

    @Test
    fun companionDebug() {
        rule.runOnUiThread { DebugOverrides.menuVisible = true }
        openSettings()
        rule.runOnUiThread { model.companion.replaceTransport(FakeWatch()) }
        settle()
        scrollTo("Debug")
        click("Debug")
        waitForText("Schermata di BCW+")
        scrollTo("Prova il collegamento")
        shot("companion-debug")
        bringUp("Togli tutte le prove dell'orologio")
        shot("companion-debug-2")
    }
}
