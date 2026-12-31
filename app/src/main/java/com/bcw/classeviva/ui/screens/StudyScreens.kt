package com.bcw.classeviva.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.smart.StudyGuide
import com.bcw.classeviva.data.smart.StudyMaterial
import com.bcw.classeviva.data.smart.StudySearch
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.isActiveTest
import com.bcw.classeviva.data.smart.studyGuide
import com.bcw.classeviva.data.smart.studyLessons
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.ui.components.AgendaCell
import com.bcw.classeviva.ui.components.BCWFilterChip
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ChipFlow
import com.bcw.classeviva.ui.components.ConnectedGroup
import com.bcw.classeviva.ui.components.DateBadge
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.GradeBadge
import com.bcw.classeviva.ui.components.IconBadge
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListHeader
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.LoadingCard
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.SegCell
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.StatusBanner
import com.bcw.classeviva.ui.components.StatusChip
import com.bcw.classeviva.ui.components.StudySessionRow
import com.bcw.classeviva.ui.components.Tone
import com.bcw.classeviva.ui.components.heavyText
import com.bcw.classeviva.ui.components.subjectColor
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Quanti argomenti si vedono prima di "Mostra tutti". */
private const val FEW = 6

/**
 * "Cosa studiare" per una verifica: gli argomenti fatti dopo l'ultima verifica della materia, i compiti, il
 * materiale dei docenti e qualche ricerca pronta di video, esercizi e appunti.
 */
@Composable
fun StudyScreen(eventId: Long) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val test = model.agenda.firstOrNull { it.id == eventId }
    var lessons by remember(eventId) { mutableStateOf<List<Lesson>?>(null) }
    var error by remember(eventId) { mutableStateOf<String?>(null) }
    var showsAll by rememberSaveable(eventId) { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(eventId, model.client, model.lastUpdated, attempt) {
        val t = test ?: return@LaunchedEffect
        try {
            lessons = model.studyLessons(t)
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lessons = lessons ?: emptyList()
            error = e.message
        }
        if (model.didactics.isEmpty()) model.loadDidactics()
    }
    PageScaffold(title = "Cosa studiare", onRefresh = { model.refreshAll(); attempt += 1 }, gap = 24.dp) {
        if (test == null) {
            block("gone") { EmptyState("Verifica non trovata", "test", "Forse il docente l'ha tolta dal registro.") }
            return@PageScaffold
        }
        val guide = lessons?.let { model.studyGuide(test, it) }
        block("hero") {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.surfaceContainer).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val color = subjectColor(test.subjectId)
                    Shaped("cookie9Sided", color.copy(alpha = 0.2f), 52.dp) { Icon("test", size = 26.dp, tint = color) }
                    Column(Modifier.weight(1f)) {
                        Text(SubjectNames.short(test.title), style = Theme.type.display(24, lineHeight = 30.sp), color = Theme.scheme.onSurface)
                        Text(Fmt.longDay(test.day), style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
                    }
                }
                Text(test.notes, style = Theme.type.style(15), color = Theme.scheme.onSurface)
                ChipFlow {
                    val days = Dates.daysBetween(Dates.today(), test.day)
                    StatusChip(when { days < 0 -> "Già fatta"; days == 0L -> "Oggi"; days == 1L -> "Domani"; else -> "Tra $days giorni" }, "calendarClock", Tone.tertiary)
                    if (!test.isActiveTest) StatusChip("Non si fa più quel giorno", "calendarMinus", Tone.poor)
                    val left = model.studyPlan.sessions.count { it.test.id == test.id && !it.isDone }
                    if (left > 0) StatusChip(if (left == 1) "1 sessione da fare" else "$left sessioni da fare", "target")
                }
            }
        }
        error?.let { block("error") { StatusBanner("Non riesco a leggere le lezioni: $it") } }
        if (guide == null) {
            block("loading") { LoadingCard("Leggo le lezioni…") }
            return@PageScaffold
        }
        block("lessons") {
            // Quelli di cui parla il testo della verifica per primi: sono quasi certamente da sapere.
            val sorted = guide.lessons.sortedByDescending { it.isMentioned }
            val shown = if (showsAll) sorted else sorted.take(FEW)
            val since = guide.previousTest?.let { "Dopo l'ultima verifica, del ${Fmt.dayMonth(it)}." } ?: "Dal ${Fmt.dayMonth(guide.from)}: prima non risulta un'altra verifica."
            Column {
                ListGroup(header = "Argomenti a lezione", footer = if (guide.lessons.isEmpty()) null else since + if (test.day.isAfter(Dates.today())) " L'elenco si aggiorna con le prossime lezioni." else "") {
                    if (guide.lessons.isEmpty()) item("none") { ListRow("Nessun argomento sul registro", subtitle = since, leading = { FormIcon("bookText") }, multiline = true) }
                    for (l in shown) item(l.lesson.id) {
                        SegCell {
                            Text(l.lesson.topic, style = Theme.type.style(15), color = Theme.scheme.onSurface)
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(Fmt.relativeShortDayName(l.lesson.date), style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                                if (l.isMentioned) Pill("Nel testo della verifica", color = Theme.scheme.tertiary, small = true)
                            }
                        }
                    }
                    if (sorted.size > FEW) item("more") {
                        ButtonRow(if (showsAll) "Mostra meno" else "Mostra tutti (${sorted.size})", if (showsAll) "chevronUp" else "chevronDown", { showsAll = !showsAll })
                    }
                }
            }
        }
        if (guide.homework.isNotEmpty()) block("homework") {
            ListGroup(header = "Compiti da ripassare") {
                for (e in guide.homework.take(8)) item(e.id) { AgendaCell(e, expanded, { expanded = it }, scope = "study", showsDate = true) }
            }
        }
        if (guide.grades.isNotEmpty()) block("grades") {
            ListGroup(header = "Voti su argomenti simili") {
                for (g in guide.grades) item(g.id) {
                    ListRow(g.notes ?: g.skillDescription ?: g.kind, subtitle = "${g.kind} · ${Fmt.shortDayWithYear(g.date)}", leading = { GradeBadge(g, 44.dp) }, multiline = true)
                }
            }
        }
        if (guide.materials.isNotEmpty()) block("materials") { Materials(guide.materials) }
        if (guide.searches.isNotEmpty()) block("searches") {
            var kind by rememberSaveable { mutableStateOf(StudySearch.video) }
            Column {
                ListHeader("Cerca altro materiale")
                ConnectedGroup(StudySearch.entries, kind, { kind = it }, Modifier.padding(bottom = 8.dp)) { k, checked ->
                    Icon(k.icon, size = 18.dp, tint = if (checked) Theme.scheme.onPrimary else Theme.scheme.onSurfaceVariant)
                    Text(k.title, Modifier.padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ListGroup(footer = "Si apre una ricerca su ${if (kind == StudySearch.video) "YouTube" else "Google"} con le parole prese dal registro. BCW non conosce i risultati: controlla che siano affidabili.") {
                    for (s in guide.searches) item(s) {
                        ListRow(s, leading = { FormIcon(kind.icon, Theme.scheme.primary) }, onClick = { ui.openUrl(StudyGuide.searchURL(s, kind)) }, trailing = { Icon("externalLink", size = 20.dp, tint = Theme.scheme.onSurfaceVariant) })
                    }
                }
            }
        }
    }
}

/** I file condivisi dai docenti della materia: si aprono come in Materiale didattico. */
@Composable
private fun Materials(materials: List<StudyMaterial>) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf<Long?>(null) }
    var text by remember { mutableStateOf<Pair<String, String>?>(null) }
    ListGroup(header = "Materiale dei docenti") {
        for (m in materials) item(m.content.id) {
            ListRow(
                m.content.name, leading = { FormIcon(m.content.icon) },
                subtitle = listOfNotNull(m.folder, m.content.sharedAt?.let { Fmt.shortDay(it.toLocalDate()) }).joinToString(" · "),
                onClick = {
                    if (opening == null) scope.launch {
                        opening = m.content.id
                        try {
                            when (val item = model.openDidacticContent(m.content)) {
                                is AppModel.DidacticItem.Link -> ui.openUrl(item.url)
                                is AppModel.DidacticItem.Text -> text = m.content.name to item.text
                                is AppModel.DidacticItem.File -> ui.open(model, item.file)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ui.toast(e.message ?: "Impossibile aprire il file.")
                        } finally {
                            opening = null
                        }
                    }
                },
                trailing = {
                    if (opening == m.content.id) LoadingIndicator(Modifier.size(28.dp))
                    else if (m.isMentioned) Pill("In tema", color = Theme.scheme.tertiary, small = true)
                },
            )
        }
    }
    text?.let { (title, body) ->
        AlertDialog(onDismissRequest = { text = null }, confirmButton = { PrimaryButton(onClick = { text = null }) { Text("Fine") } },
            title = { Text(title) }, text = { SelectionContainer { Text(body) } })
    }
}

/** Il piano di studio: le sessioni giorno per giorno, le settimane pesanti e i giorni liberi. */
@Composable
fun StudyPlanScreen() {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    val prefs = model.preferences
    val plan = model.studyPlan
    PageScaffold(title = "Piano di studio", onRefresh = { model.refreshAll() }, gap = 24.dp) {
        if (plan.tests.isEmpty()) {
            block("empty") { EmptyState("Nessuna verifica in arrivo", "target", "Quando un docente ne segna una, BCW distribuisce lo studio nei giorni prima.") }
            return@PageScaffold
        }
        for (heavy in plan.heavy) block("heavy-${heavy.from}") {
            val (title, text) = heavyText(heavy)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.tertiaryContainer).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon("alertTriangle", tint = Theme.scheme.onTertiaryContainer)
                Column(Modifier.weight(1f)) {
                    Text(title, style = Theme.type.style(16, 600), color = Theme.scheme.onTertiaryContainer)
                    Text(text, style = Theme.type.style(14), color = Theme.scheme.onTertiaryContainer)
                }
            }
        }
        if (plan.isEmpty) block("done") { EmptyState("Per ora niente da studiare", "checkSeal", "Il piano comincia circa una settimana prima di ogni verifica.") }
        for ((day, sessions) in plan.byDay) block("day-$day") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DateBadge(day, today = Dates.isToday(day))
                Column(Modifier.weight(1f)) {
                    Text(Fmt.relativeDayName(day), style = Theme.type.style(16, 600), color = Theme.scheme.onSurface, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
                    ListGroup { for (s in sessions) item(s.test.id) { StudySessionRow(s) } }
                }
            }
        }
        block("tests") {
            ListGroup(header = "Verifiche in arrivo") {
                for (t in plan.tests) item(t.id) {
                    NavigationRow(SubjectNames.short(t.title), { nav.push(Page.Study(t.id)) }, subtitle = Fmt.relativeDayName(t.day), leading = { IconBadge("test", subjectColor(t.subjectId)) })
                }
            }
        }
        block("days") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ListHeader("Giorni liberi")
                ChipFlow { for (d in 1..7) BCWFilterChip(Weekday.shortName(d), d in prefs.studyDaysOff, { prefs.toggleStudyDayOff(d) }) }
                ListFooter("Nei giorni scelti non si studia, se c'è un altro giorno. Il piano riparte ogni giorno da oggi: ciò che non hai fatto si sposta da solo.")
            }
        }
    }
}
