package com.bcw.classeviva.data.smart.engine

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Gemma 4 E2B, il modello libero di Google (Apache 2.0), alleggerito per BCW: gli stessi pesi, ma solo con le parole
 * che servono in italiano, quindi 960 MB invece di 2,5 GB. Scrive come Gemini Nano, di cui è la versione aperta, e
 * lavora tutto sul telefono. I modelli già pronti così leggeri in italiano sbagliano troppo (AGENTS.md, sezione 3.7;
 * il file si rifà con `tools/gemma`).
 */
class GemmaModel(context: Context, private val onReady: () -> Unit) : TextGenerator {
    sealed interface State {
        data object Missing : State
        /** Il download aspetta la rete (il Wi-Fi, se deve usare solo quello) o che Android lo faccia ripartire. */
        data class Waiting(val progress: Float, val needsWifi: Boolean) : State
        data class Downloading(val progress: Float) : State
        /** Scaricato tutto, si controlla che sia intero. */
        data object Checking : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    override val id = ModelFile.ID
    override val isRemote = false

    private val context = context.applicationContext
    private val files = ModelFile(this.context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val work by lazy { WorkManager.getInstance(this.context) }

    private var current by mutableStateOf(if (files.isReady) State.Ready else State.Missing)
    /** Stato finto per le prove. */
    internal var testState: State? by mutableStateOf(null)
    val state: State get() = testState ?: current

    val isSupported: Boolean by lazy { isSupported(this.context) }
    /** Quanto è già scaricato di un download interrotto. */
    val partialBytes: Long get() = files.part.length()

    private var watching: Job? = null

    init {
        // Un download può essere andato avanti, o finito, con BCW chiusa.
        if (current != State.Ready) watch()
        scope.launch(Dispatchers.IO) { files.deleteOthers() }
        this.context.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) unloadSoon() }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() = unloadSoon()
        })
    }

    // MARK: Scaricare

    /** Segue il download. Con il modello già pronto non serve finché non lo si elimina e lo si scarica di nuovo. */
    private fun watch() {
        if (watching == null) watching = scope.launch { work.getWorkInfosForUniqueWorkFlow(WORK).collect { infos -> infos.lastOrNull()?.let(::follow) } }
    }

    /** Lo scarica Android anche con BCW chiusa. Se deve aspettare il Wi-Fi non passa mai alla rete mobile. */
    fun startDownload(wifiOnly: Boolean) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        files.clearStarts()
        current = State.Waiting(fraction, needsWifi = wifiOnly)
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        watch()
    }

    /** Si ferma, ma ciò che è già scaricato resta per la prossima volta. */
    fun cancelDownload() { work.cancelUniqueWork(WORK) }

    /** La parte già sul telefono. */
    private val fraction: Float get() = partialBytes.toFloat() / ModelFile.BYTES

    private fun follow(info: WorkInfo) {
        val before = current
        val done = fraction
        current = when {
            files.isReady -> State.Ready
            info.state == WorkInfo.State.RUNNING -> {
                val written = info.progress.getLong(ModelDownloadWorker.WRITTEN, -1)
                if (written >= ModelFile.BYTES) State.Checking else State.Downloading(if (written < 0) done else written.toFloat() / ModelFile.BYTES)
            }
            info.state == WorkInfo.State.FAILED -> State.Failed(info.outputData.getString(ModelDownloadWorker.ERROR) ?: "Il modello non si scarica. Riprova.")
            info.state.isFinished -> State.Missing
            else -> State.Waiting(done, needsWifi = info.constraints.requiredNetworkType == NetworkType.UNMETERED)
        }
        if (current == State.Ready && before != State.Ready) onReady()
    }

    fun delete() {
        cancelDownload()
        // Subito: tolto dopo, insieme al resto, si porterebbe via anche un download ricominciato nel frattempo.
        files.deleteModel()
        current = State.Missing
        worker.execute { unload(); files.deleteCache() }
    }

    // MARK: Usare

    /** Un solo thread: il modello risponde a una domanda per volta, e non rallenta l'interfaccia. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "bcw-gemma").apply { priority = Thread.MIN_PRIORITY + 1 } }
    private var bridge: GemmaBridge? = null
    /** Contesto e processori con cui è partito: cambiandoli nel menu di debug si riparte. */
    private var loaded: Pair<Int, Int>? = null
    /** Il modello è in memoria. */
    var isLoaded by mutableStateOf(false)
        private set
    private var idle: Job? = null
    /** La domanda a cui sta rispondendo: annullandone una in coda non si ferma quella di un altro. */
    private var answering: Any? = null

    override suspend fun generate(prompt: String, maxTokens: Int): String {
        if (state != State.Ready) throw EngineException("Gemma non è ancora scaricato.")
        idle?.cancel()
        try {
            return suspendCancellableCoroutine { answer ->
                worker.execute {
                    if (!answer.isActive) return@execute
                    val result = runCatching {
                        val tuning = SmartDebug.tuning
                        val settings = tuning[SmartValue.contextSize] to tuning[SmartValue.threads]
                        if (loaded != settings) unload()
                        val gemma = bridge ?: load(settings)
                        synchronized(this) { answering = answer }
                        gemma.generate(prompt, maxTokens, tuning[SmartValue.topK], tuning[SmartValue.topP] / 10.0, tuning[SmartValue.temperature] / 10.0).also { files.clearStarts() }
                    }
                    synchronized(this) { answering = null }
                    // Anche gli errori della libreria nativa: BCW va avanti con le regole. Una risposta annullata non è un errore.
                    if (result.isFailure && answer.isActive) unload()
                    answer.resumeWith(result.recoverCatching { throw it as? EngineException ?: EngineException("Gemma non parte su questo telefono.", it) })
                }
                answer.invokeOnCancellation { synchronized(this) { if (answering === answer) bridge?.cancel() } }
            }
        } finally {
            // Occupa circa un gigabyte di memoria: dopo un po' senza domande si libera.
            idle = scope.launch { delay(SmartDebug.tuning[SmartValue.idle] * 1000L); unloadSoon() }
        }
    }

    private fun load(settings: Pair<Int, Int>): GemmaBridge {
        val memory = memory(context)
        if (memory.lowMemory || memory.availMem < FREE_MEMORY) throw EngineException("Il telefono ha poca memoria libera: Gemma riproverà più tardi.")
        // Se la libreria nativa si blocca, o Android chiude BCW per la memoria, succederebbe di nuovo a ogni apertura.
        if (files.starts >= 2) throw EngineException("Gemma ha fatto chiudere BCW due volte mentre partiva, e ora è fermo. Per riprovare sceglilo di nuovo.")
        files.addStart()
        return GemmaBridge(files.model.path, files.cache.apply { mkdirs() }.path, contextTokens = settings.first, threads = settings.second).also { bridge = it; loaded = settings; isLoaded = true }
    }

    /** L'utente lo sceglie di nuovo: si riprova anche se l'ultima volta è andata male. */
    fun forgetFailures() = files.clearStarts()

    fun unloadSoon() = worker.execute(::unload)

    private fun unload() {
        runCatching { bridge?.close() }
        bridge = null
        loaded = null
        isLoaded = false
    }

    companion object {
        private const val WORK = "bcw.gemma"
        /** Memoria libera che serve per partire: i pesi del modello, che si leggono dal file, Android li può togliere. */
        private const val FREE_MEMORY = 800_000_000L

        private fun memory(context: Context) = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }

        /** La libreria c'è solo per i processori a 64 bit. I telefoni da 4 GB ne dichiarano un po' meno. */
        fun isSupported(context: Context): Boolean = "arm64-v8a" in Build.SUPPORTED_ABIS && memory(context).totalMem >= 3_500_000_000L
    }
}

/** I file di Gemma sul telefono. */
internal class ModelFile(private val folder: File) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "models"))

    val model = File(folder, "$ID.litertlm")
    val part = File(folder, "$ID.part")
    /** I pesi preparati per il processore: li scrive la libreria la prima volta. */
    val cache = File(folder, "$ID.cache")
    /** Un byte per ogni avvio non andato a buon fine. */
    private val attempts = File(folder, "$ID.starts")

    val isReady: Boolean get() = model.length() == BYTES
    val starts: Long get() = attempts.length()
    fun addStart() = attempts.appendBytes(byteArrayOf(1))
    fun clearStarts() { attempts.delete() }

    fun deleteModel() { model.delete(); part.delete(); clearStarts() }
    fun deleteCache() { cache.deleteRecursively() }

    /** I modelli delle versioni di prima (EmbeddingGemma e Gemma 4 intero nelle prove della 4.2). */
    fun deleteOthers() { folder.listFiles()?.filterNot { it.name.startsWith("$ID.") }?.forEach { it.deleteRecursively() } }

    /** Riparte da dove era arrivato. Un errore di rete è una `IOException`, da riprovare; gli altri sono per l'utente. */
    suspend fun download(client: OkHttpClient, url: String = URL, bytes: Long = BYTES, sha256: String = SHA256, spare: Long = CACHE_BYTES + 200_000_000, onProgress: suspend (Long) -> Unit) {
        folder.mkdirs()
        if (folder.usableSpace < bytes - part.length() + spare) throw EngineException("Non c'è abbastanza spazio: servono circa 1,9 GB liberi.")
        if (part.length() < bytes) {
            val done = part.length()
            val request = Request.Builder().url(url).apply { if (done > 0) header("Range", "bytes=$done-") }.build()
            client.newCall(request).execute().use { response ->
                if (response.code >= 500) throw IOException("HTTP ${response.code}")
                if (!response.isSuccessful) throw EngineException("Il modello non si scarica (errore ${response.code}). Riprova più tardi.")
                val resumed = response.code == 206
                var written = if (resumed) done else 0L
                var shown = 0L
                FileOutputStream(part, resumed).use { out ->
                    val buffer = ByteArray(1 shl 16)
                    val input = response.body!!.byteStream()
                    while (true) {
                        val n = input.read(buffer)
                        currentCoroutineContext().ensureActive()
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        if (written - shown > bytes / 200) { shown = written; onProgress(written) }
                    }
                }
                if (written < bytes) throw IOException("Interrotto a $written byte")
            }
        }
        onProgress(bytes)
        // Un file rovinato o cambiato non si usa: l'impronta è quella del modello provato con BCW.
        val digest = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { input ->
            val buffer = ByteArray(1 shl 18)
            while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        if (part.length() != bytes || digest.digest().joinToString("") { "%02x".format(it) } != sha256) {
            part.delete()
            throw EngineException("Il file scaricato è rovinato. Riprova.")
        }
        if (!part.renameTo(model)) throw EngineException("Non riesco a salvare il modello.")
    }

    companion object {
        /** Distingue anche le risposte salvate: cambiando modello si chiede di nuovo. */
        const val ID = "gemma-4-bcw-1"
        const val BYTES = 960_315_392L
        /** Quanto occupa in più dopo il primo avvio (`cache`). */
        const val CACHE_BYTES = 710_000_000L
        private const val SHA256 = "11d3b6aa8e52044b48dec4c38951f6ade78c6fa25d46cefa9d0c61a36ba34bc9"
        /** Una versione precisa del file, non "l'ultima". Un file nuovo vuole anche un `ID` nuovo, così quello vecchio si cancella. */
        private const val URL = "https://huggingface.co/kubos5/bcw-gemma-4/resolve/2bc4a61a71f15220d855e5b24dadebcaea3cb2b6/$ID.litertlm"
    }
}

/**
 * Il download di Gemma. Android gli dà circa dieci minuti per volta e poi lo fa ripartire: riprende da dove era
 * arrivato, anche dopo un riavvio del telefono.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            ModelFile(applicationContext).download(client) { setProgress(workDataOf(WRITTEN to it)) }
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < 40) Result.retry() else Result.failure(workDataOf(ERROR to "Il download si interrompe sempre. Riprovando riparte da dove era arrivato."))
        } catch (e: EngineException) {
            Result.failure(workDataOf(ERROR to e.message))
        }
    }

    companion object {
        const val WRITTEN = "written"
        const val ERROR = "error"
        private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build() }
    }
}
