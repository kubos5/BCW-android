package com.bcw.classeviva.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.companion.CompanionDebugState
import com.bcw.classeviva.data.companion.NowScene
import kotlinx.coroutines.delay

/**
 * Le prove del menu di debug (Impostazioni › Debug, come su iOS 4.1, `DebugOverrides`).
 *
 * Cambiano come l'app si mostra, non i dati: niente arriva a Classeviva o al server BCW. Restano
 * salvate (`bcw.debug`) solo quelle che servono anche ai widget o dopo un riavvio (BCW+ e lezione in
 * corso nei widget); le altre valgono finché l'app resta aperta, così una rete "spenta" o un'ora finta
 * non restano per sbaglio. Sono stato di Compose: le schermate che le leggono si aggiornano da sole.
 *
 * Solo nella build GitHub: in quella del Play Store al suo posto c'è un oggetto vuoto (`src/playStore`).
 */
object DebugOverrides {
    /** Il menu di debug c'è in questa build? */
    const val isAvailable = true

    /** BCW+ come nella build del Play Store (senza Google Play: acquisto, ripristino e codici riescono subito). */
    enum class PlusState(val title: String) {
        /** Quello vero della build: GitHub, tutto sbloccato. */
        automatic("Build GitHub"),
        playStoreLocked("Play Store, senza BCW+"),
        playStoreUnlocked("Play Store, con BCW+"),
    }

    /** BCW Companion: cosa mostra la pagina Adesso (evento vero o finto). Solo finché l'app resta aperta. */
    var scene by mutableStateOf(NowScene.automatic)

    /** Rete simulata per le richieste a Classeviva (anche nella demo). */
    enum class Network(val title: String) {
        normal("Normale"),
        slow("Lenta (3 s)"),
        offline("Senza rete"),
    }

    private const val MENU_VISIBLE = "debug.menuVisible"
    private const val PLUS = "debug.plus"
    private const val WIDGET_NOW_LESSON = "debug.widgetNowLesson"
    private const val DEMO_PARENT = "debug.demoParent"

    private var store: SharedPreferences? = null

    /** All'avvio del processo (`BCWApplication`), prima di widget, notifiche e interfaccia. */
    fun init(context: Context) {
        // Una volta per processo (nelle prove una per ogni applicazione nuova: si riparte dai valori salvati).
        val prefs = context.getSharedPreferences("bcw.debug", Context.MODE_PRIVATE)
        store = prefs
        menuVisibleState = prefs.getBoolean(MENU_VISIBLE, false)
        plusState = prefs.getString(PLUS, null)?.let { runCatching { PlusState.valueOf(it) }.getOrNull() } ?: PlusState.automatic
        widgetNowLessonState = prefs.getBoolean(WIDGET_NOW_LESSON, false)
        demoParentState = prefs.getBoolean(DEMO_PARENT, false)
        // Accende soltanto: il file `demo-parent` delle build di prova (letto da `AppModel`) resta valido.
        if (demoParentState) DemoTransport.parentDemo = true
        nowMinute = null
        network = Network.normal
        scene = NowScene.automatic
    }

    private var menuVisibleState by mutableStateOf(false)
    private var plusState by mutableStateOf(PlusState.automatic)
    private var widgetNowLessonState by mutableStateOf(false)
    private var demoParentState by mutableStateOf(false)

    /**
     * La voce Debug nelle Impostazioni (richiesta dell'utente, 4.1): di serie nascosta. Si mostra da
     * Impostazioni › Generale › Build GitHub o, se quella voce non c'è (BCW+ simulata come nella build
     * del Play Store), toccando 7 volte "Versione" in Impostazioni › Generale › Informazioni.
     */
    var menuVisible: Boolean
        get() = menuVisibleState
        set(value) {
            menuVisibleState = value
            store?.edit()?.putBoolean(MENU_VISIBLE, value)?.apply()
        }

    var plus: PlusState
        get() = plusState
        set(value) {
            if (plusState == value) return
            plusState = value
            store?.edit()?.putString(PLUS, value.name)?.apply()
            // Widget e lezione in corso seguono la prova, come dopo un acquisto vero.
            PlusStore.onChange()
        }

    /** L'acquisto simulato, o `null` senza la build del Play Store simulata (vale quello vero). */
    val purchased: Boolean?
        get() = when (plus) {
            PlusState.automatic -> null
            PlusState.playStoreLocked -> false
            PlusState.playStoreUnlocked -> true
        }

    /** Con la build del Play Store simulata l'acquisto finto cambia solo la prova (`true`: ci ha pensato lei). */
    fun setPurchased(value: Boolean): Boolean {
        if (!simulatesPlayStore) return false
        plusState = if (value) PlusState.playStoreUnlocked else PlusState.playStoreLocked
        store?.edit()?.putString(PLUS, plusState.name)?.apply()
        return true
    }

    /** I widget mostrano la prima lezione di oggi come iniziata da 20 minuti. */
    var widgetNowLesson: Boolean
        get() = widgetNowLessonState
        set(value) {
            widgetNowLessonState = value
            store?.edit()?.putBoolean(WIDGET_NOW_LESSON, value)?.apply()
        }

    /**
     * La demo come account genitore (4.1.2, richiesta dell'utente), per provare le giustificazioni online
     * di assenze, ritardi e uscite: tessera da genitore e assenze da giustificare. Resta salvata. Chi la
     * cambia riapre la demo, se è aperta (`AppModel.restartDemo`).
     */
    var demoParent: Boolean
        get() = demoParentState
        set(value) {
            demoParentState = value
            DemoTransport.parentDemo = value
            store?.edit()?.putBoolean(DEMO_PARENT, value)?.apply()
        }

    /**
     * L'orario fa come se fosse questo minuto del giorno (evento in corso, card "Adesso", linea dell'ora).
     * Solo finché l'app resta aperta; i widget veri usano l'ora vera.
     */
    var nowMinute by mutableStateOf<Int?>(null)

    var network by mutableStateOf(Network.normal)

    /** L'app si comporta come la build del Play Store. */
    val simulatesPlayStore: Boolean get() = plus != PlusState.automatic

    /** Qualche prova è attiva (per l'avviso in cima al menu). */
    val isActive: Boolean
        get() = plus != PlusState.automatic || widgetNowLesson || nowMinute != null || network != Network.normal || demoParent ||
            scene != NowScene.automatic

    /** Toglie tutte le prove (la demo da genitore torna studente alla prossima apertura della demo). */
    fun reset() {
        plus = PlusState.automatic
        widgetNowLesson = false
        if (demoParent) demoParent = false
        nowMinute = null
        network = Network.normal
        scene = NowScene.automatic
    }

    /** BCW Companion: le prove attive, come le vede il menu di debug del telefono. */
    val companionState: CompanionDebugState
        get() = CompanionDebugState(menuVisible, plus.name, scene, network.name, widgetNowLesson, nowMinute)

    /** BCW Companion: le prove scelte dal menu di debug del telefono. */
    fun applyCompanionState(state: CompanionDebugState) {
        state.menuVisible?.let { menuVisible = it }
        plus = PlusState.entries.firstOrNull { it.name == state.plus } ?: PlusState.automatic
        network = Network.entries.firstOrNull { it.name == state.network } ?: Network.normal
        widgetNowLesson = state.widgetNowLesson
        scene = state.scene
        nowMinute = state.clockMinute
    }

    /** Prima di ogni richiesta a Classeviva (trasporto vero e demo): attesa o errore di rete. */
    suspend fun simulateNetwork() {
        when (network) {
            Network.normal -> Unit
            Network.slow -> delay(3_000)
            Network.offline -> throw APIError.Offline("Nessuna connessione a Internet.")
        }
    }
}
