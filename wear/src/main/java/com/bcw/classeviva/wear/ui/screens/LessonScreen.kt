package com.bcw.classeviva.wear.ui.screens

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.timetable.EditScope
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.theme.tintColors
import java.time.LocalDate

/**
 * Il dettaglio di un evento dell'orario. Sull'orologio non si modifica nulla, tranne le verifiche segnate a mano
 * (per quel giorno o ogni settimana, come dal telefono).
 */
@Composable
fun LessonScreen(id: String, day: LocalDate) {
    val model = LocalModel.current
    val store = model.timetable
    val entry = store.entry(id)
    if (entry == null) {
        WearScreenMessage("timetable", "Evento non trovato", "Non è più nell'orario.")
        return
    }
    val content = store.dayContent(day, model.events(day))
    val occurrence = store.occurrence(id, day)
    val tint = tintColors(store.tint(entry))
    val notes = listOf(occurrence.note, entry.note).filter { it.isNotEmpty() }
    val tests = content.registerTests[id].orEmpty()
    val files = entry.attachments.size + occurrence.attachments.size
    WearScreen {
        title(entry.displayTitle)
        item("info") {
            Panel(CardDefaults.cardColors(containerColor = tint.container, contentColor = tint.onContainer)) {
                Text(entry.timeRange, style = MaterialTheme.typography.titleMedium)
                Text(Fmt.longDay(day), style = MaterialTheme.typography.bodySmall)
                val place = listOf(entry.room, entry.teacher).filter { it.isNotEmpty() }
                for (line in place) Text(line, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (notes.isNotEmpty()) {
            section("Note")
            notes.forEachIndexed { index, note -> item("note-$index") { Panel { Text(note, style = MaterialTheme.typography.bodyMedium) } } }
        }
        if (files > 0) note("${plural(files, "1 file", "# file")} in BCW sul telefono")
        if (!entry.isBreak) {
            section("Verifiche")
            items(tests, { "test-${it.id}" }) { test -> RegisterTest(test) }
            item("day-test") {
                Switch("Verifica ${dayPhrase(day)}", store.isManualTest(entry, day), { store.setTest(it, entry, EditScope.Day(day)) })
            }
            item("week-test") {
                Switch("Verifica ogni ${Weekday.lower(entry.weekday)}", entry.isWeeklyTest, { store.setTest(it, entry, EditScope.EveryWeek) })
            }
            note(
                if (tests.isEmpty()) "Le verifiche segnate dai docenti su Classeviva compaiono da sole; qui puoi segnarne altre."
                else "Le verifiche dei docenti arrivano da Classeviva.",
            )
        }
    }
}

/** Una verifica segnata da un docente su Classeviva. */
@Composable
private fun com.bcw.classeviva.wear.ui.components.WearItem.RegisterTest(test: AgendaEvent) = Panel(testCardColors()) {
    Text(test.title, style = MaterialTheme.typography.titleSmall)
    if (test.notes.isNotEmpty() && test.notes != test.title) Text(test.notes, style = MaterialTheme.typography.bodySmall)
    if (test.authorName.isNotEmpty()) Text(test.authorName.nameCased(), style = MaterialTheme.typography.bodySmall)
}

private fun dayPhrase(day: LocalDate): String = when {
    Dates.isToday(day) -> "oggi"
    Dates.isTomorrow(day) -> "domani"
    else -> "il ${Fmt.dayMonth(day)}"
}
