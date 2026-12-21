package com.bcw.classeviva.wear.data

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.CalendarDay
import java.time.LocalDate
import kotlin.math.roundToInt

/** Compiti, verifiche ed eventi dei prossimi giorni. */
object WatchAgenda {
    /** Giorni mostrati, da oggi. */
    const val DAYS = 14

    data class Day(val date: LocalDate, val events: List<AgendaEvent>)

    /** `keep`: compiti da tenere in vista anche se fatti (spuntati con la pagina aperta). */
    fun days(model: AppModel, today: LocalDate, keep: Set<Long> = emptySet(), count: Int = DAYS): List<Day> {
        val preferences = model.preferences
        val hides = preferences.hideCompletedHomework
        return (0L until count).mapNotNull { offset ->
            val day = today.plusDays(offset)
            val events = model.events(day)
                .filter { it.kind != AgendaKind.homework || !hides || it.id in keep || !preferences.isCompleted(it) }
                .sortedWith(compareBy({ rank(it.kind) }, { it.begin }))
            if (events.isEmpty()) null else Day(day, events)
        }
    }

    /** Verifiche, poi compiti, poi eventi. */
    private fun rank(kind: AgendaKind) = when (kind) {
        AgendaKind.test -> 0
        AgendaKind.homework -> 1
        AgendaKind.event -> 2
    }

    /** La prossima verifica: una di oggi già cominciata non conta più. */
    fun nextTest(model: AppModel, now: java.time.LocalDateTime): AgendaEvent? = days(model, now.toLocalDate())
        .flatMap { it.events }.firstOrNull { it.kind == AgendaKind.test && (it.day > now.toLocalDate() || it.isFullDay || it.end > now) }
}

/** L'avanzamento dell'anno scolastico, dai giorni di lezione del calendario della scuola. */
data class WatchYear(val done: Int, val total: Int, val first: LocalDate, val last: LocalDate) {
    val remaining: Int get() = total - done
    val progress: Float get() = if (total == 0) 0f else done.toFloat() / total
    val percent: Int get() = (progress * 100).roundToInt()

    companion object {
        fun of(days: List<CalendarDay>, today: LocalDate): WatchYear? {
            val school = days.filter { it.isSchoolDay }.map { it.date }.distinct().sorted()
            if (school.isEmpty()) return null
            return WatchYear(school.count { it < today }, school.size, school.first(), school.last())
        }
    }
}
