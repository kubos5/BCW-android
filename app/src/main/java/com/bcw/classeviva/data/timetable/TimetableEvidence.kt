package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.smart.SchoolSubjects
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import com.bcw.classeviva.util.Dates
import java.time.LocalDate
import kotlin.math.pow

/**
 * Le lezioni registrate (già passate da `EffectiveSubjects`) messe in modo che un modello possa ricavarne l'orario: per ogni giorno della settimana e ora, la
 * materia di ogni settimana. Il modello risponde con una lettera e può scegliere solo tra le materie che a quell'ora ci
 * sono state davvero; dove non risponde, o dice il contrario di ciò che si vede quasi ogni settimana, decide
 * l'algoritmo (`generateEntries`).
 */
class TimetableEvidence(lessons: List<Lesson>, today: LocalDate = Dates.today()) {
    private class Slot(val weeks: List<Set<String>>, /** Quanto pesa ogni materia, da 0 a 1; le settimane recenti contano di più. */ val share: Map<String, Double>, /** Lo stesso per le settimane senza lezione. */ val free: Double)

    private val names = HashMap<String, String>()
    /** Chi insegna ogni materia. Al modello va un numero, mai il nome. */
    private val teachers = HashMap<String, HashMap<String, Int>>()
    private val slots: Map<Int, Map<Int, Slot>>

    init {
        val byDay = lessons.filter { it.hour > 0 }.groupBy { it.date }.toSortedMap()
        slots = byDay.keys.groupBy { Weekday.of(it) }.toSortedMap().mapValues { (_, all) ->
            val days = all.takeLast(MAX_WEEKS)
            val taught = days.map { day ->
                val hours = HashMap<Int, MutableSet<String>>()
                for (l in byDay.getValue(day)) {
                    names[lessonKey(l)] = l.subjectName
                    if (l.authorName.isNotEmpty()) teachers.getOrPut(lessonKey(l)) { HashMap() }.merge(l.authorName, 1, Int::plus)
                    for (h in l.hour until l.hour + maxOf(1L, Math.round(l.duration)).toInt()) hours.getOrPut(h) { LinkedHashSet() } += lessonKey(l)
                }
                hours
            }
            val weights = days.map { 0.5.pow(maxOf(0L, Dates.daysBetween(it, today)) / 7.0 / 4.0) }
            taught.flatMap { it.keys }.toSortedSet().associateWith { hour ->
                val weeks = taught.map { it[hour].orEmpty() }
                fun share(counts: (Set<String>) -> Boolean) = weeks.indices.filter { counts(weeks[it]) }.sumOf { weights[it] } / weights.sum()
                Slot(weeks, weeks.flatten().distinct().associateWith { key -> share { key in it } }, share { it.isEmpty() })
            }
        }
    }

    val weekdays: List<Int> get() = slots.keys.toList()

    /** Le lettere delle materie di un giorno, in ordine di comparsa. */
    private fun letters(weekday: Int): List<String> = slots.getValue(weekday).values.flatMap { it.weeks.flatten() }.distinct().take(26)

    fun prompt(weekday: Int): String {
        val keys = letters(weekday)
        val hours = slots.getValue(weekday).map { (hour, slot) ->
            hour to slot.weeks.map { week -> week.mapNotNull { k -> keys.indexOf(k).takeIf { it >= 0 }?.let { 'A' + it } }.joinToString("+").ifEmpty { "-" } }
        }
        val main = keys.map { k -> teachers[k]?.entries?.sortedBy { it.key }?.maxByOrNull { it.value }?.key }
        val numbers = main.filterNotNull().distinct()
        val subjects = keys.mapIndexed { i, k -> SmartPrompts.TaughtSubject('A' + i, names.getValue(k), main[i]?.let { numbers.indexOf(it) + 1 }, SchoolSubjects.isShared(names.getValue(k))) }
        return SmartPrompts.timetable(Weekday.lower(weekday), subjects, hours)
    }

    /** Le ore decise dalla risposta, per `generateEntries`. */
    fun choices(weekday: Int, answer: String): Map<Pair<Int, Int>, List<String>> {
        val keys = letters(weekday)
        return SmartPrompts.readTimetable(answer).mapNotNull { (hour, picked) ->
            val slot = slots.getValue(weekday)[hour] ?: return@mapNotNull null
            val chosen = picked.map { keys.getOrNull(it - 'A') ?: return@mapNotNull null }
            val best = slot.share.values.max()
            // Le ultime settimane sono tutte uguali: l'orario è quello, anche se prima era diverso.
            val settled = slot.weeks.takeLast(3).distinct().singleOrNull()?.takeIf { w -> slot.weeks.size > 3 && w.size == 1 && !SchoolSubjects.isShared(names.getValue(w.first())) }
            val isPlausible = when {
                settled != null -> chosen.toSet() == settled
                chosen.isEmpty() -> best < SURE
                else -> chosen.all { (slot.share[it] ?: 0.0) >= maxOf(if (best >= SURE) best / 2 else RARE, slot.free / 2) }
            }
            if (isPlausible) (weekday to hour) to chosen else null
        }.toMap()
    }

    private companion object {
        const val MAX_WEEKS = 10
        /** Una materia che c'è quasi ogni settimana: un modello non può toglierla. */
        const val SURE = 0.75
        /** Vista una volta tanto tempo fa: una supplenza. */
        const val RARE = 0.15
    }
}
