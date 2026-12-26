package com.bcw.classeviva.ui

import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.BCWServer
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.DiskCache
import com.bcw.classeviva.data.SyncCategory
import com.bcw.classeviva.data.obj
import com.bcw.classeviva.data.smart.SmartSource
import com.bcw.classeviva.data.smart.engine.SmartReadings
import com.bcw.classeviva.data.smart.engine.TextGenerator
import com.bcw.classeviva.data.smart.engine.fingerprint
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.parseJson
import java.net.ServerSocket
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import org.junit.After
import org.junit.Before
import org.junit.Test

/** Le risposte del modello di un telefono arrivano, con l'account BCW, a un dispositivo che un modello non ce l'ha. */
class SmartSyncTest : AppUiHarness() {
    /** Un server BCW con un account Classeviva abbinato e le impostazioni con la loro versione, come BCW-api. */
    private class FakeBCW {
        private val socket = ServerSocket(0)
        val url = "http://localhost:${socket.localPort}"
        @Volatile var data = JsonObject(emptyMap())
        @Volatile var version = 0

        init {
            thread(isDaemon = true) { while (!socket.isClosed) runCatching { socket.accept() }.getOrNull()?.let { c -> thread(isDaemon = true) { runCatching { c.use(::answer) } } } }
        }

        val readings: JsonObject get() = data[SmartReadings.KEY] as? JsonObject ?: JsonObject(emptyMap())
        fun close() = socket.close()

        private fun answer(client: java.net.Socket) {
            val input = client.getInputStream()
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
            val length = Regex("content-length: (\\d+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.toInt() ?: 0
            val body = String(input.readNBytes(length))
            val (method, path) = head.lineSequence().first().split(' ')
            val (status, answer) = reply(method, path, body)
            val bytes = answer.toString().toByteArray()
            client.getOutputStream().apply {
                write("HTTP/1.1 $status -\r\nX-BCW-API: 1\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                write(bytes)
                flush()
            }
        }

        @Synchronized
        private fun reply(method: String, path: String, body: String): Pair<Int, JsonElement> = when {
            path == "/auth/login" -> 200 to parseJson("""{"token": "t", "user": {"id": "u", "username": "prova"}}""")!!
            path == "/accounts" -> 200 to parseJson("""{"accounts": [{"id": "a1", "name": "Studente Prova", "credentials": {"username": "prova", "password": "prova", "ident": "S1X"}}]}""")!!
            path == "/sync/settings" && method == "GET" -> 200 to obj("version" to version, "data" to data)
            path == "/sync/settings" -> {
                val sent = parseJson(body) as JsonObject
                if ((sent["baseVersion"] as JsonPrimitive).int != version) 409 to obj("error" to "conflict", "message" to "Conflitto", "version" to version, "data" to data)
                else { data = sent["data"] as JsonObject; version += 1; 200 to obj("version" to version) }
            }
            else -> 200 to obj("version" to 0)
        }

        /** Un altro dispositivo salva la sua risposta. */
        @Synchronized
        fun answered(kind: String, id: String, value: String) {
            val list = JsonObject((readings[kind] as? JsonObject).orEmpty() + (id to JsonPrimitive(value)))
            data = JsonObject(data + (SmartReadings.KEY to JsonObject(readings + (kind to list))))
            version += 1
        }
    }

    private class Reader(private val letter: String) : TextGenerator {
        override val id = "lettore-$letter"
        override val isRemote = false
        override suspend fun generate(prompt: String, maxTokens: Int) =
            if (prompt.startsWith("Leggi gli avvisi")) Regex("^(\\d+)\\. ", RegexOption.MULTILINE).findAll(prompt).joinToString("\n") { "${it.groupValues[1]} $letter" } else "0"
    }

    private val server = FakeBCW()
    private val day: LocalDate = LocalDate.now().plusDays(3)
    private val notes = "Storia orale: capitolo 4"
    private val other = "Storia orale: la Rivoluzione francese"

    @Before
    fun online() {
        // Classeviva resta fuori: l'account abbinato mostra ciò che ha nella cache.
        DebugOverrides.network = DebugOverrides.Network.offline
        BCWServer.set(server.url)
    }

    @After
    fun close() {
        DebugOverrides.network = DebugOverrides.Network.normal
        BCWServer.set("")
        server.close()
    }

    private fun agenda(vararg events: Pair<Int, String>) = runBlocking {
        val year = Dates.schoolYear()
        val list = events.joinToString { (id, notes) ->
            """{"evtId": $id, "evtCode": "AGNT", "evtDatetimeBegin": "${day}T09:00:00+01:00", "evtDatetimeEnd": "${day}T10:00:00+01:00", "isFullDay": false, "notes": "$notes", "authorName": "ROSSI ANNA", "subjectId": 5, "subjectDesc": "STORIA"}"""
        }
        val cache = DiskCache("live-a1")
        cache.store("""{"agenda": [$list]}""", "agenda/all/${Dates.apiString(year.start)}/${Dates.apiString(year.end)}")
        cache.store("""{"subjects": [{"id": 5, "description": "STORIA", "order": 1, "teachers": [{"teacherId": "R", "teacherName": "ROSSI ANNA"}]}]}""", "subjects")
    }

    /** Entra con l'account BCW, come su un dispositivo appena preso. */
    private fun enter(generator: TextGenerator?) {
        rule.runOnUiThread { model.smart.testGenerator = generator; model.scope.launch { model.cloudSignIn("prova", "prova") } }
        waitFor("agenda") { model.isCloud && model.registerAgenda.isNotEmpty() }
    }

    private fun leave() {
        rule.runOnUiThread { model.scope.launch { model.cloudSignOut() } }
        waitFor("uscita") { !model.isCloud && model.registerAgenda.isEmpty() }
        assertEquals(JsonObject(emptyMap()), model.preferences[SmartReadings.KEY], "Uscendo le risposte non restano qui")
        DiskCache("live-a1").clear()
    }

    /** Le novità dell'agenda già viste, come le tiene `News`. */
    private var seen: String?
        get() = rule.activity.getSharedPreferences("bcw.state", 0).getString("bcw.seenNews.a1.agenda", null)
        set(value) = rule.activity.getSharedPreferences("bcw.state", 0).edit().putString("bcw.seenNews.a1.agenda", value).apply()

    private fun event(id: Long): AgendaEvent = model.agenda.first { it.id == id }
    private fun onServer(id: Long) = ((server.readings["events"] as? JsonObject)?.get(id.toString()) as? JsonPrimitive)?.content

    @Test
    fun answersTravel() {
        settle(2000)
        skipIntro()
        // Il telefono con il modello.
        agenda(1 to notes)
        enter(Reader("V"))
        waitFor("risposta del modello") { event(1).kind == AgendaKind.test }
        assertEquals(SmartSource.model, event(1).smart?.source)
        waitFor("risposta sul server") { onServer(1) != null }
        assertEquals("${fingerprint(notes)}|$day|V", onServer(1))
        assertEquals(false, notes in server.data.toString(), "I testi del registro non partono")
        leave()

        // Un dispositivo senza modello: la risposta arriva dal server.
        agenda(1 to notes, 2 to other)
        seen = """["7"]"""
        enter(null)
        waitFor("risposta arrivata") { event(1).kind == AgendaKind.test }
        assertEquals("""["7","1"]""", seen, "Un avviso capito adesso c'era già: niente notifica")
        assertEquals(SmartSource.model, event(1).smart?.source)
        assertNotEquals(AgendaKind.test, event(2).kind, "Per l'altro avviso il modello non ha ancora risposto")

        // Intanto un altro dispositivo risponde: arriva aggiornando.
        server.answered("events", "2", "${fingerprint(other)}|$day|V")
        rule.runOnUiThread { model.scope.launch { model.refreshCloud(force = true) } }
        waitFor("seconda risposta") { event(2).kind == AgendaKind.test }
        assertEquals("""["7","1"]""", seen, "Da qui in poi è una novità")

        // Voce spenta in "Da sincronizzare": valgono solo le regole; riaccesa, tornano.
        click("Tu")
        clickDescription("Impostazioni")
        scrollTo("Funzioni intelligenti")
        click("Funzioni intelligenti")
        click("Aggiungi un modello")
        waitFor("spiegazione") { shows("altri dispositivi del tuo account BCW", substring = true) }
        shot("smart-sync-1-engine")
        clickDescription("Indietro")
        clickDescription("Indietro")
        scrollTo("Account")
        click("Account")
        // La pagina Account è un blocco solo: si scorre con il dito.
        repeat(8) {
            if (text("Risposte del modello").fetchSemanticsNode().boundsInRoot.let { it.height > 0f && it.bottom < 700 * rule.density.density }) return@repeat
            rule.onRoot().performTouchInput { swipeUp(height * 0.7f, height * 0.4f) }
            settle(600)
        }
        shot("smart-sync-2-choices")
        click("Risposte del modello")
        waitFor("solo regole") { event(1).smart?.source != SmartSource.model }
        assertNull(model.smartGuesses[1L])
        assertEquals(false, model.preferences.syncs(SyncCategory.smart))
        click("Risposte del modello")
        waitFor("di nuovo la risposta") { event(1).kind == AgendaKind.test }
        leave()

        // Il docente ha cambiato il testo: la risposta di prima non vale più.
        agenda(1 to "Storia orale: capitolo 5", 2 to other)
        enter(null)
        waitFor("risposta ancora valida") { event(2).kind == AgendaKind.test }
        assertNotEquals(AgendaKind.test, event(1).kind)

        // Qui arriva un modello, mentre un altro dispositivo salva: si tengono le risposte di tutti e due.
        server.answered("similar", "2", "${fingerprint(other)}|$day|")
        rule.runOnUiThread { model.smart.testGenerator = Reader("E"); model.smart.refresh() }
        waitFor("risposte unite") { onServer(1) == "${fingerprint("Storia orale: capitolo 5")}|$day|E" }
        assertEquals(setOf("2"), (server.readings["similar"] as JsonObject).keys)
        assertEquals(AgendaKind.event, event(2).kind, "Sul telefono con il modello vale la sua")
        leave()
        rule.runOnUiThread { model.smart.testGenerator = null }
    }
}
