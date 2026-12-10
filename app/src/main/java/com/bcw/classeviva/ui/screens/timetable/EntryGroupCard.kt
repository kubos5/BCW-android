package com.bcw.classeviva.ui.screens.timetable

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.data.timetable.DayContent
import com.bcw.classeviva.data.timetable.EntryBadges
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.mix
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import java.time.LocalDateTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Due o più ore uguali di seguito nella Lista (disegno dell'utente su iOS 4.1): una card sola. A
 * sinistra la colonna degli orari (inizio e fine in evidenza, i passaggi da un'ora all'altra piccoli,
 * ognuno sul suo confine), poi la linea della tinta per tutta l'altezza e a destra materia e
 * dettagli comuni. Ciò che riguarda una sola ora (in corso, verifica, docente o aula diversi, nota,
 * file) sta a destra, a metà della sua fascia; quello della prima ora nell'angolo in alto a destra,
 * come nelle righe singole. Un tocco apre il dettaglio dell'ora toccata, tenendo premuto il menu di
 * quell'ora (su iOS il menu contestuale solleva la card e sceglie l'ora nei sottomenu; su Android
 * l'ora è quella premuta, scritta in cima al menu).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EntryGroupCard(
    entries: List<TimetableEntry>, content: DayContent, now: LocalDateTime, shape: Shape,
    onOpen: (TimetableEntry) -> Unit, onEdit: (TimetableEntry) -> Unit, onSeries: (Int) -> Unit,
) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val store = model.timetable
    val haptics = LocalHapticFeedback.current
    val showsTests = model.preferences.timetableShowsTests
    val draft = content.isDraft
    val count = entries.size
    val tints = entries.map { entryColor(it) }
    val minute = if (Dates.isToday(content.day) && !draft) Dates.minuteOfDay(now) else null
    val ongoing = entries.map { minute != null && minute >= it.start && minute < it.end }
    // Senza "Mostra le verifiche" la lista non segna le verifiche (come le righe singole).
    val badges = entries.map { e -> content.badges[e.id]?.let { if (showsTests) it else it.copy(isTest = false) } }
    // Docente e aula sotto la materia se sono gli stessi in tutte le ore (il gruppo dipende solo dal
    // nome); altrimenti ogni ora ha i suoi nella sua fascia.
    val teacher = entries[0].teacher.takeIf { t -> entries.all { it.teacher == t } }
    val room = entries[0].room.takeIf { r -> entries.all { it.room == r } }
    val barWidth by animateDpAsState(if (draft) 10.dp else 4.dp, Theme.motion.slowSpatialSpec(), label = "groupBar")
    val sameTint = tints.all { it == tints[0] }
    val fill = if (sameTint) SolidColor(tints[0].mix(Theme.scheme.surfaceContainerLow, if (draft) 0.28f else 0.18f))
    else Brush.verticalGradient(*bandStops(tints.map { it.mix(Theme.scheme.surfaceContainerLow, if (draft) 0.28f else 0.18f) }))

    Box(Modifier.fillMaxWidth().clip(shape).background(fill)) {
        Layout(
            content = {
                GroupLine(tints, draft, barWidth)
                // Materia e dettagli comuni (docente, aula, durata del gruppo: "2 ore", "1 h 40 min").
                Column(Modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(entries[0].displayTitle, style = Theme.type.style(16, 600, lineHeight = 22.sp), color = Theme.scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val common = listOfNotNull(teacher, room).filter { it.isNotEmpty() } + TimeOfDay.duration(entries.last().end - entries[0].start)
                    Text(common.joinToString(" · "), style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                for (index in 0..count) {
                    val edge = index == 0 || index == count
                    Text(
                        TimeOfDay.string(if (index < count) entries[index].start else entries[count - 1].end),
                        style = if (edge) Theme.type.numeral(15, 650) else Theme.type.numeral(12, 400),
                        color = if (edge) Theme.scheme.onSurface else Theme.scheme.onSurfaceVariant,
                        maxLines = 1, modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                entries.forEachIndexed { index, entry ->
                    HourDetails(entry, badges[index], ongoing[index], tints[index], showsTeacher = teacher == null, showsRoom = room == null)
                }
                entries.forEachIndexed { index, entry ->
                    var menu by remember { mutableStateOf(false) }
                    val label = accessibilityLabel(entry, badges[index], ongoing[index])
                    Box(
                        Modifier
                            .semantics {
                                contentDescription = label
                                role = Role.Button
                                if (!draft) customActions = listOf(
                                    CustomAccessibilityAction("Modifica") { onEdit(entry); true },
                                    CustomAccessibilityAction("Duplica") { store.duplicate(entry); true },
                                    CustomAccessibilityAction("Colora la giornata…") { onSeries(entry.weekday); true },
                                    CustomAccessibilityAction("Elimina") { deleteEntryDialog(ui, store, entry); true },
                                )
                            }
                            .combinedClickable(
                                onClick = { onOpen(entry) },
                                onLongClick = if (draft) null else ({ haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }),
                            ),
                    ) {
                        EntryMenu(menu, { menu = false }, entry, onEdit, onSeries, header = entry.timeRange)
                    }
                }
            },
        ) { measurables, constraints -> measureGroup(measurables, constraints, count, barWidth) }
    }
}

/** Misure della card di un gruppo, come `EntryGroupLayout` di iOS (colonne di `BlockCard`). */
private object GroupMetrics {
    val padding = 12.dp
    val timeWidth = 46.dp
    val trailing = 14.dp
    val minBand = 52.dp
}

/**
 * Disposizione della card: le ore dividono l'altezza in fasce uguali (almeno 52 dp, di più se il
 * titolo o le parti di un'ora non ci stanno). L'inizio sta in cima come nelle righe singole, la fine
 * in fondo, i passaggi da un'ora all'altra centrati sul confine tra due fasce. Il titolo prende tutta
 * la larghezza tranne lo spazio delle parti alla sua altezza (una verifica nella seconda ora non deve
 * mandare a capo la materia). Figli, in quest'ordine: linea, titolo, orari (ore + 1), parti delle ore,
 * fasce da toccare.
 */
private fun androidx.compose.ui.layout.MeasureScope.measureGroup(
    measurables: List<Measurable>, constraints: Constraints, n: Int, barWidth: Dp,
): androidx.compose.ui.layout.MeasureResult {
    val width = constraints.maxWidth
    val pad = GroupMetrics.padding.toPx()
    val barX = pad + GroupMetrics.timeWidth.toPx() + pad
    val bar = barWidth.toPx()
    val contentX = barX + bar + pad
    val contentRight = width - GroupMetrics.trailing.toPx()
    val contentWidth = max(0f, contentRight - contentX)
    val line = measurables[0]
    val title = measurables[1]
    val labels = measurables.subList(2, n + 3).map { it.measure(Constraints()) }
    // Le parti delle ore occupano al massimo poco meno di metà riga (un'aula lunga si tronca).
    val parts = measurables.subList(n + 3, 2 * n + 3).map { it.measure(Constraints(maxWidth = (contentWidth * 0.45f).roundToInt().coerceAtLeast(0))) }
    val bands = measurables.subList(2 * n + 3, 3 * n + 3)
    // Fasce uguali, abbastanza alte perché le parti di due ore vicine non si tocchino.
    var minBand = GroupMetrics.minBand.toPx()
    for (p in parts) if (p.height > 0) minBand = max(minBand, p.height + 26.dp.toPx())

    class Geometry(val total: Float, val band: Float, val centers: List<Float>)
    fun geometry(titleHeight: Float): Geometry {
        val total = max(n * minBand, titleHeight + 2 * pad)
        val band = total / n
        val centers = labels.mapIndexed { index, p ->
            when (index) {
                0 -> pad + 1.dp.toPx() + p.height / 2f
                n -> total - pad - 1.dp.toPx() - p.height / 2f
                else -> index * band
            }
        }
        return Geometry(total, band, centers)
    }
    // Le parti della prima ora nell'angolo in alto a destra (richiesta dell'utente su iOS: a metà fascia
    // la "Verifica" della prima ora sembrava troppo in basso), le altre a metà della loro fascia.
    fun partTop(index: Int, g: Geometry): Float {
        val h = parts[index].height
        val center = if (index == 0) pad + h / 2f else (g.centers[index] + g.centers[index + 1]) / 2f
        return center - h / 2f
    }
    fun besideTitle(titleHeight: Float, g: Geometry): Int =
        (0 until n).filter { parts[it].height > 0 && partTop(it, g) < pad + titleHeight + 4.dp.toPx() }.maxOfOrNull { parts[it].width } ?: 0

    // Stretto, il titolo può diventare più alto e arrivare alle parti dell'ora dopo: un secondo giro le conta.
    var titleWidth = contentWidth.roundToInt()
    var titleHeight = title.minIntrinsicHeight(titleWidth).toFloat()
    var g = geometry(titleHeight)
    var beside = 0
    repeat(2) {
        val next = max(beside, besideTitle(titleHeight, g))
        if (next <= beside) return@repeat
        beside = next
        titleWidth = max(0, (contentWidth - beside - 8.dp.toPx()).roundToInt())
        titleHeight = title.minIntrinsicHeight(titleWidth).toFloat()
        g = geometry(titleHeight)
    }
    val total = g.total.roundToInt()
    val titlePlaceable = title.measure(Constraints(minWidth = titleWidth, maxWidth = titleWidth))
    val linePlaceable = line.measure(Constraints.fixed(bar.roundToInt().coerceAtLeast(1), max(0, (g.total - 2 * pad).roundToInt())))
    val bandPlaceables = bands.mapIndexed { index, m ->
        val top = (index * g.band).roundToInt()
        val bottom = ((index + 1) * g.band).roundToInt()
        m.measure(Constraints.fixed(width, max(0, bottom - top)))
    }
    return layout(width, total) {
        linePlaceable.place(barX.roundToInt(), pad.roundToInt())
        titlePlaceable.place(contentX.roundToInt(), pad.roundToInt())
        val timeRight = pad + GroupMetrics.timeWidth.toPx()
        labels.forEachIndexed { index, p -> p.place((timeRight - p.width).roundToInt(), (g.centers[index] - p.height / 2f).roundToInt()) }
        parts.forEachIndexed { index, p -> p.place((contentRight - p.width).roundToInt(), partTop(index, g).roundToInt()) }
        bandPlaceables.forEachIndexed { index, p -> p.place(0, (index * g.band).roundToInt()) }
    }
}

/** Colori a fasce uguali, senza sfumatura tra l'una e l'altra. */
private fun bandStops(colors: List<Color>): Array<Pair<Float, Color>> {
    val n = colors.size.toFloat()
    return colors.flatMapIndexed { index, c -> listOf(index / n to c, (index + 1) / n to c) }.toTypedArray()
}

/**
 * Linea della tinta per tutta l'altezza (in anteprima un'onda). Se le ore hanno tinte diverse
 * (palette su una serie) ogni fascia ha la sua: la linea comincia e finisce a 12 dp dai bordi della
 * card, quindi i confini delle fasce si spostano di conseguenza.
 */
@Composable
private fun GroupLine(tints: List<Color>, draft: Boolean, barWidth: Dp) {
    Canvas(Modifier.clearAndSetSemantics { }) {
        val pad = GroupMetrics.padding.toPx()
        val brush = if (tints.all { it == tints[0] }) SolidColor(tints[0]) else {
            val band = (size.height + 2 * pad) / tints.size
            Brush.verticalGradient(
                *tints.flatMapIndexed { index, c ->
                    val from = ((index * band - pad) / size.height).coerceIn(0f, 1f)
                    val to = (((index + 1) * band - pad) / size.height).coerceIn(0f, 1f)
                    listOf(from to c, to to c)
                }.toTypedArray(),
                startY = 0f, endY = size.height,
            )
        }
        if (!draft) {
            drawRoundRect(brush, cornerRadius = CornerRadius(2.dp.toPx()))
            return@Canvas
        }
        // L'onda della bozza, come la barretta ondulata delle righe singole.
        val path = Path()
        val amp = min(size.width / 2 - 1.5.dp.toPx(), 2.5.dp.toPx() * barWidth.toPx() / 10.dp.toPx())
        val wave = 12.dp.toPx()
        var y = 0f
        path.moveTo(size.width / 2, 0f)
        while (y <= size.height) {
            path.lineTo(size.width / 2 + amp * sin(2 * Math.PI * y / wave).toFloat(), y)
            y += 1.5f
        }
        drawPath(path, brush, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Ciò che riguarda una sola ora, allineato a destra (vuoto se non c'è nulla). */
@Composable
private fun HourDetails(entry: TimetableEntry, badges: EntryBadges?, ongoing: Boolean, tint: Color, showsTeacher: Boolean, showsRoom: Boolean) {
    val details = listOf(if (showsTeacher) entry.teacher else "", if (showsRoom) entry.room else "").filter { it.isNotEmpty() }
    val hasBadges = badges != null && (badges.hasNote || badges.attachmentCount > 0)
    if (!ongoing && badges?.isTest != true && details.isEmpty() && !hasBadges) {
        // Nessuna parte: misura zero, la fascia resta libera per il titolo.
        Box(Modifier.clearAndSetSemantics { })
        return
    }
    Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (ongoing) Pill("In corso", color = tint, filled = true, bold = true)
        if (badges?.isTest == true) Pill("Verifica", bold = true)
        // Docente o aula che cambiano da un'ora all'altra.
        if (details.isNotEmpty()) Text(details.joinToString(" · "), style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hasBadges) {
            val c = Theme.scheme.onSurfaceVariant
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (badges!!.hasNote) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon("note", size = 14.dp, tint = c); Text("Nota", style = Theme.type.style(12), color = c)
                }
                if (badges.attachmentCount > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon("paperclip", size = 14.dp, tint = c); Text(badges.attachmentCount.toString(), style = Theme.type.numeral(12, 400), color = c)
                }
            }
        }
    }
}

private fun accessibilityLabel(entry: TimetableEntry, badges: EntryBadges?, ongoing: Boolean): String {
    val parts = mutableListOf(entry.displayTitle, "dalle ${TimeOfDay.string(entry.start)} alle ${TimeOfDay.string(entry.end)}")
    parts += listOf(entry.teacher, entry.room).filter { it.isNotEmpty() }
    if (ongoing) parts += "In corso"
    if (badges?.isTest == true) parts += "Verifica"
    if (badges?.hasNote == true) parts += "Nota"
    val files = badges?.attachmentCount ?: 0
    if (files > 0) parts += if (files == 1) "1 file" else "$files file"
    return parts.joinToString(", ")
}
