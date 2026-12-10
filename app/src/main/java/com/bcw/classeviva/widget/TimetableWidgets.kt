package com.bcw.classeviva.widget

import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider as GlanceColor
import com.bcw.classeviva.R
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.util.Dates
import java.time.Duration
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private typealias Event = WidgetSnapshot.Event

// MARK: - Il giorno

/**
 * Ore uguali di seguito (stessa materia e colore) unite in una riga, come i gruppi dell'app; gli
 * intervalli restano blocchi a parte (come `TimetableBlock` di iOS).
 */
class LessonBlock(val events: List<Event>) {
    val id: String get() = events[0].id
    val first: Event get() = events[0]
    val start: Int get() = first.start
    val end: Int get() = events.last().end
    val isBreak: Boolean get() = first.isBreak
    val isTest: Boolean get() = events.any { it.isTest }
    val title: String get() = first.title
    val room: String get() = events.firstOrNull { it.room.isNotEmpty() }?.room ?: ""
    val teacher: String get() = events.firstOrNull { it.teacher.isNotEmpty() }?.teacher ?: ""

    companion object {
        fun of(events: List<Event>): List<LessonBlock> {
            val result = mutableListOf<MutableList<Event>>()
            for (event in events) {
                val previous = result.lastOrNull()?.lastOrNull()
                if (!event.isBreak && previous != null && !previous.isBreak && previous.end == event.start &&
                    previous.tint == event.tint && previous.title.lowercase() == event.title.lowercase()
                ) {
                    result.last() += event
                } else {
                    result += mutableListOf(event)
                }
            }
            return result.map { LessonBlock(it) }
        }
    }
}

/**
 * Il giorno dei widget "Orario" e "Lezione in corso", come `TimetableWidgetDay` di iOS: oggi o, dopo
 * l'ultima lezione, il giorno di scuola seguente (come la scheda Orario), con la lezione in corso e la
 * prossima (ore uguali di seguito unite).
 */
class TimetableDay(snapshot: WidgetSnapshot) {
    val day: LocalDate = defaultDay(snapshot)
    val events: List<Event> = snapshot.events(day).sortedWith(compareBy<Event>({ it.start }, { it.end }, { it.title }))
    val lessons: List<Event> = events.filter { !it.isBreak }

    /** Le lezioni con le ore uguali di seguito unite in una (tengono l'id della prima). */
    val merged: List<Event> = LessonBlock.of(lessons).map { it.first.copy(end = it.end, room = it.room, teacher = it.teacher, isTest = it.isTest) }
    val isToday: Boolean = day == snapshot.today
    val isHoliday: Boolean = snapshot.isHoliday(day)
    private val today = snapshot.today

    /** Minuto attuale, se il giorno è oggi. */
    val minute: Int? = if (isToday) snapshot.minute else null
    val current: Event? = minute?.let { m -> merged.lastOrNull { it.start <= m && m < it.end } }
    val next: Event? = if (minute == null) merged.firstOrNull() else merged.firstOrNull {
        it.start > minute && it.start >= (current?.end ?: minute) && it.id != current?.id
    }

    /** Le lezioni dopo quella in evidenza (in corso o prossima). */
    val following: List<Event>
        get() {
            val featured = current ?: next ?: return emptyList()
            return merged.filter { it.start >= featured.end && it.id != featured.id }
        }

    fun isPast(block: LessonBlock): Boolean = minute != null && block.end <= minute
    fun isCurrent(block: LessonBlock): Boolean = current != null && block.events.any { it.id == current.id }

    val dayName: String get() = WidgetDates.relativeName(day, today)

    /** "5 lezioni · 08:00–13:10". */
    val summary: String
        get() {
            val parts = mutableListOf<String>()
            if (lessons.isNotEmpty()) parts += if (lessons.size == 1) "1 lezione" else "${lessons.size} lezioni"
            val start = events.minOfOrNull { it.start }
            val end = events.maxOfOrNull { it.end }
            if (start != null && end != null) parts += "${TimeOfDay.string(start)}–${TimeOfDay.string(end)}"
            return parts.joinToString(" · ")
        }

    val link: String get() = "bcw://orario?giorno=${Dates.dayKey(day)}"

    private companion object {
        /** Oggi se c'è ancora una lezione, altrimenti il primo giorno con lezioni (come la scheda Orario). */
        fun defaultDay(s: WidgetSnapshot): LocalDate {
            if (s.events(s.today).any { !it.isBreak && it.end > s.minute }) return s.today
            for (offset in 1..7) {
                val day = s.today.plusDays(offset.toLong())
                if (s.events(day).any { !it.isBreak }) return day
            }
            return s.today
        }
    }
}

// MARK: - Widget "Orario"

/**
 * Orario di oggi o, dopo l'ultima lezione, del giorno seguente. Piccolo: il giorno, la lezione in corso
 * (o la prossima) e quelle dopo. Medio: le lezioni da quella in corso su due colonne. Grande: la
 * giornata intera, con le lezioni finite sbiadite e quella in corso in evidenza.
 */
@Composable
fun TimetableContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    val day = TimetableDay(snapshot)
    val small = width < 228.dp
    when {
        !snapshot.signedIn -> WidgetEmptyState(pen, "timetable", "Apri BCW per accedere", if (small) null else "L'orario comparirà qui dopo l'accesso.", width)
        !snapshot.hasTimetable -> WidgetEmptyState(
            pen, "calendarPlus", "Crea il tuo orario",
            if (small) "Tocca per aprire BCW." else "Aggiungilo a mano o generalo dalle lezioni nella scheda Orario.", width,
        )
        day.lessons.isEmpty() -> WidgetEmptyState(pen, "sun", "Nessuna lezione", "Nei prossimi giorni non ci sono lezioni in orario.", width)
        small && height < 268.dp -> TimetableSmall(day, pen, width, height)
        height < 268.dp -> TimetableMedium(day, pen, width, height)
        else -> TimetableLarge(day, pen, width, height, narrow = small)
    }
}

// MARK: Piccolo

@Composable
private fun TimetableSmall(day: TimetableDay, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val name = pen.text(day.dayName, 17f, width, weight = 600, rounded = true, minScale = 0.75f)
    val available = height - name.heightDp.dp - 6.dp
    Column(GlanceModifier.fillMaxSize()) {
        Ink(name, palette.ink, description = day.dayName)
        Spacer(GlanceModifier.height(6.dp))
        val featured = day.current ?: day.next
        if (day.isToday && featured != null) {
            val rows = LessonBlock.of(day.following).map { CompactRow(pen, it, width, large = false) }
            // Prima il titolo su due righe con due lezioni dopo, poi via via meno.
            var card = FeaturedCard(pen, featured, day.current != null, 1, width)
            var count = 0
            for ((lines, wanted) in listOf(2 to 2, 1 to 2, 1 to 1, 1 to 0)) {
                val candidate = FeaturedCard(pen, featured, day.current != null, lines, width)
                val n = min(wanted, rows.size)
                if (candidate.height + rows.take(n).sumOf { 5.0 + it.height }.toFloat() <= available.value || wanted == 0) {
                    card = candidate
                    count = n
                    break
                }
            }
            // In una colonna a parte: Glance tiene al massimo dieci figli per contenitore (gli altri li scarta).
            Column(GlanceModifier.fillMaxWidth()) {
                card.Show()
                rows.take(count).forEach {
                    Box(GlanceModifier.fillMaxWidth().padding(top = 5.dp)) { it.Show() }
                }
            }
        } else {
            val blocks = LessonBlock.of(day.lessons)
            val rows = blocks.take(5).map { CompactRow(pen, it, width, large = true) }
            val more = { hidden: Int -> pen.text("+$hidden dopo", 11f, width, weight = 600) }
            var count = 1
            for (n in rows.size downTo 1) {
                val extra = if (n < blocks.size) 5f + more(blocks.size - n).heightDp else 0f
                if (rows.take(n).sumOf { it.height.toDouble() } + 5 * (n - 1) + extra <= available.value) {
                    count = n
                    break
                }
            }
            Column(GlanceModifier.fillMaxWidth()) {
                rows.take(count).forEachIndexed { index, row ->
                    Box(GlanceModifier.fillMaxWidth().padding(top = if (index > 0) 5.dp else 0.dp)) { row.Show() }
                }
                if (count < blocks.size) Ink(more(blocks.size - count), palette.secondaryInk, GlanceModifier.padding(top = 5.dp))
            }
        }
    }
}

/** La lezione in corso (nel contenitore primario, "In corso") o la prossima (nella sua tinta, con l'ora). */
private class FeaturedCard(pen: Pen, val event: Event, val isCurrent: Boolean, lines: Int, width: Dp) {
    private val textWidth = width - 26.dp
    val eyebrow = pen.eyebrow(if (isCurrent) "In corso" else "Alle ${TimeOfDay.string(event.start)}", 9.5f, textWidth)
    val title = pen.text(event.title, 15f, textWidth, weight = 600, rounded = true, maxLines = lines, minScale = 0.8f)
    val detail = pen.text(
        listOfNotNull(
            if (isCurrent) "Fino alle ${TimeOfDay.string(event.end)}" else "${TimeOfDay.string(event.start)}–${TimeOfDay.string(event.end)}",
            event.room.ifEmpty { null },
        ).joinToString(" · "),
        11f, textWidth,
    )
    val height: Float = 6 + eyebrow.heightDp + 1 + title.heightDp + 1 + detail.heightDp + 6

    @Composable
    fun Show() {
        val palette = LocalPalette.current
        val foreground: (WidgetRoles) -> Color = if (isCurrent) { r -> r.onPrimaryContainer } else { r -> r.onSurface }
        val base: (WidgetRoles) -> Color = if (isCurrent) { r -> r.primaryContainer } else palette.eventBase(event.tint)
        Row(
            GlanceModifier.fillMaxWidth().height(height.dp)
                .shaped(palette.cardShape, if (isCurrent) palette.of { it.primaryContainer } else palette.eventFill(event.tint))
                .padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                GlanceModifier.width(4.dp).height((height - 16).dp)
                    .shaped(R.drawable.widget_pill, if (isCurrent) palette.of { it.onPrimaryContainer } else palette.tint(event.tint)),
            ) {}
            Spacer(GlanceModifier.width(8.dp))
            Column {
                Ink(eyebrow, palette.mix(foreground, 0.75f, base))
                Spacer(GlanceModifier.height(1.dp))
                Ink(title, palette.of(foreground), description = event.title)
                Spacer(GlanceModifier.height(1.dp))
                Ink(detail, palette.mix(foreground, 0.8f, base))
            }
        }
    }
}

/** Riga stretta di una lezione: tinta, ora e materia. */
private class CompactRow(pen: Pen, val block: LessonBlock, width: Dp, large: Boolean) {
    private val bar = if (large) 16f else 14f
    val time = pen.text(TimeOfDay.string(block.start), 11f, 40.dp, weight = 500, tabular = true)
    val title = pen.text(block.title, if (large) 13f else 12f, width - 15.dp - time.widthDp.dp - (if (block.isTest) 18.dp else 0.dp), weight = 600)
    val height: Float = maxOf(bar, time.heightDp, title.heightDp)

    @Composable
    fun Show() {
        val palette = LocalPalette.current
        Row(GlanceModifier.height(height.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.width(3.dp).height(bar.dp).shaped(R.drawable.widget_pill, palette.tint(block.first.tint))) {}
            Spacer(GlanceModifier.width(6.dp))
            Ink(time, palette.secondaryInk)
            Spacer(GlanceModifier.width(6.dp))
            Ink(title, palette.ink, description = block.title)
            if (block.isTest) {
                Spacer(GlanceModifier.width(6.dp))
                WidgetIcon("test", 12.dp, palette.accent)
            }
        }
    }
}

// MARK: Medio e grande

/** Il giorno ("Oggi", "Domani", "Lunedì") e, a destra, le lezioni e l'orario della giornata. */
@Composable
private fun TimetableHeader(day: TimetableDay, pen: Pen, width: Dp, titleSize: Float): Float {
    val palette = LocalPalette.current
    val summary = pen.text(day.summary, 12f, width * 0.6f, weight = 500)
    val title = pen.text(day.dayName, titleSize, width - summary.widthDp.dp - 12.dp, weight = 500, rounded = true, tracking = -0.3f, minScale = 0.7f)
    // Sulla stessa linea di base: il testo più piccolo sale di quanto scende di meno (il titolo può essersi rimpicciolito).
    val scale = title.heightDp / pen.lineHeight(titleSize, 500, rounded = true).value
    val lift = (pen.descent(titleSize, 500, rounded = true) * scale - pen.descent(12f, 500)).coerceAtLeast(0.dp)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Ink(title, palette.ink, description = day.dayName)
        Spacer(GlanceModifier.defaultWeight())
        Ink(summary, palette.secondaryInk, GlanceModifier.padding(bottom = lift))
    }
    return max(title.heightDp, summary.heightDp + lift.value)
}

@Composable
private fun TimetableMedium(day: TimetableDay, pen: Pen, width: Dp, height: Dp) {
    // Oggi si parte dalla lezione in corso (o dalla prossima): quelle finite non servono più.
    val all = LessonBlock.of(day.events)
    val remaining = all.filter { !day.isPast(it) }
    val blocks = if (day.isToday && remaining.any { !it.isBreak }) remaining else all
    Column(GlanceModifier.fillMaxSize()) {
        val header = TimetableHeader(day, pen, width, 20f)
        Spacer(GlanceModifier.height(8.dp))
        // Due colonne solo se c'è posto per due righe leggibili (sotto, una colonna sola).
        RowList(day, blocks, pen, width, height - header.dp - 8.dp, columns = if (width >= 290.dp) 2 else 1, showsHiddenCount = false)
    }
}

@Composable
private fun TimetableLarge(day: TimetableDay, pen: Pen, width: Dp, height: Dp, narrow: Boolean) {
    val palette = LocalPalette.current
    Column(GlanceModifier.fillMaxSize()) {
        var used = TimetableHeader(day, pen, width, if (narrow) 22f else 26f) + 12
        Spacer(GlanceModifier.height(12.dp))
        if (day.isHoliday) {
            WidgetChip(pen, "Vacanza", "beach", palette.of { it.tertiaryContainer }, palette.of { it.onTertiaryContainer })
            Spacer(GlanceModifier.height(12.dp))
            used += 32
        }
        RowList(day, LessonBlock.of(day.events), pen, width, height - used.dp, columns = 1, showsHiddenCount = true, narrow = narrow)
    }
}

/** Righe più alte (comode) o strette. */
private enum class RowStyle(val maxHeight: Float, val padding: Float, val bar: Float, val title: Float) {
    relaxed(40f, 8f, 18f, 14f),
    compact(30f, 5f, 16f, 13f),
}

/**
 * Le lezioni in una lista segmentata (2 dp tra una riga e l'altra), come `TimetableRowList` di iOS:
 * gli intervalli non hanno una riga, ma dividono la lista in gruppi con un piccolo stacco; la lezione
 * in corso è più alta e in evidenza. Mostra le righe che entrano nello stile più comodo possibile: prima
 * va via lo spazio in più, poi la seconda riga di quella in corso, poi le ultime lezioni. Con due
 * colonne si legge dall'alto della colonna a sinistra, poi quella a destra.
 */
@Composable
private fun RowList(
    day: TimetableDay, blocks: List<LessonBlock>, pen: Pen, width: Dp, height: Dp, columns: Int,
    showsHiddenCount: Boolean, narrow: Boolean = false,
) {
    val palette = LocalPalette.current
    val lessons = blocks.count { !it.isBreak }
    // Glance tiene al massimo 10 figli per colonna: 9 lezioni (8 su due colonne, come su iOS).
    val most = min(lessons, if (columns > 1) 8 else 9)
    val available = height.value - 1
    val heights = RowHeights(pen)
    val moreHeight = pen.lineHeight(11f, 600).value

    fun shown(count: Int): List<LessonBlock> {
        var seen = 0
        val result = mutableListOf<LessonBlock>()
        for (block in blocks) {
            if (!block.isBreak) {
                if (seen >= count) break
                seen += 1
            }
            result += block
        }
        return result
    }

    fun columnHeight(groups: List<List<LessonBlock>>, style: RowStyle, expands: Boolean): Float =
        groups.sumOf { group -> group.sumOf { heights.min(day, it, style, expands).toDouble() } + 2.0 * (group.size - 1) }.toFloat() +
            5f * (groups.size - 1).coerceAtLeast(0)

    // Le varianti in ordine, come su iOS: più lezioni, poi stile comodo, poi colonne pari.
    var chosen: Variant? = null
    search@ for (count in max(1, most) downTo 1) {
        for ((style, expands) in listOf(RowStyle.relaxed to true, RowStyle.compact to true, RowStyle.compact to false)) {
            val leadings = if (columns > 1 && count > 1) {
                val half = (count + 1) / 2
                listOf(half, half - 1, half + 1).filter { it in 1 until count }
            } else listOf(count)
            for (leading in leadings) {
                val variant = Variant(shown(count), count, style, expands, lessons - min(count, lessons), leading)
                val needed = if (variant.isSplit) {
                    max(columnHeight(groups(variant.left), style, expands), columnHeight(groups(variant.right), style, expands))
                } else {
                    columnHeight(groups(variant.blocks), style, expands) + if (variant.hidden > 0 && showsHiddenCount) 5 + moreHeight else 0f
                }
                if (needed <= available) {
                    chosen = variant
                    break@search
                }
            }
        }
    }
    val variant = chosen ?: Variant(shown(1), 1, RowStyle.compact, false, lessons - 1, 1)

    if (variant.isSplit) {
        val columnWidth = (width - 8.dp) / 2
        Row(GlanceModifier.fillMaxWidth()) {
            Box(GlanceModifier.defaultWeight()) { ListColumn(day, groups(variant.left), variant, pen, columnWidth, available, heights, narrow = true) }
            Spacer(GlanceModifier.width(8.dp))
            Box(GlanceModifier.defaultWeight()) { ListColumn(day, groups(variant.right), variant, pen, columnWidth, available, heights, narrow = true) }
        }
    } else {
        val more = if (variant.hidden > 0 && showsHiddenCount) pen.text(
            if (variant.hidden == 1) "+1 altra lezione" else "+${variant.hidden} altre lezioni", 11f, width, weight = 600,
        ) else null
        Column(GlanceModifier.fillMaxWidth()) {
            ListColumn(day, groups(variant.blocks), variant, pen, width, available - (more?.let { 5 + it.heightDp } ?: 0f), heights, narrow = narrow)
            if (more != null) {
                Spacer(GlanceModifier.height(5.dp))
                Ink(more, palette.secondaryInk, GlanceModifier.padding(start = 4.dp))
            }
        }
    }
}

private class Variant(val blocks: List<LessonBlock>, val count: Int, val style: RowStyle, val expandsCurrent: Boolean, val hidden: Int, val leading: Int) {
    val isSplit: Boolean get() = leading < count

    /** Si divide prima della lezione numero `leading + 1`: un intervallo proprio lì resta in fondo alla prima colonna. */
    private val split: Int
        get() {
            var seen = 0
            val index = blocks.indexOfFirst { block ->
                if (block.isBreak) false else { seen += 1; seen > leading }
            }
            return if (index < 0) blocks.size else index
        }
    val left: List<LessonBlock> get() = blocks.subList(0, split)
    val right: List<LessonBlock> get() = blocks.subList(split, blocks.size)
}

/** Le lezioni in gruppi: un intervallo, o più di 5 minuti tra una lezione e la successiva, chiudono il gruppo. */
private fun groups(blocks: List<LessonBlock>): List<List<LessonBlock>> {
    val groups = mutableListOf<List<LessonBlock>>()
    var current = mutableListOf<LessonBlock>()
    for (block in blocks) {
        if (block.isBreak) {
            if (current.isNotEmpty()) groups += current
            current = mutableListOf()
            continue
        }
        val previous = current.lastOrNull()
        if (previous != null && block.start > previous.end + 5) {
            groups += current
            current = mutableListOf()
        }
        current += block
    }
    if (current.isNotEmpty()) groups += current
    return groups
}

/** Altezze delle righe (dalle misure dei caratteri), per scegliere quante ne entrano. */
private class RowHeights(pen: Pen) {
    private val start = pen.lineHeight(13f, 650).value
    private val end = pen.lineHeight(11f, 450).value
    private val room = pen.lineHeight(11f).value
    private val detail = pen.lineHeight(11.5f).value
    private val titles = mapOf(13f to pen.lineHeight(13f, 600).value, 14f to pen.lineHeight(14f, 600).value, 15f to pen.lineHeight(15f, 600).value)

    fun expanded(day: TimetableDay, block: LessonBlock, expands: Boolean) = day.isCurrent(block) && expands

    fun min(day: TimetableDay, block: LessonBlock, style: RowStyle, expands: Boolean): Float {
        val current = day.isCurrent(block)
        return if (expanded(day, block, expands)) {
            18 + maxOf(start + end, 30f, maxOf(titles.getValue(15f), 20f) + 1 + detail)
        } else {
            val title = maxOf(titles.getValue(style.title), room, if (current) 20f else 0f, if (block.isTest) 13f else 0f)
            2 * style.padding + maxOf(start, style.bar, title)
        }
    }

    fun max(day: TimetableDay, block: LessonBlock, style: RowStyle, expands: Boolean): Float =
        if (expanded(day, block, expands)) 60f else style.maxHeight
}

/** Una colonna di gruppi: lo spazio che avanza si divide tra le righe, fino a un'altezza comoda. */
@Composable
private fun ListColumn(
    day: TimetableDay, groups: List<List<LessonBlock>>, variant: Variant, pen: Pen, width: Dp, available: Float,
    heights: RowHeights, narrow: Boolean,
) {
    val rows = groups.flatten()
    val mins = rows.map { heights.min(day, it, variant.style, variant.expandsCurrent) }
    val maxs = rows.map { heights.max(day, it, variant.style, variant.expandsCurrent) }
    val sizes = mins.toMutableList()
    var extra = available - (mins.sum() + 2f * rows.size.minus(groups.size) + 5f * (groups.size - 1).coerceAtLeast(0))
    var growing = rows.indices.filter { maxs[it] > mins[it] }
    while (extra > 0.5f && growing.isNotEmpty()) {
        val share = extra / growing.size
        for (i in growing) {
            val add = min(share, maxs[i] - sizes[i])
            sizes[i] += add
            extra -= add
        }
        growing = growing.filter { maxs[it] - sizes[it] > 0.01f }
    }
    var index = 0
    Column(GlanceModifier.fillMaxWidth()) {
        groups.forEachIndexed { g, group ->
            val first = index
            Column(GlanceModifier.fillMaxWidth().padding(top = if (g > 0) 5.dp else 0.dp)) {
                group.forEachIndexed { i, block ->
                    Box(GlanceModifier.fillMaxWidth().padding(top = if (i > 0) 2.dp else 0.dp)) {
                        LessonRow(day, block, variant, pen, width, floor(sizes[first + i]), i, group.size, narrow)
                    }
                }
            }
            index += group.size
        }
    }
}

/**
 * Riga di una lezione come nella lista della scheda Orario: ora, tinta e materia (con l'aula). Quella
 * in corso sta nel contenitore primario, più alta, con "In corso" a destra e sotto fino a quando, l'aula
 * e il docente; quelle finite sono sbiadite. Stretta (colonne del medio): meno spazio attorno all'ora,
 * l'aula solo se entra per intero e niente docente.
 */
@Composable
private fun LessonRow(day: TimetableDay, block: LessonBlock, variant: Variant, pen: Pen, width: Dp, height: Float, index: Int, count: Int, narrow: Boolean) {
    val palette = LocalPalette.current
    val isCurrent = day.isCurrent(block)
    val expanded = isCurrent && variant.expandsCurrent
    val style = variant.style
    // Le lezioni finite sono sbiadite (riga e contenuto al 55% sulla superficie, come l'opacità di iOS).
    val fade = if (day.isPast(block) && !isCurrent) 0.55f else 1f
    val fill: (WidgetRoles) -> Color = if (isCurrent) { r -> r.primaryContainer } else palette.eventBase(block.first.tint)
    fun color(pick: (WidgetRoles) -> Color, amount: Float = 1f): GlanceColor = palette.of { pick(it).over(fill(it), amount).over(it.surface, fade) }
    val foreground: (WidgetRoles) -> Color = if (isCurrent) { r -> r.onPrimaryContainer } else { r -> r.onSurface }
    val secondary: GlanceColor = if (isCurrent) color({ it.onPrimaryContainer }, 0.8f) else color({ it.onSurfaceVariant })
    val lead = if (narrow) 6f else 4f
    val trail = if (narrow) 8f else 10f
    val gap = if (narrow) 6f else 10f
    // Largo quanto l'ora più larga (cifre tabellari), almeno 42 come su iOS (meno nelle colonne del medio).
    val timeWidth = max(if (narrow) 30f else 42f, pen.width("00:00", 13f, 650, tabular = true).value)
    val textWidth = width.value - lead - timeWidth - gap - 4 - gap - trail

    val start = pen.text(TimeOfDay.string(block.start), 13f, timeWidth.dp, weight = 650, tabular = true)
    val end = if (expanded) pen.text(TimeOfDay.string(block.end), 11f, timeWidth.dp, weight = 450, tabular = true) else null
    val titleSize = if (expanded) 15f else style.title
    val testWidth = if (block.isTest) 19f else 0f
    val chipWidth = if (isCurrent) 6 + 16 + pen.width("In corso", 11f, 650).value else 0f
    val titleWidth = pen.width(block.title, titleSize, 600).value
    val roomWidth = if (block.room.isNotEmpty()) pen.width(block.room, 11f).value else 0f
    // Cosa entra nella riga del titolo (come i `ViewThatFits` di iOS).
    var showsChip = isCurrent
    var showsRoom = block.room.isNotEmpty() && !expanded
    if (isCurrent) {
        if (titleWidth + (if (showsRoom) 6 + roomWidth else 0f) + testWidth + chipWidth > textWidth) showsRoom = false
        if (titleWidth + testWidth + chipWidth > textWidth) showsChip = false
    } else if (narrow && showsRoom && titleWidth + 6 + roomWidth + testWidth > textWidth) {
        showsRoom = false
    }
    val titleMax = textWidth - testWidth - (if (showsChip) chipWidth else 0f)
    val title = pen.text(block.title, titleSize, titleMax.dp, weight = 600, minScale = if (narrow) 0.85f else 1f)
    val roomSpace = titleMax - title.widthDp - 6
    val room = if (showsRoom && (narrow || roomSpace >= 24)) pen.text(block.room, 11f, roomSpace.dp) else null
    // Fino a quando, aula e docente; senza spazio prima va via il docente, poi l'aula, poi "alle".
    val detail = if (expanded) {
        val until = TimeOfDay.string(block.end)
        val candidates = listOf(
            listOf("Fino alle $until", block.room, if (narrow) "" else block.teacher), listOf("Fino alle $until", block.room),
            listOf("Fino alle $until"), listOf("Fino $until"),
        ).map { parts -> parts.filter { it.isNotEmpty() }.joinToString(" · ") }.distinct()
        candidates.asSequence().map { pen.text(it, 11.5f, textWidth.dp) }.firstOrNull { it.fits }
            ?: pen.text(candidates.last(), 11.5f, textWidth.dp)
    } else null
    val padding = if (expanded) 9f else style.padding
    val bar = min(if (expanded) 30f else style.bar, height - 2 * padding)

    Row(
        GlanceModifier.fillMaxWidth().height(height.dp)
            .shaped(palette.rowShape(index, count, large = false), color(fill))
            .padding(start = lead.dp, end = trail.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.width(timeWidth.dp), horizontalAlignment = Alignment.End) {
            Ink(start, color(foreground))
            if (end != null) Ink(end, secondary)
        }
        Spacer(GlanceModifier.width(gap.dp))
        Box(GlanceModifier.width(4.dp).height(bar.dp).shaped(R.drawable.widget_pill, color({ block.first.tint.on(it) }))) {}
        Spacer(GlanceModifier.width(gap.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ink(title, color(foreground), description = block.title)
                if (room != null) {
                    Spacer(GlanceModifier.width(6.dp))
                    Ink(room, secondary, description = block.room)
                }
                Spacer(GlanceModifier.defaultWeight())
                if (block.isTest) {
                    Spacer(GlanceModifier.width(6.dp))
                    WidgetIcon("test", 13.dp, if (isCurrent) palette.of(foreground) else color({ it.primary }))
                }
                if (showsChip) {
                    Spacer(GlanceModifier.width(6.dp))
                    Row(
                        GlanceModifier.height(20.dp).shaped(R.drawable.widget_pill, palette.of { it.primary }).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Ink(pen.text("In corso", 11f, 80.dp, weight = 650), palette.of { it.onPrimary }) }
                }
            }
            if (detail != null) {
                Spacer(GlanceModifier.height(1.dp))
                Ink(detail, secondary)
            }
        }
    }
}

// MARK: - Widget "Lezione in corso"

/**
 * La lezione in corso con il tempo che manca (un cronometro del sistema, che va avanti da solo) e
 * l'avanzamento, poi la successiva; senza lezione in corso la prossima. Sul contenitore primario,
 * come la card "Adesso" della scheda Orario.
 */
@Composable
fun NowContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    val day = TimetableDay(snapshot)
    val primary: (WidgetRoles) -> Color = { it.primary }
    val onPrimary: (WidgetRoles) -> Color = { it.onPrimary }
    val ink: (WidgetRoles) -> Color = { it.onPrimaryContainer }
    val base = LocalPalette.current.containerRole { it.primaryContainer }
    when {
        !snapshot.signedIn -> WidgetEmptyState(pen, "timetable", "Apri BCW per accedere", null, width, compact = true, container = primary, onContainer = ink, onRole = onPrimary, base = base)
        !snapshot.hasTimetable -> WidgetEmptyState(pen, "calendarPlus", "Crea il tuo orario", "Tocca per aprire BCW.", width, compact = true, container = primary, onContainer = ink, onRole = onPrimary, base = base)
        day.current != null -> NowLesson(snapshot, day, day.current, true, pen, width, height)
        day.next != null -> NowLesson(snapshot, day, day.next, false, pen, width, height)
        else -> WidgetEmptyState(pen, "sun", "Nessuna lezione", "Niente in orario nei prossimi giorni.", width, compact = true, container = primary, onContainer = ink, onRole = onPrimary, base = base)
    }
}

@Composable
private fun NowLesson(snapshot: WidgetSnapshot, day: TimetableDay, event: Event, isCurrent: Boolean, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val ink: (WidgetRoles) -> Color = { it.onPrimaryContainer }
    val base = palette.containerRole { it.primaryContainer }
    // Largo (solo Android, dove i widget si allargano): a destra le lezioni dopo.
    val wide = width >= 228.dp
    val main = if (wide) ((width.value - 16) * 0.56f).dp else width
    val eyebrowText = when {
        isCurrent -> "Adesso"
        day.isToday -> "Alle ${TimeOfDay.string(event.start)}"
        else -> "Prossima"
    }
    val eyebrow = pen.eyebrow(eyebrowText, 10.5f, main - 36.dp)
    val title = pen.text(event.title, 19f, main, weight = 600, rounded = true, maxLines = 2, minScale = 0.75f)
    val detail = pen.text(
        event.room.ifEmpty { event.teacher.ifEmpty { "${TimeOfDay.string(event.start)}–${TimeOfDay.string(event.end)}" } }, 12f, main,
    )
    val following = day.following
    val followingText = if (wide) null else following.firstOrNull()?.let { pen.text("${TimeOfDay.string(it.start)} ${it.title}", 11f, width - 32.dp, weight = 600) }
    val labelText = when {
        isCurrent -> "ancora"
        day.isToday -> "tra"
        else -> null
    }
    // Tagliata alla linea di base: sta su quella del tempo (vedi `Timer`).
    val label = labelText?.let { pen.text(it, 11.5f, 60.dp, weight = 500, tight = true) }
    val otherDay = if (!day.isToday) pen.text("${day.dayName} alle ${TimeOfDay.string(event.start)}", 13f, main, weight = 650, minScale = 0.8f) else null
    val timerHeight = WidgetArt.systemLineHeight(context, 15f)
    val barHeight = 4f + 1.6f * 2 + 1
    val bottom = when {
        isCurrent -> timerHeight + 4 + barHeight
        day.isToday -> timerHeight
        else -> otherDay!!.heightDp
    }
    // Senza spazio va via prima l'aula, poi la successiva.
    var showsDetail = true
    var showsFollowing = followingText != null
    fun needed() = 30 + 1 + title.heightDp + (if (showsDetail) 1 + detail.heightDp else 0f) + 4 + bottom + (if (showsFollowing) 26f else 0f)
    for ((d, f) in listOf(true to true, false to true, true to false, false to false)) {
        showsDetail = d
        showsFollowing = f && followingText != null
        if (needed() <= height.value) break
    }

    // In tre parti (sopra, spazio, sotto): Glance tiene al massimo dieci figli per contenitore.
    val lesson = @Composable {
        Column(GlanceModifier.fillMaxSize()) {
            Column(GlanceModifier.fillMaxWidth()) {
                Row(GlanceModifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ink(eyebrow, palette.mix(ink, 0.8f, base), description = eyebrowText)
                    Spacer(GlanceModifier.defaultWeight())
                    ShapedIcon(
                        if (isCurrent) "cookie12Sided" else "sunny", 30.dp, palette.mix(ink, 0.12f, base),
                        if (isCurrent) "timetableFill" else "schedule", 15.dp, palette.of(ink),
                    )
                }
                Spacer(GlanceModifier.height(1.dp))
                Ink(title, palette.of(ink), description = event.title)
                if (showsDetail) {
                    Spacer(GlanceModifier.height(1.dp))
                    Ink(detail, palette.mix(ink, 0.85f, base))
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Column(GlanceModifier.fillMaxWidth()) {
                if (isCurrent || day.isToday) {
                    Timer(snapshot, day.day, if (isCurrent) event.end else event.start, label!!, labelText!!, ink)
                    if (isCurrent) {
                        Spacer(GlanceModifier.height(4.dp))
                        val progress = ((snapshot.minute - event.start).toFloat() / (event.end - event.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                        ProgressBar(progress, main, palette.of(ink), palette.mix(ink, 0.2f, base))
                    }
                } else {
                    Ink(otherDay!!, palette.of(ink))
                }
                if (showsFollowing && followingText != null) {
                    Spacer(GlanceModifier.height(6.dp))
                    Row(
                        GlanceModifier.height(20.dp).shaped(R.drawable.widget_pill, palette.mix(ink, 0.08f, base)).padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WidgetIcon("chevronRight", 12.dp, palette.of(ink))
                        Spacer(GlanceModifier.width(4.dp))
                        Ink(followingText, palette.of(ink))
                    }
                }
            }
        }
    }
    if (!wide) {
        lesson()
        return
    }
    Row(GlanceModifier.fillMaxSize()) {
        Box(GlanceModifier.width(main).fillMaxHeight()) { lesson() }
        Spacer(GlanceModifier.width(16.dp))
        Box(GlanceModifier.defaultWeight().fillMaxHeight()) {
            FollowingList(following, day, pen, (width.value - 16 - main.value).dp, height.value, ink, base)
        }
    }
}

/** Le lezioni dopo quella in evidenza, nella colonna destra del widget largo (ora e materia, con la tinta). */
@Composable
private fun FollowingList(following: List<Event>, day: TimetableDay, pen: Pen, width: Dp, height: Float, ink: (WidgetRoles) -> Color, base: (WidgetRoles) -> Color) {
    val palette = LocalPalette.current
    val label = pen.eyebrow("Dopo", 10.5f, width)
    class Line(val event: Event) {
        val time = pen.text(TimeOfDay.string(event.start), 11.5f, 40.dp, weight = 500, tabular = true)
        val title = pen.text(event.title, 13f, (width.value - 3 - 6 - time.widthDp - 6).dp, weight = 600)
        val height = maxOf(14f, time.heightDp, title.heightDp)
    }
    val lines = following.take(6).map { Line(it) }
    val more = { hidden: Int -> pen.text(if (hidden == 1) "+1 altra" else "+$hidden altre", 11f, width, weight = 600) }
    var count = lines.size
    while (count > 0) {
        val used = 30 + 4 + lines.take(count).sumOf { 6.0 + it.height }.toFloat() - 6 + if (count < following.size) 6 + more(following.size - count).heightDp else 0f
        if (used <= height) break
        count -= 1
    }
    Column(GlanceModifier.fillMaxSize()) {
        Row(GlanceModifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Ink(label, palette.mix(ink, 0.8f, base), description = "Dopo")
        }
        Spacer(GlanceModifier.height(4.dp))
        if (lines.isEmpty()) {
            val text = if (day.isToday) "Ultima lezione di oggi" else "Ultima lezione del giorno"
            Ink(pen.text(text, 12f, width, maxLines = 2), palette.mix(ink, 0.85f, base), description = text)
        } else {
            // In una colonna a parte: Glance accetta al massimo dieci figli per contenitore.
            Column(GlanceModifier.fillMaxWidth()) {
                lines.take(count).forEachIndexed { index, line ->
                    Box(GlanceModifier.fillMaxWidth().padding(top = if (index > 0) 6.dp else 0.dp)) {
                        Row(GlanceModifier.fillMaxWidth().height(line.height.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(GlanceModifier.width(3.dp).height(14.dp).shaped(R.drawable.widget_pill, palette.tint(line.event.tint))) {}
                            Spacer(GlanceModifier.width(6.dp))
                            Ink(line.time, palette.mix(ink, 0.8f, base))
                            Spacer(GlanceModifier.width(6.dp))
                            Ink(line.title, palette.of(ink), description = line.event.title)
                        }
                    }
                }
            }
            if (count < following.size) {
                Spacer(GlanceModifier.height(6.dp))
                Ink(more(following.size - count), palette.mix(ink, 0.8f, base))
            }
        }
    }
}

/**
 * Il tempo che manca a `minute` del giorno: un `Chronometer` alla rovescia che il sistema fa andare
 * avanti da solo (come `Text(timerInterval:)` di iOS), nel carattere di sistema, con davanti `label`
 * ("ancora", "tra") disegnata in Google Sans Flex e tagliata alla linea di base. Nello stesso
 * `LinearLayout` (`baselineAlignBottom`) le due linee di base coincidono con qualunque carattere.
 */
@Composable
private fun Timer(snapshot: WidgetSnapshot, day: LocalDate, minute: Int, label: WidgetArt.Drawn, labelText: String, color: (WidgetRoles) -> Color) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val remaining = Duration.between(snapshot.now, day.atStartOfDay().plusMinutes(minute.toLong())).toMillis().coerceAtLeast(0)
    if (LocalFrozen.current) {
        // Anteprima nella scelta dei widget: il tempo fermo, disegnato (il cronometro lì scorrerebbe).
        val text = android.text.format.DateUtils.formatElapsedTime(remaining / 1000)
        val time = Pen(context, palette).text(text, 15f, 120.dp, weight = 700, tabular = true, tight = true)
        Row(verticalAlignment = Alignment.Bottom) {
            Ink(label, palette.of(color), description = labelText)
            Spacer(GlanceModifier.width(4.dp))
            Ink(time, palette.of(color), description = text)
        }
        return
    }
    val views = RemoteViews(context.packageName, R.layout.widget_timer)
    label.bitmap.density = context.resources.displayMetrics.densityDpi
    views.setImageViewBitmap(R.id.widget_timer_label, label.bitmap)
    views.setContentDescription(R.id.widget_timer_label, labelText)
    views.setChronometer(R.id.widget_timer, SystemClock.elapsedRealtime() + remaining, null, true)
    views.setChronometerCountDown(R.id.widget_timer, true)
    val light = color(palette.day).toArgb()
    val dark = color(palette.night).toArgb()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        views.setColorInt(R.id.widget_timer, "setTextColor", light, dark)
        views.setColorInt(R.id.widget_timer_label, "setColorFilter", light, dark)
    } else {
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        views.setTextColor(R.id.widget_timer, if (night) dark else light)
        views.setInt(R.id.widget_timer_label, "setColorFilter", if (night) dark else light)
    }
    AndroidRemoteViews(views)
}

/** La barra di avanzamento di M3 Expressive: l'indicatore ondulato e, dopo lo spazio, la traccia. */
@Composable
private fun ProgressBar(progress: Float, width: Dp, indicator: GlanceColor, track: GlanceColor) {
    val context = LocalContext.current
    val modifier = GlanceModifier.fillMaxWidth().height((4f + 1.6f * 2 + 1).dp)
    Box(GlanceModifier.fillMaxWidth()) {
        Image(ImageProvider(WidgetArt.bar(context, width.value, 4f, progress, track = true)), null, modifier, ContentScale.FillBounds, ColorFilter.tint(track))
        Image(ImageProvider(WidgetArt.bar(context, width.value, 4f, progress, track = false)), null, modifier, ContentScale.FillBounds, ColorFilter.tint(indicator))
    }
}
