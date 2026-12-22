package com.bcw.classeviva.ui

import android.content.pm.PackageManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.PlayBilling
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SimulatedBilling
import com.bcw.classeviva.data.SimulatedBilling.Outcome
import com.bcw.classeviva.data.UpdateCenter
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.WidgetKind
import com.bcw.classeviva.widget.WidgetPreview
import com.bcw.classeviva.widget.WidgetSnapshot
import kotlinx.coroutines.launch
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * La build del Play Store con Robolectric: cosa è bloccato senza BCW+, l'acquisto, il grazie, i codici e i
 * rimborsi. Google Play in Robolectric non c'è: al suo posto il negozio finto (`SimulatedBilling`). Gli
 * screenshot sono `play-…` in `app/build/screenshots`.
 */
class PlayStoreUiTest : AppUiHarness() {
    private lateinit var billing: SimulatedBilling

    @Before
    fun fakeStore() {
        rule.runOnUiThread { useStore(Outcome.success) }
    }

    private fun useStore(outcome: Outcome) {
        PlusStore.init(rule.activity) { onOwnership ->
            SimulatedBilling(onOwnership, outcome).also { billing = it }
        }
    }

    private val unlock get() = "Sblocca per ${PlusStore.price}"

    private fun shows(value: String, substring: Boolean = false) =
        rule.onAllNodesWithText(value, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun tab(name: String): SemanticsNodeInteraction = rule.onAllNodes(hasText(name) and hasClickAction()).onLast()

    private fun openTab(name: String) {
        tab(name).performClick()
        settle()
    }

    private fun openSettings() {
        openTab("Tu")
        clickDescription("Impostazioni")
        settle()
    }

    private fun buy() {
        click(unlock)
        waitFor("acquisto finito") { !PlusStore.isPurchasing }
    }

    /** È davvero la build del Play Store: niente menu di debug, niente avviso delle versioni nuove. */
    @Test
    fun variant() {
        check(BuildVariant.compiled == BuildVariant.playStore && BuildVariant.isPlayStore)
        check(!DebugOverrides.isAvailable && !DebugOverrides.menuVisible)
        startDemo()
        openSettings()
        check(!shows("Debug")) { "Il menu di debug si vede" }
        click("Generale")
        waitForText("Sicurezza")
        scrollTo("Versione")
        repeat(9) {
            text("Versione").performClick()
            settle(150)
        }
        shot("play-version")
        check(!DebugOverrides.menuVisible) { "I 7 tocchi su Versione aprono il menu di debug" }
        check(!shows("Build GitHub")) { "C'è la sezione della build GitHub" }
        back()
        check(!shows("Debug")) { "Il menu di debug si vede dopo i tocchi" }
        // Le novità le installa il Play Store: BCW non le propone.
        val offered = kotlinx.coroutines.runBlocking { UpdateCenter(rule.activity).automaticCheck(alertsOn = true) }
        check(offered == null) { "La build del Play Store propone un aggiornamento da GitHub" }
        @Suppress("DEPRECATION")
        val permissions = rule.activity.packageManager.getPackageInfo(rule.activity.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        check("com.android.vending.BILLING" in permissions) { "Manca il permesso per gli acquisti" }
        check("android.permission.REQUEST_INSTALL_PACKAGES" !in permissions) { "C'è il permesso di installare app, vietato qui" }
    }

    /** Dal blocco all'acquisto: Orario, widget e lezione in corso si aprono da soli, il resto è sempre libero. */
    @Test
    fun purchase() {
        startDemo()
        check(!PlusStore.isUnlocked)
        check(!LiveUpdates.isAvailable(model)) { "La lezione in corso parte senza BCW+" }
        check(widgetData().locked) { "I widget non sono bloccati" }
        openTab("Voti")
        waitForText("Media generale")
        // I voti stanno sotto media, andamento e previsione.
        scrollTo(hasText("Matematica", substring = true), "i voti senza BCW+")
        openSettings()
        waitForText("Acquista BCW+")
        shot("play-banner-buy")
        back()
        openTab("Orario")
        waitForText("L'orario richiede BCW+")
        shot("play-timetable-locked")
        click("Scopri BCW+")
        waitForText(unlock)
        widgetsSettle()
        shot("play-paywall")
        buy()
        waitForText("Grazie!")
        settle(2000)
        shot("play-thanks")
        check(PlusStore.isPurchased && PlusStore.isUnlocked)
        check(LiveUpdates.isAvailable(model)) { "La lezione in corso resta bloccata" }
        check(!widgetData().locked) { "I widget restano bloccati" }
        click("Inizia")
        settle()
        check(!PlusStore.isPaywallPresented) { "La schermata non si chiude" }
        check(!shows("L'orario richiede BCW+")) { "L'orario resta bloccato" }
        shot("play-timetable-unlocked")
        openSettings()
        waitFor("banner del grazie") { shows("Grazie per il supporto", substring = true) }
        shot("play-banner-thanks")

        // Al riavvio lo stato è quello salvato, anche senza rete.
        rule.runOnUiThread { useStore(Outcome.offline) }
        check(PlusStore.isPurchased) { "BCW+ non resta attiva dopo il riavvio" }
        refresh()
        check(PlusStore.isPurchased) { "Senza rete BCW+ si perde" }
        // Rimborsata: al controllo successivo tutto torna bloccato.
        rule.runOnUiThread { useStore(Outcome.refunded) }
        refresh()
        check(!PlusStore.isPurchased) { "Dopo un rimborso BCW+ resta attiva" }
        back()
        openTab("Orario")
        waitForText("L'orario richiede BCW+")
    }

    /** I dati che riceverebbero i widget adesso. */
    private fun widgetData(): WidgetSnapshot = rule.runOnUiThread {
        val settings = ThemeSettings.from(model.preferences)
        WidgetSnapshot.from(model, bcwColors(rule.activity, settings, dark = false), bcwColors(rule.activity, settings, dark = true))
    }

    private fun refresh() {
        val job = model.scope.launch { PlusStore.refresh() }
        waitFor("controllo degli acquisti") { job.isCompleted }
    }

    /** Pagamento da approvare, negozio che non risponde, niente da ripristinare; poi BCW+ arriva da sola. */
    @Test
    @Config(qualifiers = "+night")
    fun pendingOfflineRestore() {
        startDemo()
        rule.runOnUiThread { useStore(Outcome.pending); PlusStore.presentPaywall() }
        waitForText(unlock)
        widgetsSettle()
        buy()
        waitForText("Acquisto in attesa di approvazione: BCW+ si attiverà da sola appena confermato.")
        check(!PlusStore.isPurchased) { "Un pagamento in attesa sblocca BCW+" }
        shot("play-paywall-pending")

        billing.outcome = Outcome.offline
        buy()
        waitForText("Google Play non risponde. Controlla la connessione e riprova.")
        shot("play-paywall-offline")

        billing.outcome = Outcome.refunded
        click("Ripristina acquisti")
        waitForText("Nessun acquisto di BCW+ trovato su questo account Google.")
        shot("play-paywall-restore")

        // Il pagamento viene approvato con la schermata aperta: il grazie al posto dell'offerta.
        rule.runOnUiThread { billing.arrive() }
        waitForText("Grazie!")
        settle(2000)
        shot("play-thanks-dark")
    }

    /**
     * Il vero `PlayBilling` dove gli acquisti non ci sono (in Robolectric, o su un telefono senza un account
     * Google): il motivo giusto, niente sblocco né attese infinite.
     */
    @Test
    fun withoutPlayStore() {
        startDemo()
        rule.runOnUiThread {
            PlusStore.init(rule.activity) { PlayBilling(rule.activity, it) }
            PlusStore.presentPaywall()
        }
        waitForText(unlock)
        buy()
        shot("play-paywall-no-play-store")
        waitForText("Gli acquisti non sono disponibili: apri il Play Store e controlla di aver fatto l'accesso con il tuo account Google.")
        click("Ripristina acquisti")
        waitForText("Google Play non risponde. Controlla la connessione e di aver fatto l'accesso nel Play Store.")
        check(!PlusStore.isPurchased && !PlusStore.isPurchasing && !PlusStore.isRestoring)
    }

    /** Un codice riscattato nel Play Store: tornando in BCW il grazie si apre da solo, una volta. */
    @Test
    fun arrivesFromOutside() {
        startDemo()
        rule.runOnUiThread { billing.arrive() }
        waitForText("Grazie!")
        settle(2000)
        click("Inizia")
        settle()
        check(!PlusStore.isPaywallPresented && !PlusStore.pendingThanks) { "Il grazie non si chiude" }
        rule.runOnUiThread { billing.arrive() }
        settle()
        check(!PlusStore.isPaywallPresented) { "Il grazie si ripete" }
    }

    /** Impostazioni › Orario senza BCW+: restano attivi l'invito e "Mostra la scheda Orario", il resto è spento. */
    @Test
    fun timetableSettings() {
        startDemo()
        openSettings()
        click("Orario")
        waitForText("Mostra la scheda Orario")
        settle()
        shot("play-settings-timetable-locked")
        check(shows("L'orario richiede BCW+"))
        check(!shows("Card dell'evento in corso")) { "Le opzioni bloccate si leggono con TalkBack" }
        // Un tocco in mezzo alle opzioni spente non cambia niente.
        val before = model.preferences.timetableShowsTests to model.preferences.timetableShowsNowCard
        val list = rule.onAllNodes(hasScrollToIndexAction()).onLast()
        for (step in 5..8) {
            list.performTouchInput { click(Offset(width * 0.85f, height * step / 10f)) }
            settle(300)
        }
        check(before == model.preferences.timetableShowsTests to model.preferences.timetableShowsNowCard) { "Le opzioni bloccate si toccano" }
        check(shows("L'orario richiede BCW+")) { "Un tocco sulle opzioni bloccate apre un'altra pagina" }
        rule.runOnUiThread { billing.arrive(); PlusStore.presentThanks() }
        settle()
        rule.runOnUiThread { PlusStore.isPaywallPresented = false }
        settle()
        waitForText("Card dell'evento in corso")
        shot("play-settings-timetable-unlocked")
    }

    /** Funzioni intelligenti senza BCW+: le regole sono di tutti, i modelli hanno il lucchetto e il tocco apre BCW+. */
    @Test
    fun engines() {
        startDemo()
        openSettings()
        scrollTo("Funzioni intelligenti")
        click("Funzioni intelligenti")
        settle()
        scrollTo("Servizio con la tua chiave")
        shot("play-settings-engine-locked")
        for (row in listOf("Sul telefono", "Servizio con la tua chiave")) {
            click(row)
            settle()
            check(PlusStore.isPaywallPresented) { "$row non apre BCW+" }
            check(model.smart.effective == EngineKind.rules) { "$row si sceglie senza BCW+" }
            rule.runOnUiThread { PlusStore.isPaywallPresented = false }
            settle()
        }
        // Le funzioni con le regole restano accese.
        check(model.preferences.smartSummary && model.preferences.smartSearch && model.preferences.smartNotices)
        // Con BCW+ il motore si sceglie; un rimborso riporta alle regole senza dimenticare la scelta.
        rule.runOnUiThread { billing.arrive(); PlusStore.isPaywallPresented = false }
        settle()
        rule.runOnUiThread { model.smart.choose(EngineKind.device) }
        settle()
        check(model.smart.effective == EngineKind.device)
        shot("play-settings-engine-unlocked")
        rule.runOnUiThread { useStore(Outcome.refunded) }
        refresh()
        check(model.smart.effective == EngineKind.rules) { "Dopo un rimborso il modello resta acceso" }
        check(model.smart.chosen == EngineKind.device)
    }

    /** I widget bloccati come li mostra il launcher: un lucchetto e il prezzo, il tocco apre BCW+. */
    @Test
    fun lockedWidgets() {
        for (kind in WidgetKind.entries) widgetSheet("play-widget-locked-${kind.name}", kind, WidgetPreview(WidgetSnapshot(signedIn = true, now = Dates.now(), locked = true)), dark = kind.ordinal % 2 == 1)
    }
}
