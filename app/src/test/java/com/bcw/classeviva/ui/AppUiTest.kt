package com.bcw.classeviva.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.MainActivity
import com.bcw.classeviva.data.isAwaitingApproval
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * L'app vera (MainActivity) sulla JVM con Robolectric: introduzione, demo, schede e Orario in tutte
 * le modalità. Ogni passaggio salva uno screenshot in `app/build/screenshots` per controllarlo.
 * Le animazioni infinite (forme che ruotano, indicatori) non lasciano mai la UI "ferma": il tempo
 * avanza a mano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppUiTest {
    /** Nell'app WorkManager parte con androidx.startup, che Robolectric non avvia. */
    @get:Rule(order = 0)
    val workManager = object : ExternalResource() {
        override fun before() {
            // Resta inizializzato tra una prova e l'altra (stessa JVM).
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext(), Configuration.Builder().build())
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private val model get() = (rule.activity.application as BCWApplication).model

    /**
     * Niente avviso delle versioni nuove: il controllo vero di GitHub aprirebbe il suo foglio sopra le
     * schermate delle prove (parte quando si entra in un account, dopo questo).
     */
    @org.junit.Before
    fun noUpdateAlerts() {
        rule.runOnUiThread { model.preferences.set("updateAlerts", false) }
    }

    private fun settle(ms: Long = 1500) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /**
     * Disegna tutte le finestre (l'attività, i fogli, i menu) in un'immagine, nella loro posizione.
     * La cattura di Compose aspetterebbe un nuovo fotogramma, che con il tempo fermo non arriva.
     */
    private fun shot(name: String, wait: Long = 800) {
        if (wait > 0) settle(wait)
        save(capture(), name)
    }

    private fun save(bitmap: Bitmap, name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Quota di pixel "scritti" (testo, icone, forme scure) nella parte della pagina sopra la barra di
     * navigazione: serve a vedere se in un fotogramma il contenuto c'è o è sparito.
     */
    private fun ink(bitmap: Bitmap): Double {
        val top = bitmap.height * 3 / 100
        val bottom = bitmap.height * 85 / 100
        var dark = 0
        var total = 0
        for (y in top until bottom step 4) for (x in 0 until bitmap.width step 4) {
            val c = bitmap.getPixel(x, y)
            val l = (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000
            if (l < 160) dark++
            total++
        }
        return dark.toDouble() / total
    }

    @Suppress("UNCHECKED_CAST")
    private fun rootViews(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        val names = global.javaClass.getMethod("getViewRootNames").invoke(global) as Array<String>
        return names.mapNotNull { global.javaClass.getMethod("getRootView", String::class.java).invoke(global, it) as? View }
    }

    /**
     * Barre di sistema finte (in Robolectric sono alte 0): servono per vedere come si comportano
     * fogli e pagine con la barra di stato e quella di navigazione di un telefono vero.
     */
    private fun fakeSystemBars(topDp: Int = 40, bottomDp: Int = 24) {
        rule.runOnUiThread {
            val d = rule.activity.resources.displayMetrics.density
            val insets = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, (topDp * d).toInt(), 0, 0))
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, (bottomDp * d).toInt()))
                .build().toWindowInsets()!!
            for (view in rootViews()) view.dispatchApplyWindowInsets(insets)
        }
    }

    private fun capture(): Bitmap {
        val decor = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        rule.runOnUiThread {
            for (view in rootViews()) {
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                canvas.save()
                canvas.translate(location[0].toFloat(), location[1].toFloat())
                view.draw(canvas)
                canvas.restore()
            }
        }
        return bitmap
    }

    private fun text(value: String): SemanticsNodeInteraction = rule.onAllNodesWithText(value).onFirst()

    /** Aspetta una condizione (dati caricati in background). */
    private fun waitFor(what: String, seconds: Int = 20, condition: () -> Boolean) {
        repeat(seconds * 10) {
            if (condition()) return
            Thread.sleep(50)
            settle(100)
        }
        error("Non è successo: $what")
    }

    /** Aspetta che compaia un testo (la generazione dell'orario, un foglio che si apre). */
    private fun waitForText(value: String, seconds: Int = 20) {
        repeat(seconds * 10) {
            if (rule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(50)
            settle(100)
        }
        error("«$value» non è comparso")
    }

    /** Apre il menu del pulsante +: le voci entrano nell'albero dell'accessibilità quando l'animazione le posiziona. */
    private fun openFabMenu() {
        clickDescription("Aggiungi o modifica")
        waitForText("Genera dalle lezioni")
    }

    /** Tocca un pulsante con questa descrizione, aspettando che ci sia. */
    private fun clickDescription(value: String) {
        waitFor("pulsante «$value»") { rule.onAllNodesWithContentDescription(value).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription(value).onFirst().performClick()
        settle()
    }

    private fun click(value: String) {
        waitForText(value)
        text(value).performClick()
        settle()
    }

    @Test
    fun onboardingSteps() {
        settle(3000)
        shot("onboarding-01-welcome")
        click("Inizia")
        shot("onboarding-02-colors")
        waitForText("Verde")
        text("Verde").performClick()
        settle(350)
        shot("onboarding-02a-reveal", wait = 0)
        settle(1500)
        shot("onboarding-02b-colors-chosen")
        click("Continua")
        shot("onboarding-03-appearance")
        click("Continua")
        shot("onboarding-05-dashboard")
        click("Calendario")
        click("Continua")
        shot("onboarding-06-features")
        check(rule.onAllNodesWithText("Forme e movimento").fetchSemanticsNodes().isEmpty()) { "C'è ancora «Forme e movimento»" }
        click("Continua")
        // 4.1: le notifiche hanno un passaggio tutto loro, con l'anteprima.
        waitForText("Non perderti le cose importanti")
        shot("onboarding-06b-notifications")
        click("Scegli le novità")
        waitForText("Nascondi i dettagli")
        shot("onboarding-06c-news-sheet")
        click("Nascondi i dettagli")
        settle()
        check(model.preferences.notificationsHideDetails) { "«Nascondi i dettagli» non si è acceso" }
        shot("onboarding-06d-news-sheet-private")
        clickDescription("Chiudi")
        settle()
        shot("onboarding-06e-notifications-private")
        model.preferences.set("notificationsHideDetails", false)
        click("Continua")
        shot("onboarding-07-classeviva")
        click("Prova la demo")
        settle(3000)
        shot("onboarding-08-bcw")
        // 4.1: "Crea un account BCW" con le funzioni che girano attorno alla nuvola; toccando la card si
        // passa alla funzione dopo e l'alternanza si ferma.
        check(rule.onAllNodesWithText("Crea un account BCW").fetchSemanticsNodes().size >= 2) { "Manca il titolo «Crea un account BCW»" }
        check(rule.onAllNodesWithText("Vuoi un account BCW?").fetchSemanticsNodes().isEmpty()) { "C'è ancora «Vuoi un account BCW?»" }
        check(rule.onAllNodesWithText("Tocca le icone per saperne di più").fetchSemanticsNodes().isNotEmpty()) { "Manca la card delle funzioni" }
        val shown = com.bcw.classeviva.ui.screens.onboarding.BCWFeature.entries.first { rule.onAllNodesWithText(it.title).fetchSemanticsNodes().isNotEmpty() }
        click(shown.title)
        settle(800)
        shot("onboarding-08b-bcw-next")
        check(rule.onAllNodesWithText(shown.next.title).fetchSemanticsNodes().isNotEmpty()) { "Toccando la card non si passa alla funzione dopo" }
        click("No, grazie")
        shot("onboarding-09-timetable")
        click("Crea l'anteprima")
        waitForText("Applica l'orario")
        shot("onboarding-10-preview")
        click("Applica l'orario")
        shot("onboarding-11-done")
        click("Apri BCW")
        settle(2000)
        shot("onboarding-12-app")
        check(!model.timetable.isEmpty) { "L'orario dell'introduzione non è stato applicato" }
    }

    /** La schermata di accesso riapre l'introduzione (3.3.1, come la versione web). */
    @Test
    fun loginIntroLink() {
        settle(3000)
        skipIntro()
        settle(200)
        shot("login-01")
        check(rule.onAllNodesWithText("Rivedi l'introduzione").fetchSemanticsNodes().isNotEmpty()) { "Manca «Rivedi l'introduzione» nell'accesso" }
        click("Rivedi l'introduzione")
        settle(2000)
        shot("login-02-intro")
        check(rule.onAllNodesWithText("Inizia").fetchSemanticsNodes().isNotEmpty()) { "L'introduzione non si è riaperta" }
        skipIntro()
        settle(500)
        check(rule.onAllNodesWithText("Rivedi l'introduzione").fetchSemanticsNodes().isNotEmpty()) { "Dopo l'introduzione non si torna all'accesso" }
    }

    /** 4.1: "Salta" chiede conferma; "Annulla" resta nell'introduzione. */
    @Test
    fun onboardingSkipConfirmation() {
        settle(3000)
        click("Salta introduzione")
        waitForText("Saltare l'introduzione?")
        shot("onboarding-skip-dialog")
        click("Annulla")
        settle()
        check(rule.onAllNodesWithText("Inizia").fetchSemanticsNodes().isNotEmpty()) { "«Annulla» ha chiuso l'introduzione" }
        click("Salta introduzione")
        waitForText("Saltare l'introduzione?")
        click("Salta")
        settle(1500)
        check(rule.onAllNodesWithText("Rivedi l'introduzione").fetchSemanticsNodes().isNotEmpty()) { "Dopo «Salta» non si arriva all'accesso" }
    }

    /** 4.1: "Sei già dentro" con più account (finti, solo l'aspetto) e con l'account BCW. */
    @Test
    fun onboardingSignedIn() {
        com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.accounts = com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.sampleAccounts(3)
        com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.bcwUser = "giulia.b"
        try {
            settle(3000)
            click("Inizia")
            text("Verde").performClick()
            settle(1800)
            repeat(4) { click("Continua") }
            waitForText("Non perderti le cose importanti")
            click("Continua")
            waitForText("Sei già dentro")
            shot("onboarding-signedin-01-accounts")
            click("Esci da Classeviva…")
            settle()
            shot("onboarding-signedin-02-exiting")
            rule.onAllNodesWithText("Esci").onFirst().performClick()
            settle()
            shot("onboarding-signedin-03-one-less")
            click("Annulla")
            settle()
            click("Continua")
            waitForText("Account BCW")
            shot("onboarding-signedin-04-bcw")
        } finally {
            com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.reset()
        }
    }

    /** 4.1: un solo account in "Sei già dentro" (card grande). */
    @Test
    fun onboardingSignedInOne() {
        com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.accounts = com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.sampleAccounts(1)
        try {
            settle(3000)
            click("Inizia")
            text("Viola").performClick()
            settle(1800)
            repeat(5) { click("Continua") }
            waitForText("Sei già dentro")
            shot("onboarding-signedin-05-one")
        } finally {
            com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.reset()
        }
    }

    /** 4.1: "Hai bisogno di aiuto?" sotto l'errore dell'accesso. */
    @Test
    fun loginErrorHelp() {
        com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.loginError = "Nome utente o password non validi." to com.bcw.classeviva.ui.components.SupportTopic.credentials
        try {
            settle(3000)
            skipIntro()
            // Il modulo dell'accesso c'era già sotto l'introduzione: si ricrea cambiando modo.
            click("Account BCW")
            click("Classeviva")
            waitForText("Hai bisogno di aiuto?")
            shot("login-error-help")
        } finally {
            com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.reset()
        }
    }

    /** 4.1: rivedendo l'introduzione il colore di prima ha un contorno e "Continua" lo tiene. */
    @Test
    fun onboardingReplayColors() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Generale")
        waitForText("Sicurezza")
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(5)
        settle()
        click("Rivedi l'introduzione")
        settle(2500)
        click("Inizia")
        waitFor("il colore di prima con il bordo", seconds = 5) {
            rule.onAllNodesWithText("Quello con il bordo è il colore che hai ora.", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        shot("onboarding-replay-colors")
        click("Continua")
        settle(2000)
        shot("onboarding-replay-after-colors")
        check(!rule.activity.isFinishing)
    }

    /** 4.1: rivedendo l'introduzione con un accesso fatto, "Salta" chiude subito, senza conferma. */
    @Test
    fun onboardingReplaySkip() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Generale")
        waitForText("Sicurezza")
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(5)
        settle()
        click("Rivedi l'introduzione")
        settle(2500)
        click("Inizia")
        settle()
        click("Salta")
        settle(1500)
        check(rule.onAllNodesWithText("Saltare l'introduzione?").fetchSemanticsNodes().isEmpty()) { "«Salta» chiede ancora conferma rivedendo l'introduzione" }
        check(rule.onAllNodesWithText("Inizia").fetchSemanticsNodes().isEmpty() && rule.onAllNodesWithText("Continua").fetchSemanticsNodes().isEmpty()) { "L'introduzione non si è chiusa" }
        shot("onboarding-replay-skip")
    }

    /** 4.1: Impostazioni › Notifiche (novità in alto, privacy) e la sottopagina Promemoria con l'anteprima. */
    @Test
    fun settingsNotifications() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Notifiche")
        waitForText("Le notifiche arrivano in ritardo?")
        shot("settings-notifications")
        click("Nascondi i dettagli")
        settle()
        check(model.preferences.notificationsHideDetails)
        click("Promemoria")
        waitForText("Promemoria compiti e verifiche")
        shot("settings-reminders-private")
        model.preferences.set("notificationsHideDetails", false)
        settle()
        shot("settings-reminders")
    }

    /** 4.1: giustificazioni online con la demo come account genitore. */
    @Test
    fun parentJustification() {
        com.bcw.classeviva.data.DemoTransport.parentDemo = true
        try {
            startDemo()
            waitFor("tessera da genitore") { model.isParentAccount }
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            click("Ritardi")
            waitForText("Giustifica")
            settle(1000)
            shot("justify-01-absences")
            rule.onAllNodesWithText("Giustifica").onFirst().performClick()
            waitForText("Motivazione")
            settle(1000)
            shot("justify-02-sheet")
            rule.onAllNodesWithText("Motivo").onFirst().performClick()
            settle()
            // La voce del menu (anche le assenze giustificate sotto hanno «Motivi di salute»).
            rule.onNode(hasText("Motivi di salute") and hasClickAction()).performClick()
            settle()
            rule.onAllNodesWithText("Motivazione").onFirst().performTextInput("Visita medica")
            settle()
            shot("justify-03-filled")
            click("Invia")
            // La pillola può essere nella forma breve («In appr.»): conta lo stato dell'evento.
            waitFor("evento in approvazione") { model.absences.any { it.isAwaitingApproval } }
            settle(1500)
            shot("justify-04-awaiting")
        } finally {
            com.bcw.classeviva.data.DemoTransport.parentDemo = false
        }
    }

    /** 4.1: un orario di Class Timetable aperto da un'altra app ("Apri con BCW"), con un intervallo. */
    @Test
    fun classTimetableImport() {
        startDemo()
        val file = File(rule.activity.cacheDir, "Orario 2B.timetable")
        file.writeBytes(java.util.Base64.getDecoder().decode(CLASS_TIMETABLE_SAMPLE))
        rule.runOnUiThread { model.openedFile = android.net.Uri.fromFile(file) }
        waitForText("Class Timetable")
        settle(1500)
        shot("ct-01-sheet")
        click("Aggiungi intervallo")
        settle(1500)
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
        shot("ct-02-break")
        click("Importa")
        waitFor("orario importato") { model.timetable.timetable.entries.size > 30 }
        check(model.timetable.timetable.entries.count { !it.isBreak } == 30) { "Lezioni importate sbagliate" }
        check(model.timetable.timetable.entries.any { it.isBreak }) { "L'intervallo non è stato importato" }
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle(1500)
        val day = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == 1 }
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day")) }
        settle(1500)
        shot("ct-03-timetable")
    }

    /**
     * Note di rilascio con l'aspetto di iOS e del web: "Note di rilascio" e "Cerca aggiornamenti" da
     * Impostazioni › Generale, con le release lette da un file (solo nelle build di prova).
     */
    @Test
    fun releaseNotesSheet() {
        val installed = com.bcw.classeviva.data.versionParts(com.bcw.classeviva.BuildConfig.VERSION_NAME).joinToString(".")
        fun release(tag: String, date: String, body: String) = kotlinx.serialization.json.buildJsonObject {
            put("tag_name", kotlinx.serialization.json.JsonPrimitive(tag))
            put("body", kotlinx.serialization.json.JsonPrimitive(body))
            put("html_url", kotlinx.serialization.json.JsonPrimitive("https://github.com/kubos5/BCW-android/releases/tag/$tag"))
            put("published_at", kotlinx.serialization.json.JsonPrimitive(date))
            put("draft", kotlinx.serialization.json.JsonPrimitive(false))
            put("prerelease", kotlinx.serialization.json.JsonPrimitive(false))
            put("assets", kotlinx.serialization.json.JsonArray(emptyList()))
        }
        val notes = """
            # BCW v$installed

            Aggiornamento alla **$installed**: BCW per Android si allinea a [BCW per iPhone e iPad](https://github.com/kubos5/BCW) (`v$installed`).

            > BCW non è affiliata a Gruppo Spaggiari Parma S.p.A.

            ## Cosa cambia

            **Notifiche**
            - «Nascondi i dettagli»: le notifiche dicono solo cosa c'è di nuovo
            - I promemoria in una pagina tutta loro, con l'anteprima

            **Orario**
            - Importazione da *Class Timetable*, con i colori e gli intervalli
              - Anche aprendo il file da un'altra app

            ### Installazione
            1. Scarica l'APK qui sotto
            2. Installalo sopra la versione di prima

            Aiuto: https://bcw.kubos5.com/support.
        """.trimIndent()
        val json = kotlinx.serialization.json.JsonArray(listOf(
            release("v9.9", "2026-12-20T10:00:00Z", "# BCW v9.9\n\nUna versione di prova più recente.\n\n- Con una voce\n- E un'altra"),
            release("v$installed", "2026-11-29T18:00:00Z", notes),
        ))
        val file = File(rule.activity.cacheDir, "releases.json").apply { writeText(json.toString()) }
        File(rule.activity.filesDir, "update-endpoint.txt").writeText(file.toURI().toString())
        try {
            startDemo()
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            clickDescription("Impostazioni")
            settle()
            click("Generale")
            waitForText("Sicurezza")
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(3)
            settle()
            click("Note di rilascio")
            waitForText("Novità di BCW $installed")
            settle(1500)
            shot("release-notes")
            click("Continua")
            settle(1000)
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(2)
            settle()
            click("Cerca aggiornamenti")
            waitForText("È disponibile BCW 9.9")
            settle(1500)
            shot("release-update")
        } finally {
            File(rule.activity.filesDir, "update-endpoint.txt").delete()
        }
    }

    @Test
    @Config(qualifiers = "+night")
    fun releaseNotesDark() {
        val installed = com.bcw.classeviva.data.versionParts(com.bcw.classeviva.BuildConfig.VERSION_NAME).joinToString(".")
        val body = "# BCW v$installed\n\nAggiornamento alla **$installed** (`v$installed`).\n\n> BCW non è affiliata a Gruppo Spaggiari Parma S.p.A.\n\n## Cosa cambia\n\n**Introduzione**\n- Nuovo passaggio delle notifiche\n- «Sei già dentro» per gli account\n\n[Pagina su GitHub](https://github.com/kubos5/BCW-android)"
        fun release(tag: String, date: String, text: String) = kotlinx.serialization.json.buildJsonObject {
            put("tag_name", kotlinx.serialization.json.JsonPrimitive(tag))
            put("body", kotlinx.serialization.json.JsonPrimitive(text))
            put("html_url", kotlinx.serialization.json.JsonPrimitive("https://github.com/kubos5/BCW-android"))
            put("published_at", kotlinx.serialization.json.JsonPrimitive(date))
            put("draft", kotlinx.serialization.json.JsonPrimitive(false))
            put("prerelease", kotlinx.serialization.json.JsonPrimitive(false))
            put("assets", kotlinx.serialization.json.JsonArray(emptyList()))
        }
        val json = kotlinx.serialization.json.JsonArray(listOf(
            release("v9.9", "2026-12-20T10:00:00Z", "# BCW v9.9\n\nUna versione di prova più recente.\n\n## Cosa cambia\n\n**Orario**\n- Con una voce\n- E un'altra"),
            release("v$installed", "2026-11-29T18:00:00Z", body),
        ))
        val file = File(rule.activity.cacheDir, "releases.json").apply { writeText(json.toString()) }
        File(rule.activity.filesDir, "update-endpoint.txt").writeText(file.toURI().toString())
        try {
            startDemo()
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            clickDescription("Impostazioni")
            settle()
            click("Generale")
            waitForText("Sicurezza")
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(3)
            settle()
            click("Note di rilascio")
            waitForText("Novità di BCW $installed")
            settle(1500)
            shot("release-notes-dark")
            click("Continua")
            settle(1000)
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(2)
            settle()
            click("Cerca aggiornamenti")
            waitForText("È disponibile BCW 9.9")
            settle(1500)
            shot("release-update-dark")
        } finally {
            File(rule.activity.filesDir, "update-endpoint.txt").delete()
        }
    }

    /** Impostazioni > Generale > Su GitHub: tre versioni, backend e autore in gruppi separati (3.3.1). */
    @Test
    fun settingsGithubGroups() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Generale")
        waitForText("Sicurezza")
        settle()
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(5)
        settle()
        shot("settings-github")
        for (title in listOf("BCW", "BCW-web", "BCW-android", "BCW-api", "kubos5")) {
            check(rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()) { "Manca «$title» in Su GitHub" }
        }
    }

    /** Impostazioni: banner di BCW per Android (come "Build GitHub" di iOS 4.0), si nasconde e si rimostra da Generale. */
    @Test
    fun settingsPlusBanner() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        waitForText("Le funzioni BCW+ sono automaticamente sbloccate su Android")
        shot("settings-plus-banner")
        clickDescription("Nascondi il banner")
        settle()
        check(rule.onAllNodesWithText("Le funzioni BCW+ sono automaticamente sbloccate su Android").fetchSemanticsNodes().isEmpty()) { "Il banner non si nasconde" }
        check(!model.preferences.showsPlusBanner)
        shot("settings-plus-banner-hidden")
        click("Generale")
        waitForText("Sicurezza")
        settle()
        check(rule.onAllNodesWithText("Ported by").fetchSemanticsNodes().isEmpty()) { "C'è ancora «Ported by»" }
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(4)
        settle()
        shot("settings-plus-toggle")
        click("Mostra il banner nelle Impostazioni")
        settle()
        check(model.preferences.showsPlusBanner) { "L'interruttore non rimostra il banner" }
    }

    /** "Salta introduzione" e la conferma del dialogo (4.1). */
    private fun skipIntro() {
        click("Salta introduzione")
        waitForText("Saltare l'introduzione?")
        click("Salta")
        settle(1000)
    }

    /** Salta l'introduzione e apre la demo. */
    private fun startDemo() {
        settle(3000)
        skipIntro()
        click("Prova la demo")
        // I compiti del modulo Compiti arrivano da homeworks/index e compaiono nell'agenda comune.
        waitFor("dati della demo") {
            model.grades.isNotEmpty() && model.agenda.isNotEmpty() && model.notices.isNotEmpty() &&
                model.agenda.any { it.isFromHomeworkModule }
        }
        settle(1000)
    }

    /**
     * Cambio di scheda fotogramma per fotogramma: la scheda che esce non deve sparire e poi
     * riapparire (era il "flickering": per 1-4 fotogrammi la pagina spariva, poi tornava e sfumava).
     * Salva i fotogrammi in `tabswitch-NN`.
     */
    @Test
    fun tabSwitchFrames() {
        startDemo()
        settle(1500)
        for ((from, to) in listOf("Dashboard" to "Voti", "Voti" to "Tu", "Tu" to "Orario")) {
            val ink0 = ink(capture())
            rule.mainClock.autoAdvance = false
            rule.onNode(hasText(to) and hasClickAction()).performClick()
            val inks = mutableListOf<Double>()
            repeat(24) { i ->
                rule.mainClock.advanceTimeByFrame()
                val frame = capture()
                inks += ink(frame)
                if (i < 14) save(frame, "tabswitch-$from-$to-%02d".format(i))
            }
            println("$from → $to: prima ${"%.4f".format(ink0)}, fotogrammi ${inks.joinToString { "%.4f".format(it) }}")
            // Nel primo fotogramma la scheda di prima c'è ancora quasi tutta (sfuma in 90 ms).
            check(inks[0] > ink0 * 0.5) { "$from → $to: la scheda di prima è sparita di colpo (${inks[0]} contro $ink0)" }
            // Mentre sfuma non torna più scura: niente sparizione seguita da una ricomparsa.
            for (i in 1 until 5) check(inks[i] <= inks[i - 1] + ink0 * 0.05) { "$from → $to: la scheda di prima è ricomparsa al fotogramma $i: $inks" }
            settle(1500)
        }
        // Pagine di una scheda (asse condiviso): Tu › Impostazioni e ritorno.
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle(1500)
        for (step in listOf("avanti", "indietro")) {
            val ink0 = ink(capture())
            rule.mainClock.autoAdvance = false
            if (step == "avanti") rule.onAllNodesWithContentDescription("Impostazioni").onFirst().performClick()
            else rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            val inks = mutableListOf<Double>()
            repeat(24) { i ->
                rule.mainClock.advanceTimeByFrame()
                val frame = capture()
                inks += ink(frame)
                if (i < 14) save(frame, "pageswitch-$step-%02d".format(i))
            }
            println("Pagina $step: prima ${"%.4f".format(ink0)}, fotogrammi ${inks.joinToString { "%.4f".format(it) }}")
            check(inks[0] > ink0 * 0.5) { "Pagina $step: la pagina di prima è sparita di colpo" }
            settle(1500)
        }
        // Gesto "indietro" predittivo da Tu › Impostazioni, rilasciato a metà: niente velo scuro che
        // si vede attraverso le pagine mentre sfumano.
        rule.onAllNodesWithContentDescription("Impostazioni").onFirst().performClick()
        settle(1500)
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.mainClock.autoAdvance = false
        // Prima un gesto annullato: si resta nelle Impostazioni, intere.
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 800f, 0f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
        for (step in 1..6) {
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(step * 20f, 800f, step * 0.08f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
            rule.mainClock.advanceTimeByFrame()
        }
        rule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        settle(1500)
        save(capture(), "backgesture-cancelled")
        check(rule.onAllNodesWithText("Generale").fetchSemanticsNodes().isNotEmpty()) { "Il gesto annullato ha chiuso le Impostazioni" }
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 800f, 0f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
        for (step in 1..10) {
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(step * 20f, 800f, step * 0.06f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
            rule.mainClock.advanceTimeByFrame()
        }
        save(capture(), "backgesture-held")
        rule.runOnUiThread { dispatcher.onBackPressed() }
        val darks = mutableListOf<Double>()
        repeat(30) { i ->
            rule.mainClock.advanceTimeByFrame()
            val frame = capture()
            darks += darkness(frame)
            if (i < 20) save(frame, "backgesture-%02d".format(i))
        }
        println("Gesto indietro, luminosità media: ${darks.joinToString { "%.1f".format(it) }}")
        // Niente "buco" chiaro: la pagina sotto non sparisce per poi ricomparire.
        val base = darks.last()
        check(darks.all { it < base + 6 }) { "Al rilascio del gesto lo schermo si svuota: $darks" }
        settle(1500)
        check(rule.onAllNodesWithText("Gestisci account").fetchSemanticsNodes().isNotEmpty()) { "Il gesto completato non è tornato a Tu" }
        save(capture(), "backgesture-done")
    }

    /** Luminosità media della parte alta della pagina (0 nero, 255 bianco). */
    private fun darkness(bitmap: Bitmap): Double {
        var sum = 0L
        var n = 0
        for (y in bitmap.height / 10 until bitmap.height * 8 / 10 step 8) for (x in 0 until bitmap.width step 8) {
            val c = bitmap.getPixel(x, y)
            sum += (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000
            n++
        }
        return sum.toDouble() / n
    }

    @Test
    fun demoTabs() {
        startDemo()
        shot("demo-01-dashboard")
        // Il giorno segue il dito: a metà trascinamento è spostato, lasciando cambia.
        val list = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        list.performTouchInput {
            down(center)
            moveBy(Offset(-60f, 0f))
            moveBy(Offset(-240f, 0f))
        }
        settle(100)
        shot("demo-01b-swipe-held", wait = 0)
        list.performTouchInput {
            moveBy(Offset(-300f, 0f))
            up()
        }
        settle(150)
        shot("demo-01c-swipe-release", wait = 0)
        // La Dashboard parte da domani: dopo uno scorrimento in avanti il giorno è quello dopo.
        val dayAfterSwipe = Fmt.weekdayLong(Dates.today().plusDays(2))
        waitForText(dayAfterSwipe)
        shot("demo-01d-swipe-done")
        list.performTouchInput {
            down(center)
            moveBy(Offset(60f, 0f))
            moveBy(Offset(60f, 0f))
            up()
        }
        settle()
        check(rule.onAllNodesWithText(dayAfterSwipe).fetchSemanticsNodes().isNotEmpty()) { "Uno scorrimento corto non deve cambiare giorno" }
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle()
        shot("demo-02-grades")
        click("E se prendessi…")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(2)
        settle()
        shot("demo-02c-whatif")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        settle()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle(120)
        shot("demo-03-nav-transition", wait = 0)
        settle()
        shot("demo-03-you")
        // Un nuovo tocco su Tu non deve far richiudere le pagine aperte dopo.
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        rule.onAllNodesWithText("comunicazioni da leggere", substring = true).onFirst().performClick()
        waitForText("Cerca nelle comunicazioni")
        settle(1500)
        check(rule.onAllNodesWithText("Cerca nelle comunicazioni").fetchSemanticsNodes().isNotEmpty()) { "La bacheca si è richiusa" }
        shot("demo-03b-noticeboard")
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        click("Ritardi")
        waitForText("Assenze e ritardi")
        settle(1500)
        check(rule.onAllNodesWithText("Assenze e ritardi").fetchSemanticsNodes().isNotEmpty()) { "Assenze e ritardi si è richiusa" }
        shot("demo-03e-absences")
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        clickDescription("Impostazioni")
        shot("demo-03c-settings")
        click("Aspetto")
        shot("demo-03d-appearance")
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        rule.activity.onBackPressedDispatcher.onBackPressed()
        settle()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        shot("demo-04-timetable-empty")
    }

    @Test
    fun timetableFlows() {
        startDemo()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        // Genera dalle lezioni con il menu del pulsante +.
        openFabMenu()
        shot("tt-01-fab-menu")
        // Il velo copre anche la barra di navigazione: toccarla chiude il menu senza cambiare scheda.
        // Il tocco finisce dopo un giro del thread principale: prima di far avanzare l'orologio va atteso.
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        rule.waitForIdle()
        settle()
        check(rule.onAllNodesWithText("Genera dalle lezioni").fetchSemanticsNodes().isEmpty()) { "Il menu non si è chiuso toccando la barra" }
        shot("tt-01b-fab-closed")
        // Anche un tocco sul velo in cima alla pagina lo chiude.
        openFabMenu()
        rule.onRoot().performTouchInput { click(Offset(width / 2f, height * 0.2f)) }
        rule.waitForIdle()
        settle()
        check(rule.onAllNodesWithText("Genera dalle lezioni").fetchSemanticsNodes().isEmpty()) { "Il menu non si è chiuso toccando il velo" }
        openFabMenu()
        click("Genera dalle lezioni")
        shot("tt-02-generator")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        shot("tt-03-draft")
        click("Applica")
        settle()
        shot("tt-04-list")
        check(!model.timetable.isEmpty) { "La bozza non è stata applicata" }
        // Vista Giorno e modifica.
        clickDescription("Vista Giorno")
        shot("tt-05-day")
        openFabMenu()
        shot("tt-05b-day-fab")
        click("Modifica orario")
        shot("tt-06-edit")
        clickDescription("Sposta gli orari")
        waitForText("TUTTI I GIORNI")
        shot("tt-07-shift")
        clickDescription("Chiudi")
        click("Fine")
        clickDescription("Vista Lista")
        // Dettaglio ed editor di una lezione.
        val lesson = model.timetable.timetable.entries.first { !it.isBreak }
        val day = (0L..6L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == lesson.weekday }
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day")) }
        settle()
        shot("tt-08-list-day")
        // Nei gruppi di ore uguali ogni ora è un pulsante con la sua descrizione (il titolo è uno solo).
        rule.onAllNodes((hasText(lesson.displayTitle, substring = true) or hasContentDescription(lesson.displayTitle, substring = true)) and hasClickAction()).onFirst().performClick()
        settle()
        shot("tt-09-detail")
        clickDescription("Modifica")
        shot("tt-10-editor")
        rule.onNodeWithText("Colore").performClick()
        settle()
        shot("tt-11-color")
    }

    /**
     * Collegamenti (iOS 4.1): `bcw://orario?giorno=…&evento=…` apre l'Orario sul giorno e il dettaglio
     * dell'evento, `bcw://app` non cambia scheda, "Mostra in Dashboard" e "Mostra in Orario" portano lo
     * stesso giorno nell'altra scheda.
     */
    @Test
    fun links() {
        startDemo()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        openFabMenu()
        click("Genera dalle lezioni")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        click("Applica")
        settle()
        val lesson = model.timetable.timetable.entries.first { !it.isBreak }
        val day = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == lesson.weekday }
        // Dalla Dashboard: l'Orario sul giorno, poi il dettaglio della lezione.
        rule.onNode(hasText("Dashboard") and hasClickAction()).performClick()
        settle()
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day&evento=${lesson.id}")) }
        waitFor("dettaglio dell'evento") { rule.onAllNodesWithContentDescription("Modifica").fetchSemanticsNodes().isNotEmpty() }
        check(model.openedLink == null) { "Il collegamento all'Orario non è stato consumato" }
        shot("link-01-event-detail")
        clickDescription("Chiudi")
        // `bcw://app` apre BCW e basta.
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://app")) }
        settle()
        check(model.openedLink == null) { "bcw://app non va ignorato" }
        // "Mostra in Dashboard" dalle opzioni dell'orario: la Dashboard sullo stesso giorno.
        clickDescription("Opzioni dell'orario")
        shot("link-02-timetable-menu")
        click("Mostra in Dashboard")
        val fmt = com.bcw.classeviva.util.Fmt
        waitFor("giorno nella Dashboard") {
            listOf(fmt.longDay(day), fmt.dayMonthYear(day)).any { rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() } &&
                rule.onAllNodesWithContentDescription("Vista e filtri").fetchSemanticsNodes().isNotEmpty()
        }
        check(model.openedLink == null) { "Il collegamento alla Dashboard non è stato consumato" }
        shot("link-03-dashboard-day")
        // "Mostra in Orario" dal menu della vista della Dashboard.
        clickDescription("Vista e filtri")
        shot("link-04-dashboard-menu")
        click("Mostra in Orario")
        settle()
        shot("link-05-timetable-day")
    }

    /**
     * Trascinamento di un foglio a tutto schermo (dettaglio di un evento) fotogramma per fotogramma:
     * il foglio deve seguire il dito senza sparire o saltare. Salva i fotogrammi in `sheetdrag-NN`.
     */
    @Test
    fun sheetDragFrames() {
        startDemo()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        openFabMenu()
        click("Genera dalle lezioni")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        click("Applica")
        settle()
        val lesson = model.timetable.timetable.entries.first { !it.isBreak }
        val day = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == lesson.weekday }
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day&evento=${lesson.id}")) }
        waitFor("dettaglio dell'evento") { rule.onAllNodesWithContentDescription("Modifica").fetchSemanticsNodes().isNotEmpty() }
        fakeSystemBars()
        settle(1500)
        shot("sheetdrag-00")
        rule.mainClock.autoAdvance = false
        val handle = rule.onAllNodesWithText("Fine").onFirst()
        val positions = mutableListOf(handle.fetchSemanticsNode().positionInRoot.y)
        handle.performTouchInput { down(center) }
        var frame = 1
        fun grab() {
            rule.mainClock.advanceTimeByFrame()
            positions += handle.fetchSemanticsNode().positionInRoot.y
            save(capture(), "sheetdrag-%02d".format(frame++))
        }
        repeat(12) {
            handle.performTouchInput { moveBy(Offset(0f, 40f)) }
            grab()
        }
        repeat(6) {
            handle.performTouchInput { moveBy(Offset(0f, -40f)) }
            grab()
        }
        handle.performTouchInput { up() }
        repeat(18) { grab() }
        println("sheetdrag Fine y: " + positions.joinToString { it.toInt().toString() })
    }

    /**
     * Barre e anelli ondulati (`WaveRamp`, iOS 4.1): dritti finché la parte piena è più corta di una
     * lunghezza d'onda, poi l'onda cresce fino a 1,5 lunghezze d'onda; ondulati anche pieni.
     */
    @Test
    fun waveRamp() {
        settle(3000)
        rule.runOnUiThread {
            rule.activity.setContent {
                com.bcw.classeviva.ui.theme.BCWTheme(com.bcw.classeviva.ui.theme.ThemeSettings.from(model.preferences)) {
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.fillMaxSize().background(com.bcw.classeviva.ui.theme.Theme.scheme.surface).padding(24.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(18.dp),
                    ) {
                        for (v in listOf(0.05f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)) {
                            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) {
                                com.bcw.classeviva.ui.components.WavyProgress(v, androidx.compose.ui.Modifier.width(44.dp))
                                com.bcw.classeviva.ui.components.WavyProgress(v, androidx.compose.ui.Modifier.width(280.dp))
                            }
                        }
                        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                            for (avg in listOf(0.4, 0.9, 1.6, 6.0, 10.0)) com.bcw.classeviva.ui.components.AverageRing(avg, size = 68.dp, lineWidth = 7.dp)
                        }
                    }
                }
            }
        }
        shot("wave-ramp", wait = 2500)
    }

    @Test
    @Config(qualifiers = "+night")
    fun darkTheme() {
        startDemo()
        shot("dark-01-dashboard")
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle()
        shot("dark-02-grades")
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        shot("dark-02b-timetable-empty")
        openFabMenu()
        shot("dark-02c-fab")
        click("Genera dalle lezioni")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        click("Applica")
        val day = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == 2 }
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day")) }
        settle()
        shot("dark-03-timetable")
        clickDescription("Vista Giorno")
        shot("dark-04-day")
    }

    /** Tablet in orizzontale: barra laterale, settimana intera nella vista Giorno, trascinabile tra i giorni. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet() {
        startDemo()
        shot("tablet-01-dashboard")
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        openFabMenu()
        click("Genera dalle lezioni")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        click("Applica")
        val day = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == 3 }
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$day")) }
        settle()
        shot("tablet-02-timetable-list")
        clickDescription("Vista Settimana")
        shot("tablet-03-week")
    }

    private companion object {
        /** Il file d'esempio di Class Timetable dell'utente (dall'autotest di iOS 4.1): 30 lezioni. */
        const val CLASS_TIMETABLE_SAMPLE = "UEsDBBQAAAgIAIcNfV2yE3K3zAMAAD4mAAAKAAAARXZlbnRzLnhtbOVa23LaMBB9Tr6C+j3IF/lCxyFDgXSYSROmkOn00QWFeGJsRlaS0q+vzM0SEcZqK5tJeQJ7rT1nz2p3beNf/ZxHjReE0zCJLzWjqWsNFE+SaRjPLrX78fWFp121z/0Pvbvu+Puw31hEYUoaw/tPN4NuQ7sAoLNYRAiA3rjXGN4MRuMGXQOA/q3W0B4JWXwE4PX1tRlkVs1JMs8MUzDEyQJhsryhi13QC5pTMtWom/XqHBx6dBpOSPv8zH9Cy3aHkGDyOEcxSX2QHaDHA4yDJdhajBAhFH1+enP5+mw3iRK8b5LbbJxggnbnNuuvvp75GAVRW2/qpgttveXpVss0bMdzTB+sTnFWlqO7HrQMyzVt2NKNlsjIza7OV2MX8kHuegWsvwgnQTEyx9VtzzMt22xBw3AdIS4Gd+bZExl5GWCGQBGu6zA9Cszk4+VCkVO4jlPuVoiMoQcpXacI2mcczOcBOQrP5WNiCNFxShm2ILhGEZZB/JDgMmBYcTJnwlgxebWOl8jI3INcKOMgnkUoPZL6EPIZdiCpeSuhjnv5wOfhG3BfAoLKxA5y6Q8dMb4Sant7obMK0SUkwWEhNLETnf8Ileb2IRW8sEYME5QWA8kKAFuVHCEy2+YLkxBZaw9ZYYy+oiic0cJ+JMH2/BpCx39t9AbdaBKi+NdRbAeFyCXla76wAvMFjCZsMTIcEvKMT7PAjv4s8V2+u0Bx4h/epgwOH3At/vZ5/gPhu4dvCD0xLT6MCZohnKHZft1ekVmieNoLlmkHo86EhC95HvgPQZSi1XgB2ElkHKRPXVqTZpQ+OjSMZEb9l4JpJXMtMlh55qeSabCk1JhAb2lYHKO1MaUzDudsNq8iZ9GY62wUs9NEZEjtBIYkYi1TgukYle+cze+d/SslJ4as8yLkApakrNdMeTvwVMfYLM/Y1mE5xtDxSjNez8TV8ZVJarFwAkNTGBgh311Dr44ylKAsZvLW0PTKSzyqnLGEyEqSuvptLKOxirTejfgnSRlaZknK4qJ+Ku1JgrKS9lQDZYn+pERl9vbwJFm/k5ItMXkdqMSlE0LImH2eUx1rozxrJRu6nuyWYK1E6+2jjOoYSxRuJQMJ84ikOtIyMqso3TXMJBJ1W0lmV303JcFXydhZfZ+S2MlKFK6nYkvcUCmZR2q4a5aoXkoocy91qqMtofR/WLTf0RCmS7BWkd813EtKbGklUxjzwqU60jIbWkXDqn7YlslsFUNJ9U//JBgrKdqb/49UR1hiJyuRuKbmLKGzkgL2TzvV7k3r9ogPVv/Tap//BlBLAQIVAxQAAAgIAIcNfV2yE3K3zAMAAD4mAAAKAAAAAAAAAAAAAACkgQAAAABFdmVudHMueG1sUEsFBgAAAAABAAEAOAAAAPQDAAAAAA=="
    }
}
