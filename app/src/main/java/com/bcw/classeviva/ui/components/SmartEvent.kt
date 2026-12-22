package com.bcw.classeviva.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.smart.EventCorrection
import com.bcw.classeviva.data.smart.SmartQuestion
import com.bcw.classeviva.data.smart.SmartSource
import com.bcw.classeviva.data.smart.caption
import com.bcw.classeviva.data.smart.elided
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt

/** Aggiunge qualcosa alla correzione già fatta dall'utente per un evento. */
fun AppModel.correct(event: AgendaEvent, change: (EventCorrection) -> EventCorrection) =
    correct(event, change(preferences.eventCorrections[event.id] ?: EventCorrection()).copy(asIs = false))

/**
 * Sotto un evento che BCW legge in modo diverso dal registro: la spiegazione breve (sempre, così non si
 * scambia per com'è sul registro) e, se BCW non è sicuro, la domanda con le due risposte.
 */
@Composable
fun SmartEventNote(event: AgendaEvent) {
    val model = LocalModel.current
    val info = event.smart ?: return
    info.caption(event)?.let { text ->
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(if (info.source == SmartSource.user) "edit" else "sparkles", size = 14.dp, tint = Theme.scheme.tertiary)
            Text(text, style = Theme.type.style(12, 550), color = Theme.scheme.tertiary)
        }
    }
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
    if (event.smart != null && event.smart.source != SmartSource.user && event.smart.caption(event) != null) {
        add(MenuItem("Lascia com'è sul registro", "arrowUturn") { model.correct(event, EventCorrection(asIs = true)) })
    }
    if (correction != null) add(MenuItem("Togli la correzione", "arrowUturn") { model.correct(event, null) })
}
