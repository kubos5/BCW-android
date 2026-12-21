package com.bcw.classeviva.data

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.core.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Le due build di BCW per Android, dalla stessa base di codice, come su iOS (`BuildVariant`):
 * - GitHub (variante `github`): tutto sbloccato, menu di debug, avviso e installazione delle nuove versioni;
 * - Play Store (variante `playStore`): orario, widget e notifica "Lezione in corso" con BCW+ (acquisto
 *   unico, `PlusStore`), niente avviso delle nuove versioni (le installa il Play Store).
 *
 * Ciò che c'è in una sola build sta in `src/github` e `src/playStore`.
 */
enum class BuildVariant(val title: String) {
    github("GitHub"),
    playStore("Play Store");

    companion object {
        /** La build compilata, senza le prove del menu di debug. */
        val compiled: BuildVariant = if (BuildConfig.PLAY_STORE) playStore else github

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

/** Cosa dice il negozio di BCW+: se è acquistata (pagata e non rimborsata) e da quando. */
data class PlusOwnership(val owned: Boolean, val purchasedAt: Long = 0)

/**
 * Il negozio che vende BCW+: Google Play nella build del Play Store (`PlayBilling`), uno finto nella build
 * GitHub (menu di debug) e nelle prove (`SimulatedBilling`). Lo crea `createPlusBilling` della variante.
 */
interface PlusBilling {
    /** Gli acquisti dell'utente, o `null` se il negozio non risponde (lo stato salvato resta com'è). */
    suspend fun ownership(): PlusOwnership?

    /** Il prezzo nella valuta dell'utente, o `null` se il negozio non risponde. */
    suspend fun price(): String?

    /** Mostra la schermata di pagamento e aspetta la risposta. */
    suspend fun purchase(activity: Activity): PlusStore.PurchaseResult

    /** Apre la schermata dei codici; BCW+ arriva poi come un acquisto fatto da fuori. `false` se non si apre. */
    suspend fun redeemCode(activity: Activity): Boolean
}

/**
 * BCW+ (come `PlusStore` di iOS): l'acquisto unico che nella build del Play Store sblocca la scheda
 * Orario (con la notifica "Lezione in corso") e i widget. Nella build GitHub è tutto sbloccato.
 *
 * Lo stato viene dal negozio (`PlusBilling`), richiesto ogni volta che BCW torna in primo piano e durante
 * l'aggiornamento in background (acquisti su un altro telefono, codici, pagamenti in attesa, rimborsi), ed è
 * tenuto anche nelle preferenze: senza rete, o quando si disegnano i widget con l'app chiusa, BCW sa già se è
 * sbloccata. Tutto ciò che dipende dall'acquisto legge `isUnlocked`, che è stato di Compose.
 */
object PlusStore {
    /** Il prezzo di listino in Italia, finché il Play Store non risponde. */
    const val fallbackPrice = "2,99 €"

    private const val PURCHASED = "plusPurchased"
    private const val PRICE = "plusPrice"
    private const val COMPANION = "plusCompanion"

    /** Il grazie da solo vale per un acquisto recente: uno vecchio (telefono nuovo) è un ripristino. */
    private const val THANKS_WINDOW_MS = 2 * 86_400_000L

    private var prefs: SharedPreferences? = null
    private var billing: PlusBilling? = null

    /** BCW+ è cambiata (acquisto, rimborso, prezzo): widget e notifica "Lezione in corso" vanno rifatti. */
    var onChange: () -> Unit = {}

    /** L'acquisto come lo dice il Play Store (e le preferenze all'avvio). */
    private var purchased by mutableStateOf(false)
    private var storePrice by mutableStateOf<String?>(null)

    /** Acquisto fatto e non rimborsato (nella build GitHub, quello finto del menu di debug). */
    val isPurchased: Boolean get() = DebugOverrides.purchased ?: purchased

    /** BCW Companion: BCW+ è sbloccata sul telefono (lo dice `CompanionLink`), quindi vale anche sull'orologio. */
    private var companionUnlocked by mutableStateOf(false)

    /** Orario, widget, notifica "Lezione in corso" e BCW Companion sono disponibili. */
    val isUnlocked: Boolean get() = !BuildVariant.isPlayStore || isPurchased || (companionUnlocked && DebugOverrides.purchased == null)

    fun updateCompanionUnlocked(value: Boolean) {
        if (companionUnlocked == value) return
        companionUnlocked = value
        prefs?.edit()?.putBoolean(COMPANION, value)?.apply()
        onChange()
    }

    /** Ha acquistato BCW+ (solo nella build del Play Store: in quella GitHub è tutto sbloccato senza acquisto). */
    val isSupporter: Boolean get() = BuildVariant.isPlayStore && isPurchased

    /** Prezzo nella valuta dell'utente (o quello di listino finché il Play Store non risponde). */
    val price: String get() = storePrice ?: fallbackPrice

    /** La schermata dell'acquisto è aperta (`PlusPaywall`, in `Root`). */
    var isPaywallPresented by mutableStateOf(false)

    /** La schermata si apre direttamente sul grazie (BCW+ arrivata da fuori, per esempio con un codice). */
    var opensOnThanks by mutableStateOf(false)

    var isPurchasing by mutableStateOf(false)
        private set
    var isRestoring by mutableStateOf(false)
        private set

    /** Il grazie da mostrare appena si può (`Root`): BCW+ è arrivata senza il pulsante della schermata. */
    var pendingThanks by mutableStateOf(false)
        private set

    sealed interface PurchaseResult {
        data object Purchased : PurchaseResult

        /** Da completare o da approvare (contanti, "Chiedi di acquistare"): BCW+ arriva quando il pagamento riesce. */
        data object Pending : PurchaseResult
        data object Cancelled : PurchaseResult
        data class Failed(val message: String) : PurchaseResult
    }

    enum class RestoreResult { found, notFound, unavailable }

    /** Un acquisto e un controllo non si sovrappongono: un controllo partito prima potrebbe dire "non acquistata" dopo. */
    private var access = Mutex()

    /**
     * All'avvio del processo (`BCWApplication`), anche in background: lo stato salvato, senza chiamare il
     * negozio. Il negozio (`store`, che riceve come avvisare di un acquisto) si cambia solo nelle prove.
     */
    fun init(context: Context, store: ((PlusOwnership) -> Unit) -> PlusBilling = { createPlusBilling(context.applicationContext, it) }) {
        val saved = context.getSharedPreferences("bcw.plus", Context.MODE_PRIVATE)
        prefs = saved
        billing = store(::received)
        access = Mutex()
        purchased = saved.getBoolean(PURCHASED, false)
        storePrice = saved.getString(PRICE, null)
        companionUnlocked = saved.getBoolean(COMPANION, false)
        isPaywallPresented = false
        opensOnThanks = false
        pendingThanks = false
        isPurchasing = false
        isRestoring = false
    }

    /** Apre la schermata dell'acquisto (banner delle Impostazioni, scheda Orario, introduzione, widget). */
    fun presentPaywall() {
        if (!BuildVariant.isPlayStore || isPurchased) return
        opensOnThanks = false
        isPaywallPresented = true
    }

    /** Mostra il grazie in attesa (`Root`, quando niente lo copre). */
    fun presentThanks() {
        if (!pendingThanks) return
        pendingThanks = false
        if (!isPurchased || isPaywallPresented) return
        opensOnThanks = true
        isPaywallPresented = true
    }

    /** Menu di debug: apre la schermata di BCW+ (o il grazie) in qualsiasi stato, anche nella build GitHub. */
    fun debugPresentPaywall(thanks: Boolean) {
        opensOnThanks = thanks
        isPaywallPresented = true
    }

    /** Chiede al negozio gli acquisti e il prezzo. Se non risponde resta lo stato salvato. */
    suspend fun refresh() {
        val store = billing
        if (store == null || !BuildVariant.isPlayStore) return
        access.withLock {
            store.ownership()?.let(::received)
            if (!isPurchased) loadPrice(store)
        }
    }

    private suspend fun loadPrice(store: PlusBilling) {
        val price = store.price()
        if (price == null || price == storePrice) return
        storePrice = price
        prefs?.edit()?.putString(PRICE, price)?.apply()
        // Senza BCW+ anche i widget mostrano il prezzo.
        onChange()
    }

    /** L'acquisto: la schermata di pagamento del Play Store e la sua risposta. */
    suspend fun purchase(activity: Activity): PurchaseResult {
        if (isPurchasing) return PurchaseResult.Cancelled
        val store = billing
        if (store == null || !BuildVariant.isPlayStore) return PurchaseResult.Failed("In questa build è già tutto sbloccato: non c'è niente da acquistare.")
        isPurchasing = true
        try {
            return access.withLock {
                store.purchase(activity).also { if (it == PurchaseResult.Purchased) updatePurchased(true) }
            }
        } finally {
            isPurchasing = false
        }
    }

    /** "Ripristina acquisti": dice se BCW+ c'è, o se il Play Store non risponde. */
    suspend fun restore(): RestoreResult {
        val store = billing ?: return RestoreResult.unavailable
        isRestoring = true
        try {
            return access.withLock {
                val ownership = store.ownership() ?: return@withLock RestoreResult.unavailable
                received(ownership)
                if (isPurchased) RestoreResult.found else RestoreResult.notFound
            }
        } finally {
            isRestoring = false
        }
    }

    /** "Riscatta un codice": la schermata del Play Store; tornando in BCW si ricontrollano gli acquisti. */
    suspend fun redeemCode(activity: Activity): Boolean {
        val store = billing
        if (store == null || !BuildVariant.isPlayStore) return false
        return store.redeemCode(activity)
    }

    /**
     * Cosa dice il negozio, quando lo si chiede o quando BCW+ arriva da fuori (un codice, un pagamento
     * approvato, un altro telefono). Se è appena arrivata senza il pulsante della schermata: il grazie.
     */
    private fun received(ownership: PlusOwnership) {
        val was = isPurchased
        updatePurchased(ownership.owned)
        // Con la schermata aperta il grazie lo mostra lei; "Ripristina acquisti" ha già il suo avviso.
        if (was || !isPurchased || isPurchasing || isRestoring || isPaywallPresented) return
        if (System.currentTimeMillis() - ownership.purchasedAt < THANKS_WINDOW_MS) pendingThanks = true
    }

    private fun updatePurchased(value: Boolean) {
        if (value == isPurchased) return
        // Build del Play Store simulata dal menu di debug: l'acquisto finto cambia la prova, non lo stato salvato.
        if (!DebugOverrides.setPurchased(value)) {
            purchased = value
            prefs?.edit()?.putBoolean(PURCHASED, value)?.apply()
        }
        if (!value) pendingThanks = false
        onChange()
    }
}
