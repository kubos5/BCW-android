package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.smart.engine.CloudModel
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import com.bcw.classeviva.data.smart.engine.Vectors
import com.bcw.classeviva.util.str
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** I motori delle funzioni intelligenti: cosa si chiede ai modelli e quanto ci si fida delle risposte. */
class SmartEngineTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val subjects = listOf(Subject(1, "Matematica", 0, listOf("Rossi Giorgio")), Subject(2, "Storia", 1, listOf("Bianchi Anna")))

    @Test
    fun classes() {
        assertEquals(mapOf(0 to AgendaKind.test, 1 to AgendaKind.homework, 2 to AgendaKind.event), SmartPrompts.readClasses("1 V\n2 C\n3 E", 3))
        assertEquals("Anche con un po' di decorazioni", mapOf(0 to AgendaKind.test, 1 to AgendaKind.event), SmartPrompts.readClasses("Ecco:\n**1. V**\n- 2: e (uscita)", 2))
        assertEquals("Due risposte diverse non valgono, i numeri inventati nemmeno", mapOf(1 to AgendaKind.homework), SmartPrompts.readClasses("1 V\n1 E\n2 C\n9 V", 2))
        assertTrue("Una spiegazione non è una risposta", SmartPrompts.readClasses("Il primo avviso è una verifica, il secondo un compito.", 2).isEmpty())
    }

    @Test
    fun relatedWords() {
        assertEquals(listOf("fotosintesi", "clorofilla", "cloroplasti"), SmartPrompts.readRelated("fotosintesi, clorofilla, Cloroplasti, piante", "come mangiano le piante"))
        assertTrue("Una frase non è una parola da cercare", SmartPrompts.readRelated("Ecco le parole che potrebbero comparire nei testi giusti", "piante").isEmpty())
        assertEquals("Mai più di 10", 10, SmartPrompts.readRelated((1..30).joinToString { "parola${'a' + it % 26}${'a' + it / 26}" }, "x").size)
    }

    @Test
    fun numbers() {
        assertEquals(setOf(0, 2), SmartPrompts.readNumbers("1, 3", 4))
        assertTrue(SmartPrompts.readNumbers("0", 4).isEmpty())
        assertTrue("\"Tutte\" non aiuta", SmartPrompts.readNumbers("1, 2, 3, 4", 4).isEmpty())
        assertTrue(SmartPrompts.readNumbers("Le prove 1 e 3 perché…", 4).isEmpty())
    }

    @Test
    fun vectors() {
        val v = Vectors.shortened(FloatArray(768) { kotlin.math.sin(it * 0.7).toFloat() })
        assertEquals(Vectors.SIZE, v.size)
        assertEquals(1f, Vectors.dot(v, v), 0.001f)
        assertEquals("Un byte per numero basta", 1f, Vectors.dot(v, Vectors.unpacked(Vectors.packed(v))), 0.001f)
        // I punteggi di EmbeddingGemma stanno tutti vicini: conta chi si stacca.
        val scores = FloatArray(40) { 0.60f + it % 5 * 0.01f }
        assertTrue("Nessuno si stacca", Vectors.relevant(scores, 6).isEmpty())
        scores[7] = 0.74f
        scores[9] = 0.76f
        scores[11] = 0.68f
        assertEquals(listOf(9, 7), Vectors.relevant(scores, 6))
        assertTrue("Con pochi testi non si può dire", Vectors.relevant(floatArrayOf(0.5f, 0.9f), 6).isEmpty())
    }

    @Test
    fun serviceAddress() {
        fun base(text: String) = CloudSettings.base(text)?.toString()
        assertEquals("https://api.esempio.com/v1", base("https://api.esempio.com/v1/"))
        assertEquals("https://api.esempio.com/v1", base(" api.esempio.com/v1/chat/completions "))
        assertNull("La chiave non viaggia in chiaro", base("http://api.esempio.com/v1"))
        assertNull(base("https://utente:password@api.esempio.com/v1"))
        assertNull(base("prova"))
        assertNull(base(""))
        assertFalse("La chiave non finisce nei messaggi", CloudSettings("api.esempio.com", "modello", "segreto").toString().contains("segreto"))
    }

    @Test
    fun serviceAnswers() {
        val body = CloudModel.body("modello", "Domanda", 50, plain = false)
        assertEquals("modello", body.str("model"))
        assertEquals("50", body["max_tokens"].toString())
        assertNull(CloudModel.body("modello", "Domanda", 50, plain = true)["max_tokens"])
        assertEquals("1 V", CloudModel.read("""{"choices":[{"message":{"role":"assistant","content":"1 V"}}]}"""))
        assertNull(CloudModel.read("<html>"))
        assertTrue(CloudModel.message(401, "api.esempio.com").contains("chiave"))
        assertTrue(CloudModel.message(429, "api.esempio.com").contains("limite"))
    }

    private var nextId = 1L
    private fun event(notes: String, subject: Long? = 1, author: String = "Rossi Giorgio", kind: AgendaKind = AgendaKind.event) = AgendaEvent(
        nextId++, "AGNT", monday.atTime(8, 0), monday.atTime(9, 0), false, notes, author, null, subject, subjects.firstOrNull { it.id == subject }?.name, null, kind,
    )

    @Test
    fun onlyDoubtsGoToTheModel() {
        val doubt = event("Orale sulla guerra dei Trent'anni", 2)
        val terse = event("Dante, canti I-III", 2)
        val clear = event("Verifica scritta sui logaritmi", kind = AgendaKind.test)
        val school = event("Assemblea di istituto", null, "Segreteria")
        val moved = event("La verifica è rinviata")
        val context = SmartContext(monday, subjects)
        assertEquals(listOf(doubt.id to true, terse.id to false), SmartAgenda.uncertain(listOf(doubt, terse, clear, school, moved), context).map { it.first.id to it.second })
        val corrected = SmartContext(monday, subjects, corrections = mapOf(doubt.id to EventCorrection(kind = AgendaKind.event)))
        assertTrue("Ciò che ha deciso l'utente non si chiede", SmartAgenda.uncertain(listOf(doubt), corrected).isEmpty())
        // La risposta del modello vale finché l'utente non dice altro.
        val read = SmartAgenda.read(listOf(doubt, terse), SmartContext(monday, subjects, guesses = mapOf(doubt.id to AgendaKind.test, terse.id to AgendaKind.test)))
        assertTrue(read.all { it.kind == AgendaKind.test && it.smart!!.source == SmartSource.model && it.smart!!.question == null })
    }

    private fun grade(id: Long, value: Double, notes: String? = null) = Grade(
        id, 1, "Matematica", "GRV0", monday.minusDays(60 - id), value, value.toString(), notes, "green", false, false, 1, "Trimestre", "Scritto", null, false, null, null,
    )

    @Test
    fun similarGradesCountMore() {
        val grades = listOf(grade(1, 5.0, "Funzioni esponenziali"), grade(2, 8.0, "Geometria"), grade(3, 5.0, "Logaritmi"), grade(4, 8.0, "Statistica"), grade(5, 8.0, "Geometria solida"))
        val plain = AverageForecast.subject(grades, 1, false)!!
        val near = AverageForecast.subject(grades, 1, false, setOf(1, 3))!!
        assertTrue("I voti sui logaritmi erano più bassi: ${plain.expected} → ${near.expected}", near.expected < plain.expected)
        assertEquals(2, near.similarGrades)
        assertEquals("Se sono tutti simili non cambia nulla", plain.expected, AverageForecast.subject(grades, 1, false, setOf(1, 2, 3, 4, 5))!!.expected, 0.0001)
        val test = event("Verifica sui logaritmi", kind = AgendaKind.test)
        assertEquals(listOf(3L), StudyGuide.similarGrades(test, grades).map { it.id })
        assertEquals("Il modello ne aggiunge altri", listOf(3L, 1L), StudyGuide.similarGrades(test, grades, setOf(1)).map { it.id })
    }
}
