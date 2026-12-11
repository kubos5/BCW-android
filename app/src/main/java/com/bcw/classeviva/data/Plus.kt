package com.bcw.classeviva.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Le build di BCW per Android, come su iOS (`BuildVariant`):
 * - GitHub, l'unica che esiste oggi: tutto sbloccato, con l'avviso delle nuove versioni su GitHub;
 * - Play Store, in arrivo: orario, widget e notifica "Lezione in corso" con BCW+ (acquisto unico),
 *   niente avviso delle nuove versioni (le installa il Play Store).
 *
 * Finché la build del Play Store non c'è, BCW+ resta inutilizzata (richiesta dell'utente, 4.1): la si
 * vede solo dal menu di debug, che fa sembrare la build GitHub quella del Play Store
 * (`DebugOverrides.plus`).
 */
enum class BuildVariant(val title: String) {
    github("GitHub"),
    playStore("Play Store");

    companion object {
        /** La build compilata, senza le prove del menu di debug. */
        val compiled: BuildVariant = github

        /** La build in uso: nella build GitHub il menu di debug può farla sembrare quella del Play Store. */
        val current: BuildVariant get() = if (DebugOverrides.simulatesPlayStore) playStore else compiled

        val isPlayStore: Boolean get() = current == playStore
    }
}

/** Aspetto dell'immagine profilo in Tu con BCW+ (Impostazioni › Generale › BCW+, come su iOS 4.1). */
enum class PlusAvatarStyle(val title: String) {
    /** L'emblema: contorno ondulato, cerchio esterno e le scritte "BCW+" e "SBLOCCATO". */
    emblem("Emblema"),

    /** Solo il contorno ondulato attorno all'avatar. */
    outline("Contorno"),

    /** L'avatar senza decorazioni. */
    plain("Semplice");

    companion object {
        fun of(value: String): PlusAvatarStyle = entries.firstOrNull { it.name == value } ?: emblem
    }
}

/**
 * BCW+ (come `PlusStore` di iOS): l'acquisto unico che nella build del Play Store sblocca la scheda
 * Orario (con la notifica "Lezione in corso") e i widget. Nella build GitHub è tutto sbloccato.
 *
 * Su Android non c'è ancora Google Play Billing: lo stato viene dal menu di debug, dove acquisto,
 * ripristino e codici riescono dopo un secondo e cambiano solo la prova (`DebugOverrides.plus`). Tutto ciò
 * che dipende dall'acquisto legge `isUnlocked`, che è stato di Compose.
 */
object PlusStore {
    /** Il prezzo di listino, come su iOS. */
    const val fallbackPrice = "2,99 €"

    /** Acquisto fatto (solo nella build del Play Store simulata). */
    val isPurchased: Boolean get() = DebugOverrides.plus == DebugOverrides.PlusState.playStoreUnlocked

    /** Orario, widget e notifica "Lezione in corso" sono disponibili. */
    val isUnlocked: Boolean get() = !BuildVariant.isPlayStore || isPurchased

    /** Ha acquistato BCW+ (solo nella build del Play Store: in quella GitHub è tutto sbloccato senza acquisto). */
    val isSupporter: Boolean get() = BuildVariant.isPlayStore && isPurchased

    /** Prezzo nella valuta dell'utente: per ora quello di listino. */
    val price: String get() = fallbackPrice

    /** La schermata dell'acquisto è aperta (`PlusPaywall`, in `Root`). */
    var isPaywallPresented by mutableStateOf(false)

    /** La schermata si apre direttamente sul grazie (BCW+ arrivata da fuori, per esempio con un codice). */
    var opensOnThanks by mutableStateOf(false)

    var isPurchasing by mutableStateOf(false)
        private set
    var isRestoring by mutableStateOf(false)
        private set

    /** Il grazie da mostrare appena si può: BCW+ è arrivata senza il pulsante della schermata (un codice). */
    var pendingThanks by mutableStateOf(false)

    sealed interface PurchaseResult {
        data object Purchased : PurchaseResult
        data object Cancelled : PurchaseResult
        data class Failed(val message: String) : PurchaseResult
    }

    /** Apre la schermata dell'acquisto (banner delle Impostazioni, scheda Orario, introduzione, widget). */
    fun presentPaywall() {
        if (!BuildVariant.isPlayStore || isPurchased) return
        opensOnThanks = false
        isPaywallPresented = true
    }

    /** Menu di debug: apre la schermata di BCW+ (o il grazie) in qualsiasi stato, anche nella build GitHub. */
    fun debugPresentPaywall(thanks: Boolean) {
        opensOnThanks = thanks
        isPaywallPresented = true
    }

    /** L'acquisto: con la build del Play Store simulata riesce dopo un secondo. */
    suspend fun purchase(): PurchaseResult {
        if (isPurchasing) return PurchaseResult.Cancelled
        if (!DebugOverrides.simulatesPlayStore) return PurchaseResult.Failed("BCW+ non è ancora sul Play Store: in questa build è già tutto sbloccato.")
        isPurchasing = true
        try {
            delay(1_000)
            setPurchased(true)
            return PurchaseResult.Purchased
        } finally {
            isPurchasing = false
        }
    }

    /** "Ripristina acquisti": vero se BCW+ c'è. */
    suspend fun restore(): Boolean {
        isRestoring = true
        try {
            delay(1_000)
            return isPurchased
        } finally {
            isRestoring = false
        }
    }

    /** "Riscatta un codice": con la build del Play Store simulata BCW+ arriva dopo un secondo, con il grazie. */
    suspend fun redeemCode(): Boolean {
        if (!DebugOverrides.simulatesPlayStore) return false
        delay(1_000)
        val was = isPurchased
        setPurchased(true)
        if (!was && !isPaywallPresented) pendingThanks = true
        return true
    }

    private fun setPurchased(purchased: Boolean) {
        if (!DebugOverrides.simulatesPlayStore) return
        DebugOverrides.plus = if (purchased) DebugOverrides.PlusState.playStoreUnlocked else DebugOverrides.PlusState.playStoreLocked
    }
}
