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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Gemini Nano, il modello che i telefoni recenti hanno già dentro Android (AICore), con ML Kit. Il testo non esce
 * dal telefono. ML Kit si avvia solo qui, non all'apertura di BCW, e le sue statistiche per Google sono spente
 * nel manifest.
 */
class GeminiNano(private val context: Context) : TextGenerator {
    enum class State { unknown, unavailable, downloadable, downloading, ready }

    override val id = "gemini-nano"
    override val isRemote = false

    private var current by mutableStateOf(State.unknown)
    /** Stato finto per le prove. */
    internal var testState: State? by mutableStateOf(null)
    val state: State get() = testState ?: current
    /** Il telefono ce l'ha, anche se va ancora scaricato. */
    val isSupported: Boolean get() = state != State.unknown && state != State.unavailable
    /** Byte da scaricare e già scaricati, quando Android lo dice. */
    var downloaded by mutableStateOf<Pair<Long, Long>?>(null)
        private set

    private var model: GenerativeModel? = null
    private val mutex = Mutex()

    private fun client(): GenerativeModel = model ?: run {
        runCatching { MlKit.initialize(context) }
        Generation.getClient().also { model = it }
    }

    /** Chiede ad Android se il telefono ha Gemini Nano. */
    suspend fun check() {
        if (testState != null || current == State.downloading) return
        current = try {
            when (client().checkStatus()) {
                FeatureStatus.AVAILABLE -> State.ready
                FeatureStatus.DOWNLOADABLE -> State.downloadable
                FeatureStatus.DOWNLOADING -> State.downloading
                else -> State.unavailable
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            State.unavailable
        }
    }

    /** Lo scarica Android, non BCW: serve una volta sola e vale per tutte le app. */
    suspend fun download() {
        current = State.downloading
        var total = 0L
        try {
            client().download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> { total = status.bytesToDownload; downloaded = total to 0L }
                    is DownloadStatus.DownloadProgress -> downloaded = total to status.totalBytesDownloaded
                    is DownloadStatus.DownloadFailed -> throw status.e
                    else -> {}
                }
            }
            current = State.unknown
            check()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            current = State.downloadable
            throw EngineException(message(e), e)
        } finally {
            downloaded = null
        }
    }

    // Una domanda alla volta: con più richieste insieme Android risponde "occupato".
    override suspend fun generate(prompt: String, maxTokens: Int): String = mutex.withLock {
        try {
            val request = generateContentRequest(TextPart(prompt)) {
                temperature = 0f
                topK = 1
                maxOutputTokens = maxTokens.coerceAtMost(256)
            }
            client().generateContent(request).candidates.firstOrNull()?.text.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw EngineException(message(e), e)
        }
    }

    private fun message(e: Throwable): String = when ((e as? GenAiException)?.errorCode) {
        GenAiException.ErrorCode.BUSY, GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "Gemini Nano è occupato o ha già lavorato molto per BCW: riprova più tardi."
        GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE -> "Non c'è abbastanza spazio per Gemini Nano."
        GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE, GenAiException.ErrorCode.AICORE_INCOMPATIBLE -> "Gemini Nano ha bisogno di un aggiornamento di Android."
        else -> "Gemini Nano non ha risposto."
    }
}
