package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SubjectSummary
import com.bcw.classeviva.util.Dates
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Le funzioni intelligenti sopra ai dati di `AppModel`: qui si raccolgono i dati, la logica sta nei file accanto.

/** Le frasi del riassunto di un giorno; vuoto se è spento o se non c'è niente da dire. */
fun AppModel.daySummary(day: LocalDate): List<String> {
    if (!preferences.smartSummary) return emptyList()
    // L'orario dice solo a che ora è una prova: con la scheda nascosta o senza BCW+ non conta.
    val entries = if (calendarStatus(day)?.isHoliday == true || !PlusStore.isUnlocked || !preferences.showsTimetableTab) emptyList() else timetable.entriesOn(day, includingDraft = false)
    return DaySummary.sentences(DayFacts(
        day = day, now = Dates.now(), entries = entries, events = events(day), isDone = { preferences.isCompleted(it) },
        nextTests = agenda.filter { it.isActiveTest && it.day.isAfter(day) && !it.day.isAfter(day.plusDays(21)) }.sortedBy { it.day },
        grades = grades.filter { it.date == day }, phrases = smart.phrases,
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

/** Le prove in agenda di ogni materia, da domani alla fine del periodo (o dell'anno). */
private fun AppModel.testsAhead(period: Int?): Map<Long, List<AgendaEvent>> {
    val today = Dates.today()
    val end = period?.let { p -> periods.firstOrNull { it.position == p }?.end } ?: Dates.schoolYear(today).end
    return agenda.filter { it.isActiveTest && it.day.isAfter(today) && !it.day.isAfter(end) && it.subjectId != null }.sortedBy { it.day }.groupBy { it.subjectId!! }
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
    return AverageForecast.subject(book.gradesIn(period).filter { it.subjectId == subjectId }, AverageForecast.expectedGrades(testsAhead(period)[subjectId].orEmpty().size), book.weighted, similarGrades(subjectId))
}

/** La previsione della media generale (di un periodo o dell'anno). */
fun AppModel.overallForecast(period: Int?): Forecast? {
    if (!preferences.smartForecast || isOver(period)) return null
    val book = gradeBook
    val tests = testsAhead(period)
    return AverageForecast.overall(book, period, book.subjects(period).associate { it.subjectId to AverageForecast.expectedGrades(tests[it.subjectId].orEmpty().size) }, similarGrades())
}

/** Una previsione con i dati da cui viene, per la sua pagina. */
class ForecastReport(
    val forecast: Forecast,
    /** Il nome della materia; `null` per la media generale. */
    val subjectName: String?,
    val periodName: String?,
    /** Le prove in agenda che si sono contate. */
    val tests: List<AgendaEvent>,
    /** I voti di una materia. */
    val basis: ForecastBasis?,
    /** Le materie della media generale: con la loro previsione, o senza se i voti sono pochi. */
    val subjects: List<Pair<SubjectSummary, Forecast?>>,
)

fun AppModel.forecastReport(subjectId: Long?, period: Int?): ForecastReport? {
    val book = gradeBook
    val periodName = period?.let { p -> book.activePeriods.firstOrNull { it.position == p }?.name }
    val tests = testsAhead(period)
    val subjects = book.subjects(period).filter { it.average != null }
    if (subjectId != null) {
        val forecast = subjectForecast(subjectId, period) ?: return null
        val summary = subjects.firstOrNull { it.subjectId == subjectId } ?: return null
        return ForecastReport(forecast, summary.name, periodName, tests[subjectId].orEmpty(), AverageForecast.basis(summary.grades, similarGrades(subjectId)), emptyList())
    }
    val forecast = overallForecast(period) ?: return null
    val each = subjects.map { it to subjectForecast(it.subjectId, period) }
    val counted = each.mapNotNullTo(HashSet()) { (s, f) -> s.subjectId.takeIf { f != null } }
    return ForecastReport(forecast, null, periodName, tests.filterKeys { it in counted }.values.flatten().sortedBy { it.day }, null, each)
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
