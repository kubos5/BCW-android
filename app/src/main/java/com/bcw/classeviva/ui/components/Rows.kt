package com.bcw.classeviva.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.isAwaitingApproval
import com.bcw.classeviva.data.isRejected
import com.bcw.classeviva.data.AbsenceKind
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.smart.EventChange
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.theme.Theme
import java.time.LocalDate

/** Nome di una materia con il rombo nel suo colore. */
@Composable
fun SubjectTag(name: String, subjectId: Long?, modifier: Modifier = Modifier, color: Color? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).rotate(45f).clip(RoundedCornerShape(3.dp)).background(color ?: subjectColor(subjectId)))
        Text(name, style = Theme.type.style(15, 600), color = Theme.scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RowCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, modifier = modifier.padding(top = 2.dp))
}

/**
 * Riga di un compito, una verifica o un evento. Il cerchio a sinistra segna i compiti come fatti;
 * toccando il testo lo si apre (se è tagliato); tenendo premuto si apre il menu con le altre azioni.
 */
@Composable
fun AgendaEventRow(
    event: AgendaEvent, done: Boolean, expanded: Boolean, onToggleDone: () -> Unit, onExpand: () -> Unit,
    showsDate: Boolean = false, onMenu: (() -> Unit)? = null, extra: @Composable () -> Unit = {},
) {
    val color = subjectColor(event.subjectId)
    // Una verifica annullata o spostata altrove resta nel suo giorno, sbarrata.
    val gone = event.smart?.change.let { it == EventChange.Cancelled || it == EventChange.Postponed || it is EventChange.MovedTo }
    val haptics = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (event.kind == AgendaKind.event) {
            Box(Modifier.size(32.dp).offset(x = (-2).dp, y = (-4).dp), contentAlignment = Alignment.Center) {
                Icon(event.notice?.date?.action?.icon ?: "calendar", size = 22.dp, tint = if (event.notice != null) Theme.scheme.tertiary else color)
            }
        } else {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) 0.86f else 1f, Theme.motion.fastSpatialSpec(), label = "check")
            Box(
                Modifier.size(32.dp).offset(x = (-2).dp, y = (-4).dp).scale(scale).clip(CircleShape)
                    .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(bounded = false)) {
                        haptics.performHapticFeedback(if (done) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                        onToggleDone()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (done) "checkCircleFill" else "circle", size = 24.dp, tint = if (done) Theme.colors.good.color else color,
                    contentDescription = if (done) "Fatto" else "Da fare")
            }
        }
        // Il testo prende i tocchi prima della voce: senza la pressione lunga anche qui il menu si apriva solo dai bordi.
        Column(Modifier.weight(1f).combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onLongClick = onMenu, onClick = onExpand).animateContentSize(Theme.motion.defaultSpatialSpec())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (event.notice == null) SubjectTag(event.title, event.subjectId, Modifier.weight(1f, fill = false))
                    else Text(event.title, style = Theme.type.style(15, 600), color = Theme.scheme.onSurface)
                    if (event.kind == AgendaKind.test) Pill("Verifica", bold = true)
                    when (event.smart?.change) {
                        EventChange.Cancelled -> Pill("Annullata", color = Theme.scheme.onSurfaceVariant, bold = true)
                        EventChange.Postponed -> Pill("Rinviata", color = Theme.scheme.onSurfaceVariant, bold = true)
                        is EventChange.MovedTo -> Pill("Spostata", color = Theme.scheme.onSurfaceVariant, bold = true)
                        else -> Unit
                    }
                }
                SmartMark(event)
            }
            Text(
                event.notes.ifEmpty { "Nessuna descrizione" },
                style = Theme.type.style(15, 400, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified).copy(textDecoration = if (done || gone) TextDecoration.LineThrough else null),
                color = if (done || gone) Theme.scheme.onSurfaceVariant else Theme.scheme.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp),
            )
            val meta = buildList {
                if (showsDate) add(Fmt.relativeDayName(event.day))
                if (event.notice != null) {
                    if (event.notice.date.action.isDeadline) add(if (event.isFullDay) "Ultimo giorno" else "Entro le ${event.timeDescription}") else if (!event.isFullDay) add(event.timeDescription)
                    add("Dalla Bacheca")
                } else if (event.kind != AgendaKind.homework) add(event.timeDescription)
                if (event.authorName.isNotEmpty() && event.title != event.authorName) add(event.authorName)
                // I file e i link del docente di un compito del modulo Compiti si aprono dal sito di Classeviva.
                if (event.attachments > 0) {
                    add(if (event.attachments == 1) "1 allegato su Classeviva" else "${event.attachments} allegati su Classeviva")
                }
            }
            if (meta.isNotEmpty()) RowCaption(meta.joinToString(" · "))
            extra()
        }
    }
}

private fun absenceTone(a: Absence): Tone = when (a.kind) {
    AbsenceKind.absence -> Tone.poor
    AbsenceKind.late, AbsenceKind.shortLate -> Tone.fair
    AbsenceKind.earlyExit -> Tone.neutral
}

@Composable
fun AbsenceRow(absence: Absence, showsReason: Boolean = false, modifier: Modifier = Modifier) {
    val ts = tone(absenceTone(absence))
    // Stato: giustificata, o una pillola. Giustificata online (iOS 4.1): manca l'approvazione della
    // scuola, o la scuola l'ha respinta.
    val pill: Triple<String, String, Color>? = when {
        absence.isJustified -> null
        absence.isAwaitingApproval -> Triple("In approvazione", "In appr.", Theme.colors.fair.color)
        absence.isRejected -> Triple("Respinta", "Resp.", Theme.colors.poor.color)
        else -> Triple("Da giustificare", "Da giust.", Theme.colors.poor.color)
    }
    val titleStyle = Theme.type.style(16, 550)
    val detailStyle = Theme.type.style(14)
    val pillStyle = Theme.type.style(12, 650, tracking = 0.3)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // La forma breve solo se con quella lunga il testo andrebbe a capo (come il `ViewThatFits` di iOS).
        val short = pill != null && with(density) {
            val pillWidth = measurer.measure(pill.first, pillStyle).size.width.toDp() + 16.dp
            val textWidth = maxOf(measurer.measure(absence.kind.title, titleStyle).size.width, measurer.measure(absence.detail, detailStyle).size.width).toDp()
            maxWidth - 40.dp - 28.dp - pillWidth < textWidth
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Shaped("cookie6Sided", ts.container, 40.dp) {
                Text(absence.kind.letter, style = Theme.type.numeral(15), color = ts.onContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(absence.kind.title, style = titleStyle, color = Theme.scheme.onSurface)
                Text(absence.detail, style = detailStyle, color = Theme.scheme.onSurfaceVariant)
                if (showsReason && absence.justificationReason != null) RowCaption(absence.justificationReason)
            }
            if (pill == null) Icon("checkSealFill", size = 22.dp, tint = Theme.colors.good.color, contentDescription = "Giustificata")
            else Pill(if (short) pill.second else pill.first, color = pill.third, modifier = Modifier.semantics { contentDescription = pill.first })
        }
    }
}

@Composable
fun LessonRow(lesson: Lesson) {
    val tint = subjectColor(lesson.subjectId)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(
            Modifier.width(44.dp).height(48.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.16f)),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(lesson.hour.toString(), style = Theme.type.numeral(20), color = tint)
            Text("ORA", style = Theme.type.style(10, 600, tracking = 0.6), color = tint)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubjectTag(lesson.subjectName, lesson.subjectId, Modifier.weight(1f, fill = false))
                if (lesson.duration > 1) RowCaption("${lesson.duration.toInt()} ore")
            }
            if (lesson.topic.isNotEmpty()) Text(lesson.topic, style = Theme.type.style(15, 400, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), color = Theme.scheme.onSurface, modifier = Modifier.padding(top = 4.dp))
            val meta = listOf(lesson.type, lesson.authorName).filter { it.isNotEmpty() }.joinToString(" · ")
            if (meta.isNotEmpty()) RowCaption(meta)
        }
    }
}

/** Pulsante per tornare al giorno predefinito (accanto al giorno in grande). */
data class DayJump(val title: String, val action: () -> Unit)

/**
 * Il giorno in grande (Dashboard e Orario): "Domani" o il giorno della settimana, la data sotto, a
 * destra il pulsante per il giorno predefinito e sotto i chip di stato. Il nome che non ci sta si
 * rimpicciolisce.
 */
@Composable
fun DayHero(day: LocalDate, jump: DayJump?, chips: List<@Composable () -> Unit>, abbreviate: Boolean = false, modifier: Modifier = Modifier) {
    val diff = Dates.daysBetween(Dates.today(), day)
    val relative = diff in -1..1
    val title = when {
        relative -> Fmt.relativeDayName(day)
        abbreviate -> Fmt.relativeShortDayName(day)
        else -> Fmt.weekdayLong(day)
    }
    val subtitle = if (relative) Fmt.longDay(day) else Fmt.dayMonthYear(day)
    Column(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                AutoShrinkText(title, Theme.type.style(40, 500, rounded = true, tracking = -0.5, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified), Theme.scheme.onSurface)
                Text(subtitle, style = Theme.type.style(16, 500), color = Theme.scheme.onSurfaceVariant)
            }
            if (jump != null) {
                FilledTonalButton(onClick = jump.action, contentPadding = ButtonDefaults.SmallContentPadding, modifier = Modifier.height(40.dp)) {
                    Icon("today", size = 18.dp)
                    Text(jump.title, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (chips.isNotEmpty()) ChipFlow { chips.forEach { it() } }
    }
}
