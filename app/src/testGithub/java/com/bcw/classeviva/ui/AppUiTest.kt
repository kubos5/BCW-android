package com.bcw.classeviva.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import com.bcw.classeviva.data.isAwaitingApproval
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File
import kotlinx.coroutines.launch

/**
 * La build GitHub con Robolectric: introduzione, demo, schede e Orario in tutte le modalità, menu di debug e
 * BCW+ simulata. Ogni passaggio salva uno screenshot in `app/build/screenshots` per controllarlo.
 */
class AppUiTest : AppUiHarness() {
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

    /** Apre il menu del pulsante +: le voci entrano nell'albero dell'accessibilità quando l'animazione le posiziona. */
    /** Dal foglio della generazione alla bozza, con il foglio già chiuso: mentre scende prende lui i tocchi. */
    private fun createDraft() {
        click("Crea l'anteprima")
        waitForText("Anteprima dell'orario")
        waitFor("foglio chiuso") { rule.onAllNodesWithText("Genera l'orario").fetchSemanticsNodes().isEmpty() }
    }

    private fun openFabMenu() {
        clickDescription("Aggiungi o modifica")
        waitForText("Genera dalle lezioni")
    }

    /**
     * Introduzione, accesso a Classeviva: niente descrizioni, e "Oppure accedi con un account BCW" porta al
     * passaggio dopo con il modulo di accesso già aperto; "Indietro" torna a Classeviva e "Più tardi" porta
     * al passaggio com'è di solito.
     */
    @Test
    fun onboardingClassevivaToBcw() {
        settle(3000)
        click("Inizia")
        text("Viola").performClick()
        settle(1800)
        repeat(7) { click("Continua") }
        waitForText("Accedi a Classeviva")
        fun shows(value: String) = rule.onAllNodesWithText(value, substring = true).fetchSemanticsNodes().isNotEmpty()
        check(!shows("Usa le stesse credenziali")) { "Ci sono ancora le descrizioni" }
        check(shows("BCW non è affiliata a Gruppo Spaggiari Parma S.p.A.")) { "Manca l'affiliazione" }
        check(!shows("Rivedi l'introduzione")) { "Nell'introduzione non si rivede l'introduzione" }
        shot("onboarding-login-1-classeviva")
        click("Oppure accedi con un account BCW")
        waitForText("Accedi con un account BCW")
        settle(1500)
        check(shows("Nome utente BCW") && shows("Usa un altro server BCW") && shows("BCW non è affiliata")) { "Il modulo dell'account BCW non è aperto" }
        check(!shows("Con un account BCW entri in tutti") && !shows("È facoltativo")) { "Ci sono ancora le descrizioni dell'account BCW" }
        shot("onboarding-login-2-bcw")
        // "Scopri di più" apre la pagina dell'account BCW sul sito.
        val app = org.robolectric.Shadows.shadowOf(rule.activity.application)
        while (app.nextStartedActivity != null) Unit
        click("Scopri di più")
        assertEquals("https://bcw.kubos5.com/account", app.nextStartedActivity?.dataString)
        click("Indietro")
        waitForText("Accedi a Classeviva")
        settle(1500)
        click("Più tardi")
        waitForText("Ho già un account")
        settle(1500)
        check(!shows("Nome utente BCW")) { "Il modulo è rimasto aperto" }
        shot("onboarding-login-3-bcw-page")
        // Dal passaggio dell'account BCW "Indietro" chiude il modulo, come prima.
        click("Ho già un account")
        waitForText("Accedi con un account BCW")
        click("Indietro")
        waitForText("No, grazie")
        check(shows("È facoltativo")) { "Il passaggio dell'account BCW tiene la sua spiegazione" }
    }

    /** "Aggiungi un account" con un accesso già fatto: solo il modulo, senza descrizioni. */
    @Test
    fun addAccountSheet() {
        startDemo()
        click("Tu")
        click("Aggiungi")
        click("Aggiungi account")
        waitForText("Codice utente o email")
        settle(1200)
        check(rule.onAllNodesWithText("Usa le stesse credenziali", substring = true).fetchSemanticsNodes().isEmpty()) { "C'è ancora la descrizione" }
        shot("add-account-sheet")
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
        // 5.0: le funzioni intelligenti, con l'esempio che segue gli interruttori, e poi il modello.
        waitForText("BCW ti dà una mano")
        shot("onboarding-06f-smart")
        click("Continua")
        waitForText("Aggiungi un modello")
        shot("onboarding-06g-model")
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
        check(model.timetable.timetable.entries.none { it.title.startsWith("Lingua e cultura") }) { "I nomi delle materie sono ancora quelli lunghi" }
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
            repeat(3) { click("Continua") }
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
            repeat(7) { click("Continua") }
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

    /** Impostazioni: il banner "Build GitHub" (come su iOS 4.0), si nasconde e si rimostra da Generale. */
    @Test
    fun settingsPlusBanner() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        waitForText("In questa build, tutte le funzioni sono sbloccate")
        shot("settings-plus-banner")
        clickDescription("Nascondi il banner")
        settle()
        check(rule.onAllNodesWithText("In questa build, tutte le funzioni sono sbloccate").fetchSemanticsNodes().isEmpty()) { "Il banner non si nasconde" }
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
        scrollTo("Avanzamento")
        shot("live-settings-progress")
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

    /**
     * Il gesto indietro dai due bordi, come su Android: dal destro la scheda resta al centro, dal sinistro
     * va a destra fino a 8 dp dal bordo, con e senza una pagina sotto. Salva `backgesture-left-*` e
     * `backgesture-right-*`.
     */
    @Test
    fun backGestureEdges() {
        startDemo()
        val dispatcher = rule.activity.onBackPressedDispatcher
        val density = rule.activity.resources.displayMetrics.density
        fun hold(edge: Int) {
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread { dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 900f, 0f, edge)) }
            for (step in 1..10) {
                rule.runOnUiThread { dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(step * 40f, 900f, step * 0.1f, edge)) }
                rule.mainClock.advanceTimeByFrame()
            }
        }
        // Quanto sfondo si vede a destra della scheda, a metà altezza, in dp.
        fun gap(b: Bitmap): Float {
            val y = b.height / 2
            val outside = b.getPixel(b.width - 1, y)
            var x = b.width - 1
            while (x > 0 && b.getPixel(x, y) == outside) x--
            return (b.width - 1 - x) / density
        }
        val centered = 411f * 0.15f / 2f
        for ((name, edge, expected) in listOf(
            Triple("right", androidx.activity.BackEventCompat.EDGE_RIGHT, centered),
            Triple("left", androidx.activity.BackEventCompat.EDGE_LEFT, 8f),
        )) {
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle(1500)
            rule.onAllNodesWithContentDescription("Impostazioni").onFirst().performClick()
            settle(1500)
            hold(edge)
            val held = capture()
            save(held, "backgesture-$name-held")
            assertEquals("Scheda dal bordo $name", expected, gap(held), 1f)
            rule.runOnUiThread { dispatcher.onBackPressed() }
            repeat(28) { i ->
                rule.mainClock.advanceTimeByFrame()
                if (i % 2 == 0) save(capture(), "backgesture-$name-%02d".format(i))
            }
            settle(1500)
            check(rule.onAllNodesWithText("Gestisci account").fetchSemanticsNodes().isNotEmpty()) { "Il gesto dal bordo $name non è tornato a Tu" }
            // Senza una pagina sotto diventa una scheda tutto il contenuto, spostata allo stesso modo.
            hold(edge)
            val tab = capture()
            save(tab, "backgesture-$name-scheda")
            assertEquals("Contenuto dal bordo $name", expected, gap(tab), 1f)
            rule.runOnUiThread { dispatcher.onBackPressed() }
            settle(1500)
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
        scrollTo("E se prendessi…")
        click("E se prendessi…")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(3)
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
        createDraft()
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
        createDraft()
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
        createDraft()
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
     * Scorrendo in fretta da un giorno all'altro il contenuto arriva fino ai bordi dello schermo: la pagina che esce, e
     * quella nuova trascinata prima che il cambio di giorno sia finito. Prima era tagliato al margine della pagina.
     */
    @Test
    fun swipeEdges() {
        startDemo()
        rule.onNode(hasText("Orario") and hasClickAction()).performClick()
        settle()
        openFabMenu()
        click("Genera dalle lezioni")
        createDraft()
        click("Applica")
        waitFor("l'orario generato") { model.timetable.timetable.entries.any { !it.isBreak } }
        waitFor("il calendario") { model.calendarStatus(java.time.LocalDate.now()) != null }
        // Un giorno passato, il più recente, con scuola anche il giorno prima e quello dopo.
        fun school(day: java.time.LocalDate) = day.dayOfWeek.value <= 5 && model.calendarStatus(day)?.isHoliday != true
        val middle = (3L..330L).map { java.time.LocalDate.now().minusDays(it) }.first { day -> (-1L..1L).all { school(day.plusDays(it)) } }
        // Le lezioni dei giorni passati si caricano quando li si apre.
        for (i in -1L..1L) {
            rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://dashboard?giorno=${middle.plusDays(i)}")) }
            waitFor("le lezioni del giorno") { !model.lessonsByDay[middle.plusDays(i)].isNullOrEmpty() }
        }
        for ((tab, link) in listOf("Orario" to "orario", "Dashboard" to "dashboard")) for (dir in listOf(-1, 1)) {
            rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://$link?giorno=${middle.plusDays(dir.toLong())}")) }
            settle(100)
            settle(2000)
            val list = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
            val area = list.fetchSemanticsNode().boundsInRoot
            val band = with(rule.density) { 12.dp.toPx() }.toInt()
            /** Quanto contenuto c'è nella striscia al bordo dello schermo verso cui si scorre, normalmente vuota. */
            fun atEdge(name: String): Int {
                val b = capture()
                save(b, "swipe-edge-$tab-${if (dir < 0) "sinistra" else "destra"}-$name")
                val from = if (dir < 0) 0 else b.width - band
                val empty = b.getPixel(if (dir < 0) 1 else b.width - 2, area.top.toInt() + 2)
                return (area.top.toInt() until b.height step 4).sumOf { y -> (from until from + band step 4).count { x -> b.getPixel(x, y) != empty } }
            }
            check(atEdge("0-fermo") == 0) { "$tab: il margine non è vuoto da fermo" }
            fun drag() = list.performTouchInput {
                down(center)
                repeat(4) { moveBy(Offset(dir * 100f, 0f)) }
            }
            rule.mainClock.autoAdvance = false
            drag()
            rule.mainClock.advanceTimeByFrame()
            val slow = atEdge("1-dito")
            check(slow > 100) { "$tab: trascinando da fermi il contenuto non arriva al bordo ($slow)" }
            list.performTouchInput { up() }
            repeat(3) { rule.mainClock.advanceTimeByFrame() }
            val leaving = atEdge("2-esce")
            repeat(12) { rule.mainClock.advanceTimeByFrame() }
            drag()
            rule.mainClock.advanceTimeByFrame()
            val again = atEdge("3-di-nuovo")
            list.performTouchInput { cancel() }
            settle(100)
            settle(2000)
            // Dopo un trascinamento annullato, cambiando giorno senza dito la pagina esce dal suo posto e non da dove era il dito.
            val title = rule.onAllNodesWithText(Fmt.weekdayLong(middle)).onFirst()
            val rest = title.fetchSemanticsNode().positionInRoot.x
            rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://$link?giorno=${middle.plusDays(dir.toLong())}")) }
            rule.waitForIdle()
            repeat(3) { rule.mainClock.advanceTimeByFrame() }
            val start = title.fetchSemanticsNode().positionInRoot.x
            check(kotlin.math.abs(start - rest) < 60f) { "$tab: la pagina esce da $start invece che da $rest" }
            settle(1500)
            println("bordi $tab $dir: $slow, $leaving, $again; titolo $rest, $start")
            check(leaving > slow / 2) { "$tab: il giorno che esce è tagliato al margine ($leaving su $slow)" }
            check(again > slow / 2) { "$tab: il giorno nuovo è tagliato al margine ($again su $slow)" }
        }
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
        createDraft()
        click("Applica")
        // L'orario generato si salva un attimo dopo: con tutte le prove insieme può non esserci ancora.
        waitFor("l'orario generato") { model.timetable.timetable.entries.any { !it.isBreak } }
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
     * "Obiettivo" nella pagina di una materia (4.1.2): aprendosi e chiudendosi la card cambia altezza
     * con la molla fino in fondo, senza scatti. Prima lo spazio tra intestazione e modulo (`spacedBy`
     * della colonna) restava finché `Collapsible` non toglieva il contenuto e poi spariva in un solo
     * fotogramma: la card si chiudeva con uno scatto di 14 dp. Si segue, fotogramma per fotogramma,
     * il titolo della card collegata sotto ("E se prendessi…").
     */
    @Test
    fun goalCardCollapse() {
        startDemo()
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle()
        scrollTo(hasText("Materie") and hasClickAction(), "«Materie»")
        rule.onNode(hasText("Materie") and hasClickAction()).performClick()
        settle()
        val subject = model.grades.minByOrNull { it.subjectName }!!.subjectName
        scrollTo(hasClickAction() and hasText(subject, substring = true, ignoreCase = true), "la materia $subject")
        val subjectCell = rule.onAllNodes(hasClickAction() and hasText(subject, substring = true, ignoreCase = true))
            .fetchSemanticsNodes().first { it.layoutInfo.isPlaced }.id
        rule.onNode(SemanticsMatcher("materia") { it.id == subjectCell }).performClick()
        waitForText("Obiettivo")
        settle()
        scrollTo("Obiettivo")
        val density = rule.activity.resources.displayMetrics.density
        // "E se prendessi…" c'è anche nei Voti, sotto la pagina della materia: conta quello della stessa lista di "Obiettivo".
        fun listId(node: androidx.compose.ui.semantics.SemanticsNode): Int? {
            var parent = node.parent
            while (parent != null) {
                if (androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex in parent.config) return parent.id
                parent = parent.parent
            }
            return null
        }
        val list = listId(rule.onNodeWithText("Obiettivo").fetchSemanticsNode())
        fun below() = rule.onAllNodesWithText("E se prendessi…").fetchSemanticsNodes()
            .first { it.layoutInfo.isPlaced && listId(it) == list }.boundsInRoot.top
        /** Posizioni del titolo sotto dopo un tocco su "Obiettivo", un fotogramma (16 ms) alla volta. */
        fun toggle(): List<Float> {
            val tops = mutableListOf(below())
            rule.onNodeWithText("Obiettivo").performClick()
            repeat(90) {
                rule.mainClock.advanceTimeBy(16)
                tops += below()
            }
            return tops
        }
        fun dp(px: Float) = "%.1f".format(px / density)
        val closed = below()
        val opening = toggle()
        shot("grades-goal-open")
        val open = opening.last()
        check(open - closed > 60 * density) { "«Obiettivo» non si è aperta (${dp(open - closed)} dp)" }
        val closing = toggle()
        shot("grades-goal-closed")
        val steps = closing.zipWithNext { a, b -> b - a }.filter { kotlin.math.abs(it) >= 1f }
        println("Obiettivo, chiusura (dp per fotogramma): " + steps.joinToString(" ") { dp(it) })
        check(kotlin.math.abs(closing.last() - closed) < 1f) { "Chiusa, la card non torna all'altezza di prima (${dp(closing.last() - closed)} dp)" }
        // Una molla che si ferma fa passi sempre più piccoli: un ultimo passo grande è uno scatto.
        check(kotlin.math.abs(steps.last()) < 2 * density) { "La card si chiude con uno scatto di ${dp(-steps.last())} dp nell'ultimo fotogramma" }
        val openSteps = opening.zipWithNext { a, b -> b - a }.filter { kotlin.math.abs(it) >= 1f }
        check(kotlin.math.abs(openSteps.last()) < 2 * density) { "La card si apre con uno scatto di ${dp(openSteps.last())} dp nell'ultimo fotogramma" }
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
        createDraft()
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
        createDraft()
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
            com.bcw.classeviva.widget.WidgetPreviews.publish(context, force = true)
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

    // MARK: 4.1.2

    /** Il visore con i documenti d'ufficio (4.1.2): Word, Excel (due fogli) e PowerPoint. */
    private fun showViewer(file: File, name: String, type: String) {
        rule.runOnUiThread {
            rule.activity.setContent {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val ui = androidx.compose.runtime.remember { com.bcw.classeviva.ui.shell.UiController(rule.activity, scope) }
                com.bcw.classeviva.ui.theme.BCWTheme(com.bcw.classeviva.ui.theme.ThemeSettings.from(model.preferences)) {
                    androidx.compose.runtime.CompositionLocalProvider(com.bcw.classeviva.ui.shell.LocalUi provides ui) {
                        com.bcw.classeviva.ui.viewer.FileViewer(com.bcw.classeviva.ui.shell.ViewerFile(file, name, type)) {}
                    }
                }
            }
        }
    }

    @Test
    fun officePreviews() {
        settle(2000)
        val dir = File(rule.activity.cacheDir, "office").apply { mkdirs() }
        showViewer(com.bcw.classeviva.ui.viewer.OfficeSamples.docx(File(dir, "verifica.docx")), "Verifica di storia.docx", "application/octet-stream")
        waitForText("Il Rinascimento")
        check(rule.onAllNodesWithText("Anteprima semplificata", substring = true).fetchSemanticsNodes().isNotEmpty()) { "Manca la nota dell'anteprima" }
        shot("office-docx")
        showViewer(com.bcw.classeviva.ui.viewer.OfficeSamples.xlsx(File(dir, "voti.xlsx")), "Voti.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        waitForText("Matematica")
        check(rule.onAllNodesWithText("03/11/2026").fetchSemanticsNodes().isNotEmpty()) { "Data di Excel non convertita" }
        shot("office-xlsx")
        click("Promemoria")
        waitForText("Ripassare le equazioni")
        shot("office-xlsx-sheet2")
        showViewer(com.bcw.classeviva.ui.viewer.OfficeSamples.pptx(File(dir, "canto.pptx")), "Schema canto V.pptx", "application/octet-stream")
        waitForText("Struttura del canto")
        check(rule.onAllNodesWithText("Diapositiva 2 di 3", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()) { "Manca il numero della diapositiva" }
        shot("office-pptx")
        // Un file che si dice Word ma non lo è: l'avviso e "Apri con…".
        showViewer(File(dir, "rotto.docx").apply { writeText("non è un documento") }, "rotto.docx", "application/octet-stream")
        waitForText("Apri con…")
        shot("office-broken")
    }

    @Test
    @Config(qualifiers = "+night")
    fun officePreviewsDark() {
        settle(2000)
        val dir = File(rule.activity.cacheDir, "office").apply { mkdirs() }
        showViewer(com.bcw.classeviva.ui.viewer.OfficeSamples.docx(File(dir, "verifica.docx")), "Verifica di storia.docx", "application/octet-stream")
        waitForText("Il Rinascimento")
        shot("office-docx-dark")
        showViewer(com.bcw.classeviva.ui.viewer.OfficeSamples.xlsx(File(dir, "voti.xlsx")), "Voti.xlsx", "application/octet-stream")
        waitForText("Matematica")
        shot("office-xlsx-dark")
    }

    /**
     * Espandendo un voto con delle note la riga in più sparisce e il biscotto, centrato, sale: ci arriva con
     * l'animazione, non di scatto (segnalato dall'utente).
     */
    @Test
    fun gradeBadgeMovesSmoothly() {
        startDemo()
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle(2500)
        val grade = model.gradeBook.grades.sortedByDescending { it.date }.first { it.notes != null }
        scrollTo(grade.notes!!)
        fun badge(): Float {
            val notes = rule.onAllNodesWithText(grade.notes!!, substring = true, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
            return rule.onAllNodesWithText(grade.displayValue, useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.boundsInRoot }.filter { it.right < notes.left + 1 }.minBy { kotlin.math.abs(it.center.y - notes.center.y) }.top
        }
        fun cardTop() = rule.onAllNodesWithText(grade.notes!!, substring = true).fetchSemanticsNodes().first().boundsInRoot.top
        val before = badge() - cardTop()
        val label = rule.onAllNodesWithText(grade.displayValue, useUnmergedTree = true).fetchSemanticsNodes().minBy { kotlin.math.abs(it.boundsInRoot.top - (before + cardTop())) }.id
        fun labelTop() = rule.onAllNodes(SemanticsMatcher("voto") { it.id == label }, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top - cardTop()
        rule.onAllNodesWithText(grade.notes!!, substring = true).onFirst().performClick()
        val steps = mutableListOf(labelTop())
        repeat(60) { rule.mainClock.advanceTimeByFrame(); rule.waitForIdle(); steps += labelTop() }
        val total = steps.first() - steps.last()
        println("BISCOTTO ${steps.map { it.toInt() }}")
        check(total > 3) { "Il biscotto non si sposta: $steps" }
        check(steps.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() < total * 0.5f) { "Il biscotto scatta: $steps" }
        shot("grade-expanded")
    }

    /** Nei giorni di vacanza la lezione in corso non parte da sola, se non lo si chiede; a mano sì. */
    @Test
    fun liveLessonOnHolidays() {
        org.robolectric.Shadows.shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        startDemo()
        waitFor("il calendario") { model.calendarDays.isNotEmpty() }
        val today = java.time.LocalDate.now()
        val manager = org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.app.NotificationManager::class.java))
        /** La notifica con oggi in questo stato del calendario della scuola. */
        fun shown(status: String, setup: () -> Unit = {}): Boolean {
            rule.runOnUiThread {
                model.calendarDays = (-7L..7L).map { com.bcw.classeviva.data.CalendarDay(today.plusDays(it), if (it == 0L) status else "SD") }
                setup()
                com.bcw.classeviva.platform.LiveUpdates.refresh(rule.activity)
            }
            return manager.allNotifications.any { it.channelId == "live" }
        }
        rule.runOnUiThread {
            model.timetable.saveEntry(com.bcw.classeviva.data.timetable.TimetableEntry(weekday = today.dayOfWeek.value, start = 0, end = 24 * 60 - 1, title = "Storia"))
        }
        try {
            check(shown("SD")) { "Nei giorni di lezione non parte" }
            check(!shown("HD")) { "Parte anche in vacanza" }
            check(shown("HD") { model.preferences.set("liveUpdatesOnHolidays", true) }) { "L'interruttore non la mostra in vacanza" }
            check(!shown("HD") { model.preferences.set("liveUpdatesOnHolidays", false) }) { "Spento l'interruttore resta" }
            check(shown("HD") { com.bcw.classeviva.platform.LiveUpdates.setToday(rule.activity, true) }) { "A mano non parte" }
        } finally {
            rule.runOnUiThread {
                model.preferences.set("liveUpdatesOnHolidays", false)
                rule.activity.getSharedPreferences("bcw.live", android.content.Context.MODE_PRIVATE).edit().clear().commit()
            }
        }
    }

    /** Tu › Assenze e ritardi: in cima la card della frequenza e le assenze consentite (fino alla 4.1.2 era nel calendario). */
    @Test
    fun attendance() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        scrollTo("Calendario scolastico")
        click("Calendario scolastico")
        waitForText("Vacanze e chiusure")
        check(rule.onAllNodesWithText("di assenza finora", substring = true).fetchSemanticsNodes().isEmpty()) { "Le assenze non sono più nel calendario" }
        shot("calendar")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        scrollTo("Assenze e ritardi")
        click("Assenze e ritardi")
        waitForText("giorni di assenza finora")
        shot("attendance")
        // Il dialogo delle assenze consentite ha un campo di testo: in Robolectric un campo di testo in un
        // dialogo non lascia mai Compose fermo, quindi qui il limite si cambia direttamente.
        rule.runOnUiThread { model.preferences.setAbsenceLimit(model.cacheOwner, 0) }
        waitFor("limite raggiunto o superato", seconds = 5) {
            listOf("Hai superato il limite", "Hai raggiunto il limite").any { rule.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        shot("attendance-custom")
        rule.runOnUiThread { model.preferences.setAbsenceLimit(model.cacheOwner, null) }
    }

    /**
     * Impostazioni › Aspetto › Icona dinamica (5.0): l'icona nel launcher cambia solo uscendo dall'app, segue il
     * colore del tema e torna viola spegnendola.
     */
    @Test
    fun dynamicIcon() {
        fun shown() = rule.activity.packageManager
            .queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(rule.activity.packageName), 0)
            .map { it.activityInfo.name.substringAfterLast('.') }
        fun leaveAndReturn(expected: String) {
            rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            waitFor("icona $expected", seconds = 5) { shown() == listOf(expected) }
            rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            settle()
        }
        startDemo()
        leaveAndReturn("MainActivity")
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Aspetto")
        settle()
        scrollTo("Forme e movimento")
        rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.3f) }
        shot("dynamic-icon-violet")
        rule.runOnUiThread { model.preferences.set("accentColor", "#2f7d55") }
        settle()
        shot("dynamic-icon-green")
        check(shown() == listOf("MainActivity")) { "L'icona è cambiata con l'app aperta" }
        leaveAndReturn("AppIconVerde")
        rule.runOnUiThread { model.preferences.set("appearance", "dark") }
        click("Icona dinamica")
        shot("dynamic-icon-off")
        check(!model.preferences.dynamicIcon)
        leaveAndReturn("MainActivity")
    }

    /** Impostazioni › Dashboard: le due viste, per il layout mobile e per quello desktop. */
    @Test
    fun dashboardLayouts() {
        startDemo()
        rule.onNode(hasText("Tu") and hasClickAction()).performClick()
        settle()
        clickDescription("Impostazioni")
        settle()
        click("Dashboard")
        waitForText("Vista nel layout desktop")
        shot("settings-dashboard")
    }

    /** Sullo schermo largo la Dashboard usa la vista del layout desktop, scelta a parte. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun dashboardDesktopLayout() {
        rule.runOnUiThread {
            model.preferences.set("dashboardMode", kotlinx.serialization.json.JsonPrimitive("list"))
            model.preferences.set("dashboardModeDesktop", kotlinx.serialization.json.JsonPrimitive("calendar"))
        }
        try {
            startDemo()
            settle(2000)
            shot("dashboard-desktop-calendar")
        } finally {
            rule.runOnUiThread { model.preferences.set("dashboardModeDesktop", kotlinx.serialization.json.JsonPrimitive("list")) }
        }
    }

    /** Impostazioni › Debug › Demo: la demo come account genitore, per provare le giustificazioni. */
    @Test
    fun debugDemoParent() {
        try {
            startDemo()
            rule.runOnUiThread { com.bcw.classeviva.data.DebugOverrides.menuVisible = true }
            rule.onNode(hasText("Tu") and hasClickAction()).performClick()
            settle()
            clickDescription("Impostazioni")
            settle()
            scrollTo("Debug")
            click("Debug")
            waitForText("Schermata di BCW+")
            scrollTo("Demo come account genitore")
            shot("debug-demo")
            click("Demo come account genitore")
            waitFor("demo come account genitore") { model.isParentAccount }
            settle(3000)
            shot("debug-demo-parent")
            check(com.bcw.classeviva.data.DebugOverrides.demoParent) { "La prova non risulta attiva" }
        } finally {
            rule.runOnUiThread {
                com.bcw.classeviva.data.DebugOverrides.reset()
                com.bcw.classeviva.data.DebugOverrides.menuVisible = false
            }
        }
    }

    /** Pagina di una materia: "Obiettivo" ed "E se prendessi…" con la freccia allineata a destra, e l'andamento. */
    @Test
    fun subjectPage() {
        startDemo()
        rule.onNode(hasText("Voti") and hasClickAction()).performClick()
        settle()
        scrollTo("Materie")
        click("Materie")
        settle()
        scrollTo("Matematica")
        click("Matematica")
        settle()
        scrollTo("Obiettivo")
        shot("subject-goal")
    }
}
