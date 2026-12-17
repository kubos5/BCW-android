package com.bcw.classeviva.ui.viewer

import java.io.File
import java.io.RandomAccessFile

/**
 * I file di Office 97-2003 (.doc, .xls, .ppt), ancora frequenti tra i materiali dei docenti: il testo,
 * i titoli, gli elenchi e le tabelle di Word, i fogli di Excel e le diapositive di PowerPoint. Niente
 * caratteri, colori e immagini: è l'anteprima semplificata, per il resto c'è "Apri con…".
 *
 * Sono file "Compound File Binary" (un piccolo file system dentro al file, `Cfb`), con un flusso per
 * il contenuto: `WordDocument` e `0Table`/`1Table`, `Workbook`, `PowerPoint Document`. I file cifrati
 * non si leggono.
 */
internal object LegacyOffice {
    /** Il documento, riconosciuto dai flussi che contiene (non dall'estensione). */
    fun read(file: File): OfficeDocument? = Cfb(file).use { cfb ->
        when {
            cfb.has("WordDocument") -> WordBinary(cfb).read()
            cfb.has("Workbook") || cfb.has("Book") -> ExcelBinary(cfb).read()
            cfb.has("PowerPoint Document") -> PowerPointBinary(cfb).read()
            // Anche "EncryptedPackage": un file di Office recente protetto da password.
            else -> null
        }
    }
}

// MARK: - Byte in little endian

private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF
private fun ByteArray.u16(at: Int): Int = u8(at) or (u8(at + 1) shl 8)
private fun ByteArray.i32(at: Int): Int = u16(at) or (u16(at + 2) shl 16)
private fun ByteArray.u32(at: Int): Long = i32(at).toLong() and 0xFFFFFFFFL
private fun ByteArray.f64(at: Int): Double = java.lang.Double.longBitsToDouble((u32(at)) or (u32(at + 4) shl 32))
private fun ByteArray.has(at: Int, count: Int): Boolean = at >= 0 && count >= 0 && at.toLong() + count <= size

/** Una parte di un array, controllando i limiti (i file arrivano da altri). */
private fun ByteArray.slice(at: Int, count: Int): ByteArray {
    require(has(at, count)) { "Fuori dal file" }
    return copyOfRange(at, at + count)
}

private val windows1252 = charset("windows-1252")
private const val NOT_STARTED = Int.MIN_VALUE

// MARK: - Compound File Binary

/** Il contenitore dei file di Office 97-2003: settori, tabella di allocazione e cartelle. */
internal class Cfb(file: File) : AutoCloseable {
    private val raf = RandomAccessFile(file, "r")
    private val length = raf.length()
    private val sectorSize: Int
    private val miniSectorSize: Int
    private val miniCutoff: Long
    private val fat: IntArray
    private val miniFat: IntArray
    private val entries: List<Entry>
    private val miniStream: ByteArray by lazy { entries.firstOrNull()?.let { chain(it.start, minOf(it.size, 4 * OfficeDocument.MAX_PART)) } ?: ByteArray(0) }

    private class Entry(val name: String, val type: Int, val start: Int, val size: Long, val left: Int, val right: Int, val child: Int)

    init {
        val header = ByteArray(512)
        raf.readFully(header)
        require(header.u32(0) == 0xE011CFD0L && header.u32(4) == 0xE11AB1A1L) { "Non è un file di Office 97-2003" }
        val shift = header.u16(0x1E)
        require(shift == 9 || shift == 12) { "Settori non validi" }
        sectorSize = 1 shl shift
        miniSectorSize = 1 shl header.u16(0x20).coerceIn(6, 12)
        miniCutoff = header.u32(0x38)
        val maxSectors = (length / sectorSize + 1).toInt()
        val fatSectors = header.i32(0x2C).coerceIn(0, maxSectors)
        val fatList = ArrayList<Int>()
        for (i in 0 until 109) {
            val s = header.i32(0x4C + i * 4)
            if (s >= 0 && fatList.size < fatSectors) fatList += s
        }
        var difat = header.i32(0x44)
        var guard = 0
        while (difat >= 0 && fatList.size < fatSectors && guard++ < maxSectors) {
            val sector = sector(difat)
            for (i in 0 until sectorSize / 4 - 1) {
                val s = sector.i32(i * 4)
                if (s >= 0 && fatList.size < fatSectors) fatList += s
            }
            difat = sector.i32(sectorSize - 4)
        }
        val perSector = sectorSize / 4
        fat = IntArray(fatList.size * perSector)
        fatList.forEachIndexed { index, s ->
            val sector = sector(s)
            for (i in 0 until perSector) fat[index * perSector + i] = sector.i32(i * 4)
        }
        val directory = chain(header.i32(0x30), 4L * 1024 * 1024)
        entries = (0 until directory.size / 128).map { i ->
            val at = i * 128
            val nameLength = (directory.u16(at + 0x40) / 2 - 1).coerceIn(0, 31)
            val name = String(CharArray(nameLength) { c -> directory.u16(at + c * 2).toChar() })
            Entry(
                name, directory.u8(at + 0x42), directory.i32(at + 0x74), directory.u32(at + 0x78),
                directory.i32(at + 0x44), directory.i32(at + 0x48), directory.i32(at + 0x4C),
            )
        }
        val miniFatStart = header.i32(0x3C)
        miniFat = if (miniFatStart < 0) IntArray(0) else chain(miniFatStart, 64L * 1024 * 1024).let { b -> IntArray(b.size / 4) { b.i32(it * 4) } }
    }

    private fun sector(n: Int): ByteArray {
        val offset = (n.toLong() + 1) * sectorSize
        require(n >= 0 && offset < length) { "Settore fuori dal file" }
        val out = ByteArray(sectorSize)
        raf.seek(offset)
        val count = minOf(sectorSize.toLong(), length - offset).toInt()
        raf.readFully(out, 0, count)
        return out
    }

    /** I settori di una catena, al più `max` byte. */
    private fun chain(start: Int, max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var s = start
        var steps = 0
        while (s >= 0 && out.size() < max) {
            require(s < fat.size && steps++ <= fat.size) { "Catena non valida" }
            out.write(sector(s))
            s = fat[s]
        }
        val bytes = out.toByteArray()
        return if (bytes.size > max) bytes.copyOf(max.toInt()) else bytes
    }

    private fun miniChain(start: Int, size: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val stream = miniStream
        var s = start
        var steps = 0
        while (s >= 0 && out.size() < size) {
            require(s < miniFat.size && steps++ <= miniFat.size) { "Catena non valida" }
            val at = s * miniSectorSize
            require(stream.has(at, miniSectorSize)) { "Mini settore fuori dal file" }
            out.write(stream, at, miniSectorSize)
            s = miniFat[s]
        }
        return out.toByteArray().copyOf(size.toInt())
    }

    /** I nomi del primo livello (le cartelle e i flussi dentro alla radice), senza quelli degli oggetti incorporati. */
    private val topLevel: Map<String, Entry> by lazy {
        val out = HashMap<String, Entry>()
        val stack = ArrayDeque<Int>()
        entries.firstOrNull()?.child?.takeIf { it >= 0 }?.let(stack::add)
        val seen = HashSet<Int>()
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (i !in entries.indices || !seen.add(i)) continue
            val e = entries[i]
            out.putIfAbsent(e.name.lowercase(), e)
            if (e.left >= 0) stack += e.left
            if (e.right >= 0) stack += e.right
        }
        out
    }

    fun has(name: String) = topLevel[name.lowercase()]?.type == 2

    /** Un flusso del primo livello, se c'è e non è troppo grande. */
    fun stream(name: String): ByteArray? {
        val e = topLevel[name.lowercase()]?.takeIf { it.type == 2 } ?: return null
        if (e.size > OfficeDocument.MAX_PART) return null
        return if (e.size < miniCutoff) miniChain(e.start, e.size) else chain(e.start, e.size).also { require(it.size.toLong() == e.size) { "Flusso troncato" } }
    }

    override fun close() = raf.close()
}

// MARK: - Word 97-2003

/**
 * Il testo di un .doc dalla tabella dei pezzi (`Clx`), con le proprietà dei paragrafi (`PlcBtePapx`):
 * stile (titoli e titolo del documento dal foglio stili), elenco (`PlfLst` e `PlfLfo`), allineamento e
 * tabelle.
 */
private class WordBinary(private val cfb: Cfb) {
    private class Piece(val cpStart: Int, val cpEnd: Int, val fc: Int, val compressed: Boolean)
    private class Props(val istd: Int, val inTable: Boolean, val rowEnd: Boolean, val ilfo: Int, val level: Int, val align: OfficeAlign)
    private class Run(val fcStart: Long, val fcEnd: Long, val props: Props)
    /** Un livello di un elenco: formato del numero, primo numero e testo (i caratteri 0…8 sono i numeri dei livelli). */
    private class ListLevel(val format: String, val start: Int, val text: String)

    private val defaultProps = Props(0, inTable = false, rowEnd = false, ilfo = 0, level = 0, align = OfficeAlign.start)
    /** Lo stile dei caratteri per intervallo di posizioni nel flusso (grassetto, corsivo, sottolineato, barrato, apici). */
    private class CharRun(val fcStart: Long, val fcEnd: Long, val style: OfficeRun)
    private var charRuns: List<CharRun> = emptyList()
    /** Lo stile predefinito (`sti`) di ogni stile del documento: 1…9 titoli, 62 titolo del documento. */
    private var styleIds = IntArray(0)
    private var lists = HashMap<Int, List<ListLevel>>()
    private var lfos = ArrayList<Int>()
    private val counters = HashMap<Int, IntArray>()

    fun read(): OfficeDocument {
        val word = cfb.stream("WordDocument") ?: error("Manca il testo")
        require(word.u16(0) == 0xA5EC) { "Non è un documento di Word" }
        val flags = word.u16(0x0A)
        require(flags and 0x0100 == 0) { "Documento cifrato" }
        val table = cfb.stream(if (flags and 0x0200 != 0) "1Table" else "0Table") ?: error("Manca la tabella")
        val csw = word.u16(32)
        val lw = 34 + csw * 2
        val cslw = word.u16(lw)
        val ccpText = word.i32(lw + 2 + 3 * 4)
        val rgFcLcb = lw + 2 + cslw * 4 + 2
        fun fc(i: Int) = word.i32(rgFcLcb + i * 8)
        fun lcb(i: Int) = word.i32(rgFcLcb + i * 8 + 4)
        val pieces = pieces(table.slice(fc(33), lcb(33)))
        val runs = runCatching { papx(word, table.slice(fc(13), lcb(13))) }.getOrDefault(emptyList())
        runCatching { styleIds = styles(table.slice(fc(1), lcb(1))) }
        charRuns = runCatching { chpx(word, table.slice(fc(12), lcb(12))) }.getOrDefault(emptyList())
        if (cbRgFcLcb(word, lw, cslw) > 74) runCatching { readLists(table, fc(73), lcb(73), fc(74), lcb(74)) }
        return OfficeDocument.Text(collapse(blocks(word, pieces, runs, ccpText)))
    }

    private fun cbRgFcLcb(word: ByteArray, lw: Int, cslw: Int) = word.u16(lw + 2 + cslw * 4)

    private fun styles(stsh: ByteArray): IntArray {
        val cbStshi = stsh.u16(0)
        val cstd = stsh.u16(2).coerceAtMost(4000)
        val out = IntArray(cstd) { 0x0FFE }
        var at = 2 + cbStshi
        for (istd in 0 until cstd) {
            if (!stsh.has(at, 2)) break
            val cb = stsh.u16(at)
            at += 2
            if (cb >= 2 && stsh.has(at, 2)) out[istd] = stsh.u16(at) and 0x0FFF
            at += cb
        }
        return out
    }

    private fun readLists(table: ByteArray, fcLst: Int, lcbLst: Int, fcLfo: Int, lcbLfo: Int) {
        if (lcbLst < 2 || lcbLfo < 4) return
        val cLst = table.u16(fcLst).toShort().toInt().coerceIn(0, 2000)
        var lvl = fcLst + lcbLst
        for (k in 0 until cLst) {
            val lstf = fcLst + 2 + k * 28
            if (!table.has(lstf, 28)) return
            val lsid = table.i32(lstf)
            val count = if (table.u8(lstf + 26) and 1 != 0) 1 else 9
            val levels = ArrayList<ListLevel>()
            repeat(count) {
                if (!table.has(lvl, 28)) return
                val start = table.i32(lvl)
                val format = when (table.u8(lvl + 4)) {
                    1 -> "upperRoman"; 2 -> "lowerRoman"; 3 -> "upperLetter"; 4 -> "lowerLetter"; 22 -> "decimalZero"
                    23 -> "bullet"; 255 -> "none"; else -> "decimal"
                }
                lvl += 28 + table.u8(lvl + 25) + table.u8(lvl + 24)
                val cch = table.u16(lvl).coerceAtMost(64)
                val text = if (table.has(lvl + 2, cch * 2)) String(table, lvl + 2, cch * 2, Charsets.UTF_16LE) else ""
                lvl += 2 + cch * 2
                levels += ListLevel(format, start, text)
            }
            lists[lsid] = levels
        }
        val lfoMac = table.i32(fcLfo).coerceIn(0, 10_000)
        for (i in 0 until lfoMac) if (table.has(fcLfo + 4 + i * 16, 4)) lfos += table.i32(fcLfo + 4 + i * 16)
    }

    /** Il segno di una voce d'elenco: un punto, o il numero con quelli dei livelli sopra ("1.", "a)", "2.1"). */
    private fun listLabel(ilfo: Int, level: Int): String? {
        val lsid = lfos.getOrNull(ilfo - 1) ?: return listOf("•", "◦", "▪")[level % 3]
        val levels = lists[lsid] ?: return listOf("•", "◦", "▪")[level % 3]
        val lv = levels.getOrNull(level) ?: levels.firstOrNull() ?: return "•"
        if (lv.format == "bullet") return listOf("•", "◦", "▪")[level % 3]
        if (lv.format == "none") return null
        // Le voci con lo stesso elenco (lsid) continuano la numerazione; un livello riparte dopo uno superiore.
        val c = counters.getOrPut(lsid) { IntArray(9) { NOT_STARTED } }
        val l = level.coerceIn(0, 8)
        c[l] = if (c[l] == NOT_STARTED) lv.start else c[l] + 1
        for (i in l + 1..8) c[i] = NOT_STARTED
        val label = StringBuilder()
        for (ch in lv.text) {
            if (ch.code < 9) {
                val n = ch.code
                val value = if (c[n] == NOT_STARTED) levels.getOrNull(n)?.start ?: 1 else c[n]
                label.append(number(value.coerceAtLeast(0), levels.getOrNull(n)?.format ?: "decimal"))
            } else label.append(ch)
        }
        return label.toString().trim().ifEmpty { "•" }
    }

    private fun pieces(clx: ByteArray): List<Piece> {
        var i = 0
        while (i < clx.size && clx[i].toInt() == 1) i += 3 + clx.u16(i + 1)
        require(i < clx.size && clx[i].toInt() == 2) { "Tabella dei pezzi non valida" }
        val lcb = clx.i32(i + 1)
        val plc = clx.slice(i + 5, lcb)
        val n = (lcb - 4) / 12
        return (0 until n).map { k ->
            val fcValue = plc.i32((n + 1) * 4 + k * 8 + 2)
            val compressed = fcValue and 0x40000000 != 0
            val fc = fcValue and 0x3FFFFFFF
            Piece(plc.i32(k * 4), plc.i32((k + 1) * 4), if (compressed) fc / 2 else fc, compressed)
        }
    }

    /** Le proprietà dei paragrafi per intervallo di posizioni nel flusso del testo. */
    private fun papx(word: ByteArray, plc: ByteArray): List<Run> {
        val n = (plc.size - 4) / 8
        val out = ArrayList<Run>()
        for (k in 0 until n) {
            val pn = plc.i32((n + 1) * 4 + k * 4) and 0x3FFFFF
            val page = word.slice(pn * 512, 512)
            val crun = page.u8(511)
            for (r in 0 until crun) {
                val start = page.u32(r * 4)
                val end = page.u32((r + 1) * 4)
                val bOffset = page.u8((crun + 1) * 4 + r * 13)
                var props = defaultProps
                if (bOffset != 0) {
                    val at = bOffset * 2
                    val cb = page.u8(at)
                    val (from, size) = if (cb != 0) (at + 1) to (2 * cb - 1) else (at + 2) to (2 * page.u8(at + 1))
                    if (page.has(from, size) && size >= 2) props = props(page.slice(from, size))
                }
                out += Run(start, end, props)
            }
        }
        return out.sortedBy { it.fcStart }
    }

    private fun chpx(word: ByteArray, plc: ByteArray): List<CharRun> {
        val n = (plc.size - 4) / 8
        val out = ArrayList<CharRun>()
        for (k in 0 until n) {
            val pn = plc.i32((n + 1) * 4 + k * 4) and 0x3FFFFF
            val page = word.slice(pn * 512, 512)
            val crun = page.u8(511)
            for (r in 0 until crun) {
                val offset = page.u8((crun + 1) * 4 + r) * 2
                var style = OfficeRun("")
                if (offset != 0) {
                    val cb = page.u8(offset)
                    if (page.has(offset + 1, cb)) style = charStyle(page.slice(offset + 1, cb))
                }
                if (style != OfficeRun("")) out += CharRun(page.u32(r * 4), page.u32((r + 1) * 4), style)
            }
        }
        return out.sortedBy { it.fcStart }
    }

    /** Le proprietà dei caratteri che servono: 1 e 0x81 (l'opposto dello stile) valgono acceso. */
    private fun charStyle(grpprl: ByteArray): OfficeRun {
        var style = OfficeRun("")
        sprms(grpprl, 0) { op, at ->
            val on = grpprl.u8(at).let { it == 1 || it == 0x81 }
            when (op) {
                0x0835 -> style = style.copy(bold = on)
                0x0836 -> style = style.copy(italic = on)
                0x0837, 0x2A53 -> style = style.copy(strike = on)
                0x2A3E -> style = style.copy(underline = grpprl.u8(at) != 0)
                0x2A48 -> style = style.copy(baseline = when (grpprl.u8(at)) { 1 -> 1; 2 -> -1; else -> 0 })
            }
        }
        return style
    }

    /** Le proprietà (sprm) di un elenco: codice e posizione del valore; la lunghezza dipende dal codice. */
    private inline fun sprms(grpprl: ByteArray, from: Int, each: (op: Int, at: Int) -> Unit) {
        var i = from
        while (i + 2 <= grpprl.size) {
            val op = grpprl.u16(i)
            i += 2
            val size = when ((op ushr 13) and 7) {
                0, 1 -> 1
                2, 4, 5 -> 2
                3 -> 4
                7 -> 3
                else -> when (op) {
                    0xD608 -> if (grpprl.has(i, 2)) grpprl.u16(i) + 1 else break
                    0xC615 -> if (grpprl.has(i, 1) && grpprl.u8(i) != 255) grpprl.u8(i) + 1 else break
                    else -> if (grpprl.has(i, 1)) grpprl.u8(i) + 1 else break
                }
            }
            if (!grpprl.has(i, size)) break
            each(op, i)
            i += size
        }
    }

    private fun charStyleAt(fc: Long): OfficeRun? {
        var lo = 0
        var hi = charRuns.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val r = charRuns[mid]
            when {
                fc < r.fcStart -> hi = mid - 1
                fc >= r.fcEnd -> lo = mid + 1
                else -> return r.style
            }
        }
        return null
    }

    private fun props(grpprl: ByteArray): Props {
        var inTable = false
        var rowEnd = false
        var ilfo = 0
        var level = 0
        var align = OfficeAlign.start
        sprms(grpprl, 2) { op, i ->
            when (op) {
                0x2416 -> inTable = grpprl.u8(i) != 0
                0x2417 -> rowEnd = grpprl.u8(i) != 0
                0x460B -> ilfo = grpprl.u16(i).toShort().toInt()
                0x260A -> level = grpprl.u8(i).coerceIn(0, 8)
                0x2403, 0x2461 -> align = when (grpprl.u8(i)) { 1 -> OfficeAlign.center; 2 -> OfficeAlign.end; 3, 4, 5 -> OfficeAlign.justify; else -> OfficeAlign.start }
                0x6649 -> inTable = inTable || grpprl.i32(i) > 0
                0x244B -> rowEnd = rowEnd || grpprl.u8(i) != 0
            }
        }
        return Props(grpprl.u16(0), inTable, rowEnd, ilfo, level, align)
    }

    private fun propsAt(runs: List<Run>, fc: Long): Props {
        var lo = 0
        var hi = runs.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val r = runs[mid]
            when {
                fc < r.fcStart -> hi = mid - 1
                fc >= r.fcEnd -> lo = mid + 1
                else -> return r.props
            }
        }
        return defaultProps
    }

    private fun blocks(word: ByteArray, pieces: List<Piece>, runs: List<Run>, ccpText: Int): List<OfficeBlock> {
        val out = ArrayList<OfficeBlock>()
        val text = StringBuilder()
        var link: String? = null
        var style = OfficeRun("")
        val runsInParagraph = ArrayList<OfficeRun>()
        // Campi: il codice (fino al separatore) non si mostra, il risultato sì; HYPERLINK diventa un collegamento.
        class Field(var code: StringBuilder?, var link: String?)
        val fields = ArrayList<Field>()
        var rows = ArrayList<List<List<OfficeBlock.Paragraph>>>()
        var row = ArrayList<List<OfficeBlock.Paragraph>>()
        var cell = ArrayList<OfficeBlock.Paragraph>()

        fun flushRun() {
            if (text.isNotEmpty()) runsInParagraph += style.copy(text = text.toString(), underline = style.underline || link != null, link = link)
            text.setLength(0)
        }
        fun flushTable() {
            if (cell.isNotEmpty()) { row += cell; cell = ArrayList() }
            if (row.isNotEmpty()) { rows += row; row = ArrayList() }
            if (rows.isNotEmpty()) out += OfficeBlock.Table(rows)
            rows = ArrayList()
        }
        fun endParagraph(props: Props, cellMark: Boolean) {
            flushRun()
            val sti = styleIds.getOrElse(props.istd) { if (props.istd in 1..9) props.istd else 0x0FFE }
            val heading = when (sti) { in 1..9 -> sti + 1; 62 -> 1; else -> 0 }
            val merged = merge(runsInParagraph)
            val list = props.ilfo > 0 && heading == 0 && merged.any { it.text.isNotBlank() }
            val paragraph = OfficeBlock.Paragraph(
                merged, heading, if (list) listLabel(props.ilfo, props.level) else null, if (list) props.level else 0, props.align,
            )
            runsInParagraph.clear()
            if (props.inTable || cellMark) {
                when {
                    props.rowEnd -> { if (cell.isNotEmpty()) { row += cell; cell = ArrayList() }; if (row.isNotEmpty()) { rows += row; row = ArrayList() } }
                    cellMark -> { if (!paragraph.isEmpty) cell += paragraph; row += cell; cell = ArrayList() }
                    else -> if (!paragraph.isEmpty) cell += paragraph
                }
                if (rows.size >= OfficeDocument.MAX_ROWS) flushTable()
            } else {
                flushTable()
                out += paragraph
            }
        }

        for (p in pieces) {
            if (p.cpStart >= ccpText) break
            val end = minOf(p.cpEnd, ccpText)
            for (cp in p.cpStart until end) {
                val fc = p.fc.toLong() + (cp - p.cpStart).toLong() * (if (p.compressed) 1 else 2)
                if (fc + (if (p.compressed) 1 else 2) > word.size) break
                val ch = if (p.compressed) String(byteArrayOf(word[fc.toInt()]), windows1252)[0] else word.u16(fc.toInt()).toChar()
                val inCode = fields.any { it.code != null }
                when (ch.code) {
                    0x13 -> { flushRun(); fields += Field(StringBuilder(), null) }
                    0x14 -> fields.lastOrNull()?.let { f ->
                        val code = f.code?.toString()?.trim() ?: ""
                        f.code = null
                        if (code.startsWith("HYPERLINK", ignoreCase = true)) {
                            f.link = Regex("\"([^\"]+)\"").find(code)?.groupValues?.get(1)
                            flushRun()
                            link = f.link
                        }
                    }
                    0x15 -> {
                        val f = fields.removeLastOrNull()
                        if (f?.link != null) { flushRun(); link = fields.lastOrNull { it.link != null }?.link }
                    }
                    else -> if (inCode) {
                        fields.lastOrNull { it.code != null }?.code?.let { if (it.length < 2000) it.append(ch) }
                    } else when (ch.code) {
                        in 0x20..0xFFFF -> {
                            val charStyle = charStyleAt(fc) ?: OfficeRun("")
                            if (charStyle != style) { flushRun(); style = charStyle }
                            text.append(ch)
                        }
                        0x0D, 0x0C -> endParagraph(propsAt(runs, fc), cellMark = false)
                        0x07 -> endParagraph(propsAt(runs, fc), cellMark = true)
                        0x0B -> text.append('\n')
                        0x09 -> text.append('\t')
                        0x1E -> text.append('-')
                        else -> Unit
                    }
                }
            }
        }
        flushRun()
        if (runsInParagraph.isNotEmpty()) out += OfficeBlock.Paragraph(merge(runsInParagraph))
        flushTable()
        return out
    }
}

// MARK: - Excel 97-2003

/** I fogli di un .xls (BIFF8): testi condivisi, numeri con il loro formato, formule già calcolate. */
private class ExcelBinary(private val cfb: Cfb) {
    private class Record(val type: Int, val data: ByteArray)

    private val stream = cfb.stream("Workbook") ?: cfb.stream("Book") ?: error("Manca il foglio")
    private val formats = HashMap<Int, String>()
    private val xfs = ArrayList<CellFormat>()
    private var date1904 = false
    private var shared: List<String> = emptyList()

    private fun records(from: Int): Sequence<Pair<Int, Record>> = sequence {
        var at = from
        while (stream.has(at, 4)) {
            val type = stream.u16(at)
            val len = stream.u16(at + 2)
            if (!stream.has(at + 4, len)) break
            yield(at to Record(type, stream.copyOfRange(at + 4, at + 4 + len)))
            at += 4 + len
        }
    }

    fun read(): OfficeDocument {
        class Bound(val offset: Int, val name: String)
        val sheets = ArrayList<Bound>()
        val globals = records(0).iterator()
        var first = true
        var pendingSst: ArrayList<ByteArray>? = null
        val rawXfs = ArrayList<Int>()
        while (globals.hasNext()) {
            val (_, r) = globals.next()
            if (first) {
                require(r.type == 0x0809 && r.data.u16(0) == 0x0600) { "Solo Excel 97 e successivi" }
                first = false
                continue
            }
            if (pendingSst != null && r.type != 0x003C) {
                shared = sst(pendingSst)
                pendingSst = null
            }
            when (r.type) {
                0x002F -> error("Foglio cifrato")
                0x0022 -> date1904 = r.data.u16(0) == 1
                0x041E -> formats[r.data.u16(0)] = unicode(r.data, 2, wide = true).first
                0x00E0 -> rawXfs += r.data.u16(2)
                0x0085 -> {
                    val visible = r.data.u8(4) and 3 == 0 && r.data.u8(5) == 0
                    if (visible) sheets += Bound(r.data.i32(0), unicode(r.data, 6, wide = false).first)
                }
                0x00FC -> pendingSst = arrayListOf(r.data)
                0x003C -> pendingSst?.add(r.data)
                0x000A -> break
            }
        }
        pendingSst?.let { shared = sst(it) }
        rawXfs.mapTo(xfs) { cellFormat(it, formats[it]) }
        return OfficeDocument.Sheets(sheets.mapNotNull { b -> runCatching { sheet(b.name, b.offset) }.getOrNull() })
    }

    /** Una stringa: lunghezza (1 o 2 byte), un byte di opzioni e i caratteri (1 byte o UTF-16). */
    private fun unicode(data: ByteArray, at: Int, wide: Boolean): Pair<String, Int> {
        val cch = if (wide) data.u16(at) else data.u8(at)
        var i = at + (if (wide) 2 else 1)
        val flags = data.u8(i)
        i += 1
        val high = flags and 1 != 0
        val bytes = cch * (if (high) 2 else 1)
        val count = minOf(bytes, data.size - i).coerceAtLeast(0)
        val text = if (high) String(data, i, count - count % 2, Charsets.UTF_16LE) else String(data, i, count, Charsets.ISO_8859_1)
        return text to (i + bytes)
    }

    /** Le stringhe condivise, che possono continuare nei record CONTINUE (con un nuovo byte di opzioni). */
    private fun sst(chunks: List<ByteArray>): List<String> {
        var chunk = 0
        var at = 8
        val total = chunks[0].i32(4).coerceIn(0, 2_000_000)
        fun ensure() {
            while (chunk < chunks.size && at >= chunks[chunk].size) { chunk += 1; at = 0 }
        }
        fun byte(): Int { ensure(); require(chunk < chunks.size) { "Stringhe troncate" }; return chunks[chunk].u8(at++) }
        fun u16(): Int = byte() or (byte() shl 8)
        fun i32(): Int = u16() or (u16() shl 16)
        fun skip(n: Long) {
            var left = n
            while (left > 0) {
                ensure()
                require(chunk < chunks.size) { "Stringhe troncate" }
                val step = minOf(left, (chunks[chunk].size - at).toLong()).toInt()
                at += step
                left -= step
            }
        }
        val out = ArrayList<String>(minOf(total, 100_000))
        repeat(total) {
            if (chunk >= chunks.size) return out
            val cch = u16()
            val flags = byte()
            var high = flags and 1 != 0
            val runs = if (flags and 8 != 0) u16() else 0
            val ext = if (flags and 4 != 0) i32().toLong() and 0xFFFFFFFFL else 0L
            val sb = StringBuilder(cch)
            var left = cch
            while (left > 0) {
                if (chunk < chunks.size && at >= chunks[chunk].size) {
                    // Il testo continua nel record dopo, con il suo byte di opzioni.
                    chunk += 1
                    at = 0
                    high = byte() and 1 != 0
                }
                if (high) sb.append(u16().toChar()) else sb.append(byte().toChar())
                left -= 1
            }
            skip(runs * 4L + ext)
            out += sb.toString()
        }
        return out
    }

    private fun rk(value: Int): Double {
        val v = if (value and 2 != 0) (value shr 2).toDouble() else java.lang.Double.longBitsToDouble((value.toLong() and 0xFFFFFFFCL) shl 32)
        return if (value and 1 != 0) v / 100 else v
    }

    private fun number(value: Double, xf: Int) = excelNumber(value, xfs.getOrElse(xf) { CellFormat.general }, date1904)

    private fun sheet(name: String, offset: Int): OfficeDocument.Sheet {
        val grid = HashMap<Int, HashMap<Int, String>>()
        var truncated = false
        var maxRow = -1
        var maxCol = -1
        var pendingFormula: Pair<Int, Int>? = null
        fun put(r: Int, c: Int, text: String) {
            if (r >= OfficeDocument.MAX_ROWS || c >= OfficeDocument.MAX_COLUMNS) {
                if (text.isNotEmpty()) truncated = true
                return
            }
            if (text.isEmpty()) return
            grid.getOrPut(r) { HashMap() }[c] = text
            maxRow = maxOf(maxRow, r)
            maxCol = maxOf(maxCol, c)
        }
        var first = true
        for ((_, rec) in records(offset)) {
            val d = rec.data
            if (first) {
                require(rec.type == 0x0809 && d.u16(2) == 0x0010) { "Non è un foglio di lavoro" }
                first = false
                continue
            }
            when (rec.type) {
                0x00FD -> put(d.u16(0), d.u16(2), shared.getOrElse(d.i32(6)) { "" })
                0x0204 -> put(d.u16(0), d.u16(2), unicode(d, 6, wide = true).first)
                0x0203 -> put(d.u16(0), d.u16(2), number(d.f64(6), d.u16(4)))
                0x027E -> put(d.u16(0), d.u16(2), number(rk(d.i32(6)), d.u16(4)))
                0x00BD -> {
                    val row = d.u16(0)
                    val firstCol = d.u16(2)
                    val count = (d.size - 6) / 6
                    for (k in 0 until count) put(row, firstCol + k, number(rk(d.i32(4 + k * 6 + 2)), d.u16(4 + k * 6)))
                }
                0x0205 -> {
                    val value = d.u8(6)
                    put(d.u16(0), d.u16(2), if (d.u8(7) == 0) (if (value != 0) "VERO" else "FALSO") else errorText(value))
                }
                0x0006 -> {
                    val r = d.u16(0)
                    val c = d.u16(2)
                    if (d.u16(12) == 0xFFFF) when (d.u8(6)) {
                        0 -> pendingFormula = r to c
                        1 -> put(r, c, if (d.u8(8) != 0) "VERO" else "FALSO")
                        2 -> put(r, c, errorText(d.u8(8)))
                    } else put(r, c, number(d.f64(6), d.u16(4)))
                }
                0x0207 -> pendingFormula?.let { (r, c) ->
                    put(r, c, unicode(d, 0, wide = true).first)
                    pendingFormula = null
                }
                0x000A -> break
            }
        }
        val rows = (0..maxRow).map { r -> (0..maxCol).map { c -> grid[r]?.get(c) ?: "" } }
        return OfficeDocument.Sheet(name, rows, maxCol + 1, truncated)
    }

    private fun errorText(code: Int) = when (code) {
        0x00 -> "#NULLO!"; 0x07 -> "#DIV/0!"; 0x0F -> "#VALORE!"; 0x17 -> "#RIF!"; 0x1D -> "#NOME?"; 0x24 -> "#NUM!"; 0x2A -> "#N/D"
        else -> "#ERRORE"
    }
}

// MARK: - PowerPoint 97-2003

/**
 * Le diapositive di un .ppt: il testo dei segnaposto (titolo, corpo) dall'elenco delle diapositive e
 * quello delle caselle di testo dai disegni delle diapositive, nell'ordine della presentazione.
 */
private class PowerPointBinary(private val cfb: Cfb) {
    private val doc = cfb.stream("PowerPoint Document") ?: error("Manca la presentazione")

    private class Header(val instance: Int, val type: Int, val length: Int, val container: Boolean)

    private fun header(at: Int): Header? {
        if (!doc.has(at, 8)) return null
        val verInst = doc.u16(at)
        val length = doc.i32(at + 4)
        if (length < 0 || !doc.has(at + 8, length)) return null
        return Header(verInst ushr 4, doc.u16(at + 2), length, verInst and 0xF == 0xF)
    }

    /**
     * Le parti di un testo: titolo (tipi 0 e 6), corpo con o senza punti, o altro; con le proprietà dei
     * paragrafi (`StyleTextPropAtom`) se ci sono.
     */
    private class TextPart(val type: Int, val text: String) {
        var style: ByteArray? = null
    }

    private class ParagraphStyle(val chars: Int, val level: Int, val bullet: Boolean?, val align: OfficeAlign?)

    /** Le proprietà dei paragrafi (TextPFRun): quanti caratteri, livello, punto e allineamento. */
    private fun paragraphStyles(data: ByteArray): List<ParagraphStyle> {
        val out = ArrayList<ParagraphStyle>()
        var i = 0
        while (data.has(i, 10) && out.size < 1000) {
            val count = data.i32(i)
            val level = data.u16(i + 4).coerceIn(0, 8)
            val masks = data.i32(i + 6)
            i += 10
            fun on(bit: Int) = masks and (1 shl bit) != 0
            var bullet: Boolean? = null
            var align: OfficeAlign? = null
            if (masks and 0xF != 0) { if (on(0)) bullet = data.u16(i) and 1 != 0; i += 2 }
            if (on(7)) i += 2
            if (on(4)) i += 2
            if (on(6)) i += 2
            if (on(5)) i += 4
            if (on(11)) {
                align = when (data.u16(i)) { 1 -> OfficeAlign.center; 2 -> OfficeAlign.end; 3 -> OfficeAlign.justify; else -> OfficeAlign.start }
                i += 2
            }
            for (bit in listOf(12, 13, 14, 8, 10, 15)) if (on(bit)) i += 2
            if (on(20)) i += 2 + (if (data.has(i, 2)) data.u16(i) * 4 else 0)
            if (on(16)) i += 2
            if (masks and (7 shl 17) != 0) i += 2
            if (on(21)) i += 2
            if (count <= 0) break
            out += ParagraphStyle(count, level, bullet, align)
        }
        return out
    }

    fun read(): OfficeDocument {
        // Dove sta ogni oggetto (la "persist directory", dall'ultima modifica salvata indietro).
        val (persist, document) = runCatching { persistDirectory() }.getOrDefault(emptyMap<Int, Int>() to null)
        val slides = ArrayList<OfficeDocument.Slide>()
        val list = document?.let { persist[it] }?.let(::slideListIn) ?: slideListIn(0)
        if (list != null) {
            for ((index, entry) in list.withIndex()) {
                val (persistId, parts) = entry
                val drawing = persist[persistId]?.let { offset -> runCatching { slideTexts(offset) }.getOrDefault(emptyList()) } ?: emptyList()
                // Le caselle che ripetono il testo di un segnaposto (alcuni programmi lo scrivono in tutti e due i posti).
                slides += OfficeDocument.Slide(index + 1, blocks(parts + drawing.filter { d -> parts.none { it.text == d.text } }))
            }
        } else {
            // Senza l'elenco: le diapositive nell'ordine in cui stanno nel file.
            var at = 0
            while (true) {
                val h = header(at) ?: break
                if (h.type == 0x03EE) slides += OfficeDocument.Slide(slides.size + 1, blocks(texts(at + 8, at + 8 + h.length)))
                at += if (h.container && h.type != 0x03EE) 8 else 8 + h.length
                if (slides.size >= 500) break
            }
        }
        return OfficeDocument.Slides(slides)
    }

    /** Dove sta ogni oggetto (persist id → posizione) e il riferimento del documento più recente. */
    private fun persistDirectory(): Pair<Map<Int, Int>, Int?> {
        val user = cfb.stream("Current User") ?: return emptyMap<Int, Int>() to null
        var edit = user.i32(16)
        val out = HashMap<Int, Int>()
        var document: Int? = null
        var guard = 0
        while (edit > 0 && guard++ < 1000) {
            val h = header(edit) ?: break
            if (h.type != 0x0FF5) break
            val body = edit + 8
            if (document == null) document = doc.i32(body + 16)
            val lastEdit = doc.i32(body + 8)
            val dirOffset = doc.i32(body + 12)
            val dir = header(dirOffset) ?: break
            if (dir.type == 0x1772) {
                var i = dirOffset + 8
                val end = i + dir.length
                while (i + 4 <= end) {
                    val info = doc.i32(i)
                    val first = info and 0xFFFFF
                    val count = (info ushr 20) and 0xFFF
                    i += 4
                    for (k in 0 until count) {
                        if (i + 4 > end) break
                        out.putIfAbsent(first + k, doc.i32(i))
                        i += 4
                    }
                }
            }
            if (lastEdit == edit) break
            edit = lastEdit
        }
        return out to document
    }

    /**
     * L'elenco delle diapositive (istanza 0 di SlideListWithText) nel documento che parte da `from`, o nel
     * primo che si trova da lì: per ogni diapositiva il riferimento e i testi dei segnaposto.
     */
    private fun slideListIn(from: Int): List<Pair<Int, List<TextPart>>>? {
        var at = from
        var steps = 0
        while (steps++ < 100_000) {
            val h = header(at) ?: return null
            when {
                h.type == 0x0FF0 && h.instance == 0 -> return slideList(at + 8, at + 8 + h.length)
                h.type == 0x03E8 -> at += 8 // dentro al documento
                else -> at += 8 + h.length
            }
        }
        return null
    }

    private fun slideList(from: Int, to: Int): List<Pair<Int, List<TextPart>>> {
        val out = ArrayList<Pair<Int, MutableList<TextPart>>>()
        var type = 4
        var at = from
        while (at < to) {
            val h = header(at) ?: break
            val body = at + 8
            when (h.type) {
                0x03F3 -> out += doc.i32(body) to ArrayList()
                0x0F9F -> type = doc.i32(body)
                0x0FA0 -> out.lastOrNull()?.second?.add(TextPart(type, String(doc, body, h.length - h.length % 2, Charsets.UTF_16LE)))
                0x0FA8 -> out.lastOrNull()?.second?.add(TextPart(type, String(doc, body, h.length, windows1252)))
                0x0FA1 -> out.lastOrNull()?.second?.lastOrNull()?.style = doc.copyOfRange(body, body + h.length)
            }
            at = body + h.length
        }
        return out
    }

    private fun slideTexts(offset: Int): List<TextPart> {
        val h = header(offset) ?: return emptyList()
        if (h.type != 0x03EE) return emptyList()
        return texts(offset + 8, offset + 8 + h.length)
    }

    /** I testi delle caselle di testo (non dei segnaposto, già nell'elenco) dentro a un disegno. */
    private fun texts(from: Int, to: Int): List<TextPart> {
        val out = ArrayList<TextPart>()
        var type = 4
        var at = from
        while (at < to) {
            val h = header(at) ?: break
            val body = at + 8
            when {
                h.container -> { at = body; continue }
                h.type == 0x0F9F -> type = doc.i32(body)
                h.type == 0x0FA0 -> out += TextPart(type, String(doc, body, h.length - h.length % 2, Charsets.UTF_16LE))
                h.type == 0x0FA8 -> out += TextPart(type, String(doc, body, h.length, windows1252))
                h.type == 0x0FA1 -> out.lastOrNull()?.style = doc.copyOfRange(body, body + h.length)
            }
            at = body + h.length
        }
        return out
    }

    private fun blocks(parts: List<TextPart>): List<OfficeBlock> {
        val ordered = parts.filter { it.type == 0 || it.type == 6 } + parts.filter { it.type != 0 && it.type != 6 && it.type != 2 }
        val out = ArrayList<OfficeBlock>()
        for (part in ordered) {
            val title = part.type == 0 || part.type == 6
            val bodyBullets = part.type == 1 || part.type == 7 || part.type == 8
            val styles = part.style?.let { runCatching { paragraphStyles(it) }.getOrNull() } ?: emptyList()
            var offset = 0
            for (line in part.text.split('\r')) {
                // Le proprietà del paragrafo sono quelle del tratto che contiene il suo primo carattere.
                var covered = 0
                val style = styles.firstOrNull { covered += it.chars; offset < covered }
                offset += line.length + 1
                val text = line.replace('\u000B', '\n').trim { it == ' ' || it == '\u0000' }
                if (text.isBlank()) continue
                val bulleted = !title && (style?.bullet ?: bodyBullets)
                val level = if (bulleted) style?.level ?: 0 else 0
                out += OfficeBlock.Paragraph(
                    listOf(OfficeRun(text)), heading = if (title) 1 else 0, bullet = if (bulleted) listOf("•", "◦", "▪")[level % 3] else null,
                    level = level, align = style?.align ?: OfficeAlign.start,
                )
            }
        }
        return out
    }
}
