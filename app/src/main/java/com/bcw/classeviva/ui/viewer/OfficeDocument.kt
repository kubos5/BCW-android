package com.bcw.classeviva.ui.viewer

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Anteprima semplificata dei documenti d'ufficio (4.1.2, richiesta dell'utente), come Quick Look su
 * iOS: Word, Excel e PowerPoint (Office Open XML: docx, xlsx, pptx e varianti; Office 97-2003: doc,
 * xls, ppt, in `LegacyOffice`), OpenDocument (odt, ods, odp, odg), RTF, CSV e l'immagine d'anteprima
 * dei file di Pages, Numbers e Keynote. Si legge solo il
 * contenuto (testo con grassetto, corsivo, titoli, elenchi, tabelle, immagini, fogli e diapositive), non
 * l'impaginazione: per quella c'è "Apri con…". Niente esce dal telefono.
 *
 * I file arrivano da altri (docenti, scuola): limiti a dimensioni, righe e immagini, e nessuna entità
 * esterna nell'XML.
 */
sealed interface OfficeDocument {
    /** Documento di testo (Word, Writer, RTF). */
    data class Text(val blocks: List<OfficeBlock>) : OfficeDocument

    /** Presentazione (PowerPoint, Impress): le diapositive in ordine. */
    data class Slides(val slides: List<Slide>) : OfficeDocument

    /** Foglio di calcolo (Excel, Calc, CSV): i fogli in ordine. */
    data class Sheets(val sheets: List<Sheet>) : OfficeDocument

    /** L'immagine d'anteprima salvata nel file (Pages, Numbers, Keynote). */
    data class Picture(val data: ByteArray) : OfficeDocument

    /** Il PDF d'anteprima salvato nel file (Pages, Numbers, Keynote più vecchi). */
    data class Pdf(val data: ByteArray) : OfficeDocument

    data class Slide(val number: Int, val blocks: List<OfficeBlock>)

    data class Sheet(val name: String, val rows: List<List<String>>, val columns: Int, val truncated: Boolean)

    companion object {
        /** Dimensione massima di una parte del file (XML o immagine) letta per l'anteprima. */
        internal const val MAX_PART = 16L * 1024 * 1024
        internal const val MAX_ROWS = 1000
        internal const val MAX_COLUMNS = 52
        internal const val MAX_IMAGES = 60

        private val wordTypes = setOf("docx", "docm", "dotx", "dotm")
        private val excelTypes = setOf("xlsx", "xlsm", "xltx", "xltm")
        private val powerPointTypes = setOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm")
        private val openDocumentTypes = setOf("odt", "ott", "ods", "ots", "odp", "otp", "odg", "otg")
        private val iWorkTypes = setOf("pages", "numbers", "key")
        private val legacyTypes = setOf("doc", "dot", "xls", "xlt", "ppt", "pps", "pot")
        private val legacyMime = setOf("application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint")

        /** Il file si può leggere qui? Dal nome o, se il nome non basta, dal tipo. */
        fun supports(name: String, type: String): Boolean = kindOf(name, type) != null

        internal fun kindOf(name: String, type: String): String? {
            val ext = name.substringAfterLast('.', "").lowercase()
            val t = type.lowercase()
            return when {
                ext in wordTypes || ext in excelTypes || ext in powerPointTypes || t.startsWith("application/vnd.openxmlformats-officedocument.") ||
                    t.startsWith("application/vnd.ms-word.document.macroenabled") || t.startsWith("application/vnd.ms-excel.sheet.macroenabled") ||
                    t.startsWith("application/vnd.ms-powerpoint.presentation.macroenabled") -> "ooxml"
                ext in openDocumentTypes || t.startsWith("application/vnd.oasis.opendocument.") -> "odf"
                ext in iWorkTypes || t.startsWith("application/vnd.apple.") || t.startsWith("application/x-iwork") -> "iwork"
                ext in legacyTypes || t in legacyMime -> "legacy"
                ext == "rtf" || t == "application/rtf" || t == "text/rtf" -> "rtf"
                ext == "csv" || ext == "tsv" || t == "text/csv" || t == "text/tab-separated-values" -> "csv"
                else -> null
            }
        }

        /** Legge il file; `null` se non è un formato conosciuto o non si riesce a leggere. */
        /**
         * Il contenuto del file, o `null` se non si riesce a leggere. Il formato vero si riconosce dai
         * primi byte: capita che un ".doc" sia un RTF o un docx rinominato, o un ".xls" un CSV.
         */
        fun read(file: File, name: String, type: String): OfficeDocument? = runCatching {
            val kind = kindOf(name, type) ?: return null
            val head = file.inputStream().use { readUpTo(it, 8) }
            fun starts(vararg bytes: Int) = head.size >= bytes.size && bytes.indices.all { head[it] == bytes[it].toByte() }
            when {
                starts(0x50, 0x4B, 0x03, 0x04) -> Zip(file).use { zip ->
                    if (kind == "iwork") iWorkPreview(zip)
                    else OoxmlReader(zip).read() ?: OdfReader(zip).read() ?: iWorkPreview(zip)
                }
                starts(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) -> LegacyOffice.read(file)
                starts(0x7B, 0x5C, 0x72, 0x74, 0x66) || starts(0xEF, 0xBB, 0xBF, 0x7B, 0x5C, 0x72, 0x74, 0x66) -> Rtf.parse(readLimited(file))
                kind == "csv" -> Csv.parse(readLimited(file), name)
                else -> null
            }
        }.getOrNull()

        private fun readLimited(file: File): String {
            val bytes = file.inputStream().use { readUpTo(it, MAX_PART.toInt()) }
            // UTF-8 se valido, altrimenti Windows-1252 (i CSV di Excel e gli RTF vecchi).
            val decoder = Charsets.UTF_8.newDecoder()
            return runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }.getOrElse { String(bytes, charset("windows-1252")) }
                .removePrefix("\uFEFF")
        }

        private fun iWorkPreview(zip: Zip): OfficeDocument? {
            for (name in listOf("preview.jpg", "preview-web.jpg", "QuickLook/Thumbnail.jpg", "preview-micro.jpg")) {
                zip.bytes(name)?.let { return Picture(it) }
            }
            return zip.bytes("QuickLook/Preview.pdf")?.let { Pdf(it) }
        }
    }
}

/** Testo con lo stile di un tratto: grassetto, corsivo, sottolineato, barrato, collegamento, apice o pedice. */
data class OfficeRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val link: String? = null,
    /** 1 apice, -1 pedice. */
    val baseline: Int = 0,
)

enum class OfficeAlign { start, center, end, justify }

sealed interface OfficeBlock {
    /**
     * Un paragrafo. `heading`: 0 testo, 1 titolo del documento (o della diapositiva), 2… titoli dal primo
     * livello in giù. `list`: il segno dell'elenco ("•", "1.") e il livello (da 0).
     */
    data class Paragraph(
        val runs: List<OfficeRun>,
        val heading: Int = 0,
        val bullet: String? = null,
        val level: Int = 0,
        val align: OfficeAlign = OfficeAlign.start,
    ) : OfficeBlock {
        val text: String get() = runs.joinToString("") { it.text }
        val isEmpty: Boolean get() = bullet == null && text.isBlank()
    }

    data class Table(val rows: List<List<List<Paragraph>>>) : OfficeBlock {
        val columns: Int get() = rows.maxOfOrNull { it.size } ?: 0
    }

    data class Image(val data: ByteArray, val name: String) : OfficeBlock {
        override fun equals(other: Any?) = other is Image && other.name == name && other.data.contentEquals(data)
        override fun hashCode() = name.hashCode() * 31 + data.contentHashCode()
    }
}

// MARK: - ZIP e XML

/** Un file ZIP (Office Open XML, OpenDocument, iWork) letto a pezzi, con un limite per ogni parte. */
internal class Zip(file: File) : AutoCloseable {
    private val zip = ZipFile(file)
    private val names: Map<String, String> = zip.entries().asSequence().associate { it.name.lowercase() to it.name }

    fun has(name: String) = names.containsKey(name.lowercase())

    fun bytes(name: String): ByteArray? {
        val real = names[name.trimStart('/').lowercase()] ?: return null
        val entry = zip.getEntry(real) ?: return null
        if (entry.isDirectory) return null
        if (entry.size > OfficeDocument.MAX_PART) return null
        return zip.getInputStream(entry).use { input ->
            val data = readUpTo(input, (OfficeDocument.MAX_PART + 1).toInt())
            if (data.size > OfficeDocument.MAX_PART) null else data
        }
    }

    fun xml(name: String): Element? = bytes(name)?.let { Xml.parse(it) }

    override fun close() = zip.close()
}

/** Al più `max` byte (come `readNBytes`, che c'è solo da Android 13). */
internal fun readUpTo(input: java.io.InputStream, max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < max) {
        val read = input.read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

internal object Xml {
    fun parse(bytes: ByteArray): Element {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        // Niente DTD ed entità esterne (file di altri): dove il parser non le conosce, non le carica comunque.
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.isExpandEntityReferences = false }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }
}

internal val Node.local: String get() = localName ?: nodeName.substringAfter(':')

internal fun Element.children(): List<Element> {
    val list = ArrayList<Element>()
    var n = firstChild
    while (n != null) {
        if (n is Element) list += n
        n = n.nextSibling
    }
    return list
}

internal fun Element.child(name: String): Element? {
    var n = firstChild
    while (n != null) {
        if (n is Element && n.local == name) return n
        n = n.nextSibling
    }
    return null
}

internal fun Element.path(vararg names: String): Element? = names.fold(this as Element?) { e, name -> e?.child(name) }

/** Il primo discendente con questo nome (in profondità, in ordine). */
internal fun Element.descendant(name: String): Element? {
    for (c in children()) {
        if (c.local == name) return c
        c.descendant(name)?.let { return it }
    }
    return null
}

internal fun Element.descendants(name: String, out: MutableList<Element> = ArrayList()): List<Element> {
    for (c in children()) {
        if (c.local == name) out += c
        c.descendants(name, out)
    }
    return out
}

/** Un attributo dal nome locale (senza prefisso); con `ns` solo di quel namespace (che finisce così). */
internal fun Element.attr(name: String, ns: String? = null): String? {
    val attrs = attributes
    for (i in 0 until attrs.length) {
        val a = attrs.item(i)
        if (a.local != name) continue
        if (ns != null && a.namespaceURI?.endsWith(ns) != true) continue
        if (ns == null && a.namespaceURI?.endsWith("relationships") == true && a.nodeName.contains(':')) continue
        return a.nodeValue
    }
    return null
}

/** Attributo di relazione di Office (`r:id`, `r:embed`), anche nel formato Strict. */
internal fun Element.rel(name: String): String? = attr(name, "relationships")

// MARK: - Office Open XML

/** Word, Excel e PowerPoint dal 2007 (docx, xlsx, pptx e varianti con macro o modelli). */
internal class OoxmlReader(private val zip: Zip) {
    private var images = 0

    fun read(): OfficeDocument? {
        val main = relationships("").entries.firstOrNull { it.value.type.endsWith("/officeDocument") }?.value?.target
            ?: listOf("word/document.xml", "xl/workbook.xml", "ppt/presentation.xml").firstOrNull { zip.has(it) }
            ?: return null
        val root = zip.xml(main) ?: return null
        return when (root.local) {
            "document" -> word(main, root)
            "workbook" -> excel(main, root)
            "presentation" -> powerPoint(main, root)
            else -> null
        }
    }

    private data class Rel(val target: String, val type: String)

    /** Le relazioni di una parte, con i percorsi risolti dalla radice del file. */
    private fun relationships(part: String): Map<String, Rel> {
        val dir = part.substringBeforeLast('/', "")
        val relsName = if (part.isEmpty()) "_rels/.rels" else "$dir/_rels/${part.substringAfterLast('/')}.rels".trimStart('/')
        val root = zip.xml(relsName) ?: return emptyMap()
        return root.children().filter { it.local == "Relationship" }.mapNotNull { r ->
            val id = r.attr("Id") ?: return@mapNotNull null
            val target = r.attr("Target") ?: return@mapNotNull null
            if (r.attr("TargetMode") == "External") return@mapNotNull id to Rel(target, r.attr("Type") ?: "")
            id to Rel(resolve(dir, target), r.attr("Type") ?: "")
        }.toMap()
    }

    private fun resolve(dir: String, target: String): String {
        if (target.startsWith("/")) return target.trimStart('/')
        val parts = (if (dir.isEmpty()) emptyList() else dir.split('/')).toMutableList()
        for (p in target.split('/')) when (p) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts += p
        }
        return parts.joinToString("/")
    }

    private fun image(rels: Map<String, Rel>, id: String?): OfficeBlock.Image? {
        if (id == null || images >= OfficeDocument.MAX_IMAGES) return null
        val rel = rels[id] ?: return null
        val data = zip.bytes(rel.target) ?: return null
        images += 1
        return OfficeBlock.Image(data, rel.target)
    }

    // MARK: Word

    private class Numbering(val formats: Map<String, Map<Int, Pair<String, String>>>) {
        private val counters = HashMap<String, IntArray>()

        /** Il segno dell'elenco per `numId` e livello: un punto o il numero (con i livelli sopra). */
        fun label(numId: String, level: Int): String? {
            val levels = formats[numId] ?: return "•"
            val (format, text) = levels[level] ?: ("bullet" to "")
            if (format == "none") return null
            if (format == "bullet") return listOf("•", "◦", "▪")[level % 3]
            val c = counters.getOrPut(numId) { IntArray(9) }
            if (level in 0..8) {
                c[level] += 1
                for (i in level + 1..8) c[i] = 0
            }
            var label = text.ifEmpty { "%${level + 1}." }
            for (i in 0..8) {
                if (!label.contains("%${i + 1}")) continue
                val f = levels[i]?.first ?: "decimal"
                label = label.replace("%${i + 1}", number(maxOf(c[i], 1), f))
            }
            return label
        }
    }

    private fun word(part: String, root: Element): OfficeDocument {
        val rels = relationships(part)
        val styles = rels.values.firstOrNull { it.type.endsWith("/styles") }?.let { zip.xml(it.target) }?.let(::wordStyles) ?: WordStyles(emptyMap(), emptyMap())
        val numbering = rels.values.firstOrNull { it.type.endsWith("/numbering") }?.let { zip.xml(it.target) }?.let(::wordNumbering) ?: Numbering(emptyMap())
        val body = root.child("body") ?: return OfficeDocument.Text(emptyList())
        return OfficeDocument.Text(collapse(wordBody(body, rels, styles, numbering)))
    }

    /**
     * Gli stili dei paragrafi: livello del titolo (1 titolo del documento, 2… "Titolo 1"…) ed elenco
     * (`numId` e livello), perché in "Elenco puntato" e simili l'elenco sta nello stile, non nel paragrafo.
     */
    private class WordStyles(val headings: Map<String, Int>, val lists: Map<String, Pair<String, Int>>)

    private fun wordStyles(root: Element): WordStyles {
        class Raw(val level: Int?, val numId: String?, val ilvl: Int?, val parent: String?)
        val raw = HashMap<String, Raw>()
        for (s in root.children().filter { it.local == "style" && it.attr("type") == "paragraph" }) {
            val id = s.attr("styleId") ?: continue
            val name = s.child("name")?.attr("val")?.lowercase() ?: ""
            val outline = s.path("pPr", "outlineLvl")?.attr("val")?.toIntOrNull()
            val level = when {
                name == "title" || name == "titolo" -> 1
                name.startsWith("heading ") -> name.removePrefix("heading ").trim().toIntOrNull()?.let { it + 1 }
                outline != null && outline in 0..5 -> outline + 2
                else -> null
            }
            val numPr = s.path("pPr", "numPr")
            raw[id] = Raw(level, numPr?.child("numId")?.attr("val"), numPr?.child("ilvl")?.attr("val")?.toIntOrNull(), s.child("basedOn")?.attr("val"))
        }
        fun <T> resolve(id: String, depth: Int = 0, pick: (Raw) -> T?): T? {
            val r = raw[id] ?: return null
            return pick(r) ?: if (r.parent != null && depth < 8) resolve(r.parent, depth + 1, pick) else null
        }
        return WordStyles(
            raw.keys.mapNotNull { id -> resolve(id) { it.level }?.let { id to it } }.toMap(),
            raw.keys.mapNotNull { id -> resolve(id) { it.numId }?.let { id to (it to (resolve(id) { r -> r.ilvl } ?: 0)) } }.toMap(),
        )
    }

    private fun wordNumbering(root: Element): Numbering {
        val abstract = HashMap<String, Map<Int, Pair<String, String>>>()
        for (a in root.children().filter { it.local == "abstractNum" }) {
            val id = a.attr("abstractNumId") ?: continue
            abstract[id] = a.children().filter { it.local == "lvl" }.mapNotNull { l ->
                val level = l.attr("ilvl")?.toIntOrNull() ?: return@mapNotNull null
                level to ((l.child("numFmt")?.attr("val") ?: "decimal") to (l.child("lvlText")?.attr("val") ?: ""))
            }.toMap()
        }
        val formats = root.children().filter { it.local == "num" }.mapNotNull { n ->
            val id = n.attr("numId") ?: return@mapNotNull null
            val levels = abstract[n.child("abstractNumId")?.attr("val")] ?: return@mapNotNull null
            id to levels
        }.toMap()
        return Numbering(formats)
    }

    private fun wordBody(body: Element, rels: Map<String, Rel>, styles: WordStyles, numbering: Numbering): List<OfficeBlock> {
        val blocks = ArrayList<OfficeBlock>()
        for (c in body.children()) when (c.local) {
            "p" -> wordParagraph(c, rels, styles, numbering, blocks)
            "tbl" -> blocks += wordTable(c, rels, styles, numbering)
            "sdt" -> c.child("sdtContent")?.let { blocks += wordBody(it, rels, styles, numbering) }
            "customXml", "ins", "smartTag" -> blocks += wordBody(c, rels, styles, numbering)
            "AlternateContent" -> (c.child("Choice") ?: c.child("Fallback"))?.let { blocks += wordBody(it, rels, styles, numbering) }
        }
        return blocks
    }

    private fun wordParagraph(p: Element, rels: Map<String, Rel>, styles: WordStyles, numbering: Numbering, out: MutableList<OfficeBlock>) {
        val pPr = p.child("pPr")
        val styleId = pPr?.child("pStyle")?.attr("val")
        val heading = styleId?.let { styles.headings[it] } ?: pPr?.child("outlineLvl")?.attr("val")?.toIntOrNull()?.takeIf { it in 0..5 }?.plus(2) ?: 0
        val numPr = pPr?.child("numPr")
        val styleList = styleId?.let { styles.lists[it] }
        var bullet: String? = null
        var level = 0
        val numId = numPr?.child("numId")?.attr("val") ?: styleList?.first
        if (numId != null) {
            level = (numPr?.child("ilvl")?.attr("val")?.toIntOrNull() ?: styleList?.second ?: 0).coerceIn(0, 8)
            // `numId` 0 toglie l'elenco dello stile.
            if (numId != "0") bullet = numbering.label(numId, level)
        }
        val align = when (pPr?.child("jc")?.attr("val")) {
            "center" -> OfficeAlign.center
            "right", "end" -> OfficeAlign.end
            "both", "distribute" -> OfficeAlign.justify
            else -> OfficeAlign.start
        }
        val runs = ArrayList<OfficeRun>()
        val pictures = ArrayList<OfficeBlock.Image>()
        wordRuns(p, rels, OfficeRun(""), runs, pictures)
        val paragraph = OfficeBlock.Paragraph(merge(runs), heading, bullet, if (bullet != null) level else 0, align)
        // Un paragrafo che contiene solo un'immagine: solo l'immagine.
        if (pictures.isEmpty() || !paragraph.isEmpty) out += paragraph
        out += pictures
    }

    private fun wordRuns(parent: Element, rels: Map<String, Rel>, style: OfficeRun, runs: MutableList<OfficeRun>, pictures: MutableList<OfficeBlock.Image>) {
        for (c in parent.children()) when (c.local) {
            "r" -> wordRun(c, rels, style, runs, pictures)
            "hyperlink" -> {
                val link = c.rel("id")?.let { rels[it]?.target } ?: style.link
                wordRuns(c, rels, style.copy(link = link, underline = true), runs, pictures)
            }
            "ins", "smartTag", "customXml", "fldSimple", "sdt", "sdtContent", "bdo", "dir", "moveTo" -> wordRuns(c, rels, style, runs, pictures)
            "AlternateContent" -> (c.child("Choice") ?: c.child("Fallback"))?.let { wordRuns(it, rels, style, runs, pictures) }
        }
    }

    private fun on(e: Element?): Boolean = e != null && e.attr("val")?.lowercase() !in setOf("0", "false", "off", "none")

    private fun wordRun(r: Element, rels: Map<String, Rel>, base: OfficeRun, runs: MutableList<OfficeRun>, pictures: MutableList<OfficeBlock.Image>) {
        val rPr = r.child("rPr")
        val style = if (rPr == null) base else base.copy(
            bold = base.bold || on(rPr.child("b")),
            italic = base.italic || on(rPr.child("i")),
            underline = base.underline || on(rPr.child("u")),
            strike = base.strike || on(rPr.child("strike")) || on(rPr.child("dstrike")),
            baseline = when (rPr.child("vertAlign")?.attr("val")) { "superscript" -> 1; "subscript" -> -1; else -> base.baseline },
        )
        for (c in r.children()) when (c.local) {
            "t" -> runs += style.copy(text = c.textContent ?: "")
            "tab", "ptab" -> runs += style.copy(text = "\t")
            "br", "cr" -> if (c.attr("type") != "page") runs += style.copy(text = "\n")
            "noBreakHyphen" -> runs += style.copy(text = "-")
            "drawing", "pict", "object" -> {
                val id = c.descendant("blip")?.rel("embed") ?: c.descendant("imagedata")?.rel("id")
                image(rels, id)?.let { pictures += it }
            }
            "AlternateContent" -> (c.child("Choice") ?: c.child("Fallback"))?.let { choice ->
                val id = choice.descendant("blip")?.rel("embed") ?: choice.descendant("imagedata")?.rel("id")
                image(rels, id)?.let { pictures += it }
            }
        }
    }

    private fun wordTable(t: Element, rels: Map<String, Rel>, styles: WordStyles, numbering: Numbering): OfficeBlock.Table {
        val rows = t.children().filter { it.local == "tr" }.take(OfficeDocument.MAX_ROWS).map { tr ->
            val cells = ArrayList<List<OfficeBlock.Paragraph>>()
            for (tc in tr.children().filter { it.local == "tc" || it.local == "sdt" }) {
                val cell = if (tc.local == "sdt") tc.path("sdtContent", "tc") ?: continue else tc
                val content = wordBody(cell, rels, styles, numbering).flatMap { b ->
                    when (b) {
                        is OfficeBlock.Paragraph -> listOf(b)
                        // Una tabella dentro una cella: una riga di testo per ogni riga.
                        is OfficeBlock.Table -> b.rows.map { row -> OfficeBlock.Paragraph(listOf(OfficeRun(row.joinToString(" · ") { c -> c.joinToString(" ") { it.text } }))) }
                        is OfficeBlock.Image -> emptyList()
                    }
                }.filter { !it.isEmpty }
                cells += content
                val span = cell.path("tcPr", "gridSpan")?.attr("val")?.toIntOrNull() ?: 1
                repeat((span - 1).coerceIn(0, OfficeDocument.MAX_COLUMNS)) { cells += emptyList<OfficeBlock.Paragraph>() }
            }
            cells
        }
        return OfficeBlock.Table(rows)
    }

    // MARK: Excel

    private fun excel(part: String, root: Element): OfficeDocument {
        val rels = relationships(part)
        val shared = rels.values.firstOrNull { it.type.endsWith("/sharedStrings") }?.let { zip.xml(it.target) }?.children()
            ?.filter { it.local == "si" }?.map(::sharedString) ?: emptyList()
        val styles = rels.values.firstOrNull { it.type.endsWith("/styles") }?.let { zip.xml(it.target) }
        val formats = styles?.let(::cellFormats) ?: emptyList()
        val date1904 = root.child("workbookPr")?.attr("date1904")?.let { it == "1" || it == "true" } == true
        val sheets = root.child("sheets")?.children()?.filter { it.local == "sheet" && it.attr("state") != "hidden" && it.attr("state") != "veryHidden" }
            ?: emptyList()
        return OfficeDocument.Sheets(sheets.mapNotNull { s ->
            val target = rels[s.rel("id")]?.target ?: return@mapNotNull null
            val xml = zip.xml(target) ?: return@mapNotNull null
            if (xml.local != "worksheet") return@mapNotNull null
            excelSheet(s.attr("name") ?: "Foglio", xml, shared, formats, date1904)
        })
    }

    private fun sharedString(si: Element): String =
        si.child("t")?.textContent ?: si.children().filter { it.local == "r" }.joinToString("") { it.child("t")?.textContent ?: "" }

    private fun cellFormats(styles: Element): List<CellFormat> {
        val custom = styles.child("numFmts")?.children()?.associate { (it.attr("numFmtId") ?: "") to (it.attr("formatCode") ?: "") } ?: emptyMap()
        return styles.child("cellXfs")?.children()?.filter { it.local == "xf" }?.map { xf ->
            val id = xf.attr("numFmtId")?.toIntOrNull() ?: 0
            cellFormat(id, custom[id.toString()])
        } ?: emptyList()
    }

    private fun excelSheet(name: String, sheet: Element, shared: List<String>, formats: List<CellFormat>, date1904: Boolean): OfficeDocument.Sheet {
        val data = sheet.child("sheetData")
        val grid = HashMap<Int, HashMap<Int, String>>()
        var truncated = false
        var nextRow = 0
        var maxRow = -1
        var maxCol = -1
        for (row in data?.children()?.filter { it.local == "row" } ?: emptyList()) {
            val r = row.attr("r")?.toIntOrNull()?.minus(1) ?: nextRow
            nextRow = r + 1
            if (r >= OfficeDocument.MAX_ROWS) {
                truncated = true
                break
            }
            var nextCol = 0
            for (c in row.children().filter { it.local == "c" }) {
                val col = c.attr("r")?.let(::columnIndex) ?: nextCol
                nextCol = col + 1
                if (col >= OfficeDocument.MAX_COLUMNS) {
                    truncated = true
                    continue
                }
                val text = excelValue(c, shared, formats, date1904)
                if (text.isEmpty()) continue
                grid.getOrPut(r) { HashMap() }[col] = text
                maxRow = maxOf(maxRow, r)
                maxCol = maxOf(maxCol, col)
            }
        }
        val rows = (0..maxRow).map { r -> (0..maxCol).map { c -> grid[r]?.get(c) ?: "" } }
        return OfficeDocument.Sheet(name, rows, maxCol + 1, truncated)
    }

    private fun excelValue(c: Element, shared: List<String>, formats: List<CellFormat>, date1904: Boolean): String {
        val v = c.child("v")?.textContent?.takeIf { it.isNotEmpty() }
        // Una formula mai calcolata (file scritti da programmi, non da Excel): la formula stessa.
        if (v == null && c.attr("t") != "inlineStr") return c.child("f")?.textContent?.takeIf { it.isNotBlank() }?.let { "=$it" } ?: ""
        return when (c.attr("t")) {
            "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
            "inlineStr" -> c.child("is")?.let(::sharedString) ?: ""
            "str", "e" -> v ?: ""
            "b" -> if (v == "1") "VERO" else "FALSO"
            "d" -> v?.let { runCatching { LocalDateTime.parse(it.removeSuffix("Z")).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault(it) } ?: ""
            else -> {
                val number = v?.toDoubleOrNull() ?: return v ?: ""
                val format = c.attr("s")?.toIntOrNull()?.let { formats.getOrNull(it) } ?: CellFormat.general
                excelNumber(number, format, date1904)
            }
        }
    }

    // MARK: PowerPoint

    private fun powerPoint(part: String, root: Element): OfficeDocument {
        val rels = relationships(part)
        val ids = root.child("sldIdLst")?.children()?.mapNotNull { it.rel("id") } ?: emptyList()
        val slides = ids.mapNotNull { rels[it]?.target }.mapIndexedNotNull { index, target ->
            val xml = zip.xml(target) ?: return@mapIndexedNotNull null
            OfficeDocument.Slide(index + 1, slide(xml, relationships(target)))
        }
        return OfficeDocument.Slides(slides)
    }

    private class Placed(val y: Long, val x: Long, val blocks: List<OfficeBlock>)

    private fun slide(xml: Element, rels: Map<String, Rel>): List<OfficeBlock> {
        val tree = xml.path("cSld", "spTree") ?: return emptyList()
        // In ordine di lettura: dall'alto in basso, poi da sinistra; i titoli prima di tutto.
        return shapes(tree, rels).sortedWith(compareBy({ it.y }, { it.x })).flatMap { it.blocks }
    }

    private fun shapes(tree: Element, rels: Map<String, Rel>): List<Placed> {
        val out = ArrayList<Placed>()
        for (c in tree.children()) {
            val off = c.descendant("off")
            val y = off?.attr("y")?.toLongOrNull() ?: 0L
            val x = off?.attr("x")?.toLongOrNull() ?: 0L
            when (c.local) {
                "sp" -> {
                    val ph = c.path("nvSpPr", "nvPr", "ph")
                    val type = ph?.attr("type")
                    if (type in setOf("dt", "ftr", "sldNum", "hdr")) continue
                    val title = type == "title" || type == "ctrTitle"
                    val body = ph != null && (type == null || type == "body" || type == "obj")
                    val blocks = c.child("txBody")?.let { drawingText(it, rels, if (title) 1 else 0, body) } ?: emptyList()
                    if (blocks.isNotEmpty()) out += Placed(if (title) Long.MIN_VALUE else y, x, blocks)
                }
                "pic" -> image(rels, c.descendant("blip")?.rel("embed"))?.let { out += Placed(y, x, listOf(it)) }
                "graphicFrame" -> c.descendant("tbl")?.let { tbl ->
                    val rows = tbl.children().filter { it.local == "tr" }.map { tr ->
                        tr.children().filter { it.local == "tc" }.map { tc -> tc.child("txBody")?.let { drawingText(it, rels, 0, false) }?.filterIsInstance<OfficeBlock.Paragraph>()?.filter { !it.isEmpty } ?: emptyList() }
                    }
                    out += Placed(y, x, listOf(OfficeBlock.Table(rows)))
                }
                "grpSp" -> {
                    val inner = shapes(c, rels)
                    if (inner.isNotEmpty()) out += Placed(y, x, inner.sortedWith(compareBy({ it.y }, { it.x })).flatMap { it.blocks })
                }
                "AlternateContent" -> (c.child("Choice") ?: c.child("Fallback"))?.let { out += shapes(it, rels) }
            }
        }
        return out
    }

    /** Il testo di una forma (`a:p` con `a:r`): nei segnaposto del corpo i paragrafi sono elenchi puntati. */
    private fun drawingText(body: Element, rels: Map<String, Rel>, heading: Int, bulleted: Boolean): List<OfficeBlock> {
        val out = ArrayList<OfficeBlock>()
        val counters = IntArray(9)
        for (p in body.children().filter { it.local == "p" }) {
            val pPr = p.child("pPr")
            val level = pPr?.attr("lvl")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
            val runs = ArrayList<OfficeRun>()
            for (c in p.children()) when (c.local) {
                "r", "fld" -> {
                    val rPr = c.child("rPr")
                    val link = rPr?.child("hlinkClick")?.rel("id")?.let { rels[it]?.target }
                    runs += OfficeRun(
                        c.child("t")?.textContent ?: "",
                        bold = rPr?.attr("b").let { it == "1" || it == "true" }, italic = rPr?.attr("i").let { it == "1" || it == "true" },
                        underline = rPr?.attr("u")?.let { it != "none" } == true || link != null, strike = rPr?.attr("strike")?.let { it != "noStrike" } == true,
                        link = link, baseline = rPr?.attr("baseline")?.toIntOrNull()?.let { if (it > 0) 1 else if (it < 0) -1 else 0 } ?: 0,
                    )
                }
                "br" -> runs += OfficeRun("\n")
            }
            val text = runs.joinToString("") { it.text }
            val bullet = when {
                text.isBlank() -> null
                pPr?.child("buNone") != null -> null
                pPr?.child("buAutoNum") != null -> {
                    counters[level] += 1
                    for (i in level + 1..8) counters[i] = 0
                    number(counters[level], numberFormat(pPr.child("buAutoNum")?.attr("type") ?: "")) + "."
                }
                pPr?.child("buChar") != null -> listOf("•", "◦", "▪")[level % 3]
                bulleted -> listOf("•", "◦", "▪")[level % 3]
                else -> null
            }
            val align = when (pPr?.attr("algn")) { "ctr" -> OfficeAlign.center; "r" -> OfficeAlign.end; "just" -> OfficeAlign.justify; else -> OfficeAlign.start }
            out += OfficeBlock.Paragraph(merge(runs), heading, bullet, if (bullet != null) level else 0, align)
        }
        return collapse(out).dropWhile { it is OfficeBlock.Paragraph && it.isEmpty }.dropLastWhile { it is OfficeBlock.Paragraph && it.isEmpty }
    }

    private fun numberFormat(autoNum: String): String = when {
        autoNum.startsWith("alphaLc") -> "lowerLetter"
        autoNum.startsWith("alphaUc") -> "upperLetter"
        autoNum.startsWith("romanLc") -> "lowerRoman"
        autoNum.startsWith("romanUc") -> "upperRoman"
        else -> "decimal"
    }
}

// MARK: - OpenDocument

/** LibreOffice e OpenOffice: testo, foglio di calcolo, presentazione e disegno (con i modelli). */
internal class OdfReader(private val zip: Zip) {
    private var images = 0

    private data class TextStyle(
        val bold: Boolean? = null, val italic: Boolean? = null, val underline: Boolean? = null, val strike: Boolean? = null,
        val baseline: Int? = null, val align: OfficeAlign? = null, val parent: String? = null, val display: String? = null,
    )

    private val styles = HashMap<String, TextStyle>()
    /** Stile di elenco → per ogni livello (da 0) se è numerato e con che formato. */
    private val listStyles = HashMap<String, Map<Int, String?>>()

    fun read(): OfficeDocument? {
        val content = zip.xml("content.xml") ?: return null
        zip.xml("styles.xml")?.let { s ->
            s.child("styles")?.let(::collectStyles)
            s.child("automatic-styles")?.let(::collectStyles)
        }
        content.child("automatic-styles")?.let(::collectStyles)
        val body = content.child("body") ?: return null
        body.child("text")?.let { return OfficeDocument.Text(collapse(textBody(it, 0, null))) }
        body.child("spreadsheet")?.let { return OfficeDocument.Sheets(it.children().filter { t -> t.local == "table" }.map(::sheet)) }
        (body.child("presentation") ?: body.child("drawing"))?.let { pres ->
            return OfficeDocument.Slides(pres.children().filter { it.local == "page" }.mapIndexed { i, page -> OfficeDocument.Slide(i + 1, page(page)) })
        }
        return null
    }

    private fun collectStyles(root: Element) {
        for (s in root.children()) {
            when (s.local) {
                "style" -> {
                    val name = s.attr("name") ?: continue
                    val t = s.child("text-properties")
                    val p = s.child("paragraph-properties")
                    styles[name] = TextStyle(
                        bold = t?.attr("font-weight")?.let { it == "bold" || (it.toIntOrNull() ?: 400) >= 600 },
                        italic = t?.attr("font-style")?.let { it == "italic" || it == "oblique" },
                        underline = t?.attr("text-underline-style")?.let { it != "none" },
                        strike = t?.attr("text-line-through-style")?.let { it != "none" },
                        baseline = t?.attr("text-position")?.let { pos ->
                            when {
                                pos.startsWith("super") -> 1
                                pos.startsWith("sub") -> -1
                                pos.startsWith("-") -> -1
                                pos.firstOrNull()?.isDigit() == true && !pos.startsWith("0") -> 1
                                else -> 0
                            }
                        },
                        align = when (p?.attr("text-align")) {
                            "center" -> OfficeAlign.center
                            "end", "right" -> OfficeAlign.end
                            "justify" -> OfficeAlign.justify
                            else -> null
                        },
                        parent = s.attr("parent-style-name"),
                        display = s.attr("display-name") ?: name,
                    )
                }
                "list-style" -> {
                    val name = s.attr("name") ?: continue
                    listStyles[name] = s.children().mapNotNull { l ->
                        val level = (l.attr("level")?.toIntOrNull() ?: return@mapNotNull null) - 1
                        level to when (l.local) {
                            "list-level-style-number" -> when (l.attr("num-format")) {
                                "a" -> "lowerLetter"; "A" -> "upperLetter"; "i" -> "lowerRoman"; "I" -> "upperRoman"; "", null -> null; else -> "decimal"
                            }
                            else -> null
                        }
                    }.toMap()
                }
            }
        }
    }

    private fun style(name: String?, depth: Int = 0): TextStyle {
        val s = name?.let { styles[it] } ?: return TextStyle()
        if (s.parent == null || depth > 8) return s
        val p = style(s.parent, depth + 1)
        return TextStyle(
            s.bold ?: p.bold, s.italic ?: p.italic, s.underline ?: p.underline, s.strike ?: p.strike, s.baseline ?: p.baseline,
            s.align ?: p.align, null, s.display,
        )
    }

    private fun apply(run: OfficeRun, name: String?): OfficeRun {
        if (name == null) return run
        val s = style(name)
        return run.copy(
            bold = s.bold ?: run.bold, italic = s.italic ?: run.italic, underline = s.underline ?: run.underline,
            strike = s.strike ?: run.strike, baseline = s.baseline ?: run.baseline,
        )
    }

    private fun isTitleStyle(name: String?): Boolean {
        var n = name
        var depth = 0
        while (n != null && depth < 8) {
            val s = styles[n] ?: return false
            if (s.display?.lowercase() in setOf("title", "titolo")) return true
            n = s.parent
            depth += 1
        }
        return false
    }

    private fun textBody(parent: Element, listLevel: Int, list: ListState?): List<OfficeBlock> {
        val out = ArrayList<OfficeBlock>()
        for (c in parent.children()) when (c.local) {
            "p", "h" -> paragraph(c, out, list?.let { it to listLevel })
            "list" -> {
                val state = if (list == null) ListState(listStyles[c.attr("style-name")] ?: emptyMap()) else list
                val level = if (list == null) 0 else listLevel + 1
                for (item in c.children().filter { it.local == "list-item" || it.local == "list-header" }) {
                    if (item.local == "list-item") state.next(level)
                    state.pending = item.local == "list-item"
                    out += textBody(item, level, state)
                }
            }
            "table" -> out += table(c)
            "section", "index-body", "table-of-content", "alphabetical-index", "illustration-index", "bibliography", "user-index", "text-box" ->
                out += textBody(c, listLevel, list)
            "frame" -> frame(c, out)
        }
        return out
    }

    private class ListState(val formats: Map<Int, String?>) {
        val counters = IntArray(10)
        /** Il primo paragrafo di una voce ha il segno; gli altri della stessa voce no. */
        var pending = false

        fun next(level: Int) {
            if (level !in 0..9) return
            counters[level] += 1
            for (i in level + 1..9) counters[i] = 0
        }

        fun label(level: Int): String {
            val format = formats[level] ?: return listOf("•", "◦", "▪")[level % 3]
            return number(counters[level.coerceIn(0, 9)].coerceAtLeast(1), format) + "."
        }
    }

    private fun paragraph(p: Element, out: MutableList<OfficeBlock>, list: Pair<ListState, Int>?) {
        val styleName = p.attr("style-name")
        val heading = when {
            p.local == "h" -> (p.attr("outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6) + 1
            isTitleStyle(styleName) -> 1
            else -> 0
        }
        val runs = ArrayList<OfficeRun>()
        val pictures = ArrayList<OfficeBlock>()
        inline(p, apply(OfficeRun(""), styleName), runs, pictures)
        var bullet: String? = null
        var level = 0
        if (list != null) {
            level = list.second
            if (list.first.pending) {
                bullet = list.first.label(level)
                list.first.pending = false
            }
        }
        val merged = merge(runs)
        out += OfficeBlock.Paragraph(merged, heading, bullet, level, style(styleName).align ?: OfficeAlign.start)
        out += pictures
    }

    private fun inline(parent: Element, base: OfficeRun, runs: MutableList<OfficeRun>, pictures: MutableList<OfficeBlock>) {
        var n = parent.firstChild
        while (n != null) {
            if (n.nodeType == Node.TEXT_NODE || n.nodeType == Node.CDATA_SECTION_NODE) {
                // Gli spazi di seguito valgono uno (gli altri sono `text:s`).
                val text = n.nodeValue.replace(Regex("[\\s]+"), " ")
                if (text.isNotEmpty()) runs += base.copy(text = text)
            } else if (n is Element) when (n.local) {
                "span" -> inline(n, apply(base, n.attr("style-name")), runs, pictures)
                "a" -> inline(n, base.copy(link = n.attr("href"), underline = true), runs, pictures)
                "s" -> runs += base.copy(text = " ".repeat((n.attr("c")?.toIntOrNull() ?: 1).coerceIn(1, 64)))
                "tab" -> runs += base.copy(text = "\t")
                "line-break" -> runs += base.copy(text = "\n")
                "frame" -> frame(n, pictures)
                "note", "annotation", "bookmark", "bookmark-start", "bookmark-end", "soft-page-break", "reference-mark", "change", "change-start", "change-end" -> Unit
                else -> inline(n, base, runs, pictures)
            }
            n = n.nextSibling
        }
    }

    private fun frame(frame: Element, out: MutableList<OfficeBlock>) {
        frame.child("text-box")?.let { out += textBody(it, 0, null) }
        frame.child("table")?.let { out += table(it) }
        val image = frame.child("image") ?: return
        val href = image.attr("href") ?: return
        if (images >= OfficeDocument.MAX_IMAGES || href.startsWith("http")) return
        val data = zip.bytes(href) ?: return
        images += 1
        out += OfficeBlock.Image(data, href)
    }

    private fun tableRows(table: Element): List<Element> = table.children().flatMap { c ->
        when (c.local) {
            "table-row" -> listOf(c)
            "table-header-rows", "table-rows", "table-row-group" -> tableRows(c)
            else -> emptyList()
        }
    }

    private fun table(t: Element): OfficeBlock.Table {
        val rows = ArrayList<List<List<OfficeBlock.Paragraph>>>()
        for (row in tableRows(t)) {
            val repeat = (row.attr("number-rows-repeated")?.toIntOrNull() ?: 1).coerceIn(1, OfficeDocument.MAX_ROWS)
            val cells = ArrayList<List<OfficeBlock.Paragraph>>()
            for (cell in row.children().filter { it.local == "table-cell" || it.local == "covered-table-cell" }) {
                val content = textBody(cell, 0, null).filterIsInstance<OfficeBlock.Paragraph>().filter { !it.isEmpty }
                val times = (cell.attr("number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, OfficeDocument.MAX_COLUMNS)
                repeat(times) { if (cells.size < OfficeDocument.MAX_COLUMNS) cells += content }
            }
            repeat(repeat) { if (rows.size < OfficeDocument.MAX_ROWS) rows += cells }
        }
        return OfficeBlock.Table(trimTable(rows))
    }

    private fun sheet(t: Element): OfficeDocument.Sheet {
        val rows = ArrayList<List<String>>()
        var truncated = false
        loop@ for (row in tableRows(t)) {
            val cells = ArrayList<String>()
            for (cell in row.children().filter { it.local == "table-cell" || it.local == "covered-table-cell" }) {
                val text = cell.children().filter { it.local == "p" }.joinToString("\n") { p ->
                    val runs = ArrayList<OfficeRun>()
                    inline(p, OfficeRun(""), runs, ArrayList())
                    runs.joinToString("") { it.text }
                }
                val times = cell.attr("number-columns-repeated")?.toIntOrNull() ?: 1
                // Le celle vuote ripetute in fondo (fino all'ultima colonna del foglio) non servono.
                repeat(minOf(times, OfficeDocument.MAX_COLUMNS - cells.size).coerceAtLeast(0)) { cells += text }
                if (cells.size >= OfficeDocument.MAX_COLUMNS && text.isNotEmpty()) truncated = true
            }
            val times = row.attr("number-rows-repeated")?.toIntOrNull() ?: 1
            val empty = cells.all { it.isEmpty() }
            for (i in 0 until times) {
                if (rows.size >= OfficeDocument.MAX_ROWS) {
                    if (!empty) truncated = true
                    break@loop
                }
                rows += cells
                if (empty && i > 50) break
            }
        }
        val lastRow = rows.indexOfLast { r -> r.any { it.isNotEmpty() } }
        val kept = rows.take(lastRow + 1)
        val columns = kept.maxOfOrNull { r -> r.indexOfLast { it.isNotEmpty() } + 1 } ?: 0
        return OfficeDocument.Sheet(t.attr("name") ?: "Foglio", kept.map { r -> (0 until columns).map { r.getOrElse(it) { "" } } }, columns, truncated)
    }

    private fun page(page: Element): List<OfficeBlock> {
        class Placed(val y: Double, val x: Double, val blocks: List<OfficeBlock>)
        val out = ArrayList<Placed>()
        for (c in page.children()) {
            if (c.local == "notes" || c.local == "forms") continue
            val cls = c.attr("class")
            if (cls in setOf("notes", "page-number", "footer", "header", "date-time")) continue
            val blocks = ArrayList<OfficeBlock>()
            when (c.local) {
                "frame" -> frame(c, blocks)
                "custom-shape", "rect", "ellipse", "g" -> blocks += textBody(c, 0, null)
            }
            val title = cls == "title"
            val result = if (title) blocks.map { if (it is OfficeBlock.Paragraph) it.copy(heading = 1) else it } else if (cls == "outline") {
                blocks.map { if (it is OfficeBlock.Paragraph && it.bullet == null && !it.isEmpty) it.copy(bullet = "•") else it }
            } else blocks
            val clean = result.filter { it !is OfficeBlock.Paragraph || !it.isEmpty }
            if (clean.isNotEmpty()) out += Placed(if (title) Double.NEGATIVE_INFINITY else length(c.attr("y")), length(c.attr("x")), clean)
        }
        return out.sortedWith(compareBy({ it.y }, { it.x })).flatMap { it.blocks }
    }

    /** Una lunghezza di ODF ("2.5cm", "1in"…) in centimetri, per l'ordine di lettura. */
    private fun length(value: String?): Double {
        if (value == null) return 0.0
        val number = value.takeWhile { it.isDigit() || it == '.' || it == '-' }.toDoubleOrNull() ?: return 0.0
        return when (value.dropWhile { it.isDigit() || it == '.' || it == '-' }) {
            "mm" -> number / 10
            "in" -> number * 2.54
            "pt" -> number / 72 * 2.54
            else -> number
        }
    }
}

// MARK: - RTF

internal object Rtf {
    /** Testo, paragrafi, grassetto, corsivo, sottolineato, barrato, apici e caratteri speciali di un RTF. */
    fun parse(text: String): OfficeDocument {
        if (!text.trimStart().startsWith("{\\rtf")) throw IllegalArgumentException("Non è un RTF")
        class State(var style: OfficeRun, var skip: Boolean, var unicodeSkip: Int)
        val stack = ArrayDeque<State>()
        var state = State(OfficeRun(""), false, 1)
        val blocks = ArrayList<OfficeBlock>()
        val runs = ArrayList<OfficeRun>()
        var align = OfficeAlign.start
        var bullet = false
        val buffer = StringBuilder()
        val bytes = java.io.ByteArrayOutputStream()
        var pendingSkip = 0
        fun flushBytes() {
            if (bytes.size() > 0) {
                buffer.append(String(bytes.toByteArray(), charset("windows-1252")))
                bytes.reset()
            }
        }
        fun flushText() {
            flushBytes()
            if (buffer.isNotEmpty()) {
                runs += state.style.copy(text = buffer.toString())
                buffer.clear()
            }
        }
        fun paragraph() {
            flushText()
            blocks += OfficeBlock.Paragraph(merge(runs.toList()), 0, if (bullet) "•" else null, 0, align)
            runs.clear()
        }
        val destinations = setOf("fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer", "headerl", "headerr", "footerl", "footerr", "listtable", "listoverridetable", "rsidtbl", "generator", "xmlnstbl", "themedata", "colorschememapping", "latentstyles", "datastore", "fldinst", "pntext", "pntxta", "pntxtb", "mmathPr", "filetbl", "revtbl")
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '{' -> {
                    flushText()
                    stack.addLast(state)
                    state = State(state.style, state.skip, state.unicodeSkip)
                    i++
                }
                ch == '}' -> {
                    flushText()
                    state = stack.removeLastOrNull() ?: state
                    i++
                }
                ch == '\\' && i + 1 < text.length -> {
                    val next = text[i + 1]
                    when {
                        next == '\\' || next == '{' || next == '}' -> {
                            if (!state.skip) { if (pendingSkip > 0) pendingSkip-- else { flushBytes(); buffer.append(next) } }
                            i += 2
                        }
                        next == '\'' && i + 3 < text.length -> {
                            val code = text.substring(i + 2, i + 4).toIntOrNull(16)
                            if (!state.skip && code != null) { if (pendingSkip > 0) pendingSkip-- else bytes.write(code) }
                            i += 4
                        }
                        next == '*' -> {
                            state.skip = true
                            i += 2
                        }
                        next == '~' -> { if (!state.skip) { flushBytes(); buffer.append('\u00A0') }; i += 2 }
                        next == '-' || next == '_' -> { if (!state.skip && next == '_') { flushBytes(); buffer.append('-') }; i += 2 }
                        next == '\n' || next == '\r' -> { if (!state.skip) paragraph(); i += 2 }
                        next.isLetter() -> {
                            var j = i + 1
                            while (j < text.length && text[j].isLetter()) j++
                            val word = text.substring(i + 1, j)
                            var k = j
                            if (k < text.length && (text[k] == '-' || text[k].isDigit())) {
                                k++
                                while (k < text.length && text[k].isDigit()) k++
                            }
                            val param = text.substring(j, k).toIntOrNull()
                            if (k < text.length && text[k] == ' ') k++
                            i = k
                            if (word in destinations) {
                                state.skip = true
                                continue
                            }
                            if (state.skip) continue
                            when (word) {
                                "par", "sect", "page" -> paragraph()
                                "line" -> { flushBytes(); buffer.append('\n') }
                                "tab" -> { flushBytes(); buffer.append('\t') }
                                "cell" -> { flushBytes(); buffer.append('\t') }
                                "row" -> paragraph()
                                "emdash" -> { flushBytes(); buffer.append('—') }
                                "endash" -> { flushBytes(); buffer.append('–') }
                                "bullet" -> { flushBytes(); buffer.append('•') }
                                "lquote" -> { flushBytes(); buffer.append('‘') }
                                "rquote" -> { flushBytes(); buffer.append('’') }
                                "ldblquote" -> { flushBytes(); buffer.append('“') }
                                "rdblquote" -> { flushBytes(); buffer.append('”') }
                                "u" -> if (param != null) {
                                    flushBytes()
                                    buffer.append((if (param < 0) param + 65536 else param).toChar())
                                    pendingSkip = state.unicodeSkip
                                }
                                "uc" -> state.unicodeSkip = param ?: 1
                                "b" -> { flushText(); state.style = state.style.copy(bold = param != 0) }
                                "i" -> { flushText(); state.style = state.style.copy(italic = param != 0) }
                                "ul" -> { flushText(); state.style = state.style.copy(underline = param != 0) }
                                "ulnone" -> { flushText(); state.style = state.style.copy(underline = false) }
                                "strike" -> { flushText(); state.style = state.style.copy(strike = param != 0) }
                                "super" -> { flushText(); state.style = state.style.copy(baseline = 1) }
                                "sub" -> { flushText(); state.style = state.style.copy(baseline = -1) }
                                "nosupersub" -> { flushText(); state.style = state.style.copy(baseline = 0) }
                                "plain" -> { flushText(); state.style = OfficeRun("") }
                                "pard" -> { align = OfficeAlign.start; bullet = false }
                                "qc" -> align = OfficeAlign.center
                                "qr" -> align = OfficeAlign.end
                                "qj" -> align = OfficeAlign.justify
                                "ql" -> align = OfficeAlign.start
                                "pnlvlblt" -> bullet = true
                            }
                        }
                        else -> i += 2
                    }
                }
                ch == '\r' || ch == '\n' -> i++
                else -> {
                    if (!state.skip) {
                        if (pendingSkip > 0) pendingSkip-- else { flushBytes(); buffer.append(ch) }
                    }
                    i++
                }
            }
        }
        flushText()
        if (runs.isNotEmpty()) paragraph()
        return OfficeDocument.Text(collapse(blocks))
    }
}

// MARK: - CSV

internal object Csv {
    /** Un CSV (o TSV) come foglio: il separatore è quello più presente nella prima riga tra `;`, `,` e tabulazione. */
    fun parse(text: String, name: String): OfficeDocument {
        val first = text.lineSequence().firstOrNull() ?: ""
        val separator = listOf('\t', ';', ',').maxByOrNull { c -> first.count { it == c } }?.takeIf { c -> first.contains(c) } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var truncated = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(ch)
            } else when (ch) {
                '"' -> quoted = true
                separator -> { row += field.toString(); field.clear() }
                '\r' -> Unit
                '\n' -> {
                    row += field.toString(); field.clear()
                    rows += row; row = ArrayList()
                    if (rows.size >= OfficeDocument.MAX_ROWS) { truncated = i + 1 < text.length; break }
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); rows += row }
        val columns = minOf(rows.maxOfOrNull { it.size } ?: 0, OfficeDocument.MAX_COLUMNS)
        if (rows.any { it.size > OfficeDocument.MAX_COLUMNS }) truncated = true
        return OfficeDocument.Sheets(listOf(OfficeDocument.Sheet(name.substringBeforeLast('.'), rows.map { r -> (0 until columns).map { r.getOrElse(it) { "" } } }, columns, truncated)))
    }
}

// MARK: - Aiuti comuni

/** Unisce i tratti vicini con lo stesso stile. */
internal fun merge(runs: List<OfficeRun>): List<OfficeRun> {
    val out = ArrayList<OfficeRun>()
    for (r in runs) {
        if (r.text.isEmpty()) continue
        val last = out.lastOrNull()
        if (last != null && last.copy(text = "") == r.copy(text = "")) out[out.lastIndex] = last.copy(text = last.text + r.text) else out += r
    }
    return out
}

/** Al più un paragrafo vuoto di seguito (servono solo da spazio), nessuno all'inizio. */
internal fun collapse(blocks: List<OfficeBlock>): List<OfficeBlock> {
    val out = ArrayList<OfficeBlock>()
    for (b in blocks) {
        val empty = b is OfficeBlock.Paragraph && b.isEmpty
        if (empty && (out.isEmpty() || (out.last() as? OfficeBlock.Paragraph)?.isEmpty == true)) continue
        out += b
    }
    while ((out.lastOrNull() as? OfficeBlock.Paragraph)?.isEmpty == true) out.removeAt(out.lastIndex)
    return out
}

/** Toglie righe e colonne vuote in fondo a una tabella. */
private fun trimTable(rows: List<List<List<OfficeBlock.Paragraph>>>): List<List<List<OfficeBlock.Paragraph>>> {
    val lastRow = rows.indexOfLast { r -> r.any { it.isNotEmpty() } }
    val kept = rows.take(lastRow + 1)
    val columns = kept.maxOfOrNull { r -> r.indexOfLast { it.isNotEmpty() } + 1 } ?: 0
    return kept.map { it.take(columns) }
}

/** Il numero di un elenco nel formato di Word (decimal, lowerLetter, upperRoman…). */
internal fun number(n: Int, format: String): String = when (format) {
    "lowerLetter" -> letters(n).lowercase()
    "upperLetter" -> letters(n)
    "lowerRoman" -> roman(n).lowercase()
    "upperRoman" -> roman(n)
    "decimalZero" -> n.toString().padStart(2, '0')
    else -> n.toString()
}

private fun letters(n: Int): String {
    var v = n
    val sb = StringBuilder()
    while (v > 0) {
        v -= 1
        sb.insert(0, 'A' + v % 26)
        v /= 26
    }
    return sb.toString()
}

private fun roman(n: Int): String {
    if (n <= 0 || n >= 4000) return n.toString()
    val values = listOf(1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC", 50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I")
    var v = n
    val sb = StringBuilder()
    for ((value, symbol) in values) while (v >= value) { sb.append(symbol); v -= value }
    return sb.toString()
}

/** "B12" → 1 (colonna da 0). */
internal fun columnIndex(ref: String): Int? {
    var col = 0
    var seen = false
    for (ch in ref) {
        if (ch.isLetter()) {
            col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            seen = true
        } else break
    }
    return if (seen) col - 1 else null
}

/** "A", "B", … "AA": il nome di una colonna di un foglio. */
fun columnName(index: Int): String = letters(index + 1)

/** Come si mostra il numero di una cella di Excel (dal formato del suo stile). */
internal enum class CellFormat { general, date, time, dateTime, percent }

/** Il tipo di un formato numerico di Excel (anche dei file .xls): i formati predefiniti per numero, gli altri dal codice. */
internal fun cellFormat(id: Int, code: String?): CellFormat = when {
    id in 14..17 -> CellFormat.date
    id in 18..21 || id in 45..47 -> CellFormat.time
    id == 22 -> CellFormat.dateTime
    id == 9 || id == 10 -> CellFormat.percent
    code != null -> formatOf(code)
    else -> CellFormat.general
}

private fun formatOf(code: String): CellFormat {
    // Senza le parti tra virgolette, i colori e i caratteri con la barra davanti.
    val clean = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^]]*]"), "").replace(Regex("\\\\."), "").lowercase()
    val date = clean.contains('y') || clean.contains('d') || (clean.contains('m') && !clean.contains('h') && !clean.contains('s'))
    val time = clean.contains('h') || clean.contains('s')
    return when {
        clean.contains('%') -> CellFormat.percent
        date && time -> CellFormat.dateTime
        date -> CellFormat.date
        time -> CellFormat.time
        else -> CellFormat.general
    }
}

/** Un numero di Excel come lo mostrerebbe un foglio in italiano (date dal numero seriale). */
internal fun excelNumber(value: Double, kind: CellFormat, date1904: Boolean): String {
    val epoch = if (date1904) LocalDate.of(1904, 1, 1) else LocalDate.of(1899, 12, 30)
    fun date(): LocalDate = epoch.plusDays(kotlin.math.floor(value).toLong())
    fun time(): String {
        val seconds = Math.round((value - kotlin.math.floor(value)) * 86400).toInt()
        return String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 3600 % 24, seconds / 60 % 60)
    }
    val italian = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    return when (kind) {
        CellFormat.date -> date().format(italian)
        CellFormat.time -> time()
        CellFormat.dateTime -> "${date().format(italian)} ${time()}"
        CellFormat.percent -> plainNumber(value * 100) + "%"
        CellFormat.general -> plainNumber(value)
    }
}

private fun plainNumber(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return value.toString()
    val text = BigDecimal(value).round(MathContext(12)).stripTrailingZeros().toPlainString()
    return text.replace('.', ',')
}
