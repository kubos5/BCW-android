package com.bcw.classeviva.ui.viewer

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Documenti d'esempio per gli screenshot del visore (`AppUiTest.officePreviews`): una verifica di Word,
 * un foglio di Excel con due fogli e una presentazione di PowerPoint, scritti a mano con la struttura
 * dei file veri. Nessun dato reale.
 */
object OfficeSamples {
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PKG = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val S = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val P = "http://schemas.openxmlformats.org/presentationml/2006/main"
    private const val A = "http://schemas.openxmlformats.org/drawingml/2006/main"

    private fun zip(file: File, vararg entries: Pair<String, String>): File {
        ZipOutputStream(file.outputStream()).use { out ->
            for ((path, content) in entries) {
                out.putNextEntry(ZipEntry(path))
                out.write(content.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private fun rootRels(target: String) =
        """<Relationships xmlns="$PKG"><Relationship Id="rId1" Type="$R/officeDocument" Target="$target"/></Relationships>"""

    private fun run(text: String, props: String = "") =
        """<w:r>${if (props.isEmpty()) "" else "<w:rPr>$props</w:rPr>"}<w:t xml:space="preserve">$text</w:t></w:r>"""

    private fun para(style: String?, vararg runs: String, extra: String = "") =
        """<w:p><w:pPr>${style?.let { "<w:pStyle w:val=\"$it\"/>" } ?: ""}$extra</w:pPr>${runs.joinToString("")}</w:p>"""

    fun docx(file: File): File {
        val styles = """
            <w:styles xmlns:w="$W">
              <w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/></w:style>
              <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/></w:style>
              <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/></w:style>
              <w:style w:type="paragraph" w:styleId="ListBullet"><w:name w:val="List Bullet"/><w:pPr><w:numPr><w:numId w:val="1"/></w:numPr></w:pPr></w:style>
              <w:style w:type="paragraph" w:styleId="ListNumber"><w:name w:val="List Number"/><w:pPr><w:numPr><w:numId w:val="2"/></w:numPr></w:pPr></w:style>
            </w:styles>
        """.trimIndent()
        val numbering = """
            <w:numbering xmlns:w="$W">
              <w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0"><w:numFmt w:val="bullet"/><w:lvlText w:val="•"/></w:lvl></w:abstractNum>
              <w:abstractNum w:abstractNumId="1"><w:lvl w:ilvl="0"><w:numFmt w:val="decimal"/><w:lvlText w:val="%1."/></w:lvl></w:abstractNum>
              <w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num>
              <w:num w:numId="2"><w:abstractNumId w:val="1"/></w:num>
            </w:numbering>
        """.trimIndent()
        val rels = """
            <Relationships xmlns="$PKG">
              <Relationship Id="rId1" Type="$R/styles" Target="styles.xml"/>
              <Relationship Id="rId2" Type="$R/numbering" Target="numbering.xml"/>
              <Relationship Id="rId3" Type="$R/hyperlink" Target="https://it.wikipedia.org/wiki/Rinascimento" TargetMode="External"/>
            </Relationships>
        """.trimIndent()
        val cell = { text: String, bold: Boolean -> """<w:tc><w:p>${run(text, if (bold) "<w:b/>" else "")}</w:p></w:tc>""" }
        val body = listOf(
            para("Title", run("Verifica di storia")),
            para(null, run("Classe 2B · 12 dicembre", "<w:i/>")),
            para("Heading1", run("Il Rinascimento")),
            para(
                null, run("Leggi con attenzione le domande. Rispondi in modo "), run("completo", "<w:b/>"), run(" e "),
                run("ordinato", "<w:i/>"), run(": puoi ripassare sul "),
                """<w:hyperlink r:id="rId3">${run("libro di testo")}</w:hyperlink>""", run(" prima di iniziare."),
            ),
            para("ListBullet", run("Tempo: 50 minuti")),
            para("ListBullet", run("Si può usare il dizionario")),
            para("Heading2", run("Domande")),
            para("ListNumber", run("Chi era Lorenzo il Magnifico?")),
            para("ListNumber", run("Quali città furono i centri del Rinascimento?")),
            para("ListNumber", run("Spiega la differenza tra Umanesimo e Rinascimento.")),
            """<w:tbl><w:tr>${cell("Esercizio", true)}${cell("Punti", true)}${cell("Ottenuti", true)}</w:tr>""" +
                """<w:tr>${cell("Domande aperte", false)}${cell("6", false)}${cell("", false)}</w:tr>""" +
                """<w:tr>${cell("Linea del tempo", false)}${cell("4", false)}${cell("", false)}</w:tr></w:tbl>""",
            para(null, run("Buon lavoro!"), extra = "<w:jc w:val=\"center\"/>"),
        )
        val document = """<w:document xmlns:w="$W" xmlns:r="$R"><w:body>${body.joinToString("")}</w:body></w:document>"""
        return zip(
            file, "_rels/.rels" to rootRels("word/document.xml"), "word/document.xml" to document,
            "word/_rels/document.xml.rels" to rels, "word/styles.xml" to styles, "word/numbering.xml" to numbering,
        )
    }

    fun xlsx(file: File): File {
        val strings = listOf("Materia", "Voto", "Data", "Tipo", "Matematica", "Italiano", "Storia", "Inglese", "Scritto", "Orale", "Media", "Promemoria", "Ripassare le equazioni")
        val shared = """<sst xmlns="$S">${strings.joinToString("") { "<si><t>$it</t></si>" }}</sst>"""
        fun s(ref: String, i: Int) = """<c r="$ref" t="s"><v>$i</v></c>"""
        fun n(ref: String, v: String, style: Int = 0) = """<c r="$ref"${if (style > 0) " s=\"$style\"" else ""}><v>$v</v></c>"""
        val rows = listOf(
            listOf(s("A1", 0), s("B1", 1), s("C1", 2), s("D1", 3)),
            listOf(s("A2", 4), n("B2", "7.5"), n("C2", "46329", 1), s("D2", 8)),
            listOf(s("A3", 5), n("B3", "8"), n("C3", "46335", 1), s("D3", 9)),
            listOf(s("A4", 6), n("B4", "6.25"), n("C4", "46338", 1), s("D4", 9)),
            listOf(s("A5", 7), n("B5", "9"), n("C5", "46342", 1), s("D5", 8)),
            listOf(s("A7", 10), """<c r="B7"><f>AVERAGE(B2:B5)</f><v>7.6875</v></c>"""),
        )
        val sheet1 = """<worksheet xmlns="$S"><sheetData>${rows.mapIndexed { i, cells -> "<row r=\"${if (i == 5) 7 else i + 1}\">${cells.joinToString("")}</row>" }.joinToString("")}</sheetData></worksheet>"""
        val sheet2 = """<worksheet xmlns="$S"><sheetData><row r="1">${s("A1", 11)}</row><row r="2">${s("A2", 12)}</row></sheetData></worksheet>"""
        val workbook = """<workbook xmlns="$S" xmlns:r="$R"><sheets><sheet name="Voti" sheetId="1" r:id="rId1"/><sheet name="Promemoria" sheetId="2" r:id="rId2"/></sheets></workbook>"""
        val rels = """
            <Relationships xmlns="$PKG">
              <Relationship Id="rId1" Type="$R/worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="$R/worksheet" Target="worksheets/sheet2.xml"/>
              <Relationship Id="rId3" Type="$R/sharedStrings" Target="sharedStrings.xml"/>
              <Relationship Id="rId4" Type="$R/styles" Target="styles.xml"/>
            </Relationships>
        """.trimIndent()
        val styles = """<styleSheet xmlns="$S"><cellXfs><xf numFmtId="0"/><xf numFmtId="14"/></cellXfs></styleSheet>"""
        return zip(
            file, "_rels/.rels" to rootRels("xl/workbook.xml"), "xl/workbook.xml" to workbook, "xl/_rels/workbook.xml.rels" to rels,
            "xl/sharedStrings.xml" to shared, "xl/styles.xml" to styles, "xl/worksheets/sheet1.xml" to sheet1, "xl/worksheets/sheet2.xml" to sheet2,
        )
    }

    fun pptx(file: File): File {
        fun shape(ph: String, y: Int, vararg paragraphs: String) = """
            <p:sp><p:nvSpPr><p:cNvPr id="1" name="s"/><p:cNvSpPr/><p:nvPr><p:ph $ph/></p:nvPr></p:nvSpPr>
            <p:spPr><a:xfrm><a:off x="0" y="$y"/></a:xfrm></p:spPr><p:txBody>${paragraphs.joinToString("")}</p:txBody></p:sp>
        """
        fun p(text: String, level: Int = 0, bold: Boolean = false) =
            """<a:p>${if (level > 0) "<a:pPr lvl=\"$level\"/>" else ""}<a:r>${if (bold) "<a:rPr b=\"1\"/>" else ""}<a:t>$text</a:t></a:r></a:p>"""
        fun slide(vararg shapes: String) = """<p:sld xmlns:p="$P" xmlns:a="$A" xmlns:r="$R"><p:cSld><p:spTree>${shapes.joinToString("")}</p:spTree></p:cSld></p:sld>"""
        val slides = listOf(
            slide(shape("type=\"ctrTitle\"", 2000, p("Canto V dell'Inferno")), shape("type=\"subTitle\" idx=\"1\"", 4000, p("Paolo e Francesca · schema per il ripasso"))),
            slide(
                shape("type=\"title\"", 300, p("Struttura del canto")),
                shape("idx=\"1\"", 1500, p("Il secondo cerchio: i lussuriosi"), p("Minosse giudica le anime", 1), p("La bufera infernale", 1), p("L'incontro con Paolo e Francesca"), p("Amor, ch'a nullo amato amar perdona", 1, bold = true)),
            ),
            slide(shape("type=\"title\"", 300, p("Da ricordare")), shape("idx=\"1\"", 1500, p("Pietà di Dante"), p("Il ruolo della lettura")), ),
        )
        val presentation = """<p:presentation xmlns:p="$P" xmlns:r="$R"><p:sldIdLst>${slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 1}\"/>" }}</p:sldIdLst></p:presentation>"""
        val rels = """<Relationships xmlns="$PKG">${slides.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"$R/slide\" Target=\"slides/slide${it + 1}.xml\"/>" }}</Relationships>"""
        return zip(
            file, "_rels/.rels" to rootRels("ppt/presentation.xml"), "ppt/presentation.xml" to presentation,
            "ppt/_rels/presentation.xml.rels" to rels, *slides.mapIndexed { i, s -> "ppt/slides/slide${i + 1}.xml" to s }.toTypedArray(),
        )
    }
}
