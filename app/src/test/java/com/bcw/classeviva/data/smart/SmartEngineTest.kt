package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.smart.engine.CloudModel
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import com.bcw.classeviva.data.timetable.GenerationSettings
import com.bcw.classeviva.data.timetable.TimetableEvidence
import com.bcw.classeviva.data.timetable.generateEntries
import com.bcw.classeviva.util.str
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** I motori delle funzioni intelligenti: cosa si chiede ai modelli e quanto ci si fida delle risposte. */
class SmartEngineTest {
    @get:Rule val folder = TemporaryFolder()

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
    fun eventPhrases() {
        val notes = listOf("AUTORE IN BIBLIOTECA", "Raccolta alimentare Caritas", "Conteggio ore")
        assertEquals(mapOf(0 to "un autore in biblioteca", 1 to "", 2 to ""), SmartPrompts.readPhrases("1. un autore in biblioteca\n2 una festa di carnevale\n3 0", notes))
        assertEquals("L'ora e \"domani c'è\" li aggiunge BCW", mapOf(0 to "un autore in biblioteca"), SmartPrompts.readPhrases("1. 1. Domani c'è un autore in biblioteca.", notes))
        assertTrue("Tutti gli avvisi, numerati", SmartPrompts.phrases(notes).endsWith("1. AUTORE IN BIBLIOTECA\n2. Raccolta alimentare Caritas\n3. Conteggio ore"))
    }

    @Test
    fun shortNames() {
        val names = listOf("Tecniche di comunicazione e relazione", "Laboratorio di tecnologie musicali", "Teoria, analisi e composizione", "Esecuzione e interpretazione")
        assertEquals(mapOf(0 to "Comunicazione", 1 to "Tecnologie musicali"), SmartPrompts.readSubjectNames("Ecco i nomi:\n1. comunicazione\n2. **Tecnologie musicali**\n3 Musica\n4 Musica", names))
        assertEquals("Il nome dopo quello del registro", mapOf(0 to "Comunicazione"), SmartPrompts.readSubjectNames("1. 1. Tecniche di comunicazione e relazione - Comunicazione", names))
        assertTrue("Un nome più lungo non serve", SmartPrompts.readSubjectNames("4 Esecuzione e interpretazione musicale", names).isEmpty())
    }

    private fun lesson(week: Int, hour: Int, subject: Pair<Long, String>, day: Int = 0) = com.bcw.classeviva.data.Lesson(
        nextId++, monday.minusWeeks(week.toLong()).plusDays(day.toLong()), "LSF0", hour, 1.0, null, "Rossi Giorgio", subject.first, subject.second, "Lezione", "",
    )

    /** L'orario con il modello: una lettera per ora, solo tra le materie che a quell'ora ci sono state. */
    @Test
    fun timetable() {
        val math = 1L to "Matematica"
        val history = 2L to "Storia"
        val science = 3L to "Scienze"
        // Prima ora sempre matematica; alla seconda da due settimane scienze al posto di storia; alla terza una supplenza sola.
        val lessons = (1..6).flatMap { listOf(lesson(it, 1, math), lesson(it, 2, if (it <= 2) science else history)) } + lesson(3, 3, history)
        val evidence = TimetableEvidence(lessons, monday)
        val prompt = evidence.prompt(1)
        assertTrue(prompt, "A = Matematica (docente 1)\nB = Storia (docente 1)\nC = Scienze (docente 1)" in prompt && "ora 1: A 6 su 6; ultime 3 settimane: A A A\nora 2: B 4 su 6, C 2 su 6; ultime 3 settimane: B C C\nora 3: nessuna lezione 5 su 6, B 1 su 6; ultime 3 settimane: B - -" in prompt)
        assertFalse("Al modello va un numero, non il nome del docente", "Rossi" in prompt)
        val settings = GenerationSettings(480, 60, 6)
        fun titles(answer: String) = generateEntries(lessons, settings, monday, evidence.choices(1, answer)).entries.map { it.start to it.title }
        assertEquals(listOf(480 to "Matematica", 540 to "Scienze"), titles("1 A\n2 C\n3 -"))
        val rules = generateEntries(lessons, settings, monday).entries.map { it.start to it.title }
        assertEquals("Una materia di tutte le settimane non sparisce, e una mai vista a quell'ora non compare", rules, titles("1 -\n2 A\n3 A"))
        assertEquals("Anche scritta attaccata", listOf(480 to "Matematica", 540 to "Scienze"), titles("1A\n2C\n3-"))
        assertEquals("Una risposta a parole non vale", rules, titles("Il lunedì c'è matematica alla prima ora."))
    }

    @Test
    fun numbers() {
        assertEquals(setOf(0, 2), SmartPrompts.readNumbers("1, 3", 4))
        assertTrue(SmartPrompts.readNumbers("0", 4).isEmpty())
        assertTrue("\"Tutte\" non aiuta", SmartPrompts.readNumbers("1, 2, 3, 4", 4).isEmpty())
        assertTrue(SmartPrompts.readNumbers("Le prove 1 e 3 perché…", 4).isEmpty())
    }

    /** Il file del modello: riprende da dove era arrivato e si usa solo se è intero e proprio quello. */
    @Test
    fun modelDownload() = runBlocking {
        val content = ByteArray(200_000) { (it * 31 % 251).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
        val asked = mutableListOf<String?>()
        var served = content
        // La prima risposta si interrompe a metà.
        var cut = 80_000
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val range = chain.request().header("Range").also { asked += it }
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            val body = served.copyOfRange(from, minOf(served.size, from + cut))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (range != null) 206 else 200).message("").body(body.toResponseBody()).build()
        }.build()
        val files = ModelFile(folder.newFolder())
        suspend fun download() = files.download(client, "https://api.esempio.com/modello", content.size.toLong(), hash, spare = 0) {}
        assertThrows(IOException::class.java) { runBlocking { download() } }
        assertEquals("Ciò che è arrivato resta", 80_000L, files.part.length())
        cut = content.size
        download()
        assertEquals(listOf(null, "bytes=80000-"), asked)
        assertArrayEquals(content, files.model.readBytes())
        assertFalse(files.part.exists())

        files.deleteModel()
        served = content.copyOf().also { it[5] = 0 }
        assertThrows("Un file diverso non si usa", EngineException::class.java) { runBlocking { download() } }
        assertFalse(files.model.exists() || files.part.exists())

        // Gli avvii non riusciti si contano, e i modelli delle versioni di prima si tolgono.
        files.addStart(); files.addStart()
        assertEquals(2, files.starts)
        files.model.parentFile!!.resolve("embeddinggemma-300m.tflite").writeText("vecchio")
        files.deleteOthers()
        assertEquals("Gli altri file si tolgono, i suoi no", listOf("${ModelFile.ID}.starts"), files.model.parentFile!!.list()!!.toList())
        files.clearStarts()
        assertEquals(0, files.starts)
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
        val read = SmartAgenda.read(listOf(doubt, terse), SmartContext(monday, subjects, guesses = mapOf(doubt.id to AgendaKind.test, terse.id to AgendaKind.homework)))
        assertEquals(listOf(AgendaKind.test, AgendaKind.homework), read.map { it.kind })
        assertTrue(read.all { it.smart!!.source == SmartSource.model && it.smart!!.question == null })
        // Dove il testo non parla di una prova, il modello non può inventarla.
        assertEquals(AgendaKind.event, SmartAgenda.read(listOf(terse), SmartContext(monday, subjects, guesses = mapOf(terse.id to AgendaKind.test)))[0].kind)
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
