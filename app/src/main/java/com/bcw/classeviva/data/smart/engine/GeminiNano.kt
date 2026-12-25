package com.bcw.classeviva.data.smart.engine

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.common.MlKit
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano, il modello che i telefoni recenti hanno già dentro Android (AICore), con ML Kit. Il testo non esce
 * dal telefono. ML Kit si avvia solo qui, non all'apertura di BCW, e le sue statistiche per Google sono spente
 * nel manifest.
 *
 * `scope` vive quanto l'app: il download si segue anche uscendo dalle Impostazioni.
 */
class GeminiNano internal constructor(private val context: Context, private val scope: CoroutineScope, system: System?, private val onReady: () -> Unit) : TextGenerator {
    constructor(context: Context, scope: CoroutineScope, onReady: () -> Unit) : this(context, scope, null, onReady)

    enum class State { unknown, unavailable, downloadable, downloading, ready }

    override val id = "gemini-nano"
    override val isRemote = false

    private var current by mutableStateOf(State.unknown)
    /** Stato finto per le prove. */
    internal var testState: State? by mutableStateOf(null)
    val state: State get() = testState ?: current
    /** Il telefono ce l'ha, anche se va ancora scaricato. */
    val isSupported: Boolean get() = state != State.unknown && state != State.unavailable
    var progress by mutableStateOf(Progress())
        internal set
    /** Perché l'ultimo download non è riuscito. */
    var failure by mutableStateOf<String?>(null)
        private set

    /** Byte arrivati e byte in tutto, per come li dice Android: il totale può mancare (0) o arrivare dopo. */
    data class Progress(val done: Long = 0, val total: Long = 0) {
        /** La parte già scaricata, solo quando si sa davvero. */
        val fraction: Float? get() = if (total > 0 && done in 0..total) done.toFloat() / total else null
    }

    /** Ciò che BCW chiede ad Android, a parte per le prove. */
    internal interface System {
        suspend fun status(): State
        /** Fa partire il download o si aggancia a quello in corso; finisce quando finisce lui. */
        fun download(): Flow<Step>
    }

    internal sealed interface Step {
        data class Started(val total: Long) : Step
        data class Downloaded(val bytes: Long) : Step
        data class Failed(val error: Throwable) : Step
        data object Done : Step
    }

    private inner class AndroidSystem : System {
        override suspend fun status() = when (client().checkStatus()) {
            FeatureStatus.AVAILABLE -> State.ready
            FeatureStatus.DOWNLOADABLE -> State.downloadable
            FeatureStatus.DOWNLOADING -> State.downloading
            else -> State.unavailable
        }

        override fun download() = client().download().map { status ->
            when (status) {
                is DownloadStatus.DownloadStarted -> Step.Started(status.bytesToDownload)
                is DownloadStatus.DownloadProgress -> Step.Downloaded(status.totalBytesDownloaded)
                is DownloadStatus.DownloadFailed -> Step.Failed(status.e)
                else -> Step.Done
            }
        }
    }

    private val system: System = system ?: AndroidSystem()
    private var model: GenerativeModel? = null
    private val mutex = Mutex()
    private var following: Job? = null

    private fun client(): GenerativeModel = model ?: run {
        runCatching { MlKit.initialize(context) }
        Generation.getClient().also { model = it }
    }

    /** Chiede ad Android se il telefono ha Gemini Nano. */
    suspend fun check() {
        if (testState != null || following?.isActive == true) return
        val state = status()
        // Mentre Android rispondeva può essere partito il download: quello che ha detto non vale più.
        if (following?.isActive == true) return
        // Un download già in corso, anche se l'ha chiesto un'altra app: si segue anche quello.
        if (state == State.downloading) download() else current = state
    }

    private suspend fun status(): State = try {
        system.status()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        State.unavailable
    }

    /** Lo scarica Android, non BCW: serve una volta sola e vale per tutte le app. */
    fun download() {
        if (following?.isActive == true) return
        current = State.downloading
        progress = Progress()
        failure = null
        following = scope.launch {
            current = follow()
            if (current == State.ready) onReady()
        }
    }

    /** Segue il download finché Android lo ha finito o lasciato perdere, e dice com'è andata. */
    private suspend fun follow(): State {
        while (true) {
            val error = try {
                collect()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                e
            }
            val state = status()
            if (state != State.downloading) {
                if (error != null && state != State.ready) failure = message(error, "Gemini Nano non si è scaricato.")
                return state
            }
            // Android scarica ancora ma non ce lo racconta più: ci si riaggancia.
            delay(CHECK)
        }
    }

    /** Ascolta Android e intanto gli chiede a che punto è: a volte finisce senza dirlo. */
    private suspend fun collect() = coroutineScope {
        val steps = launch {
            system.download().collect { step ->
                when (step) {
                    is Step.Started -> progress = Progress(total = step.total)
                    is Step.Downloaded -> progress = progress.copy(done = step.bytes)
                    is Step.Failed -> throw step.error
                    Step.Done -> {}
                }
            }
        }
        while (withTimeoutOrNull(CHECK) { steps.join() } == null) if (status() == State.ready) steps.cancel()
    }

    // Una domanda alla volta: con più richieste insieme Android risponde "occupato".
    override suspend fun generate(prompt: String, maxTokens: Int): String = mutex.withLock {
        try {
            val request = generateContentRequest(TextPart(prompt)) {
                temperature = (SmartDebug.tuning[SmartValue.temperature] / 10f).coerceAtMost(1f)
                topK = SmartDebug.tuning[SmartValue.topK]
                maxOutputTokens = maxTokens.coerceAtMost(256)
            }
            client().generateContent(request).candidates.firstOrNull()?.text.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw EngineException(message(e, "Gemini Nano non ha risposto."), e)
        }
    }

    private fun message(e: Throwable, other: String): String = when ((e as? GenAiException)?.errorCode) {
        GenAiException.ErrorCode.BUSY, GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "Gemini Nano è occupato o ha già lavorato molto per BCW: riprova più tardi."
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> "Non c'è abbastanza spazio per Gemini Nano."
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE, GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> "Gemini Nano ha bisogno di un aggiornamento di Android."
        else -> other
    }

    private companion object {
        const val CHECK = 4_000L
    }
}
