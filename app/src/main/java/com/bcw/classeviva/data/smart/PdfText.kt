package com.bcw.classeviva.data.smart

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Il testo di un PDF, per cercare date e importi nelle circolari: solo le lettere e l'ordine delle righe, non la
 * grafica. Legge ciò che scrivono Word, LibreOffice, Google Documenti e le segreterie digitali. Un PDF fatto di
 * scansioni non ha testo e uno protetto non si legge: in quei casi il risultato è vuoto.
 */
internal class PdfText private constructor(private val data: ByteArray) {

    // MARK: Oggetti

    private class Name(val value: String) { override fun toString() = value }
    private class Ref(val id: Int)
    private class Operator(val value: String)
    private class Stream(val dict: Map<String, Any?>, val from: Int, val to: Int, val bytes: ByteArray)
    private object End

    /** Legge numeri, testi, nomi, elenchi e dizionari da un pezzo di file. */
    private inner class Reader(val b: ByteArray, var at: Int, val end: Int) {
        private fun isSpace(c: Int) = c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32
        private fun isDelimiter(c: Int) = c == '('.code || c == ')'.code || c == '<'.code || c == '>'.code || c == '['.code || c == ']'.code || c == '{'.code || c == '}'.code || c == '/'.code || c == '%'.code
        fun peek() = if (at < end) b[at].toInt() and 0xFF else -1

        fun skipSpace() {
            while (at < end) {
                val c = peek()
                if (isSpace(c)) at++ else if (c == '%'.code) { while (at < end && peek() != 10 && peek() != 13) at++ } else return
            }
        }

        private fun word(): String {
            val start = at
            while (at < end && !isSpace(peek()) && !isDelimiter(peek())) at++
            return String(b, start, at - start, Charsets.ISO_8859_1)
        }

        fun next(depth: Int = 0): Any? {
            skipSpace()
            if (at >= end || depth > 40) return End
            when (val c = peek()) {
                '/'.code -> { at++; return Name(word().replace(HEX_NAME) { it.groupValues[1].toInt(16).toChar().toString() }) }
                '('.code -> return text()
                '['.code -> {
                    at++
                    val list = ArrayList<Any?>()
                    while (true) {
                        skipSpace()
                        if (at >= end) return list
                        if (peek() == ']'.code) { at++; return list }
                        val v = next(depth + 1)
                        if (v === End) return list
                        if (v is Operator && v.value == "R" && list.size >= 2) { list.removeAt(list.size - 1); list.add(Ref((list.removeAt(list.size - 1) as? Double)?.toInt() ?: -1)) } else list.add(v)
                    }
                }
                '<'.code -> {
                    if (at + 1 < end && b[at + 1].toInt() == '<'.code) {
                        at += 2
                        return dictionary(depth)
                    }
                    at++
                    val digits = StringBuilder()
                    while (at < end && peek() != '>'.code) { val d = peek(); if (Character.digit(d, 16) >= 0) digits.append(d.toChar()); at++ }
                    at++
                    if (digits.length % 2 == 1) digits.append('0')
                    return ByteArray(digits.length / 2) { digits.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
                }
                ')'.code, ']'.code, '>'.code, '{'.code, '}'.code -> { at++; return Operator(c.toChar().toString()) }
                else -> {
                    val w = word()
                    if (w.isEmpty()) { at++; return Operator("") }
                    val first = w[0]
                    if (first.isDigit() || first == '-' || first == '+' || first == '.') w.toDoubleOrNull()?.let { return it }
                    return when (w) { "true" -> true; "false" -> false; "null" -> null; else -> Operator(w) }
                }
            }
        }

        private fun dictionary(depth: Int): Map<String, Any?> {
            val map = HashMap<String, Any?>()
            val pending = ArrayList<Any?>()
            var key: String? = null
            fun close() { key?.let { map[it] = if (pending.size >= 3 && (pending.last() as? Operator)?.value == "R") Ref((pending[pending.size - 3] as? Double)?.toInt() ?: -1) else pending.firstOrNull() }; pending.clear() }
            while (true) {
                skipSpace()
                if (at >= end) break
                if (peek() == '>'.code) { at = minOf(at + 2, end); break }
                val v = next(depth + 1)
                if (v === End) break
                // Un nome è una chiave, a meno che non sia il valore di quella prima.
                if (v is Name && (key == null || pending.isNotEmpty())) { close(); key = v.value } else pending.add(v)
            }
            close()
            return map
        }

        private fun text(): ByteArray {
            at++
            val out = ByteArrayOutputStream()
            var open = 1
            while (at < end) {
                var c = peek(); at++
                when (c) {
                    '('.code -> { open++; out.write(c) }
                    ')'.code -> { if (--open == 0) break; out.write(c) }
                    '\\'.code -> {
                        c = peek(); at++
                        when (c) {
                            'n'.code -> out.write(10); 'r'.code -> out.write(13); 't'.code -> out.write(9); 'b'.code -> out.write(8); 'f'.code -> out.write(12)
                            13 -> if (peek() == 10) at++
                            10 -> {}
                            in '0'.code..'7'.code -> {
                                var v = c - 48
                                repeat(2) { if (peek() in '0'.code..'7'.code) { v = v * 8 + peek() - 48; at++ } }
                                out.write(v and 0xFF)
                            }
                            else -> out.write(c)
                        }
                    }
                    else -> out.write(c)
                }
            }
            return out.toByteArray()
        }
    }

    private val objects = HashMap<Int, Any?>()
    private var root: Any? = null
    private var isEncrypted = false

    private fun resolve(v: Any?): Any? { var x = v; repeat(8) { x = (x as? Ref)?.let { r -> objects[r.id] } ?: return x.takeIf { it !is Ref } }; return x }
    @Suppress("UNCHECKED_CAST") private fun dict(v: Any?): Map<String, Any?>? = resolve(v).let { (it as? Stream)?.dict ?: it as? Map<String, Any?> }
    private fun list(v: Any?): List<Any?> = resolve(v) as? List<Any?> ?: emptyList()
    private fun number(v: Any?): Double? = resolve(v) as? Double
    private fun name(v: Any?): String? = (resolve(v) as? Name)?.value

    private fun find(what: ByteArray, from: Int, to: Int = data.size): Int {
        var i = from
        while (i <= to - what.size) {
            var k = 0
            while (k < what.size && data[i + k] == what[k]) k++
            if (k == what.size) return i
            i++
        }
        return -1
    }

    /**
     * Gli oggetti si trovano scorrendo il file e non dall'indice in fondo: così si leggono anche i PDF firmati (dentro
     * a un `.p7m`), quelli con l'indice rovinato e quelli aggiornati più volte (vale l'ultima versione).
     */
    private fun load() {
        val packed = ArrayList<Stream>()
        var at = 0
        while (true) {
            val i = find(OBJ, at)
            if (i < 0) break
            at = i + 3
            // "12 0 obj": prima il numero dell'oggetto, poi la revisione.
            var p = i - 1
            fun spaces(): Boolean { val s = p; while (p >= 0 && data[p].toInt().let { it == 32 || it == 10 || it == 13 || it == 9 }) p--; return p < s }
            fun digits(): Int? { val e = p; while (p >= 0 && data[p] in 48..57 && e - p < 10) p--; return if (p == e) null else String(data, p + 1, e - p, Charsets.ISO_8859_1).toIntOrNull() }
            spaces()
            digits() ?: continue
            if (!spaces()) continue
            val id = digits() ?: continue
            val reader = Reader(data, i + 3, data.size)
            val value = reader.next()
            reader.skipSpace()
            if (value is Map<*, *> && find(STREAM, reader.at, minOf(reader.at + 6, data.size)) == reader.at) {
                var from = reader.at + 6
                if (from < data.size && data[from].toInt() == 13) from++
                if (from < data.size && data[from].toInt() == 10) from++
                @Suppress("UNCHECKED_CAST") val d = value as Map<String, Any?>
                val length = (d["Length"] as? Double)?.toInt()
                var to = if (length != null && from + length <= data.size && find(END_STREAM, from + length, minOf(from + length + 20, data.size)) >= 0) from + length else find(END_STREAM, from)
                if (to < 0) to = data.size
                val stream = Stream(d, from, to, data)
                objects[id] = stream
                when ((d["Type"] as? Name)?.value) {
                    "ObjStm" -> packed += stream
                    "XRef" -> { d["Root"]?.let { root = it }; if (d["Encrypt"] != null) isEncrypted = true }
                }
                at = to
            } else {
                objects[id] = value
                at = maxOf(at, minOf(reader.at, data.size))
            }
        }
        at = 0
        while (true) {
            val i = find(TRAILER, at)
            if (i < 0) break
            at = i + 7
            @Suppress("UNCHECKED_CAST") val d = Reader(data, at, data.size).next() as? Map<String, Any?> ?: continue
            d["Root"]?.let { root = it }
            if (d["Encrypt"] != null) isEncrypted = true
        }
        if (isEncrypted) return
        for (s in packed) {
            val bytes = decode(s) ?: continue
            val n = number(s.dict["N"])?.toInt() ?: continue
            val first = number(s.dict["First"])?.toInt() ?: continue
            val header = Reader(bytes, 0, minOf(first, bytes.size))
            val entries = (0 until n).mapNotNull { val id = header.next() as? Double; val offset = header.next() as? Double; if (id == null || offset == null) null else id.toInt() to first + offset.toInt() }
            for ((id, offset) in entries) if (offset < bytes.size) objects[id] = Reader(bytes, offset, bytes.size).next()
        }
    }

    private fun decode(s: Stream): ByteArray? {
        var bytes = s.bytes.copyOfRange(s.from, s.to)
        val filters = resolve(s.dict["Filter"]).let { if (it is List<*>) it.map { f -> name(f) } else listOfNotNull((it as? Name)?.value) }
        val params = resolve(s.dict["DecodeParms"]).let { if (it is List<*>) it.map { p -> dict(p) } else listOf(dict(it)) }
        for ((i, f) in filters.withIndex()) {
            bytes = when (f) {
                "FlateDecode", "Fl" -> unpredict(inflate(bytes), params.getOrNull(i))
                "ASCIIHexDecode", "AHx" -> (Reader("<".toByteArray() + bytes, 0, bytes.size + 1).next() as? ByteArray) ?: return null
                "ASCII85Decode", "A85" -> ascii85(bytes)
                // Immagini e compressioni che non servono per il testo.
                else -> return null
            }
        }
        return bytes
    }

    private fun inflate(bytes: ByteArray): ByteArray {
        val inflater = Inflater()
        val out = ByteArrayOutputStream(bytes.size * 3)
        try {
            inflater.setInput(bytes)
            val buffer = ByteArray(1 shl 15)
            while (!inflater.finished() && out.size() < MAX_STREAM) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                out.write(buffer, 0, n)
            }
        } catch (_: java.util.zip.DataFormatException) {
            // Un pezzo rovinato in fondo: vale quello che si è letto.
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }

    private fun unpredict(bytes: ByteArray, params: Map<String, Any?>?): ByteArray {
        val predictor = number(params?.get("Predictor"))?.toInt() ?: 1
        if (predictor < 10) return bytes
        val columns = number(params?.get("Columns"))?.toInt() ?: 1
        val pixel = maxOf(1, (number(params?.get("Colors")) ?: 1.0).toInt() * (number(params?.get("BitsPerComponent")) ?: 8.0).toInt() / 8)
        val row = columns * pixel
        if (row !in 1..100_000) return bytes
        val out = ByteArray(bytes.size / (row + 1) * row)
        for (r in 0 until bytes.size / (row + 1)) {
            val type = bytes[r * (row + 1)].toInt()
            for (c in 0 until row) {
                val a = if (c >= pixel) out[r * row + c - pixel].toInt() and 0xFF else 0
                val b = if (r > 0) out[(r - 1) * row + c].toInt() and 0xFF else 0
                val d = if (r > 0 && c >= pixel) out[(r - 1) * row + c - pixel].toInt() and 0xFF else 0
                val guess = when (type) {
                    1 -> a; 2 -> b; 3 -> (a + b) / 2
                    4 -> { val p = a + b - d; val pa = abs(p - a); val pb = abs(p - b); val pd = abs(p - d); if (pa <= pb && pa <= pd) a else if (pb <= pd) b else d }
                    else -> 0
                }
                out[r * row + c] = (bytes[r * (row + 1) + 1 + c] + guess).toByte()
            }
        }
        return out
    }

    private fun ascii85(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var value = 0L
        var n = 0
        for (byte in bytes) {
            val c = byte.toInt()
            if (c == '~'.code) break
            if (c == 'z'.code && n == 0) { repeat(4) { out.write(0) }; continue }
            if (c !in 33..117) continue
            value = value * 85 + (c - 33)
            if (++n == 5) { for (k in 3 downTo 0) out.write((value shr (8 * k)).toInt() and 0xFF); value = 0; n = 0 }
        }
        if (n > 1) {
            repeat(5 - n) { value = value * 85 + 84 }
            for (k in 3 downTo 5 - n) out.write((value shr (8 * k)).toInt() and 0xFF)
        }
        return out.toByteArray()
    }

    // MARK: Caratteri

    /** Da codici a lettere, con la larghezza di ognuno (in millesimi del corpo). */
    private inner class Font(d: Map<String, Any?>) {
        private val composite = name(d["Subtype"]) == "Type0"
        private val unicode = HashMap<Int, String>()
        private var codeBytes = if (composite) 2 else 1
        private val widths = HashMap<Int, Double>()
        private var defaultWidth = if (composite) 1000.0 else 500.0
        private val simple = Array(256) { String(byteArrayOf(it.toByte()), WINDOWS) }

        init {
            (resolve(d["ToUnicode"]) as? Stream)?.let(::decode)?.let(::readMap)
            if (composite) {
                val child = dict(list(d["DescendantFonts"]).firstOrNull())
                defaultWidth = number(child?.get("DW")) ?: 1000.0
                val w = list(child?.get("W")).map(::resolve)
                var i = 0
                while (i + 1 < w.size) {
                    val first = (w[i] as? Double)?.toInt() ?: break
                    val second = w[i + 1]
                    if (second is List<*>) { for ((k, v) in second.withIndex()) number(v)?.let { widths[first + k] = it }; i += 2 } else {
                        val last = (second as? Double)?.toInt() ?: break
                        val value = number(w.getOrNull(i + 2)) ?: break
                        for (k in first..minOf(last, first + 5000)) widths[k] = value
                        i += 3
                    }
                }
            } else {
                val first = number(d["FirstChar"])?.toInt() ?: 0
                for ((k, v) in list(d["Widths"]).withIndex()) number(v)?.let { widths[first + k] = it }
                val encoding = resolve(d["Encoding"])
                if ((encoding as? Name)?.value == "MacRomanEncoding" || name(dict(encoding)?.get("BaseEncoding")) == "MacRomanEncoding") {
                    val mac = runCatching { java.nio.charset.Charset.forName("x-MacRoman") }.getOrNull()
                    if (mac != null) for (k in 128..255) simple[k] = String(byteArrayOf(k.toByte()), mac)
                }
                var code = 0
                for (v in list((encoding as? Map<*, *>)?.get("Differences"))) when (val x = resolve(v)) {
                    is Double -> code = x.toInt()
                    is Name -> { if (code in 0..255) glyph(x.value)?.let { simple[code] = it }; code++ }
                }
            }
        }

        private fun readMap(bytes: ByteArray) {
            val r = Reader(bytes, 0, bytes.size)
            val stack = ArrayList<Any?>()
            fun code(v: Any?) = (v as? ByteArray)?.fold(0) { n, x -> (n shl 8) or (x.toInt() and 0xFF) }
            fun string(v: Any?) = (v as? ByteArray)?.let { String(it, Charsets.UTF_16BE) }
            while (true) {
                val v = r.next()
                if (v === End) break
                if (v !is Operator) { stack.add(v); continue }
                when (v.value) {
                    "endcodespacerange" -> (stack.lastOrNull() as? ByteArray)?.let { codeBytes = it.size.coerceIn(1, 4) }
                    "endbfchar" -> for (i in 0 until stack.size - 1 step 2) { val c = code(stack[i]); val s = string(stack[i + 1]); if (c != null && s != null) unicode[c] = s }
                    "endbfrange" -> for (i in 0 until stack.size - 2 step 3) {
                        val from = code(stack[i]) ?: continue
                        val to = code(stack[i + 1]) ?: continue
                        val target = stack[i + 2]
                        if (target is List<*>) for ((k, t) in target.withIndex()) string(t)?.let { unicode[from + k] = it }
                        else string(target)?.takeIf { it.isNotEmpty() }?.let { s -> for (k in from..minOf(to, from + 65535)) unicode[k] = s.dropLast(1) + (s.last() + (k - from)) }
                    }
                }
                // "begin…" ha davanti quante righe seguono: non è un dato.
                stack.clear()
            }
        }

        fun read(bytes: ByteArray, each: (text: String, width: Double, isSpace: Boolean) -> Unit) {
            var i = 0
            while (i < bytes.size) {
                var code = 0
                val n = minOf(codeBytes, bytes.size - i)
                repeat(n) { code = (code shl 8) or (bytes[i + it].toInt() and 0xFF) }
                i += codeBytes
                val text = unicode[code] ?: if (codeBytes == 1 && !composite) simple[code] else ""
                each(text, widths[code] ?: defaultWidth, n == 1 && code == 32)
            }
        }
    }

    private fun glyph(name: String): String? {
        if (name.length == 1) return name
        GLYPHS[name]?.let { return it }
        Regex("^uni([0-9A-Fa-f]{4})").find(name)?.let { return it.groupValues[1].toInt(16).toChar().toString() }
        // "agrave", "Eacute": la lettera e il suo accento.
        for ((ending, mark) in ACCENTS) if (name.length == ending.length + 1 && name.endsWith(ending)) return java.text.Normalizer.normalize("${name[0]}$mark", java.text.Normalizer.Form.NFC)
        return null
    }

    // MARK: Pagine

    private class Matrix(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double, val f: Double) {
        /** Prima questa, poi `o`. */
        fun then(o: Matrix) = Matrix(a * o.a + b * o.c, a * o.b + b * o.d, c * o.a + d * o.c, c * o.b + d * o.d, e * o.a + f * o.c + o.e, e * o.b + f * o.d + o.f)
    }

    private class Line(val y: Double, val size: Double, var endX: Double) { val text = StringBuilder() }

    private fun pages(): List<Pair<Map<String, Any?>, Map<String, Any?>?>> {
        val out = ArrayList<Pair<Map<String, Any?>, Map<String, Any?>?>>()
        val seen = HashSet<Any>()
        fun walk(node: Any?, inherited: Map<String, Any?>?, depth: Int) {
            val d = dict(node) ?: return
            if (depth > 30 || out.size >= MAX_PAGES || !seen.add(System.identityHashCode(d))) return
            val resources = dict(d["Resources"]) ?: inherited
            val kids = list(d["Kids"])
            if (kids.isNotEmpty()) for (k in kids) walk(k, resources, depth + 1) else if (d["Contents"] != null) out += d to resources
        }
        walk(dict(root)?.get("Pages"), null, 0)
        if (out.isEmpty()) for ((_, o) in objects.toSortedMap()) { val d = dict(o); if (name(d?.get("Type")) == "Page") out += d!! to dict(d["Resources"]) }
        return out.take(MAX_PAGES)
    }

    private val fonts = HashMap<Any, Font>()

    private fun run(content: ByteArray, resources: Map<String, Any?>?, start: Matrix, lines: MutableList<Line>, depth: Int) {
        val fontList = dict(resources?.get("Font"))
        val r = Reader(content, 0, content.size)
        val args = ArrayList<Any?>()
        var ctm = start
        val saved = ArrayList<Matrix>()
        val one = Matrix(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        var text = one
        var line = one
        var font: Font? = null
        var size = 0.0
        var leading = 0.0
        var charSpace = 0.0
        var wordSpace = 0.0
        var scale = 1.0
        fun n(i: Int) = args.getOrNull(i) as? Double ?: 0.0
        fun move(x: Double, y: Double) { line = Matrix(1.0, 0.0, 0.0, 1.0, x, y).then(line); text = line }
        fun show(bytes: ByteArray) {
            val f = font ?: return
            val out = StringBuilder()
            var advance = 0.0
            f.read(bytes) { t, w, isSpace -> out.append(t); advance += (w / 1000 * size + charSpace + if (isSpace) wordSpace else 0.0) * scale }
            val from = text.then(ctm)
            val height = abs(size * from.d).takeIf { it > 0.1 } ?: abs(size * from.b)
            text = Matrix(1.0, 0.0, 0.0, 1.0, advance, 0.0).then(text)
            val to = text.then(ctm)
            val last = lines.lastOrNull()
            if (last != null && abs(last.y - from.f) < maxOf(last.size, height) * 0.45 && from.e >= last.endX - height * 1.5) {
                if (from.e - last.endX > height * 0.18 && last.text.lastOrNull() != ' ' && out.firstOrNull() != ' ') last.text.append(' ')
                last.text.append(out)
                last.endX = to.e
            } else if (out.isNotBlank()) lines += Line(from.f, height, to.e).also { it.text.append(out) }
        }
        while (true) {
            val v = r.next()
            if (v === End) break
            if (v !is Operator) { args.add(v); if (args.size > 4000) args.clear(); continue }
            when (v.value) {
                "q" -> saved.add(ctm)
                "Q" -> if (saved.isNotEmpty()) ctm = saved.removeAt(saved.size - 1)
                "cm" -> ctm = Matrix(n(0), n(1), n(2), n(3), n(4), n(5)).then(ctm)
                "BT" -> { text = one; line = one }
                "Tf" -> {
                    size = n(1)
                    font = (args.getOrNull(0) as? Name)?.let { dict(fontList?.get(it.value)) }?.let { d -> fonts.getOrPut(System.identityHashCode(d)) { Font(d) } }
                }
                "Td" -> move(n(0), n(1))
                "TD" -> { leading = -n(1); move(n(0), n(1)) }
                "Tm" -> { line = Matrix(n(0), n(1), n(2), n(3), n(4), n(5)); text = line }
                "T*" -> move(0.0, -leading)
                "TL" -> leading = n(0)
                "Tc" -> charSpace = n(0)
                "Tw" -> wordSpace = n(0)
                "Tz" -> scale = n(0) / 100
                "Tj" -> (args.lastOrNull() as? ByteArray)?.let(::show)
                "'" -> { move(0.0, -leading); (args.lastOrNull() as? ByteArray)?.let(::show) }
                "\"" -> { wordSpace = n(0); charSpace = n(1); move(0.0, -leading); (args.lastOrNull() as? ByteArray)?.let(::show) }
                "TJ" -> for (x in args.lastOrNull() as? List<*> ?: emptyList<Any?>()) when (x) {
                    is ByteArray -> show(x)
                    is Double -> text = Matrix(1.0, 0.0, 0.0, 1.0, -x / 1000 * size * scale, 0.0).then(text)
                }
                "Do" -> if (depth < 5) {
                    val form = (args.lastOrNull() as? Name)?.let { resolve(dict(resources?.get("XObject"))?.get(it.value)) } as? Stream
                    if (form != null && name(form.dict["Subtype"]) == "Form") decode(form)?.let { bytes ->
                        val m = list(form.dict["Matrix"]).mapNotNull(::number)
                        run(bytes, dict(form.dict["Resources"]) ?: resources, if (m.size == 6) Matrix(m[0], m[1], m[2], m[3], m[4], m[5]).then(ctm) else ctm, lines, depth + 1)
                    }
                }
                // Un'immagine scritta dentro alla pagina: i suoi byte non sono comandi.
                "ID" -> { var p = r.at; while (p + 2 < content.size && !(content[p].toInt() == 'E'.code && content[p + 1].toInt() == 'I'.code && content[p + 2].toInt() <= 32 && p > 0 && content[p - 1].toInt() <= 32)) p++; r.at = minOf(p + 2, content.size) }
            }
            args.clear()
        }
    }

    /** Le righe di una pagina riunite in paragrafi: a capo solo dove finisce una frase o c'è più spazio. */
    private fun paragraphs(lines: List<Line>): String {
        val out = StringBuilder()
        val longest = lines.maxOfOrNull { it.text.length } ?: return ""
        var before: Line? = null
        for (l in lines) {
            val t = l.text.toString().replace(Regex("[ \\t\\u00a0]+"), " ").replace(PRIVATE, "•").trim()
            if (t.isEmpty()) continue
            val p = before
            if (p != null) {
                val gap = p.y - l.y
                val previous = p.text.trimEnd()
                val breaks = gap < -1 || gap > maxOf(p.size, l.size) * 2.1 || previous.endsWith('.') || previous.endsWith(':') || previous.endsWith(';') || previous.length < longest * 0.55 || BULLET.containsMatchIn(t)
                when {
                    breaks -> out.append('\n')
                    // Una parola spezzata a fine riga.
                    previous.endsWith('-') && t[0].isLowerCase() && out.endsWith("-") -> out.setLength(out.length - 1)
                    else -> out.append(' ')
                }
            }
            out.append(t)
            before = l
        }
        return out.toString()
    }

    private fun read(): String {
        load()
        if (isEncrypted) return ""
        val out = StringBuilder()
        for ((page, resources) in pages()) {
            val contents = resolve(page["Contents"]).let { if (it is List<*>) it.map(::resolve) else listOf(it) }.filterIsInstance<Stream>()
            val bytes = ByteArrayOutputStream()
            for (s in contents) decode(s)?.let { bytes.write(it); bytes.write(10) }
            val lines = ArrayList<Line>()
            run(bytes.toByteArray(), resources, Matrix(1.0, 0.0, 0.0, 1.0, 0.0, 0.0), lines, 0)
            // Chi scrive le righe fuori ordine (tabelle, intestazioni) le ritrova dall'alto in basso.
            val sorted = if (lines.zipWithNext().count { (a, b) -> b.y > a.y + 1 } > lines.size / 5) lines.sortedByDescending { it.y } else lines
            paragraphs(sorted).takeIf { it.isNotBlank() }?.let { out.append(it).append('\n') }
            if (out.length > MAX_TEXT) break
        }
        return out.toString().trim()
    }

    companion object {
        private const val MAX_PAGES = 15
        private const val MAX_TEXT = 60_000
        private const val MAX_STREAM = 20_000_000
        private val OBJ = "obj".toByteArray()
        private val STREAM = "stream".toByteArray()
        private val END_STREAM = "endstream".toByteArray()
        private val TRAILER = "trailer".toByteArray()
        private val HEX_NAME = Regex("#([0-9A-Fa-f]{2})")
        /** I segni degli elenchi di Word e LibreOffice (caratteri Symbol e Wingdings). */
        private val PRIVATE = Regex("[\\ue000-\\uf8ff]")
        private val BULLET = Regex("^(?:[•●▪◦·–-]|\\d{1,2}[.)]|[a-z]\\)) ")
        private val WINDOWS = java.nio.charset.Charset.forName("windows-1252")
        private val ACCENTS = listOf("grave" to '\u0300', "acute" to '\u0301', "circumflex" to '\u0302', "tilde" to '\u0303', "dieresis" to '\u0308')
        private val GLYPHS = mapOf(
            "space" to " ", "nbspace" to " ", "period" to ".", "comma" to ",", "colon" to ":", "semicolon" to ";", "hyphen" to "-", "endash" to "–", "emdash" to "—", "slash" to "/",
            "parenleft" to "(", "parenright" to ")", "quoteright" to "’", "quoteleft" to "‘", "quotesingle" to "'", "quotedblleft" to "“", "quotedblright" to "”", "quotedbl" to "\"",
            "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
            "Euro" to "€", "euro" to "€", "degree" to "°", "ordmasculine" to "º", "ordfeminine" to "ª", "at" to "@", "percent" to "%", "bullet" to "•", "ellipsis" to "…", "underscore" to "_",
            "fi" to "fi", "fl" to "fl", "ff" to "ff", "exclam" to "!", "question" to "?", "plus" to "+", "equal" to "=", "ampersand" to "&", "guillemotleft" to "«", "guillemotright" to "»",
        )

        /** Il testo, o vuoto se il file non è un PDF, è protetto, è fatto di sole immagini o è rovinato. */
        fun read(data: ByteArray): String = try { PdfText(data).read() } catch (_: RuntimeException) { "" } catch (_: StackOverflowError) { "" }
    }
}
