package com.bcw.classeviva.ui.viewer

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * Anteprima dei file di Office 97-2003 (doc, xls, ppt). I file in `resources/office` sono stati salvati
 * da LibreOffice in questi formati partendo da documenti di Word, Excel e PowerPoint; la presentazione è
 * compressa perché quasi tutto il file è la miniatura della prima diapositiva.
 */
class LegacyOfficeTest {
    private val files = ArrayList<File>()

    @After fun tearDown() { files.forEach { it.delete() } }

    private fun resource(name: String): File {
        val stream = javaClass.classLoader!!.getResourceAsStream("office/$name")!!
        val file = File.createTempFile("legacy", "-" + name.removeSuffix(".gz")).also { files += it }
        (if (name.endsWith(".gz")) GZIPInputStream(stream) else stream).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        return file
    }

    @Test fun word97() {
        val file = resource("compiti.doc")
        val doc = OfficeDocument.read(file, "compiti.doc", "application/msword") as OfficeDocument.Text
        val paragraphs = doc.blocks.filterIsInstance<OfficeBlock.Paragraph>()

        assertEquals("Compiti per le vacanze", paragraphs[0].text)
        assertEquals(1, paragraphs[0].heading)

        val styled = paragraphs[1].runs
        assertEquals("Città, perché, più: sottolineato e barrato e H2O. Vedi il sito.", paragraphs[1].text)
        assertTrue(styled.single { it.text == "sottolineato" }.underline)
        assertTrue(styled.single { it.text == "barrato" }.strike)
        assertEquals(-1, styled.single { it.text == "2" }.baseline)
        assertEquals("https://www.example.org/vacanze", styled.single { it.text == "il sito" }.link)

        // Gli elenchi numerati di Word: "Elenco numerato 2" è un elenco a parte, che ricomincia da 1.
        assertEquals(
            listOf("1." to "Matematica", "1." to "Esercizi da pag. 10", "2." to "Problemi da pag. 12", "2." to "Italiano", "•" to "Leggere un libro"),
            paragraphs.filter { it.bullet != null }.map { it.bullet to it.text },
        )

        val table = doc.blocks.filterIsInstance<OfficeBlock.Table>().single()
        assertEquals(3, table.columns)
        assertEquals(listOf("Giorno", "Materia", "Note"), table.rows[0].map { cell -> cell.joinToString("\n") { it.text } })
        assertEquals(listOf("Martedì", "", "Portare il libro"), table.rows[2].map { cell -> cell.joinToString("\n") { it.text } })
        assertEquals("Fine.", (doc.blocks.last() as OfficeBlock.Paragraph).text)
    }

    @Test fun excel97() {
        val file = resource("voti.xls")
        val doc = OfficeDocument.read(file, "voti.xls", "application/vnd.ms-excel") as OfficeDocument.Sheets

        // Il foglio nascosto non si vede, come in Excel.
        assertEquals(listOf("Voti", "Formule"), doc.sheets.map { it.name })
        val voti = doc.sheets[0]
        assertEquals(
            listOf(
                listOf("Materia", "Data", "Voto", "Peso"),
                listOf("Storia", "03/11/2026", "7,5", "50%"),
                listOf("Inglese", "10/11/2026", "8", "100%"),
                listOf("Media", "", "7,75", ""),
            ),
            voti.rows,
        )
        // Le formule mostrano il risultato salvato nel file, anche quando è testo, vero o falso o un errore.
        assertEquals(listOf("10", "VERO", "Ciao mondo", "#DIV/0!", "Città"), doc.sheets[1].rows[0])
        assertEquals("30", doc.sheets[1].rows[2][0])
    }

    @Test fun powerPoint97() {
        val file = resource("capitoli.ppt.gz")
        val doc = OfficeDocument.read(file, "capitoli.ppt", "application/vnd.ms-powerpoint") as OfficeDocument.Slides

        assertEquals(4, doc.slides.size)
        val first = doc.slides[0].blocks.filterIsInstance<OfficeBlock.Paragraph>()
        assertEquals("Capitolo 1", first[0].text)
        assertEquals(1, first[0].heading)
        assertEquals(
            listOf(Triple("•", 0, "Punto 1.1"), Triple("◦", 1, "Dettaglio 1.1.a"), Triple("•", 0, "Punto 1.2 con accenti: è à ù")),
            first.drop(1).map { Triple(it.bullet, it.level, it.text) },
        )
        assertEquals(listOf("Casella di testo libera"), doc.slides[3].blocks.map { (it as OfficeBlock.Paragraph).text })
    }

    @Test fun brokenOrForeignCompoundFiles() {
        // Un file con l'intestazione di Office ma senza contenuto, o tagliato a metà: niente anteprima, nessun errore.
        val header = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        val empty = File.createTempFile("legacy", "-vuoto.doc").also { files += it; it.writeBytes(header + ByteArray(600)) }
        assertNull(OfficeDocument.read(empty, "vuoto.doc", "application/msword"))

        val cut = File.createTempFile("legacy", "-tagliato.doc").also { files += it }
        cut.writeBytes(resource("compiti.doc").readBytes().copyOf(4096))
        assertNull(OfficeDocument.read(cut, "tagliato.doc", "application/msword"))
    }
}
