package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AverageMode
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.GradeBook
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Dove arriverà una media: un intervallo, non un numero solo, perché i voti che mancano non si conoscono. */
data class Forecast(
    val low: Double, val high: Double, val expected: Double,
    val current: Double,
    /** Quanti voti in più si sono contati. */
    val newGrades: Int,
    /** Di quanto cambia in media un voto rispetto a quello prima: positivo = i voti stanno salendo. */
    val trend: Double,
    /** I voti su argomenti vicini alla prossima prova, che contano di più. */
    val similarGrades: Int = 0,
) {
    val direction: Int get() = if (abs(expected - current) < 0.08) 0 else if (expected > current) 1 else -1
}

/** Un voto contato nella previsione. `importance` = quanto pesa sul prossimo voto atteso rispetto a quello che pesa di più. */
data class CountedGrade(val grade: Grade, val importance: Double, /** Su un argomento vicino alla prossima prova. */ val isSimilar: Boolean)

/** Da dove viene la previsione di una materia: i voti contati (dal più recente), il prossimo voto atteso e di quanto variano i voti. */
data class ForecastBasis(val grades: List<CountedGrade>, val nextGrade: Double, val spread: Double)

/**
 * La previsione della media, calcolata da BCW con la statistica e mai da un modello: il voto atteso viene dai
 * voti recenti (che contano di più) e dalla tendenza, frenata quando i voti sono pochi; l'ampiezza
 * dell'intervallo da quanto i voti sono stati diversi tra loro. Circa 8 volte su 10 la media finisce lì dentro.
 */
object AverageForecast {
    /** Con meno voti la previsione non direbbe niente. */
    const val MINIMUM = 3
    private const val HALF_LIFE = 6.0
    /** Prima di conoscere i voti di qualcuno, due prove della stessa materia differiscono di circa un voto. */
    private const val PRIOR_SD = 1.0
    private const val PRIOR_WEIGHT = 3.0
    private const val Z = 1.28
    /** Una materia può cambiare passo (argomento nuovo, docente nuovo): l'incertezza cresce con i voti che mancano. */
    private const val PACE_SD = 0.06

    private class NextGrade(val mean: Double, val trend: Double, /** Quanto varia un voto. */ val sd: Double, /** Quanto è incerta la media stimata. */ val meanSd: Double)

    /** Quanto conta di più un voto su un argomento vicino a quello della prossima prova. */
    private const val SIMILAR = 2.5

    /** I voti recenti contano di più, e quelli su argomenti vicini ancora di più. */
    private fun weights(n: Int, similar: Set<Int>): List<Double> = List(n) { i -> 0.5.pow((n - 1 - i) / HALF_LIFE) * if (i in similar) SIMILAR else 1.0 }

    private fun counted(grades: List<Grade>): List<Grade> = grades.filter { it.countsTowardAverage }.sortedWith(compareBy({ it.date }, { it.id }))

    /** Su quali voti si basa `subject`, con gli stessi pesi. */
    fun basis(grades: List<Grade>, similar: Set<Long> = emptySet()): ForecastBasis? {
        val valid = counted(grades)
        if (valid.size < MINIMUM) return null
        val near = valid.indices.filterTo(HashSet()) { valid[it].id in similar }.takeIf { it.size < valid.size }.orEmpty()
        val next = next(valid.mapNotNull { it.value }, near)
        val weights = weights(valid.size, near)
        val top = weights.max()
        return ForecastBasis(valid.indices.reversed().map { CountedGrade(valid[it], weights[it] / top, it in near) }, (next.mean + next.trend * 0.5).coerceIn(1.0, 10.0), next.sd)
    }

    private fun next(values: List<Double>, similar: Set<Int> = emptySet()): NextGrade {
        val n = values.size
        val weights = weights(n, similar)
        val total = weights.sum()
        val mean = values.indices.sumOf { values[it] * weights[it] } / total
        val center = values.indices.sumOf { it * weights[it] } / total
        val spread = values.indices.sumOf { weights[it] * (it - center).pow(2) }
        val raw = if (spread > 0) values.indices.sumOf { weights[it] * (it - center) * (values[it] - mean) } / spread else 0.0
        // Con pochi voti una "tendenza" è quasi sempre un caso: si crede solo a una parte, che cresce con i voti.
        val trend = (raw * (n / (n + 12.0))).coerceIn(-0.25, 0.25)
        val residuals = values.indices.sumOf { weights[it] * (values[it] - mean - trend * (it - center)).pow(2) }
        val effective = total * total / weights.sumOf { it * it }
        val variance = (residuals * effective / (effective - 1) + PRIOR_WEIGHT * PRIOR_SD.pow(2)) / (total + PRIOR_WEIGHT)
        return NextGrade((mean + trend * (n - 1 - center) * 0.5).coerceIn(1.0, 10.0), trend, sqrt(variance), sqrt(variance / effective))
    }

    /** La media di una materia dopo altri `count` voti. `similar` = i voti su argomenti vicini alla prossima prova. */
    fun subject(grades: List<Grade>, count: Int, weighted: Boolean, similar: Set<Long> = emptySet()): Forecast? = subjectWithVariance(grades, count, weighted, similar)?.first

    private fun subjectWithVariance(grades: List<Grade>, count: Int, weighted: Boolean, similar: Set<Long> = emptySet()): Pair<Forecast, Double>? {
        val valid = counted(grades)
        if (valid.size < MINIMUM || count < 1) return null
        val current = GradeBook.average(valid, weighted) ?: return null
        val values = valid.mapNotNull { it.value }
        val next = next(values)
        val near = valid.indices.filterTo(HashSet()) { valid[it].id in similar }
        // Solo il primo voto che arriva è su quell'argomento: gli altri si stimano come sempre.
        val first = if (near.isEmpty() || near.size == valid.size) next else next(values, near)
        val weights = valid.sumOf { if (weighted) (it.weight ?: 1.0).let { w -> if (w > 0) w else 1.0 } else 1.0 }
        val extra = if (weighted) weights / valid.size else 1.0
        val future = (1..count).map { ((if (it == 1) first else next).mean + next.trend * it * 0.5).coerceIn(1.0, 10.0) }
        val share = extra * count / (weights + extra * count)
        val expected = current * (1 - share) + future.average() * share
        // Il caso di ogni voto si compensa con gli altri, l'errore sulla stima no.
        val variance = share.pow(2) * (next.sd.pow(2) / count + next.meanSd.pow(2) + (PACE_SD * (1 + count)).pow(2))
        val half = maxOf(Z * sqrt(variance), 0.05)
        return Forecast((expected - half).coerceIn(1.0, 10.0), (expected + half).coerceIn(1.0, 10.0), expected, current, count, next.trend, if (first === next) 0 else near.size) to variance
    }

    /**
     * La media generale, con il modo di calcolo scelto. `upcoming` dice quanti voti aspettarsi per ogni materia;
     * le materie con pochi voti restano come sono.
     */
    fun overall(book: GradeBook, period: Int?, upcoming: Map<Long, Int>, similar: Set<Long> = emptySet()): Forecast? {
        val current = book.average(period) ?: return null
        val subjects = book.subjects(period).filter { it.average != null }
        if (subjects.isEmpty()) return null
        var expected = 0.0
        var variance = 0.0
        var added = 0
        var trend = 0.0
        var similarUsed = 0
        var weightsTotal = 0.0
        for (s in subjects) {
            val count = upcoming[s.subjectId] ?: 0
            val forecast = subjectWithVariance(s.grades, count, book.weighted, similar)
            val own = s.grades.count { it.countsTowardAverage }
            // Nella media di tutti i voti una materia pesa quanto i voti che ha.
            val weight = if (book.mode == AverageMode.subjectAverages) 1.0 else (own + if (forecast != null) count else 0).toDouble()
            expected += (forecast?.first?.expected ?: s.average!!) * weight
            variance += (forecast?.second ?: 0.0) * weight * weight
            weightsTotal += weight
            if (forecast != null) {
                added += count
                similarUsed += forecast.first.similarGrades
                trend += forecast.first.trend * count
            }
        }
        if (added == 0 || weightsTotal <= 0) return null
        expected /= weightsTotal
        val half = maxOf(Z * sqrt(variance) / weightsTotal, 0.05)
        return Forecast((expected - half).coerceIn(1.0, 10.0), (expected + half).coerceIn(1.0, 10.0), expected, current, added, trend / added, similarUsed)
    }

    /** Quanti voti aspettarsi in una materia: le prove già in agenda, ma almeno uno. */
    fun expectedGrades(testsInAgenda: Int): Int = testsInAgenda.coerceIn(1, 5)
}
