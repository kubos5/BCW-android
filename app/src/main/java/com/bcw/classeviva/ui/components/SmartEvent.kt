package com.bcw.classeviva.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.smart.EventCorrection
import com.bcw.classeviva.data.smart.SmartQuestion
import com.bcw.classeviva.data.smart.SmartSource
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.caption
import com.bcw.classeviva.data.smart.elided
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.launch

/** Aggiunge qualcosa alla correzione già fatta dall'utente per un evento. */
fun AppModel.correct(event: AgendaEvent, change: (EventCorrection) -> EventCorrection) =
    correct(event, change(preferences.eventCorrections[event.id] ?: EventCorrection()).copy(asIs = false))

/**
 * A destra del titolo di un evento che BCW legge in modo diverso dal registro: una piccola icona (le stelline, o la
 * matita se l'ha corretto l'utente). Toccandola dice cos'è cambiato.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartMark(event: AgendaEvent, modifier: Modifier = Modifier) {
    val info = event.smart ?: return
    val text = info.caption(event) ?: return
    val state = rememberTooltipState()
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(text) } }, state = state, modifier = modifier,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).clickable(role = Role.Button) { scope.launch { state.show() } }, contentAlignment = Alignment.Center) {
            Icon(if (info.source == SmartSource.user) "edit" else "sparkles", size = 16.dp, tint = Theme.scheme.onSurfaceVariant, contentDescription = text)
        }
    }
}

/** Sotto un evento su cui BCW non è sicuro: la domanda con le due risposte. */
@Composable
fun SmartEventNote(event: AgendaEvent) {
    val model = LocalModel.current
    val info = event.smart ?: return
    val question = info.question ?: return
    // Le domande servono finché c'è tempo per rispondere.
    if (event.day.isBefore(Dates.today())) return
    when (question) {
        SmartQuestion.IsTest -> Question(
            "È una verifica?", "Sì", "No",
            onYes = { model.correct(event) { it.copy(kind = AgendaKind.test) } },
            onNo = { model.correct(event) { it.copy(kind = if (event.kind == AgendaKind.test) AgendaKind.event else event.kind) } },
        )
        is SmartQuestion.IsOnDay -> {
            val target = "${Weekday.lower(Weekday.of(question.day))} ${Fmt.dayMonth(question.day)}"
            Question(
                if (question.lesson) "${Fmt.weekdayLong(event.day)} non hai ${event.title.lowercase(Dates.italian)}. La verifica è $target?"
                else "Nel testo c'è un altro giorno. La verifica è $target?",
                "Sposta al ${question.day.dayOfMonth}".elided(), "Resta qui",
                onYes = { model.correct(event) { it.copy(day = question.day) } },
                onNo = { model.correct(event) { it.copy(day = event.day) } },
            )
        }
    }
}

@Composable
private fun Question(text: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit) {
    Column(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(Theme.radii.m)).background(Theme.scheme.tertiaryContainer).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text, style = Theme.type.style(14, 550), color = Theme.scheme.onTertiaryContainer)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(
                onClick = onYes, modifier = Modifier.height(36.dp), contentPadding = ButtonDefaults.SmallContentPadding,
                colors = ButtonDefaults.buttonColors(containerColor = Theme.scheme.tertiary, contentColor = Theme.scheme.onTertiary),
            ) { Text(yes) }
            TextButton(
                onClick = onNo, modifier = Modifier.height(36.dp), contentPadding = ButtonDefaults.SmallContentPadding,
                colors = ButtonDefaults.textButtonColors(contentColor = Theme.scheme.onTertiaryContainer),
            ) { Text(no) }
        }
    }
}

/** Le voci del menu di un evento per correggere come lo legge BCW (la prima è un separatore). */
fun correctionItems(model: AppModel, event: AgendaEvent, onPickDay: () -> Unit): List<MenuItem?> = buildList {
    val correction = model.preferences.eventCorrections[event.id]
    fun kind(title: String, icon: String, kind: AgendaKind) =
        MenuItem(title, icon, checked = event.kind == kind) { if (event.kind != kind) model.correct(event) { it.copy(kind = kind) } }
    add(null)
    add(kind("Verifica", "test", AgendaKind.test))
    add(kind("Compito", "book", AgendaKind.homework))
    add(kind("Evento", "calendar", AgendaKind.event))
    add(MenuItem("Cambia giorno…", "editCalendar", run = onPickDay))
    // Il docente ha più materie e BCW non sa quale: la dice l'utente.
    val chosen = correction?.subjectId?.let { id -> model.subjects.firstOrNull { it.id == id } }
    for (s in event.smart?.subjectOptions.orEmpty() + listOfNotNull(chosen)) {
        add(MenuItem("È ${SubjectNames.inSentence(s.name)}", "library", checked = s.id == event.subjectId) { model.correct(event) { it.copy(subjectId = s.id) } })
    }
    if (event.smart != null && event.smart.source != SmartSource.user && event.smart.caption(event) != null) {
        add(MenuItem("Lascia com'è sul registro", "arrowUturn") { model.correct(event, EventCorrection(asIs = true)) })
    }
    if (correction != null) add(MenuItem("Togli la correzione", "arrowUturn") { model.correct(event, null) })
}
