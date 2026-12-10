package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.platform.LiveTexts
import com.bcw.classeviva.platform.LiveUpdates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Il piano della lezione in corso (`TimetableActivityPlan` di iOS 4.1): fasi, lezioni unite e divise
 * dagli intervalli, testi della notifica e tempo compatto della barra di stato.
 */
class LivePlanTest {
    private val unit = 60_000L
    private val start = LocalDate.of(2026, 11, 9).atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun at(minutes: Double) = start + (minutes * unit).toLong()

    @Test fun samplePhases() {
        val plan = LivePlan.of(LivePlan.sampleItems(start, unit))!!
        // Storia ha la ricreazione in mezzo: diventa due lezioni, come su iOS.
        assertEquals(listOf("Matematica", "Storia", "Storia", "Inglese"), plan.lessons.map { it.title })
        assertEquals(
            listOf(LivePhase.Kind.before, LivePhase.Kind.lesson, LivePhase.Kind.pause, LivePhase.Kind.lesson, LivePhase.Kind.pause, LivePhase.Kind.lesson, LivePhase.Kind.lesson, LivePhase.Kind.finished),
            plan.phases.map { it.kind },
        )
        assertEquals(start - LivePlan.LEAD, plan.phases.first().start)
        assertEquals(at(7.0), plan.end)
        assertEquals(at(7.0) + LivePlan.FINISHED, plan.dismissAt)
        // Prima dell'inizio il conto alla rovescia arriva alla prima lezione.
        assertEquals(start, plan.phase(start - 5 * unit).countdownEnd)
        // Nell'intervallo la lezione in evidenza è quella dopo.
        val pause = plan.phase(at(2.5))
        assertEquals("Intervallo", pause.title)
        assertEquals("Storia", pause.lesson?.title)
        assertEquals(at(3.0), pause.countdownEnd)
        assertEquals(at(3.5), plan.nextPhaseStart(at(3.0)))
        assertNull(plan.nextPhaseStart(plan.dismissAt))
    }

    @Test fun mergesEqualHoursButNotAcrossBreaks() {
        fun lesson(title: String, from: Double, to: Double) = LiveItem(null, title, "2B", "", at(from), at(to), EntryTint.Subject(2))
        val merged = LivePlan.of(listOf(lesson("Matematica", 0.0, 60.0), lesson("Matematica", 60.0, 120.0), lesson("Italiano", 120.0, 180.0)))!!
        assertEquals(listOf("Matematica" to 120.0, "Italiano" to 60.0), merged.lessons.map { it.title to (it.end - it.start) / unit.toDouble() })
        // Un intervallo sul passaggio tra le due ore le tiene separate.
        val split = LivePlan.of(
            listOf(lesson("Matematica", 0.0, 60.0), LiveItem(null, "Intervallo", start = at(60.0), end = at(70.0), tint = EntryTint.Break, isBreak = true), lesson("Matematica", 70.0, 130.0)),
        )!!
        assertEquals(2, split.lessons.size)
        assertEquals(listOf(LivePhase.Kind.before, LivePhase.Kind.lesson, LivePhase.Kind.pause, LivePhase.Kind.lesson, LivePhase.Kind.finished), split.phases.map { it.kind })
        // Senza lezioni non c'è piano.
        assertNull(LivePlan.of(listOf(LiveItem(null, "Intervallo", start = at(0.0), end = at(10.0), tint = EntryTint.Break, isBreak = true))))
    }

    @Test fun freeHourBetweenLessons() {
        fun lesson(title: String, from: Double, to: Double) = LiveItem(title, title, "", "Rossi", at(from), at(to), EntryTint.Subject(1))
        val plan = LivePlan.of(listOf(lesson("Fisica", 0.0, 60.0), lesson("Latino", 120.0, 180.0)))!!
        val free = plan.phase(at(90.0))
        assertEquals(LivePhase.Kind.pause, free.kind)
        assertNull(free.title)
        // Un'ora libera apre la lezione dopo con "Mostra l'evento".
        assertEquals("Latino", free.eventID)
        assertEquals("Pausa", LiveTexts(free, plan.lessons.size).title)
    }

    @Test fun texts() {
        val plan = LivePlan.of(LivePlan.sampleItems(start, unit))!!
        val first = LiveTexts(plan.phase(at(1.0)), plan.lessons.size)
        assertEquals("Adesso · 1 di 4", first.eyebrow)
        assertEquals("Matematica", first.title)
        assertEquals("2B · Rossi Giorgio", first.text)
        assertEquals("Ultima lezione", LiveTexts(plan.phase(at(6.0)), plan.lessons.size).eyebrow)
        assertEquals("Verifica · Lab 2 · Verdi Andrea", LiveTexts(plan.phase(at(3.2)), plan.lessons.size).text)
        assertEquals("Prima lezione", LiveTexts(plan.phase(start - unit), plan.lessons.size).eyebrow)
        assertEquals("Lezioni finite", LiveTexts(plan.phase(at(7.5)), plan.lessons.size).title)
        assertEquals("Ma", LiveTexts.initials("Matematica", 2))
        assertEquals("EF", LiveTexts.initials("Educazione fisica", 2))
        assertEquals("M", LiveTexts.initials("Matematica", 1))
    }

    @Test fun compactTime() {
        assertEquals("25min", LiveUpdates.compactTime(25 * unit + 30_000))
        assertEquals("1h00", LiveUpdates.compactTime(60 * unit))
        assertEquals("1h39", LiveUpdates.compactTime(99 * unit + 59_000))
        assertEquals("1min", LiveUpdates.compactTime(unit))
    }
}
