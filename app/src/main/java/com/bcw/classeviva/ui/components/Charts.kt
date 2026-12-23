package com.bcw.classeviva.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.TrendPoint
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class ChartDot(val date: LocalDate, val value: Double, val color: Color)

/** La previsione disegnata dopo l'ultimo punto: l'intervallo, il valore più probabile e come si legge. */
data class ChartForecast(val low: Double, val high: Double, val expected: Double, val label: String, val tone: ToneSet)

/** La parte del grafico che resta alla previsione. */
private const val FORECAST_SHARE = 0.24f

/**
 * Punto scelto toccando o trascinando sul grafico dell'andamento (come su iOS). Cambia, e fa
 * ricomporre chi lo legge (la media grande sopra il grafico e il segno con la linea tratteggiata),
 * solo quando il dito passa a un altro punto, non a ogni movimento: il grafico non lo legge e non
 * si ridisegna (iOS 4.1: prima ogni movimento ricostruiva il grafico e faceva partire una molla su
 * tutto, con scatti sempre più forti trascinando). Con una previsione l'indice dopo l'ultimo punto è lei.
 */
@Stable
class TrendSelection {
    var index by mutableStateOf<Int?>(null)
        private set

    /** Sceglie un punto (`null`: nessuno); vero se la scelta è cambiata. */
    fun select(i: Int?): Boolean {
        if (index == i) return false
        index = i
        return true
    }
}

/** Indice del valore più vicino a [f] in [values] (in ordine crescente): ricerca binaria. */
private fun nearest(values: FloatArray, f: Float): Int {
    var low = 0
    var high = values.size - 1
    while (low < high) {
        val mid = (low + high) / 2
        if (values[mid] < f) low = mid + 1 else high = mid
    }
    return if (low > 0 && kotlin.math.abs(values[low - 1] - f) <= kotlin.math.abs(values[low] - f)) low - 1 else low
}

/** Area del disegno dentro al grafico: a sinistra le etichette dei valori, sotto i mesi. */
private class ChartFrame(scope: DrawScope, private val domain: ClosedFloatingPointRange<Double>) {
    val left = with(scope) { 28.dp.toPx() }
    val top = with(scope) { 8.dp.toPx() }
    val width = scope.size.width - left - with(scope) { 10.dp.toPx() }
    val height = scope.size.height - top - with(scope) { 22.dp.toPx() }
    fun x(fraction: Float) = left + width * fraction
    fun y(v: Double) = top + height * (1f - ((v.coerceIn(domain.start, domain.endInclusive) - domain.start) / (domain.endInclusive - domain.start)).toFloat())
}

/**
 * Andamento della media in stile Material 3 Expressive: linea spessa e arrotondata con l'area
 * tonale sotto, la fascia dell'insufficienza nel contenitore rosso e l'ultimo valore segnato da un
 * punto grande; sotto i mesi. Con `forecast` la linea continua tratteggiata oltre l'ultimo voto, in un ventaglio che si apre
 * dalla media di adesso all'intervallo previsto, scritto in un'etichetta (4.2, richiesta dell'utente).
 */
@Composable
fun TrendChart(
    points: List<TrendPoint>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    domain: ClosedFloatingPointRange<Double> = 3.0..10.0,
    ticks: List<Int> = listOf(4, 6, 8, 10),
    color: Color = Theme.scheme.primary,
    dots: List<ChartDot> = emptyList(),
    area: Boolean = true,
    lastDot: Boolean = true,
    selection: TrendSelection? = null,
    forecast: ChartForecast? = null,
) {
    if (points.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val labelStyle = Theme.type.style(11, 550).copy(color = Theme.scheme.onSurfaceVariant)
    val grid = Theme.scheme.outlineVariant
    val band = Theme.colors.poor.container.copy(alpha = 0.55f)
    val surface = Theme.scheme.surfaceContainer
    val reveal = remember(points) { Animatable(0f) }
    val spec = Theme.motion.slowSpatialSpec<Float>()
    LaunchedEffect(points) { reveal.animateTo(1f, spec) }
    val first = minOf(points.first().date, dots.minOfOrNull { it.date } ?: points.first().date)
    val last = maxOf(points.last().date, dots.maxOfOrNull { it.date } ?: points.last().date)
    val span = maxOf(1L, ChronoUnit.DAYS.between(first, last)).toFloat()
    // I voti si stringono a sinistra se dopo c'è la previsione.
    val past = if (forecast != null) 1f - FORECAST_SHARE else 1f
    // Posizione orizzontale (da 0 a 1) e valore di ogni punto; per ultima la previsione.
    val fractions = remember(points, first, span, past) {
        FloatArray(points.size + if (forecast != null) 1 else 0) { if (it < points.size) ChronoUnit.DAYS.between(first, points[it].date) / span * past else 1f }
    }
    val values = remember(points, forecast?.expected) { points.map { it.value } + listOfNotNull(forecast?.expected) }
    val pillStyle = Theme.type.numeral(13, 700)
    val haptics = LocalHapticFeedback.current
    // Toccando o trascinando in orizzontale si sceglie il punto più vicino al dito; lasciando, la
    // scelta sparisce. Uno scorrimento verticale resta della pagina (la scelta si annulla).
    val gestures = if (selection == null) Modifier else Modifier.pointerInput(selection, fractions) {
        val left = 28.dp.toPx()
        val right = 10.dp.toPx()
        fun pick(x: Float) {
            val f = ((x - left) / (size.width - left - right)).coerceIn(0f, 1f)
            if (selection.select(nearest(fractions, f))) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            pick(down.position.x)
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                change.consume()
                pick(change.position.x)
            }
            if (drag != null) horizontalDrag(drag.id) { change ->
                change.consume()
                pick(change.position.x)
            }
            selection.select(null)
        }
    }
    Box(modifier.fillMaxWidth().height(height).then(gestures)) {
        Canvas(Modifier.matchParentSize()) {
            val frame = ChartFrame(this, domain)
            val left = frame.left
            val top = frame.top
            val w = frame.width
            val h = frame.height
            fun x(d: LocalDate) = frame.x(ChronoUnit.DAYS.between(first, d) / span * past)
            fun y(v: Double) = frame.y(v)
            // Fascia dell'insufficienza.
            drawRoundRect(band, Offset(left, y(6.0)), Size(w, y(domain.start) - y(6.0)), androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()))
            for (t in ticks) {
                val ty = y(t.toDouble())
                drawLine(grid, Offset(left, ty), Offset(left + w, ty), strokeWidth = 1.dp.toPx())
                val layout = measurer.measure(t.toString(), labelStyle)
                drawText(layout, topLeft = Offset(left - layout.size.width - 8.dp.toPx(), ty - layout.size.height / 2f))
            }
            // Mesi sotto il grafico.
            var month = first.withDayOfMonth(1)
            var free = 0f
            while (!month.isAfter(last)) {
                val mx = x(if (month < first) first else month)
                val layout = measurer.measure(Fmt.monthShort(month), labelStyle)
                // Con pochi giorni di un mese il suo nome finirebbe addosso a quello dopo.
                if (mx >= free && mx + layout.size.width <= (if (forecast != null) frame.x(past) else size.width)) {
                    drawText(layout, topLeft = Offset(mx, size.height - layout.size.height))
                    free = mx + layout.size.width + 8.dp.toPx()
                }
                month = month.plusMonths(1)
            }
            if (forecast != null) {
                val layout = measurer.measure("Previsione", labelStyle)
                val room = size.width - frame.x(past)
                if (layout.size.width <= room) drawText(layout, topLeft = Offset(frame.x(past) + (room - layout.size.width) / 2, size.height - layout.size.height))
            }
            val line = Path()
            points.forEachIndexed { i, p -> if (i == 0) line.moveTo(x(p.date), y(p.value)) else line.lineTo(x(p.date), y(p.value)) }
            clipRect(right = left + w * reveal.value + 10.dp.toPx()) {
                if (forecast != null) drawForecast(frame, forecast, frame.x(past), points.last().value, color, surface)
                if (area && points.size > 1) {
                    val fill = Path().apply {
                        addPath(line)
                        lineTo(x(points.last().date), top + h)
                        lineTo(x(points.first().date), top + h)
                        close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f)), startY = top, endY = top + h))
                }
                drawPath(line, color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                for (d in dots) {
                    drawCircle(surface, radius = 6.dp.toPx(), center = Offset(x(d.date), y(d.value)))
                    drawCircle(d.color, radius = 4.5.dp.toPx(), center = Offset(x(d.date), y(d.value)))
                }
                if (lastDot && selection == null) {
                    val p = points.last()
                    drawCircle(surface, radius = 9.dp.toPx(), center = Offset(x(p.date), y(p.value)))
                    drawCircle(color, radius = 6.5.dp.toPx(), center = Offset(x(p.date), y(p.value)))
                }
                if (forecast != null) {
                    // L'intervallo in un'etichetta sopra al ventaglio, o sotto se in alto non c'è posto.
                    val text = measurer.measure(forecast.label, pillStyle)
                    val pill = Size(text.size.width + 16.dp.toPx(), text.size.height + 6.dp.toPx())
                    val gap = 12.dp.toPx()
                    val above = y(forecast.high) - gap - pill.height
                    val corner = Offset(size.width - pill.width, if (above >= 0) above else y(forecast.low) + gap)
                    drawRoundRect(forecast.tone.container, corner, pill, androidx.compose.ui.geometry.CornerRadius(pill.height / 2))
                    drawText(text, forecast.tone.onContainer, corner + Offset(8.dp.toPx(), 3.dp.toPx()))
                }
            }
        }
        if (selection != null) TrendMarker(points.lastIndex, values, fractions, selection, reveal, domain, color, surface, Modifier.matchParentSize())
    }
}

/** Il ventaglio della previsione: si apre dalla media di adesso all'intervallo, con la linea tratteggiata verso il valore più probabile. */
private fun DrawScope.drawForecast(frame: ChartFrame, forecast: ChartForecast, from: Float, now: Double, color: Color, surface: Color) {
    val start = Offset(from, frame.y(now))
    val end = frame.x(1f)
    val middle = (from + end) / 2
    // Un intervallo stretto si deve comunque vedere.
    val center = frame.y(forecast.expected)
    val top = minOf(frame.y(forecast.high), center - 5.dp.toPx())
    val bottom = maxOf(frame.y(forecast.low), center + 5.dp.toPx())
    fun Path.to(y: Float) = cubicTo(middle, start.y, middle, y, end, y)
    val fan = Path().apply {
        moveTo(start.x, start.y)
        to(top)
        lineTo(end, bottom)
        cubicTo(middle, bottom, middle, start.y, start.x, start.y)
        close()
    }
    drawPath(fan, Brush.horizontalGradient(listOf(color.copy(alpha = 0.16f), color.copy(alpha = 0.42f)), startX = start.x, endX = end))
    drawLine(color, Offset(end, top), Offset(end, bottom), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
    drawPath(
        Path().apply { moveTo(start.x, start.y); to(center) }, color,
        style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 7.dp.toPx()))),
    )
    drawCircle(surface, radius = 6.dp.toPx(), center = Offset(end, center))
    drawCircle(color, radius = 4.dp.toPx(), center = Offset(end, center))
}

/**
 * Punto grande sul punto scelto (o sull'ultimo) e, mentre si sceglie, la linea tratteggiata: solo
 * questo segno cambia trascinando, con la molla veloce, e la posizione si legge solo nel disegno.
 */
@Composable
private fun TrendMarker(
    /** Il punto senza nessuna scelta: l'ultimo voto, non la previsione. */
    rest: Int,
    values: List<Double>,
    fractions: FloatArray,
    selection: TrendSelection,
    reveal: Animatable<Float, *>,
    domain: ClosedFloatingPointRange<Double>,
    color: Color,
    surface: Color,
    modifier: Modifier,
) {
    val index = selection.index?.takeIf { it < values.size }
    val target = index ?: rest
    val spec = Theme.motion.fastSpatialSpec<Float>()
    val mx = remember(fractions) { Animatable(fractions[target]) }
    val my = remember(values) { Animatable(values[target].toFloat()) }
    LaunchedEffect(target, fractions) {
        launch { mx.animateTo(fractions[target], spec) }
        launch { my.animateTo(values[target].toFloat(), spec) }
    }
    // Sulla previsione no: attraverserebbe la sua etichetta.
    val rule = animateFloatAsState(if (index != null && index <= rest) 1f else 0f, Theme.motion.fastEffectsSpec(), label = "trendRule")
    val outline = Theme.scheme.outline
    Canvas(modifier) {
        val frame = ChartFrame(this, domain)
        val x = frame.x(mx.value)
        val y = frame.y(my.value.toDouble())
        clipRect(right = frame.left + frame.width * reveal.value + 10.dp.toPx()) {
            if (rule.value > 0f) drawLine(
                outline, Offset(x, frame.top), Offset(x, frame.top + frame.height), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())), alpha = rule.value,
            )
            drawCircle(surface, radius = 9.dp.toPx(), center = Offset(x, y))
            drawCircle(color, radius = 6.5.dp.toPx(), center = Offset(x, y))
        }
    }
}
