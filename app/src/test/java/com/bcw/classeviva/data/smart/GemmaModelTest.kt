package com.bcw.classeviva.data.smart

import android.app.Notification
import android.app.NotificationManager
import androidx.work.Configuration
import androidx.work.WorkManager
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.GemmaModel.State
import com.bcw.classeviva.data.smart.engine.ModelDownload
import com.bcw.classeviva.data.smart.engine.ModelDownload.Outcome
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.platform.ModelNotification
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Il download di Gemma visto da BCW: lo stato segue sempre ciò che vuole l'utente e ciò che fa Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class GemmaModelTest {
    private val context = RuntimeEnvironment.getApplication()
    private val files = ModelFile(context)
    private val download by lazy { ModelDownload.of(context) }
    private val scope = CoroutineScope(Dispatchers.IO)
    private var server: Server? = null

    @Before
    fun setUp() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
    }

    @After
    fun tearDown() {
        scope.cancel()
        server?.close()
    }

    /**
     * Chi apre BCW con il modello già pronto, lo elimina e lo scarica di nuovo: il download partiva, ma BCW non lo seguiva e la
     * barra non compariva fino al riavvio (segnalato dall'utente).
     */
    @Test
    fun downloadAgain() {
        files.model.parentFile!!.mkdirs()
        RandomAccessFile(files.model, "rw").use { it.setLength(ModelFile.BYTES) }
        val gemma = GemmaModel(context) {}
        assertEquals(State.Ready, gemma.state)
        gemma.delete()
        assertEquals(State.Missing, gemma.state)
        assertFalse("Lo spazio torna libero subito", files.model.exists())

        repeat(2) {
            gemma.startDownload(wifiOnly = true)
            assertTrue("Si vede subito, senza aspettare Android", gemma.state is State.Waiting)
            gemma.stopDownload()
            assertEquals(State.Missing, gemma.state)
        }
    }

    /** Sospeso: ciò che è arrivato resta e si riprende da lì. Fermato: non resta niente. */
    @Test
    fun pauseAndStop() {
        serve(first = 3_000_000)
        val gemma = GemmaModel(context) {}
        gemma.startDownload(wifiOnly = true)
        var run = run()
        waitFor { gemma.state.let { it is State.Downloading && it.progress > 0f } }
        gemma.pauseDownload()
        assertEquals(Outcome.paused, result(run))
        val kept = files.part.length()
        assertTrue("Resta ciò che è arrivato", kept > 0)
        assertEquals(State.Paused(kept.toFloat() / ModelFile.BYTES), gemma.state)
        assertFalse(download.isWanted)
        // Anche riaprendo BCW resta sospeso.
        download.resumeIfLost()
        assertTrue(gemma.state is State.Paused)

        gemma.startDownload(wifiOnly = true)
        assertEquals(State.Waiting(kept.toFloat() / ModelFile.BYTES, needsWifi = true), gemma.state)
        run = run()
        waitFor { files.part.length() > kept }
        assertEquals("Riprende da dove era arrivato", listOf(null, "bytes=$kept-"), server!!.ranges.toList())
        gemma.stopDownload()
        assertEquals("Si vede subito", State.Missing, gemma.state)
        assertEquals(Outcome.stopped, result(run))
        assertFalse("Fermato non resta niente", files.part.exists())
        assertEquals(State.Missing, gemma.state)

        // Fermato mentre era sospeso.
        files.part.writeBytes(ByteArray(5_000))
        gemma.stopDownload()
        assertFalse(files.part.exists())
    }

    /** Se è Android a interromperlo il download resta voluto, e la prossima corsa riprende da dove era. */
    @Test
    fun interrupted() {
        serve(first = 3_000_000)
        download.start(wifiOnly = false)
        val run = run()
        waitFor { download.state.let { it is State.Downloading && it.progress > 0f } }
        run.cancel()
        waitFor { run.isCompleted && download.state is State.Waiting }
        assertTrue(download.isWanted)
        val kept = files.part.length()
        assertTrue(kept > 0)
        val again = run()
        waitFor { files.part.length() > kept }
        assertEquals("bytes=$kept-", server!!.ranges.last())
        download.stop()
        assertEquals(Outcome.stopped, result(again))
    }

    /** Un errore che non passa riprovando si dice, e si può riprovare. */
    @Test
    fun failed() {
        serve(first = 0, status = "404 Not Found")
        download.start(wifiOnly = false)
        assertEquals(Outcome.failed, result(run()))
        assertEquals(State.Failed("Il modello non si scarica (errore 404). Riprova più tardi."), download.state)
        assertFalse(download.isWanted)
        download.start()
        assertTrue(download.state is State.Waiting)
        download.stop()
    }

    /** Un pezzo lasciato da una versione di BCW che non sospendeva si vede e si può riprendere o togliere. */
    @Test
    fun leftover() {
        files.part.parentFile!!.mkdirs()
        files.part.writeBytes(ByteArray(960_000))
        val gemma = GemmaModel(context) {}
        assertTrue(gemma.state is State.Paused)
        gemma.stopDownload()
        assertEquals(State.Missing, gemma.state)
    }

    /** Da Android 14 è un trasferimento avviato dall'utente, che va avanti con BCW chiusa: sospeso o fermato non resta in programma. */
    @Test
    fun transfer() {
        val jobs = download.jobs
        download.start(wifiOnly = true)
        val job = jobs.allPendingJobs.single()
        assertTrue(job.isUserInitiated && job.isPersisted)
        download.pause()
        assertEquals(0, jobs.allPendingJobs.size)
        download.start()
        assertEquals(1, jobs.allPendingJobs.size)
        download.stop()
        assertEquals(0, jobs.allPendingJobs.size)
    }

    @Test
    fun notifications() {
        fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }

        val live = ModelNotification.live(context, State.Downloading(0.42f))
        assertEquals("Scarico Gemma 4", live.title())
        assertEquals("403 MB di 960 MB", live.text())
        assertEquals(listOf("Sospendi", "Ferma"), live.buttons())
        assertTrue(live.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Alla fine non c'è più niente da fermare", emptyList<String>(), ModelNotification.live(context, State.Checking).buttons())

        files.part.parentFile!!.mkdirs()
        download.start(wifiOnly = false)
        files.part.writeBytes(ByteArray(96_031_539))
        download.pause()
        assertNull("Sospeso da BCW: si vede già lì", ModelNotification.ending(context, Outcome.paused))
        download.start()
        val waiting = ModelNotification.ending(context, Outcome.interrupted)!!
        assertEquals("Il download di Gemma 4 è in attesa", waiting.title())
        assertEquals("96 MB di 960 MB: riparte da solo appena può.", waiting.text())
        assertEquals(listOf("Sospendi", "Ferma"), waiting.buttons())
        assertEquals("Con qualsiasi rete non c'entra il Wi-Fi", waiting.title(), ModelNotification.ending(context, Outcome.interrupted, networkLost = true)!!.title())
        download.start(wifiOnly = true)
        assertEquals("Gemma 4 aspetta il Wi-Fi", ModelNotification.ending(context, Outcome.interrupted, networkLost = true)!!.title())
        // Android ha fermato il lavoro: resta quella che lo dice, e un aggiornamento in ritardo non rimette quella in diretta.
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java))
        ModelNotification.leave(context, waiting)
        ModelNotification.update(context, State.Downloading(0.1f)) { false }
        assertEquals(listOf("Il download di Gemma 4 è in attesa"), shown.allNotifications.map { it.title() })
        ModelNotification.clear(context)
        assertEquals(0, shown.allNotifications.size)
        download.pause(fromNotification = true)
        val paused = ModelNotification.ending(context, Outcome.paused)!!
        assertEquals("Download di Gemma 4 sospeso", paused.title())
        assertEquals(listOf("Riprendi", "Ferma"), paused.buttons())
        assertNotNull(paused.contentIntent)
        download.stop()
        assertNull(ModelNotification.ending(context, Outcome.stopped))
        assertEquals("Gemma 4 è pronto", ModelNotification.ending(context, Outcome.done)!!.title())
    }

    // MARK: Appoggi

    private fun run(): Deferred<Outcome> = scope.async { download.run(null) {} }

    private fun result(run: Deferred<Outcome>): Outcome { waitFor { run.isCompleted }; return run.getCompleted() }

    private fun serve(first: Int, status: String? = null) {
        val server = Server(first, status).also { this.server = it }
        File(context.filesDir, "model-endpoint.txt").writeText("http://127.0.0.1:${server.port}/modello")
    }

    /** Dà `first` byte per volta e poi lascia la connessione aperta, come una rete lentissima. */
    private class Server(private val first: Int, private val status: String?) {
        private val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val port get() = socket.localPort
        val ranges = CopyOnWriteArrayList<String?>()

        init { thread(isDaemon = true) { while (!socket.isClosed) runCatching { val client = socket.accept(); thread(isDaemon = true) { runCatching { client.use(::answer) } } } } }

        private fun answer(client: java.net.Socket) {
            val lines = client.getInputStream().bufferedReader().let { reader -> generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList() }
            val range = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter(":")?.trim().also { ranges += it }
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toLong() ?: 0
            val code = status ?: if (range == null) "200 OK" else "206 Partial Content"
            val length = if (status == null) ModelFile.BYTES - from else 0
            client.getOutputStream().run { write("HTTP/1.1 $code\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray()); write(ByteArray(first)); flush() }
            if (status == null) client.getInputStream().read()
        }

        fun close() = socket.close()
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Lo stato non segue il download" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }
}
