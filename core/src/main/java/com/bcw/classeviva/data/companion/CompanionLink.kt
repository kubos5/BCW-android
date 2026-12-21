package com.bcw.classeviva.data.companion

import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SYNCED_PREFERENCES
import com.bcw.classeviva.data.SavedAccount
import com.bcw.classeviva.data.SyncCategory
import com.bcw.classeviva.data.validSettings
import com.bcw.classeviva.util.parseJson
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Collegamento tra BCW per Android e BCW Companion per Wear OS (come `CompanionLink` di iOS 4.2, con il Data
 * Layer al posto di WatchConnectivity). Lo stesso codice nelle due app: `side` dice da che lato è.
 *
 * BCW Companion è indipendente (accede da sé a Classeviva e all'account BCW): il collegamento serve a tenere
 * allineati i due dispositivi quando si raggiungono, e a nient'altro.
 *
 * - **Impostazioni condivise** (`shared`): le stesse dell'account BCW (`SYNCED_PREFERENCES`), chiave per chiave:
 *   vince la modifica più recente (`SettingsLedger`). A parità vince il telefono, così un orologio appena
 *   configurato prende le scelte già fatte lì. Con le impostazioni separate (`companionSharesSettings` spento)
 *   passano solo i compiti fatti (`SyncCategory.companionAlwaysShared`).
 * - **Impostazioni dell'orologio** (`watch`): tutte quelle che BCW Companion usa, comprese le sue (notifiche,
 *   impostazioni separate). L'orologio ne è la fonte; il telefono ne tiene una copia per Impostazioni ›
 *   Companion e la cambia da lì.
 * - **Orario** degli account salvati sul dispositivo (non quelli dell'account BCW, che passano dal server):
 *   stesso profilo Classeviva = stesso orario, vince il salvataggio più recente.
 * - Dal telefono anche BCW+ e quando ha controllato le novità; su richiesta dell'orologio, dopo una conferma sul
 *   telefono, gli account ("Accedi con il telefono").
 */
class CompanionLink(private val model: AppModel, val side: CompanionSide, private val store: SharedPreferences) {
    sealed interface AccountRequest {
        data object Idle : AccountRequest
        data object Waiting : AccountRequest
        data class Failed(val message: String) : AccountRequest
    }

    /** Menu di debug: esito dell'ultima prova del collegamento. */
    sealed interface Ping {
        data object None : Ping
        data object Waiting : Ping
        data class Answered(val milliseconds: Long) : Ping
        data object Failed : Ping
    }

    var status by mutableStateOf(CompanionStatus())
        private set

    /** Quando è arrivato l'ultimo messaggio dall'altro dispositivo (millisecondi). */
    var lastReceived by mutableStateOf(store.getLong(LAST_RECEIVED, 0).takeIf { it > 0 })
        private set

    /** Orologio: richiesta degli account al telefono. */
    var accountRequest by mutableStateOf<AccountRequest>(AccountRequest.Idle)
        private set

    /** Telefono: l'orologio ha chiesto gli account (dialogo in `Root`). */
    var pendingAccountRequest by mutableStateOf(false)

    /** Telefono: impostazioni di BCW Companion (copia di quelle dell'orologio, da cambiare con `setWatchSetting`). */
    var watchSettings by mutableStateOf<Map<String, JsonElement>>(emptyMap())
        private set

    var ping by mutableStateOf<Ping>(Ping.None)
        private set

    /** Telefono: prove attive sull'orologio e la sua diagnostica (`null` finché non risponde). */
    var watchDebug by mutableStateOf<CompanionDebugState?>(null)
        private set
    var watchReport by mutableStateOf<String?>(null)
        private set

    private var transport: CompanionTransport? = null
    private var sharedLedger = loadLedger(SHARED)
    private var watchLedger = loadLedger(WATCH)

    /** Ultimo salvataggio dell'orario per account (id di questo dispositivo). */
    private val timetableStamps: MutableMap<String, Long> =
        (parseJson(store.getString(TIMETABLES, null) ?: "{}") as? JsonObject)
            ?.mapNotNull { (id, v) -> (v as? JsonPrimitive)?.longOrNull?.let { id to it } }?.toMap().orEmpty().toMutableMap()

    private var publishJob: Job? = null
    private var requestTimeout: Job? = null
    private var pingTimeout: Job? = null
    private var applying = false
    private var sharesSettings = model.preferences.companionSharesSettings

    private val isWatch get() = side == CompanionSide.watch
    val scope get() = model.scope

    // MARK: Avvio

    /** Avvia il collegamento (all'avvio del processo, dopo `AppModel.bootstrap`). */
    fun start(transport: CompanionTransport) {
        if (this.transport != null) return
        this.transport = transport
        refreshSharedLedger()
        if (isWatch) refreshWatchLedger() else watchSettings = watchLedger.values
        model.scope.launch { refresh() }
    }

    /** Un altro trasporto al posto di quello avviato (prove dell'interfaccia con un orologio finto). */
    @VisibleForTesting
    fun replaceTransport(transport: CompanionTransport) {
        this.transport = transport
        model.scope.launch { refresh() }
    }

    /**
     * Rilegge lo stato del collegamento (avvio, ritorno nell'app, dispositivo collegato o scollegato), prende le
     * ultime notizie dell'altro lato e pubblica le sue.
     */
    suspend fun refresh() {
        val transport = transport ?: return
        status = transport.status()
        if (!status.isAvailable) return
        for (document in transport.documents()) receive(document, live = false)
        publish()
        sendAllTimetables()
    }

    /** Il telefono pubblica solo se BCW Companion c'è; l'orologio sempre (aspetta un telefono che arrivi dopo). */
    private val canPublish: Boolean get() = status.isAvailable && (isWatch || status.isInstalled)

    // MARK: Pubblicazione dello stato

    /** Pubblica lo stato dopo una breve attesa (più modifiche di seguito, un solo invio). */
    fun schedulePublish() {
        if (transport == null) return
        publishJob?.cancel()
        publishJob = model.scope.launch {
            delay(800)
            publishJob = null
            publish()
        }
    }

    /** Pubblica subito (anche andando in secondo piano). */
    fun publishNow() {
        publishJob?.cancel()
        publishJob = null
        model.scope.launch { publish() }
    }

    suspend fun publish() {
        val transport = transport ?: return
        if (!canPublish) return
        refreshSharedLedger()
        if (isWatch) refreshWatchLedger()
        val news = if (isWatch || model.isDemo) emptyList() else NewsKind.entries.filter { model.preferences.newsEnabled(it) }.map { it.name }
        val checked = model.lastUpdated?.let(com.bcw.classeviva.util.Dates::epochMillis)?.takeIf { news.isNotEmpty() }
        val payload = CompanionPayload(
            shared = sharedLedger.filtered(::sharesWithCompanion), watch = watchLedger,
            plusUnlocked = if (isWatch) null else PlusStore.isUnlocked,
            newsCheckedAt = checked, newsKinds = news.takeIf { checked != null },
        )
        transport.publish(STATE, payload.toBytes())
    }

    private suspend fun message(payload: CompanionPayload): Boolean = transport?.send(payload.toBytes()) == true

    // MARK: Ricezione

    /** Un documento o un messaggio dell'altro lato, dal thread principale (`live = false`: un documento già arrivato, riletto). */
    fun receive(bytes: ByteArray, live: Boolean = true) {
        val payload = CompanionPayload.from(bytes) ?: return
        if (live) {
            val now = System.currentTimeMillis()
            lastReceived = now
            store.edit().putLong(LAST_RECEIVED, now).apply()
        }
        applying = true
        try {
            if (isWatch) {
                payload.plusUnlocked?.let(PlusStore::updateCompanionUnlocked)
                payload.newsCheckedAt?.let { checked ->
                    store.edit().putLong(PHONE_NEWS_DATE, checked).putStringSet(PHONE_NEWS_KINDS, payload.newsKinds.orEmpty().toSet()).apply()
                }
            }
            payload.watch?.let(::mergeWatchSettings)
            payload.shared?.let(::mergeShared)
            payload.timetables?.let(::receiveTimetables)
        } finally {
            applying = false
        }
        if (!isWatch && payload.request == CompanionPayload.REQUEST_ACCOUNTS) {
            pendingAccountRequest = true
            model.hooks?.companionAskedAccounts()
        }
        if (isWatch) {
            payload.accounts?.let(::adopt)
            if (payload.declined) endRequest(AccountRequest.Failed("Invio annullato sul telefono."))
        }
        payload.debug?.takeIf { DebugOverrides.isAvailable }?.let(::handleDebug)
    }

    // MARK: Impostazioni condivise

    /** La chiave passa tra telefono e orologio (impostazioni condivise, o compiti fatti anche se separate). */
    private fun sharesWithCompanion(key: String): Boolean =
        key in SYNCED_PREFERENCES && (model.preferences.companionSharesSettings || SyncCategory.of(key) in SyncCategory.companionAlwaysShared)

    private fun currentSharedValues(): Map<String, JsonElement> = model.preferences.values.filterKeys { it in SYNCED_PREFERENCES }

    /**
     * L'ora da dare alle impostazioni cambiate. La prima volta, con un elenco ancora vuoto, quelle di adesso
     * contano come "mai cambiate": così un orologio appena configurato prende le scelte del telefono.
     */
    private fun changeTime(ledger: SettingsLedger): Long = if (ledger.values.isEmpty()) 0 else System.currentTimeMillis()

    /** Segna come cambiate adesso le impostazioni diverse dall'ultima volta. */
    private fun refreshSharedLedger() {
        val next = sharedLedger.refreshed(currentSharedValues(), changeTime(sharedLedger))
        if (next === sharedLedger) return
        sharedLedger = next
        saveLedger(SHARED, next)
    }

    /** Un'impostazione è cambiata su questo dispositivo (anche dall'account BCW). */
    fun settingsChanged() {
        if (applying) return
        if (model.preferences.companionSharesSettings != sharesSettings) companionSettingChanged()
        refreshSharedLedger()
        if (isWatch) refreshWatchLedger()
        schedulePublish()
    }

    /** Unisce le impostazioni condivise arrivate dall'altro dispositivo e applica quelle più recenti. */
    private fun mergeShared(remote: SettingsLedger) {
        refreshSharedLedger()
        val merge = sharedLedger.merged(remote.filtered(::sharesWithCompanion), remoteWinsTies = isWatch)
        if (merge.ledger != sharedLedger) {
            sharedLedger = merge.ledger
            saveLedger(SHARED, sharedLedger)
        }
        val valid = validSettings(merge.taken)
        if (valid.isEmpty()) return
        model.preferences.applyRemote(valid)
        model.settingsApplied()
        // Vanno anche all'account BCW (se c'è): lì contano come cambiate su questo dispositivo, quindi l'unione a
        // tre vie le tiene.
        model.sync.settingsChanged()
        if (isWatch) refreshWatchLedger()
    }

    // MARK: Impostazioni dell'orologio

    /** Orologio: tutte le impostazioni che BCW Companion usa, comprese le sue. */
    private fun currentWatchValues(): Map<String, JsonElement> =
        currentSharedValues() + model.preferences.values.filterKeys { it in WATCH_ONLY_KEYS }

    private fun refreshWatchLedger() {
        val next = watchLedger.refreshed(currentWatchValues(), changeTime(watchLedger))
        if (next === watchLedger) return
        watchLedger = next
        saveLedger(WATCH, next)
    }

    /**
     * Le impostazioni dell'orologio arrivate dall'altro lato: sul telefono la copia per Impostazioni › Companion,
     * sull'orologio le modifiche fatte da lì. L'orologio ne è la fonte: a parità vince lui.
     */
    private fun mergeWatchSettings(remote: SettingsLedger) {
        if (isWatch) refreshWatchLedger()
        val merge = watchLedger.merged(remote, remoteWinsTies = !isWatch)
        if (merge.ledger != watchLedger) {
            watchLedger = merge.ledger
            saveLedger(WATCH, watchLedger)
        }
        if (!isWatch) {
            watchSettings = watchLedger.values
            (merge.taken[SHARES] as? JsonPrimitive)?.booleanOrNull?.let { shares ->
                sharesSettings = shares
                model.preferences.applyRemote(mapOf(SHARES to JsonPrimitive(shares)))
            }
            return
        }
        val own = merge.taken.filterKeys { it in WATCH_ONLY_KEYS }.filter { (key, value) -> isValidWatchOnly(key, value) }
        if (own.isNotEmpty()) model.preferences.applyRemote(own)
        val sharedAgain = !sharesSettings && model.preferences.companionSharesSettings
        sharesSettings = model.preferences.companionSharesSettings
        val synced = validSettings(merge.taken.filterKeys { it in SYNCED_PREFERENCES })
        if (synced.isNotEmpty()) {
            model.preferences.applyRemote(synced)
            model.settingsApplied()
            refreshSharedLedger()
        } else if (own.isNotEmpty()) {
            model.dataChanged()
        }
        if (sharedAgain) model.sync.pullSettings()
    }

    private fun isValidWatchOnly(key: String, value: JsonElement): Boolean = when (key) {
        "newsNotifications" -> value is JsonArray && value.all { item -> (item as? JsonPrimitive)?.contentOrNull in NewsKind.entries.map { it.name } }
        else -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull != null
    }

    /** `companionSharesSettings` è cambiata su questo dispositivo. */
    private fun companionSettingChanged() {
        sharesSettings = model.preferences.companionSharesSettings
        if (!isWatch) {
            setWatchSetting(SHARES, JsonPrimitive(sharesSettings))
        } else if (sharesSettings) {
            // Di nuovo condivise: l'account BCW riprende le impostazioni (vince quello cambiato più di recente).
            model.sync.pullSettings()
        }
    }

    /** Telefono: cambia un'impostazione di BCW Companion da Impostazioni › Companion. */
    fun setWatchSetting(key: String, value: JsonElement) {
        if (watchLedger.values[key] == value) return
        watchLedger = watchLedger.set(key, value, System.currentTimeMillis())
        saveLedger(WATCH, watchLedger)
        watchSettings = watchLedger.values
        schedulePublish()
    }

    // MARK: Orario

    private fun stamp(owner: String): Long = timetableStamps[owner] ?: model.timetable.modifiedAt(owner)

    private fun saveStamps() =
        store.edit().putString(TIMETABLES, JsonObject(timetableStamps.mapValues { JsonPrimitive(it.value) }).toString()).apply()

    /** L'orario di un account è stato salvato su questo dispositivo. */
    fun timetableSaved(owner: String) {
        if (applying || transport == null) return
        val account = model.localAccounts.firstOrNull { it.id == owner } ?: return
        timetableStamps[owner] = System.currentTimeMillis()
        saveStamps()
        model.scope.launch { sendTimetable(account) }
    }

    private suspend fun sendAllTimetables() {
        for (account in model.localAccounts) sendTimetable(account)
    }

    private suspend fun sendTimetable(account: SavedAccount) {
        val transport = transport ?: return
        if (!canPublish) return
        val data = model.timetable.storedText(account.id)?.let(::parseJson) ?: return
        val profile = CompanionTimetable.profileKey(account.credentials)
        val payload = CompanionPayload(timetables = listOf(CompanionTimetable(profile, stamp(account.id), data)))
        transport.publish("$TIMETABLE/$profile", payload.toBytes())
    }

    private fun receiveTimetables(copies: List<CompanionTimetable>) {
        val accounts = model.localAccounts
        for (copy in copies) {
            val account = accounts.firstOrNull { CompanionTimetable.profileKey(it.credentials) == copy.profile } ?: continue
            val mine = stamp(account.id)
            // A parità vince il telefono.
            if (!(if (isWatch) copy.stamp >= mine else copy.stamp > mine)) continue
            if (copy.data == model.timetable.storedText(account.id)?.let(::parseJson)) continue
            if (model.timetable.applyRemote(account.id, copy.data) == null) continue
            timetableStamps[account.id] = copy.stamp
        }
        saveStamps()
    }

    // MARK: Accesso con il telefono

    /** Telefono: ci sono account da inviare all'orologio. */
    val hasAccountsToSend: Boolean get() = model.isCloud || model.localAccounts.isNotEmpty()

    /** Telefono: invia gli account all'orologio (dopo la conferma, o da Impostazioni › Companion). `false` se non arriva. */
    suspend fun sendAccounts(): Boolean {
        pendingAccountRequest = false
        val accounts = CompanionAccounts(
            local = model.localAccounts, cloud = model.cloud, cloudAccounts = if (model.isCloud) model.accounts else emptyList(),
            active = if (model.isDemo) null else model.activeAccount?.credentials,
        )
        if (!message(CompanionPayload(accounts = accounts))) return false
        // Con gli account anche gli orari salvati sul dispositivo.
        status = transport?.status() ?: status
        sendAllTimetables()
        return true
    }

    fun declineAccounts() {
        pendingAccountRequest = false
        model.scope.launch { message(CompanionPayload(declined = true)) }
    }

    /** Orologio: chiede gli account al telefono, che li invia dopo una conferma. */
    fun requestAccounts() {
        if (accountRequest == AccountRequest.Waiting) return
        accountRequest = AccountRequest.Waiting
        requestTimeout?.cancel()
        requestTimeout = model.scope.launch {
            transport?.let { status = it.status() }
            val failure = when {
                !status.isAvailable -> "Il collegamento con il telefono non è disponibile."
                !status.isPaired -> "Il telefono non è collegato. Avvicinalo e riprova."
                !status.isInstalled -> "Installa BCW sul telefono per accedere da lì."
                !message(CompanionPayload(request = CompanionPayload.REQUEST_ACCOUNTS)) -> "Il telefono non risponde. Apri BCW sul telefono e riprova."
                else -> null
            }
            if (failure == null) delay(REQUEST_TIMEOUT)
            if (accountRequest == AccountRequest.Waiting) {
                accountRequest = AccountRequest.Failed(failure ?: "Nessuna risposta dal telefono. Apri BCW sul telefono e riprova.")
            }
        }
    }

    fun cancelAccountRequest() = endRequest(AccountRequest.Idle)

    private fun endRequest(result: AccountRequest) {
        requestTimeout?.cancel()
        accountRequest = result
    }

    private fun adopt(accounts: CompanionAccounts) {
        endRequest(if (accounts.isEmpty) AccountRequest.Failed("Sul telefono non c'è nessun account.") else AccountRequest.Idle)
        if (accounts.isEmpty) return
        model.adoptCompanionAccounts(accounts.local, accounts.cloud, accounts.cloudAccounts, accounts.active)
        model.hooks?.companionAccountsReceived()
        // Gli orari di quegli account possono essere arrivati prima di loro.
        model.scope.launch { refresh() }
    }

    // MARK: Notifiche

    /**
     * Orologio: le notifiche di un tipo di novità partono da qui solo se il telefono non le ha controllate da poco
     * (le sue compaiono già sull'orologio).
     */
    fun delivers(kind: NewsKind): Boolean {
        if (!isWatch || !status.isInstalled || kind.name !in (store.getStringSet(PHONE_NEWS_KINDS, null) ?: emptySet())) return true
        return System.currentTimeMillis() - store.getLong(PHONE_NEWS_DATE, 0) > PHONE_NEWS_VALIDITY
    }

    // MARK: Menu di debug

    /** Prova il collegamento: l'altro dispositivo rimanda indietro l'ora di partenza, entro 8 secondi. */
    fun debugPing() {
        ping = Ping.Waiting
        pingTimeout?.cancel()
        pingTimeout = model.scope.launch {
            if (message(CompanionPayload(debug = CompanionDebugMessage(CompanionDebugMessage.Action.ping, sentAt = System.currentTimeMillis())))) delay(8_000)
            if (ping == Ping.Waiting) ping = Ping.Failed
        }
    }

    /** Invia adesso impostazioni e orari, senza aspettare una modifica. */
    fun debugSyncNow() {
        model.scope.launch { refresh() }
    }

    private fun sendDebug(message: CompanionDebugMessage) {
        model.scope.launch { message(CompanionPayload(debug = message)) }
    }

    /** Telefono: chiede all'orologio le prove attive e la diagnostica. */
    fun debugRequestStatus() = sendDebug(CompanionDebugMessage(CompanionDebugMessage.Action.requestStatus))

    /** Telefono: cambia le prove dell'orologio. */
    fun debugApply(state: CompanionDebugState) {
        watchDebug = state
        sendDebug(CompanionDebugMessage(CompanionDebugMessage.Action.apply, state = state))
    }

    /** Telefono: un comando all'orologio. */
    fun debugCommand(action: CompanionDebugMessage.Action, news: NewsKind? = null) = sendDebug(CompanionDebugMessage(action, news = news?.name))

    /** Orologio: manda al telefono le prove attive e la diagnostica. */
    fun debugSendStatus() = sendDebug(
        CompanionDebugMessage(CompanionDebugMessage.Action.status, state = DebugOverrides.companionState, report = model.hooks?.companionDiagnostics()),
    )

    private fun handleDebug(message: CompanionDebugMessage) {
        when (message.action) {
            CompanionDebugMessage.Action.ping -> sendDebug(CompanionDebugMessage(CompanionDebugMessage.Action.pong, sentAt = message.sentAt))
            CompanionDebugMessage.Action.pong -> {
                val sentAt = message.sentAt ?: return
                if (ping != Ping.Waiting) return
                pingTimeout?.cancel()
                ping = Ping.Answered((System.currentTimeMillis() - sentAt).coerceAtLeast(1))
            }
            CompanionDebugMessage.Action.status -> if (!isWatch) {
                message.state?.let { watchDebug = it }
                message.report?.let { watchReport = it }
            }
            else -> if (isWatch) handleDebugCommand(message)
        }
    }

    private fun handleDebugCommand(message: CompanionDebugMessage) {
        when (message.action) {
            CompanionDebugMessage.Action.apply -> message.state?.let(DebugOverrides::applyCompanionState)
            CompanionDebugMessage.Action.refresh -> model.scope.launch { model.refreshAll() }
            CompanionDebugMessage.Action.reloadWidgets -> model.hooks?.companionReloadWidgets()
            CompanionDebugMessage.Action.testNotification -> model.hooks?.companionTestNotification(NewsKind.entries.firstOrNull { it.name == message.news })
            CompanionDebugMessage.Action.startDemo -> model.startDemo()
            else -> Unit
        }
        debugSendStatus()
    }

    // MARK: Salvataggio

    private fun loadLedger(key: String): SettingsLedger = SettingsLedger.from(parseJson(store.getString(key, null) ?: "{}") as? JsonObject) ?: SettingsLedger()

    private fun saveLedger(key: String, ledger: SettingsLedger) = store.edit().putString(key, ledger.toJson().toString()).apply()

    companion object {
        const val SHARES = "companionSharesSettings"

        /** Impostazioni solo dell'orologio, oltre a quelle sincronizzate. */
        val WATCH_ONLY_KEYS = setOf("newsNotifications", "notificationsHideDetails", SHARES)

        private const val STATE = "state"
        private const val TIMETABLE = "timetable"
        private const val SHARED = "companion.sharedLedger"
        private const val WATCH = "companion.watchLedger"
        private const val TIMETABLES = "companion.timetableStamps"
        private const val PHONE_NEWS_DATE = "companion.phoneNewsDate"
        private const val PHONE_NEWS_KINDS = "companion.phoneNewsKinds"
        private const val LAST_RECEIVED = "companion.lastReceived"

        /** Le novità controllate dal telefono valgono per l'orologio per questo tempo. */
        private const val PHONE_NEWS_VALIDITY = 45 * 60_000L
        private const val REQUEST_TIMEOUT = 120_000L
    }
}
