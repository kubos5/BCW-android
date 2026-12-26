package com.bcw.classeviva.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.smart.AverageForecast
import com.bcw.classeviva.data.smart.CountedGrade
import com.bcw.classeviva.data.smart.ForecastReport
import com.bcw.classeviva.data.smart.forecastReport
import com.bcw.classeviva.ui.components.AgendaCell
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.ChevronRight
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.ForecastCard
import com.bcw.classeviva.ui.components.GradeBadge
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.StatTile
import com.bcw.classeviva.ui.components.SubjectTag
import com.bcw.classeviva.ui.components.forecastRange
import com.bcw.classeviva.ui.components.gradeTone
import com.bcw.classeviva.ui.components.oneDecimal
import com.bcw.classeviva.ui.components.tone
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import kotlin.math.abs

/** Quanti voti o prove si vedono prima di "Mostra tutti". */
private const val FEW = 6

/**
 * Da dove viene la previsione della media (4.2, richiesta dell'utente): la card con l'intervallo e i dati usati. Per una
 * materia i voti, con quanto conta ognuno; per la media generale le materie, ognuna con la sua previsione. Per tutte e due
 * le prove in agenda che si sono contate.
 */
@Composable
fun ForecastScreen(subject: Long?, period: Int?) {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    val report = model.forecastReport(subject, period)
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var allGrades by remember { mutableStateOf(false) }
    var allTests by remember { mutableStateOf(false) }
    PageScaffold(title = "Previsione della media", onRefresh = { model.loadGrades(); model.loadAgenda() }, gap = 24.dp) {
        if (report == null) {
            block("empty") { EmptyState("Nessuna previsione", "timeline", "Servono almeno ${AverageForecast.MINIMUM} voti che fanno media in un periodo ancora aperto.") }
            return@PageScaffold
        }
        block("card") { ForecastCard(report.forecast, report.subjectName) }
        block("numbers") { ForecastNumbers(report) }
        report.basis?.let { basis ->
            block("grades") {
                ListGroup(
                    header = "Voti usati",
                    footer = "La barra dice quanto conta ogni voto: i più recenti contano di più" + if (basis.grades.any { it.isSimilar }) ", e ancora di più quelli su argomenti vicini alla prossima prova." else ".",
                ) {
                    val shown = if (allGrades || basis.grades.size <= FEW + 2) basis.grades else basis.grades.take(FEW)
                    for (g in shown) item(g.grade.id) { CountedGradeRow(g) }
                    if (shown.size < basis.grades.size) item("all") { ButtonRow("Mostra tutti (${basis.grades.size})", "chevronDown", { allGrades = true }) }
                }
            }
        }
        if (report.subjects.isNotEmpty()) block("subjects") {
            ListGroup(header = "Materie", footer = "Ogni materia ha la sua previsione, e la media generale viene da tutte. Con meno di ${AverageForecast.MINIMUM} voti una materia resta com'è adesso.") {
                for ((s, forecast) in report.subjects) item(s.subjectId) {
                    Cell(onClick = if (forecast == null) null else ({ nav.push(Page.Forecast(s.subjectId, period)) })) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                SubjectTag(s.name, s.subjectId)
                                val count = s.grades.count { it.countsTowardAverage }
                                val used = if (count == 1) "1 voto" else "$count voti"
                                Text(if (forecast == null) "$used, troppo pochi" else "Adesso ${GradeFormat.average(forecast.current)} · $used", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                            }
                            if (forecast == null) Text(GradeFormat.average(s.average), style = Theme.type.numeral(16, 600), color = Theme.scheme.onSurfaceVariant)
                            else {
                                Text(forecastRange(forecast), style = Theme.type.numeral(16, 650), color = tone(gradeTone(forecast.expected)).color)
                                ChevronRight()
                            }
                        }
                    }
                }
            }
        }
        block("tests") {
            if (report.tests.isEmpty()) ListFooter(
                if (report.subjectName != null) "In agenda non ci sono altre prove di questa materia: BCW ne conta una sola, la prossima."
                else "In agenda non ci sono altre prove: BCW ne conta una sola per ogni materia, la prossima.",
            ) else ListGroup(
                header = "Prove contate",
                footer = if (report.subjectName != null) "Ogni prova in agenda vale un voto in più." else "Ogni prova in agenda vale un voto in più. Per le materie senza prove BCW ne conta una.",
            ) {
                val shown = if (allTests || report.tests.size <= FEW + 2) report.tests else report.tests.take(FEW)
                for (t in shown) item(t.id) { AgendaCell(t, expanded, { expanded = it }, scope = "fc", showsDate = true) }
                if (shown.size < report.tests.size) item("all") { ButtonRow("Mostra tutte (${report.tests.size})", "chevronDown", { allTests = true }) }
            }
        }
        block("how") {
            ListFooter(
                "Fa tutto BCW sul telefono, con un calcolo e mai con un modello. Circa 8 volte su 10 la media finisce nell'intervallo; non può sapere quanto studierai." +
                    if (report.forecast.similarGrades > 0) " Quali argomenti si somigliano lo dicono le parole in comune o, se l'hai scelto, il modello." else "",
            )
        }
    }
}

/** Tre numeri in una griglia collegata: per una materia il prossimo voto atteso, la tendenza e quanto variano i voti. */
@Composable
private fun ForecastNumbers(report: ForecastReport) {
    val basis = report.basis
    val trend = report.forecast.trend
    val trendText = (if (abs(trend) < 0.05) "" else if (trend > 0) "+" else "−") + oneDecimal(abs(trend))
    val trendTone = if (abs(trend) < 0.05) Theme.colors.neutral else if (trend > 0) Theme.colors.good else Theme.colors.poor
    val trendIcon = if (abs(trend) < 0.05) "timeline" else if (trend > 0) "trendingUp" else "trendingDown"
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        if (basis != null) {
            StatTile("Prossimo voto atteso", oneDecimal(basis.nextGrade), "test", tone(gradeTone(basis.nextGrade)).color, "cookie9Sided", tile, corners = "l", vertical = true)
            StatTile("Tendenza a ogni voto", trendText, trendIcon, trendTone.color, "sunny", tile, corners = "c", vertical = true)
            StatTile("Quanto variano i voti", "±${oneDecimal(basis.spread)}", "chart", Theme.colors.neutral.color, "clover4Leaf", tile, corners = "r", vertical = true)
        } else {
            StatTile("Materie contate", report.subjects.count { it.second != null }.toString(), "library", Theme.scheme.primary, "cookie9Sided", tile, corners = "l", vertical = true)
            StatTile("Voti in più", report.forecast.newGrades.toString(), "test", Theme.scheme.tertiary, "clover4Leaf", tile, corners = "c", vertical = true)
            StatTile("Tendenza a ogni voto", trendText, trendIcon, trendTone.color, "sunny", tile, corners = "r", vertical = true)
        }
    }
}

@Composable
private fun CountedGradeRow(counted: CountedGrade) {
    val grade = counted.grade
    Cell {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GradeBadge(grade, 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(grade.kind, style = Theme.type.style(15, 550), color = Theme.scheme.onSurface)
                Text(Fmt.shortDay(grade.date), style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                if (counted.isSimilar) Pill("Argomento vicino", Modifier.padding(top = 2.dp), color = Theme.scheme.tertiary, small = true)
            }
            val percent = Math.round(counted.importance * 100).toInt()
            Box(Modifier.width(72.dp).height(8.dp).clip(CircleShape).background(Theme.scheme.surfaceContainerHighest).semantics { contentDescription = "Conta il $percent per cento del voto che pesa di più" }) {
                Box(Modifier.fillMaxWidth(counted.importance.toFloat().coerceIn(0.1f, 1f)).height(8.dp).clip(CircleShape).background(if (counted.isSimilar) Theme.scheme.tertiary else Theme.scheme.primary))
            }
        }
    }
}
