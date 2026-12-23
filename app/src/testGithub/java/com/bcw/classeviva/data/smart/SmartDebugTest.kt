package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.parseAgendaEvent
import com.bcw.classeviva.data.smart.engine.SmartDebug
import com.bcw.classeviva.data.smart.engine.SmartDetail
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import com.bcw.classeviva.data.smart.engine.SmartTask
import com.bcw.classeviva.data.smart.engine.SmartTuning
import com.bcw.classeviva.data.smart.engine.SmartValue
import com.bcw.classeviva.util.parseJson
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Impostazioni › Debug › Modello: ciò che si cambia arriva al modello, e tornando indietro non resta niente. */
class SmartDebugTest {
    @After
    fun clean() {
        SmartDebug.reset()
        SmartDebug.clearLog()
        DebugOverrides.menuVisible = false
    }

    private val event = parseAgendaEvent(parseJson("""{"evtId": 1, "evtCode": "AGNT", "evtDatetimeBegin": "2026-12-14T09:00:00+01:00", "evtDatetimeEnd": "2026-12-14T10:00:00+01:00", "notes": "Capitolo 4", "authorName": "ROSSI ANNA", "subjectId": 1, "subjectDesc": "STORIA"}""") as JsonObject)

    @Test
    fun defaults() {
        assertTrue(SmartDebug.tuning.isDefault)
        for (task in SmartTask.entries) {
            assertTrue("${task.name}: senza dati il modello non vede niente", task.slots.isNotEmpty())
            assertEquals("", SmartDebug.tuning.mark(task))
        }
        // Il testo di un avviso non può spostare la domanda, nemmeno con una graffa o un dollaro.
        val asked = SmartPrompts.classify(listOf("Portare {avvisi} e \$1"))
        assertTrue(asked.endsWith("\n\n1. Portare {avvisi} e \$1"))
        assertEquals(1, Regex("Leggi gli avvisi").findAll(asked).count())
    }

    @Test
    fun changes() {
        SmartDebug.set(SmartTask.events, "Che cosa sono? {avvisi}")
        SmartDebug[SmartValue.textLength] = 50
        assertEquals("Che cosa sono? 1. ${"x".repeat(50)}", SmartPrompts.classify(listOf("x".repeat(80))))
        assertTrue(SmartDebug.isChanged(SmartTask.events))
        assertNotEquals("Le risposte alla domanda di prima non valgono", "", SmartDebug.tuning.mark(SmartTask.events))
        assertEquals("Le altre domande non sono cambiate", "", SmartDebug.tuning.mark(SmartTask.search))
        SmartDebug[SmartValue.temperature] = 7
        assertNotEquals("La temperatura cambia tutte le risposte", "", SmartDebug.tuning.mark(SmartTask.search))
        SmartDebug[SmartValue.temperature] = 900
        assertEquals("Mai fuori dai limiti", SmartValue.temperature.range.last, SmartDebug.tuning[SmartValue.temperature])

        SmartDebug[SmartTask.events] = false
        SmartDebug.setTokens(SmartTask.events, 100)
        SmartDebug[SmartDetail.noticeTitle] = false
        assertFalse("Gita" in SmartPrompts.noticeDates("Gita a Roma", listOf("Entro il 3 maggio")))
        assertEquals("Si salva e si rilegge", SmartDebug.tuning, SmartDebug.decode(parseJson(SmartDebug.encode(SmartDebug.tuning).toString()) as JsonObject))
        assertEquals("Una voce che non c'è più si salta", SmartTuning(), SmartDebug.decode(parseJson("""{"prompts": {"vecchia": "x"}, "values": {"topK": "tanto"}, "off": ["vecchia"]}""") as JsonObject))

        // Una domanda per volta torna com'era.
        SmartDebug.restore(SmartTask.events)
        assertFalse(SmartDebug.isChanged(SmartTask.events))
        assertTrue(SmartDebug.isChanged(SmartTask.notices))
        SmartDebug[SmartDetail.noticeTitle] = true
        SmartDebug[SmartValue.temperature] = 0
        assertTrue("Rimesso tutto a mano: non resta niente", SmartDebug.tuning.isDefault)
    }

    @Test
    fun details() {
        assertEquals("Capitolo 4", SmartPrompts.event(event, isRemote = false))
        SmartDebug[SmartDetail.eventSubject] = true
        SmartDebug[SmartDetail.eventTeacher] = true
        SmartDebug[SmartDetail.eventTime] = true
        assertEquals("Storia · Rossi Anna · Lunedì 14, 09:00 – 10:00: Capitolo 4", SmartPrompts.event(event, isRemote = false))
        assertEquals("Il consenso per il servizio online non ne parla: non partono", "Capitolo 4", SmartPrompts.event(event, isRemote = true))
    }

    @Test
    fun log() {
        SmartDebug.record(SmartTask.search, "finto", "domanda", "risposta", null, 10)
        assertTrue("Senza menu di debug non si tiene niente", SmartDebug.log.isEmpty())
        DebugOverrides.menuVisible = true
        repeat(60) { SmartDebug.record(SmartTask.search, "finto", "domanda $it", "risposta", null, 10) }
        assertEquals(40, SmartDebug.log.size)
        assertEquals("domanda 59", SmartDebug.log.first().prompt)
    }
}
