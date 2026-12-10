package com.bcw.classeviva.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private typealias Grades = WidgetSnapshot.Grades
private typealias RecentGrade = WidgetSnapshot.RecentGrade

// MARK: - Widget "Media"

/**
 * La media generale nell'anello dei Voti (indicatore circolare di M3 Expressive con l'arco
 * ondulato) e la media del periodo in corso, come su iOS. Allargato (solo Android, dove i widget si
 * ridimensionano) anche gli ultimi voti: in fila accanto all'anello o, più alto, in una lista sotto.
 */
@Composable
fun AverageContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    val grades = snapshot.grades
    val small = width < 228.dp
    when {
        !snapshot.signedIn -> WidgetEmptyState(pen, "grades", "Apri BCW per accedere", null, width, compact = true)
        grades?.average == null -> WidgetEmptyState(pen, "graduationCap", "Nessun voto", "La media comparirà con i primi voti.", width, compact = true)
        height >= 268.dp -> AverageTall(grades, snapshot.today, pen, width, height)
        !small -> AverageWide(grades, pen, width, height)
        else -> AverageSmall(grades, pen, width, height)
    }
}

/** L'anello come `AverageRing` dei Voti: la traccia nel contenitore del tono, l'arco ondulato nel tono e la media al centro. */
@Composable
private fun AverageRing(value: Double?, size: Float, line: Float, pen: Pen) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val progress = ((value ?: 0.0) / 10).coerceIn(0.0, 1.0).toFloat()
    val text = GradeFormat.average(value)
    Box(GlanceModifier.size(size.dp), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(WidgetArt.ring(context, size, line, progress, track = true, wavy = false)), null,
            GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(palette.toneContainer(value)),
        )
        Image(
            ImageProvider(WidgetArt.ring(context, size, line, progress, track = false, wavy = size >= 60)), null,
            GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(palette.tone(value)),
        )
        Ink(
            pen.text(text, size * 0.25f, (size - line * 2 - 10).dp, weight = 700, rounded = true, tabular = true, tracking = -0.5f, minScale = 0.6f, center = true, tight = true),
            palette.ink, description = "Media generale $text",
        )
    }
}

/** La riga sotto "Media generale": il periodo in corso con la sua media se ce n'è più di uno, altrimenti quanti voti fanno media. */
private class PeriodLine(pen: Pen, grades: Grades, width: Dp, size: Float = 11.5f, center: Boolean = false) {
    val period = grades.current?.takeIf { grades.periods.size > 1 }
    val value = period?.let { pen.text(GradeFormat.average(it.average), size, 60.dp, weight = 700, tabular = true) }
    val name = period?.let { pen.text(it.name, size, (width.value - 4 - (value?.widthDp ?: 0f)).dp, weight = 500, minScale = 0.8f) }
    val count = if (period == null) pen.text(if (grades.counting == 1) "1 voto" else "${grades.counting} voti", size, width, center = center) else null
    val height: Float = max(name?.heightDp ?: 0f, max(value?.heightDp ?: 0f, count?.heightDp ?: 0f))
}

@Composable
private fun PeriodLineView(line: PeriodLine) {
    val palette = LocalPalette.current
    if (line.period != null && line.name != null && line.value != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ink(line.name, palette.secondaryInk, description = line.period.name)
            Spacer(GlanceModifier.width(4.dp))
            Ink(line.value, palette.tone(line.period.average), description = GradeFormat.average(line.period.average))
        }
    } else if (line.count != null) {
        Ink(line.count, palette.secondaryInk)
    }
}

/** Piccolo, come su iOS: l'anello al centro, sotto "Media generale" e il periodo. */
@Composable
private fun AverageSmall(grades: Grades, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val title = pen.text("Media generale", 12.5f, width, weight = 600, center = true, minScale = 0.85f)
    val line = PeriodLine(pen, grades, width, center = true)
    val ring = min(width.value, height.value - 6 - title.heightDp - 1 - line.height).coerceIn(48f, 86f)
    Column(
        GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AverageRing(grades.average, ring, max(6f, 9f * ring / 86), pen)
        Spacer(GlanceModifier.height(6.dp))
        Ink(title, palette.ink, description = "Media generale")
        Spacer(GlanceModifier.height(1.dp))
        PeriodLineView(line)
    }
}

/**
 * Largo (solo Android): l'anello a sinistra e, a destra, "Media generale", il periodo e gli ultimi
 * voti in fila (come `GradeBadge` dei Voti). Se manca l'altezza vanno via prima le materie sotto i
 * voti, poi l'etichetta, poi i voti.
 */
@Composable
private fun AverageWide(grades: Grades, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val ring = min(height.value, 112f).coerceAtLeast(56f)
    val side = width.value - ring - 16
    val title = pen.text("Media generale", 15f, side.dp, weight = 650, rounded = true, minScale = 0.85f)
    val line = PeriodLine(pen, grades, side.dp, size = 12f)
    val label = pen.eyebrow("Ultimi voti", 10f, side.dp)
    val badge = 34f
    val fit = ((side + 6) / (badge + 6)).toInt().coerceAtMost(min(8, grades.recent.size))
    val recent = grades.recent.take(fit)
    val names = recent.map { pen.text(shortSubject(it.subject), 9.5f, (badge + 4).dp, weight = 600, center = true, minScale = 0.8f) }
    val namesHeight = names.maxOfOrNull { it.heightDp } ?: 0f
    val header = title.heightDp + 2 + line.height
    // Prima tutto, poi senza le materie, poi senza l'etichetta, poi solo l'intestazione.
    val (showsBadges, showsLabel, showsNames) = listOf(
        Triple(true, true, true), Triple(true, true, false), Triple(true, false, false), Triple(false, false, false),
    ).first { (b, l, n) ->
        val needed = header + (if (b) 10 + badge else 0f) + (if (l) 4 + label.heightDp else 0f) + (if (n) 2 + namesHeight else 0f)
        !b || (recent.isNotEmpty() && needed <= height.value)
    }
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        AverageRing(grades.average, ring, if (ring >= 86) 9f else max(6f, 9f * ring / 86), pen)
        Spacer(GlanceModifier.width(16.dp))
        Column(GlanceModifier.defaultWeight()) {
            Ink(title, palette.ink, description = "Media generale")
            Spacer(GlanceModifier.height(2.dp))
            PeriodLineView(line)
            if (showsBadges) {
                Spacer(GlanceModifier.height(10.dp))
                if (showsLabel) {
                    Ink(label, palette.secondaryInk, description = "Ultimi voti")
                    Spacer(GlanceModifier.height(4.dp))
                }
                Row {
                    recent.forEachIndexed { index, grade ->
                        Column(
                            GlanceModifier.width((badge + if (index > 0) 6 else 0).dp).padding(start = if (index > 0) 6.dp else 0.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            GradeShape(grade, badge, pen)
                            if (showsNames) {
                                Spacer(GlanceModifier.height(2.dp))
                                Ink(names[index], palette.secondaryInk, description = grade.subject)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Alto (solo Android): in cima l'anello con la media (accanto o, se stretto, sopra a "Media
 * generale"), sotto gli ultimi voti in una lista segmentata con la materia e il giorno.
 */
@Composable
private fun AverageTall(grades: Grades, today: LocalDate, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val narrow = width < 228.dp
    val headerHeight: Float
    val header: @Composable () -> Unit
    if (narrow) {
        val title = pen.text("Media generale", 12.5f, width, weight = 600, center = true, minScale = 0.85f)
        val line = PeriodLine(pen, grades, width, center = true)
        val ring = min(width.value, 86f)
        headerHeight = ring + 6 + title.heightDp + 1 + line.height
        header = {
            Column(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                AverageRing(grades.average, ring, 9f * ring / 86, pen)
                Spacer(GlanceModifier.height(6.dp))
                Ink(title, palette.ink, description = "Media generale")
                Spacer(GlanceModifier.height(1.dp))
                PeriodLineView(line)
            }
        }
    } else {
        val ring = 96f
        val side = width.value - ring - 16
        val title = pen.text("Media generale", 17f, side.dp, weight = 650, rounded = true, minScale = 0.85f)
        val line = PeriodLine(pen, grades, side.dp, size = 12.5f)
        val count = if (line.period != null) pen.text(if (grades.counting == 1) "1 voto" else "${grades.counting} voti", 12f, side.dp) else null
        headerHeight = ring
        header = {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AverageRing(grades.average, ring, 9f, pen)
                Spacer(GlanceModifier.width(16.dp))
                Column {
                    Ink(title, palette.ink, description = "Media generale")
                    Spacer(GlanceModifier.height(2.dp))
                    PeriodLineView(line)
                    if (count != null) {
                        Spacer(GlanceModifier.height(1.dp))
                        Ink(count, palette.secondaryInk)
                    }
                }
            }
        }
    }
    val label = pen.eyebrow("Ultimi voti", 10.5f, width)
    val rowHeight = 38f
    val gap = 2f
    val room = height.value - headerHeight - 14 - label.heightDp - 6
    val count = min(grades.recent.size, max(0, ((room + gap) / (rowHeight + gap)).toInt())).coerceAtMost(8)
    Column(GlanceModifier.fillMaxSize()) {
        header()
        if (count > 0) {
            Spacer(GlanceModifier.height(14.dp))
            Ink(label, palette.secondaryInk, description = "Ultimi voti")
            Spacer(GlanceModifier.height(6.dp))
            // In una colonna a parte: Glance accetta al massimo dieci figli per contenitore.
            Column(GlanceModifier.fillMaxWidth()) {
                grades.recent.take(count).forEachIndexed { index, grade ->
                    Box(GlanceModifier.fillMaxWidth().padding(top = if (index > 0) gap.dp else 0.dp)) {
                        GradeRow(grade, today, pen, width, rowHeight, index, count, narrow)
                    }
                }
            }
        }
    }
}

/** Una riga degli ultimi voti: il voto nella sua forma, la materia e il giorno. */
@Composable
private fun GradeRow(grade: RecentGrade, today: LocalDate, pen: Pen, width: Dp, height: Float, index: Int, count: Int, narrow: Boolean) {
    val palette = LocalPalette.current
    val date = if (narrow) null else pen.text(gradeDay(grade.date, today), 11f, 70.dp, weight = 500)
    val subject = pen.text(grade.subject, 13f, (width.value - 20 - 26 - 10 - (date?.let { it.widthDp + 8 } ?: 0f)).dp, weight = 600)
    Row(
        GlanceModifier.fillMaxWidth().height(height.dp).shaped(palette.rowShape(index, count, large = false), palette.card)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GradeShape(grade, 26f, pen)
        Spacer(GlanceModifier.width(10.dp))
        Ink(subject, palette.ink, description = grade.subject)
        Spacer(GlanceModifier.defaultWeight())
        if (date != null) Ink(date, palette.secondaryInk)
    }
}

/** Come `GradeBadge` dei Voti: il biscotto a nove lati nel contenitore del tono, o un cerchio grigio se il voto non fa media. */
@Composable
private fun GradeShape(grade: RecentGrade, size: Float, pen: Pen) {
    val palette = LocalPalette.current
    val counts = grade.value != null
    val fill = if (counts) palette.toneContainer(grade.value) else palette.of { it.containerHighest }
    val ink = if (counts) palette.of { it.tone(grade.value).onContainer } else palette.secondaryInk
    val text = grade.display
    val fontSize = size * when {
        text.length > 3 -> 0.27f
        text.length > 2 -> 0.32f
        else -> 0.4f
    }
    Box(GlanceModifier.size(size.dp), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(WidgetArt.shape(LocalContext.current, if (counts) "cookie9Sided" else "circle", size)), null,
            GlanceModifier.size(size.dp), colorFilter = ColorFilter.tint(fill),
        )
        Ink(pen.text(text, fontSize, (size - 4).dp, weight = 700, tabular = true, center = true, tight = true), ink, description = "${grade.subject} $text")
    }
}

/** Le prime lettere della materia sotto un voto ("Matematica" → "Mat"; "Educazione fisica" → "Ed. fis"). */
private fun shortSubject(name: String): String {
    val words = name.split(' ', '-').filter { it.length > 2 }
    return when {
        words.isEmpty() -> name.take(3)
        words.size == 1 -> words[0].take(3)
        else -> "${words[0].take(2)}. ${words[1].take(3)}"
    }.replaceFirstChar { it.uppercase() }
}

/** "Oggi", "Ieri", "Lun 7" nell'ultima settimana, poi "7 nov". */
private fun gradeDay(date: LocalDate, today: LocalDate): String {
    val days = -WidgetDates.offset(date, today)
    return when {
        days == 0 -> "Oggi"
        days == 1 -> "Ieri"
        days in 2..6 -> "${Fmt.weekdayShort(date)} ${date.dayOfMonth}"
        else -> "${date.dayOfMonth} ${Fmt.monthShort(date)}"
    }
}

// MARK: - Senza BCW+

/**
 * Nella build del Play Store senza BCW+ (simulata dal menu di debug), come `LockedWidgetView` di iOS:
 * al posto del contenuto solo una scritta che dice che i widget richiedono BCW+; un tocco apre la
 * schermata dell'acquisto (`bcw://plus`).
 */
@Composable
fun LockedContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val large = height >= 268.dp
    val small = width < 228.dp
    val text = "I widget di BCW richiedono BCW+, con un pagamento unico di ${snapshot.price}. Tocca per scoprirla."
    val iconSize = if (large) 26f else 18f
    val gap = if (large) 10f else 6f
    val title = pen.text("Widget non disponibili", if (large) 20f else 15f, width, weight = 650, rounded = true, maxLines = 2, minScale = 0.85f, center = large)
    // Le righe del messaggio che entrano sotto al titolo; se non basta, il testo si rimpicciolisce fino
    // all'80% (come `minimumScaleFactor` di iOS, che rimpicciolisce anche per l'altezza).
    val lines = if (large) 4 else if (small) 5 else 3
    val room = height.value - iconSize - gap * 2 - title.heightDp
    val base = if (large) 14f else 12f
    var message = pen.text(text, base, width, maxLines = 1, center = large)
    for (step in 0..4) {
        val size = base * (1 - step * 0.05f)
        val fitting = floor(room / pen.lineHeight(size).value).toInt().coerceIn(1, lines)
        message = pen.text(text, size, width, maxLines = fitting, center = large)
        if (message.fits) break
    }
    Column(
        GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (large) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        WidgetIcon("lock", iconSize.dp, palette.accent)
        Spacer(GlanceModifier.height(gap.dp))
        Ink(title, palette.ink, description = "Widget non disponibili")
        Spacer(GlanceModifier.height(gap.dp))
        Ink(message, palette.secondaryInk, description = "I widget di BCW richiedono BCW+, con un pagamento unico di ${snapshot.price}.")
    }
}
