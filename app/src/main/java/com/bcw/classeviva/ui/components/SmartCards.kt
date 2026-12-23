package com.bcw.classeviva.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.Preferences
import com.bcw.classeviva.data.smart.DaySummary
import com.bcw.classeviva.data.smart.Forecast
import com.bcw.classeviva.data.smart.HeavyPeriod
import com.bcw.classeviva.data.smart.StudySession
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.isActiveTest
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import kotlin.math.ceil
import kotlin.math.floor

/** Il riassunto della giornata sotto al giorno in grande: poche frasi composte dai dati (`DaySummary`). */
@Composable
fun DaySummaryCard(sentences: List<String>) {
    if (sentences.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.surfaceContainerLow).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Shaped("cookie9Sided", Theme.scheme.tertiaryContainer, 40.dp) { Icon("sparkles", size = 20.dp, tint = Theme.scheme.onTertiaryContainer) }
        Text(sentences.joinToString(" "), style = Theme.type.style(15, 450), color = Theme.scheme.onSurface, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
    }
}

/** Si può preparare: una prova da oggi in avanti, di una materia che si conosce. */
fun canStudy(prefs: Preferences, event: AgendaEvent): Boolean =
    prefs.smartStudy && event.isActiveTest && event.subjectName != null && !event.day.isBefore(Dates.today())

/** Il collegamento "Cosa studiare" sotto una verifica. */
@Composable
fun StudyLink(onClick: () -> Unit) {
    Row(
        Modifier.padding(top = 8.dp).clip(CircleShape).background(Theme.scheme.secondaryContainer).clickable(onClick = onClick).padding(start = 12.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon("book", size = 16.dp, tint = Theme.scheme.onSecondaryContainer)
        Text("Cosa studiare", style = Theme.type.style(13, 600), color = Theme.scheme.onSecondaryContainer)
    }
}

// MARK: - Piano di studio

/** "Settimana pesante" o "Due verifiche lo stesso giorno", con i giorni. */
fun heavyText(period: HeavyPeriod): Pair<String, String> {
    val names = period.tests.map { SubjectNames.inSentence(it.title) }
    if (period.isOneDay) return "${period.tests.size} verifiche nello stesso giorno" to "${Fmt.relativeDayName(period.tests[0].day)}: ${DaySummary.joined(names)}."
    val days = period.tests.map { "${SubjectNames.inSentence(it.title)} ${Fmt.weekdayLong(it.day).lowercase()}" }
    val today = Dates.startOfWeek(Dates.today())
    val whenText = when (Dates.daysBetween(today, period.from)) { 0L -> "Questa settimana"; 7L -> "La prossima settimana"; else -> "La settimana del ${Fmt.dayMonth(period.from)}" }
    return "$whenText hai ${period.tests.size} verifiche" to "${DaySummary.joined(days).replaceFirstChar(Char::uppercaseChar)}."
}

/** Una sessione di studio: il cerchio la segna come fatta, la riga apre "Cosa studiare". */
@Composable
fun StudySessionRow(session: StudySession) {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    val haptics = LocalHapticFeedback.current
    // Le sessioni dei prossimi giorni si spuntano quando arrivano: il piano può ancora cambiare.
    val canCheck = !session.day.isAfter(Dates.today())
    Cell(onClick = { nav.push(Page.Study(session.test.id)) }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val color = subjectColor(session.test.subjectId)
            if (canCheck) {
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.86f else 1f, Theme.motion.fastSpatialSpec(), label = "session")
                Box(
                    Modifier.size(40.dp).scale(scale).clip(CircleShape).clickable(interactionSource = interaction, indication = ripple(bounded = false)) {
                        haptics.performHapticFeedback(if (session.isDone) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                        model.preferences.toggleStudySession(session.test.id, session.day)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (session.isDone) "checkCircleFill" else "circle", size = 24.dp, tint = if (session.isDone) Theme.colors.good.color else color,
                        contentDescription = if (session.isDone) "Sessione fatta" else "Sessione da fare")
                }
            } else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon("schedule", size = 22.dp, tint = color) }
            Column(Modifier.weight(1f)) {
                Text(SubjectNames.short(session.test.title), style = Theme.type.style(16, 550), color = if (session.isDone) Theme.scheme.onSurfaceVariant else Theme.scheme.onSurface)
                val step = if (session.total > 1) "${session.step.title} · ${session.number} di ${session.total}" else session.step.title
                Text(step, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Verifica", style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant)
                Text(Fmt.relativeShortDayName(session.test.day), style = Theme.type.style(13, 600), color = Theme.scheme.onSurfaceVariant)
            }
        }
    }
}

// MARK: - Previsione della media

/** Un valore previsto ha un decimale solo: di più sembrerebbe una certezza. */
fun oneDecimal(value: Double): String = GradeFormat.average(Math.round(value * 10) / 10.0).dropLast(1)

/** "7,1 – 7,6", o "tra 7,1 e 7,6" dentro a una frase. */
fun forecastRange(forecast: Forecast, spoken: Boolean = false): String {
    val low = oneDecimal(forecast.low)
    val high = oneDecimal(forecast.high)
    return when { low == high -> "circa $low"; spoken -> "tra $low e $high"; else -> "$low – $high" }
}

fun forecastGrades(forecast: Forecast): String = if (forecast.newGrades == 1) "con il prossimo voto" else "con i prossimi ${forecast.newGrades} voti"

/** La previsione sul grafico dell'andamento. */
@Composable
fun chartForecast(forecast: Forecast?): ChartForecast? =
    forecast?.let { ChartForecast(it.low, it.high, it.expected, forecastRange(it), tone(gradeTone(it.expected))) }

@Composable
private fun ForecastIcon(forecast: Forecast, size: Dp) {
    val (icon, tint) = when (forecast.direction) { 1 -> "trendingUp" to Theme.colors.good; -1 -> "trendingDown" to Theme.colors.poor; else -> "timeline" to Theme.colors.neutral }
    Shaped("cookie9Sided", tint.container, size) { Icon(icon, size = size / 2, tint = tint.onContainer) }
}

/** Sotto al grafico: con quanti voti è fatta la previsione e la pagina con i dettagli. */
@Composable
fun ForecastLink(forecast: Forecast, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.l)).background(Theme.scheme.surfaceContainerHigh).clickable(onClickLabel = "Mostra da dove viene", onClick = onClick)
            .semantics { contentDescription = "Previsione: ${forecastRange(forecast, spoken = true)} ${forecastGrades(forecast)}" }.padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ForecastIcon(forecast, 40.dp)
        Column(Modifier.weight(1f)) {
            Text("Previsione", style = Theme.type.style(15, 600), color = Theme.scheme.onSurface)
            Text(forecastGrades(forecast).replaceFirstChar(Char::uppercaseChar), style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
        }
        ChevronRight()
    }
}

/**
 * "Tra 7,1 e 7,6": dove arriverà la media con le prossime prove (`AverageForecast`). La fascia è l'intervallo,
 * il punto la media di adesso.
 */
@Composable
fun ForecastCard(forecast: Forecast, subject: String?) {
    val spoken = forecastRange(forecast, spoken = true)
    val grades = if (forecast.newGrades == 1) "il prossimo voto" else "i prossimi ${forecast.newGrades} voti"
    val whose = if (subject == null) "generale" else "di ${SubjectNames.inSentence(subject)}"
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ForecastIcon(forecast, 44.dp)
            Column(Modifier.weight(1f)) {
                Text("Previsione", style = Theme.type.style(16, 600), color = Theme.scheme.onSurface)
                Text(forecastGrades(forecast).replaceFirstChar(Char::uppercaseChar), style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
            }
            Text(forecastRange(forecast), style = Theme.type.numeral(24, 600), color = Theme.scheme.onSurface)
        }
        Spacer(Modifier.height(16.dp))
        ForecastBar(forecast)
        Spacer(Modifier.height(12.dp))
        val direction = when (forecast.direction) { 1 -> "Gli ultimi voti spingono la media in su."; -1 -> "Gli ultimi voti tirano la media in giù."; else -> "Gli ultimi voti sono in linea con la media." }
        val upcoming = if (subject == null) "alle prossime prove" else "alla prossima prova"
        val similar = when (forecast.similarGrades) { 0 -> ""; 1 -> " Conta di più il voto su un argomento vicino $upcoming."; else -> " Contano di più i ${forecast.similarGrades} voti su argomenti vicini $upcoming." }
        Text("Se continui così, con $grades la media $whose sarà $spoken. $direction$similar", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
    }
}

@Composable
private fun ForecastBar(forecast: Forecast) {
    val from = floor(minOf(forecast.low, forecast.current) * 2 - 0.3) / 2
    val to = ceil(maxOf(forecast.high, forecast.current) * 2 + 0.3) / 2
    val start = from.coerceAtLeast(1.0)
    val end = to.coerceAtMost(10.0)
    val track = Theme.scheme.surfaceContainerHighest
    val band = tone(gradeTone(forecast.expected))
    val point = Theme.scheme.onSurface
    val surface = Theme.scheme.surfaceContainer
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val h = 12.dp.toPx()
            val top = (size.height - h) / 2
            val radius = CornerRadius(h / 2)
            fun x(v: Double) = ((v - start) / (end - start)).toFloat().coerceIn(0f, 1f) * size.width
            drawRoundRect(track, Offset(0f, top), Size(size.width, h), radius)
            val left = x(forecast.low)
            drawRoundRect(band.color, Offset(left, top), Size(maxOf(x(forecast.high) - left, h), h), radius)
            val center = Offset(x(forecast.current).coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2)
            drawCircle(surface, 10.dp.toPx(), center)
            drawCircle(point, 6.dp.toPx(), center)
        }
        Row(Modifier.fillMaxWidth()) {
            Text(GradeFormat.short(start), style = Theme.type.numeral(12, 500), color = Theme.scheme.onSurfaceVariant)
            Text("Adesso ${GradeFormat.average(forecast.current)}", style = Theme.type.style(12, 550), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(GradeFormat.short(end), style = Theme.type.numeral(12, 500), color = Theme.scheme.onSurfaceVariant)
        }
    }
}
