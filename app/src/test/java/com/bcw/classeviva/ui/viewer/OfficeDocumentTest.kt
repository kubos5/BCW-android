package com.bcw.classeviva.ui.viewer

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Anteprima dei documenti d'ufficio (4.1.2): Word, Excel, PowerPoint, OpenDocument, RTF e CSV. I file
 * sono scritti qui a mano, ridotti all'osso ma con la stessa struttura di quelli di Office e LibreOffice
 * (anche gli elenchi che stanno nello stile del paragrafo, come "Elenco puntato" di Word). I file di
 * Office 97-2003 sono in [LegacyOfficeTest].
 */
class OfficeDocumentTest {
    private val files = ArrayList<File>()

    @After fun tearDown() { files.forEach { it.delete() } }

    private fun zip(name: String, vararg entries: Pair<String, Any>): File {
        val file = File.createTempFile("office", "-$name").also { files += it }
        ZipOutputStream(file.outputStream()).use { out ->
            for ((path, content) in entries) {
                out.putNextEntry(ZipEntry(path))
                out.write(if (content is ByteArray) content else content.toString().toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private fun text(name: String, content: String): File =
        File.createTempFile("office", "-$name").also { files += it; it.writeText(content) }

    private fun read(file: File, name: String, type: String = "application/octet-stream") = OfficeDocument.read(file, name, type)

    private fun paragraphs(doc: OfficeDocument?) = (doc as OfficeDocument.Text).blocks.filterIsInstance<OfficeBlock.Paragraph>()

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private val w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private val r = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private val pkg = "http://schemas.openxmlformats.org/package/2006/relationships"

    private fun rootRels(target: String) =
        """<Relationships xmlns="$pkg"><Relationship Id="rId1" Type="$r/officeDocument" Target="$target"/></Relationships>"""

    @Test fun recognisesFilesByNameOrType() {
        assertTrue(OfficeDocument.supports("Verifica.DOCX", "application/octet-stream"))
        assertTrue(OfficeDocument.supports("file", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
        assertTrue(OfficeDocument.supports("schema.odp", ""))
        assertTrue(OfficeDocument.supports("voti.csv", "text/csv"))
        assertTrue(OfficeDocument.supports("lettera.rtf", "application/rtf"))
        assertTrue(OfficeDocument.supports("tema.pages", ""))
        assertFalse(OfficeDocument.supports("foto.jpg", "image/jpeg"))
        assertTrue(OfficeDocument.supports("vecchio.doc", "application/msword"))
        assertTrue(OfficeDocument.supports("file", "application/vnd.ms-excel"))
        assertTrue(OfficeDocument.supports("lezione.PPT", ""))
        assertFalse(OfficeDocument.supports("note.txt", "text/plain"))
    }

    @Test fun readsWordDocument() {
        val styles = """
            <w:styles xmlns:w="$w">
              <w:style w:type="paragraph" w:styleId="Titolo"><w:name w:val="Title"/></w:style>
              <w:style w:type="paragraph" w:styleId="Titolo1"><w:name w:val="heading 1"/><w:pPr><w:outlineLvl w:val="0"/></w:pPr></w:style>
              <w:style w:type="paragraph" w:styleId="Elencopuntato"><w:name w:val="List Bullet"/><w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr></w:style>
            </w:styles>
        """.trimIndent()
        val numbering = """
            <w:numbering xmlns:w="$w">
              <w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/><w:lvlText w:val="•"/></w:lvl></w:abstractNum>
              <w:abstractNum w:abstractNumId="1"><w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/><w:lvlText w:val="%1)"/></w:lvl></w:abstractNum>
              <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
              <w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num>
            </w:numbering>
        """.trimIndent()
        val rels = """
            <Relationships xmlns="$pkg">
              <Relationship Id="rId1" Type="$r/styles" Target="styles.xml"/>
              <Relationship Id="rId2" Type="$r/numbering" Target="numbering.xml"/>
              <Relationship Id="rId3" Type="$r/hyperlink" Target="https://web.spaggiari.eu" TargetMode="External"/>
              <Relationship Id="rId4" Type="$r/image" Target="media/image1.png"/>
            </Relationships>
        """.trimIndent()
        val document = """
            <w:document xmlns:w="$w" xmlns:r="$r" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <w:body>
                <w:p><w:pPr><w:pStyle w:val="Titolo"/></w:pPr><w:r><w:t>Verifica di storia</w:t></w:r></w:p>
                <w:p><w:pPr><w:pStyle w:val="Titolo1"/><w:jc w:val="center"/></w:pPr><w:r><w:t>Il Rinascimento</w:t></w:r></w:p>
                <w:p>
                  <w:r><w:t xml:space="preserve">Leggi </w:t></w:r>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>con</w:t></w:r>
                  <w:r><w:rPr><w:b/></w:rPr><w:t xml:space="preserve"> attenzione</w:t></w:r>
                  <w:r><w:rPr><w:i/><w:b w:val="0"/></w:rPr><w:t xml:space="preserve"> il </w:t></w:r>
                  <w:hyperlink r:id="rId3"><w:r><w:t>registro</w:t></w:r></w:hyperlink>
                  <w:r><w:rPr><w:vertAlign w:val="superscript"/></w:rPr><w:t>2</w:t></w:r>
                </w:p>
                <w:p><w:pPr><w:pStyle w:val="Elencopuntato"/></w:pPr><w:r><w:t>Primo punto</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="2"/></w:numPr></w:pPr><w:r><w:t>Passo uno</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="2"/></w:numPr></w:pPr><w:r><w:t>Passo due</w:t></w:r></w:p>
                <w:tbl>
                  <w:tr><w:tc><w:tcPr><w:gridSpan w:val="2"/></w:tcPr><w:p><w:r><w:t>Nome e data</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Voto</w:t></w:r></w:p></w:tc></w:tr>
                  <w:tr><w:tc><w:p><w:r><w:t>Mario</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>12/12</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>7½</w:t></w:r></w:p></w:tc></w:tr>
                </w:tbl>
                <w:p><w:r><w:drawing><a:graphic><a:graphicData><a:blip r:embed="rId4"/></a:graphicData></a:graphic></w:drawing></w:r></w:p>
              </w:body>
            </w:document>
        """.trimIndent()
        val file = zip(
            "verifica.docx",
            "_rels/.rels" to rootRels("word/document.xml"),
            "word/document.xml" to document, "word/_rels/document.xml.rels" to rels,
            "word/styles.xml" to styles, "word/numbering.xml" to numbering, "word/media/image1.png" to png,
        )
        val doc = read(file, "verifica.docx") as OfficeDocument.Text
        val p = paragraphs(doc)
        assertEquals("Verifica di storia", p[0].text)
        assertEquals(1, p[0].heading)
        assertEquals(2, p[1].heading)
        assertEquals(OfficeAlign.center, p[1].align)

        val runs = p[2].runs
        assertEquals("Leggi con attenzione il registro2", p[2].text)
        // I tratti uguali di seguito si uniscono.
        assertEquals(OfficeRun("con attenzione", bold = true), runs[1])
        assertEquals(OfficeRun(" il ", italic = true), runs[2])
        assertEquals("https://web.spaggiari.eu", runs[3].link)
        assertEquals(1, runs[4].baseline)

        assertEquals("•", p[3].bullet)
        assertEquals("1)", p[4].bullet)
        assertEquals("2)", p[5].bullet)

        val table = doc.blocks.filterIsInstance<OfficeBlock.Table>().single()
        assertEquals(3, table.columns)
        assertEquals("Nome e data", table.rows[0][0].single().text)
        assertTrue(table.rows[0][1].isEmpty())
        assertEquals("7½", table.rows[1][2].single().text)

        // Il paragrafo con la sola immagine diventa l'immagine.
        val image = doc.blocks.last() as OfficeBlock.Image
        assertEquals("word/media/image1.png", image.name)
        assertTrue(image.data.contentEquals(png))
    }

    @Test fun readsExcelWorkbook() {
        val s = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val workbook = """
            <workbook xmlns="$s" xmlns:r="$r">
              <sheets>
                <sheet name="Voti" sheetId="1" r:id="rId1"/>
                <sheet name="Nascosto" sheetId="2" state="hidden" r:id="rId2"/>
                <sheet name="Note" sheetId="3" r:id="rId3"/>
              </sheets>
            </workbook>
        """.trimIndent()
        val rels = """
            <Relationships xmlns="$pkg">
              <Relationship Id="rId1" Type="$r/worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="$r/worksheet" Target="worksheets/sheet2.xml"/>
              <Relationship Id="rId3" Type="$r/worksheet" Target="/xl/worksheets/sheet3.xml"/>
              <Relationship Id="rId4" Type="$r/sharedStrings" Target="sharedStrings.xml"/>
              <Relationship Id="rId5" Type="$r/styles" Target="styles.xml"/>
            </Relationships>
        """.trimIndent()
        val shared = """
            <sst xmlns="$s"><si><t>Materia</t></si><si><t>Voto</t></si><si><r><t>Mate</t></r><r><t>matica</t></r></si></sst>
        """.trimIndent()
        val styles = """
            <styleSheet xmlns="$s">
              <numFmts><numFmt numFmtId="164" formatCode="&quot;Ore&quot;\ hh:mm"/></numFmts>
              <cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="9"/><xf numFmtId="164"/></cellXfs>
            </styleSheet>
        """.trimIndent()
        val sheet1 = """
            <worksheet xmlns="$s"><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
              <row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>7.5</v></c><c r="C2" s="1"><v>46329</v></c><c r="D2" s="2"><v>0.25</v></c><c r="E2" s="3"><v>0.375</v></c></row>
              <row r="4"><c r="B4"><f>AVERAGE(B2:B3)</f></c><c r="C4" t="b"><v>1</v></c><c r="D4" t="inlineStr"><is><t>scritto</t></is></c></row>
            </sheetData></worksheet>
        """.trimIndent()
        val sheet3 = """<worksheet xmlns="$s"><sheetData><row r="3"><c r="C3" t="str"><v>lontano</v></c></row></sheetData></worksheet>"""
        val file = zip(
            "voti.xlsx",
            "_rels/.rels" to rootRels("xl/workbook.xml"),
            "xl/workbook.xml" to workbook, "xl/_rels/workbook.xml.rels" to rels, "xl/sharedStrings.xml" to shared,
            "xl/styles.xml" to styles, "xl/worksheets/sheet1.xml" to sheet1, "xl/worksheets/sheet2.xml" to sheet3,
            "xl/worksheets/sheet3.xml" to sheet3,
        )
        val doc = read(file, "voti.xlsx") as OfficeDocument.Sheets
        assertEquals(listOf("Voti", "Note"), doc.sheets.map { it.name })
        val voti = doc.sheets[0]
        assertEquals(5, voti.columns)
        assertEquals(listOf("Materia", "Voto", "", "", ""), voti.rows[0])
        assertEquals(listOf("Matematica", "7,5", "03/11/2026", "25%", "09:00"), voti.rows[1])
        assertEquals(listOf("", "", "", "", ""), voti.rows[2])
        assertEquals(listOf("", "=AVERAGE(B2:B3)", "VERO", "scritto", ""), voti.rows[3])
        assertFalse(voti.truncated)

        val note = doc.sheets[1]
        assertEquals(3, note.rows.size)
        assertEquals("lontano", note.rows[2][2])
    }

    @Test fun readsPowerPointInSlideOrder() {
        val p = "http://schemas.openxmlformats.org/presentationml/2006/main"
        val a = "http://schemas.openxmlformats.org/drawingml/2006/main"
        val presentation = """
            <p:presentation xmlns:p="$p" xmlns:r="$r"><p:sldIdLst><p:sldId id="256" r:id="rId2"/><p:sldId id="257" r:id="rId1"/></p:sldIdLst></p:presentation>
        """.trimIndent()
        val rels = """
            <Relationships xmlns="$pkg">
              <Relationship Id="rId1" Type="$r/slide" Target="slides/slide2.xml"/>
              <Relationship Id="rId2" Type="$r/slide" Target="slides/slide1.xml"/>
            </Relationships>
        """.trimIndent()
        fun shape(ph: String?, y: Int, vararg paragraphs: String) = """
            <p:sp>
              <p:nvSpPr><p:cNvPr id="1" name="s"/><p:cNvSpPr/><p:nvPr>${ph?.let { "<p:ph $it/>" } ?: ""}</p:nvPr></p:nvSpPr>
              <p:spPr><a:xfrm><a:off x="0" y="$y"/></a:xfrm></p:spPr>
              <p:txBody>${paragraphs.joinToString("")}</p:txBody>
            </p:sp>
        """
        fun slide(vararg shapes: String) = """<p:sld xmlns:p="$p" xmlns:a="$a" xmlns:r="$r"><p:cSld><p:spTree>${shapes.joinToString("")}</p:spTree></p:cSld></p:sld>"""
        val slide1 = slide(
            shape(null, 5000, "<a:p><a:r><a:t>Nota in basso</a:t></a:r></a:p>"),
            shape("type=\"ctrTitle\"", 3000, "<a:p><a:r><a:t>La cellula</a:t></a:r></a:p>"),
            shape("type=\"sldNum\"", 9000, "<a:p><a:r><a:t>1</a:t></a:r></a:p>"),
        )
        val slide2 = slide(
            shape("idx=\"1\"", 2000, "<a:p><a:r><a:t>Nucleo</a:t></a:r></a:p>", "<a:p><a:pPr lvl=\"1\"/><a:r><a:rPr b=\"1\"/><a:t>Membrana</a:t></a:r></a:p>"),
            shape("type=\"title\"", 500, "<a:p><a:r><a:t>Organuli</a:t></a:r></a:p>"),
        )
        val file = zip(
            "cellula.pptx",
            "_rels/.rels" to rootRels("ppt/presentation.xml"),
            "ppt/presentation.xml" to presentation, "ppt/_rels/presentation.xml.rels" to rels,
            "ppt/slides/slide1.xml" to slide1, "ppt/slides/slide2.xml" to slide2,
        )
        val doc = read(file, "cellula.pptx") as OfficeDocument.Slides
        assertEquals(2, doc.slides.size)
        val first = doc.slides[0].blocks.map { it as OfficeBlock.Paragraph }
        // Il titolo prima, poi il resto dall'alto in basso; il numero della diapositiva no.
        assertEquals(listOf("La cellula", "Nota in basso"), first.map { it.text })
        assertEquals(1, first[0].heading)
        assertNull(first[1].bullet)
        val second = doc.slides[1].blocks.map { it as OfficeBlock.Paragraph }
        assertEquals(listOf("Organuli", "Nucleo", "Membrana"), second.map { it.text })
        assertEquals("•", second[1].bullet)
        assertEquals("◦", second[2].bullet)
        assertEquals(1, second[2].level)
        assertTrue(second[2].runs.single().bold)
    }

    @Test fun readsOpenDocumentText() {
        val content = """
            <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                xmlns:style="urn:oasis:names:tc:opendocument:xmlns:style:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
                xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:fo="urn:oasis:names:tc:opendocument:xmlns:xsl-fo-compatible:1.0"
                xmlns:xlink="http://www.w3.org/1999/xlink">
              <office:automatic-styles>
                <style:style style:name="T1" style:family="text"><style:text-properties fo:font-weight="bold"/></style:style>
                <style:style style:name="P1" style:family="paragraph"><style:paragraph-properties fo:text-align="center"/></style:style>
                <text:list-style style:name="L1"><text:list-level-style-number text:level="1" style:num-format="1"/></text:list-style>
              </office:automatic-styles>
              <office:body><office:text>
                <text:h text:outline-level="1">Relazione di chimica</text:h>
                <text:p text:style-name="P1">Esperimento <text:span text:style-name="T1">importante</text:span><text:s text:c="2"/>fine <text:a xlink:href="https://example.org">qui</text:a></text:p>
                <text:list text:style-name="L1">
                  <text:list-item><text:p>Becher</text:p><text:list><text:list-item><text:p>Pulito</text:p></text:list-item></text:list></text:list-item>
                  <text:list-item><text:p>Provetta</text:p></text:list-item>
                </text:list>
                <table:table><table:table-row><table:table-cell table:number-columns-repeated="2"><text:p>x</text:p></table:table-cell></table:table-row></table:table>
              </office:text></office:body>
            </office:document-content>
        """.trimIndent()
        val file = zip("relazione.odt", "mimetype" to "application/vnd.oasis.opendocument.text", "content.xml" to content)
        val doc = read(file, "relazione.odt") as OfficeDocument.Text
        val p = paragraphs(doc)
        assertEquals("Relazione di chimica", p[0].text)
        assertEquals(2, p[0].heading)
        assertEquals("Esperimento importante  fine qui", p[1].text)
        assertEquals(OfficeAlign.center, p[1].align)
        assertTrue(p[1].runs.single { it.text == "importante" }.bold)
        assertEquals("https://example.org", p[1].runs.last().link)
        assertEquals(listOf("1." to 0, "◦" to 1, "2." to 0), p.drop(2).take(3).map { it.bullet to it.level })
        val table = doc.blocks.filterIsInstance<OfficeBlock.Table>().single()
        assertEquals(2, table.columns)
    }

    @Test fun readsOpenDocumentSpreadsheetWithRepeats() {
        val content = """
            <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0">
              <office:body><office:spreadsheet>
                <table:table table:name="Spese">
                  <table:table-row><table:table-cell><text:p>Voce</text:p></table:table-cell><table:table-cell><text:p>Euro</text:p></table:table-cell><table:table-cell table:number-columns-repeated="16382"/></table:table-row>
                  <table:table-row><table:table-cell><text:p>Gita</text:p></table:table-cell><table:table-cell><text:p>25,50</text:p></table:table-cell><table:table-cell table:number-columns-repeated="16382"/></table:table-row>
                  <table:table-row table:number-rows-repeated="1048574"><table:table-cell table:number-columns-repeated="16384"/></table:table-row>
                </table:table>
              </office:spreadsheet></office:body>
            </office:document-content>
        """.trimIndent()
        val file = zip("spese.ods", "content.xml" to content)
        val sheet = (read(file, "spese.ods") as OfficeDocument.Sheets).sheets.single()
        assertEquals("Spese", sheet.name)
        assertEquals(listOf(listOf("Voce", "Euro"), listOf("Gita", "25,50")), sheet.rows)
        assertFalse(sheet.truncated)
    }

    @Test fun readsCsvWithSemicolonsAndQuotes() {
        val file = text("voti.csv", "\uFEFFNome;Voto\n\"Rossi; Mario\";8,5\n\"Riga \"\"citata\"\"\";7\n")
        val sheet = (read(file, "voti.csv", "text/csv") as OfficeDocument.Sheets).sheets.single()
        assertEquals(listOf(listOf("Nome", "Voto"), listOf("Rossi; Mario", "8,5"), listOf("Riga \"citata\"", "7")), sheet.rows)
    }

    @Test fun readsRtf() {
        val file = text("nota.rtf", "{\\rtf1\\ansi{\\fonttbl\\f0 Arial;}\\f0 Ciao {\\b mondo} e {\\i corsivo}\\par Seconda riga \\u232? fine \\'e0\\par}")
        val p = paragraphs(read(file, "nota.rtf"))
        assertEquals("Ciao mondo e corsivo", p[0].text)
        assertTrue(p[0].runs.single { it.text == "mondo" }.bold)
        assertTrue(p[0].runs.single { it.text == "corsivo" }.italic)
        assertEquals("Seconda riga è fine à", p[1].text)
    }

    @Test fun readsIWorkPreview() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val doc = read(zip("tema.pages", "Index/Document.iwa" to "x", "preview.jpg" to jpeg), "tema.pages")
        assertTrue((doc as OfficeDocument.Picture).data.contentEquals(jpeg))
    }

    @Test fun refusesExternalEntitiesAndBrokenFiles() {
        val secret = text("segreto.txt", "segreto")
        val document = """
            <?xml version="1.0"?>
            <!DOCTYPE w:document [<!ENTITY x SYSTEM "file://${secret.path}">]>
            <w:document xmlns:w="$w"><w:body><w:p><w:r><w:t>&x;</w:t></w:r></w:p></w:body></w:document>
        """.trimIndent()
        val file = zip("trappola.docx", "_rels/.rels" to rootRels("word/document.xml"), "word/document.xml" to document)
        val doc = read(file, "trappola.docx")
        assertTrue(doc == null || paragraphs(doc).none { it.text.contains("segreto") })

        assertNull(read(text("rotto.docx", "non è uno zip"), "rotto.docx"))
        assertNull(read(text("rotto.rtf", "niente"), "rotto.rtf"))
    }
}
