package com.bcw.classeviva.data.smart

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DownloadedFile
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.NoticeAttachment
import com.bcw.classeviva.data.NoticeDetail
import com.bcw.classeviva.data.obj
import com.bcw.classeviva.ui.viewer.OfficeBlock
import com.bcw.classeviva.ui.viewer.OfficeDocument
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.StableID
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Una data di una circolare che l'utente vuole ricordare: sta nell'agenda e nel promemoria della sera prima. */
data class NoticeReminder(val noticeId: Long, val noticeTitle: String, val date: NoticeDate) {
    val id: Long get() = StableID.make("notice", noticeId.toString(), Dates.dayKey(date.day), date.action.name)

    fun event(): AgendaEvent {
        val begin = date.day.atTime(date.time ?: LocalTime.MIN)
        return AgendaEvent(
            id = id, code = CODE, begin = begin, end = begin, isFullDay = date.time == null, notes = date.quote, authorName = date.fullTitle,
            classDescription = null, subjectId = null, subjectName = null, homeworkId = null, kind = AgendaKind.event, notice = this,
        )
    }

    private companion object { const val CODE = "BCWNT" }
}

/**
 * Le date trovate nelle circolari (`NoticeReader`) e i promemoria scelti dall'utente. BCW legge una circolare solo
 * quando l'utente la apre, perché aprirla la segna come letta. Ciò che ha trovato resta nella cache dell'account; i
 * promemoria stanno sul telefono, fuori dalla sincronizzazione, e se ne vanno con l'account.
 */
class NoticeDates(context: Context, private val model: AppModel, private val defaults: SharedPreferences) {
    private val context = context.applicationContext

    /** Ciò che si sa di una circolare. `attachments`: letti anche gli allegati. */
    data class Reading(val dates: List<NoticeDate>, val attachments: Boolean)

    private var readings by mutableStateOf<Map<Long, Reading>>(emptyMap())
    /** Le date che si capiscono già dal titolo ("Sciopero del 22 gennaio"), senza aprire la circolare. */
    private var fromTitles by mutableStateOf<Map<Long, List<NoticeDate>>>(emptyMap())
    var reminders by mutableStateOf<List<NoticeReminder>>(emptyList())
        private set
    private var owner: String? = null

    /** Le date ancora da venire, dalla circolare aperta o almeno dal titolo. */
    fun upcoming(notice: Notice): List<NoticeDate> {
        if (!model.preferences.smartNotices) return emptyList()
        val today = Dates.today()
        return (readings[notice.id]?.dates ?: fromTitles[notice.id]).orEmpty().filter { !(it.to ?: it.day).isBefore(today) }
    }

    fun hasReadAttachments(notice: Notice): Boolean = readings[notice.id]?.attachments == true

    // MARK: Lettura

    private fun published(notice: Notice): LocalDate = notice.publishedAt?.toLocalDate() ?: notice.validFrom ?: Dates.today()

    suspend fun readTitles() {
        val session = model.client ?: return
        val notices = model.notices
        val recent = Dates.today().minusDays(120)
        val found = withContext(Dispatchers.Default) {
            notices.filter { !published(it).isBefore(recent) }.associate { it.id to NoticeReader.read(it.title, emptyList(), published(it)).dates }.filterValues { it.isNotEmpty() }
        }
        val saved = if (loaded === session.cache) null else session.cache.load(PATH)?.let(::decode).orEmpty()
        if (model.client !== session) return
        fromTitles = found
        if (saved != null) { readings = saved + readings; loaded = session.cache }
    }
    private var loaded: Any? = null

    /** Legge la circolare aperta e, se `attachments`, anche i suoi allegati. Restituisce se c'era del testo da leggere. */
    suspend fun read(notice: Notice, detail: NoticeDetail, attachments: Boolean): Boolean {
        val session = model.client ?: return false
        var complete = attachments
        val files = if (!attachments) emptyList() else readable(notice).mapNotNull { a ->
            try { text(model.downloadAttachment(a, notice)) } catch (e: CancellationException) { throw e } catch (_: Exception) { complete = false; null }
        }
        val title = detail.title?.trim()?.ifEmpty { null } ?: notice.title
        val texts = listOfNotNull(detail.text) + files
        val reading = withContext(Dispatchers.Default) { NoticeReader.read(title, texts, published(notice)) }
        suspend fun keep(dates: List<NoticeDate>) {
            if (model.client !== session) return
            // Senza rete gli allegati già letti contano ancora.
            if (!complete && readings[notice.id]?.attachments == true) return
            readings = readings + (notice.id to Reading(dates, complete))
            session.cache.store(encode(readings, model.notices.map { it.id }.toSet() + notice.id), PATH)
        }
        keep(reading.dates)
        if (reading.doubts.isNotEmpty()) {
            val answers = model.smart.readNoticeDates(notice, reading.doubts)
            if (answers.isNotEmpty()) keep((reading.dates + reading.doubts.mapIndexedNotNull { i, d ->
                val action = answers[i] ?: return@mapIndexedNotNull null
                d.copy(action = action, title = if (action.isDeadline) action.title else d.title)
            }).sortedBy { it.day })
        }
        return files.any { it.isNotBlank() }
    }

    /** Gli allegati di cui BCW sa leggere il testo. */
    fun readable(notice: Notice): List<NoticeAttachment> = notice.attachments.filter { a ->
        val name = a.fileName.lowercase().removeSuffix(".p7m")
        name.endsWith(".pdf") || TEXT_FILES.any { name.endsWith(it) }
    }.take(MAX_FILES)

    private suspend fun text(file: DownloadedFile): String = withContext(Dispatchers.IO) {
        if (file.data.size > MAX_SIZE) return@withContext ""
        if (TEXT_FILES.none { file.name.lowercase().endsWith(it) }) return@withContext PdfText.read(file.data)
        val copy = File.createTempFile("circolare", null, context.cacheDir)
        try {
            copy.writeBytes(file.data)
            (OfficeDocument.read(copy, file.name, file.type) as? OfficeDocument.Text)?.blocks.orEmpty().joinToString("\n") { block ->
                when (block) {
                    is OfficeBlock.Paragraph -> block.text
                    is OfficeBlock.Table -> block.rows.joinToString("\n") { row -> row.joinToString(" ") { cell -> cell.joinToString(" ") { it.text } } }
                    is OfficeBlock.Image -> ""
                }
            }
        } finally {
            copy.delete()
        }
    }

    // MARK: Promemoria

    private fun key(owner: String) = "noticeReminders.$owner"

    fun load(owner: String?) {
        this.owner = owner
        val limit = Dates.today().minusDays(60)
        reminders = owner?.let { defaults.getString(key(it), null) }?.let { runCatching { parseJson(it) as? JsonArray }.getOrNull() }.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            NoticeReminder(o.int("notice") ?: return@mapNotNull null, o.str("noticeTitle").orEmpty(), decodeDate(o) ?: return@mapNotNull null)
        }.filter { !it.date.day.isBefore(limit) }
    }

    fun reset() {
        readings = emptyMap()
        fromTitles = emptyMap()
        loaded = null
    }

    fun removeData(owner: String) {
        defaults.edit().remove(key(owner)).apply()
        if (owner == this.owner) reminders = emptyList()
    }

    fun isReminded(notice: Notice, date: NoticeDate): Boolean = NoticeReminder(notice.id, "", date).id.let { id -> reminders.any { it.id == id } }

    fun remind(notice: Notice, date: NoticeDate) = save(reminders.filter { it.id != NoticeReminder(notice.id, "", date).id } + NoticeReminder(notice.id, notice.title, date))

    fun forget(id: Long) = save(reminders.filter { it.id != id })

    fun forget(notice: Notice, date: NoticeDate) = forget(NoticeReminder(notice.id, "", date).id)

    private fun save(list: List<NoticeReminder>) {
        val owner = owner ?: return
        reminders = list
        defaults.edit().putString(key(owner), JsonArray(list.map { r -> JsonObject(obj("notice" to r.noticeId, "noticeTitle" to r.noticeTitle) + encodeDate(r.date)) }).toString()).apply()
        model.remindersChanged()
    }

    // MARK: JSON

    private fun encodeDate(d: NoticeDate) = obj(
        "day" to Dates.dayKey(d.day), "to" to d.to?.let(Dates::dayKey), "time" to d.time?.toString(), "action" to d.action.name,
        "title" to d.title, "amount" to d.amount, "quote" to d.quote,
    )

    private fun decodeDate(o: JsonObject): NoticeDate? = runCatching {
        NoticeDate(
            Dates.parseDate(o.str("day"))!!, Dates.parseDate(o.str("to")), o.str("time")?.let(LocalTime::parse),
            NoticeAction.valueOf(o.str("action")!!), o.str("title")!!, o.str("amount"), o.str("quote").orEmpty(),
        )
    }.getOrNull()

    private fun encode(readings: Map<Long, Reading>, known: Set<Long>): String =
        JsonObject(readings.filterKeys { it in known }.entries.associate { (id, r) -> id.toString() to obj("attachments" to r.attachments, "dates" to JsonArray(r.dates.map(::encodeDate))) }).toString()

    private fun decode(text: String): Map<Long, Reading> = runCatching {
        (parseJson(text) as JsonObject).entries.mapNotNull { (id, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            id.toLong() to Reading((o["dates"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::decodeDate) }, o["attachments"].toString() == "true")
        }.toMap()
    }.getOrDefault(emptyMap())

    private companion object {
        const val PATH = "smart/notices"
        const val MAX_FILES = 3
        const val MAX_SIZE = 12_000_000
        val TEXT_FILES = listOf(".docx", ".doc", ".odt", ".rtf")
    }
}
