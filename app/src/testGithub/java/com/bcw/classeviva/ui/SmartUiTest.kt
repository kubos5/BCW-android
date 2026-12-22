package com.bcw.classeviva.ui

import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.EventChange
import com.bcw.classeviva.data.smart.SmartQuestion
import com.bcw.classeviva.data.smart.SmartSource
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

    @Test
    fun smartEvents() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() }
        // Un compito in classe senza materia: BCW ricava la materia e lo mostra come verifica.
        val exam = example(4)
        assertEquals(AgendaKind.test, exam.kind)
        assertEquals("Matematica", exam.subjectName)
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
        click("Tu")
        clickDescription("Impostazioni")
        click("Funzioni intelligenti")
        waitForText("Riconosci verifiche e compiti")
        shot("smart-settings")
        click("Togli le tue correzioni")
        assertEquals(0, model.preferences.eventCorrections.size)
        check(rule.onAllNodesWithText("Togli le tue correzioni").fetchSemanticsNodes().isEmpty())
    }

    /** Riassunto, "Cosa studiare" e piano di studio. */
    @Test
    fun studyTools() {
        startDemo()
        waitFor("materie") { model.subjects.isNotEmpty() }
        shot("study-01-dashboard")
        val exam = example(4)
        openDay(exam.day)
        scrollTo("Cosa studiare")
        shot("study-02-link")
        click("Cosa studiare")
        waitForText("Argomenti a lezione")
        shot("study-03-guide")
        scrollTo("Cerca su YouTube")
        shot("study-04-guide-bottom")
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
}
