package com.bcw.classeviva.data

import android.app.Activity
import kotlinx.coroutines.delay

/**
 * Un negozio finto per BCW+ (come `-BCWPlusSimulate` di iOS): acquisto, ripristino e codici rispondono dopo
 * un secondo e non esce niente dal telefono. Lo usano la build GitHub, quando il menu di debug la fa
 * sembrare quella del Play Store, le prove automatiche e la debug del Play Store con il file `plus-simulate`
 * nei dati dell'app (il contenuto è uno degli `Outcome`; vuoto: l'acquisto riesce).
 */
class SimulatedBilling(private val onOwnership: (PlusOwnership) -> Unit, var outcome: Outcome = Outcome.success) : PlusBilling {
    enum class Outcome {
        success,

        /** Il pagamento resta da approvare. */
        pending,

        /** Il negozio non risponde. */
        offline,

        /** L'acquisto è stato rimborsato: il negozio non lo conosce più. */
        refunded,
    }

    var price: String? = PlusStore.fallbackPrice
    var delayMs = 1_000L

    override suspend fun ownership(): PlusOwnership? {
        delay(delayMs)
        return when (outcome) {
            Outcome.offline -> null
            Outcome.refunded -> PlusOwnership(false)
            else -> PlusOwnership(PlusStore.isPurchased)
        }
    }

    override suspend fun price(): String? = if (outcome == Outcome.offline) null else price

    override suspend fun purchase(activity: Activity): PlusStore.PurchaseResult {
        delay(delayMs)
        return when (outcome) {
            Outcome.pending -> PlusStore.PurchaseResult.Pending
            Outcome.offline -> PlusStore.PurchaseResult.Failed("Google Play non risponde. Controlla la connessione e riprova.")
            else -> PlusStore.PurchaseResult.Purchased
        }
    }

    override suspend fun redeemCode(activity: Activity): Boolean {
        if (outcome == Outcome.offline) return false
        delay(delayMs)
        arrive()
        return true
    }

    /** BCW+ arriva da fuori (un codice, un pagamento approvato). */
    fun arrive() = onOwnership(PlusOwnership(true, System.currentTimeMillis()))
}
