package com.bcw.classeviva.data.smart.engine

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Network
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.smart.engine.GemmaModel.State
import com.bcw.classeviva.platform.ModelNotification
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Dns
import okhttp3.OkHttpClient

/**
 * Il download di Gemma: che cosa vuole l'utente (scaricarlo, sospenderlo, fermarlo), a che punto è e chi lo porta avanti.
 *
 * Con un lavoro normale di WorkManager il download si interrompeva: Android lo ferma dopo dieci minuti, lo rimanda quando
 * BCW si usa poco e lo chiude con BCW togliendola dalle app recenti. Ora lo fa:
 * - da Android 14 un trasferimento avviato dall'utente (`ModelTransferService`), che non ha quei limiti;
 * - prima un servizio in primo piano di WorkManager (`ModelDownloadWorker`), che fa anche da riserva.
 *
 * Tutti e due mostrano la notifica in diretta (`ModelNotification`) e girano nel processo di BCW, quindi ce n'è uno solo
 * per processo e lo stato si legge da qui. Ciò che vuole l'utente resta salvato: se Android chiude BCW si riprende.
 */
class ModelDownload private constructor(private val context: Context) {
    /** Che cosa vuole l'utente. `failed` = ci si è arresi, e per riprovare deve dirlo lui. */
    private enum class Wish { none, running, paused, failed }

    /** Com'è finita una corsa del download. */
    internal enum class Outcome { done, failed, paused, stopped, interrupted }

    private val files = ModelFile(context)
    private val saved = context.getSharedPreferences("bcw.gemma", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val work by lazy { WorkManager.getInstance(context) }

    private val wish: Wish get() = Wish.entries.firstOrNull { it.name == saved.getString(WISH, null) } ?: Wish.none
    private val wifiOnly: Boolean get() = saved.getBoolean(WIFI_ONLY, true)
    /** I byte arrivati, solo mentre si scarica. */
    @Volatile private var written: Long? = null
    /** Il trasferimento in corso: uno alla volta, anche se Android ne avvia due. */
    private var transfer: Job? = null
    private val turn = Mutex()

    internal var onReady: (() -> Unit)? = null
    var state: State by mutableStateOf(read())
        private set

    /** Il download deve andare avanti, adesso o appena può. */
    internal val isWanted: Boolean get() = wish == Wish.running
    /** Sospeso dalla notifica: lì resta il pulsante per riprenderlo. */
    @Volatile internal var pausedFromNotification = false
        private set
    /** L'utente ha tolto la notifica: fino alla fine non torna. */
    @Volatile internal var isHidden = false

    /** Com'è mentre aspetta di ripartire, anche se chi scaricava non ha ancora finito di fermarsi. */
    internal val waiting: State.Waiting get() = State.Waiting(fraction(files.part.length()), needsWifi = wifiOnly)

    // MARK: Comandi

    /** Scarica, o riprende da dove era arrivato. Se deve aspettare il Wi-Fi non passa mai alla rete mobile. */
    fun start(wifiOnly: Boolean = this.wifiOnly) {
        save(Wish.running) { putBoolean(WIFI_ONLY, wifiOnly).remove(STALLS) }
        isHidden = false
        ModelNotification.clear(context)
        schedule()
        update()
    }

    /** Si ferma e tiene ciò che è arrivato. */
    fun pause(fromNotification: Boolean = false) {
        if (!isWanted) return
        pausedFromNotification = fromNotification
        save(Wish.paused)
        // Se stava aspettando la rete non c'è nessuno che lasci la notifica al posto suo.
        if (!halt()) ModelNotification.leave(context, ModelNotification.ending(context, Outcome.paused))
    }

    /** Annulla: si cancella anche ciò che è arrivato. */
    fun stop() {
        save(Wish.none)
        halt()
        // Chi sta ancora scrivendo lo fa sul file tolto, e il prossimo download comincia solo dopo (`turn`).
        files.part.delete()
        update()
    }

    /**
     * BCW si apre: un download che Android non ha più in programma (dopo un arresto forzato) riparte, e uno di riserva
     * passa a un trasferimento avviato dall'utente, che si può chiedere solo da qui.
     */
    fun resumeIfLost() {
        if (!isWanted || transfer != null) return
        if (Build.VERSION.SDK_INT >= 34 && jobs.getPendingJob(JOB) != null) return
        schedule()
    }

    private fun save(wish: Wish, more: android.content.SharedPreferences.Editor.() -> Unit = {}) =
        saved.edit().putString(WISH, wish.name).remove(ERROR).apply(more).apply()

    /** Interrompe chi sta scaricando, che poi lo dice ad Android; se non c'è nessuno toglie il lavoro in programma e dà `false`. */
    private fun halt(): Boolean {
        val running = synchronized(this) { transfer?.also { it.cancel() } }
        if (running == null) {
            if (Build.VERSION.SDK_INT >= 34) jobs.cancel(JOB)
            work.cancelUniqueWork(WORK)
        }
        ModelNotification.clear(context)
        update()
        return running != null
    }

    // MARK: Stato

    @Synchronized
    private fun update() {
        val before = state
        state = read()
        if (state == State.Ready && before != State.Ready) scope.launch { onReady?.invoke() }
    }

    /** Lo stato viene sempre da qui, così non conta in che ordine arrivano gli aggiornamenti. */
    private fun read(): State {
        val now = written
        return when {
            files.isReady -> State.Ready
            wish == Wish.running && now != null -> if (now >= ModelFile.BYTES) State.Checking else State.Downloading(fraction(now))
            wish == Wish.running -> waiting
            wish == Wish.failed -> State.Failed(saved.getString(ERROR, null) ?: "Il modello non si scarica. Riprova.")
            // Anche ciò che resta da una versione di BCW che non sospendeva.
            files.part.length() > 0 -> State.Paused(fraction(files.part.length()))
            else -> State.Missing
        }
    }

    private fun fraction(bytes: Long) = bytes.toFloat() / ModelFile.BYTES

    // MARK: Chi lo porta avanti

    private fun schedule() {
        if (Build.VERSION.SDK_INT >= 34 && scheduleTransfer()) {
            work.cancelUniqueWork(WORK)
            return
        }
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF, TimeUnit.MILLISECONDS)
            .build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** `false` se Android non lo accetta: lo si può chiedere solo con BCW in vista o da un pulsante della sua notifica. */
    @RequiresApi(34)
    private fun scheduleTransfer(): Boolean {
        val left = ModelFile.BYTES - files.part.length()
        val job = JobInfo.Builder(JOB, ComponentName(context, ModelTransferService::class.java))
            .setUserInitiated(true)
            .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(BACKOFF, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .apply {
                if (left > 0) {
                    setEstimatedNetworkBytes(left, JobInfo.NETWORK_BYTES_UNKNOWN.toLong())
                    // Riprende da dove era: anche un pezzo alla volta serve. Senza, con una rete lenta Android non partirebbe.
                    setMinimumNetworkChunkBytes(minOf(left, CHUNK))
                }
            }
        return runCatching { jobs.schedule(job.build()) == JobScheduler.RESULT_SUCCESS }.getOrDefault(false)
    }

    /** I numeri dei lavori di WorkManager partono da zero: qui stanno in uno spazio a parte. */
    @get:RequiresApi(34)
    internal val jobs: JobScheduler by lazy { context.getSystemService(JobScheduler::class.java).forNamespace(WORK) }

    /**
     * Scarica finché può. `onChange` a ogni passo, per la notifica. Annullando chi la chiama (Android ferma il lavoro) il
     * download resta voluto; con `pause` e `stop` invece finisce da sola.
     */
    internal suspend fun run(network: Network?, onChange: (State) -> Unit): Outcome = turn.withLock {
        try {
            coroutineScope {
                val running = async(Dispatchers.IO, start = CoroutineStart.LAZY) { fetch(network, onChange) }
                synchronized(this@ModelDownload) {
                    transfer = running
                    if (!isWanted) running.cancel()
                }
                try { running.await() } catch (e: CancellationException) { currentCoroutineContext().ensureActive() }
            }
        } finally {
            synchronized(this) { transfer = null }
            written = null
            // Fermato proprio mentre scriveva: di ciò che è arrivato non deve restare niente.
            if (wish == Wish.none) files.part.delete()
            update()
        }
        when (wish) {
            Wish.running -> Outcome.interrupted
            Wish.paused -> Outcome.paused
            Wish.failed -> Outcome.failed
            Wish.none -> if (files.isReady) Outcome.done else Outcome.stopped
        }
    }

    private suspend fun fetch(network: Network?, onChange: (State) -> Unit) {
        fun report(bytes: Long) { written = bytes; update(); onChange(state) }
        val client = client(network)
        val before = files.part.length()
        var tries = 0
        report(before)
        while (true) {
            val from = files.part.length()
            try {
                files.download(client, url()) { report(it) }
                save(Wish.none)
                return
            } catch (e: EngineException) {
                currentCoroutineContext().ensureActive()
                return fail(e.message)
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                // Un'interruzione breve si supera qui, senza aspettare che Android lo faccia ripartire.
                if (files.part.length() > from) tries = 0
                if (++tries > 5) break
                delay(1000L shl tries)
            }
        }
        // La rete c'è ma non arriva niente: si riprova sempre più di rado, e dopo più di mezz'ora ci si ferma.
        val stalls = if (files.part.length() > before) 0 else saved.getInt(STALLS, 0) + 1
        saved.edit().putInt(STALLS, stalls).apply()
        if (stalls >= 7) fail("Il download si interrompe sempre. Riprovando riparte da dove era arrivato.")
    }

    /** Nelle build di prova un file `model-endpoint.txt` nei dati dell'app può puntare a un altro server (l'impronta è sempre quella). */
    private fun url(): String = if (!BuildConfig.DEBUG) ModelFile.URL
    else File(context.filesDir, "model-endpoint.txt").takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null } ?: ModelFile.URL

    private fun fail(message: String?) = save(Wish.failed) { putString(ERROR, message) }

    /** Sulla rete che Android ha dato al lavoro: se il Wi-Fi cade non si passa a quella mobile. */
    private fun client(network: Network?): OkHttpClient = if (network == null) client else client.newBuilder()
        .socketFactory(network.socketFactory)
        .dns(object : Dns { override fun lookup(hostname: String): List<InetAddress> = network.getAllByName(hostname).toList() })
        .build()

    companion object {
        private const val WORK = "bcw.gemma"
        private const val JOB = 1
        private const val BACKOFF = 30_000L
        private const val CHUNK = 16_000_000L
        private const val WISH = "wish"
        private const val WIFI_ONLY = "wifiOnly"
        private const val ERROR = "error"
        private const val STALLS = "stalls"

        private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build() }

        private var instance: ModelDownload? = null

        /** L'unica del processo (nelle prove una per applicazione). */
        @Synchronized
        fun of(context: Context): ModelDownload {
            val app = context.applicationContext
            return instance?.takeIf { it.context === app } ?: ModelDownload(app).also { instance = it }
        }

        /** BCW è in vista: ciò che succede si vede già lì. */
        internal val isInView: Boolean get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }
}

/**
 * Il download come trasferimento avviato dall'utente (da Android 14): va avanti con BCW chiusa, senza limite di tempo né
 * quote, e Android lo riprende dopo un'interruzione o un riavvio del telefono.
 */
@RequiresApi(34)
class ModelTransferService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val download by lazy { ModelDownload.of(this) }
    @Volatile private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (!download.isWanted) return false
        // Quella che diceva di aspettare la rete.
        ModelNotification.clear(this)
        // Android la vuole subito. Se BCW si chiude di colpo la toglie lui.
        setNotification(params, ModelNotification.LIVE, ModelNotification.live(this, download.state), JOB_END_NOTIFICATION_POLICY_REMOVE)
        begin(params)
        return true
    }

    private fun begin(params: JobParameters) {
        running = scope.launch {
            val outcome = download.run(params.network) { state ->
                ModelNotification.update(this@ModelTransferService, state) { running?.isActive == true }
            }
            leave(params, ModelNotification.ending(this@ModelTransferService, outcome))
            jobFinished(params, outcome == ModelDownload.Outcome.interrupted)
        }
    }

    /** L'ultima notifica prende il posto di quella in diretta e resta anche a lavoro finito. */
    private fun leave(params: JobParameters, notification: android.app.Notification?) {
        if (notification != null) setNotification(params, ModelNotification.LIVE, notification, JOB_END_NOTIFICATION_POLICY_DETACH)
    }

    /** Il telefono è passato a un'altra rete che va bene lo stesso: si riattacca lì. Senza, Android sta per fermare il lavoro. */
    override fun onNetworkChanged(params: JobParameters) {
        running?.cancel()
        if (params.network != null) begin(params)
    }

    /**
     * Lo ferma Android (è caduto il Wi-Fi, il telefono scotta…): se l'utente lo vuole ancora, riparte appena può. La sua
     * notifica la toglie Android, e una nuova data qui con `setNotification` arriverebbe a lavoro già chiuso (visto
     * sull'emulatore): al suo posto ne resta un'altra, che non dipende dal lavoro.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        val networkLost = params.stopReason == JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY
        if (download.isWanted) ModelNotification.leave(this, ModelNotification.ending(this, ModelDownload.Outcome.interrupted, networkLost))
        return download.isWanted
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/**
 * Il download prima di Android 14: un servizio in primo piano, che Android non ferma dopo dieci minuti. Se non può esserlo
 * (Android 12 e 13 non lo permettono a un lavoro che riparte con BCW chiusa, e da Android 14 è solo la riserva) va avanti
 * lo stesso, a pezzi.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val download = ModelDownload.of(context)
    private var isForeground = false

    override suspend fun doWork(): Result {
        if (!download.isWanted) return Result.success()
        ModelNotification.clear(applicationContext)
        enterForeground()
        var outcome = ModelDownload.Outcome.interrupted
        try {
            outcome = coroutineScope {
                // BCW è tornata in vista: da qui il servizio si può avviare.
                val retry = launch { while (!isForeground) { delay(5_000); if (ModelDownload.isInView) enterForeground() } }
                download.run(if (Build.VERSION.SDK_INT >= 28) network else null) { ModelNotification.update(applicationContext, it) }.also { retry.cancel() }
            }
        } finally {
            // Anche se lo ferma Android. Quella del servizio la toglie WorkManager, quindi l'ultima è un'altra.
            ModelNotification.leave(applicationContext, if (outcome != ModelDownload.Outcome.interrupted || download.isWanted) ModelNotification.ending(applicationContext, outcome) else null)
        }
        return when (outcome) {
            ModelDownload.Outcome.interrupted -> Result.retry()
            ModelDownload.Outcome.failed -> Result.failure()
            else -> Result.success()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = ModelNotification.live(applicationContext, download.state)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ModelNotification.LIVE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(ModelNotification.LIVE, notification)
    }

    private suspend fun enterForeground() {
        // Da Android 14 vorrebbe un permesso da motivare nella Play Console, e lì c'è già `ModelTransferService`.
        if (Build.VERSION.SDK_INT >= 34 || isForeground) return
        try {
            setForeground(getForegroundInfo())
            isForeground = true
        } catch (_: IllegalStateException) {
            currentCoroutineContext().ensureActive()
        }
    }
}
