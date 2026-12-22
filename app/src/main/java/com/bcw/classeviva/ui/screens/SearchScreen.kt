package com.bcw.classeviva.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Note
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.smart.SearchDoc
import com.bcw.classeviva.data.smart.SearchIndex
import com.bcw.classeviva.data.smart.SearchKind
import com.bcw.classeviva.data.smart.SharedFile
import com.bcw.classeviva.data.smart.SmartQuery
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.MeaningSearch
import com.bcw.classeviva.data.smart.hasAllLessons
import com.bcw.classeviva.data.smart.isActiveTest
import com.bcw.classeviva.data.smart.loadYearLessons
import com.bcw.classeviva.data.smart.searchIndex
import com.bcw.classeviva.ui.components.AgendaCell
import com.bcw.classeviva.ui.components.BCWFilterChip
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ChevronRight
import com.bcw.classeviva.ui.components.ChipFlow
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.GradeBadge
import com.bcw.classeviva.ui.components.IconBadge
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListHeader
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.LoadingCard
import com.bcw.classeviva.ui.components.RowCaption
import com.bcw.classeviva.ui.components.SegCell
import com.bcw.classeviva.ui.components.StatusBanner
import com.bcw.classeviva.ui.components.SubjectTag
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.delay

private val kinds = listOf("Verifiche" to "test", "Interrogazioni" to "person", "Compiti" to "book", "Comunicazioni" to "megaphone")

/**
 * Ricerca globale su compiti, voti, lezioni, comunicazioni, materiale e note. Si apre dalla barra in cima
 * alla Dashboard: i risultati prendono il posto della pagina. Capisce le frasi (`SmartQuery`): ciò che ha
 * capito sta nei chip sotto la barra, che si tolgono con un tocco.
 */
@Composable
fun SearchScreen(onClose: () -> Unit) {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    var query by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        if (model.didactics.isEmpty()) model.loadDidactics()
    }
    val q = query.trim()
    val prefs = model.preferences
    // Il registro si prepara per la ricerca fuori dal thread principale, e si rifà solo quando cambiano i dati.
    val index by produceState<SearchIndex?>(null, model.agenda, model.grades, model.notices, model.notes, model.didactics, model.lessonsByDay, model.absences, model.subjects) {
        value = model.searchIndex()
    }
    val today = Dates.today()
    val asked = remember(q, index, prefs.smartSearch) { index?.takeIf { q.isNotEmpty() }?.let { if (prefs.smartSearch) it.parse(q, today) else SmartQuery.plain(q) } }
    // Gli argomenti delle lezioni si scaricano solo se servono, quando si smette di scrivere.
    val wantsLessons = asked != null && prefs.smartSearch && q.length >= 4 && (SearchKind.lessons in asked.kinds || asked.kinds.isEmpty() && asked.words.isNotEmpty())
    var loadingLessons by remember { mutableStateOf(false) }
    LaunchedEffect(wantsLessons, q) {
        if (!wantsLessons || model.hasAllLessons()) return@LaunchedEffect
        delay(600)
        loadingLessons = true
        try { model.loadYearLessons() } finally { loadingLessons = false }
    }

    // La ricerca per significato (Impostazioni › Funzioni intelligenti › Motore) si aggiunge a quella per parole. Se tutto
    // resta sul telefono parte da sola quando si smette di scrivere, altrimenti la chiede l'utente.
    val mode = model.smart.meaningSearch
    val meaning = asked?.meaning.orEmpty()
    var requested by rememberSaveable { mutableStateOf("") }
    val searchesMeaning = asked != null && meaning.length >= 3 && (mode == MeaningSearch.automatic || mode == MeaningSearch.onRequest && requested == q)
    var related by remember { mutableStateOf<RelatedState?>(null) }
    LaunchedEffect(searchesMeaning, asked, index, loadingLessons) {
        val search = asked
        val register = index
        if (!searchesMeaning || search == null || register == null) { related = null; return@LaunchedEffect }
        if (related?.query != q) related = RelatedState(q)
        // Le lezioni che stanno arrivando cambierebbero tutto: si aspettano, tranne quando non ne servono.
        if (loadingLessons) return@LaunchedEffect
        if (mode == MeaningSearch.automatic) delay(700)
        try {
            model.smart.related(search, register).collect { related = RelatedState(q, it, isWorking = true) }
            related = related?.copy(isWorking = false)
        } catch (e: EngineException) {
            related = RelatedState(q, related?.docs.orEmpty(), isWorking = false, error = e.message)
        }
    }

    PageScaffold(
        title = "Cerca",
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(Theme.scheme.surface).windowInsetsPadding(WindowInsets.statusBars).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(28.dp)).background(Theme.scheme.surfaceContainerHigh).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) { Icon("arrowBack", contentDescription = "Chiudi la ricerca") }
                    BasicTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        textStyle = Theme.type.style(16).copy(color = Theme.scheme.onSurface),
                        cursorBrush = SolidColor(Theme.scheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            if (query.isEmpty()) Text("Cerca nel registro", style = Theme.type.style(16), color = Theme.scheme.onSurfaceVariant)
                            inner()
                        },
                    )
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon("x", contentDescription = "Cancella") }
                }
            }
        },
        gap = 20.dp,
    ) {
        if (q.isEmpty()) {
            block("kinds") {
                Column {
                    ListHeader("Cerca per tipo")
                    ChipFlow {
                        for ((label, icon) in kinds) FilledTonalButton(onClick = { query = label }) {
                            Icon(icon, size = 18.dp)
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
            if (prefs.smartSearch) block("examples") {
                val subject = model.agenda.firstOrNull { it.isActiveTest && !it.day.isBefore(today) }?.subjectName ?: model.subjects.firstOrNull()?.name
                ListGroup(header = "Prova a scrivere") {
                    val examples = listOfNotNull(
                        subject?.let { "Verifiche di ${SubjectNames.inSentence(it)}" }, "Voti sotto il 6", "Compiti della prossima settimana",
                        "Lezioni di ${Fmt.monthLong(today.minusMonths(1)).lowercase()}",
                    )
                    for (e in examples) item(e) { ListRow(e, leading = { FormIcon("search") }, onClick = { query = e; focusManager.clearFocus() }) }
                }
            }
            val subjects = model.grades.map { it.subjectName }.distinct().sortedWith { a, b -> com.bcw.classeviva.util.byName(a, b) }.take(10)
            if (subjects.isNotEmpty()) block("subjects") {
                Column {
                    ListHeader("Materie")
                    ChipFlow { for (s in subjects) BCWFilterChip(s, false, { query = s }) }
                }
            }
            return@PageScaffold
        }
        val all = index ?: return@PageScaffold
        val search = asked ?: return@PageScaffold
        if (search.terms.isNotEmpty() || search.corrected) block("terms") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (search.corrected) Text("Risultati per \"${search.text.trim()}\"", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                if (search.terms.isNotEmpty()) ChipFlow {
                    for (t in search.terms) InputChip(
                        selected = true, onClick = { query = search.without(t) }, label = { Text(t.label) },
                        leadingIcon = { Icon(t.icon, size = 18.dp) }, trailingIcon = { Icon("x", size = 16.dp, contentDescription = "Togli") },
                        shape = RoundedCornerShape(Theme.radii.s),
                        colors = InputChipDefaults.inputChipColors(
                            selectedContainerColor = Theme.scheme.secondaryContainer, selectedLabelColor = Theme.scheme.onSecondaryContainer,
                            selectedLeadingIconColor = Theme.scheme.onSecondaryContainer, selectedTrailingIconColor = Theme.scheme.onSecondaryContainer,
                        ),
                    )
                }
            }
        }
        var found = all.search(search, today)
        // Nessuno risponde a tutta la frase: le stesse parole, ovunque siano.
        val isLoose = found.isEmpty() && search.hasFilters
        if (isLoose) found = all.search(search.loose(), today)
        val shown = found.values.flatten().mapTo(HashSet()) { it.key }
        val others = related?.docs.orEmpty().filter { it.key !in shown }
        /** Le cose trovate per significato, o a che punto è la ricerca. */
        fun meaningBlocks() {
            val state = related
            if (others.isNotEmpty()) block("related") { SearchGroup(others, if (found.isEmpty()) "Per significato" else "Potrebbero c'entrare", expanded, { expanded = it }, onClose) }
            when {
                state?.error != null -> block("relatedError") { StatusBanner(state.error, "info") }
                state?.isWorking == true -> block("relatedWorking") {
                    val done = model.smart.indexing
                    LoadingCard(if (done == null) "Cerco anche per significato…" else "Leggo il registro per la ricerca per significato: ${(done * 100).toInt()}%. Serve solo la prima volta.")
                }
                state != null && mode == MeaningSearch.onRequest && others.isEmpty() -> block("relatedNone") { StatusBanner("Per significato non c'è altro.", "search") }
                state == null && mode == MeaningSearch.onRequest && meaning.length >= 3 -> block("relatedAsk") {
                    ListGroup { item("ask") { ButtonRow("Cerca anche per significato", "sparkles", { requested = q; focusManager.clearFocus() }, subtitle = "Manda a ${model.smart.cloud.host} solo le parole cercate") } }
                }
            }
        }
        if (found.isEmpty()) {
            if (related != null && (others.isNotEmpty() || related?.isWorking == true) || mode == MeaningSearch.onRequest && meaning.length >= 3) {
                if (related?.isWorking == false && others.isEmpty() || related == null) block("empty") { EmptyState("Nessun risultato per \"$q\"", "search", "Prova con altre parole.") }
                meaningBlocks()
                return@PageScaffold
            }
            if (loadingLessons) block("loading") { LoadingCard("Cerco negli argomenti delle lezioni…") }
            else block("empty") { EmptyState("Nessun risultato per \"$q\"", "search", if (search.terms.isEmpty()) "Controlla l'ortografia o prova con un'altra ricerca." else "Prova a togliere uno dei filtri qui sopra.") }
            return@PageScaffold
        }
        if (isLoose) block("loose") { StatusBanner("Niente risponde a tutta la frase: ecco dove compaiono le parole.", "search") }
        val agenda = listOf(SearchKind.tests, SearchKind.homework, SearchKind.events).flatMap { found[it].orEmpty() }
            .let { if (found.keys.count { k -> k <= SearchKind.events } > 1) all.sorted(it, search, today) else it }
        // Il titolo dice cosa si è cercato: "Verifiche", o "Agenda" se c'è di tutto.
        if (agenda.isNotEmpty()) block("agenda") { SearchGroup(agenda, agenda.map { it.kind }.distinct().singleOrNull()?.title ?: "Agenda", expanded, { expanded = it }, onClose) }
        for ((kind, docs) in found) if (kind > SearchKind.events) block(kind.name) { SearchGroup(docs, kind.title, expanded, { expanded = it }, onClose) }
        if (loadingLessons) block("loading") { LoadingCard("Cerco negli argomenti delle lezioni…") } else meaningBlocks()
    }
}

/** La ricerca per significato della frase `query`. */
private data class RelatedState(val query: String, val docs: List<SearchDoc> = emptyList(), val isWorking: Boolean = true, val error: String? = null)

/** Quanti risultati si vedono per ogni tipo prima di "Mostra tutti". */
private const val SHOWN = 10

/** I risultati di un tipo, nella riga di quel tipo. */
@Composable
private fun SearchGroup(docs: List<SearchDoc>, title: String, expanded: Set<String>, onExpanded: (Set<String>) -> Unit, onClose: () -> Unit) {
    val nav = LocalNavigator.current
    var showsAll by rememberSaveable(title, docs.size) { mutableStateOf(false) }
    ListGroup(header = if (docs.size > SHOWN) "$title · ${docs.size}" else title) {
        for (doc in if (showsAll) docs else docs.take(SHOWN)) item(doc.key) {
            when (val it = doc.item) {
                is AgendaEvent -> AgendaCell(it, expanded, onExpanded, scope = "se", showsDate = true)
                is Grade -> SegCell {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        GradeBadge(it, 44.dp)
                        Column(Modifier.weight(1f)) {
                            SubjectTag(it.subjectName, it.subjectId)
                            RowCaption(listOfNotNull(it.kind, Fmt.shortDay(it.date), it.notes).joinToString(" · "))
                        }
                    }
                }
                is Lesson -> SegCell {
                    SubjectTag(it.subjectName, it.subjectId)
                    Text(it.topic, style = Theme.type.style(15), color = Theme.scheme.onSurface, modifier = Modifier.padding(top = 4.dp))
                    RowCaption(listOf(Fmt.relativeDayName(it.date), it.authorName).filter { t -> t.isNotEmpty() }.joinToString(" · "))
                }
                is Notice -> ListRow(it.title, subtitle = listOfNotNull(it.category, it.publishedAt?.let { d -> Fmt.shortDay(d.toLocalDate()) }).joinToString(" · "), leading = { IconBadge("megaphone", Theme.scheme.primary) },
                    trailing = { ChevronRight() }, onClick = { onCloseAndOpen(nav, onClose, Page.Notice(it.id)) })
                is SharedFile -> ListRow(it.content.name, subtitle = "${it.teacher.name} · ${it.folder}", leading = { IconBadge(it.content.icon, Theme.scheme.tertiary) }, trailing = { ChevronRight() },
                    onClick = { onCloseAndOpen(nav, onClose, Page.Didactics) })
                is Note -> ListRow(it.text, subtitle = "${it.category.singular} · ${Fmt.shortDay(it.date)}", multiline = true, leading = { IconBadge("messageAlert", Theme.colors.poor.color) })
                is Absence -> ListRow(it.kind.title, subtitle = listOfNotNull(Fmt.shortDayWithYear(it.date), it.justificationReason).joinToString(" · "), leading = { IconBadge(it.kind.icon, Theme.scheme.secondary) },
                    trailing = { ChevronRight() }, onClick = { onCloseAndOpen(nav, onClose, Page.Absences) })
            }
        }
        if (docs.size > SHOWN) item("more") { ButtonRow(if (showsAll) "Mostra meno" else "Mostra tutti (${docs.size})", if (showsAll) "chevronUp" else "chevronDown", { showsAll = !showsAll }) }
    }
}

private fun onCloseAndOpen(nav: com.bcw.classeviva.ui.nav.Navigator, onClose: () -> Unit, page: Page) {
    onClose()
    nav.openInYou(page)
}
