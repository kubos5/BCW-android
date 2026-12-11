package com.bcw.classeviva.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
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
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.time.LocalDate
import kotlin.math.max

private typealias Item = WidgetSnapshot.AgendaItem

/** Un giorno dell'agenda con i suoi elementi (le verifiche prima, come nella Dashboard). */
class AgendaDay(val day: LocalDate, val items: List<Item>) {
    val hasTest: Boolean get() = items.any { it.kind == AgendaKind.test }

    companion object {
        fun of(snapshot: WidgetSnapshot): List<AgendaDay> = snapshot.agenda
            .filter { !it.day.isBefore(snapshot.today) }
            .groupBy { it.day }
            .toSortedMap()
            .map { (day, items) -> AgendaDay(day, items.sortedWith(compareBy<Item>({ if (it.kind == AgendaKind.test) 0 else 1 }, { it.begin }))) }
    }
}

// MARK: - Widget "Compiti e verifiche"

/**
 * I prossimi compiti, verifiche ed eventi raggruppati per giorno, come "Nei prossimi giorni" della
 * Dashboard. Medio: righe di una riga con il giorno a sinistra. Grande: la data in un riquadro e gli
 * elementi in una lista segmentata.
 */
@Composable
fun AgendaContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    if (!snapshot.signedIn) {
        WidgetEmptyState(pen, "checklist", "Apri BCW per accedere", "Compiti e verifiche compariranno qui dopo l'accesso.", width)
        return
    }
    val days = AgendaDay.of(snapshot)
    val medium = height < 268.dp
    val gap = if (medium) 8f else 12f
    Column(GlanceModifier.fillMaxSize()) {
        val header = AgendaHeader(days, pen, width)
        Spacer(GlanceModifier.height(gap.dp))
        val available = height.value - header - gap
        when {
            days.isEmpty() -> AgendaEmpty(pen, width)
            medium -> CompactList(days, snapshot.today, pen, width, available)
            else -> DayList(days, snapshot.today, pen, width, available)
        }
    }
}

/** Icona, "Compiti e verifiche" e i chip dei conteggi; il titolo resta intero, prima vanno via i chip. */
@Composable
private fun AgendaHeader(days: List<AgendaDay>, pen: Pen, width: Dp): Float {
    val palette = LocalPalette.current
    val items = days.flatMap { it.items }
    val tests = items.count { it.kind == AgendaKind.test }
    val homework = items.count { it.kind == AgendaKind.homework && !it.isDone }
    val title = pen.text("Compiti e verifiche", 14f, width - 22.dp, weight = 650, minScale = 0.85f)
    val testText = if (tests == 1) "1 verifica" else "$tests verifiche"
    val homeworkText = if (homework == 1) "1 compito" else "$homework compiti"
    val room = width.value - 22 - title.widthDp - 4
    fun chips(t: Int, h: Int) = (if (t > 0) 6 + chipWidth(pen, testText, true).value else 0f) + (if (h > 0) 6 + chipWidth(pen, homeworkText, true).value else 0f)
    val (shownTests, shownHomework) = listOf(tests to homework, tests to (if (tests > 0) 0 else homework), 0 to 0)
        .first { (t, h) -> chips(t, h) <= room || (t == 0 && h == 0) }
    Row(GlanceModifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
        WidgetIcon("checklist", 16.dp, palette.accent)
        Spacer(GlanceModifier.width(6.dp))
        Ink(title, palette.ink, description = "Compiti e verifiche")
        Spacer(GlanceModifier.defaultWeight())
        if (shownTests > 0) {
            Spacer(GlanceModifier.width(6.dp))
            WidgetChip(pen, testText, "test", palette.of { it.tertiaryContainer }, palette.of { it.onTertiaryContainer })
        }
        if (shownHomework > 0) {
            Spacer(GlanceModifier.width(6.dp))
            WidgetChip(pen, homeworkText, "book", palette.of { it.secondaryContainer }, palette.of { it.onSecondaryContainer })
        }
    }
    return 22f
}

@Composable
private fun AgendaEmpty(pen: Pen, width: Dp) {
    val palette = LocalPalette.current
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapedIcon("cookie9Sided", 44.dp, palette.of { it.good.container }, "checkCircleFill", 22.dp, palette.of { it.good.onContainer })
            Spacer(GlanceModifier.width(12.dp))
            Column {
                Ink(pen.text("Niente in programma", 16f, width - 56.dp, weight = 600, rounded = true), palette.ink)
                Spacer(GlanceModifier.height(2.dp))
                Ink(
                    pen.text("Nessun compito o verifica nei prossimi ${WidgetSnapshot.AGENDA_DAYS} giorni.", 12f, width - 56.dp, maxLines = 2),
                    palette.secondaryInk,
                )
            }
        }
    }
}

/** Icona di un elemento: cerchio della materia per i compiti (con il segno se fatti), verifica, calendario. */
@Composable
private fun ItemIcon(item: Item, size: Dp) {
    val palette = LocalPalette.current
    val name = when (item.kind) {
        AgendaKind.homework -> if (item.isDone) "checkCircleFill" else "circle"
        AgendaKind.test -> "test"
        AgendaKind.event -> "calendar"
    }
    WidgetIcon(name, size, if (item.isDone) palette.secondaryInk else palette.tint(item.tint))
}

// MARK: Medio

private class AgendaLine(val day: LocalDate, val item: Item, val isFirst: Boolean, val hasTest: Boolean)

/** Medio: righe di una riga, con il giorno a sinistra (solo sulla prima riga del giorno, in evidenza se c'è una verifica). */
@Composable
private fun CompactList(days: List<AgendaDay>, today: LocalDate, pen: Pen, width: Dp, available: Float) {
    val palette = LocalPalette.current
    val lines = days.flatMap { day -> day.items.mapIndexed { index, item -> AgendaLine(day.day, item, index == 0, day.hasTest) } }
    val dayWidth = 50f
    val textRoom = width.value - dayWidth - 8 - 14 - 6
    class Prepared(val line: AgendaLine) {
        val label = if (line.isFirst) pen.text(WidgetDates.relativeShort(line.day, today), 11.5f, dayWidth.dp, weight = 700, minScale = 0.8f) else null
        val title = pen.text(line.item.title, 12.5f, textRoom.dp, weight = 650)
        val text = (textRoom - title.widthDp - 6).takeIf { it >= 20 }?.let {
            pen.text(line.item.text.ifEmpty { "Nessuna descrizione" }, 12f, it.dp, strike = line.item.isDone)
        }
        val height = maxOf(label?.heightDp ?: 0f, 14f, title.heightDp, text?.heightDp ?: 0f)
    }
    val prepared = lines.take(9).map { Prepared(it) }
    val more = { hidden: Int -> pen.text("+$hidden dopo", 11f, width - 58.dp, weight = 600) }
    fun spacing(index: Int) = if (index == 0) 0f else if (prepared[index].line.isFirst) 7f else 3f
    var count = 1
    for (n in prepared.size downTo 1) {
        val used = (0 until n).sumOf { (spacing(it) + prepared[it].height).toDouble() } + if (n < lines.size) 4 + more(lines.size - n).heightDp else 0f
        if (used <= available) {
            count = n
            break
        }
    }
    Column(GlanceModifier.fillMaxWidth()) {
        prepared.take(count).forEachIndexed { index, p ->
            Box(GlanceModifier.fillMaxWidth().padding(top = spacing(index).dp)) {
                Row(GlanceModifier.fillMaxWidth().height(p.height.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.width(dayWidth.dp)) {
                        if (p.label != null) Ink(p.label, if (p.line.hasTest) palette.accent else palette.secondaryInk)
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    ItemIcon(p.line.item, 14.dp)
                    Spacer(GlanceModifier.width(6.dp))
                    Ink(p.title, if (p.line.item.isDone) palette.secondaryInk else palette.ink, description = p.line.item.title)
                    if (p.text != null) {
                        Spacer(GlanceModifier.width(6.dp))
                        Ink(p.text, palette.secondaryInk)
                    }
                }
            }
        }
        if (count < lines.size) {
            Ink(more(lines.size - count), palette.secondaryInk, GlanceModifier.padding(start = (dayWidth + 8).dp, top = 4.dp))
        }
    }
}

// MARK: Grande

/** Grande: per ogni giorno la data in un riquadro (in evidenza se c'è una verifica) e gli elementi in una lista segmentata. */
@Composable
private fun DayList(days: List<AgendaDay>, today: LocalDate, pen: Pen, width: Dp, available: Float) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val total = days.sumOf { it.items.size }
    val rowWidth = width.value - 42 - 10
    val textWidth = rowWidth - 20 - 23
    class DayRow(val item: Item, lines: Int) {
        val time = if (item.kind != AgendaKind.homework && !item.isFullDay) pen.text(Fmt.time(item.begin), 10.5f, 40.dp, weight = 500, tabular = true) else null
        val eyebrow = if (item.kind == AgendaKind.test) pen.eyebrow("Verifica", 9.5f, 80.dp) else null
        val title = pen.text(item.title, 12.5f, (textWidth - (eyebrow?.let { 6 + it.widthDp } ?: 0f) - (time?.let { 6 + it.widthDp } ?: 0f)).dp, weight = 650)
        val text = pen.text(item.text.ifEmpty { "Nessuna descrizione" }, 12f, textWidth.dp, maxLines = lines, strike = item.isDone)
        val titleLine = maxOf(title.heightDp, eyebrow?.heightDp ?: 0f, time?.heightDp ?: 0f)
        val height = 7 + max(16f, titleLine + 1 + text.heightDp) + 7
    }
    // Prima con il testo su due righe, poi su una, togliendo via via gli ultimi elementi.
    val prepared = mapOf(2 to days.map { d -> d.items.take(9).map { DayRow(it, 2) } }, 1 to days.map { d -> d.items.take(9).map { DayRow(it, 1) } })
    val more = { hidden: Int -> pen.text("+$hidden dopo", 11f, width - 52.dp, weight = 600) }
    fun layout(limit: Int, lines: Int): List<Pair<AgendaDay, List<DayRow>>> {
        var remaining = limit
        val shown = mutableListOf<Pair<AgendaDay, List<DayRow>>>()
        days.forEachIndexed { index, day ->
            if (remaining <= 0 || shown.size >= 9) return@forEachIndexed
            val rows = prepared.getValue(lines)[index].take(remaining)
            remaining -= rows.size
            shown += day to rows
        }
        return shown
    }
    fun heightOf(shown: List<Pair<AgendaDay, List<DayRow>>>, limit: Int): Float =
        shown.sumOf { (_, rows) -> max(46f, rows.sumOf { it.height.toDouble() }.toFloat() + 2f * (rows.size - 1)).toDouble() }.toFloat() +
            8f * (shown.size - 1) + if (limit < total) 8 + more(total - limit).heightDp else 0f
    var chosen = layout(1, 1)
    var limit = 1
    search@ for (lines in listOf(2, 1)) {
        for (n in total downTo 1) {
            val shown = layout(n, lines)
            val count = shown.sumOf { it.second.size }
            if (heightOf(shown, count) <= available) {
                chosen = shown
                limit = count
                break@search
            }
        }
    }
    Column(GlanceModifier.fillMaxWidth()) {
        chosen.forEachIndexed { index, (day, rows) ->
            Row(GlanceModifier.fillMaxWidth().padding(top = if (index > 0) 8.dp else 0.dp)) {
                DateBadge(day, today, pen, GlanceModifier.clickable(Widgets.open(context, "bcw://dashboard?giorno=${Dates.dayKey(day.day)}")))
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    rows.forEachIndexed { i, row ->
                        Box(GlanceModifier.fillMaxWidth().padding(top = if (i > 0) 2.dp else 0.dp)) {
                            AgendaRow(row.item, row.time, row.eyebrow, row.title, row.text, row.height, i, rows.size)
                        }
                    }
                }
            }
        }
        if (limit < total) {
            Ink(more(total - limit), palette.secondaryInk, GlanceModifier.padding(start = 52.dp, top = 8.dp))
        }
    }
}

/** Come `DateBadge` nell'app: giorno della settimana e numero. */
@Composable
private fun DateBadge(day: AgendaDay, today: LocalDate, pen: Pen, modifier: GlanceModifier) {
    val palette = LocalPalette.current
    val highlighted = day.hasTest
    val container = if (highlighted) palette.of { it.tertiaryContainer } else palette.card
    val ink = if (highlighted) palette.of { it.onTertiaryContainer } else palette.ink
    Column(
        modifier.size(42.dp, 46.dp).shaped(palette.largeShape, container),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val label = if (day.day == today) "Oggi" else Fmt.weekdayShort(day.day)
        Ink(pen.text(label, 10.5f, 40.dp, weight = 650), if (highlighted) ink else palette.secondaryInk)
        Ink(pen.text("${day.day.dayOfMonth}", 19f, 40.dp, weight = 650, rounded = true, tabular = true), ink)
    }
}

@Composable
private fun AgendaRow(
    item: Item, time: WidgetArt.Drawn?, eyebrow: WidgetArt.Drawn?, title: WidgetArt.Drawn, text: WidgetArt.Drawn,
    height: Float, index: Int, count: Int,
) {
    val palette = LocalPalette.current
    Row(
        GlanceModifier.fillMaxWidth().height(height.dp).shaped(palette.rowShape(index, count, large = true), palette.card)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Box(GlanceModifier.padding(top = 1.dp)) { ItemIcon(item, 15.dp) }
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Ink(title, if (item.isDone) palette.secondaryInk else palette.tint(item.tint), description = item.title)
                if (eyebrow != null) {
                    Spacer(GlanceModifier.width(6.dp))
                    Ink(eyebrow, palette.accent, description = "Verifica")
                }
                Spacer(GlanceModifier.defaultWeight())
                if (time != null) Ink(time, palette.secondaryInk)
            }
            Spacer(GlanceModifier.height(1.dp))
            Ink(text, if (item.isDone) palette.secondaryInk else palette.ink, description = item.text)
        }
    }
}

// MARK: - Widget "Prossima verifica"

/** La prossima verifica da oggi in poi. */
fun nextTest(snapshot: WidgetSnapshot): Item? =
    snapshot.agenda.filter { it.kind == AgendaKind.test && !it.day.isBefore(snapshot.today) }.minByOrNull { it.begin }

/**
 * La prossima verifica, nel contenitore terziario: in alto il conto alla rovescia in un chip ("Oggi",
 * "Domani", "Tra 5 giorni") e il giorno del mese in un biscotto di M3 Expressive, sotto materia,
 * descrizione e giorno della settimana con l'ora.
 */
@Composable
fun NextTestContent(snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    val palette = LocalPalette.current
    val ink: (WidgetRoles) -> Color = { it.onTertiaryContainer }
    val base = palette.containerRole { it.tertiaryContainer }
    val test = nextTest(snapshot)
    when {
        !snapshot.signedIn -> WidgetEmptyState(
            pen, "test", "Apri BCW per accedere", null, width, compact = true,
            container = { it.tertiary }, onContainer = ink, onRole = { it.onTertiary }, base = base,
        )
        test == null -> Column(GlanceModifier.fillMaxSize()) {
            ShapedIcon("cookie9Sided", 44.dp, palette.of { it.tertiary }, "checkSealFill", 22.dp, palette.of { it.onTertiary })
            Spacer(GlanceModifier.defaultWeight())
            Ink(pen.text("Nessuna verifica", 17f, width, weight = 600, rounded = true, minScale = 0.85f), palette.of(ink))
            Spacer(GlanceModifier.height(6.dp))
            Ink(
                pen.text("Nei prossimi ${WidgetSnapshot.AGENDA_DAYS} giorni non ci sono verifiche in agenda.", 12f, width, maxLines = 3, minScale = 0.85f),
                palette.mix(ink, 0.85f, base),
            )
        }
        else -> {
            val days = WidgetDates.offset(test.day, snapshot.today)
            val full = when (days) {
                0 -> "Oggi"
                1 -> "Domani"
                else -> "Tra $days giorni"
            }
            val short = if (days > 1) "$days giorni" else full
            // Il chip si allarga con il testo; se non entra, la forma corta.
            val chipRoom = width - 46.dp - 6.dp
            val countdown = if (chipWidth(pen, full, false) <= chipRoom) full else short
            val weekday = Fmt.weekdayLong(test.day).let { if (test.isFullDay) it else "$it · ${Fmt.time(test.begin)}" }
            Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Column {
                        Spacer(GlanceModifier.height(2.dp))
                        Ink(pen.eyebrow("Verifica", 10.5f, chipRoom), palette.mix(ink, 0.8f, base))
                        Spacer(GlanceModifier.height(6.dp))
                        WidgetChip(pen, countdown, null, palette.mix(ink, 0.12f, base), palette.of(ink))
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    DateCookie(test, pen)
                }
                Spacer(GlanceModifier.height(4.dp))
                Ink(pen.text(test.title, 18f, width, weight = 600, rounded = true, minScale = 0.7f), palette.of(ink), description = test.title)
                Spacer(GlanceModifier.height(1.dp))
                Ink(pen.text(test.text.ifEmpty { "Verifica" }, 12f, width, maxLines = if (height >= 200.dp) 4 else 2), palette.mix(ink, 0.9f, base))
                Spacer(GlanceModifier.defaultWeight())
                Ink(pen.text(weekday, 11f, width, weight = 650, minScale = 0.85f), palette.mix(ink, 0.8f, base), description = weekday)
            }
        }
    }
}

/** Il giorno del mese ("26") e il mese abbreviato ("ott") in un biscotto pieno nel terziario. */
@Composable
private fun DateCookie(test: Item, pen: Pen) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    Box(GlanceModifier.size(46.dp), contentAlignment = Alignment.Center) {
        androidx.glance.Image(
            provider = androidx.glance.ImageProvider(WidgetArt.shape(context, "cookie9Sided", 46f)), contentDescription = Fmt.longDay(test.day),
            colorFilter = androidx.glance.ColorFilter.tint(palette.of { it.tertiary }), modifier = GlanceModifier.size(46.dp),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Ink(pen.text("${test.day.dayOfMonth}", 19f, 36.dp, weight = 750, rounded = true, tabular = true, tight = true), palette.of { it.onTertiary })
            Spacer(GlanceModifier.height(2.dp))
            Ink(pen.text(Fmt.monthShort(test.day), 9f, 36.dp, weight = 700, minScale = 0.7f, tight = true), palette.of { it.onTertiary })
        }
    }
}
