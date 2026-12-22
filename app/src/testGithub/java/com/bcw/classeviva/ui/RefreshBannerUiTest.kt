package com.bcw.classeviva.ui

import com.bcw.classeviva.data.DemoTransport
import com.bcw.classeviva.data.HttpResult
import com.bcw.classeviva.data.RegisterSection
import com.bcw.classeviva.data.Transport
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** L'avviso in cima alla Dashboard (4.2) con alcune sezioni rifiutate da Classeviva, come "Anno Scolastico non valido: 0". */
class RefreshBannerUiTest : AppUiHarness() {
    private class FakeClasseviva : Transport {
        private val demo = DemoTransport()
        var refused = setOf<String>()

        override suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult = when {
            path == "/auth/login" -> HttpResult(200, "application/json", null,
                """{"ident":"S1234567X","firstName":"PROVA","lastName":"STUDENTE","token":"token","expire":"2099-01-01T00:00:00+01:00"}""".toByteArray())
            refused.any { path.contains(it) } -> HttpResult(400, "application/json", null, """{"statusCode":400,"error":"","message":"Anno Scolastico non valido: 0"}""".toByteArray())
            else -> demo.send(method, path, body, token)
        }
    }

    private val server = FakeClasseviva()

    private fun run(block: suspend () -> Unit) = rule.runOnUiThread { model.scope.launch { block() } }

    @Test
    fun bannerNamesTheSectionsUntilTheyComeBack() {
        settle(3000)
        skipIntro()
        rule.runOnUiThread { model.transport = { server } }
        run { model.signIn(com.bcw.classeviva.data.Credentials("mail@example.com", "password-di-prova", null)) }
        waitFor("i dati") { model.lastUpdated != null && !model.isRefreshing }
        assertNull(model.refreshMessage)
        settle()

        server.refused = setOf("absences/details", "calendar/all")
        run { model.refreshAll() }
        waitFor("le due sezioni") { model.failures.size == 2 && !model.isRefreshing }
        assertEquals(setOf(RegisterSection.absences, RegisterSection.calendar), model.failures.keys)
        waitForText("Classeviva non ha aggiornato le assenze e il calendario: «Anno Scolastico non valido: 0». Il resto è aggiornato.")
        assertEquals("I dati di prima restano", true, model.absences.isNotEmpty())
        shot("refresh-banner-sections")

        // Riaggiornata una sola sezione, l'avviso resta per l'altra; poi sparisce.
        server.refused = setOf("calendar/all")
        run { model.loadAbsences() }
        waitForText("Classeviva non ha aggiornato il calendario: «Anno Scolastico non valido: 0». Il resto è aggiornato.")
        server.refused = emptySet()
        run { model.refreshAll() }
        waitFor("niente avviso") { model.refreshMessage == null && !model.isRefreshing }
    }
}
