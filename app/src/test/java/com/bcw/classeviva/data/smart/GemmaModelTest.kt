package com.bcw.classeviva.data.smart

import androidx.work.Configuration
import androidx.work.WorkManager
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.GemmaModel.State
import com.bcw.classeviva.data.smart.engine.ModelFile
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Il download di Gemma visto da BCW: lo stato segue sempre ciò che fa Android. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GemmaModelTest {
    private val context = RuntimeEnvironment.getApplication()
    private val files = ModelFile(context)

    /**
     * Chi apre BCW con il modello già pronto, lo elimina e lo scarica di nuovo: il download partiva, ma BCW non lo seguiva e la
     * barra non compariva fino al riavvio (segnalato dall'utente).
     */
    @Test
    fun downloadAgain() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
        files.model.parentFile!!.mkdirs()
        RandomAccessFile(files.model, "rw").use { it.setLength(ModelFile.BYTES) }
        val gemma = GemmaModel(context) {}
        assertEquals(State.Ready, gemma.state)
        gemma.delete()
        assertEquals(State.Missing, gemma.state)
        assertFalse("Lo spazio torna libero subito", files.model.exists())

        gemma.startDownload(wifiOnly = true)
        assertTrue("Si vede subito, senza aspettare Android", gemma.state is State.Waiting)
        // Da qui lo stato lo dice Android: fermandolo torna da scaricare.
        gemma.cancelDownload()
        waitFor { gemma.state == State.Missing }
        gemma.startDownload(wifiOnly = true)
        waitFor { gemma.state is State.Waiting || gemma.state is State.Downloading }
        gemma.cancelDownload()
        waitFor { gemma.state == State.Missing }
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Lo stato non segue Android" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }
}
