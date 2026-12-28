package com.bcw.classeviva.ui

import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.smart.EventChange
import com.bcw.classeviva.data.smart.SmartQuestion
import com.bcw.classeviva.data.smart.SmartSource
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.DeviceModel
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.SmartDebug
import com.bcw.classeviva.data.smart.engine.SmartTask
import com.bcw.classeviva.data.smart.engine.TextGenerator
import com.bcw.classeviva.data.smart.forecastReport
import com.bcw.classeviva.data.smart.hasAllLessons
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.launch

/** Le funzioni intelligenti della 5.0 con la demo (che ha qualche evento segnato male apposta). */
class SmartUiTest : AppUiHarness() {
    private fun example(n: Int) = waitFor("esempio $n") { model.agenda.any { it.id >= 910_000_000L && it.id % 10 == n.toLong() } }.let { find(n) }

    private fun find(n: Int) = model.agenda.first { it.id >= 910_000_000L && it.id % 10 == n.toLong() }

    private fun openDay(day: java.time.LocalDate) {
        rule.runOnUiThread { model.open(android.net.Uri.parse("bcw://dashboard?giorno=$day")) }
        settle(1500)
    }

    private fun dark(on: Boolean) {
        rule.runOnUiThread { model.preferences.set("appearance", if (on) "dark" else "light") }
        settle(1200)
    }

    private fun openSmartSettings() {
        click("Tu")
        clickDescription("Impostazioni")
        click("Funzioni intelligenti")
        waitForText("Legge il registro")
    }

    /** La pagina del modello: nel riquadro in cima, con le sole regole "Aggiungi un modello", altrimenti "Cambia". */
    private fun openModel() {
        openSmartSettings()
        click(if (shows("Cambia")) "Cambia" else "Aggiungi un modello")
        waitForText("Solo regole")
    }

    @Test
    fun smartEvents() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() }
        // Un compito in classe senza materia: BCW ricava la materia e lo mostra come verifica.
        val exam = example(4)
        assertEquals(AgendaKind.test, exam.kind)
        assertEquals("Matematica", exam.subjectName)
        // Al posto del testo sotto l'evento c'è solo l'icona accanto al titolo.
        val correction = example(1)
        openDay(correction.day)
        scrollTo(correction.notes)
        waitFor("icona") { rule.onAllNodesWithContentDescription("Riconosciuto da BCW", substring = true).fetchSemanticsNodes().isNotEmpty() }
        check(rule.onAllNodesWithText("Riconosciuto da BCW", substring = true).fetchSemanticsNodes().isEmpty()) { "C'è ancora il testo sotto l'evento" }
        shot("smart-00-mark")
        // La correzione non è una verifica.
        assertEquals(AgendaKind.event, example(1).kind)
        // La verifica spostata è nel giorno nuovo.
        val moved = example(3)
        assertEquals(EventChange.MovedFrom(moved.smart!!.registerDay), moved.smart!!.change)
        openDay(moved.day)
        scrollTo("Verifica scritta: il DNA e la sintesi proteica")
        shot("smart-01-moved")
        openDay(example(2).day)
        shot("smart-02-notice")

        val doubt = example(5)
        assertEquals(SmartQuestion.IsTest, doubt.smart!!.question)
        openDay(doubt.day)
        scrollTo("È una verifica?")
        shot("smart-03-question")
        dark(true)
        shot("smart-03b-question-dark")
        click("Sì")
        assertEquals(AgendaKind.test, example(5).kind)
        assertEquals(SmartSource.user, example(5).smart!!.source)
        shot("smart-04-answered")
        dark(false)
        text("Orale sulla guerra dei Trent'anni").performTouchInput { longClick() }
        settle()
        waitForText("Che cos'è")
        shot("smart-05-menu")
        click("Togli la correzione")
        assertEquals(SmartQuestion.IsTest, example(5).smart!!.question)

        // Spenta, l'agenda è quella del registro.
        rule.runOnUiThread { model.preferences.set("smartEvents", false) }
        settle()
        assertNull(model.agenda.firstOrNull { it.smart != null })
        assertEquals(AgendaKind.test, example(1).kind)
    }

    @Test
    fun smartSettings() {
        startDemo()
        rule.runOnUiThread { model.correct(example(5), com.bcw.classeviva.data.smart.EventCorrection(kind = AgendaKind.test)) }
        openSmartSettings()
        shot("smart-settings")
        // Un tocco sul riquadro accende o spegne la funzione, e l'agenda la segue subito.
        check(model.agenda.any { it.smart != null })
        click("Verifiche e compiti")
        check(!model.preferences.smartEvents && model.agenda.none { it.smart != null })
        click("Media prevista")
        check(!model.preferences.smartForecast)
        shot("smart-settings-off")
        dark(true)
        shot("smart-settings-off-dark")
        dark(false)
        click("Verifiche e compiti")
        check(model.preferences.smartEvents && model.agenda.any { it.smart != null })
        scrollTo("Togli le tue correzioni")
        shot("smart-settings-corrections")
        click("Togli le tue correzioni")
        assertEquals(0, model.preferences.eventCorrections.size)
        check(rule.onAllNodesWithText("Togli le tue correzioni").fetchSemanticsNodes().isEmpty())
    }

    /** Le scadenze di una comunicazione e del suo allegato: dalla Bacheca alla Dashboard e al promemoria. */
    @Test
    fun noticeDates() {
        startDemo()
        waitFor("bacheca") { model.notices.size > 3 }
        click("Tu")
        scrollTo("Bacheca")
        click("Bacheca")
        shot("notice-00-list")
        click("Circ. 45 – Uscita didattica al Museo della Scienza")
        waitForText("Da ricordare")
        // Il modulo da consegnare è solo nel PDF allegato, che con una rete a consumo (quella finta delle prove) si scarica a mano.
        waitForText("Da pagare · € 18")
        check(rule.onAllNodesWithText("Da consegnare").fetchSemanticsNodes().isEmpty())
        shot("notice-00b-metered")
        click("Cerca le scadenze negli allegati")
        waitForText("Da consegnare")
        waitForText("Uscita didattica")
        shot("notice-01-dates")
        dark(true)
        shot("notice-01b-dates-dark")
        dark(false)
        rule.onAllNodesWithContentDescription("Ricordamelo")[0].performClick()
        settle(1500)
        val reminder = model.noticeDates.reminders.single()
        assertEquals("Da consegnare", reminder.date.title)
        shot("notice-02-reminded")
        clickDescription("Indietro")
        waitForText("Bacheca")
        shot("notice-03-list")

        openDay(reminder.date.day)
        scrollTo("Ultimo giorno · Dalla Bacheca")
        shot("notice-04-dashboard")
        val event = model.agenda.single { it.notice != null }
        val plan = com.bcw.classeviva.data.Reminders.plan(model.agenda, 18, emptySet())
        assertEquals(true, plan.any { "Dalla Bacheca" !in it.title && reminder.noticeTitle in it.body })
        text(event.title).performTouchInput { longClick() }
        settle()
        waitForText("Apri la comunicazione")
        shot("notice-05-menu")
        click("Togli il promemoria")
        assertEquals(0, model.noticeDates.reminders.size)
        assertNull(model.agenda.firstOrNull { it.notice != null })
    }

    /** Riassunto, "Cosa studiare" e piano di studio. */
    @Test
    fun studyTools() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() }
        shot("study-01-dashboard")
        check(rule.onAllNodesWithText("Piano di studio").fetchSemanticsNodes().isEmpty()) { "Il piano di studio è solo in Tu" }
        rule.runOnUiThread { model.preferences.set("smartSummary", false) }
        settle(800)
        shot("study-01b-no-summary")
        rule.runOnUiThread { model.preferences.set("smartSummary", true) }
        val exam = example(4)
        openDay(exam.day)
        scrollTo("Cosa studiare")
        shot("study-02-link")
        click("Cosa studiare")
        waitForText("Argomenti a lezione")
        shot("study-03-guide")
        scrollTo("Cerca altro materiale")
        shot("study-04-guide-bottom")
        click("Esercizi")
        dark(true)
        shot("study-04b-guide-dark")
        dark(false)
        back()
        click("Tu")
        scrollTo("Piano di studio")
        click("Piano di studio")
        waitForText("Verifiche in arrivo")
        shot("study-05-plan")
        scrollTo("Giorni liberi")
        shot("study-06-plan-bottom")
        click("Dom")
        assertEquals(setOf(7), model.preferences.studyDaysOff)
        check(model.studyPlan.sessions.none { it.day.dayOfWeek.value == 7 && model.studyPlan.sessions.count { s -> s.test.id == it.test.id } > 1 })
    }

    @Test
    fun forecast() {
        startDemo()
        click("Voti")
        // Sul grafico dell'andamento, con sotto la pagina dei dettagli.
        scrollTo("Previsione")
        shot("forecast-01")
        // Trascinando fino in fondo al grafico si legge la previsione al posto della media.
        val link = rule.onNode(androidx.compose.ui.test.hasContentDescription("Previsione:", substring = true)).fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput { down(androidx.compose.ui.geometry.Offset(link.right - 60f, link.top - 200f)) }
        waitFor("previsione letta") { rule.onAllNodesWithText("ultimo voto").fetchSemanticsNodes().isEmpty() && rule.onAllNodesWithText(com.bcw.classeviva.ui.components.forecastRange(model.forecastReport(null, null)!!.forecast)).fetchSemanticsNodes().isNotEmpty() }
        shot("forecast-01b-touch")
        rule.onRoot().performTouchInput { up() }
        waitForText("ultimo voto")
        dark(true)
        shot("forecast-02-dark")
        dark(false)
        click("Previsione")
        waitForText("Previsione della media")
        waitForText("Materie contate")
        shot("forecast-03-page")
        val report = model.forecastReport(null, null)!!
        val (subject, own) = report.subjects.first { it.second != null }
        scrollTo("Prove contate")
        shot("forecast-04-page-bottom")
        scrollTo(subject.name)
        rule.onAllNodesWithText(subject.name).onFirst().performClick()
        waitForText("Voti usati")
        waitForText("Prossimo voto atteso")
        shot("forecast-05-subject")
        dark(true)
        shot("forecast-06-subject-dark")
        dark(false)
        assertEquals(subject.grades.count { it.countsTowardAverage }, model.forecastReport(subject.subjectId, null)!!.basis!!.grades.size)
        assertEquals(own, model.forecastReport(subject.subjectId, null)!!.forecast, "La stessa previsione nelle due pagine")
        back()
        back()
        click("Materie")
        click(subject.name)
        scrollTo("Previsione")
        shot("forecast-07-detail")
        rule.runOnUiThread { model.preferences.set("smartForecast", false) }
        waitFor("previsione tolta") { rule.onAllNodesWithText("Previsione").fetchSemanticsNodes().isEmpty() }
    }

    /** La ricerca a frasi: chip di ciò che ha capito, errori di battitura, argomenti delle lezioni. */
    @Test
    fun search() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.grades.isNotEmpty() }
        fun type(text: String) {
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement(text)
            settle(1200)
        }
        click("Cerca nel registro")
        waitForText("Prova a scrivere")
        shot("search-01-empty")
        type("verfiche di matemaitca a genaio")
        waitForText("Gennaio")
        shot("search-02-phrase")
        check(rule.onAllNodesWithText("Compito in classe di matematica sui logaritmi", substring = true).fetchSemanticsNodes().isNotEmpty())
        click("Gennaio")
        settle(800)
        check(rule.onAllNodesWithText("Gennaio").fetchSemanticsNodes().isEmpty()) { "Il chip toglie il mese" }
        type("voti sotto il 6")
        waitForText("Sotto il 6")
        shot("search-03-grades")
        type("lezioni di storia")
        waitForText("Lezioni")
        waitFor("lezioni") { model.hasAllLessons() }
        settle(1500)
        shot("search-04-lessons")
        dark(true)
        shot("search-05-dark")
        dark(false)
        type("ornitorinco")
        waitFor("nessun risultato") { rule.onAllNodesWithText("Nessun risultato", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("search-06-empty")
        rule.runOnUiThread { model.preferences.set("smartSearch", false) }
        type("voti sotto il 6")
        waitFor("nessun risultato") { rule.onAllNodesWithText("Nessun risultato", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Un modello che scrive, finto: risponde come farebbe quello vero alle domande di `SmartPrompts`. */
    private class FakeGenerator(override val isRemote: Boolean) : TextGenerator {
        override val id = if (isRemote) "fake-cloud" else "fake"
        val prompts = java.util.Collections.synchronizedList(mutableListOf<String>())
        override suspend fun generate(prompt: String, maxTokens: Int): String {
            prompts += prompt
            return when {
                prompt.startsWith("Leggi gli avvisi") -> Regex("^(\\d+)\\. (.*)$", RegexOption.MULTILINE).findAll(prompt).joinToString("\n") { "${it.groupValues[1]} ${if ("Orale" in it.value) "V" else "E"}" }
                // La materia che a quell'ora c'è stata più volte.
                prompt.startsWith(TIMETABLE) -> Regex("^ora (\\d+): ([A-Z+]+|nessuna lezione) ", RegexOption.MULTILINE).findAll(prompt).joinToString("\n") { "${it.groupValues[1]} ${it.groupValues[2].replace("nessuna lezione", "-")}" }
                prompt.startsWith("Uno studente cerca") -> "termodinamica, macchine termiche, calore"
                else -> "0"
            }
        }

        companion object { const val TIMETABLE = "Queste sono le materie che una classe" }
    }

    @Test
    fun engines() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.lastUpdated != null }
        assertEquals(SmartQuestion.IsTest, example(5).smart!!.question)
        // Il modello risponde alla domanda che le regole farebbero all'utente.
        val local = FakeGenerator(false)
        rule.runOnUiThread { model.smart.testGenerator = local; model.smart.refresh() }
        waitFor("risposta del modello") { example(5).smart?.source == SmartSource.model }
        assertEquals(AgendaKind.test, example(5).kind)
        // Dopo l'agenda tocca alle frasi del riassunto e agli argomenti delle prove: con il computer carico possono tardare.
        waitFor("argomenti delle prove") { local.prompts.any { it.startsWith("La prossima verifica") } }
        settle(1500)
        val asked = local.prompts.size
        rule.runOnUiThread { model.smart.refresh() }
        settle(1500)
        assertEquals(asked, local.prompts.size, "Ciò che è già stato letto non si chiede di nuovo: ${local.prompts.drop(asked)}")

        fun type(text: String) {
            rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement(text)
            settle(1500)
        }
        // Con un modello sul telefono la ricerca per significato parte da sola…
        click("Cerca nel registro")
        type("treno a vapore")
        waitFor("lezioni") { model.hasAllLessons() }
        waitForText("Per significato")
        settle(1500)
        shot("engine-01-meaning")
        check(rule.onAllNodesWithText("Macchine termiche", substring = true).fetchSemanticsNodes().isNotEmpty() || rule.onAllNodesWithText("Termodinamica", substring = true).fetchSemanticsNodes().isNotEmpty())
        // …con un servizio solo toccando il pulsante.
        val remote = FakeGenerator(true)
        rule.runOnUiThread {
            model.smart.saveCloud(CloudSettings("https://api.esempio.com/v1", "modello", "chiave"))
            model.smart.testGenerator = remote
        }
        type("motore a scoppio")
        waitForText("Cerca anche per significato")
        check(remote.prompts.none { "motore a scoppio" in it }) { "La ricerca è partita senza chiederlo" }
        dark(true)
        shot("engine-02-ask-dark")
        dark(false)
        click("Cerca anche per significato")
        waitForText("Per significato")
        check(remote.prompts.any { "motore a scoppio" in it })
        shot("engine-03-cloud")
        rule.runOnUiThread { model.smart.testGenerator = null; model.smart.deleteCloud() }
    }

    /** Impostazioni › Debug › Modello: il prompt, ciò che il modello vede, i parametri, le prove e le ultime domande. */
    @Test
    fun debugModel() {
        try {
            rule.runOnUiThread { DebugOverrides.menuVisible = true }
            startDemo()
            waitFor("materie") { model.subjects.isNotEmpty() && model.lastUpdated != null }
            val local = FakeGenerator(false)
            rule.runOnUiThread { model.smart.testGenerator = local; model.smart.refresh() }
            waitFor("risposta del modello") { example(5).smart?.source == SmartSource.model }
            settle(1500)
            val before = local.prompts.toList()

            click("Tu")
            clickDescription("Impostazioni")
            scrollTo("Debug")
            click("Debug")
            scrollTo("Domande e parametri")
            shot("debug-model-0-menu")
            click("Domande e parametri")
            waitForText("Al lavoro")
            shot("debug-model-1")
            scrollTo("Temperatura")
            shot("debug-model-2-values")
            scrollTo("Domanda libera")
            shot("debug-model-3-free")

            // Una domanda: si cambia il prompt e lo si prova, con i testi d'esempio e con quelli del registro.
            scrollTo("Avvisi dell'agenda")
            click("Avvisi dell'agenda")
            waitForText("Prompt")
            shot("debug-model-4-task")
            fun field(n: Int) = rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[n]
            field(0).performTextReplacement("Leggi gli avvisi e rispondi V o E.")
            settle(500)
            waitForText("Manca {avvisi}: il modello non vede quei dati.")
            shot("debug-model-5-missing")
            field(0).performTextReplacement("Leggi gli avvisi, V o E:\n{avvisi}")
            settle(500)
            check(!shows("Manca {avvisi}: il modello non vede quei dati."))
            scrollTo("Materia dell'avviso")
            click("Materia dell'avviso")
            shot("debug-model-6-seen")
            scrollTo("Chiedi")
            click("Chiedi")
            waitForText("BCW ha capito")
            assertEquals("Leggi gli avvisi, V o E:\n1. Verifica di storia sul Risorgimento\n2. Sentirò chi manca sul capitolo 4\n3. Portare il modulo firmato per la gita", local.prompts.last())
            shot("debug-model-7-answer")
            click("Prendi dal registro")
            click("Domanda completa")
            shot("debug-model-8-register")
            clickDescription("Indietro")

            // La Dashboard rilegge con la domanda nuova solo quando lo si chiede.
            scrollTo("Cambiata")
            shot("debug-model-9-changed")
            check(before.all { it.startsWith("Leggi gli avvisi di un registro") || !it.startsWith("Leggi gli avvisi") })
            scrollTo("Rileggi tutto")
            click("Rileggi tutto")
            waitFor("domanda nuova") { local.prompts.any { it.startsWith("Leggi gli avvisi, V o E:\n1. ") && " · " !in it.take(20) && "Risorgimento" !in it } }
            scrollTo("Ripristina domande e parametri")
            click("Ripristina domande e parametri")
            check(SmartDebug.tuning.isDefault)
            scrollTo("Ultime domande")
            click("Ultime domande")
            waitFor("ultime domande") { shows("Avvisi dell'agenda") }
            click("Avvisi dell'agenda")
            dark(true)
            shot("debug-model-10-log-dark")
            dark(false)
            clickDescription("Indietro")

            // L'orario ha la sua prova, con le lezioni già scaricate.
            scrollTo("Orario dalle lezioni")
            click("Orario dalle lezioni")
            scrollTo("Prova")
            click("Scarica le ultime 8 settimane")
            waitFor("lezioni") { shows("Giorno") }
            scrollTo("Chiedi")
            click("Chiedi")
            waitForText("BCW ha capito")
            check(shows("1ª ora"))
            shot("debug-model-11-timetable")
        } finally {
            rule.runOnUiThread {
                model.smart.testGenerator = null
                SmartDebug.clearLog()
                DebugOverrides.reset()
                DebugOverrides.menuVisible = false
            }
        }
    }

    /** Tu › Materie e docenti: i nomi corti proposti, quelli scritti a mano e dove si vedono. */
    @Test
    fun subjectNames() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.grades.isNotEmpty() }
        fun lesson(title: String) = com.bcw.classeviva.data.timetable.TimetableEntry(weekday = 1, start = 480, end = 540, title = title, subjectId = 102)
        rule.runOnUiThread { model.timetable.applyEntries(listOf(lesson("Lingua e cultura latina"), lesson("Il mio latino").copy(weekday = 2)), com.bcw.classeviva.data.timetable.GenerationSettings(), true) }
        click("Tu")
        scrollTo("Materie e docenti")
        click("Materie e docenti")
        waitForText("Nomi più corti")
        shot("names-01-card")
        dark(true)
        shot("names-01b-card-dark")
        dark(false)
        click("Vedi i nomi")
        waitForText("Nomi delle materie")
        shot("names-02-sheet")
        // Il campo di "Fisica" con il nome di un'altra materia: non si salva.
        val fields = { rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()) }
        fields()[3].performTextReplacement("Latino")
        settle(500)
        waitForText("Un'altra materia si chiama già così.")
        shot("names-03-duplicate")
        click("Salva")
        check(model.preferences.subjectNames.names.isEmpty()) { "Ha salvato due materie con lo stesso nome" }
        fields()[3].performTextReplacement("Fisica Rossi")
        settle(500)
        click("Salva")
        settle(1500)
        assertEquals(listOf("Italiano", "Latino", "Matematica", "Fisica Rossi", "Inglese"), model.subjects.sortedBy { it.order }.take(5).map { it.name })
        check(rule.onAllNodesWithText("Nomi più corti").fetchSemanticsNodes().isEmpty()) { "La proposta resta dopo averla accettata" }
        shot("names-04-renamed")
        assertEquals("Latino", model.grades.first { it.subjectId == 102L }.subjectName)
        assertEquals("Lingua e cultura latina", model.subjects.first { it.id == 102L }.registerName)
        assertEquals(listOf("Latino", "Il mio latino"), model.timetable.timetable.entries.map { it.title }, "Cambia il nome della materia, non uno scritto a mano")
        // Dalla pagina di una materia: solo il suo nome.
        click("Fisica Rossi")
        clickDescription("Rinomina la materia")
        waitForText("Sul registro: Fisica")
        shot("names-05-single")
        clickDescription("Torna al nome del registro")
        click("Salva")
        settle(1500)
        assertEquals("Fisica", model.subjects.first { it.id == 104L }.name)
        waitForText("Fisica")
    }

    /**
     * Il foglio della generazione cambia altezza senza scatti: aprendo, chiudendo e togliendo un intervallo si muove in
     * modo continuo e, una volta fermo, non salta più. Cambiando una scelta della frase non si muove affatto.
     */
    @Test
    fun generatorFrames() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.lastUpdated != null }
        rule.runOnUiThread { model.smart.testGenerator = FakeGenerator(false) }
        click("Orario")
        clickDescription("Aggiungi o modifica")
        click("Genera dalle lezioni")
        waitForText("Prima ora")
        settle(1500)
        fun top() = rule.onNodeWithText("Genera l'orario").fetchSemanticsNode().positionInRoot.y
        /** L'altezza del titolo del foglio a ogni fotogramma dopo il tocco. */
        fun frames(name: String, tap: () -> Unit): List<Float> {
            rule.mainClock.autoAdvance = false
            val positions = mutableListOf(top())
            tap()
            repeat(75) { rule.mainClock.advanceTimeByFrame(); positions += top() }
            rule.mainClock.autoAdvance = true
            settle(500)
            println("generatore $name: " + positions.joinToString { it.toInt().toString() })
            return positions
        }
        fun smooth(name: String, positions: List<Float>) {
            val steps = positions.zipWithNext { a, b -> abs(b - a) }
            val total = abs(positions.last() - positions.first())
            check(total > 20f) { "$name: il foglio non si è mosso" }
            check(steps.max() < total * 0.4f) { "$name: uno scatto di ${steps.max()} su $total" }
            val still = steps.windowed(3).withIndex().firstOrNull { (i, w) -> i > steps.indexOfFirst { it > 1f } && w.all { it < 0.5f } }?.index ?: steps.size
            check(steps.drop(still).all { it < 3f }) { "$name: si muove ancora dopo essersi fermato" }
        }
        smooth("primo intervallo", frames("primo intervallo") { rule.onNodeWithText("Aggiungi intervallo").performClick() })
        smooth("chiusura", frames("chiusura") { rule.onNodeWithText("10:50 · 10 min").performClick() })
        // Il secondo manda a capo le etichette: anche quella riga si apre e si chiude con la molla.
        smooth("secondo intervallo", frames("secondo intervallo") { rule.onNodeWithText("Aggiungi intervallo").performClick() })
        smooth("tolto", frames("tolto") { rule.onNodeWithContentDescription("Rimuovi l'intervallo").performClick() })
        for (choice in listOf("BCW", "Il modello")) {
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Chi ricava l'orario:", substring = true)).performClick()
            settle(800)
            val before = top()
            val moved = frames(choice) { rule.onAllNodesWithText(choice).onLast().performClick() }
            check(moved.all { abs(it - before) < 1f }) { "Scegliendo $choice il foglio cambia altezza" }
        }
        rule.runOnUiThread { model.smart.testGenerator = null }
    }

    /** L'orario ricavato dal modello che scrive, con i nomi corti; senza risposta decide l'algoritmo. */
    @Test
    fun modelTimetable() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.lastUpdated != null }
        val fake = FakeGenerator(false)
        rule.runOnUiThread { model.smart.testGenerator = fake }
        click("Orario")
        clickDescription("Aggiungi o modifica")
        click("Genera dalle lezioni")
        waitForText("Prima ora")
        shot("generator-01-model")
        // Un tocco tra la terza e la quarta ora mette l'intervallo lì; il cestino lo toglie, il pulsante ne propone uno.
        rule.onNode(androidx.compose.ui.test.hasContentDescription("6 ore da 60 minuti", substring = true)).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * 0.3f)) }
        waitForText("10:50 · 10 min")
        clickDescription("Rimuovi l'intervallo")
        waitFor("intervallo tolto") { rule.onAllNodesWithText("10:50 · 10 min").fetchSemanticsNodes().isEmpty() }
        click("Aggiungi intervallo")
        settle(1200)
        shot("generator-01b-break")
        click("Il modello")
        waitForText("Tiene le materie che si ripetono alla stessa ora")
        shot("generator-01c-menu")
        rule.onAllNodesWithText("Il modello").onLast().performClick()
        // Le scelte più lunghe stanno comunque nella loro riga, con le parole che le seguono.
        rule.runOnUiThread { model.preferences.set("timetableShortNames", false) }
        rule.onNodeWithContentDescription("Lezioni da esaminare: le ultime 6 settimane").performClick()
        click("Le ultime 10 settimane")
        settle(800)
        shot("generator-01e-long")
        val words = rule.onNodeWithText("per le materie").fetchSemanticsNode().boundsInRoot
        val names = rule.onNodeWithContentDescription("Nomi delle materie: i nomi del registro").fetchSemanticsNode().boundsInRoot
        check(words.center.y in names.top..names.bottom && words.right <= rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().fetchSemanticsNode().boundsInRoot.right) { "Una scelta per riga: $names, $words" }
        rule.runOnUiThread { model.preferences.set("timetableShortNames", true) }
        dark(true)
        shot("generator-01d-dark")
        dark(false)
        click("Crea l'anteprima")
        waitFor("bozza del modello") { rule.onAllNodesWithText("L'ha ricavato il modello", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("generator-02-draft")
        check(fake.prompts.count { it.startsWith(FakeGenerator.TIMETABLE) } in 5..6) { "Una domanda per ogni giorno di scuola" }
        val titles = model.timetable.draft!!.entries.map { it.title }.toSet()
        check("Latino" in titles && titles.none { it.startsWith("Lingua") || it.startsWith("Scienze motorie") }) { titles.toString() }
        rule.runOnUiThread { model.smart.testGenerator = null }
    }

    @Test
    fun engineSettings() {
        startDemo()
        openModel()
        // Robolectric non ha Gemini Nano né il processore di un telefono: restano le regole e il servizio.
        waitFor("telefono senza modelli") { shows("Questo telefono non può usare un modello suo", substring = true) }
        check(!shows("Gemini Nano") && !shows("Gemma 4"))
        shot("engine-11-unsupported")
        // I dialoghi con i campi di testo non si possono aprire con Robolectric (AGENTS.md, sezione 4): il servizio si
        // salva direttamente, e toccandolo senza consenso si vede solo la scelta di prima.
        rule.runOnUiThread { model.smart.saveCloud(CloudSettings(" api.esempio.com/v1/ ", "modello-piccolo", "chiave-segreta")) }
        settle(800)
        waitForText("api.esempio.com · modello-piccolo")
        assertEquals(EngineKind.rules, model.smart.effective, "Senza consenso il servizio non si usa")
        click("Servizio con la tua chiave")
        waitForText("Mandare i testi a api.esempio.com?")
        shot("engine-13-consent")
        assertEquals(EngineKind.rules, model.smart.effective)
        click("Accetto")
        settle(1000)
        assertEquals(EngineKind.cloud, model.smart.effective)
        waitForText("I testi che servono vanno lì, senza passare da BCW.")
        shot("engine-14-cloud")
        check(!shows("Rivedi cosa esce")) { "Il consenso c'è già" }
        clickDescription("Indietro")
        waitForText("I testi che servono vanno a api.esempio.com")
        shot("engine-14b-cloud-page")
        click("Cambia")
        waitForText("Elimina la chiave")
        dark(true)
        shot("engine-15-cloud-dark")
        check(rule.onAllNodesWithText("chiave-segreta", substring = true).fetchSemanticsNodes().isEmpty())
        click("Elimina la chiave")
        settle(800)
        assertEquals(EngineKind.rules, model.smart.effective)
        check(!model.smart.cloud.isComplete)
    }

    /** Il telefono delle prove dei modelli: a 64 bit e con 8 GB di memoria. */
    private fun capablePhone() {
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", arrayOf("arm64-v8a", "armeabi-v7a"))
        org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.app.ActivityManager::class.java))
            .setMemoryInfo(android.app.ActivityManager.MemoryInfo().apply { totalMem = 7_600_000_000; availMem = 3_000_000_000 })
    }

    /** Introduzione: che cosa fanno le funzioni intelligenti, la scelta del modello, il download e che cosa cambia. */
    @Test
    fun onboardingModel() {
        capablePhone()
        val smart = model.smart
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.downloadable }
        settle(3000)
        click("Inizia")
        text("Viola").performClick()
        settle(1800)
        repeat(5) { click("Continua") }
        waitForText("BCW ti dà una mano")
        waitForText("Dati di esempio, non veri.")
        shot("onboarding-smart-1")
        // L'esempio segue gli interruttori.
        click("Riassunto della giornata")
        check(!model.preferences.smartSummary)
        click("Riconosci verifiche e compiti")
        check(!model.preferences.smartEvents)
        shot("onboarding-smart-2-off")
        click("Riassunto della giornata")
        click("Riconosci verifiche e compiti")
        click("Continua")

        // Dove Gemini Nano non c'è si consiglia Gemma 4.
        waitForText("Aggiungi un modello")
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
        settle()
        assertEquals(DeviceModel.gemma, smart.recommended)
        check(shows("Consigliato") && !shows("Gemini Nano"))
        shot("onboarding-model-0-gemma")
        // Su un Galaxy S24, sotto il selettore, anche come averlo.
        val phone = android.os.Build.MODEL
        org.robolectric.shadows.ShadowBuild.setModel("SM-S928B")
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unknown }
        settle()
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
        waitForText("Scopri come usare Gemini Nano su questo Galaxy")
        shot("onboarding-model-0c-enable-nano")
        org.robolectric.shadows.ShadowBuild.setModel(phone)
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unknown }
        settle()
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
        settle()
        check(!shows("Scopri come usare Gemini Nano su questo Galaxy"))
        // Che cosa aggiunge un modello: in fondo, due etichette per riga.
        rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
        shot("onboarding-model-0b-extras")
        check(listOf("Avvisi ambigui", "Ricerca estesa", "Orario preciso", "Nomi più corti").all { shows(it) })
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.8f) }
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.downloadable }
        settle()

        // Si parte dalle regole; Gemini Nano, che è già di Android, è quello consigliato.
        assertEquals(EngineKind.rules, smart.effective)
        assertEquals(DeviceModel.nano, smart.recommended)
        check(shows("Consigliato") && shows("Gemma 4") && shows("Servizio con la tua chiave"))
        shot("onboarding-model-1-rules")
        click("Gemini Nano")
        waitForText("Scarica Gemini Nano")
        shot("onboarding-model-2-nano")
        // Con Gemma il pulsante lo scarica; poi si può andare avanti.
        click("Gemma 4")
        waitForText("Scarica Gemma 4")
        assertEquals(DeviceModel.gemma, smart.deviceModel)
        shot("onboarding-model-3-gemma")
        check(!shows("Continua"))
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Downloading(0.42f) }
        waitForText("403 MB di 960 MB. Puoi uscire da BCW: il download continua.")
        shot("onboarding-model-4-downloading")
        dark(true)
        shot("onboarding-model-5-dark")
        dark(false)
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Paused(0.42f) }
        waitForText("Riprendi il download")
        shot("onboarding-model-5b-paused")
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Failed("Il file scaricato è rovinato. Riprova.") }
        waitForText("Il file scaricato è rovinato. Riprova.")
        shot("onboarding-model-6-failed")
        // Il servizio chiede prima il consenso (i suoi dati sono salvati qui: il dialogo con i campi non si apre con
        // Robolectric): annullando resta la scelta di prima.
        rule.runOnUiThread { smart.saveCloud(CloudSettings("api.esempio.com/v1", "modello-piccolo", "chiave-segreta")) }
        click("Servizio con la tua chiave")
        waitForText("Mandare i testi a api.esempio.com?")
        click("Annulla")
        assertEquals(EngineKind.device, smart.effective)
        // Mentre si scarica l'orario e la fine lo dicono.
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Downloading(0.6f); smart.nano.testState = GeminiNano.State.unavailable }
        settle()
        click("Continua")
        click("Prova la demo")
        settle(3000)
        click("No, grazie")
        waitForText("Gemma 4 si sta ancora scaricando: per ora l'orario lo ricava BCW con le regole.")
        shot("onboarding-model-7-timetable")
        click("Lo farò dopo")
        waitFor("fine") { rule.onAllNodesWithText("quando è pronto si accende da solo", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("onboarding-model-8-done")
        rule.runOnUiThread { smart.gemma.testState = null; smart.nano.testState = null; smart.choose(EngineKind.rules) }
    }

    /** I due passaggi sugli schermi larghi. */
    @Test
    @org.robolectric.annotation.Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun onboardingModelWide() {
        capablePhone()
        settle(3000)
        click("Inizia")
        text("Blu").performClick()
        settle(1800)
        repeat(5) { click("Continua") }
        waitForText("BCW ti dà una mano")
        shot("onboarding-smart-wide")
        click("Continua")
        waitForText("Aggiungi un modello")
        click("Gemma 4")
        waitForText("Scarica Gemma 4")
        shot("onboarding-model-wide")
        rule.runOnUiThread { model.smart.choose(EngineKind.rules) }
    }

    /** Un telefono con Gemini Nano e abbastanza memoria per Gemma: si sceglie quale usare, e si scarica Gemma. */
    @Test
    fun deviceModels() {
        capablePhone()
        startDemo()
        val smart = model.smart
        // Android dice a che punto è il download, ma non sempre: senza un totale niente percentuali inventate.
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.downloading }
        openModel()
        click("Gemini Nano")
        waitForText("Android scarica Gemini Nano…")
        waitForText("Android non dice ancora a che punto è. Intanto puoi usare BCW.")
        assertEquals(moving, bar())
        rule.runOnUiThread { smart.nano.progress = GeminiNano.Progress(done = 640_000_000) }
        waitForText("640 MB finora: Android non dice quanto manca. Intanto puoi usare BCW.")
        shot("engine-18-nano-unknown")
        rule.runOnUiThread { smart.nano.progress = GeminiNano.Progress(done = 640_000_000, total = 1_900_000_000) }
        waitForText("640 MB di 1,9 GB. Intanto puoi usare BCW.")
        waitFor("la barra di Gemini Nano") { bar()?.let { it.current in 0.33f..0.34f } == true }
        shot("engine-19-nano-downloading")
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.ready }
        waitForText("Gemini Nano è pronto")
        assertEquals(listOf(DeviceModel.nano, DeviceModel.gemma), smart.deviceModels)
        assertEquals(DeviceModel.nano, smart.deviceModel, "Dove c'è Gemini Nano non serve scaricare niente")
        shot("engine-20-nano")

        click("Gemma 4")
        waitForText("Scarica Gemma 4")
        assertEquals(DeviceModel.gemma, smart.deviceModel)
        check(smart.generator() === smart.nano) { "Finché Gemma non è pronto lavora Gemini Nano" }
        // Qui Gemini Nano non c'è davvero, quindi le domande falliscono: l'errore sta solo sotto di lui.
        waitFor("errore di Gemini Nano") { smart.errorOf(smart.nano) != null }
        check(!shows("Non ha risposto"))
        shot("engine-21-gemma")
        clickDescription("Indietro")
        waitForText("Da scaricare: intanto lavora Gemini Nano")
        shot("engine-21b-gemma-page")
        click("Cambia")
        waitForText("Scarica Gemma 4")
        quiet()
        // Senza Wi-Fi si chiede prima.
        val network = org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.net.ConnectivityManager::class.java))
        network.setDefaultNetworkActive(true)
        click("Scarica Gemma 4")
        settle(600)
        if (com.bcw.classeviva.util.isMetered(rule.activity)) {
            waitForText("Scaricare con la rete mobile?")
            shot("engine-22-metered")
            click("Aspetta il Wi-Fi")
        }
        // Il download vero qui non parte: si toglie, o resterebbe in coda per le prove dopo.
        // La barra c'è dal primo momento: finché non arriva niente si muove da sola.
        rule.runOnUiThread { smart.gemma.stopDownload(); smart.gemma.testState = GemmaModel.State.Waiting(0f, needsWifi = false) }
        waitForText("Sta per partire…")
        assertEquals(moving, bar())
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Downloading(0f) }
        waitForText("0 MB di 960 MB. Puoi uscire da BCW: il download continua.")
        assertEquals(moving, bar())
        shot("engine-22b-starting")
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Downloading(0.02f) }
        waitForText("19 MB di 960 MB. Puoi uscire da BCW: il download continua.")
        shot("engine-22c-first")
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Downloading(0.42f) }
        waitForText("403 MB di 960 MB. Puoi uscire da BCW: il download continua.")
        waitFor("la barra di Gemma") { bar()?.let { it.current in 0.41f..0.43f } == true }
        check(shows("Sospendi") && shows("Ferma"))
        shot("engine-22d-downloading")
        dark(true)
        shot("engine-23-downloading-dark")
        clickDescription("Indietro")
        waitForText("Si sta scaricando: intanto lavora Gemini Nano")
        check(bar() != null)
        shot("engine-23b-downloading-page-dark")
        click("Cambia")
        waitForText("Sospendi")
        // "Ferma" annulla: prima dice che cosa si perde, e propone di sospendere.
        val part = com.bcw.classeviva.data.smart.engine.ModelFile(rule.activity).part
        part.parentFile!!.mkdirs()
        java.io.RandomAccessFile(part, "rw").use { it.setLength(403_000_000) }
        click("Ferma")
        waitForText("Fermare il download?")
        check(rule.onAllNodesWithText("Sospendi").fetchSemanticsNodes().size == 2)
        shot("engine-23c-stop-dark")
        dark(false)
        shot("engine-23d-stop")
        click("Indietro")
        waitFor("dialogo chiuso") { !shows("Fermare il download?") }
        check(part.exists()) { "Tornando indietro non si cancella niente" }
        // Sospeso: quanto c'è già, e da qui si riprende o si annulla.
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Paused(0.42f) }
        waitForText("Download sospeso")
        check(shows("Riprendi") && shows("Ferma"))
        shot("engine-23e-paused")
        clickDescription("Indietro")
        settle(600)
        shot("engine-23f-paused-page")
        click("Cambia")
        waitForText("Riprendi")
        click("Ferma")
        waitForText("Fermare il download?")
        check(!shows("Sospendi"))
        // Quello del dialogo, sopra la pagina.
        rule.onAllNodesWithText("Ferma").onLast().performClick()
        waitFor("file tolto") { !part.exists() }
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Checking }
        waitForText("Controllo il file…")
        waitFor("la barra che si muove da sola") { bar() == moving }
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Failed("Il file scaricato è rovinato. Riprova.") }
        waitForText("Il file scaricato è rovinato. Riprova.")
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Ready }
        waitForText("Gemma 4 è pronto")
        check(smart.generator() === smart.gemma)
        check(shows("Elimina Gemma 4"))
        shot("engine-24-ready")
        // Tornando a Gemini Nano il file si può togliere anche da lì.
        click("Gemini Nano")
        settle(600)
        check(smart.generator() === smart.nano)
        check(rule.onAllNodesWithText("Elimina Gemma 4").fetchSemanticsNodes().isNotEmpty())

        // Un Gemini Nano in prova (Galaxy S24 con l'anteprima di AICore): si può scegliere, ma si consiglia Gemma.
        rule.runOnUiThread { smart.nano.testPreview = true }
        waitForText("È un modello in prova di Google: può essere più lento e sbagliare di più.")
        assertEquals(DeviceModel.gemma, smart.recommended)
        assertEquals(DeviceModel.nano, smart.deviceModel, "Chi l'ha scelto lo tiene")
        shot("engine-24b-nano-preview")
        rule.runOnUiThread { smart.nano.testPreview = null }

        // Un telefono senza Gemini Nano: niente scelta, solo Gemma.
        rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
        waitForText("Gemma 4 è pronto")
        assertEquals(DeviceModel.gemma, smart.deviceModel)
        check(!shows("Gemini Nano"))
        shot("engine-25-only-gemma")
        // Con le sole regole il modello scaricato si può togliere senza doverlo scegliere di nuovo.
        click("Solo regole")
        waitForText("Non lo usi e occupa 1,7 GB")
        shot("engine-26-unused-gemma")
        rule.runOnUiThread { smart.gemma.testState = GemmaModel.State.Missing }
        waitFor("riga tolta") { !shows("Elimina Gemma 4") }
        rule.runOnUiThread { smart.nano.testState = null; smart.gemma.testState = null; smart.choose(EngineKind.rules); SmartDebug.reset() }
    }

    /** La barra di un download in vista: `null` se non c'è, `Indeterminate` se si muove senza una percentuale. */
    private fun bar(): androidx.compose.ui.semantics.ProgressBarRangeInfo? = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
        .fetchSemanticsNodes().firstOrNull { it.boundsInRoot.width > 0 }?.config?.get(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo)
    private val moving = androidx.compose.ui.semantics.ProgressBarRangeInfo.Indeterminate

    /** Un Galaxy S24 senza Gemini Nano: al posto dell'opzione c'è il collegamento al procedimento per attivarlo (richiesta dell'utente). */
    @Test
    fun enableNano() {
        val phone = android.os.Build.MODEL
        fun phone(model: String) = org.robolectric.shadows.ShadowBuild.setModel(model)
        try {
            capablePhone()
            phone("SM-S928B")
            startDemo()
            val smart = model.smart
            rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
            openModel()
            waitForText("Scopri come usare Gemini Nano su questo Galaxy")
            check(!shows("Gemini Nano"))
            shot("engine-27-enable-nano")
            click("Scopri come usare Gemini Nano su questo Galaxy")
            val opened = org.robolectric.Shadows.shadowOf(rule.activity.application).nextStartedActivity
            assertEquals("https://bcw.kubos5.com/support/#gemini-nano-s24", opened.dataString)
            // Attivato, al posto del collegamento c'è l'opzione.
            rule.runOnUiThread { smart.nano.testPreview = true; smart.nano.testState = GeminiNano.State.ready }
            waitForText("In prova su questo telefono, da dove i testi non escono")
            settle()
            check(!shows("Scopri come usare Gemini Nano su questo Galaxy"))
            // Sugli altri telefoni non si promette niente.
            for ((name, can) in listOf("SM-S921B" to true, "SM-S926B" to true, "SM-S721B" to true, "SM-S938B" to false, "SM-A556B" to false, "Pixel 8" to false)) {
                phone(name)
                rule.runOnUiThread { smart.nano.testState = GeminiNano.State.unavailable }
                assertEquals(can, smart.nano.canBeEnabled, name)
            }
        } finally {
            phone(phone)
            rule.runOnUiThread { model.smart.nano.testState = null; model.smart.nano.testPreview = null }
        }
    }

    /** I modelli finti dicono di essere pronti ma non rispondono: senza domande le pagine non mostrano il loro errore. */
    private fun quiet() = rule.runOnUiThread { for (task in SmartTask.entries) SmartDebug[task] = false; model.smart.refresh() }

    private fun savePower(on: Boolean) = rule.runOnUiThread {
        org.robolectric.Shadows.shadowOf(rule.activity.getSystemService(android.os.PowerManager::class.java)).setIsPowerSaveMode(on)
        rule.activity.sendBroadcast(android.content.Intent(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
    }

    /**
     * Con il risparmio energetico un modello del telefono non riceve domande (richiesta dell'utente): restano le regole e ciò
     * che ha già letto, e riprende da solo quando finisce. Il servizio online e le regole vanno avanti.
     */
    @Test
    fun powerSaving() {
        capablePhone()
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() && model.lastUpdated != null }
        val smart = model.smart
        savePower(true)
        settle()
        check(!smart.isPaused) { "Le sole regole non vanno in pausa" }

        val local = FakeGenerator(false)
        rule.runOnUiThread { smart.testGenerator = local; smart.refresh() }
        settle(1500)
        check(smart.isPaused && smart.generator() == null && !smart.canWrite && smart.meaningSearch == com.bcw.classeviva.data.smart.engine.MeaningSearch.off)
        assertEquals(SmartQuestion.IsTest, example(5).smart!!.question, "Chiedono ancora le regole")
        kotlinx.coroutines.runBlocking {
            assertEquals(emptyMap(), smart.timetable(model.lessonsByDay.values.flatten()))
            assertEquals(emptyMap(), smart.subjectNames(listOf(com.bcw.classeviva.data.Subject(900, "TECNOLOGIE E PROGETTAZIONE DI SISTEMI", 0, emptyList()))))
            check(runCatching { smart.ask(null, "Prova", 20) }.exceptionOrNull() is com.bcw.classeviva.data.smart.engine.EnginePaused)
        }
        assertEquals(emptyList(), local.prompts.toList(), "Il modello del telefono ha lavorato con il risparmio energetico")
        assertNull(smart.errorOf(local), "Una pausa non è un errore")

        // Il servizio online risponde come sempre.
        val cloud = FakeGenerator(true)
        rule.runOnUiThread { smart.testGenerator = cloud; smart.refresh() }
        waitFor("risposta del servizio") { cloud.prompts.isNotEmpty() && example(5).smart?.source == SmartSource.model }
        check(!smart.isPaused)

        // Finito il risparmio il modello legge ciò che era rimasto indietro, senza che nessuno glielo chieda.
        rule.runOnUiThread { smart.testGenerator = local; smart.refresh() }
        settle(1000)
        assertEquals(SmartQuestion.IsTest, example(5).smart!!.question)
        savePower(false)
        waitFor("risposta del modello") { example(5).smart?.source == SmartSource.model }
        // Ricomincia: ciò che ha già letto resta, e non legge altro.
        savePower(true)
        waitFor("pausa") { smart.isPaused }
        val asked = local.prompts.size
        rule.runOnUiThread { smart.refresh() }
        settle(1500)
        assertEquals(SmartSource.model, example(5).smart?.source, "Le risposte già avute spariscono")
        assertEquals(asked, local.prompts.size)
        savePower(false)
        settle(1500)

        // A metà di una risposta si ferma subito.
        var stopped = false
        val slow = object : TextGenerator {
            override val id = "slow"
            override val isRemote = false
            override suspend fun generate(prompt: String, maxTokens: Int): String = try { kotlinx.coroutines.awaitCancellation() } finally { stopped = true }
        }
        rule.runOnUiThread { smart.testGenerator = slow }
        var paused: Throwable? = null
        val question = model.scope.launch { paused = runCatching { smart.ask(null, "Prova", 20) }.exceptionOrNull() }
        settle(500)
        check(!stopped)
        savePower(true)
        waitFor("risposta interrotta") { stopped && question.isCompleted }
        check(paused is com.bcw.classeviva.data.smart.engine.EnginePaused) { paused.toString() }

        // La pagina e quella del modello lo dicono; la generazione dell'orario anche.
        rule.runOnUiThread { smart.testGenerator = null; smart.nano.testState = GeminiNano.State.ready; smart.choose(DeviceModel.nano) }
        openSmartSettings()
        waitForText("In pausa con il risparmio energetico: intanto lavorano le regole")
        shot("power-01-page")
        click("Cambia")
        waitForText("In pausa")
        shot("power-02-model")
        dark(true)
        shot("power-02b-model-dark")
        dark(false)
        savePower(false)
        waitFor("fine della pausa") { !shows("In pausa") }
        rule.runOnUiThread { smart.nano.testState = null; smart.choose(EngineKind.rules) }
    }

    /** Le due pagine su un tablet: tre funzioni per riga. */
    @Test
    @org.robolectric.annotation.Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun smartSettingsWide() {
        capablePhone()
        startDemo()
        quiet()
        rule.runOnUiThread { model.smart.gemma.testState = GemmaModel.State.Ready; model.smart.choose(DeviceModel.gemma) }
        openSmartSettings()
        waitForText("Pronto. I testi non escono dal telefono")
        shot("smart-settings-wide")
        click("Cambia")
        waitForText("Gemma 4 è pronto")
        shot("smart-model-wide")
        rule.runOnUiThread { model.smart.gemma.testState = null; model.smart.choose(EngineKind.rules); SmartDebug.reset() }
    }

    /** Con il testo molto grande le funzioni sono una per riga. */
    @Test
    fun smartSettingsLargeText() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.6f)
        startDemo()
        openSmartSettings()
        shot("smart-settings-large-text")
        org.robolectric.RuntimeEnvironment.setFontScale(1f)
    }
}
