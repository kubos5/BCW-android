package com.bcw.classeviva.ui.screens.timetable

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.timetable.Alignment as TTAlignment
import com.bcw.classeviva.data.timetable.BreakRule
import com.bcw.classeviva.data.timetable.GenerationSettings
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.data.timetable.TimetableStore
import com.bcw.classeviva.ui.components.AutoShrinkText
import com.bcw.classeviva.ui.components.BCWFilterChip
import com.bcw.classeviva.ui.components.BCWMenu
import com.bcw.classeviva.ui.components.ChipFlow
import com.bcw.classeviva.ui.components.Collapsible
import com.bcw.classeviva.ui.components.MenuItem
import com.bcw.classeviva.ui.components.Stepper
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.newUUID
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Le impostazioni della generazione, nel foglio e nell'introduzione (disposizione della 4.2, richiesta dell'utente: non più
 * un elenco di opzioni una sotto l'altra). Prima, in grande, le due cose che servono sempre: quando comincia la prima ora e
 * quanto dura. Attaccata sotto c'è la giornata che ne esce, dove si toccano i passaggi tra le ore per mettere gli
 * intervalli. Il resto, che va quasi sempre bene com'è, sta in una frase con le scelte da toccare.
 */
@Composable
fun GenerationFields(g: GenerationSettings, onChange: (GenerationSettings) -> Unit) {
    val store = LocalModel.current.timetable
    val r = Theme.radii
    // Gli spazi stanno nelle parti che si aprono e si chiudono, mai in uno `spacedBy` attorno: lì lo spazio di una parte chiusa
    // resta fino alla fine dell'animazione e poi sparisce di colpo, e il foglio fa uno scatto.
    Column {
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            var picking by remember { mutableStateOf(false) }
            BigTile(
                "Prima ora", TimeOfDay.string(g.firstHourStart), null, RoundedCornerShape(topStart = r.xl, topEnd = r.xs, bottomStart = r.xs, bottomEnd = r.xs),
                Theme.scheme.primaryContainer, Theme.scheme.onPrimaryContainer, Modifier.weight(1f).fillMaxHeight(), onClick = { picking = true },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon("schedule", size = 18.dp, tint = Theme.scheme.onPrimaryContainer)
                    Text("Cambia", style = Theme.type.style(14, 600), color = Theme.scheme.onPrimaryContainer)
                }
            }
            BigTile(
                "Durata di un'ora", g.hourLength.toString(), "min", RoundedCornerShape(topStart = r.xs, topEnd = r.xl, bottomStart = r.xs, bottomEnd = r.xs),
                Theme.scheme.secondaryContainer, Theme.scheme.onSecondaryContainer, Modifier.weight(1f).fillMaxHeight(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TileButton("minus", "5 minuti in meno", g.hourLength > 30) { onChange(g.copy(hourLength = maxOf(30, g.hourLength - 5))) }
                    TileButton("plus", "5 minuti in più", g.hourLength < 120) { onChange(g.copy(hourLength = minOf(120, g.hourLength + 5))) }
                }
            }
            if (picking) TimeDialog(g.firstHourStart, "Inizio della prima ora", onDismiss = { picking = false }) { onChange(g.copy(firstHourStart = it)); picking = false }
        }
        Spacer(Modifier.height(2.dp))
        SchoolDay(g, onChange)
        Collapsible(leavesAlignment(store, g)) {
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon("alignFree", size = 20.dp, tint = Theme.scheme.onSurfaceVariant)
                Text("BCW tiene questi orari esatti: applicando la bozza l'orario passerà all'allineamento libero.", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(20.dp))
        GenerationSentence(g, onChange)
    }
}

/** Con ore fuori dalle mezz'ore, applicando la bozza, l'orario passa all'allineamento libero. */
private fun leavesAlignment(store: TimetableStore, g: GenerationSettings): Boolean =
    store.alignment == TTAlignment.automatic && !(g.firstHourStart % 30 == 0 && (g.hourLength == 30 || g.hourLength == 60))

/** Un numero grande con il suo comando: le due domande principali. */
@Composable
private fun BigTile(
    label: String, value: String, unit: String?, shape: RoundedCornerShape, color: Color, ink: Color, modifier: Modifier, onClick: (() -> Unit)? = null, control: @Composable () -> Unit,
) {
    Column(
        modifier.clip(shape).background(color).then(if (onClick != null) Modifier.clickable(onClickLabel = "Cambia", onClick = onClick) else Modifier).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = Theme.type.style(14, 600), color = ink)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AutoShrinkText(value, Theme.type.numeral(44, 600), ink, modifier = Modifier.weight(1f, fill = false))
            if (unit != null) Text(unit, style = Theme.type.style(16, 600), color = ink, modifier = Modifier.padding(bottom = 8.dp))
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.heightIn(min = 40.dp), contentAlignment = Alignment.CenterStart) { control() }
    }
}

@Composable
private fun TileButton(icon: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    FilledTonalIconButton(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onClick() }, enabled = enabled, modifier = Modifier.size(width = 52.dp, height = 40.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = Theme.scheme.surface.copy(alpha = 0.6f), contentColor = Theme.scheme.onSecondaryContainer),
    ) { Icon(icon, size = 20.dp, contentDescription = description) }
}

// MARK: - La giornata

/** Quante ore si disegnano: quelle che la scuola ha davvero, se si sa. */
private const val USUAL_HOURS = 6

/**
 * La giornata di scuola com'è con quelle ore: un blocco per ora con gli orari sotto. Un tocco sul passaggio tra due ore ci
 * mette un intervallo; toccandone uno, sulla giornata o nella sua etichetta, si cambia o si toglie.
 */
@Composable
private fun SchoolDay(g: GenerationSettings, onChange: (GenerationSettings) -> Unit) {
    val model = LocalModel.current
    val haptics = LocalHapticFeedback.current
    val r = Theme.radii
    val hours = remember(model.lessonsByDay.size) {
        (model.lessonsByDay.values.asSequence().flatten().maxOfOrNull { it.hour } ?: USUAL_HOURS).coerceIn(USUAL_HOURS - 1, 8)
    }
    val breaks = g.breaks.sortedBy { it.start }
    var selected by remember { mutableStateOf<String?>(null) }
    fun add(start: Int) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        val rule = BreakRule(newUUID(), start.coerceIn(0, 23 * 60), 10)
        selected = rule.id
        onChange(g.copy(breaks = g.breaks + rule))
    }
    fun update(rule: BreakRule) = onChange(g.copy(breaks = g.breaks.map { if (it.id == rule.id) rule else it }))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = r.xs, topEnd = r.xs, bottomStart = r.xl, bottomEnd = r.xl)).background(Theme.scheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 18.dp),
    ) {
        DayStrip(g, hours, selected, onBreak = { selected = if (selected == it) null else it }, onBetween = { hour -> add(g.firstHourStart + g.hourLength * hour - 10) })
        Spacer(Modifier.height(14.dp))
        // Un'etichetta in più può andare a capo: anche la riga nuova si apre con la molla.
        ChipFlow(Modifier.animateContentSize(Theme.motion.defaultSpatialSpec())) {
            for (b in breaks) BCWFilterChip(
                "${TimeOfDay.string(b.start)} · ${b.duration} min", selected == b.id, { selected = if (selected == b.id) null else b.id }, icon = "coffee",
            )
            BCWFilterChip("Aggiungi intervallo", false, {
                val last = breaks.lastOrNull()
                add(if (last != null) last.start + 120 else g.firstHourStart + g.hourLength * 3 - 10)
            }, icon = "plus")
            if (breaks.isEmpty()) Text(
                "o tocca tra due ore", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.heightIn(min = 48.dp).wrapContentHeight(),
            )
        }
        val editing = breaks.firstOrNull { it.id == selected }
        // Mentre si chiude mostra ancora l'ultimo intervallo.
        var shown by remember { mutableStateOf(editing) }
        if (editing != null) shown = editing
        Collapsible(editing != null) {
            shown?.let { b ->
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeField(b.start, { update(b.copy(start = it)) }, title = "Inizio dell'intervallo")
                    Spacer(Modifier.weight(1f))
                    Stepper("${b.duration} min", { update(b.copy(duration = maxOf(5, b.duration - 5))) }, { update(b.copy(duration = minOf(60, b.duration + 5))) },
                        canMinus = b.duration > 5, canPlus = b.duration < 60)
                    IconButton(onClick = { selected = null; onChange(g.copy(breaks = g.breaks.filter { it.id != b.id })) }) {
                        Icon("trash", tint = Theme.scheme.error, contentDescription = "Rimuovi l'intervallo")
                    }
                }
            }
        }
    }
}

@Composable
private fun DayStrip(g: GenerationSettings, hours: Int, selected: String?, onBreak: (String) -> Unit, onBetween: (Int) -> Unit) {
    val total = (g.hourLength * hours).toFloat()
    val r = Theme.radii
    val gap = 2.dp
    val end = g.firstHourStart + g.hourLength * hours
    val description = "$hours ore da ${g.hourLength} minuti, dalle ${TimeOfDay.string(g.firstHourStart)} alle ${TimeOfDay.string(minOf(end, 1440))}"
    val settings by rememberUpdatedState(g)
    val tapBreak by rememberUpdatedState(onBreak)
    val tapBetween by rememberUpdatedState(onBetween)
    // Il margine lascia posto a metà del primo e dell'ultimo orario, centrati sui bordi delle ore.
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 10.dp).clearAndSetSemantics { contentDescription = description }) {
        val width = maxWidth
        fun x(minute: Int): Dp = width * ((minute - g.firstHourStart) / total).coerceIn(0f, 1f)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.fillMaxWidth().height(60.dp).pointerInput(hours) {
                    detectTapGestures { at ->
                        val now = settings
                        val minute = now.firstHourStart + at.x / size.width * now.hourLength * hours
                        val reach = 14.dp.toPx() / size.width * now.hourLength * hours
                        val touched = now.breaks.filter { minute > it.start - reach && minute < it.start + it.duration + reach }.minByOrNull { abs(it.start + it.duration / 2f - minute) }
                        if (touched != null) tapBreak(touched.id)
                        else tapBetween(Math.round((minute - now.firstHourStart) / now.hourLength).coerceIn(1, hours - 1))
                    }
                },
            ) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (hour in 1..hours) {
                        val first = hour == 1
                        val last = hour == hours
                        Box(
                            Modifier.weight(1f).fillMaxHeight()
                                .clip(RoundedCornerShape(topStart = if (first) r.l else r.xs, bottomStart = if (first) r.l else r.xs, topEnd = if (last) r.l else r.xs, bottomEnd = if (last) r.l else r.xs))
                                .background(Theme.scheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center,
                        ) { Text("${hour}ª", style = Theme.type.numeral(17, 600), color = Theme.scheme.onSurfaceVariant) }
                    }
                }
                for (b in g.breaks) if (b.start + b.duration > g.firstHourStart && b.start < end) key(b.id) {
                    val left by animateFloatAsState(x(b.start).value, Theme.motion.defaultSpatialSpec(), label = "breakStart")
                    // Anche dieci minuti si devono vedere e toccare.
                    val natural by animateFloatAsState((x(b.start + b.duration) - x(b.start)).value, Theme.motion.defaultSpatialSpec(), label = "breakLength")
                    val shown = maxOf(natural, 20f)
                    val on = b.id == selected
                    Box(
                        Modifier.offset(x = (left - (shown - natural) / 2 - 2).coerceIn(0f, width.value - shown - 4).dp).width((shown + 4).dp).fillMaxHeight()
                            .background(Theme.scheme.surfaceContainerHigh).padding(horizontal = 2.dp).clip(if (on) RoundedCornerShape(r.s) else CircleShape)
                            .background(if (on) Theme.scheme.tertiary else Theme.scheme.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) { Icon("coffee", size = 14.dp, tint = if (on) Theme.scheme.onTertiary else Theme.scheme.onTertiaryContainer) }
                }
            }
            Box(Modifier.fillMaxWidth().height(16.dp)) {
                val label = 40.dp
                for (hour in 0..hours) Text(
                    TimeOfDay.string((g.firstHourStart + g.hourLength * hour) % 1440), style = Theme.type.numeral(11, 600), color = Theme.scheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                    textAlign = TextAlign.Center, modifier = Modifier.offset(x = width * (hour / hours.toFloat()) - label / 2).requiredWidth(label),
                )
            }
        }
    }
}

// MARK: - Il resto, in una frase

private val WEEKS = listOf(2 to "le ultime 2 settimane", 4 to "le ultime 4 settimane", 6 to "le ultime 6 settimane", 10 to "le ultime 10 settimane", 0 to "tutto l'anno")

/**
 * "Il modello guarda / le ultime 6 settimane e usa / i nomi corti per le materie": le parole colorate sono le scelte. Una
 * scelta per riga, sempre, e in testa alla riga (richiesta dell'utente): con un'opzione più corta o più lunga si sposta solo
 * il seguito della sua riga e l'altezza non cambia.
 */
@Composable
private fun GenerationSentence(g: GenerationSettings, onChange: (GenerationSettings) -> Unit) {
    val model = LocalModel.current
    val p = model.preferences
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (model.smart.canWrite) SentenceLine(
            "guarda", "Chi ricava l'orario", if (p.timetableUsesModel) "Il modello" else "BCW", if (p.timetableUsesModel) "sparkles" else null,
            listOf(
                MenuItem("Il modello", checked = p.timetableUsesModel, subtitle = "Riconosce supplenze, scambi e orari cambiati da poco") { p.set("timetableUsesModel", true) },
                MenuItem("BCW", checked = !p.timetableUsesModel, subtitle = "Tiene le materie che si ripetono alla stessa ora") { p.set("timetableUsesModel", false) },
            ),
        ) else Box(Modifier.heightIn(min = 36.dp), contentAlignment = Alignment.CenterStart) { Words("BCW guarda") }
        SentenceLine(
            "e usa", "Lezioni da esaminare", WEEKS.firstOrNull { it.first == g.weeks }?.second ?: "le ultime ${g.weeks} settimane", null,
            WEEKS.map { (weeks, label) -> MenuItem(label.replaceFirstChar(Char::uppercaseChar), checked = weeks == g.weeks) { onChange(g.copy(weeks = weeks)) } },
        )
        SentenceLine(
            "per le materie", "Nomi delle materie", if (p.timetableShortNames) "i nomi corti" else "i nomi del registro", null,
            listOf(
                MenuItem("I nomi corti", checked = p.timetableShortNames, subtitle = "Per esempio Italiano o Arte, solo nell'orario") { p.set("timetableShortNames", true) },
                MenuItem("I nomi del registro", checked = !p.timetableShortNames, subtitle = "Per esempio Lingua e letteratura italiana") { p.set("timetableShortNames", false) },
            ),
        )
        if (model.smart.isPaused) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon("leaf", size = 20.dp, tint = Theme.scheme.onSurfaceVariant)
            Text("Con il risparmio energetico il modello è in pausa: l'orario lo ricavano le regole.", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Words(text: String) = Text(text, style = Theme.type.style(17, 450), color = Theme.scheme.onSurface, maxLines = 1)

/** Una riga della frase: la scelta e le parole che la seguono. */
@Composable
private fun SentenceLine(words: String, label: String, value: String, icon: String?, items: List<MenuItem>) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Se le parole non ci stanno (testo molto grande) si rimpicciolisce la scelta: la riga non va mai a capo.
        Box(Modifier.weight(1f, fill = false)) {
            Row(
                Modifier.clip(CircleShape).background(Theme.scheme.secondaryContainer).clickable { open = true }.semantics { contentDescription = "$label: $value" }
                    .animateContentSize(Theme.motion.fastSpatialSpec()).heightIn(min = 36.dp).padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (icon != null) Icon(icon, size = 18.dp, tint = Theme.scheme.onSecondaryContainer)
                AutoShrinkText(value, Theme.type.style(16, 600), Theme.scheme.onSecondaryContainer, modifier = Modifier.weight(1f, fill = false))
                Icon("chevronDown", size = 18.dp, tint = Theme.scheme.onSecondaryContainer)
            }
            BCWMenu(open, { open = false }, items)
        }
        Words(words)
    }
}

// MARK: - Il foglio

@Composable
fun GeneratorSheet(onDismiss: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val store = model.timetable
    val scope = rememberCoroutineScope()
    val handle = rememberSheetHandle()
    var settings by remember { mutableStateOf(store.draft?.settings ?: store.timetable.generation) }
    var generating by remember { mutableStateOf(false) }
    BCWSheet(
        "Genera l'orario", onDismiss, handle, leading = { SheetCloseButton { handle.close() } },
        footer = {
            Button(
                onClick = {
                    scope.launch {
                        generating = true
                        val draft = try {
                            makeTimetableDraft(model, settings)
                        } catch (e: Exception) {
                            generating = false
                            ui.ask("Impossibile creare l'orario", e.message, "OK") {}
                            return@launch
                        }
                        generating = false
                        store.showDraft(draft)
                        handle.close()
                    }
                },
                enabled = !generating, modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                if (generating) LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current) else Icon("wand", size = 20.dp)
                Text("Crea l'anteprima", Modifier.padding(start = 8.dp), style = Theme.type.style(16, 600))
            }
        },
    ) {
        Text(
            "Classeviva dice solo in quale ora della giornata è una lezione: com'è fatta la tua giornata lo decidi qui.",
            style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp),
        )
        GenerationFields(settings) { settings = it }
    }
}
