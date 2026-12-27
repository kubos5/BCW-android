package com.bcw.classeviva.ui

import android.content.Context
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.BCWServer
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.obj
import kotlin.test.assertEquals
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Aggiornando alla 5.0 con l'account BCW il passaggio da Mattone a viola non torna indietro con la sincronizzazione. */
class AccentUpdateTest : AppUiHarness() {
    private val server = FakeBCW()
    private val keyStore = FakeKeyStore()

    @Before
    fun online() {
        keyStore.install()
        DebugOverrides.network = DebugOverrides.Network.offline
        BCWServer.set(server.url)
    }

    @After
    fun close() {
        DebugOverrides.network = DebugOverrides.Network.normal
        BCWServer.set("")
        server.close()
        keyStore.remove()
    }

    @Test
    fun brickTurnsVioletOnTheServerToo() {
        settle(2000)
        skipIntro()
        // La 4.1: Mattone qui e sul server.
        server.data = obj("accentColor" to "#a23e2f", "colorStyle" to "vibrant")
        server.version = 1
        rule.runOnUiThread { model.scope.launch { model.cloudSignIn("prova", "prova") } }
        waitFor("le impostazioni del server") { model.isCloud && model.preferences.string("colorStyle") == "vibrant" && !model.isChangingSession }
        assertEquals("#a23e2f", model.preferences.string("accentColor"))
        settle(500)

        // L'app riparte aggiornata: il segno del passaggio non c'è ancora.
        val context = rule.activity.applicationContext
        context.getSharedPreferences("bcw.prefs", Context.MODE_PRIVATE).edit().remove("bcw.preferences.defaultsUpdates").commit()
        lateinit var updated: AppModel
        rule.runOnUiThread {
            updated = AppModel(context)
            updated.bootstrap(refresh = false)
        }
        assertEquals(DEFAULT_ACCENT, updated.preferences.string("accentColor"))
        waitFor("il viola sul server") { server.data["accentColor"] == JsonPrimitive(DEFAULT_ACCENT) }
        settle(500)
        assertEquals(DEFAULT_ACCENT, updated.preferences.string("accentColor"))
        assertEquals("vibrant", updated.preferences.string("colorStyle"))
    }
}
