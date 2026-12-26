package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.SyncCategory
import com.bcw.classeviva.data.smart.engine.ReadingKind
import com.bcw.classeviva.data.smart.engine.SmartReading
import com.bcw.classeviva.data.smart.engine.SmartReadings
import com.bcw.classeviva.data.smart.engine.fingerprint
import com.bcw.classeviva.util.parseJson
import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le risposte del modello che viaggiano con l'account BCW: lo stesso formato su Android, iOS e web. */
class SmartReadingsTest {
    private val today = LocalDate.of(2026, 12, 14)
    private fun json(text: String) = parseJson(text) as JsonObject
    private fun reading(answer: String, day: LocalDate = today, text: String = "abc") = SmartReading(text, day, answer)

    /** I valori di riferimento per le altre versioni: cambiandoli le risposte già sul server non valgono più. */
    @Test
    fun fingerprints() {
        assertEquals("cbf29ce484222325", fingerprint(""))
        assertEquals("af63dc4c8601ec8c", fingerprint("a"))
        assertEquals("Lettere accentate in UTF-8", "5f58241089547bd2", fingerprint("Sentirò chi manca sul capitolo 4"))
    }

    @Test
    fun format() {
        val readings = SmartReadings().plus(ReadingKind.events, mapOf(12L to reading("V"), -7L to reading("C", today.plusDays(3), "9f")), today)
            .let { SmartReadings(it).plus(ReadingKind.similar, mapOf(12L to reading("301 288")), today) }
            .let { SmartReadings(it).plus(ReadingKind.notices, mapOf(90L to reading("P-E")), today) }
        assertEquals(
            json("""{"events": {"12": "abc|2026-12-14|V", "-7": "9f|2026-12-17|C"}, "similar": {"12": "abc|2026-12-14|301 288"}, "notices": {"90": "abc|2026-12-14|P-E"}}"""), readings,
        )
        val read = SmartReadings(readings)
        assertEquals(reading("V"), read.of(ReadingKind.events)[12L])
        assertEquals(setOf(301L, 288L), read.of(ReadingKind.similar)[12L]!!.ids)
        assertEquals("Nessun voto vicino è una risposta", emptySet<Long>(), reading("").ids)
        assertTrue(SmartReadings.isValid(readings))
        assertFalse(SmartReadings.isValid(json("""{"events": "V"}""")))
    }

    @Test
    fun letters() {
        assertEquals(listOf("C", "V", "E"), AgendaKind.entries.map(SmartReadings::letter))
        for (kind in AgendaKind.entries) assertEquals(kind, SmartReadings.kind(SmartReadings.letter(kind)))
        val actions = mapOf(0 to NoticeAction.pay, 1 to NoticeAction.handIn, 2 to NoticeAction.join, 4 to NoticeAction.event)
        assertEquals("PCI-E", SmartReadings.letters(actions, 5))
        assertEquals(actions, SmartReadings.actions("PCI-E", 5))
        assertTrue("Lette altre frasi", SmartReadings.actions("PCI-E", 4).isEmpty())
    }

    /** Il documento delle impostazioni ha un limite: le risposte su giorni passati se ne vanno, ciò che non si conosce resta. */
    @Test
    fun oldAnswersGo() {
        val old = json("""{"events": {"1": "a|2026-11-10|V", "2": "a|2026-11-20|V", "3": "rotta"}, "domani": {"x": 1}}""")
        assertEquals(setOf(1L, 2L), SmartReadings(old).of(ReadingKind.events).keys)
        val kept = SmartReadings(old).plus(ReadingKind.events, mapOf(4L to reading("E")), today)
        assertEquals(json("""{"events": {"2": "a|2026-11-20|V", "4": "abc|2026-12-14|E"}, "domani": {"x": 1}}"""), kept)
        val many = SmartReadings().plus(ReadingKind.events, (1L..500L).associateWith { reading("V", today.plusDays(it)) }, today)
        assertEquals("I più lontani nel tempo", (201L..500L).toSet(), SmartReadings(many).of(ReadingKind.events).keys)
        assertTrue(many.toString().length < 20_000)
    }

    @Test
    fun merge() {
        val base = json("""{"events": {"1": "a|2026-12-14|V", "2": "a|2026-12-14|V", "3": "a|2026-11-01|V"}}""")
        val local = json("""{"events": {"1": "a|2026-12-14|E", "2": "a|2026-12-14|V", "5": "a|2026-12-14|C"}}""")
        val remote = json("""{"events": {"1": "a|2026-12-14|V", "2": "b|2026-12-14|C", "3": "a|2026-11-01|V", "4": "a|2026-12-14|V"}, "similar": {"1": "a|2026-12-14|"}}""")
        assertEquals(
            "Le risposte nuove di tutti e due, quella cambiata qui, quella cambiata là, e non quella tolta qui",
            json("""{"events": {"1": "a|2026-12-14|E", "2": "b|2026-12-14|C", "4": "a|2026-12-14|V", "5": "a|2026-12-14|C"}, "similar": {"1": "a|2026-12-14|"}}"""),
            SmartReadings.merge(base, local, remote),
        )
        assertEquals("La prima volta", local, SmartReadings.merge(null, local, null))
        assertEquals(remote, SmartReadings.merge(base, base, remote))
    }

    @Test
    fun category() = assertEquals(SyncCategory.smart, SyncCategory.of(SmartReadings.KEY))
}
