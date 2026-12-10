package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.normalized
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Base64
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/**
 * Orario esportato da Class Timetable (https://apps.apple.com/app/id425121147), un'altra app per l'orario
 * (come `ClassTimetableFile` di iOS 4.1, richiesta dell'utente). Il file `.timetable` è uno ZIP con dentro
 * `Events.xml`, una property list; le versioni più vecchie (e altri programmi che li scrivono, come
 * classcharts-to-classtimetable) salvano direttamente la property list, senza ZIP. Dentro:
 * - `WeekEvents`: le lezioni, con `dayNum` (0 = lunedì), `weekNum` (settimana della rotazione, da 0),
 *   `time` ed `endTime` (secondi dalla mezzanotte), `title` e, facoltativo, `info` (testo libero, di
 *   solito aula o docente: in BCW diventa la nota che vale ogni settimana);
 * - `Settings`: `NumberOfWeeks` (settimane della rotazione), `ColorSettings` (per ogni titolo il colore
 *   come `[rosso, verde, blu]` da 0 a 1), `SelectedWeek` e `SelectedWeekUpdateDate` (la settimana in
 *   corso e da quando);
 * - `TaskEvents`, `TaskCategories` e `Attachments` (compiti e allegati): non servono, i compiti arrivano
 *   da Classeviva.
 */
data class ClassTimetableFile(
    val events: List<Event>,
    /** Settimane della rotazione (1 = ogni settimana uguale). */
    val weeks: Int,
    /** Colore di ogni titolo (RGB). */
    val colors: Map<String, Int>,
    /** Settimana della rotazione in corso, se il file lo dice. */
    val currentWeek: Int,
) {
    data class Event(
        /** Settimana della rotazione (0 = la prima). */
        val week: Int,
        /** 1 = lunedì … 7 = domenica. */
        val weekday: Int,
        /** Minuti dalla mezzanotte. */
        val start: Int,
        val end: Int,
        val title: String,
        val info: String,
    )

    class ReadError(message: String) : Exception(message)

    val hasColors: Boolean get() = colors.isNotEmpty()

    /**
     * Le lezioni di una settimana della rotazione come eventi di BCW, con o senza i colori di Class
     * Timetable. L'informazione aggiuntiva diventa la nota che vale ogni settimana.
     */
    fun entries(week: Int, includingColors: Boolean): List<TimetableEntry> =
        events.filter { it.week == week }
            .sortedWith(compareBy({ it.weekday }, { it.start }))
            .map { e ->
                TimetableEntry(
                    weekday = e.weekday, start = e.start, end = e.end, title = e.title, note = e.info,
                    color = if (includingColors) color(e.title)?.let { EntryColor.Custom(it) } else null,
                )
            }

    /** Colore di un titolo: quello esatto, altrimenti uno con lo stesso nome a meno di maiuscole e accenti. */
    fun color(title: String): Int? {
        colors[title]?.let { return it }
        val key = normalized(title)
        return colors.entries.firstOrNull { normalized(it.key) == key }?.value
    }

    companion object {
        const val NOT_A_TIMETABLE = "Il file scelto non è un orario di Class Timetable."
        const val EMPTY = "L'orario di Class Timetable è vuoto."

        /** Legge un file `.timetable` (ZIP con `Events.xml`, oppure la property list da sola). */
        fun read(data: ByteArray): ClassTimetableFile {
            var plist = data
            if (data.size >= 4 && data[0] == 0x50.toByte() && data[1] == 0x4B.toByte() && data[2] == 0x03.toByte() && data[3] == 0x04.toByte()) {
                plist = zipEntry(data) ?: throw ReadError(NOT_A_TIMETABLE)
            }
            val root = PropertyList.parse(plist) as? Map<*, *> ?: throw ReadError(NOT_A_TIMETABLE)
            val list = root["WeekEvents"] as? List<*> ?: throw ReadError(NOT_A_TIMETABLE)
            val settings = root["Settings"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val events = list.mapNotNull { raw ->
                val item = raw as? Map<*, *> ?: return@mapNotNull null
                val day = number(item["dayNum"]) ?: return@mapNotNull null
                val start = number(item["time"]) ?: return@mapNotNull null
                val weekday = day.toInt() + 1
                val startMinute = (start / 60).roundToInt()
                // Senza fine: un'ora, come in Class Timetable.
                val endMinute = number(item["endTime"])?.let { (it / 60).roundToInt() } ?: (startMinute + 60)
                if (weekday !in 1..7 || startMinute !in 0 until 24 * 60) return@mapNotNull null
                Event(
                    week = maxOf(0, number(item["weekNum"])?.toInt() ?: 0), weekday = weekday, start = startMinute,
                    end = minOf(24 * 60, maxOf(startMinute + 5, endMinute)),
                    title = (item["title"] as? String ?: "").trim(), info = (item["info"] as? String ?: "").trim(),
                )
            }
            if (events.isEmpty()) throw ReadError(EMPTY)

            val colors = LinkedHashMap<String, Int>()
            for ((title, value) in (settings["ColorSettings"] as? Map<*, *>) ?: emptyMap<Any, Any>()) {
                val channels = value as? List<*> ?: continue
                if (title !is String || channels.size < 3) continue
                val rgb = channels.take(3).mapNotNull(::number).map { (it.coerceIn(0.0, 1.0) * 255).roundToInt() }
                if (rgb.size != 3) continue
                colors[title] = (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
            }

            val weeks = maxOf(1, number(settings["NumberOfWeeks"])?.toInt() ?: 1, (events.maxOfOrNull { it.week } ?: 0) + 1)
            // La settimana in corso: quella scelta in Class Timetable, più le settimane passate da allora.
            var current = number(settings["SelectedWeek"])?.toInt() ?: 0
            val since = date(settings["SelectedWeekUpdateDate"])
            if (weeks > 1 && since != null) {
                val weekStart = since.atZone(ZoneId.systemDefault()).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val elapsed = ChronoUnit.WEEKS.between(weekStart.atStartOfDay(), Dates.now())
                current += maxOf(0L, elapsed).toInt()
            }
            return ClassTimetableFile(events, weeks, colors, ((current % weeks) + weeks) % weeks)
        }

        /** `Events.xml` (o un'altra property list) dentro lo ZIP, fuori dalle cartelle `__MACOSX`. */
        private fun zipEntry(data: ByteArray): ByteArray? = runCatching {
            ZipInputStream(ByteArrayInputStream(data)).use { zip ->
                var found: ByteArray? = null
                var entry = zip.nextEntry
                while (entry != null && found == null) {
                    val name = entry.name
                    val file = name.substringAfterLast('/').lowercase()
                    if (!entry.isDirectory && !name.startsWith("__MACOSX") && (file == "events.xml" || file.endsWith(".plist"))) {
                        found = zip.readBytes()
                    } else entry = zip.nextEntry
                }
                found
            }
        }.getOrNull()

        private fun number(value: Any?): Double? = when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            is Boolean -> if (value) 1.0 else 0.0
            else -> null
        }

        private fun date(value: Any?): Instant? = when (value) {
            is Instant -> value
            is String -> runCatching { Instant.parse(value.trim()) }.getOrNull()
            else -> null
        }
    }
}

/**
 * Lettore minimo di property list di Apple: XML (`<plist>`) e binarie (`bplist00`). Restituisce mappe,
 * liste, stringhe, numeri (`Long` o `Double`), booleani, date (`Instant`) e dati (`ByteArray`).
 */
object PropertyList {
    fun parse(data: ByteArray): Any? = runCatching {
        if (data.size >= 8 && String(data, 0, 8, Charsets.US_ASCII) == "bplist00") Binary(data).root() else xml(data)
    }.getOrNull()

    // MARK: XML

    private fun xml(data: ByteArray): Any? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            // Niente DTD esterni (l'intestazione di Apple ne cita uno): il file resta sul telefono.
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { isExpandEntityReferences = false }
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        val document = builder.parse(ByteArrayInputStream(data))
        val plist = document.documentElement ?: return null
        val first = if (plist.tagName == "plist") children(plist).firstOrNull() else plist
        return first?.let(::value)
    }

    private fun children(element: Element): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = element.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) result += node as Element
        }
        return result
    }

    private fun value(element: Element): Any? = when (element.tagName) {
        "dict" -> {
            val map = LinkedHashMap<String, Any?>()
            val items = children(element)
            var i = 0
            while (i < items.size) {
                val key = items[i]
                if (key.tagName == "key" && i + 1 < items.size) {
                    map[key.textContent] = value(items[i + 1])
                    i += 2
                } else i += 1
            }
            map
        }
        "array" -> children(element).map(::value)
        "string" -> element.textContent
        "integer" -> element.textContent.trim().toLongOrNull()
        "real" -> element.textContent.trim().toDoubleOrNull()
        "true" -> true
        "false" -> false
        "date" -> runCatching { Instant.parse(element.textContent.trim()) }.getOrNull()
        "data" -> runCatching { Base64.getMimeDecoder().decode(element.textContent.trim()) }.getOrNull()
        else -> null
    }

    // MARK: Binarie

    /** Property list binaria: intestazione `bplist00`, oggetti, tabella degli scostamenti e coda di 32 byte. */
    private class Binary(private val data: ByteArray) {
        private val buffer = ByteBuffer.wrap(data)
        private val offsetSize: Int
        private val refSize: Int
        private val count: Int
        private val top: Int
        private val tableOffset: Int

        init {
            require(data.size >= 40)
            val trailer = data.size - 32
            offsetSize = data[trailer + 6].toInt() and 0xFF
            refSize = data[trailer + 7].toInt() and 0xFF
            count = uint(trailer + 8, 8).toInt()
            top = uint(trailer + 16, 8).toInt()
            tableOffset = uint(trailer + 24, 8).toInt()
            require(offsetSize in 1..8 && refSize in 1..8 && count in 1..1_000_000 && top in 0 until count)
        }

        private fun uint(at: Int, size: Int): Long {
            var v = 0L
            for (i in 0 until size) v = (v shl 8) or (data[at + i].toLong() and 0xFF)
            return v
        }

        private fun offset(ref: Int): Int = uint(tableOffset + ref * offsetSize, offsetSize).toInt()

        fun root(): Any? = obj(top, 0)

        /** Lunghezza dopo l'indicatore: nei 4 bit bassi, o in un intero che segue se valgono 0xF. */
        private fun length(at: Int): Pair<Int, Int> {
            val low = data[at].toInt() and 0x0F
            if (low != 0x0F) return low to at + 1
            val marker = data[at + 1].toInt() and 0xFF
            val size = 1 shl (marker and 0x0F)
            return uint(at + 2, size).toInt() to at + 2 + size
        }

        private fun obj(ref: Int, depth: Int): Any? {
            require(depth < 64 && ref in 0 until count)
            val at = offset(ref)
            val marker = data[at].toInt() and 0xFF
            return when (marker shr 4) {
                0x0 -> when (marker) { 0x08 -> false; 0x09 -> true; else -> null }
                0x1 -> uint(at + 1, minOf(8, 1 shl (marker and 0x0F)))
                0x2 -> {
                    val size = 1 shl (marker and 0x0F)
                    if (size == 4) buffer.getFloat(at + 1).toDouble() else buffer.getDouble(at + 1)
                }
                // Secondi dal 1° gennaio 2001.
                0x3 -> Instant.ofEpochMilli(978_307_200_000L + (buffer.getDouble(at + 1) * 1000).toLong())
                0x4 -> { val (n, start) = length(at); data.copyOfRange(start, start + n) }
                0x5 -> { val (n, start) = length(at); String(data, start, n, Charsets.US_ASCII) }
                0x6 -> { val (n, start) = length(at); String(data, start, n * 2, Charsets.UTF_16BE) }
                0x8 -> uint(at + 1, (marker and 0x0F) + 1)
                0xA -> {
                    val (n, start) = length(at)
                    (0 until n).map { obj(uint(start + it * refSize, refSize).toInt(), depth + 1) }
                }
                0xD -> {
                    val (n, start) = length(at)
                    val map = LinkedHashMap<String, Any?>()
                    for (i in 0 until n) {
                        val key = obj(uint(start + i * refSize, refSize).toInt(), depth + 1) as? String ?: continue
                        map[key] = obj(uint(start + (n + i) * refSize, refSize).toInt(), depth + 1)
                    }
                    map
                }
                else -> null
            }
        }
    }
}
