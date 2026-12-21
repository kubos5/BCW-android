package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextDefaults
import androidx.wear.compose.material3.TitleCard
import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.AbsenceKind
import com.bcw.classeviva.data.Attendance
import com.bcw.classeviva.data.Note
import com.bcw.classeviva.data.isAwaitingApproval
import com.bcw.classeviva.data.isRejected
import com.bcw.classeviva.ui.theme.Tones
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.WatchYear
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Bar
import com.bcw.classeviva.wear.ui.components.RingStat
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.isLargeText
import com.bcw.classeviva.wear.ui.components.WearScreen
import kotlin.math.roundToInt

// MARK: Note e annotazioni

@Composable
fun NotesScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    WearScreen {
        title("Note")
        if (model.notes.isEmpty()) empty("stickyNote", "Nessuna nota", "Qui compaiono note disciplinari, annotazioni, richiami e sanzioni.")
        items(model.notes.sortedByDescending { it.date }, { "note-${it.category}-${it.id}" }) { note ->
            NoteCard(note) { nav.go(Route.note(note.id)) }
        }
    }
}

/** Una nota; quelle da leggere sono nel contenitore secondario. */
@Composable
private fun WearItem.NoteCard(note: Note, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TitleCard(
        onClick = onClick, modifier = cardModifier, transformation = transformation,
        colors = if (note.isRead) CardDefaults.cardColors() else CardDefaults.cardColors(
            containerColor = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer, titleColor = scheme.onSecondaryContainer,
            timeColor = scheme.onSecondaryContainer, subtitleColor = scheme.secondary,
        ),
        title = { Text(note.category.singular) },
        time = if (isLargeText) null else ({ Text(Fmt.shortDay(note.date)) }),
        subtitle = listOfNotNull(Fmt.shortDay(note.date).takeIf { isLargeText }, "Da leggere".takeIf { !note.isRead })
            .joinToString(" · ").takeIf { it.isNotEmpty() }?.let { text -> { Text(text) } },
    ) { Text(note.text.ifEmpty { "Tocca per leggere" }, maxLines = 3, overflow = TextOverflow.Ellipsis) }
}

/** Una nota per intero: aprendola si segna come letta su Classeviva. */
@Composable
fun NoteScreen(id: Long) {
    val model = LocalModel.current
    val note = model.notes.firstOrNull { it.id == id }
    if (note == null) {
        WearScreenMessage("stickyNote", "Nota non trovata")
        return
    }
    LaunchedEffect(id) { model.readNote(note) }
    WearScreen {
        title(note.category.singular)
        item("text") { Panel { Text(note.text.ifEmpty { "Caricamento…" }, style = MaterialTheme.typography.bodyMedium) } }
        note(listOf(note.authorName.nameCased(), Fmt.longDay(note.date)).filter { it.isNotEmpty() }.joinToString("\n"), key = "author")
    }
}

// MARK: Assenze e ritardi

@Composable
fun AbsencesScreen() {
    val model = LocalModel.current
    val attendance = Attendance.of(model.calendarDays, model.absences, Dates.today(), model.preferences.absenceLimit(model.cacheOwner))
    val absences = model.absences.sortedByDescending { it.date }
    WearScreen {
        title("Assenze")
        if (attendance != null) item("attendance") { AttendanceCard(attendance) }
        if (absences.isEmpty()) {
            empty("userClock", "Nessuna assenza", "Qui compaiono assenze, ritardi e uscite anticipate.")
        } else {
            item("counts") {
                Panel {
                    val counts = listOf(
                        absences.count { it.kind == AbsenceKind.absence } to "Assenze",
                        absences.count { it.kind == AbsenceKind.late || it.kind == AbsenceKind.shortLate } to "Ritardi",
                        absences.count { it.kind == AbsenceKind.earlyExit } to "Uscite",
                    )
                    if (isLargeText) counts.forEach { (value, label) -> CountRow(value, label) }
                    else Row(Modifier.fillMaxWidth(), Arrangement.SpaceAround) { counts.forEach { (value, label) -> Count(value, label) } }
                }
            }
            section("Tutte")
            items(absences, { "absence-${it.id}" }) { AbsenceCard(it) }
        }
    }
}

@Composable
private fun Count(value: Int, label: String) = Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
    Text("$value", style = MaterialTheme.typography.numeralExtraSmall)
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CountRow(value: Int, label: String) = Row(
    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.SpaceBetween, Alignment.CenterVertically,
) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("$value", style = MaterialTheme.typography.numeralExtraSmall)
}

@Composable
private fun WearItem.AttendanceCard(attendance: Attendance) = Panel {
    val tones = Tones.dark
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${attendance.absences}", style = MaterialTheme.typography.numeralSmall)
        Text(
            if (attendance.absences == 1) "giorno di assenza" else "giorni di assenza", Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    attendance.presentShare?.let { present ->
        Bar(present.toFloat(), tones.good.color, tones.poor.color, Modifier.fillMaxWidth().padding(vertical = 6.dp))
        Text("Presente il ${(present * 100).roundToInt()}% dei giorni di lezione", style = MaterialTheme.typography.bodySmall)
    }
    Text(
        if (attendance.remaining >= 0) "Ancora ${attendance.remaining} su ${attendance.limit} consentite"
        else "Limite di ${attendance.limit} superato di ${-attendance.remaining}",
        style = MaterialTheme.typography.bodySmall,
        color = if (attendance.remaining >= 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun WearItem.AbsenceCard(absence: Absence) = TitleCard(
    modifier = cardModifier, transformation = transformation,
    title = { Text(absence.kind.title) },
    time = if (isLargeText) null else ({ Text(Fmt.shortDay(absence.date)) }),
    subtitle = {
        val (text, color) = when {
            absence.isJustified -> "Giustificata" to Tones.dark.good.color
            absence.isAwaitingApproval -> "In approvazione" to Tones.dark.neutral.color
            absence.isRejected -> "Respinta" to Tones.dark.poor.color
            else -> "Da giustificare" to Tones.dark.fair.color
        }
        Text(text, color = color)
    },
) { Text(if (isLargeText) "${Fmt.shortDay(absence.date)} · ${absence.detail}" else absence.detail) }

// MARK: Calendario scolastico

@Composable
fun CalendarScreen() {
    val year = WatchYear.of(LocalModel.current.calendarDays, Dates.today())
    WearScreen {
        if (year == null) {
            empty("calendarMonth", "Calendario non disponibile", "La scuola non ha ancora pubblicato il calendario su Classeviva.")
        } else {
            item("ring") {
                val scheme = MaterialTheme.colorScheme
                RingStat(
                    year.progress, scheme.primary, scheme.surfaceContainerHigh,
                    plain(Modifier.semantics(mergeDescendants = true) {}, top = TextDefaults.minimumTopListContentPadding),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${year.percent}%", style = MaterialTheme.typography.numeralSmall)
                        Text("dell'anno", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
            item("done") { Info("Giorni di lezione passati", "${year.done} su ${year.total}") }
            item("left") { Info("Giorni di lezione rimasti", "${year.remaining}") }
            item("first") { Info("Primo giorno", Fmt.longDay(year.first)) }
            item("last") { Info("Ultimo giorno", Fmt.longDay(year.last)) }
        }
    }
}
