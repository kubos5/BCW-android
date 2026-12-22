package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.DemoPdf
import java.time.LocalDate
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il testo dei PDF delle circolari: compressi, con caratteri incorporati, firmati, rovinati. */
class PdfTextTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

    @Test fun testoDiUnaCircolare() {
        for (name in listOf("circolare-libreoffice.pdf", "circolare-semplice.pdf")) {
            val text = PdfText.read(resource(name))
            assertTrue(name, "Si comunica che venerdì 29 gennaio 2027 le classi terze parteciperanno" in text)
            // Le righe di un paragrafo si riuniscono: una data spezzata a fine riga si legge lo stesso.
            assertTrue(name, "tramite PagoPA entro il 20 gennaio 2027." in text)
            val dates = NoticeReader.read("Circ. n. 145", listOf(text), LocalDate.of(2027, 1, 12)).dates
            assertEquals(name, listOf("Da consegnare", "Da pagare · € 25", "Uscita didattica"), dates.map { it.fullTitle })
        }
    }

    @Test fun firmatoEDemo() {
        // Un file .p7m è il PDF dentro alla busta della firma.
        val signed = "0\u0082\u0001busta".toByteArray(Charsets.ISO_8859_1) + resource("circolare-libreoffice.pdf") + "firma obj endobj".toByteArray()
        assertTrue("entro e non oltre lunedì 18 gennaio" in PdfText.read(signed))
        assertTrue("Perché no? (sì)" in PdfText.read(DemoPdf.make("Titolo", "Perché no? (sì)")))
    }

    @Test fun fileRovinati() {
        assertEquals("", PdfText.read(ByteArray(0)))
        assertEquals("", PdfText.read("Non è un PDF".toByteArray()))
        assertEquals("", PdfText.read("%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 1 0 R/Kids[1 0 R]>>endobj trailer<</Root 1 0 R>>".toByteArray()))
        val good = resource("circolare-libreoffice.pdf")
        val random = Random(7)
        repeat(150) { round ->
            val bytes = good.copyOf(if (round % 3 == 0) random.nextInt(good.size) else good.size)
            repeat(1 + random.nextInt(60)) { if (bytes.isNotEmpty()) bytes[random.nextInt(bytes.size)] = random.nextInt(256).toByte() }
            PdfText.read(bytes)
        }
    }
}
