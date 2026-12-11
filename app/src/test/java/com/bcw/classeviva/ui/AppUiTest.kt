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
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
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
import kotlinx.coroutines.launch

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
        com.bcw.classeviva.widget.Widgets.publishesPreviews = false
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
        scrollTo("Rivedi l'introduzione")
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
        scrollTo("Rivedi l'introduzione")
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
            scrollTo("Note di rilascio")
            click("Note di rilascio")
            waitForText("Novità di BCW $installed")
            settle(1500)
            shot("release-notes")
            click("Continua")
            settle(1000)
            scrollTo("Cerca aggiornamenti")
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
            scrollTo("Note di rilascio")
            click("Note di rilascio")
            waitForText("Novità di BCW $installed")
            settle(1500)
            shot("release-notes-dark")
            click("Continua")
            settle(1000)
            scrollTo("Cerca aggiornamenti")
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
        scrollTo("kubos5")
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
        scrollTo("Mostra il banner nelle Impostazioni")
        shot("settings-plus-toggle")
        click("Mostra il banner nelle Impostazioni")
        settle()
        check(model.preferences.showsPlusBanner) { "L'interruttore non rimostra il banner" }
    }

    /** Il pulsante della schermata di BCW+: il prezzo ha uno spazio unificatore prima di "€". */
    private val unlockLabel get() = "Sblocca per ${com.bcw.classeviva.data.PlusStore.price}"

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /**
     * 4.1: il menu di debug è nascosto di serie e si mostra toccando 7 volte "Versione" in Impostazioni ›
     * Generale; da lì BCW+ come nella build del Play Store: banner da acquistare, Orario bloccato, schermata
     * dell'acquisto, grazie, banner del grazie ed emblema in Tu.
     */
    @Test
    fun debugMenuAndPlus() {
        try {
            startDemo()
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            clickDescription("Impostazioni")
            settle()
            check(rule.onAllNodesWithText("Debug").fetchSemanticsNodes().isEmpty()) { "Il menu di debug si vede di serie" }
            click("Generale")
            waitForText("Sicurezza")
            scrollTo("Versione")
            repeat(7) {
                text("Versione").performClick()
                settle(150)
            }
            waitFor("menu di debug attivo") { com.bcw.classeviva.data.DebugOverrides.menuVisible }
            shot("debug-unlock")
            back()
            scrollTo("Debug")
            click("Debug")
            waitForText("Schermata di BCW+")
            shot("debug-menu-1")
            scrollTo("Lezione in corso nei widget")
            shot("debug-menu-2")
            scrollTo("Copia la diagnostica")
            shot("debug-menu-3")
            // BCW+ come nella build del Play Store, senza acquisto.
            rule.runOnUiThread { com.bcw.classeviva.data.DebugOverrides.plus = com.bcw.classeviva.data.DebugOverrides.PlusState.playStoreLocked }
            settle()
            back()
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
            waitForText("Acquista BCW+")
            shot("plus-banner-buy")
            back()
            rule.onNode(hasText("Orario") and hasClickAction()).performClick()
            waitForText("L'orario richiede BCW+")
            shot("plus-timetable-locked")
            click("Scopri BCW+")
            waitForText(unlockLabel)
            widgetsSettle()
            shot("plus-paywall")
            click(unlockLabel)
            waitForText("Grazie!", seconds = 10)
            settle(2000)
            shot("plus-thanks")
            check(com.bcw.classeviva.data.PlusStore.isPurchased) { "L'acquisto finto non è riuscito" }
            click("Inizia")
            settle(1500)
            check(!com.bcw.classeviva.data.PlusStore.isPaywallPresented) { "La schermata di BCW+ non si chiude" }
            check(rule.onAllNodesWithText("L'orario richiede BCW+").fetchSemanticsNodes().isEmpty()) { "L'orario resta bloccato dopo l'acquisto" }
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle(1500)
            shot("plus-you-emblem")
            clickDescription("Impostazioni")
            waitFor("banner del grazie") { rule.onAllNodesWithText("Grazie per il supporto", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shot("plus-banner-thanks")
        } finally {
            rule.runOnUiThread {
                com.bcw.classeviva.data.DebugOverrides.reset()
                com.bcw.classeviva.data.DebugOverrides.menuVisible = false
                com.bcw.classeviva.data.PlusStore.isPaywallPresented = false
            }
        }
    }

    /** BCW+ in Tu con lo stile "Contorno" e la schermata del grazie in tema scuro. */
    @Test
    @Config(qualifiers = "+night")
    fun plusDark() {
        try {
            startDemo()
            rule.runOnUiThread { com.bcw.classeviva.data.DebugOverrides.plus = com.bcw.classeviva.data.DebugOverrides.PlusState.playStoreLocked }
            settle()
            rule.runOnUiThread { com.bcw.classeviva.data.PlusStore.debugPresentPaywall(thanks = false) }
            waitForText(unlockLabel)
            widgetsSettle()
            shot("plus-paywall-dark")
            rule.runOnUiThread { com.bcw.classeviva.data.PlusStore.isPaywallPresented = false }
            settle()
            rule.runOnUiThread {
                com.bcw.classeviva.data.DebugOverrides.plus = com.bcw.classeviva.data.DebugOverrides.PlusState.playStoreUnlocked
                model.preferences.set("plusAvatarStyle", "outline")
            }
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle(1500)
            shot("plus-you-outline-dark")
        } finally {
            rule.runOnUiThread {
                com.bcw.classeviva.data.DebugOverrides.reset()
                com.bcw.classeviva.data.PlusStore.isPaywallPresented = false
            }
        }
    }

    /**
     * Impostazioni › Orario › Lezione in corso (come "Attività in diretta" di iOS 4.1) e la notifica della
     * prova del menu di debug: titolo, testo, intestazione e azione "Ferma per oggi".
     */
    @Test
    fun liveUpdate() {
        org.robolectric.Shadows.shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Orario")
        waitForText("Mostra la scheda Orario")
        scrollTo("Lezione in corso")
        click("Lezione in corso")
        waitForText("Toccando la notifica")
        shot("live-settings")
        val manager = rule.activity.getSystemService(android.app.NotificationManager::class.java)
        try {
            rule.runOnUiThread {
                check(com.bcw.classeviva.platform.LiveUpdates.startDemo(rule.activity, 60, com.bcw.classeviva.platform.LiveDemoStart.running)) { "La prova non parte" }
            }
            settle()
            val live = org.robolectric.Shadows.shadowOf(manager).allNotifications.firstOrNull { it.channelId == "live" }
            checkNotNull(live) { "Nessuna notifica della lezione in corso" }
            val extras = live.extras
            check(extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString() == "Matematica") { "Titolo: ${extras.getCharSequence(android.app.Notification.EXTRA_TITLE)}" }
            check(extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString() == "2B · Rossi Giorgio") { "Testo: ${extras.getCharSequence(android.app.Notification.EXTRA_TEXT)}" }
            check(extras.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT).toString() == "Adesso · 1 di 4") { "Intestazione: ${extras.getCharSequence(android.app.Notification.EXTRA_SUB_TEXT)}" }
            check(live.actions?.any { it.title == "Ferma per oggi" } == true) { "Manca «Ferma per oggi»" }
            check(com.bcw.classeviva.platform.LiveUpdates.isDemoRunning)
            // La scheda Orario nascosta spegne la notifica.
            rule.runOnUiThread {
                model.preferences.set("showsTimetableTab", false)
                com.bcw.classeviva.platform.LiveUpdates.refresh(rule.activity)
            }
            settle()
            check(org.robolectric.Shadows.shadowOf(manager).allNotifications.none { it.channelId == "live" }) { "La notifica resta con la scheda Orario nascosta" }
        } finally {
            rule.runOnUiThread {
                model.preferences.set("showsTimetableTab", true)
                com.bcw.classeviva.platform.LiveUpdates.stopDemo(rule.activity)
            }
        }
    }

    /**
     * La lista da scorrere per arrivare a una voce: quella che la contiene, se la voce è già composta
     * (le pagine sotto e le schede nascoste hanno altre liste), altrimenti la più grande sullo schermo.
     */
    private fun listFor(target: SemanticsMatcher): SemanticsNodeInteraction {
        fun interaction(node: androidx.compose.ui.semantics.SemanticsNode): SemanticsNodeInteraction {
            val bounds = node.boundsInRoot
            return rule.onAllNodes(SemanticsMatcher("lista ${node.id}") { it.id == node.id && it.boundsInRoot == bounds } and hasScrollToIndexAction()).onFirst()
        }
        var parent = rule.onAllNodes(target).fetchSemanticsNodes().firstOrNull()?.parent
        while (parent != null) {
            if (androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex in parent.config) return interaction(parent)
            parent = parent.parent
        }
        val lists = rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
        val biggest = lists.lastOrNull { node -> lists.none { it.boundsInRoot.width * it.boundsInRoot.height > node.boundsInRoot.width * node.boundsInRoot.height } }
            ?: return rule.onAllNodes(hasScrollToIndexAction()).onLast()
        return interaction(biggest)
    }

    /**
     * Scorre la lista fino alla voce con quel testo (gli indici cambiano quando si aggiungono gruppi).
     * Solo a scatti (`performScrollToIndex`, come `scrollToItem`): `performScrollToNode` e `performScrollTo`
     * scorrono con un'animazione che, con l'orologio fermo, non finisce mai e blocca la prova. Si va avanti
     * una voce alla volta finché quella cercata è sopra la barra di navigazione; se è finita sopra lo
     * schermo si torna indietro di uno.
     */
    private fun scrollTo(text: String) = scrollTo(hasText(text), "«$text»")

    private fun scrollTo(matcher: SemanticsMatcher, label: String) {
        val list = listFor(matcher)
        val area = list.fetchSemanticsNode().boundsInRoot
        val bottom = area.bottom - with(rule.density) { 140.dp.toPx() }
        fun target() = rule.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()
        // Le voci composte ma fuori dallo schermo (precaricate dalla lista) hanno limiti vuoti.
        fun visible() = target()?.boundsInRoot?.takeIf { it.height > 0f && it.top >= area.top }
        var index = 0
        list.performScrollToIndex(0)
        settle(300)
        while (true) {
            val before = visible()
            if (before != null && before.bottom <= bottom) break
            check(index < 80) { "$label non c'è nella lista" }
            if (runCatching { list.performScrollToIndex(index + 1) }.isFailure) break
            settle(300)
            if (before != null && visible() == null) {
                list.performScrollToIndex(index)
                settle(300)
                break
            }
            index += 1
        }
        check(target() != null) { "$label non c'è nella lista" }
        settle()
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
        // Pagine di una scheda (passaggi delle app di sistema di Android): Tu › Impostazioni e ritorno.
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
        val idle = capture()
        save(idle, "backgesture-cancelled")
        check(rule.onAllNodesWithText("Generale").fetchSemanticsNodes().isNotEmpty()) { "Il gesto annullato ha chiuso le Impostazioni" }
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 800f, 0f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
        for (step in 1..10) {
            rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(step * 20f, 800f, step * 0.06f, androidx.activity.BackEventCompat.EDGE_LEFT)) }
            rule.mainClock.advanceTimeByFrame()
        }
        val held = capture()
        save(held, "backgesture-held")
        // A gesto pieno la pagina è una scheda rimpicciolita: nell'angolo si vede lo sfondo del gesto
        // (più scuro della pagina) e sul bordo sinistro la pagina sotto, Tu, velata.
        fun luminance(c: Int) = (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000
        check(luminance(held.getPixel(6, 6)) < luminance(idle.getPixel(6, 6)) - 4) { "Durante il gesto la pagina non è diventata una scheda" }
        check(held.getPixel(held.width - 6, held.height / 2) != idle.getPixel(idle.width - 6, idle.height / 2)) { "La scheda del gesto non è al centro" }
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

    /**
     * Gesto indietro nel tema scuro, come nella registrazione del Pixel usata come riferimento: la
     * scheda segue il dito anche in verticale; senza una pagina sotto (dalla scheda Voti) diventa una
     * scheda tutto il contenuto e al rilascio si torna alla Dashboard. Salva `backgesture-dark-*`.
     */
    @Test
    @Config(qualifiers = "+night")
    fun backGestureDark() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle(1500)
        rule.onAllNodesWithContentDescription("Impostazioni").onFirst().performClick()
        settle(1500)
        val dispatcher = rule.activity.onBackPressedDispatcher
        val edge = androidx.activity.BackEventCompat.EDGE_LEFT
        fun hold(steps: Int, dy: Float) {
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 900f, 0f, edge)) }
            for (step in 1..steps) {
                rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(step * 20f, 900f + dy * step / steps, step * 0.05f, edge)) }
                rule.mainClock.advanceTimeByFrame()
            }
        }
        hold(10, 0f)
        save(capture(), "backgesture-dark-held")
        rule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        settle(1500)
        // Il dito si sposta in basso: la scheda scende, frenata.
        hold(10, 400f)
        save(capture(), "backgesture-dark-held-giu")
        rule.runOnUiThread { dispatcher.onBackPressed() }
        repeat(12) { i ->
            rule.mainClock.advanceTimeByFrame()
            save(capture(), "backgesture-dark-%02d".format(i))
        }
        settle(1500)
        check(rule.onAllNodesWithText("Gestisci account").fetchSemanticsNodes().isNotEmpty()) { "Il gesto completato non è tornato a Tu" }
        // Senza pagina sotto: dalla scheda Voti si torna alla Dashboard.
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle(1500)
        hold(10, 0f)
        save(capture(), "backgesture-dark-scheda-held")
        rule.runOnUiThread { dispatcher.onBackPressed() }
        repeat(12) { i ->
            rule.mainClock.advanceTimeByFrame()
            save(capture(), "backgesture-dark-scheda-%02d".format(i))
        }
        settle(1500)
        val search = rule.onAllNodesWithText("Cerca nel registro")
        check(search.fetchSemanticsNodes().indices.any { search[it].isDisplayed() }) {
            "Il gesto completato dalla scheda Voti non è tornato alla Dashboard"
        }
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

    /** Aprendo e chiudendo la ricerca la Dashboard resta sul giorno scelto (prima tornava a domani, in cima). */
    @Test
    fun searchKeepsDashboardDay() {
        startDemo()
        val today = java.time.LocalDate.now()
        val day = today.plusDays(5)
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://dashboard?giorno=$day")) }
        val fmt = com.bcw.classeviva.util.Fmt
        // Il sottotitolo in cima alla Dashboard: "15 dicembre 2026" per un giorno lontano, "Venerdì
        // 11 dicembre" per domani, il giorno con cui la scheda parte. Contano solo i testi in vista:
        // le schede nascoste restano composte.
        fun displayed(text: String): Boolean {
            val nodes = rule.onAllNodesWithText(text)
            return nodes.fetchSemanticsNodes().indices.any { nodes[it].isDisplayed() }
        }
        waitFor("giorno nella Dashboard") { displayed(fmt.dayMonthYear(day)) }
        click("Cerca nel registro")
        waitFor("ricerca aperta") { rule.onAllNodesWithContentDescription("Chiudi la ricerca").fetchSemanticsNodes().isNotEmpty() }
        // Finita la transizione la Dashboard esce davvero dalla composizione.
        waitFor("Dashboard uscita") { rule.onAllNodesWithContentDescription("Vista e filtri").fetchSemanticsNodes().isEmpty() }
        clickDescription("Chiudi la ricerca")
        waitFor("Dashboard di nuovo in vista") { rule.onAllNodesWithContentDescription("Vista e filtri").fetchSemanticsNodes().isNotEmpty() }
        settle()
        check(displayed(fmt.dayMonthYear(day)) && !displayed(fmt.longDay(today.plusDays(1)))) {
            "Chiusa la ricerca, la Dashboard non è più sul giorno scelto"
        }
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
     * Giro dell'interfaccia in cerca di tremolii. Per ogni passaggio registra i fotogrammi e cerca quelli
     * "lampo": diversi sia dal precedente sia dal successivo mentre questi due si somigliano (un contenuto
     * che sparisce, salta o cambia colore per uno o due fotogrammi e poi torna). Stampa le differenze tra
     * fotogrammi di ogni passaggio e salva quelli intorno a un lampo in `flicker-…`.
     */
    @Test
    fun flickerScan() {
        startDemo()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        openFabMenu()
        click("Genera dalle lezioni")
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        click("Applica")
        settle(1500)
        val found = mutableListOf<String>()

        fun luma(b: Bitmap): IntArray {
            val step = 6
            val w = b.width / step
            val h = b.height / step
            val px = IntArray(b.width * b.height)
            b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            return IntArray(w * h) { i ->
                val c = px[(i / w) * step * b.width + (i % w) * step]
                (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000
            }
        }
        fun diff(a: IntArray, b: IntArray): Double {
            var sum = 0L
            for (i in a.indices) sum += kotlin.math.abs(a[i] - b[i])
            return sum.toDouble() / a.size
        }
        fun scan(name: String, frames: Int = 36, action: () -> Unit) {
            settle(700)
            rule.mainClock.autoAdvance = false
            val first = capture()
            val samples = mutableListOf(luma(first))
            val small = mutableListOf(Bitmap.createScaledBitmap(first, first.width / 3, first.height / 3, true))
            action()
            rule.waitForIdle()
            repeat(frames) {
                rule.mainClock.advanceTimeByFrame()
                val b = capture()
                samples += luma(b)
                small += Bitmap.createScaledBitmap(b, b.width / 3, b.height / 3, true)
            }
            val steps = (1 until samples.size).map { diff(samples[it - 1], samples[it]) }
            println("flicker $name: " + steps.joinToString(" ") { "%.1f".format(it) })
            if (System.getenv("BCW_FLICKER_FRAMES")?.split(',')?.contains(name) == true) {
                small.forEachIndexed { i, b -> save(b, "frames-$name-%02d".format(i)) }
                // Dove cambia l'immagine negli ultimi fotogrammi (animazioni che non finiscono).
                val a = samples[samples.size - 2]
                val b = samples.last()
                val w = capture().width / 6
                var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE; var maxX = -1; var maxY = -1
                for (i in a.indices) if (kotlin.math.abs(a[i] - b[i]) > 2) {
                    val x = i % w; val y = i / w
                    minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
                }
                println("flicker $name ultimi cambi (dp): " + if (maxX < 0) "nessuno" else "x ${minX * 2}–${maxX * 2}, y ${minY * 2}–${maxY * 2}")
            }
            // Lampi di uno e di due fotogrammi.
            for (span in 1..2) for (i in 1 until samples.size - span) {
                val into = diff(samples[i - 1], samples[i])
                val out = diff(samples[i + span - 1], samples[i + span])
                val across = diff(samples[i - 1], samples[i + span])
                if (minOf(into, out) > 1.5 && across < 0.4 * minOf(into, out)) {
                    found += "$name: fotogramm${if (span == 1) "o $i" else "i $i-${i + 1}"} (entra %.1f, esce %.1f, prima e dopo %.1f)".format(into, out, across)
                    for (j in (i - 1)..(i + span)) save(small[j], "flicker-$name-%02d".format(j))
                }
            }
        }

        // Orario.
        val lesson = model.timetable.timetable.entries.first { !it.isBreak }
        val lessonDay = (1L..7L).map { java.time.LocalDate.now().plusDays(it) }.first { it.dayOfWeek.value == lesson.weekday }
        scan("orario-settimana-dopo") { rule.onAllNodesWithContentDescription("Settimana successiva").onFirst().performClick() }
        scan("orario-settimana-prima") { rule.onAllNodesWithContentDescription("Settimana precedente").onFirst().performClick() }
        scan("orario-giorno-swipe") { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performTouchInput { swipeLeft() } }
        scan("orario-vista-giorno") { rule.onAllNodesWithContentDescription("Vista Giorno").onFirst().performClick() }
        scan("orario-vista-lista") { rule.onAllNodesWithContentDescription("Vista Lista").onFirst().performClick() }
        scan("orario-menu-apri") { rule.onAllNodesWithContentDescription("Aggiungi o modifica").onFirst().performClick() }
        scan("orario-menu-chiudi") { rule.onAllNodesWithContentDescription("Chiudi il menu").onFirst().performClick() }
        scan("orario-dettaglio", frames = 60) { rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://orario?giorno=$lessonDay&evento=${lesson.id}")) } }
        scan("orario-dettaglio-chiudi") { rule.onAllNodesWithContentDescription("Chiudi").onFirst().performClick() }
        // Dashboard.
        scan("scheda-dashboard") { rule.onNode(hasText("Dashboard") and hasClickAction()).performClick() }
        scan("dashboard-giorno-swipe") { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performTouchInput { swipeLeft() } }
        scan("dashboard-aggiorna", frames = 60) { rule.onAllNodes(hasScrollToIndexAction()).onFirst().performTouchInput { swipeDown() } }
        scan("dashboard-ricerca") { rule.onAllNodesWithText("Cerca nel registro").onFirst().performClick() }
        scan("dashboard-ricerca-chiudi") { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        // Voti.
        scan("scheda-voti") { rule.onNode(hasText("Voti") and hasClickAction()).performClick() }
        // Le materie sono nella seconda scheda ("Ultimi voti" è quella di serie): prima la si apre e si
        // porta in vista la prima materia, poi si misura solo l'apertura della pagina.
        scrollTo(hasText("Materie") and hasClickAction(), "«Materie»")
        rule.onNode(hasText("Materie") and hasClickAction()).performClick()
        settle()
        val subject = model.grades.minByOrNull { it.subjectName }!!.subjectName
        scrollTo(hasClickAction() and hasText(subject, substring = true, ignoreCase = true), "la materia $subject")
        val subjectCell = rule.onAllNodes(hasClickAction() and hasText(subject, substring = true, ignoreCase = true))
            .fetchSemanticsNodes().first { it.layoutInfo.isPlaced }.id
        scan("voti-materia") { rule.onNode(SemanticsMatcher("materia") { it.id == subjectCell }).performClick() }
        scan("voti-materia-indietro") { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        // Tu e Impostazioni.
        scan("scheda-tu") { rule.onNode(hasText("Tu") and hasClickAction()).performClick() }
        scan("tu-bacheca") { rule.onAllNodesWithText("comunicazioni da leggere", substring = true).onFirst().performClick() }
        scan("tu-bacheca-indietro") { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        scan("tu-impostazioni") { rule.onAllNodesWithContentDescription("Impostazioni").onFirst().performClick() }
        scan("impostazioni-aspetto") { rule.onAllNodesWithText("Aspetto").onFirst().performClick() }
        scan("aspetto-colore", frames = 40) { rule.runOnUiThread { model.preferences.set("accentColor", "#2f6db5") } }
        scan("aspetto-tema-scuro", frames = 40) { rule.runOnUiThread { model.preferences.set("appearance", "dark") } }
        scan("aspetto-tema-chiaro", frames = 40) { rule.runOnUiThread { model.preferences.set("appearance", "light") } }
        scan("aspetto-indietro") { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        scan("impostazioni-indietro") { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        // Cambio account (tenendo premuta la scheda Tu).
        scan("account-apri", frames = 40) { rule.onNode(hasText("Tu") and hasClickAction()).performTouchInput { longClick() } }
        scan("account-chiudi", frames = 40) { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } }
        rule.runOnUiThread { model.preferences.set("accentColor", "#a23e2f") }
        println("flicker trovati: ${found.size}\n" + found.joinToString("\n"))
    }

    /**
     * Andamento della media (iOS 4.1): tenendo il dito sul grafico l'intestazione mostra la media di
     * quel giorno con la data, trascinando cambia punto e lasciando torna "ultimo voto". Il grafico
     * non si ridisegna a ogni movimento: cambia solo il segno sopra (`TrendMarker`).
     */
    @Test
    fun trendSelection() {
        startDemo()
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle()
        scrollTo("Andamento della media")
        val density = rule.activity.resources.displayMetrics.density
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        var label = rule.onNodeWithText("ultimo voto").fetchSemanticsNode().boundsInRoot
        // Il grafico (160 dp) sta 6 + 12 dp sotto la riga della media: lo si porta sopra la barra di navigazione.
        if (label.bottom + 260 * density > root.bottom) {
            rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.4f) }
            settle()
            label = rule.onNodeWithText("ultimo voto").fetchSemanticsNode().boundsInRoot
        }
        val chartY = label.bottom + (6 + 12 + 70) * density
        val startX = root.width * 0.3f
        // "ultimo voto" può esserci anche nelle schede composte ma nascoste: conta quello dell'intestazione.
        fun lastGradeLabels() = rule.onAllNodesWithText("ultimo voto").fetchSemanticsNodes().size
        val labels = lastGradeLabels()
        // Con l'orologio fermo il gesto riprende solo quando il thread principale è libero: prima si
        // aspetta quello, poi i fotogrammi che ridisegnano l'intestazione.
        rule.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(startX, chartY)) }
        rule.waitForIdle()
        settle(400)
        check(lastGradeLabels() == labels - 1) { "Toccando il grafico l'intestazione non mostra il giorno" }
        rule.onRoot().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(root.width * 0.25f, 0f)) }
        rule.waitForIdle()
        settle(400)
        check(lastGradeLabels() == labels - 1) { "Trascinando la scelta è sparita" }
        shot("grades-trend-selection", wait = 600)
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
        settle(600)
        check(lastGradeLabels() == labels) { "Lasciando il grafico non torna «ultimo voto»" }
        shot("grades-trend-released", wait = 600)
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

    // MARK: - Widget

    /**
     * I widget veri (Glance) composti come li riceverebbe il launcher e disegnati in un foglio per tipo,
     * alle misure della galleria, sullo sfondo della schermata Home chiara o scura (come la galleria dei
     * widget di iOS). Stampa anche quanta memoria occupano le immagini di ogni widget.
     */
    private fun widgetSheet(name: String, kind: com.bcw.classeviva.widget.WidgetKind, preview: com.bcw.classeviva.widget.WidgetPreview, dark: Boolean) {
        val context = rule.activity
        val sizes = kind.sizes
        val views = sizes.map { size ->
            kotlinx.coroutines.runBlocking { com.bcw.classeviva.widget.Widgets.render(context, kind, preview, size) }
        }
        rule.runOnUiThread {
            val config = android.content.res.Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    (if (dark) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
            }
            val themed = context.createConfigurationContext(config)
            val density = context.resources.displayMetrics.density
            val gap = (16 * density).toInt()
            val widths = sizes.map { (it.width.value * density).toInt() }
            val heights = sizes.map { (it.height.value * density).toInt() }
            val bitmap = Bitmap.createBitmap(widths.sum() + gap * (sizes.size + 1), heights.max() + gap * 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(if (dark) 0xFF1C2430.toInt() else 0xFFC9D6E6.toInt())
            var x = gap
            sizes.forEachIndexed { index, _ ->
                val remote = views[index]
                val memory = runCatching { android.widget.RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(remote) as Int }.getOrNull()
                println("Widget $name ${sizes[index]}: immagini ${memory?.let { it / 1024 }} KB")
                val frame = android.widget.FrameLayout(themed)
                val view = remote.apply(themed, frame)
                frame.addView(view, android.widget.FrameLayout.LayoutParams(widths[index], heights[index]))
                frame.measure(View.MeasureSpec.makeMeasureSpec(widths[index], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(heights[index], View.MeasureSpec.EXACTLY))
                frame.layout(0, 0, widths[index], heights[index])
                canvas.save()
                canvas.translate(x.toFloat(), gap.toFloat())
                frame.draw(canvas)
                canvas.restore()
                x += widths[index] + gap
            }
            save(bitmap, name)
        }
    }

    /** Lunedì 9 novembre 2026 alle 9:20: la seconda lezione dell'esempio è in corso. */
    private val widgetMorning = java.time.LocalDateTime.of(2026, 11, 9, 9, 20)

    @Test
    fun widgetsSample() {
        settle(3000)
        val sample = com.bcw.classeviva.widget.WidgetSnapshot.sample(widgetMorning)
        for (kind in com.bcw.classeviva.widget.WidgetKind.entries) {
            for (dark in listOf(false, true)) {
                widgetSheet("widget-${kind.name}-${if (dark) "dark" else "light"}", kind, com.bcw.classeviva.widget.WidgetPreview(sample), dark)
            }
            widgetSheet("widget-${kind.name}-theme", kind, com.bcw.classeviva.widget.WidgetPreview(sample, com.bcw.classeviva.widget.WidgetBackground.theme), false)
        }
        // Dopo le lezioni: l'orario di domani.
        val evening = com.bcw.classeviva.widget.WidgetSnapshot.sample(widgetMorning.withHour(16).withMinute(30))
        widgetSheet("widget-timetable-evening", com.bcw.classeviva.widget.WidgetKind.timetable, com.bcw.classeviva.widget.WidgetPreview(evening), false)
        widgetSheet("widget-now-evening", com.bcw.classeviva.widget.WidgetKind.now, com.bcw.classeviva.widget.WidgetPreview(evening), false)
    }

    /**
     * Le anteprime della scelta dei widget (Android 15+, `setWidgetPreview`): l'esempio fermo a lunedì
     * alle 9:20, con il tempo che manca scritto invece del conto alla rovescia, pubblicate per ogni widget.
     */
    @Test
    fun widgetPickerPreviews() {
        settle(3000)
        val context = rule.activity.applicationContext
        val sample = com.bcw.classeviva.widget.WidgetSnapshot.sample(widgetMorning)
        widgetSheet("widget-now-frozen", com.bcw.classeviva.widget.WidgetKind.now, com.bcw.classeviva.widget.WidgetPreview(sample, frozen = true), false)
        val job = com.bcw.classeviva.widget.Widgets.model(context).scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            com.bcw.classeviva.widget.Widgets.publishPreviews(context, force = true)
        }
        waitFor("anteprime pubblicate", seconds = 60) { job.isCompleted }
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        // Robolectric tiene un'anteprima per categoria: resta l'ultima pubblicata (Prossima verifica).
        val provider = android.content.ComponentName(context, com.bcw.classeviva.widget.WidgetKind.nextTest.receiver)
        val preview = manager.getWidgetPreview(provider, android.os.Process.myUserHandle(), android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
        check(preview != null) { "Nessuna anteprima pubblicata" }
        val stored = context.getSharedPreferences("widget-previews", android.content.Context.MODE_PRIVATE).getString("key", null)
        check(stored != null) { "Le anteprime non risultano salvate" }
    }

    /**
     * Impostazioni › Debug › Galleria dei widget (come la galleria di prova di iOS): i widget veri con
     * l'esempio, in chiaro e in scuro, e con lo sfondo nel colore del tema.
     */
    @Test
    fun widgetGallery() {
        try {
            startDemo()
            rule.runOnUiThread { com.bcw.classeviva.data.DebugOverrides.menuVisible = true }
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            clickDescription("Impostazioni")
            scrollTo("Debug")
            click("Debug")
            scrollTo("Galleria dei widget")
            click("Galleria dei widget")
            click("Esempio")
            widgetsSettle()
            shot("widget-gallery-1")
            scrollTo("Compiti e verifiche")
            widgetsSettle()
            shot("widget-gallery-2")
            scrollTo("Prossima verifica")
            widgetsSettle()
            shot("widget-gallery-3")
            rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(0)
            settle()
            click("Scuro")
            click("Colore del tema")
            widgetsSettle()
            shot("widget-gallery-dark")
        } finally {
            rule.runOnUiThread {
                com.bcw.classeviva.data.DebugOverrides.reset()
                com.bcw.classeviva.data.DebugOverrides.menuVisible = false
            }
        }
    }

    /** I widget si compongono su un altro thread: qualche giro per lasciarli disegnare. */
    private fun widgetsSettle() {
        repeat(4) {
            settle(600)
            Thread.sleep(250)
        }
    }

    /**
     * Le opzioni di un widget (tieni premuto il widget › Personalizza), come "Modifica widget" di iOS:
     * l'anteprima nel tema chiaro e nello scuro e lo sfondo, che "Fatto" salva nel widget.
     */
    @Test
    fun widgetConfig() {
        startDemo()
        val context = rule.activity
        val manager = android.appwidget.AppWidgetManager.getInstance(context)
        val info = android.appwidget.AppWidgetProviderInfo().apply {
            provider = android.content.ComponentName(context, com.bcw.classeviva.widget.NowWidgetReceiver::class.java)
        }
        org.robolectric.Shadows.shadowOf(manager).addBoundWidget(42, info)
        val intent = android.content.Intent(context, com.bcw.classeviva.widget.WidgetConfigActivity::class.java)
            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 42)
        val controller = org.robolectric.Robolectric.buildActivity(com.bcw.classeviva.widget.WidgetConfigActivity::class.java, intent).setup()
        val activity = controller.get()
        fun capture(name: String) {
            widgetsSettle()
            val decor = activity.window.decorView
            val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { decor.draw(Canvas(bitmap)) }
            save(bitmap, name)
        }
        waitForText("Sfondo")
        capture("widget-config")
        rule.onAllNodesWithText("Colore del tema").onLast().performClick()
        capture("widget-config-theme")
        rule.onAllNodesWithText("Fatto").onLast().performClick()
        waitFor("sfondo salvato") {
            kotlinx.coroutines.runBlocking { com.bcw.classeviva.widget.Widgets.background(context, 42) } == com.bcw.classeviva.widget.WidgetBackground.theme
        }
        check(org.robolectric.Shadows.shadowOf(activity).resultCode == android.app.Activity.RESULT_OK) { "La configurazione non risponde OK" }
        waitFor("configurazione chiusa") { activity.isFinishing }
    }

    @Test
    fun widgetsStates() {
        settle(3000)
        val kinds = com.bcw.classeviva.widget.WidgetKind.entries
        val states = mapOf(
            "signedout" to com.bcw.classeviva.widget.WidgetSnapshot.signedOut(widgetMorning),
            "empty" to com.bcw.classeviva.widget.WidgetSnapshot.empty(widgetMorning),
            "locked" to com.bcw.classeviva.widget.WidgetSnapshot(signedIn = true, now = widgetMorning, locked = true, price = "2,99\u00A0€"),
        )
        for ((state, snapshot) in states) {
            for (kind in kinds) widgetSheet("widget-$state-${kind.name}", kind, com.bcw.classeviva.widget.WidgetPreview(snapshot), state == "empty")
        }
    }
}
