package com.bcw.classeviva.ui

import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.EventChange
import com.bcw.classeviva.data.smart.SmartQuestion
import com.bcw.classeviva.data.smart.SmartSource
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.TextEmbedder
import com.bcw.classeviva.data.smart.engine.TextGenerator
import com.bcw.classeviva.data.smart.engine.Vectors
import com.bcw.classeviva.data.smart.hasAllLessons
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Le funzioni intelligenti della 4.2 con la demo (che ha qualche evento segnato male apposta). */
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
        waitForText("Motore")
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
        scrollTo("Togli le tue correzioni")
        shot("smart-settings")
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
        scrollTo("Previsione")
        shot("forecast-01")
        dark(true)
        shot("forecast-02-dark")
        dark(false)
        rule.runOnUiThread { model.preferences.set("smartForecast", false) }
        settle()
        check(rule.onAllNodesWithText("Previsione").fetchSemanticsNodes().isEmpty())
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
                prompt.startsWith("Queste sono le lezioni") -> Regex("^ora (\\d+): (.*)$", RegexOption.MULTILINE).findAll(prompt).joinToString("\n") { "${it.groupValues[1]} ${it.groupValues[2].split(" ").groupingBy { l -> l }.eachCount().maxByOrNull { e -> e.value }!!.key}" }
                prompt.startsWith("Uno studente cerca") -> "termodinamica, macchine termiche, calore"
                else -> "0"
            }
        }
    }

    /** Il modello di significato, finto: due argomenti ("vapore", "termiche") stanno vicini, il resto no. */
    private object FakeEmbedder : TextEmbedder {
        override val id = "fake-embedder"
        override suspend fun embed(texts: List<String>) = texts.map { t ->
            val heat = listOf("vapore", "termodinamica", "termiche").any { it in t.lowercase() }
            Vectors.shortened(FloatArray(Vectors.SIZE) { i -> if (i == 0) 1f else if (i == 1 && heat) 2f else if (i == 2 + (t.hashCode() and 63)) 0.4f else 0f })
        }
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
        // Dopo l'agenda tocca alle frasi del riassunto e agli argomenti delle prove.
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
        rule.runOnUiThread { model.smart.testGenerator = null; model.smart.testEmbedder = FakeEmbedder }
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
            model.smart.testEmbedder = null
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
        waitForText("Come ricavarlo")
        scrollTo("Ricavalo con il modello")
        shot("generator-01-model")
        scrollTo("Crea l'anteprima")
        click("Crea l'anteprima")
        waitFor("bozza del modello") { rule.onAllNodesWithText("L'ha ricavato il modello", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("generator-02-draft")
        check(fake.prompts.count { it.startsWith("Queste sono le lezioni") } in 5..6) { "Una domanda per ogni giorno di scuola" }
        val titles = model.timetable.draft!!.entries.map { it.title }.toSet()
        check("Latino" in titles && titles.none { it.startsWith("Lingua") || it.startsWith("Scienze motorie") }) { titles.toString() }
        rule.runOnUiThread { model.smart.testGenerator = null }
    }

    @Test
    fun engineSettings() {
        startDemo()
        openSmartSettings()
        shot("engine-10-settings")
        // Robolectric non ha Gemini Nano né un processore a 64 bit dei telefoni.
        click("Sul telefono")
        waitForText("Questo telefono non può usare un modello")
        shot("engine-11-unsupported")
        // I dialoghi con i campi di testo non si possono aprire con Robolectric (AGENTS.md, sezione 4): il servizio si
        // salva direttamente, e toccandolo senza consenso si vede solo la scelta di prima.
        rule.runOnUiThread { model.smart.saveCloud(CloudSettings(" api.esempio.com/v1/ ", "modello-piccolo", "chiave-segreta")) }
        settle(800)
        waitForText("api.esempio.com · modello-piccolo")
        assertEquals(EngineKind.device, model.smart.effective, "Senza consenso il servizio non si usa")
        click("Servizio con la tua chiave")
        waitForText("Mandare i testi a api.esempio.com?")
        shot("engine-13-consent")
        assertEquals(EngineKind.device, model.smart.effective)
        click("Accetto")
        settle(1000)
        assertEquals(EngineKind.cloud, model.smart.effective)
        waitForText("Il tuo servizio")
        shot("engine-14-cloud")
        check(rule.onAllNodesWithText("Rivedi cosa esce dal telefono").fetchSemanticsNodes().isEmpty()) { "Il consenso c'è già" }
        dark(true)
        shot("engine-15-cloud-dark")
        check(rule.onAllNodesWithText("chiave-segreta", substring = true).fetchSemanticsNodes().isEmpty())
        scrollTo("Elimina la chiave")
        click("Elimina la chiave")
        settle(800)
        assertEquals(EngineKind.rules, model.smart.effective)
        check(!model.smart.cloud.isComplete)
    }
}
