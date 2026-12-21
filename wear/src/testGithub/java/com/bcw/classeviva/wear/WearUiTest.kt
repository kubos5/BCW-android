package com.bcw.classeviva.wear

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.companion.NowScene
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.wear.data.WatchAgenda
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.ui.screens.dayTitle
import org.junit.After
import org.junit.Test
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Le schermate di BCW Companion con la demo, su uno schermo rotondo piccolo. */
open class WearUiTest : DemoUiHarness() {
    protected open val prefix = ""

    @After
    fun reset() = rule.runOnUiThread { DebugOverrides.reset() }

    private fun page(name: String, scrolls: Int = 1) {
        shot("$prefix$name")
        repeat(scrolls) { scroll(); shot("$prefix$name-${it + 2}") }
    }

    @Test
    fun access() {
        waitFor("la schermata di accesso") { model.phase == Phase.signedOut }
        page("accesso")
        tap("Classeviva")
        page("classeviva")
        back()
        tap("Account BCW")
        page("bcw")
    }

    @Test
    fun screens() {
        openDemo()
        page("home", 2)
        for (route in listOf(Route.TIMETABLE, Route.AGENDA, Route.GRADES, Route.NOTES, Route.ABSENCES, Route.CALENDAR, Route.ACCOUNTS, Route.SETTINGS)) {
            open(route)
            page("p-$route", if (route == Route.SETTINGS) 6 else 2)
            back()
        }
    }

    @Test
    fun details() {
        openDemo()
        open(Route.TIMETABLE)
        val lesson = model.timetable.entriesOn(WatchTimetable.defaultDay(model), includingDraft = false).first { !it.isBreak }
        tap(lesson.displayTitle)
        page("d-lezione", 2)
        back()
        tap(dayTitle(WatchTimetable.defaultDay(model)))
        page("d-data", 0)
        back(); back()
        open(Route.AGENDA)
        val event = WatchAgenda.days(model, Dates.today()).flatMap { it.events }.first { it.kind == AgendaKind.homework }
        tap(event.notes)
        page("d-compito")
        back(); back()
        open(Route.GRADES)
        tap("Medie delle materie")
        page("d-materie")
        tap(model.gradeBook.subjects(null).first().name)
        page("d-materia", 2)
    }

    @Test
    fun now() {
        openDemo()
        open(Route.NOW)
        for (scene in NowScene.entries) {
            act { DebugOverrides.scene = scene }
            shot("${prefix}adesso-${scene.name}")
        }
        back()
        act { DebugOverrides.scene = NowScene.longName }
        page("home-lezione", 0)
    }

    @Test
    fun debugMenu() {
        openDemo()
        open(Route.SETTINGS)
        reveal("Versione")
        repeat(7) { tap("Versione", 100) }
        assertTrue(DebugOverrides.menuVisible)
        tap("Debug")
        page("debug", 4)
        reveal("Ora simulata"); tap("Ora simulata")
        assertEquals(true, DebugOverrides.nowMinute != null)
        assertTrue(exists(TimeOfDay.string(DebugOverrides.nowMinute!!)))
        reveal("Adesso mostra"); tap("Adesso mostra")
        page("debug-scelta", 0)
        tap("Intervallo")
        assertEquals(NowScene.pause, DebugOverrides.scene)
        reveal("Togli tutte le prove"); tap("Togli tutte le prove")
        assertFalse(DebugOverrides.isActive)
    }

    @Test
    fun plusLocked() {
        openDemo()
        act { DebugOverrides.plus = DebugOverrides.PlusState.playStoreLocked }
        page("bcwplus")
        tap("Sblocca")
        waitFor("l'acquisto finto") { DebugOverrides.plus == DebugOverrides.PlusState.playStoreUnlocked }
        settle()
        assertTrue(exists("BCW · Demo"))
    }
}

/** Le stesse prove su uno schermo rotondo grande. */
@Config(sdk = [35], qualifiers = WearUiHarness.LARGE)
class WearUiLargeTest : WearUiTest() {
    override val prefix = "g-"
}

/** Schermo piccolo con il testo più grande di Wear OS: niente deve sovrapporsi o restare tagliato. */
class WearUiLargeTextTest : WearUiTest() {
    override val prefix = "t-"
    override val fontScale = 1.24f
}
