package com.bcw.classeviva.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * BCW+ con Google Play Billing: un prodotto una tantum, non consumabile (`PRODUCT_ID`), da creare nella Play
 * Console (docs/play-store.md). BCW non ha un server per gli acquisti: lo stato è quello che dice il Play
 * Store per l'account Google del telefono.
 *
 * Ogni acquisto va confermato a Google (`acknowledgePurchase`) entro tre giorni, altrimenti viene
 * rimborsato: succede appena arriva e, se non riesce, a ogni controllo successivo (`PlusStore.refresh`).
 */
class PlayBilling(context: Context, private val onOwnership: (PlusOwnership) -> Unit) : PlusBilling {
    companion object {
        /** Identificativo del prodotto nella Play Console: una volta creato non si può più cambiare. */
        const val PRODUCT_ID = "bcw_plus"

        private const val TAG = "BCWPlus"

        /** Oltre questo tempo il Play Store si considera assente (pagamento escluso: lì decide l'utente). */
        private const val TIMEOUT_MS = 20_000L
        private const val OFFLINE = "Google Play non risponde. Controlla la connessione e riprova."
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val connecting = Mutex()

    /** La schermata di pagamento aperta, in attesa della risposta. */
    private var flow: CompletableDeferred<PlusStore.PurchaseResult>? = null

    /** Risposta della schermata di pagamento, o un acquisto arrivato da fuori mentre BCW è aperta. */
    private val listener = PurchasesUpdatedListener { result, purchases ->
        scope.launch {
            val waiting = flow
            flow = null
            val outcome = outcome(result, purchases.orEmpty())
            Log.i(TAG, "Acquisto: ${describe(result)}, $outcome")
            if (outcome == PlusStore.PurchaseResult.Purchased) {
                onOwnership(PlusOwnership(true, purchases.orEmpty().plus(Purchase.PurchaseState.PURCHASED)?.purchaseTime ?: 0))
            }
            waiting?.complete(outcome)
        }
    }

    /**
     * Senza `enableAutoServiceReconnection`: con quella `isReady` è sempre vero, e dove gli acquisti non sono
     * disponibili (nessun account Google) la libreria riprova da sé e risponde "scollegato" invece del motivo.
     * A ricollegarsi pensa `connect`, prima di ogni chiamata.
     */
    private val client = BillingClient.newBuilder(context)
        .setListener(listener)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    // MARK: Acquisti

    override suspend fun ownership(): PlusOwnership? = purchases()?.let(::ownership)

    /** Gli acquisti dell'account Google del telefono, o `null` se il Play Store non risponde. */
    private suspend fun purchases(): List<Purchase>? {
        if (connect().responseCode != BillingResponseCode.OK) return null
        val answer = CompletableDeferred<List<Purchase>?>()
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { result, purchases ->
            if (result.responseCode != BillingResponseCode.OK) Log.w(TAG, "Acquisti non letti: ${describe(result)}")
            answer.complete(purchases.takeIf { result.responseCode == BillingResponseCode.OK })
        }
        return answer.orNull()
    }

    private fun List<Purchase>.plus(state: Int): Purchase? =
        firstOrNull { purchase -> purchase.purchaseState == state && purchase.productsList.any { it.productId == PRODUCT_ID } }

    /** BCW+ tra gli acquisti: vale solo se è pagata. Se Google non ha ancora la conferma, gliela si dà. */
    private fun ownership(purchases: List<Purchase>): PlusOwnership {
        val purchase = purchases.plus(Purchase.PurchaseState.PURCHASED) ?: return PlusOwnership(false)
        if (!purchase.isAcknowledged) scope.launch { acknowledge(purchase) }
        return PlusOwnership(true, purchase.purchaseTime)
    }

    private suspend fun acknowledge(purchase: Purchase) {
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
        for (attempt in 0 until 3) {
            if (attempt > 0) delay(2_000L * attempt)
            if (connect().responseCode != BillingResponseCode.OK) continue
            val answer = CompletableDeferred<BillingResult>()
            client.acknowledgePurchase(params) { answer.complete(it) }
            val result = answer.orNull() ?: continue
            if (result.responseCode == BillingResponseCode.OK) return
            Log.w(TAG, "Acquisto non confermato: ${describe(result)}")
        }
    }

    // MARK: Prodotto

    override suspend fun price(): String? =
        if (connect().responseCode != BillingResponseCode.OK) null else product().second?.offer?.formattedPrice

    /**
     * Il prodotto com'è adesso (non si tiene da parte: uno vecchio può far fallire il pagamento), con la
     * risposta del Play Store: senza prodotto dice se manca la rete o se il prodotto non c'è.
     */
    private suspend fun product(): Pair<BillingResult, ProductDetails?> {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID).setProductType(BillingClient.ProductType.INAPP).build()
        val answer = CompletableDeferred<Pair<BillingResult, ProductDetails?>>()
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()) { result, details ->
            val found = details.productDetailsList.firstOrNull()
            if (found == null) Log.w(TAG, "Prodotto $PRODUCT_ID non trovato: ${describe(result)}")
            answer.complete(result to found)
        }
        return answer.orNull() ?: (noAnswer() to null)
    }

    /** L'offerta da proporre: la più conveniente tra quelle d'acquisto (niente noleggi né preordini). */
    private val ProductDetails.offer: ProductDetails.OneTimePurchaseOfferDetails?
        get() = oneTimePurchaseOfferDetailsList.orEmpty()
            .filter { it.rentalDetails == null && it.preorderDetails == null }
            .minByOrNull { it.priceAmountMicros } ?: oneTimePurchaseOfferDetails

    // MARK: Pagamento

    override suspend fun purchase(activity: Activity): PlusStore.PurchaseResult {
        val connection = connect()
        if (connection.responseCode != BillingResponseCode.OK) return outcome(connection, emptyList())
        val (found, product) = product()
        if (product == null) {
            return if (found.responseCode != BillingResponseCode.OK) outcome(found, emptyList())
            else PlusStore.PurchaseResult.Failed("BCW+ non è disponibile sul Play Store in questo momento. Riprova più tardi.")
        }
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product)
            .apply { product.offer?.offerToken?.let(::setOfferToken) }.build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build()
        val waiting = CompletableDeferred<PlusStore.PurchaseResult>()
        flow = waiting
        try {
            // Va chiamata dal thread principale. Se non parte, l'errore arriva qui (e anche all'ascoltatore).
            val launched = withContext(Dispatchers.Main.immediate) { client.launchBillingFlow(activity, params) }
            if (launched.responseCode != BillingResponseCode.OK) return outcome(launched, emptyList())
            return waiting.await()
        } finally {
            if (flow === waiting) flow = null
        }
    }

    private suspend fun outcome(result: BillingResult, purchases: List<Purchase>): PlusStore.PurchaseResult = when (result.responseCode) {
        BillingResponseCode.OK -> outcome(purchases) ?: PlusStore.PurchaseResult.Cancelled
        BillingResponseCode.USER_CANCELED -> PlusStore.PurchaseResult.Cancelled
        // Già acquistata (per esempio su un altro telefono) o con un pagamento in attesa: si rilegge.
        BillingResponseCode.ITEM_ALREADY_OWNED ->
            purchases()?.let { outcome(it) } ?: PlusStore.PurchaseResult.Failed("BCW+ risulta già acquistata: riprova con \"Ripristina acquisti\" tra qualche minuto.")
        BillingResponseCode.BILLING_UNAVAILABLE, BillingResponseCode.FEATURE_NOT_SUPPORTED ->
            PlusStore.PurchaseResult.Failed("Gli acquisti non sono disponibili: apri il Play Store e controlla di aver fatto l'accesso con il tuo account Google.")
        BillingResponseCode.NETWORK_ERROR, BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.SERVICE_UNAVAILABLE ->
            PlusStore.PurchaseResult.Failed(OFFLINE)
        else -> PlusStore.PurchaseResult.Failed("L'acquisto non è riuscito. Riprova più tardi.")
    }

    private fun outcome(purchases: List<Purchase>): PlusStore.PurchaseResult? = when {
        purchases.plus(Purchase.PurchaseState.PURCHASED) != null -> {
            // Conferma a Google anche quando la risposta arriva da qui.
            ownership(purchases)
            PlusStore.PurchaseResult.Purchased
        }
        purchases.plus(Purchase.PurchaseState.PENDING) != null -> PlusStore.PurchaseResult.Pending
        else -> null
    }

    // MARK: Codici

    /**
     * I codici promozionali si riscattano nel Play Store; tornando in BCW `PlusStore.refresh` trova
     * l'acquisto. (Si possono usare anche nella schermata di pagamento, tra i metodi di pagamento.)
     */
    override suspend fun redeemCode(activity: Activity): Boolean {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/redeem"))
        return runCatching { activity.startActivity(Intent(link).setPackage("com.android.vending")) }
            .recoverCatching { activity.startActivity(link) }.isSuccess
    }

    // MARK: Collegamento

    /** Il collegamento con il Play Store, rifatto se è caduto. */
    private suspend fun connect(): BillingResult = connecting.withLock {
        if (client.isReady) return BillingResult.newBuilder().setResponseCode(BillingResponseCode.OK).build()
        val answer = CompletableDeferred<BillingResult>()
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingResponseCode.OK) Log.w(TAG, "Play Store non collegato: ${describe(result)}")
                answer.complete(result)
            }

            override fun onBillingServiceDisconnected() = Unit
        })
        answer.orNull() ?: noAnswer()
    }

    /** Senza risposta in tempo il Play Store si considera assente. */
    private fun noAnswer(): BillingResult =
        BillingResult.newBuilder().setResponseCode(BillingResponseCode.SERVICE_UNAVAILABLE).setDebugMessage("Nessuna risposta").build()

    /** La risposta del Play Store, o `null` se non arriva in tempo. */
    private suspend fun <T> CompletableDeferred<T>.orNull(): T? = withTimeoutOrNull(TIMEOUT_MS) { await() }

    private fun describe(result: BillingResult) = "codice ${result.responseCode} ${result.debugMessage}"
}
