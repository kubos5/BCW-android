package com.bcw.classeviva.data.smart.engine

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * EmbeddingGemma 2 (270M, solo testo; Apache 2.0): il modello da scaricare per i telefoni senza Gemini Nano. Non
 * scrive niente, capisce quando due testi parlano della stessa cosa. Lavora tutto sul telefono; si scarica una
 * volta da Hugging Face, senza mandare nessun dato.
 */
class EmbeddingModel(context: Context, private val onReady: () -> Unit) : TextEmbedder {
    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    override val id = "embeddinggemma2-270m-1"

    private val folder = File(context.noBackupFilesDir, "models")
    private val file = File(folder, "$id.litertlm")
    private val part = File(folder, "$id.part")

    var state by mutableStateOf(if (file.length() == BYTES) State.Ready else State.Missing)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var download: Job? = null

    /** Quanto è già scaricato di un download interrotto. */
    val partialBytes: Long get() = part.length()

    // MARK: Scaricare

    fun startDownload() {
        if (state is State.Downloading || state == State.Ready) return
        state = State.Downloading(part.length().toFloat() / BYTES)
        download = scope.launch {
            state = try {
                withContext(Dispatchers.IO) { fetch { p -> scope.launch { if (state is State.Downloading) state = State.Downloading(p) } } }
                State.Ready
            } catch (e: CancellationException) {
                State.Missing
            } catch (e: EngineException) {
                State.Failed(e.message!!)
            } catch (e: IOException) {
                State.Failed("Il download si è interrotto. Riprovando riparte da dove era arrivato.")
            }
            if (state == State.Ready) onReady()
        }
    }

    /** Si ferma, ma ciò che è già scaricato resta per la prossima volta. */
    fun cancelDownload() { download?.cancel() }

    private suspend fun fetch(onProgress: (Float) -> Unit) {
        folder.mkdirs()
        if (folder.usableSpace < BYTES - part.length() + 100_000_000) throw EngineException("Non c'è abbastanza spazio: servono circa 270 MB liberi.")
        val job = kotlin.coroutines.coroutineContext
        if (part.length() < BYTES) {
            val done = part.length()
            val request = Request.Builder().url(URL).apply { if (done > 0) header("Range", "bytes=$done-") }.build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw EngineException("Il modello non si scarica (errore ${response.code}). Riprova più tardi.")
                val resumed = response.code == 206
                var written = if (resumed) done else 0L
                var shown = 0L
                java.io.FileOutputStream(part, resumed).use { out ->
                    val buffer = ByteArray(1 shl 16)
                    val input = response.body!!.byteStream()
                    while (true) {
                        job.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        if (written - shown > BYTES / 200) { shown = written; onProgress(written.toFloat() / BYTES) }
                    }
                }
            }
        }
        // Un file rovinato o cambiato non si usa: l'impronta è quella del modello provato con BCW.
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) { job.ensureActive(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        if (part.length() != BYTES || digest.digest().joinToString("") { "%02x".format(it) } != SHA256) {
            part.delete()
            throw EngineException("Il file scaricato è rovinato. Riprova.")
        }
        if (!part.renameTo(file)) throw EngineException("Non riesco a salvare il modello.")
    }

    fun delete() {
        download?.cancel()
        scope.launch {
            withContext(worker) { unload(); file.delete(); part.delete(); File(folder, "cache").deleteRecursively() }
            state = State.Missing
        }
    }

    // MARK: Usare

    /** Un solo thread: il modello non si usa da due parti insieme, e non rallenta l'interfaccia. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "bcw-model").apply { priority = Thread.MIN_PRIORITY + 1 } }.asCoroutineDispatcher()
    private var bridge: EmbeddingBridge? = null
    private var idle: Job? = null

    override suspend fun embed(texts: List<String>): List<FloatArray> = withContext(worker) {
        if (state != State.Ready) throw EngineException("Il modello non è ancora scaricato.")
        idle?.cancel()
        try {
            val b = bridge ?: EmbeddingBridge(file.path, File(folder, "cache").apply { mkdirs() }.path).also { bridge = it }
            texts.map { ensureActive(); Vectors.shortened(b.embed(it.take(1200))) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Anche gli errori della libreria nativa (memoria, processore non adatto): BCW va avanti con le regole.
            unload()
            throw EngineException("Il modello non parte su questo telefono.", e)
        } finally {
            // Occupa circa 330 MB di memoria: dopo un minuto senza ricerche si libera.
            idle = scope.launch { delay(60_000); withContext(worker) { unload() } }
        }
    }

    private fun unload() {
        runCatching { bridge?.close() }
        bridge = null
    }

    companion object {
        const val BYTES = 164_626_432L
        private const val SHA256 = "2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb"
        /** Una versione precisa del file, non "l'ultima": quella nuova andrebbe provata prima. */
        private const val URL = "https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/resolve/9be6e8b90982095dc05c2bd162e4b954ee4dbac7/embeddinggemma-2-text-270m.litertlm"

        private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build() }

        /** La libreria c'è solo per i processori a 64 bit; con poca memoria Android chiuderebbe BCW. */
        fun isSupported(context: Context): Boolean {
            if ("arm64-v8a" !in Build.SUPPORTED_ABIS) return false
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            return memory.totalMem >= 2_800_000_000L
        }

        fun isMetered(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
    }
}
