package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.parseJson
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.time.LocalDateTime

/** Giustificazioni online degli account genitore (iOS 4.1: `Justification.swift` e la demo). */
class JustificationTest {
    @Before fun setUp() { Dates.clock = { LocalDateTime.of(2026, 11, 8, 10, 0) } }
    @After fun tearDown() { Dates.clock = { LocalDateTime.now() } }

    @Test fun justificationConfigAndRequest() {
        val config = parseJustificationConfig(parseJson("""
            {"enableJustA": true, "enableJustR": "1", "enableJustU": false, "numDaysStopA": 3, "numDaysStopR": 99,
             "maxPeriodDays": 0, "otherInfo": [{"id": 1, "desc": "Visita medica"}, {"desc": "senza id"}],
             "causals": [{"code": "A", "longdesc": "MOTIVI DI SALUTE"}, {"usercode": "B", "shortdesc": "Famiglia"}, {"desc": "senza codice"}]}
        """.trimIndent()))!!
        assertEquals(listOf("A" to "Motivi di salute", "B" to "Famiglia"), config.causals.map { it.code to it.title })
        assertEquals(listOf(1), config.otherInfo.map { it.id })
        assertEquals(1, config.maxPeriodDays)
        val absence = Absence(1, "ABA0", Dates.today().minusDays(2), null, 1, false, null)
        val late = Absence(2, "ABR0", Dates.today().minusDays(20), 2, 1, false, null, time = "08:40")
        val exit = Absence(3, "ABU0", Dates.today(), 5, 1, false, null)
        assertTrue(config.allows(absence))
        assertTrue("I ritardi non hanno limite (99)", config.allows(late))
        assertTrue("Le uscite non sono attive", !config.allows(exit))
        assertTrue("Oltre i giorni della scuola non si giustifica", !config.allows(absence.copy(date = Dates.today().minusDays(4))))
        assertTrue("In approvazione non si rimanda", !config.allows(absence.copy(webStatus = 1)))
        assertTrue(absence.copy(webStatus = -1).isRejected)
        assertEquals(listOf(0, 1, 2), listOf(absence, late, exit).map { it.justificationType })

        val json = JustificationRequest(1, "A", "2026-11-06", "2026-11-06", "08:40", "Visita", null, 2, listOf(1)).toJson()
        assertEquals("""{"evtType":1,"causalCode":"A","dateStart":"2026-11-06","dateEnd":"2026-11-06","time":"08:40","reason":"Visita","hPos":2,"otherInfo":[{"id":1}]}""", json.toString())
    }

    /** La demo come account genitore: configurazione, invio e stato "in approvazione". */
    @Test fun demoJustification() = runBlocking {
        val demo = DemoTransport(latency = false, parent = true)
        val card = parseCardResponse(parseJson(demo.send("GET", "/students/1234567/card", null, "t").text)!!)!!
        assertEquals("G", card.usrType)
        val config = parseJustificationConfig(parseJson(demo.send("GET", "/students/1234567/absences/librettowebconf", null, "t").text))!!
        assertEquals(5, config.causals.size)
        val absences = parseAbsencesResponse(parseJson(demo.send("GET", "/students/1234567/absences/details", null, "t").text)!!)
        val pending = absences.first { !it.isJustified }
        assertTrue(config.allows(pending))
        val request = JustificationRequest(pending.justificationType, "A", Dates.dayKey(pending.date), Dates.dayKey(pending.date), pending.time, "Visita", null, pending.hour, emptyList())
        val sent = demo.send("POST", "/students/1234567/absences/librettoweb", request.toJson().toString(), "t")
        assertEquals(200, sent.status)
        val after = parseAbsencesResponse(parseJson(demo.send("GET", "/students/1234567/absences/details", null, "t").text)!!)
        val same = after.first { it.id == pending.id }
        assertTrue("Dopo l'invio l'evento è in approvazione", same.isAwaitingApproval)
        assertTrue(!config.allows(same))
    }
}
