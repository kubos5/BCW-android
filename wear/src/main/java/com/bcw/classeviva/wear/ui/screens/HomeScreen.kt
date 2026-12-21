package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.compose.foundation.layout.size
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.WatchAgenda
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.data.WatchYear
import com.bcw.classeviva.wear.data.rememberClock
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Bar
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.theme.tintColors
import kotlinx.coroutines.launch
import java.time.LocalDate

/** La prima schermata: la lezione in corso, se c'è, e l'elenco di tutte le sezioni con il loro riassunto. */
@Composable
fun HomeScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val now by rememberClock()
    val time = Dates.fromEpochMillis(now)
    val event = WatchTimetable.currentEvent(now, model)
    val state = rememberTransformingLazyColumnState()
    // La lezione in corso compare in cima all'elenco: con la lista in cima deve vedersi, non restare sopra.
    val atTop = remember(event != null) { Snapshot.withoutReadObservation { !state.canScrollBackward } }
    LaunchedEffect(event != null) { if (event != null && atTop) state.scrollToItem(0) }
    WearScreen(state) {
        title(if (model.isDemo) "BCW · Demo" else "BCW")
        model.cloudNotice?.let { note(it) }
        if (event != null) item("now") { NowCard(event, now) { nav.go(Route.NOW) } }
        item("timetable") {
            Row(
                "Orario", { nav.go(Route.TIMETABLE) }, WatchTimetable.summary(model, time), "timetable",
                colors = if (event == null) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
            )
        }
        item("agenda") { Row("Compiti e verifiche", { nav.go(Route.AGENDA) }, agendaSummary(model, time.toLocalDate()), "checklist") }
        item("grades") { Row("Voti", { nav.go(Route.GRADES) }, gradesSummary(model), "grades") }
        item("notes") {
            val unread = model.unreadNotesCount
            Row(
                "Note e annotazioni", { nav.go(Route.NOTES) },
                if (unread > 0) plural(unread, "1 da leggere", "# da leggere") else plural(model.notes.size, "1 in tutto", "# in tutto"), "stickyNote",
            )
        }
        item("absences") {
            val open = model.unjustifiedAbsences.size
            Row(
                "Assenze e ritardi", { nav.go(Route.ABSENCES) },
                if (open > 0) "$open da giustificare" else plural(model.absences.size, "1 in tutto", "# in tutto"), "userX",
            )
        }
        item("calendar") {
            val year = WatchYear.of(model.calendarDays, time.toLocalDate())
            Row("Calendario scolastico", { nav.go(Route.CALENDAR) }, year?.let { "${it.percent}% dell'anno" }, "calendar")
        }
        section("BCW Companion")
        item("accounts") { Row("Account", { nav.go(Route.ACCOUNTS) }, model.displayName, "userCircle") }
        item("settings") { Row("Impostazioni", { nav.go(Route.SETTINGS) }, icon = "gear") }
        item("refresh") { RefreshRow(model) }
        model.lastError?.let { message -> note(message, key = "error", color = { if (model.isOffline) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error }) }
    }
}

/** L'evento in corso: nome, tempo che manca e avanzamento, nella tinta della materia. Apre la pagina Adesso. */
@Composable
private fun WearItem.NowCard(event: LivePhase, now: Long, onClick: () -> Unit) {
    val tint = tintColors(WatchTimetable.tint(event))
    val minutes = ((event.end - now + 59_999) / 60_000).coerceAtLeast(1)
    val room = event.lesson?.room.orEmpty().takeIf { event.kind == LivePhase.Kind.lesson }.orEmpty()
    TitleCard(
        onClick = onClick, modifier = cardModifier, transformation = transformation,
        colors = CardDefaults.cardColors(
            containerColor = tint.container, contentColor = tint.onContainer, titleColor = tint.onContainer,
            timeColor = tint.color, subtitleColor = tint.onContainer,
        ),
        title = { Text(WatchTimetable.title(event)) },
        time = { Text("$minutes min") },
        subtitle = { Text(listOf("Fino alle ${WatchTimetable.time(event.end)}", room).filter { it.isNotEmpty() }.joinToString(" · ")) },
    ) {
        Bar(
            ((now - event.start).toFloat() / (event.end - event.start)).coerceIn(0f, 1f), tint.color, tint.color.copy(alpha = 0.25f),
            Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}

@Composable
private fun WearItem.RefreshRow(model: AppModel) {
    val updated = model.lastUpdated
    Row(
        if (model.isRefreshing) "Aggiornamento…" else "Aggiorna", { model.scope.launch { model.refreshAll() } },
        updated?.let { "Aggiornato ${updateTime(it)}" },
        enabled = !model.isRefreshing, colors = ButtonDefaults.outlinedButtonColors(),
        icon = "refresh",
        leading = if (model.isRefreshing) ({ CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 3.dp) }) else ({ com.bcw.classeviva.wear.ui.components.Symbol("refresh") }),
    )
}

fun updateTime(time: java.time.LocalDateTime): String =
    if (Dates.isToday(time.toLocalDate())) "alle ${Fmt.time(time)}" else "${Fmt.relativeShortDayName(time.toLocalDate()).lowercase()} alle ${Fmt.time(time)}"

private fun agendaSummary(model: AppModel, today: LocalDate): String {
    val events = WatchAgenda.days(model, today).flatMap { it.events }.filter { it.kind != AgendaKind.homework || !model.preferences.isCompleted(it) }
    val homework = events.count { it.kind == AgendaKind.homework }
    val tests = events.count { it.kind == AgendaKind.test }
    val parts = listOfNotNull(
        plural(tests, "1 verifica", "# verifiche").takeIf { tests > 0 },
        plural(homework, "1 compito", "# compiti").takeIf { homework > 0 },
    )
    return parts.joinToString(", ").ifEmpty { "Niente in programma" }
}

private fun gradesSummary(model: AppModel): String =
    model.gradeBook.average()?.let { "Media ${GradeFormat.average(it)}" } ?: "Nessun voto"
