package com.bcw.classeviva.ui.screens.timetable

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.timetable.Alignment as TTAlignment
import com.bcw.classeviva.data.timetable.BreakRule
import com.bcw.classeviva.data.timetable.ClassTimetableFile
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.data.timetable.generationBreaks
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.ConfirmRequest
import com.bcw.classeviva.ui.shell.DialogAction
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.UiController
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.plural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un orario di Class Timetable letto da un file, pronto da mostrare nel foglio. */
data class ClassTimetableImportRequest(val file: ClassTimetableFile, val fileName: String)

/** Legge un file scelto (dal selettore o aperto da un'altra app con "Apri con BCW"). */
suspend fun readClassTimetable(context: Context, uri: Uri): ClassTimetableImportRequest = withContext(Dispatchers.IO) {
    val picked = readPicked(context, uri) ?: throw ClassTimetableFile.ReadError(ClassTimetableFile.NOT_A_TIMETABLE)
    ClassTimetableImportRequest(ClassTimetableFile.read(picked.bytes), picked.name.substringBeforeLast('.').ifEmpty { "Class Timetable" })
}

/** Apre il foglio d'importazione per un file, o dice perché non si può. */
suspend fun openClassTimetable(ui: UiController, context: Context, uri: Uri, onRequest: (ClassTimetableImportRequest) -> Unit) {
    try {
        onRequest(readClassTimetable(context, uri))
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        ui.ask("Importazione non riuscita", e.message ?: ClassTimetableFile.NOT_A_TIMETABLE, "OK") {}
    }
}

/**
 * Impostazioni › Orario › Da un'altra app (iOS 4.1, richiesta dell'utente): gli orari esportati da
 * Class Timetable. Il selettore accetta qualsiasi file (i `.timetable` non hanno un tipo noto ad
 * Android): il contenuto si controlla leggendolo.
 */
@Composable
fun ClassTimetableSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<ClassTimetableImportRequest?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { openClassTimetable(ui, context, uri) { request = it } }
    }
    ListGroup(header = "Da un'altra app", footer = "Gli orari esportati da Class Timetable (file .timetable), con i loro colori se vuoi. Prima di importarlo vedi un'anteprima.") {
        item { ButtonRow("Importa da Class Timetable…", "download", { picker.launch(arrayOf("*/*")) }, enabled = model.timetable.owner != null) }
    }
    request?.let { ClassTimetableImportSheet(it) { request = null } }
}

/**
 * Importazione di un orario di Class Timetable (come `ClassTimetableImportSheet` di iOS 4.1):
 * l'anteprima della settimana, la settimana della rotazione (se ce n'è più di una), i colori e gli
 * intervalli da aggiungere (Class Timetable non li ha), poi l'orario si sostituisce o si aggiunge dove
 * è libero.
 */
@Composable
fun ClassTimetableImportSheet(request: ClassTimetableImportRequest, onDismiss: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val haptics = LocalHapticFeedback.current
    val store = model.timetable
    val handle = rememberSheetHandle()
    val file = request.file
    var week by remember { mutableStateOf(file.currentWeek) }
    var includesColors by remember { mutableStateOf(file.hasColors) }
    // Intervalli fissi, come nella generazione dalle lezioni: nei giorni con lezione a quell'ora.
    var breaks by remember { mutableStateOf<List<BreakRule>>(emptyList()) }
    val lessons = file.entries(week, includesColors)
    val entries = withBreaks(lessons, breaks)
    val weekdays = lessons.map { it.weekday }.toSortedSet().toList()

    fun apply(replacing: Boolean) {
        // Gli eventi si calcolano qui, dallo stato del momento.
        store.importEntries(withBreaks(file.entries(week, includesColors), breaks), replacing)
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        val count = store.timetable.entries.size
        ui.toast(if (count == 1) "Orario importato: 1 evento" else "Orario importato: $count eventi")
        handle.close()
    }

    BCWSheet(
        "Class Timetable", onDismiss, handle,
        leading = { SheetCloseButton { handle.close() } },
        trailing = {
            SheetDoneButton("Importa", icon = "download", enabled = lessons.isNotEmpty()) {
                if (store.isEmpty) apply(true)
                else ui.ask(ConfirmRequest(
                    title = "Hai già un orario",
                    message = "Sostituendolo, eventi, note, file e verifiche segnate a mano dell'orario attuale verranno eliminati.",
                    confirm = DialogAction("Sostituisci l'orario attuale", destructive = true) { apply(true) },
                    extra = listOf(DialogAction("Aggiungi solo dove è libero") { apply(false) }),
                ))
            }
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Shaped("cookie9Sided", Theme.scheme.secondaryContainer, 52.dp) { Icon("download", tint = Theme.scheme.onSecondaryContainer) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(request.fileName, style = Theme.type.style(18, 600), color = Theme.scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(summary(lessons.size, weekdays), style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
            }
        }

        if (lessons.isEmpty()) EmptyState("Settimana vuota", "calendar", "In questa settimana della rotazione non ci sono lezioni.")
        else DraftWeekGlance(entries)

        if (file.weeks > 1 || file.hasColors) {
            ListGroup(
                footer = if (file.weeks > 1) "BCW ha un orario solo, uguale ogni settimana: scegli quale settimana importare."
                else "Le informazioni aggiunte in Class Timetable diventano le note degli eventi.",
            ) {
                if (file.weeks > 1) item {
                    ListRow("Settimana", subtitle = "Class Timetable ha una rotazione di ${file.weeks} settimane", leading = { FormIcon("repeat") }, trailing = {
                        SelectButton(
                            (0 until file.weeks).map { i -> i to if (i == file.currentWeek) "Settimana ${i + 1} (in corso)" else "Settimana ${i + 1}" },
                            week, { week = it }, maxLines = 2,
                        )
                    })
                }
                if (file.hasColors) item {
                    ToggleRow("Usa i colori di Class Timetable", includesColors, { includesColors = it }, icon = "palette",
                        subtitle = "Spento, ogni materia prende il colore di BCW")
                }
            }
        }

        if (lessons.isNotEmpty()) TimetableBreaksGroup(breaks, suggestedStart = suggestedBreakStart(lessons)) { breaks = it }

        if (store.alignment == TTAlignment.automatic && entries.any { !it.isAutoAligned }) {
            Text(
                "Alcune lezioni non cominciano all'ora o alla mezz'ora: per tenere gli orari esatti l'orario passerà all'allineamento libero, che si cambia in Modifica orario.",
                style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

private fun summary(count: Int, weekdays: List<Int>): String {
    val lessons = plural(count, "1 lezione", "# lezioni")
    val first = weekdays.firstOrNull() ?: return lessons
    val last = weekdays.last()
    if (first == last) return "$lessons, il ${Weekday.name(first).lowercase()}"
    return "$lessons, da ${Weekday.name(first).lowercase()} a ${Weekday.name(last).lowercase()}"
}

/**
 * Il primo intervallo proposto: dieci minuti prima della fine della terza ora, come nella generazione
 * (con la durata più comune delle lezioni).
 */
private fun suggestedBreakStart(lessons: List<TimetableEntry>): Int {
    val first = lessons.minOfOrNull { it.start } ?: (8 * 60)
    val length = lessons.groupingBy { it.duration }.eachCount().entries
        .maxWithOrNull(compareBy<Map.Entry<Int, Int>>({ it.value }, { -it.key }))?.key ?: 60
    return first + length * 3 - 10
}

/** Le lezioni con gli intervalli, in ordine. */
private fun withBreaks(lessons: List<TimetableEntry>, breaks: List<BreakRule>): List<TimetableEntry> =
    (lessons + generationBreaks(breaks, lessons)).sortedWith(compareBy({ it.weekday }, { it.start }))
