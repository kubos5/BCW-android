package com.bcw.classeviva.data.timetable

import java.time.LocalDate
import java.time.ZoneId

/**
 * Un evento della giornata con le sue date (millisecondi dall'epoca), per il piano della lezione in
 * corso (`TimetableActivityPlan.Item` di iOS).
 */
data class LiveItem(
    val id: String?,
    val title: String,
    val room: String = "",
    val teacher: String = "",
    val start: Long,
    val end: Long,
    val tint: EntryTint,
    val isTest: Boolean = false,
    val isBreak: Boolean = false,
)

/** Una lezione (ore uguali di seguito unite). */
data class LiveLesson(
    val title: String,
    val room: String,
    val teacher: String,
    val start: Long,
    val end: Long,
    val tint: EntryTint,
    /** C'è una verifica (segnata a mano o di Classeviva, non nascosta). */
    val isTest: Boolean,
    /** Evento dell'orario della prima ora (`null` nella prova). */
    val eventID: String?,
)

/**
 * Un tratto della giornata con lo stesso contenuto (`TimetableActivityPhase` di iOS): prima dell'inizio,
 * una lezione, un intervallo o un'ora libera, lezioni finite.
 */
data class LivePhase(
    val kind: Kind,
    val start: Long,
    val end: Long,
    /** La lezione in evidenza: quella in corso, o la prossima (prima dell'inizio e nelle pause). */
    val lesson: LiveLesson?,
    /** La lezione dopo quella in evidenza (`null`: è l'ultima). */
    val next: LiveLesson?,
    /** Nome della pausa preso dall'orario ("Intervallo"); `null` in un'ora libera. */
    val title: String?,
    /** Posizione della lezione in evidenza (1 = la prima del giorno). */
    val position: Int,
    /** Evento dell'orario dell'intervallo. */
    val breakID: String? = null,
) {
    enum class Kind {
        /** Prima della prima lezione: conto alla rovescia all'inizio. */
        before,
        /** Lezione in corso. */
        lesson,
        /** Un intervallo dell'orario o un'ora libera tra due lezioni: conto alla rovescia alla fine. */
        pause,
        /** Dopo l'ultima lezione. */
        finished,
    }

    /** Dove arriva il conto alla rovescia: la fine della fase; prima dell'inizio la prima lezione. */
    val countdownEnd: Long get() = if (kind == Kind.before) lesson?.start ?: end else end

    /**
     * L'evento che apre un tocco con "Mostra l'evento": la lezione in corso o la prossima, l'intervallo
     * (o la lezione dopo un'ora libera); a lezioni finite nessuno (si apre il giorno).
     */
    val eventID: String?
        get() = when (kind) {
            Kind.before, Kind.lesson -> lesson?.eventID
            Kind.pause -> breakID ?: lesson?.eventID
            Kind.finished -> null
        }
}

/**
 * Le fasi di una giornata di lezioni, come `TimetableActivityPlan` di iOS: lezioni con le ore uguali di
 * seguito unite (non sul passaggio di un intervallo), intervalli che interrompono le lezioni, ore libere
 * tra una lezione e l'altra, mezz'ora d'attesa prima della prima lezione e "Lezioni finite" alla fine.
 * Lo usano la notifica "Lezione in corso" e il widget omonimo.
 */
class LivePlan private constructor(val lessons: List<LiveLesson>, val phases: List<LivePhase>) {
    companion object {
        /** Anticipo dell'avvio automatico sulla prima lezione (fase "prima dell'inizio"). */
        const val LEAD = 30 * 60_000L

        /** Quanto resta "Lezioni finite" dopo l'ultima lezione. */
        const val FINISHED = 10 * 60_000L

        /** Il piano, o `null` senza lezioni. */
        fun of(items: List<LiveItem>): LivePlan? {
            // Intervalli in ordine e senza sovrapposizioni.
            val breaks = mutableListOf<LiveItem>()
            for (item in items.filter { it.isBreak && it.end > it.start }.sortedWith(compareBy({ it.start }, { it.end }))) {
                val last = breaks.lastOrNull()
                if (last != null) {
                    if (item.end <= last.end) continue
                    breaks += item.copy(start = maxOf(item.start, last.end))
                } else breaks += item
            }
            // Lezioni in ordine e senza sovrapposizioni; ore uguali di seguito unite, ma non sul passaggio di un intervallo.
            val merged = mutableListOf<LiveLesson>()
            for (item in items.filter { !it.isBreak && it.end > it.start }.sortedWith(compareBy({ it.start }, { it.end }))) {
                var start = item.start
                val last = merged.lastOrNull()
                if (last != null) {
                    if (item.end <= last.end) continue
                    start = maxOf(start, last.end)
                    if (start == last.end && item.title == last.title && item.tint == last.tint && item.room == last.room &&
                        breaks.none { it.start <= start && start <= it.end }
                    ) {
                        merged[merged.size - 1] = last.copy(end = item.end, isTest = last.isTest || item.isTest, teacher = last.teacher.ifEmpty { item.teacher })
                        continue
                    }
                }
                merged += LiveLesson(item.title, item.room, item.teacher, start, item.end, item.tint, item.isTest, item.id)
            }
            // Mentre è in corso un intervallo si vede l'intervallo: le lezioni perdono i tratti coperti.
            val lessons = mutableListOf<LiveLesson>()
            for (lesson in merged) {
                var part = lesson
                for (pause in breaks) {
                    if (pause.end <= part.start || pause.start >= lesson.end) continue
                    if (pause.start > part.start) lessons += part.copy(end = pause.start)
                    part = part.copy(start = pause.end, end = lesson.end)
                }
                if (part.start < part.end) lessons += part
            }
            val first = lessons.firstOrNull() ?: return null
            val schoolEnd = merged.last().end
            // Gli intervalli che contano: da mezz'ora prima della prima lezione alla fine dell'ultima.
            val autoStart = first.start - LEAD
            val pending = ArrayDeque(breaks.filter { it.end > autoStart && it.start < schoolEnd })

            fun lesson(index: Int) = lessons.getOrNull(index)
            val phases = mutableListOf<LivePhase>()
            var cursor = autoStart
            var upcoming = 0
            fun addWait(until: Long) {
                if (until <= cursor) return
                val kind = if (upcoming == 0) LivePhase.Kind.before else LivePhase.Kind.pause
                phases += LivePhase(kind, cursor, until, lesson(upcoming), lesson(upcoming + 1), null, upcoming + 1)
            }
            while (upcoming < lessons.size || pending.isNotEmpty()) {
                val pause = pending.firstOrNull()
                if (pause != null && (upcoming == lessons.size || pause.start <= lessons[upcoming].start)) {
                    val start = maxOf(pause.start, cursor)
                    addWait(start)
                    phases += LivePhase(
                        LivePhase.Kind.pause, start, pause.end, lesson(upcoming), lesson(upcoming + 1), pause.title,
                        minOf(upcoming + 1, lessons.size), pause.id,
                    )
                    cursor = maxOf(cursor, pause.end)
                    pending.removeFirst()
                } else {
                    val current = lessons[upcoming]
                    addWait(current.start)
                    phases += LivePhase(LivePhase.Kind.lesson, current.start, current.end, current, lesson(upcoming + 1), null, upcoming + 1)
                    cursor = current.end
                    upcoming += 1
                }
            }
            phases += LivePhase(LivePhase.Kind.finished, cursor, cursor + FINISHED, null, null, null, lessons.size)
            return LivePlan(lessons, phases)
        }

        /** La mezzanotte di un giorno, in millisecondi (gli eventi dell'orario sono in minuti da lì). */
        fun dayStart(day: LocalDate): Long = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /**
         * Orario finto per la prova del menu di debug (`sampleItems` di iOS): prima lezione a `start`,
         * lezioni da 2 `unit`, un intervallo da `unit`, la seconda lezione con una verifica e un
         * intervallo sovrapposto da mezza `unit`.
         */
        fun sampleItems(start: Long, unit: Long): List<LiveItem> {
            fun at(units: Double) = start + (units * unit).toLong()
            return listOf(
                LiveItem(null, "Matematica", "2B", "Rossi Giorgio", at(0.0), at(2.0), EntryTint.Subject(2)),
                LiveItem(null, "Intervallo", start = at(2.0), end = at(3.0), tint = EntryTint.Break, isBreak = true),
                LiveItem(null, "Storia", "Lab 2", "Verdi Andrea", at(3.0), at(5.0), EntryTint.Subject(3), isTest = true),
                LiveItem(null, "Ricreazione", start = at(3.5), end = at(4.0), tint = EntryTint.Break, isBreak = true),
                LiveItem(null, "Inglese", "Lab 1", "Smith Anna", at(5.0), at(7.0), EntryTint.Subject(1)),
            )
        }
    }

    /** Inizio della prima lezione. */
    val firstStart: Long get() = lessons[0].start

    /** Fine delle lezioni (inizio di "Lezioni finite"). */
    val end: Long get() = phases.last().start

    /** Inizio dell'avvio automatico. */
    val autoStart: Long get() = firstStart - LEAD

    /** Fine di "Lezioni finite": lì la notifica sparisce. */
    val dismissAt: Long get() = phases.last().end

    /** Indice della fase in corso a un certo istante (prima dell'avvio automatico, la prima). */
    fun phaseIndex(at: Long): Int = phases.indexOfLast { it.start <= at }.coerceAtLeast(0)

    fun phase(at: Long): LivePhase = phases[phaseIndex(at)]

    /** Il prossimo inizio di una fase dopo `after` (o la fine di "Lezioni finite"). */
    fun nextPhaseStart(after: Long): Long? = (phases.map { it.start } + dismissAt).filter { it > after }.minOrNull()
}
