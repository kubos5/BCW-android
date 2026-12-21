package com.bcw.classeviva.wear.data

import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.companion.NowScene
import com.bcw.classeviva.data.timetable.EntryBlock
import com.bcw.classeviva.data.timetable.EntryTint
import com.bcw.classeviva.data.timetable.LiveItem
import com.bcw.classeviva.data.timetable.LiveLesson
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.data.timetable.TimetableLayout
import com.bcw.classeviva.data.timetable.defaultTimetableDay
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.time.LocalDate
import java.time.LocalDateTime

/** L'orario su BCW Companion: gli stessi dati del telefono (`TimetableStore`), in sola lettura tranne le verifiche. */
object WatchTimetable {
    /** Il giorno predefinito dell'orario, come sul telefono: oggi finché c'è un evento non finito. */
    fun defaultDay(model: AppModel, now: LocalDateTime = WatchClock.now()): LocalDate =
        defaultTimetableDay({ model.timetable.entries(it, includingDraft = false) }, now)

    /**
     * Le fasi di una giornata (ore uguali di seguito unite, intervalli, attese), o `null` senza lezioni. `shift`
     * sposta gli orari (la lezione in corso di prova del menu di debug).
     */
    fun plan(day: LocalDate, model: AppModel, shift: Long = 0): LivePlan? {
        val store = model.timetable
        val content = store.dayContent(day, model.events(day))
        val midnight = LivePlan.dayStart(day) + shift
        return LivePlan.of(content.entries.map {
            LiveItem(
                it.id, it.displayTitle, it.room, it.teacher, midnight + it.start * 60_000L, midnight + it.end * 60_000L,
                store.tint(it), isTest = content.badges[it.id]?.isTest == true, isBreak = it.isBreak,
            )
        })
    }

    /** L'evento in corso: una lezione o un intervallo dell'orario. `null` prima, dopo e nelle ore libere. */
    fun currentEvent(at: Long, model: AppModel): LivePhase? {
        if (DebugOverrides.scene != NowScene.automatic) return NowScenes.event(DebugOverrides.scene, at)
        return plan(Dates.fromEpochMillis(at).toLocalDate(), model)?.phases?.firstOrNull { isEvent(it) && it.start <= at && at < it.end }
    }

    private fun isEvent(phase: LivePhase) =
        phase.kind == LivePhase.Kind.lesson || (phase.kind == LivePhase.Kind.pause && phase.breakID != null)

    /** Nome, aula e docente dell'evento di una fase. */
    fun title(phase: LivePhase): String = if (phase.kind == LivePhase.Kind.pause) phase.title ?: "Pausa" else phase.lesson?.title ?: ""
    fun tint(phase: LivePhase): EntryTint = if (phase.kind == LivePhase.Kind.pause) EntryTint.Break else phase.lesson?.tint ?: EntryTint.Break
    fun time(millis: Long): String = Fmt.time(Dates.fromEpochMillis(millis))
    fun range(phase: LivePhase): String = "${time(phase.start)}–${time(phase.end)}"

    /** Riassunto per la Home: la lezione in corso o la prossima, oppure com'è il giorno predefinito. */
    fun summary(model: AppModel, now: LocalDateTime): String {
        val store = model.timetable
        if (store.isEmpty) return "Nessun orario"
        val day = defaultDay(model, now)
        val lessons = store.entriesOn(day, includingDraft = false).filter { !it.isBreak }
        if (lessons.isEmpty()) return "Nessuna lezione"
        val name = Fmt.relativeDayName(day)
        if (Dates.isToday(day)) {
            val minute = Dates.minuteOfDay(now)
            val next = lessons.filter { it.start > minute }.minByOrNull { it.start }
            if (next != null) return "Alle ${TimeOfDay.string(next.start)} ${next.displayTitle}"
            return "Fino alle ${TimeOfDay.string(lessons.maxOf { it.end })}"
        }
        val short = if (Dates.isTomorrow(day)) name else Fmt.weekdayLong(day)
        return "$short dalle ${TimeOfDay.string(lessons.minOf { it.start })}"
    }

    /**
     * Le lezioni di un giorno (ore uguali di seguito unite) divise in gruppi: un intervallo, o più di cinque
     * minuti liberi, chiude un gruppo e lascia uno stacco, come nel widget Orario. Gli intervalli non hanno una riga.
     */
    fun groups(layout: TimetableLayout): List<List<EntryBlock>> {
        val groups = mutableListOf<MutableList<EntryBlock>>()
        var end: Int? = null
        for (cluster in layout.clusters) {
            val last = end
            val separated = last == null || cluster.start > last + 5 || layout.breaks.any { it.start <= cluster.start && it.end >= last - 5 }
            if (separated) groups += mutableListOf<EntryBlock>()
            groups.last() += cluster.blocks.map { it.block }
            end = maxOf(last ?: cluster.end, cluster.end)
        }
        return groups
    }
}

/** Menu di debug: gli eventi finti della pagina Adesso, per provarla a qualsiasi ora. */
object NowScenes {
    private const val MINUTE = 60_000L
    private var startedFor: NowScene? = null
    private var startedAt = 0L

    fun event(scene: NowScene, now: Long): LivePhase? {
        // L'evento finto comincia quando si sceglie e poi va avanti; finito, ricomincia da capo.
        if (startedFor != scene) {
            startedFor = scene
            startedAt = now
        }
        val built = build(scene, startedAt) ?: return null
        if (now in built.start until built.end) return built
        startedAt = now
        return build(scene, now)
    }

    private fun build(scene: NowScene, at: Long): LivePhase? = when (scene) {
        NowScene.automatic, NowScene.empty -> null
        NowScene.lesson -> lesson("Matematica", "Aula 12", "Giulia Conti", 5, at, 22 * MINUTE, 38 * MINUTE)
        NowScene.longName -> lesson("Lingua e cultura straniera (inglese)", "Laboratorio 2", "Alessandra Bianchi Colombo", 3, at, 22 * MINUTE, 38 * MINUTE, test = true)
        NowScene.long -> lesson("Scienze motorie", "Palestra", "Marco Ferri", 8, at, 25 * MINUTE, 95 * MINUTE)
        NowScene.ending -> lesson("Matematica", "Aula 12", "Giulia Conti", 5, at, 59 * MINUTE, MINUTE)
        NowScene.pause -> LivePhase(LivePhase.Kind.pause, at - 4 * MINUTE, at + 6 * MINUTE, null, null, "Intervallo", 1, "debug")
    }

    private fun lesson(title: String, room: String, teacher: String, tint: Int, at: Long, elapsed: Long, left: Long, test: Boolean = false): LivePhase {
        val lesson = LiveLesson(title, room, teacher, at - elapsed, at + left, EntryTint.Subject(tint), test, null)
        return LivePhase(LivePhase.Kind.lesson, lesson.start, lesson.end, lesson, null, null, 1)
    }
}
