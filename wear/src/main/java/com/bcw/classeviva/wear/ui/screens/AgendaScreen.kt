package com.bcw.classeviva.wear.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardColors
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SplitCheckboxButton
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.WatchAgenda
import com.bcw.classeviva.wear.data.rememberClock
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.WearScreen

/**
 * Compiti, verifiche ed eventi delle prossime due settimane. Le spunte dei compiti passano al telefono e
 * all'account BCW (`completedHomework`).
 */
@Composable
fun AgendaScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val now by rememberClock()
    // I compiti spuntati con la pagina aperta restano in vista anche con "Nascondi i compiti fatti": una spunta
    // per sbaglio si toglie subito.
    var kept by remember { mutableStateOf(emptySet<Long>()) }
    val days = WatchAgenda.days(model, Dates.fromEpochMillis(now).toLocalDate(), kept)
    WearScreen {
        title("Compiti e verifiche")
        if (days.isEmpty()) empty("checklist", "Niente in programma", "Nelle prossime due settimane non ci sono compiti né verifiche.")
        for (day in days) {
            section(Fmt.relativeDayName(day.date), key = "day-${day.date}")
            items(day.events, { "event-${it.id}" }) { event ->
                if (event.kind == AgendaKind.homework) HomeworkRow(event, model.preferences.isCompleted(event), {
                    kept = kept + event.id
                    model.preferences.toggleCompleted(event)
                }) { nav.go(Route.event(event.id)) }
                else EventRow(event) { nav.go(Route.event(event.id)) }
            }
        }
    }
}

/** Un compito: la spunta da una parte, dall'altra il testo che apre il dettaglio. */
@Composable
private fun WearItem.HomeworkRow(event: AgendaEvent, done: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) = SplitCheckboxButton(
    checked = done, onCheckedChange = { onToggle() }, modifier = buttonModifier, transformation = transformation,
    toggleContentDescription = if (done) "Segna da fare" else "Segna come fatto",
    onContainerClick = onOpen, containerClickLabel = "Apri il compito",
    secondaryLabel = { Text(event.subjectName ?: event.title.nameCased(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
) {
    Text(
        event.notes.ifEmpty { "Compito" }, maxLines = 3, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelMedium, textDecoration = if (done) TextDecoration.LineThrough else null,
    )
}

/** Una verifica (contenitore terziario) o un evento. */
@Composable
fun WearItem.EventRow(event: AgendaEvent, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isTest = event.kind == AgendaKind.test
    Row(
        event.subjectName ?: event.title.nameCased(), onOpen,
        listOfNotNull(event.timeDescription.takeIf { !event.isFullDay }, event.notes.takeIf { it.isNotEmpty() }).joinToString(" · "),
        if (isTest) "test" else "calendar",
        colors = if (isTest) ButtonDefaults.buttonColors(
            containerColor = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer,
            secondaryContentColor = scheme.onTertiaryContainer, iconColor = scheme.tertiary,
        ) else ButtonDefaults.filledTonalButtonColors(),
    )
}

@Composable
fun testCardColors(): CardColors = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
)

/** Il dettaglio di un compito, di una verifica o di un evento. */
@Composable
fun EventScreen(id: Long) {
    val model = LocalModel.current
    val event = model.agenda.firstOrNull { it.id == id }
    if (event == null) {
        WearScreenMessage("checklist", "Evento non trovato", "Non è più nell'agenda.")
        return
    }
    val done = event.kind == AgendaKind.homework && model.preferences.isCompleted(event)
    WearScreen(edgeButton = if (event.kind != AgendaKind.homework) null else ({
        EdgeButton(
            onClick = { model.preferences.toggleCompleted(event) }, buttonSize = EdgeButtonSize.Medium,
            colors = if (done) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
        ) { Text(if (done) "Da fare" else "Fatto") }
    })) {
        title(when (event.kind) { AgendaKind.homework -> "Compito"; AgendaKind.test -> "Verifica"; AgendaKind.event -> "Evento" })
        item("info") {
            Panel(if (event.kind == AgendaKind.test) testCardColors() else CardDefaults.cardColors()) {
                Text(event.subjectName ?: event.title.nameCased(), style = MaterialTheme.typography.titleMedium)
                Text(Fmt.longDay(event.day), style = MaterialTheme.typography.bodySmall)
                if (!event.isFullDay) Text(event.timeDescription, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (event.notes.isNotEmpty()) item("notes") { Panel { Text(event.notes, style = MaterialTheme.typography.bodyMedium) } }
        if (event.authorName.isNotEmpty()) note(event.authorName.nameCased(), key = "author")
        if (event.attachments > 0) note("${plural(event.attachments, "1 allegato", "# allegati")} su Classeviva", key = "attachments")
    }
}
