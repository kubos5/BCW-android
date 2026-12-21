package com.bcw.classeviva.wear.data

import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.timetable.LiveLesson
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.time.LocalDate

/**
 * Com'è l'orario in un certo istante, per il riquadro e la complicazione: il sistema li ridisegna da solo a ogni
 * passaggio (`changes`), senza svegliare l'app.
 */
sealed interface TimetableMoment {
    /** Oggi ci sono ancora lezioni: attesa, lezione in corso o pausa. */
    data class Today(val phase: LivePhase, val lessons: Int) : TimetableMoment

    /** Lezioni finite, o nessuna oggi: la prossima giornata. */
    data class Later(val day: LocalDate, val lessons: List<LiveLesson>) : TimetableMoment

    /** Niente nei prossimi giorni. */
    data object Over : TimetableMoment

    /** L'orario non c'è. */
    data object Missing : TimetableMoment

    companion object {
        /** Quanto è già passato della prima lezione con "Lezione in corso" nel menu di debug. */
        private const val TEST_ELAPSED = 20 * 60_000L

        /** Le lezioni di una giornata; con la prova del menu di debug, quelle di oggi cominciate da poco. */
        private fun plan(day: LocalDate, model: AppModel, now: Long): LivePlan? {
            if (!DebugOverrides.widgetNowLesson || day != Dates.fromEpochMillis(now).toLocalDate()) return WatchTimetable.plan(day, model)
            val source = WatchTimetable.plan(day, model) ?: WatchTimetable.plan(WatchTimetable.defaultDay(model, Dates.fromEpochMillis(now)), model) ?: return null
            return WatchTimetable.plan(Dates.fromEpochMillis(source.firstStart).toLocalDate(), model, shift = now - TEST_ELAPSED - source.firstStart)
        }

        /** `now`: l'ora in cui si costruisce la linea temporale, `time` l'istante da mostrare. */
        fun at(time: Long, model: AppModel, now: Long = time): TimetableMoment {
            if (model.timetable.isEmpty) return Missing
            val today = Dates.fromEpochMillis(time).toLocalDate()
            plan(today, model, now)?.takeIf { time < it.end }?.let { return Today(it.phase(time), it.lessons.size) }
            val day = WatchTimetable.defaultDay(model, Dates.fromEpochMillis(time))
            val next = day.takeIf { it > today }?.let { WatchTimetable.plan(it, model) } ?: return Over
            return Later(day, next.lessons)
        }

        /**
         * I momenti in cui cambia ciò che si vede, da `now` a dopodomani: ogni inizio di fase, la mezz'ora prima
         * della prima lezione e le mezzanotti. `step`: anche a intervalli regolari durante una fase (gli anelli).
         */
        fun changes(now: Long, model: AppModel, step: Long? = null): List<Long> {
            val today = Dates.fromEpochMillis(now).toLocalDate()
            val times = sortedSetOf(now)
            for (offset in 0L..1L) {
                val day = today.plusDays(offset)
                times += LivePlan.dayStart(day.plusDays(1))
                val plan = plan(day, model, now) ?: continue
                for (phase in plan.phases) {
                    times += phase.start
                    if (step != null && offset == 0L && phase.kind == LivePhase.Kind.lesson) {
                        var time = phase.start + step
                        while (time < phase.end) { times += time; time += step }
                    }
                }
            }
            return times.filter { it >= now }
        }
    }
}

/** Il giorno visto da un certo istante: "Oggi", "Domani", "Lunedì" o, oltre la settimana, "Lun 11 gen". */
fun dayName(day: LocalDate, time: Long): String {
    val today = Dates.fromEpochMillis(time).toLocalDate()
    return when {
        day == today -> "Oggi"
        day == today.plusDays(1) -> "Domani"
        day < today.plusDays(7) -> Fmt.weekdayLong(day)
        else -> "${Fmt.weekdayShort(day)} ${Fmt.shortDay(day)}"
    }
}
