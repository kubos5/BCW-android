package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.util.Dates
import java.time.LocalDate

enum class StudyStep(val title: String) {
    learn("Studia"),
    practice("Esercitati"),
    review("Ripassa"),
}

/** Una sessione di studio per una prova, in un giorno. */
data class StudySession(val test: AgendaEvent, val day: LocalDate, val step: StudyStep, val number: Int, val total: Int, val isDone: Boolean)

/** Una settimana con tante prove, o un giorno che ne ha più di una. */
data class HeavyPeriod(val from: LocalDate, val tests: List<AgendaEvent>) {
    val isOneDay: Boolean get() = tests.map { it.day }.distinct().size == 1
}

class StudyPlan(val sessions: List<StudySession>, val heavy: List<HeavyPeriod>, val tests: List<AgendaEvent>) {
    val byDay: Map<LocalDate, List<StudySession>> get() = sessions.groupBy { it.day }.toSortedMap()
    fun on(day: LocalDate): List<StudySession> = sessions.filter { it.day == day }
    val isEmpty: Boolean get() = sessions.isEmpty()
}

/**
 * Distribuisce lo studio nei giorni prima delle prove. Non usa modelli: per ogni prova mette due o tre
 * sessioni nella settimana prima, nei giorni più liberi, con l'ultima (il ripasso) il più vicino possibile.
 * Il piano si rifà ogni volta da oggi in avanti: ciò che non si è fatto si sposta da solo.
 */
object StudyPlanner {
    /** Quanto avanti si guarda e quanti giorni prima si comincia a studiare. */
    const val HORIZON = 28L
    private const val WINDOW = 8L
    private const val HEAVY_WEEK = 3
    private val short = Regex("\\b(?:interrog|oral[ei]|quiz|test (?:sui|di) (?:vocab|verb)|dettato)", RegexOption.IGNORE_CASE)

    fun sessionsFor(test: AgendaEvent): Int = if (short.containsMatchIn(test.notes)) 2 else 3

    /**
     * @param done i giorni in cui una sessione di una prova (per id) è stata segnata come fatta.
     * @param daysOff giorni della settimana (1 = lunedì) in cui non si studia, se si può.
     * @param homework quanti compiti ci sono da consegnare in un giorno: si fanno il giorno prima.
     */
    fun plan(
        tests: List<AgendaEvent>, today: LocalDate, done: Map<Long, Set<LocalDate>> = emptyMap(), daysOff: Set<Int> = emptySet(),
        homework: (LocalDate) -> Int = { 0 }, startsTomorrow: Boolean = false,
    ): StudyPlan {
        val coming = tests.filter { it.isActiveTest && it.day.isAfter(today) && !it.day.isAfter(today.plusDays(HORIZON)) }.sortedWith(compareBy({ it.day }, { it.id }))
        val sessions = mutableListOf<StudySession>()
        val load = HashMap<LocalDate, Double>()
        for (test in coming) for (day in done[test.id].orEmpty()) load.merge(day, 1.0, Double::plus)

        for (test in coming) {
            val finished = done[test.id].orEmpty().filter { it.isBefore(test.day) && !it.isAfter(today) }.sorted()
            val total = maxOf(sessionsFor(test), finished.size)
            val first = maxOf(if (startsTomorrow) today.plusDays(1) else today, test.day.minusDays(WINDOW))
            val possible = generateSequence(first) { it.plusDays(1) }.takeWhile { it.isBefore(test.day) }.filter { it !in finished }.toList()
            // I giorni liberi si usano solo se senza di loro non resta nessun giorno.
            val free = possible.filter { it.dayOfWeek.value !in daysOff }.ifEmpty { possible }
            val missing = (total - finished.size).coerceAtMost(free.size)
            val chosen = mutableListOf<LocalDate>()
            repeat(missing) {
                val best = free.filter { it !in chosen }.minByOrNull { day -> cost(day, test, load[day] ?: 0.0, chosen, homework, first = chosen.isEmpty()) } ?: return@repeat
                chosen += best
                load.merge(best, 1.0, Double::plus)
            }
            val days = (finished + chosen).sorted()
            days.forEachIndexed { i, day ->
                val step = when {
                    i == days.size - 1 && days.size > 1 -> StudyStep.review
                    i == 0 -> StudyStep.learn
                    else -> StudyStep.practice
                }
                sessions += StudySession(test, day, step, i + 1, days.size, day in finished)
            }
        }
        // Le sessioni fatte nei giorni passati restano nel conto, ma non nel piano.
        return StudyPlan(sessions.filter { !it.day.isBefore(today) }.sortedWith(compareBy({ it.day }, { it.isDone }, { it.test.day }, { it.test.id })), heavy(coming, today), coming)
    }

    /** Più basso = giorno migliore. La prima sessione che si mette è il ripasso, subito prima della prova; le altre si allontanano tra loro. */
    private fun cost(day: LocalDate, test: AgendaEvent, load: Double, chosen: List<LocalDate>, homework: (LocalDate) -> Int, first: Boolean): Double {
        val distance = Dates.daysBetween(day, test.day).toDouble()
        val position = if (first) (distance - 1) * 1.6 else {
            val gap = chosen.minOf { kotlin.math.abs(Dates.daysBetween(day, it)) }.toDouble()
            // Un giorno di pausa tra due sessioni aiuta a ricordare; troppo presto si dimentica.
            (if (gap < 2) 1.2 else 0.0) + kotlin.math.abs(distance - 1 - chosen.size * 2) * 0.35
        }
        return position + load * load * 0.9 + load * 0.9 + minOf(homework(day.plusDays(1)), 4) * 0.35
    }

    fun heavy(tests: List<AgendaEvent>, today: LocalDate): List<HeavyPeriod> {
        val out = mutableListOf<HeavyPeriod>()
        for ((week, list) in tests.filter { it.isActiveTest && !it.day.isBefore(today) }.groupBy { Dates.startOfWeek(it.day) }.toSortedMap()) {
            val sorted = list.sortedBy { it.day }
            if (sorted.size >= HEAVY_WEEK) out += HeavyPeriod(week, sorted)
            else sorted.groupBy { it.day }.values.firstOrNull { it.size >= 2 }?.let { out += HeavyPeriod(it[0].day, it) }
        }
        return out
    }
}
