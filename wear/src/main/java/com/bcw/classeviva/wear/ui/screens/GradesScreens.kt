package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextDefaults
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.util.byName
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Bar
import com.bcw.classeviva.wear.ui.components.GradeBadge
import com.bcw.classeviva.wear.ui.components.RingStat
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.WearList
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.theme.gradeTone

/** I voti: media generale, medie delle materie, periodi e voti recenti. */
@Composable
fun GradesScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val book = model.gradeBook
    val periods = book.activePeriods
    WearScreen {
        if (book.grades.isEmpty()) {
            empty("grades", "Nessun voto", "Qui compaiono le medie e gli ultimi voti.")
        } else {
            average(book.average(), "Media generale")
            subjectsLink(null)
            if (periods.size > 1) {
                section("Periodi")
                items(periods, { "period-${it.position}" }) { period ->
                    AverageCard(period.name, book.average(period.position)) { nav.go(Route.period(period.position)) }
                }
            }
            recentGrades(book.grades)
        }
    }
}

/** Un periodo: la sua media, le materie e i suoi voti. */
@Composable
fun PeriodScreen(position: Int) {
    val book = LocalModel.current.gradeBook
    val name = book.periods.firstOrNull { it.position == position }?.name ?: "Periodo"
    WearScreen {
        average(book.average(position), name)
        subjectsLink(position)
        recentGrades(book.gradesIn(position))
    }
}

/** La media in grande dentro l'anello, nel suo tono. */
private fun WearList.average(value: Double?, title: String, subtitle: String? = null) = item("average") {
    val tone = gradeTone(value)
    Column(
        plain(Modifier.semantics(mergeDescendants = true) {}, top = TextDefaults.minimumTopListContentPadding), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RingStat(((value ?: 0.0) / 10).toFloat().coerceIn(0f, 1f), tone.color, tone.container) {
            Text(GradeFormat.average(value), style = MaterialTheme.typography.numeralSmall)
        }
        Text(title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 4)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Voce che apre le medie delle materie: quante sono e quante sotto il 6. */
private fun WearList.subjectsLink(period: Int?) = item("subjects") {
    val nav = LocalNav.current
    val subjects = LocalModel.current.gradeBook.subjects(period)
    val poor = subjects.count { (it.average ?: 10.0) < 6 }
    Row(
        "Medie delle materie", { nav.go(Route.subjects(period)) },
        if (poor > 0) plural(poor, "1 insufficienza", "# insufficienze") else plural(subjects.size, "1 materia", "# materie"), "school",
    )
}

private fun WearList.recentGrades(grades: List<Grade>) {
    if (grades.isEmpty()) return
    section("Voti recenti")
    items(grades.sortedByDescending { it.date }.take(10), { "grade-${it.id}" }) { GradeRow(it, showsSubject = true) }
}

/** Le medie delle materie, dell'anno o di un periodo. */
@Composable
fun SubjectsScreen(period: Int?) {
    val book = LocalModel.current.gradeBook
    val nav = LocalNav.current
    val subjects = book.subjects(period).sortedWith { a, b -> byName(a.name, b.name) }
    WearScreen {
        title("Materie")
        if (period != null) book.periods.firstOrNull { it.position == period }?.let { note(it.name, key = "period") }
        items(subjects, { "subject-${it.subjectId}-${it.name}" }) { subject ->
            AverageCard(
                subject.name, subject.average,
                subject.grades.maxByOrNull { it.date }?.let { "Ultimo: ${it.displayValue}" },
            ) { nav.go(Route.subject(subject.subjectId, period)) }
        }
    }
}

/** Una media: nome, dettaglio, il numero grande nel suo tono e la barra da 0 a 10. */
@Composable
private fun WearItem.AverageCard(title: String, average: Double?, detail: String? = null, onClick: () -> Unit) {
    val tone = gradeTone(average)
    Card(onClick = onClick, modifier = cardModifier, transformation = transformation) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 4)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(GradeFormat.average(average), style = MaterialTheme.typography.numeralExtraSmall, color = tone.color)
        }
        Bar(((average ?: 0.0) / 10).toFloat().coerceIn(0f, 1f), tone.color, tone.container, Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

/** Un voto nel suo tono, con la materia (o il tipo) e la data. */
@Composable
private fun WearItem.GradeRow(grade: Grade, showsSubject: Boolean = false) {
    val nav = LocalNav.current
    Row(
        if (showsSubject) grade.subjectName else grade.kind, { nav.go(Route.grade(grade.id)) },
        listOfNotNull(Fmt.relativeShortDayName(grade.date), grade.kind.takeIf { showsSubject }).joinToString(" · "),
        leading = { GradeBadge(grade) },
    )
}

/** Una materia: la sua media e tutti i suoi voti. */
@Composable
fun SubjectScreen(id: Long, period: Int?) {
    val subject = LocalModel.current.gradeBook.subjects(period).firstOrNull { it.subjectId == id }
    if (subject == null) {
        WearScreenMessage("grades", "Nessun voto")
        return
    }
    WearScreen {
        average(subject.average, subject.name, plural(subject.grades.size, "1 voto", "# voti"))
        items(subject.grades.sortedByDescending { it.date }, { "grade-${it.id}" }) { GradeRow(it) }
    }
}

/** Tutti i dati di un voto. */
@Composable
fun GradeScreen(id: Long) {
    val grade = LocalModel.current.grades.firstOrNull { it.id == id }
    if (grade == null) {
        WearScreenMessage("grades", "Voto non trovato")
        return
    }
    WearScreen {
        item("head") {
            Column(plain(top = TextDefaults.minimumTopListContentPadding), horizontalAlignment = Alignment.CenterHorizontally) {
                GradeBadge(grade, 56.dp)
                Text(grade.subjectName, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 4)
                Text(grade.kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        val rows = listOfNotNull(
            "Data" to Fmt.longDay(grade.date),
            ("Periodo" to grade.periodName).takeIf { grade.periodName.isNotEmpty() },
            grade.teacherName?.let { "Docente" to it.nameCased() },
            grade.weight?.takeIf { it > 0 && it != 1.0 }?.let { "Peso" to GradeFormat.short(it) },
            when {
                grade.canceled -> "Stato" to "Annullato"
                !grade.countsTowardAverage -> "Media" to "Non fa media"
                else -> null
            },
        )
        items(rows, { "row-${it.first}" }) { (label, value) -> Info(label, value, MaterialTheme.typography.titleSmall) }
        grade.notes?.takeIf { it.isNotEmpty() }?.let { text -> item("notes") { Panel { Text(text, style = MaterialTheme.typography.bodyMedium) } } }
        grade.skillDescription?.takeIf { it.isNotEmpty() }?.let { text -> item("skill") { Panel { Text(text, style = MaterialTheme.typography.bodySmall) } } }
    }
}
