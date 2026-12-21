package com.bcw.classeviva.platform

import android.content.Context
import android.net.Uri
import com.bcw.classeviva.data.companion.CompanionLink
import com.bcw.classeviva.data.companion.CompanionSide
import com.bcw.classeviva.data.companion.CompanionStatus
import com.bcw.classeviva.data.companion.CompanionTransport
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Il collegamento tra telefono e orologio con il Data Layer di Wear OS (Google Play Services). Funziona tra due
 * app con lo stesso ID e la stessa firma: BCW per il telefono e BCW Companion vanno presi dalla stessa parte
 * (tutti e due da GitHub o tutti e due dal Play Store).
 *
 * Senza Google Play Services, o con l'orologio abbinato a un iPhone, ogni chiamata fallisce in silenzio e il
 * collegamento risulta non disponibile: le due app funzionano lo stesso, ognuna per conto suo.
 */
class WearableTransport(context: Context, private val side: CompanionSide) : CompanionTransport {
    private val context = context.applicationContext
    private val data by lazy { Wearable.getDataClient(this.context) }

    override suspend fun status(): CompanionStatus {
        // Chiama anche il servizio: con i Play Services presenti ma senza Wear OS la risposta è un errore.
        GoogleApiAvailability.getInstance().checkApiAvailability(data).result() ?: return CompanionStatus()
        val nodes = Wearable.getNodeClient(context).connectedNodes.result() ?: return CompanionStatus()
        return CompanionStatus(
            isAvailable = true, isPaired = nodes.isNotEmpty(),
            isInstalled = nodes(CapabilityClient.FILTER_ALL).isNotEmpty(),
            isReachable = nodes(CapabilityClient.FILTER_REACHABLE).isNotEmpty(),
        )
    }

    /** I dispositivi dell'altro lato con BCW (`res/values/wear.xml` delle due app). */
    private suspend fun nodes(filter: Int): Set<Node> =
        Wearable.getCapabilityClient(context).getCapability(capability(side.other), filter).result<CapabilityInfo>()?.nodes ?: emptySet()

    override suspend fun publish(name: String, bytes: ByteArray) {
        val request = PutDataRequest.create("/$ROOT/${side.name}/$name")
        // Un documento grande (un orario con molte note) passa come allegato: il limite di un documento è 100 KB.
        if (bytes.size <= INLINE_LIMIT) request.data = bytes else request.putAsset(ASSET, Asset.createFromBytes(bytes))
        runCatching { data.putDataItem(request.setUrgent()).result() }
    }

    override suspend fun documents(): List<ByteArray> {
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).authority("*").path("/$ROOT/${side.other.name}/").build()
        val buffer = runCatching { data.getDataItems(uri, DataClient.FILTER_PREFIX).result() }.getOrNull() ?: return emptyList()
        val items = try {
            buffer.map { it.freeze() }
        } finally {
            buffer.release()
        }
        // Prima gli orari, poi lo stato.
        return items.sortedBy { it.uri.path?.endsWith("/state") == true }.mapNotNull { read(it) }
    }

    suspend fun read(item: DataItem): ByteArray? {
        item.data?.let { return it }
        val asset = item.assets[ASSET] ?: return null
        val response = runCatching { data.getFdForAsset(asset).result() }.getOrNull() ?: return null
        return withContext(Dispatchers.IO) { runCatching { response.inputStream?.use { it.readBytes() } }.getOrNull() }
    }

    override suspend fun send(bytes: ByteArray): Boolean {
        val messages = Wearable.getMessageClient(context)
        // Uno alla volta: basta che arrivi a un dispositivo.
        return nodes(CapabilityClient.FILTER_REACHABLE).map { messages.sendMessage(it.id, "/$ROOT/${side.name}/$MESSAGE", bytes).result() != null }.any { it }
    }

    companion object {
        private const val ROOT = "bcw"
        private const val MESSAGE = "message"
        private const val ASSET = "p"
        private const val INLINE_LIMIT = 90_000

        fun capability(side: CompanionSide) = "bcw_${side.name}"

        /** Il collegamento dell'app, per il servizio qui sotto (lo imposta l'applicazione all'avvio del processo). */
        var link: CompanionLink? = null
    }
}

/** La risposta di Google Play Services, o `null` se fallisce o non arriva in 15 secondi. */
private suspend fun <T> Task<T>.result(): T? {
    val answer = CompletableDeferred<T?>()
    addOnCompleteListener { answer.complete(if (it.isSuccessful) it.result else null) }
    return withTimeoutOrNull(15_000) { answer.await() }
}

/**
 * Riceve documenti e messaggi dell'altro dispositivo, anche con l'app chiusa (il sistema avvia il processo). Li
 * passa a `CompanionLink` sul thread principale.
 */
class CompanionListenerService : WearableListenerService() {
    private fun isFromOtherSide(link: CompanionLink, path: String?) = path?.startsWith("/bcw/${link.side.other.name}/") == true

    override fun onDataChanged(events: DataEventBuffer) {
        val link = WearableTransport.link ?: return
        val items = events.filter { it.type == DataEvent.TYPE_CHANGED && isFromOtherSide(link, it.dataItem.uri.path) }.map { it.dataItem.freeze() }
        if (items.isEmpty()) return
        val transport = WearableTransport(applicationContext, link.side)
        link.scope.launch { for (item in items) transport.read(item)?.let { link.receive(it) } }
    }

    override fun onMessageReceived(event: MessageEvent) {
        val link = WearableTransport.link ?: return
        if (!isFromOtherSide(link, event.path)) return
        val bytes = event.data
        link.scope.launch { link.receive(bytes) }
    }

    override fun onCapabilityChanged(info: CapabilityInfo) {
        val link = WearableTransport.link ?: return
        link.scope.launch { link.refresh() }
    }
}
