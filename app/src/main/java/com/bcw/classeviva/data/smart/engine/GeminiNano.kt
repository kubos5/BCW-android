package com.bcw.classeviva.data.smart.engine

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.common.MlKit
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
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
 * Alcuni telefoni (i Galaxy S24, segnalato dall'utente) hanno Gemini Nano ma Google non lo apre alle altre app. Se chi li usa
 * accende l'anteprima per sviluppatori di AICore può esserci un modello in prova: si usa quello, ma solo se il definitivo manca.
 *
 * `scope` vive quanto l'app: il download si segue anche uscendo dalle Impostazioni.
 */
class GeminiNano internal constructor(private val context: Context, private val scope: CoroutineScope, system: System?, private val onReady: () -> Unit) : TextGenerator {
    constructor(context: Context, scope: CoroutineScope, onReady: () -> Unit) : this(context, scope, null, onReady)

    enum class State { unknown, unavailable, downloadable, downloading, ready }

    /** Il modello definitivo e i due in prova dell'anteprima per sviluppatori di AICore. */
    internal enum class Variant { stable, previewFast, previewFull }

    private var variant by mutableStateOf(Variant.stable)
    /** Al lavoro c'è un modello in prova: può essere più lento e sbagliare di più. */
    val isPreview: Boolean get() = testPreview ?: (variant != Variant.stable)
    internal var testPreview: Boolean? by mutableStateOf(null)

    // Le risposte di un modello in prova non valgono per quello definitivo.
    override val id get() = if (isPreview) "gemini-nano-preview" else "gemini-nano"
    override val isRemote = false

    private var current by mutableStateOf(State.unknown)
    /** Stato finto per le prove. */
    internal var testState: State? by mutableStateOf(null)
    val state: State get() = testState ?: current
    /** Il telefono ce l'ha, anche se va ancora scaricato. */
    val isSupported: Boolean get() = state != State.unknown && state != State.unavailable
    /** Qui non compare, ma si può accendere dalle impostazioni di Android: il procedimento è in `SupportTopic.geminiNano`. */
    val canBeEnabled: Boolean get() = state == State.unavailable && PREVIEW_PHONES.any(Build.MODEL::startsWith)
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
        suspend fun status(variant: Variant): State
        /** Fa partire il download o si aggancia a quello in corso; finisce quando finisce lui. */
        fun download(variant: Variant): Flow<Step>
    }

    internal sealed interface Step {
        data class Started(val total: Long) : Step
        data class Downloaded(val bytes: Long) : Step
        data class Failed(val error: Throwable) : Step
        data object Done : Step
    }

    private inner class AndroidSystem : System {
        override suspend fun status(variant: Variant) = when (client(variant).checkStatus()) {
            FeatureStatus.AVAILABLE -> State.ready
            FeatureStatus.DOWNLOADABLE -> State.downloadable
            FeatureStatus.DOWNLOADING -> State.downloading
            else -> State.unavailable
        }

        override fun download(variant: Variant) = client(variant).download().map { status ->
            when (status) {
                is DownloadStatus.DownloadStarted -> Step.Started(status.bytesToDownload)
                is DownloadStatus.DownloadProgress -> Step.Downloaded(status.totalBytesDownloaded)
                is DownloadStatus.DownloadFailed -> Step.Failed(status.e)
                else -> Step.Done
            }
        }
    }

    private val system: System = system ?: AndroidSystem()
    private val models = mutableMapOf<Variant, GenerativeModel>()
    private val mutex = Mutex()
    private var following: Job? = null

    private fun client(variant: Variant): GenerativeModel = models.getOrPut(variant) {
        runCatching { MlKit.initialize(context) }
        if (variant == Variant.stable) Generation.getClient() else Generation.getClient(generationConfig {
            modelConfig = modelConfig {
                releaseStage = ModelReleaseStage.PREVIEW
                preference = if (variant == Variant.previewFast) ModelPreference.FAST else ModelPreference.FULL
            }
        })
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

    /** Il definitivo, se Android ce l'ha; altrimenti quello in prova più avanti: pronto, in arrivo o da scaricare. */
    private suspend fun status(): State {
        val stable = status(Variant.stable)
        val preview = if (stable != State.unavailable) null else
            listOf(Variant.previewFast, Variant.previewFull).map { it to status(it) }.filter { it.second != State.unavailable }.maxByOrNull { it.second }
        variant = preview?.first ?: Variant.stable
        return preview?.second ?: stable
    }

    // Dove un modello non c'è, a volte Android risponde con un errore.
    private suspend fun status(variant: Variant): State = try {
        system.status(variant)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        State.unavailable
    }

    /** Che cosa dice Android di ogni modello, con le sue parole (menu di debug). */
    suspend fun describe(): String = Variant.entries.map { variant ->
        val name = when (variant) { Variant.stable -> "Definitivo"; Variant.previewFast -> "In prova, veloce"; Variant.previewFull -> "In prova, completo" }
        val answer = try {
            when (system.status(variant)) {
                State.ready -> "pronto" + runCatching { client(variant).getBaseModelName() }.getOrNull()?.let { " ($it)" }.orEmpty()
                State.downloading -> "in arrivo"
                State.downloadable -> "da scaricare"
                else -> "non c'è"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            "errore: ${e.message ?: e.javaClass.simpleName}"
        }
        "$name: $answer"
    }.joinToString("\n")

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
            system.download(variant).collect { step ->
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
            client(variant).generateContent(request).candidates.firstOrNull()?.text.orEmpty()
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
        /**
         * Galaxy S24, S24+, S24 Ultra e S24 FE: Gemini Nano si apre alle altre app solo con l'anteprima di AICore. Google non dà un
         * elenco di questi telefoni; il metodo è confermato su un S24 Ultra (dicembre 2026).
         */
        val PREVIEW_PHONES = listOf("SM-S921", "SM-S926", "SM-S928", "SM-S721")
    }
}
