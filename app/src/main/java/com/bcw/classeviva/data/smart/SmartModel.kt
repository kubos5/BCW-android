package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.util.Dates
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Le funzioni intelligenti sopra ai dati di `AppModel`: qui si raccolgono i dati, la logica sta nei file accanto.

/** Le frasi del riassunto di un giorno; vuoto se è spento o se non c'è niente da dire. */
fun AppModel.daySummary(day: LocalDate): List<String> {
    if (!preferences.smartSummary) return emptyList()
    val isHoliday = calendarStatus(day)?.isHoliday == true
    // L'orario conta solo se si usa: con la scheda nascosta o senza BCW+ il riassunto non ne parla.
    val entries = if (isHoliday || !PlusStore.isUnlocked || !preferences.showsTimetableTab) emptyList() else timetable.entriesOn(day, includingDraft = false)
    return DaySummary.sentences(DayFacts(
        day = day, now = Dates.now(), entries = entries, isHoliday = isHoliday, events = events(day), isDone = { preferences.isCompleted(it) },
        nextTests = agenda.filter { it.isActiveTest && it.day.isAfter(day) && !it.day.isAfter(day.plusDays(21)) }.sortedBy { it.day },
        absences = absencesOn(day), registeredHours = lessons(day).sumOf { it.duration.toInt() }, grades = grades.filter { it.date == day },
    ))
}

/** Le lezioni che servono per una prova: da dopo la prova precedente fino a oggi. */
suspend fun AppModel.studyLessons(test: AgendaEvent): List<Lesson> {
    val today = Dates.today()
    val from = StudyGuide.start(test, StudyGuide.previousTest(test, agenda, grades), Dates.schoolYear(test.day).start)
    val to = minOf(today, test.day)
    return if (from.isAfter(to)) emptyList() else fetchLessons(from, to)
}

fun AppModel.studyGuide(test: AgendaEvent, lessons: List<Lesson>): StudyGuide =
    StudyGuide.build(test, agenda, lessons, didactics, grades, subjects, Dates.schoolYear(test.day).start, smart.similarGrades[test.id].orEmpty())

/** Quante prove ci sono in agenda per ogni materia, da domani alla fine del periodo (o dell'anno). */
private fun AppModel.testsAhead(period: Int?): Map<Long, Int> {
    val today = Dates.today()
    val end = period?.let { p -> periods.firstOrNull { it.position == p }?.end } ?: Dates.schoolYear(today).end
    return agenda.filter { it.isActiveTest && it.day.isAfter(today) && !it.day.isAfter(end) && it.subjectId != null }.groupBy { it.subjectId!! }.mapValues { it.value.size }
}

/** I voti su argomenti vicini alla prossima prova di ogni materia: con parole in comune, o secondo il modello. */
private fun AppModel.similarGrades(subjectId: Long? = null): Set<Long> {
    val today = Dates.today()
    val next = agenda.filter { it.isActiveTest && it.day.isAfter(today) && it.subjectId != null && (subjectId == null || it.subjectId == subjectId) }.groupBy { it.subjectId!! }.map { (_, tests) -> tests.minBy { it.day } }
    return next.flatMapTo(HashSet()) { test -> StudyGuide.similarGrades(test, grades, smart.similarGrades[test.id].orEmpty()).map { it.id } }
}

/** Un periodo già finito non ha più niente da prevedere. */
private fun AppModel.isOver(period: Int?): Boolean = periods.firstOrNull { it.position == period }?.end?.isBefore(Dates.today()) == true

/** La previsione della media di una materia, contando le prove in agenda (almeno una). */
fun AppModel.subjectForecast(subjectId: Long, period: Int?): Forecast? {
    if (!preferences.smartForecast || isOver(period)) return null
    val book = gradeBook
    return AverageForecast.subject(book.gradesIn(period).filter { it.subjectId == subjectId }, AverageForecast.expectedGrades(testsAhead(period)[subjectId] ?: 0), book.weighted, similarGrades(subjectId))
}

/** La previsione della media generale (di un periodo o dell'anno). */
fun AppModel.overallForecast(period: Int?): Forecast? {
    if (!preferences.smartForecast || isOver(period)) return null
    val book = gradeBook
    val tests = testsAhead(period)
    return AverageForecast.overall(book, period, book.subjects(period).associate { it.subjectId to AverageForecast.expectedGrades(tests[it.subjectId] ?: 0) }, similarGrades())
}

// MARK: - Ricerca

/** Il registro pronto per la ricerca, preparato fuori dal thread principale. */
suspend fun AppModel.searchIndex(): SearchIndex {
    val lessons = lessonsByDay.values.flatten()
    val agenda = agenda
    val (grades, notices, notes) = Triple(grades, notices, notes)
    val (didactics, absences, subjects) = Triple(didactics, absences, subjects)
    val periods = periods
    return withContext(Dispatchers.Default) { SearchIndex(agenda, grades, notices, notes, didactics, lessons, absences, subjects, periods) }
}

/** I mesi dell'anno scolastico fino a oggi. */
private fun yearMonths(): List<Pair<LocalDate, LocalDate>> {
    val today = Dates.today()
    return generateSequence(Dates.schoolYear(today).start) { it.plusMonths(1) }.takeWhile { !it.isAfter(today) }.map { it to minOf(it.plusMonths(1).minusDays(1), today) }.toList()
}

fun AppModel.hasAllLessons(): Boolean = yearMonths().all { (from, to) -> hasLoadedLessons(from) && hasLoadedLessons(to) }

/** Le lezioni di tutto l'anno, un mese alla volta dal più recente; quelle già scaricate non si ripetono. */
suspend fun AppModel.loadYearLessons() {
    for ((from, to) in yearMonths().reversed()) if (!hasLoadedLessons(from) || !hasLoadedLessons(to)) ensureLessons(from, to)
}
