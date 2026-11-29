package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime

/** Testi delle notifiche con e senza "Nascondi i dettagli" (iOS 4.1: `Reminders.content` e `NewsNotifications.sample`). */
class NotificationTextsTest {
    @Before fun setUp() { Dates.clock = { LocalDateTime.of(2026, 11, 8, 10, 0) } }
    @After fun tearDown() { Dates.clock = { LocalDateTime.now() } }

    private fun event(id: Long, kind: AgendaKind, subject: String, notes: String, day: Int = 10) = AgendaEvent(
        id = id, code = if (kind == AgendaKind.test) "AGNT" else "AGHW", begin = LocalDateTime.of(2026, 11, day, 9, 0),
        end = LocalDateTime.of(2026, 11, day, 10, 0), isFullDay = false, notes = notes, authorName = "ROSSI GIORGIO",
        classDescription = null, subjectId = 103, subjectName = subject, homeworkId = null, kind = kind,
    )

    @Test fun reminderWithDetails() {
        val items = listOf(event(1, AgendaKind.test, "Fisica", "Capitolo 5"), event(2, AgendaKind.homework, "Matematica", "Pagina 112"))
        val (title, body) = Reminders.content(items, hidingDetails = false)
        assertEquals("Domani: verifica di fisica", title)
        assertEquals("Fisica: Capitolo 5\nMatematica: Pagina 112", body)
    }

    @Test fun reminderWithoutDetails() {
        val items = listOf(event(1, AgendaKind.test, "Fisica", "Capitolo 5"), event(2, AgendaKind.homework, "Matematica", "Pagina 112"),
            event(3, AgendaKind.homework, "Storia", "Riassunto"))
        val (title, body) = Reminders.content(items, hidingDetails = true)
        assertEquals("Domani: 1 verifica e 2 compiti", title)
        assertEquals("Apri BCW per i dettagli", body)
        assertEquals("Domani: 2 compiti", Reminders.content(items.drop(1), hidingDetails = true).first)
    }

    @Test fun planHidesDetails() {
        val items = listOf(event(1, AgendaKind.test, "Fisica", "Capitolo 5"))
        val plan = Reminders.plan(items, 18, emptySet(), LocalDateTime.of(2026, 11, 8, 10, 0), hidingDetails = true)
        assertEquals(1, plan.size)
        assertEquals("Domani: 1 verifica", plan[0].title)
        assertEquals(LocalDateTime.of(2026, 11, 9, 18, 0), plan[0].fireAt)
        assertTrue("Apri BCW" in plan[0].body)
    }

    @Test fun newsSamples() {
        assertEquals("Nuovo voto di matematica" to "Apri BCW per vederlo", News.sample(NewsKind.grades, true))
        assertEquals("Matematica: 8½" to "Scritto · Equazioni di secondo grado", News.sample(NewsKind.grades, false))
        assertEquals("Apri BCW per leggerla", News.privateBody(NewsKind.notices))
        assertEquals("Apri BCW per i dettagli", News.privateBody(NewsKind.agenda))
    }
}
