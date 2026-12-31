package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.NoticeReader
import com.bcw.classeviva.data.smart.TestTopic
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.SmartAssistant
import com.bcw.classeviva.data.smart.engine.SmartDebug
import com.bcw.classeviva.data.smart.engine.SmartDetail
import com.bcw.classeviva.data.smart.engine.SmartPrompts
import com.bcw.classeviva.data.smart.engine.SmartTask
import com.bcw.classeviva.data.smart.engine.SmartValue
import com.bcw.classeviva.data.smart.isActiveTest
import com.bcw.classeviva.data.timetable.EffectiveSubjects
import com.bcw.classeviva.data.timetable.TimetableEvidence
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.data.timetable.lessonKey
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Collapsible
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.Gap
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.SegCell
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.Stepper
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.ValueRow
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
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOG = "log"

/**
 * Impostazioni › Debug › Modello (richiesta dell'utente, 5.0): che cosa si chiede al modello, con quali parametri e che
 * cosa vede, da leggere, cambiare e provare. `part` è una domanda (`SmartTask`), il registro o, se manca, la pagina
 * principale. Le modifiche stanno in `SmartDebug` e valgono subito; ciò che BCW ha già letto si rifà con "Rileggi tutto".
 */
@Composable
fun DebugModelScreen(part: String?) {
    val task = SmartTask.entries.firstOrNull { it.name == part }
    when {
        task != null -> TaskPage(task)
        part == LOG -> LogPage()
        else -> ModelPage()
    }
}

/** La voce nel menu di debug. */
@Composable
internal fun ModelSection() {
    val nav = LocalNavigator.current
    ListGroup(header = "Modello", footer = "Le domande cambiate restano salvate su questo telefono finché non le ripristini.") {
        item {
            NavigationRow("Domande e parametri", { nav.push(Page.DebugModel()) }, leading = { FormIcon("memory") },
                subtitle = if (SmartDebug.tuning.isDefault) "Il prompt, i valori e ciò che il modello vede" else "Hai cambiato qualcosa")
        }
        item { NavigationRow("Ultime domande", { nav.push(Page.DebugModel(LOG)) }, subtitle = "Con la risposta, così com'è", leading = { FormIcon("history") }) }
    }
}

// MARK: - Pagina principale

private val SmartTask.icon: String
    get() = when (this) {
        SmartTask.events -> "test"
        SmartTask.phrases -> "bookText"
        SmartTask.timetable -> "timetable"
        SmartTask.subjects -> "library"
        SmartTask.notices -> "megaphone"
        SmartTask.similar -> "target"
        SmartTask.search -> "search"
    }

private fun engineName(id: String?, smart: SmartAssistant): String = when {
    id == null -> "Solo regole"
    id == smart.nano.id -> "Gemini Nano"
    id == smart.gemma.id -> "Gemma 4"
    id.startsWith("cloud-") -> smart.cloud.model
    else -> id
}

@Composable
private fun ModelPage() {
    val asker = rememberAsker()
    PageScaffold(title = "Modello", modifier = Modifier.imePadding(), gap = 24.dp) {
        block("engine") { EngineState() }
        block("tasks") { TaskList() }
        block("values") { Values(SmartValue.entries.filter { it.tasks.isEmpty() }, "Parametri", "Con temperatura 0 e Top-K 1 la stessa domanda ha sempre la stessa risposta: è ciò che serve a BCW. Cambiando contesto o processori Gemma riparte.") }
        block("actions") { Actions() }
        block("free") { FreeQuestion(asker) }
    }
}

@Composable
private fun EngineState() {
    val smart = LocalModel.current.smart
    var android by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { smart.nano.check() }
    LaunchedEffect(smart.nano.state) { android = smart.nano.describe() }
    val generator = smart.generator()
    ListGroup(
        header = "Al lavoro",
        footer = generator?.let(smart::errorOf) ?: if (PlusStore.isUnlocked) if (smart.isPaused) "Con il risparmio energetico i modelli del telefono non lavorano." else "Download, consenso e chiave si gestiscono in Funzioni intelligenti › Modello." else "Senza BCW+ i modelli non lavorano.",
    ) {
        item("kind") {
            ListRow("Motore", leading = { FormIcon("tune") }, trailing = {
                // Il servizio online vuole prima il consenso, che si dà nelle Impostazioni.
                SelectButton(EngineKind.entries.filter { it != EngineKind.cloud || smart.hasConsent || smart.chosen == it }.map { it to it.title }, smart.chosen, smart::choose)
            })
        }
        if (smart.effective == EngineKind.device && smart.deviceModels.size > 1) item("model") {
            ListRow("Modello", leading = { FormIcon("memory") }, trailing = { SelectButton(smart.deviceModels.map { it to it.title }, smart.deviceModel!!, smart::choose) })
        }
        item("generator") { ValueRow("Risponde adesso", if (smart.isPaused) "In pausa" else engineName(generator?.id, smart), icon = "sparkles") }
        item("nano") {
            ValueRow("Gemini Nano", when (smart.nano.state) {
                GeminiNano.State.unknown -> "Controllo…"
                GeminiNano.State.unavailable -> "Non c'è"
                GeminiNano.State.downloadable -> "Da scaricare"
                GeminiNano.State.downloading -> "In arrivo"
                GeminiNano.State.ready -> if (smart.nano.isPreview) "In prova" else "Pronto"
            }, icon = "android")
        }
        item("nano-android") { ListRow("Gemini Nano secondo Android", subtitle = android ?: "Controllo…", leading = { FormIcon("info") }) }
        item("gemma") {
            ValueRow("Gemma 4", when (smart.gemma.state) {
                GemmaModel.State.Missing -> if (smart.gemma.isSupported) "Da scaricare" else "Non supportato"
                is GemmaModel.State.Waiting -> "In attesa"
                is GemmaModel.State.Downloading -> "In arrivo"
                is GemmaModel.State.Paused -> "Sospeso"
                GemmaModel.State.Checking -> "Controllo…"
                GemmaModel.State.Ready -> if (smart.gemma.isLoaded) "In memoria" else "Pronto"
                is GemmaModel.State.Failed -> "Errore"
            }, icon = "download")
        }
        if (smart.gemma.isLoaded) item("unload") { ButtonRow("Libera la memoria", "x", { smart.gemma.unloadSoon() }, subtitle = "Gemma riparte alla prossima domanda") }
    }
}

@Composable
private fun TaskList() {
    val nav = LocalNavigator.current
    ListGroup(header = "Domande", footer = "Tocca una domanda per leggere e cambiare il prompt, vedere quali dati riceve il modello e provarla.") {
        for (task in SmartTask.entries) item(task.name) {
            NavigationRow(
                task.title, { nav.push(Page.DebugModel(task.name)) }, leading = { FormIcon(task.icon, if (SmartDebug.isChanged(task)) Theme.scheme.primary else Theme.scheme.onSurfaceVariant) },
                subtitle = when {
                    task in SmartDebug.tuning.off -> "Spenta: decidono le regole"
                    SmartDebug.isChanged(task) -> "Cambiata"
                    else -> task.detail
                },
            )
        }
    }
}

private fun SmartValue.text(number: Int): String = when (this) {
    SmartValue.temperature, SmartValue.topP -> String.format(Locale.ITALIAN, "%.1f", number / 10.0)
    SmartValue.threads -> if (number == 0) "Auto" else "$number"
    SmartValue.idle -> "$number s"
    else -> "$number"
}

private val SmartValue.hint: String?
    get() = when (this) {
        SmartValue.temperature -> "Quanto si allontana dalla risposta più probabile"
        SmartValue.topK -> "Tra quante parole sceglie"
        SmartValue.topP -> "Non vale per Gemini Nano"
        SmartValue.contextSize -> "Domanda e risposta insieme, in token"
        SmartValue.threads -> "Quanti ne usa sul telefono"
        SmartValue.idle -> "Dopo l'ultima domanda"
        SmartValue.pastDays, SmartValue.phraseDays, SmartValue.testDays -> "Contando da oggi"
        else -> null
    }

@Composable
private fun NumberRow(title: String, number: Int, default: Int, range: IntRange, step: Int, hint: String?, text: (Int) -> String, onChange: (Int) -> Unit) {
    ListRow(title, subtitle = if (number != default) "Di serie ${text(default)}" else hint, titleColor = if (number != default) Theme.scheme.primary else null, trailing = {
        Stepper(text(number), { onChange((number - step).coerceIn(range)) }, { onChange((number + step).coerceIn(range)) }, canMinus = number > range.first, canPlus = number < range.last)
    })
}

@Composable
private fun Values(values: List<SmartValue>, header: String, footer: String) {
    ListGroup(header = header, footer = footer) {
        for (v in values) item(v.name) { NumberRow(v.title, SmartDebug.tuning[v], v.default, v.range, v.step, v.hint, v::text) { SmartDebug[v] = it } }
    }
}

@Composable
private fun Actions() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val nav = LocalNavigator.current
    ListGroup(header = "Azioni", footer = "Le risposte avute con le domande di serie restano da parte: ripristinandole BCW non deve chiedere tutto di nuovo.") {
        item("again") {
            ButtonRow("Rileggi tutto", "refresh", {
                // Nello scope dell'app: continua anche uscendo da qui.
                model.scope.launch { model.smart.askAgain() }
                ui.toast(if (model.smart.canWrite) "Il modello rilegge agenda e voti" else "Nessun modello al lavoro")
            }, subtitle = "Rifà le domande con ciò che hai cambiato")
        }
        item("log") { NavigationRow("Ultime domande", { nav.push(Page.DebugModel(LOG)) }, leading = { FormIcon("history") }) }
        if (!SmartDebug.tuning.isDefault) item("reset") {
            ButtonRow("Ripristina domande e parametri", "arrowUturn", { SmartDebug.reset(); model.smart.refresh(); ui.toast("Tutto come di serie") }, destructive = true)
        }
    }
}

// MARK: - Prove

private class Answer(val text: String?, val error: String?, val millis: Long, val understood: List<Pair<String, String>>)

/** Fa una domanda e tiene la risposta. Sta nella pagina, non nella card: scorrendo via la card la risposta resta. */
private class Asker(private val smart: SmartAssistant, private val scope: CoroutineScope) {
    var working by mutableStateOf(false)
        private set
    var answer by mutableStateOf<Answer?>(null)
        private set

    fun ask(task: SmartTask?, prompt: String, maxTokens: Int, read: (String) -> List<Pair<String, String>>) {
        working = true
        scope.launch {
            val start = System.nanoTime()
            fun millis() = (System.nanoTime() - start) / 1_000_000
            answer = try {
                val text = smart.ask(task, prompt, maxTokens)
                Answer(text, null, millis(), read(text))
            } catch (e: EngineException) {
                Answer(null, e.message, millis(), emptyList())
            } finally {
                working = false
            }
        }
    }
}

@Composable
private fun rememberAsker(): Asker {
    val smart = LocalModel.current.smart
    val scope = rememberCoroutineScope()
    return remember { Asker(smart, scope) }
}

private fun seconds(millis: Long) = String.format(Locale.ITALIAN, "%.1f s", millis / 1000.0)

@Composable
private fun ColumnScope.Label(text: String) = Text(text, style = Theme.type.style(13, 600), color = Theme.scheme.onSurfaceVariant)

/** Domande e risposte così come sono, a capo comprese. */
@Composable
private fun Raw(text: String) = Text(text, style = Theme.type.style(13).copy(fontFamily = FontFamily.Monospace))

@Composable
private fun AnswerView(answer: Answer) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (answer.text == null) {
            Text(answer.error.orEmpty(), style = Theme.type.style(14), color = Theme.scheme.error)
            return@Column
        }
        if (answer.understood.isNotEmpty()) {
            Label("BCW ha capito")
            for ((what, meaning) in answer.understood) Column {
                Text(what, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, maxLines = 2)
                Text(meaning, style = Theme.type.style(15, 550))
            }
        }
        Label("Risposta in ${seconds(answer.millis)}")
        Raw(answer.text)
        TextButton(onClick = { ui.copy(answer.text) }) { Text("Copia") }
    }
}

@Composable
private fun FreeQuestion(asker: Asker) {
    var text by rememberSaveable { mutableStateOf("") }
    ListGroup(header = "Domanda libera", footer = "Va al modello così com'è, senza i tuoi dati. La risposta si ferma a 256 token.") {
        item("question") {
            SegCell {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Domanda") }, minLines = 2)
                Gap(8.dp)
                PrimaryButton(onClick = { asker.ask(null, text.trim(), 256) { emptyList() } }, enabled = !asker.working && text.isNotBlank()) { Text(if (asker.working) "Aspetto la risposta…" else "Chiedi") }
            }
        }
        asker.answer?.let { answer -> item("answer") { SegCell { AnswerView(answer) } } }
    }
}

// MARK: - Una domanda

/** Che cosa finisce in ogni posto tra graffe. */
private val SLOTS = mapOf(
    "{avvisi}" to "I testi degli avvisi, numerati",
    "{giorno}" to "Il giorno della settimana",
    "{materie}" to "I nomi delle materie",
    "{ore}" to "Per ogni ora, quante settimane c'è stata ogni materia",
    "{titolo}" to "Il titolo della comunicazione",
    "{frasi}" to "Solo le frasi con una data, numerate",
    "{materia}" to "La materia della prossima verifica",
    "{argomento}" to "L'argomento della prossima verifica",
    "{prove}" to "Gli argomenti delle prove già fatte, mai i voti",
    "{ricerca}" to "Le parole cercate",
)

@Composable
private fun TaskPage(task: SmartTask) {
    val asker = rememberAsker()
    val lessons = if (task == SmartTask.timetable) rememberTaught() else null
    PageScaffold(title = task.title, modifier = Modifier.imePadding(), gap = 24.dp) {
        block("on") {
            val tuning = SmartDebug.tuning
            ListGroup(footer = "${task.detail}.") {
                item("on") { ToggleRow("Chiedi al modello", task !in tuning.off, { SmartDebug[task] = it }, icon = task.icon, subtitle = if (task in tuning.off) "Decidono solo le regole" else null) }
                if (SmartDebug.isChanged(task)) item("restore") { ButtonRow("Ripristina questa domanda", "arrowUturn", { SmartDebug.restore(task) }) }
            }
        }
        block("prompt") { PromptEditor(task) }
        block("sees") { Seen(task) }
        block("limits") {
            ListGroup(header = "Limiti", footer = "Una risposta troppo lunga si interrompe. Gemini Nano non va oltre 256 token.") {
                for (v in SmartValue.entries.filter { task in it.tasks }) item(v.name) { NumberRow(v.title, SmartDebug.tuning[v], v.default, v.range, v.step, v.hint, v::text) { SmartDebug[v] = it } }
                item("tokens") { NumberRow("Risposta al massimo", SmartDebug.tuning.maxTokens(task), task.maxTokens, 20..1000, 20, "In token", Int::toString) { SmartDebug.setTokens(task, it) } }
            }
        }
        block("trial") { if (lessons != null) TimetableTrial(lessons, asker) else TextTrial(task, asker) }
    }
}

@Composable
private fun PromptEditor(task: SmartTask) {
    val prompt = SmartDebug.tuning.prompt(task)
    val missing = task.slots.filter { it !in prompt }
    ListGroup(header = "Prompt", footer = "Le parole tra graffe sono il posto dei dati. BCW capisce solo risposte nel formato chiesto qui.") {
        item("prompt") {
            SegCell {
                OutlinedTextField(
                    prompt, { SmartDebug.set(task, it) }, Modifier.fillMaxWidth(), textStyle = Theme.type.style(14), isError = missing.isNotEmpty(),
                    supportingText = if (missing.isEmpty()) null else ({ Text("Manca ${missing.joinToString(" e ")}: il modello non vede quei dati.") }),
                )
                if (prompt != task.prompt) TextButton(onClick = { SmartDebug.set(task, task.prompt) }) { Text("Torna al prompt di serie") }
            }
        }
    }
}

@Composable
private fun Seen(task: SmartTask) {
    val details = SmartDetail.entries.filter { it.task == task }
    ListGroup(
        header = "Cosa vede il modello",
        footer = "Mai i voti né i dati dell'account." + if (details.any { it.local }) " Materia, docente e giorno vanno solo a un modello sul telefono, mai al servizio online." else "",
    ) {
        for (slot in task.slots) item(slot) { ListRow(SLOTS.getValue(slot), subtitle = slot, leading = { FormIcon("eye") }) }
        for (d in details) item(d.name) { ToggleRow(d.title, SmartDebug.tuning.shows(d), { SmartDebug[d] = it }, icon = if (SmartDebug.tuning.shows(d)) "eye" else "eyeOff") }
    }
}

/** Una prova con i testi scritti a mano, d'esempio o presi dal registro. */
private class Trial(
    val label: String, val example: String,
    val register: ((AppModel) -> List<String>)? = null,
    val prompt: (List<String>) -> String,
    val read: (answer: String, lines: List<String>) -> List<Pair<String, String>>,
)

private const val NOT_UNDERSTOOD = "Non capito: decidono le regole"

private fun trialOf(task: SmartTask): Trial = when (task) {
    SmartTask.events -> Trial(
        "Un avviso per riga", "Verifica di storia sul Risorgimento\nSentirò chi manca sul capitolo 4\nPortare il modulo firmato per la gita",
        { m -> m.registerAgenda.sortedBy { abs(Dates.daysBetween(Dates.today(), it.day)) }.take(SmartDebug.tuning[SmartValue.batch]).sortedBy { it.day }.map { SmartPrompts.event(it, m.smart.generator()?.isRemote == true) } },
        SmartPrompts::classify,
    ) { answer, lines ->
        val kinds = SmartPrompts.readClasses(answer, lines.size)
        lines.mapIndexed { i, t -> t to when (kinds[i]) { AgendaKind.test -> "Verifica"; AgendaKind.homework -> "Compito"; AgendaKind.event -> "Evento"; null -> NOT_UNDERSTOOD } }
    }
    SmartTask.phrases -> Trial(
        "Un evento per riga", "INCONTRO ESPERTO SICUREZZA STRADALE\nFoto annuario palestra",
        { m -> m.registerAgenda.filter { it.kind == AgendaKind.event && it.notes.isNotBlank() }.sortedBy { abs(Dates.daysBetween(Dates.today(), it.day)) }.take(SmartDebug.tuning[SmartValue.batch]).map { it.notes } },
        SmartPrompts::phrases,
    ) { answer, lines ->
        val said = SmartPrompts.readPhrases(answer, lines)
        lines.mapIndexed { i, t -> t to said[i].orEmpty().ifEmpty { "Scartata: resta il testo dell'avviso" } }
    }
    SmartTask.subjects -> Trial(
        "Una materia per riga", "Lingua e cultura greca\nTecnologie e progettazione di sistemi informatici",
        { m -> m.subjects.map { it.registerName } }, SmartPrompts::subjectNames,
    ) { answer, lines ->
        val names = SmartPrompts.readSubjectNames(answer, lines)
        lines.mapIndexed { i, t -> t to (names[i] ?: "Scartato: resta il nome lungo") }
    }
    SmartTask.notices -> Trial(
        "Il titolo, poi una frase per riga", "Viaggio di istruzione a Napoli\nIl saldo va versato entro il 12 marzo\nIl ritrovo è il 20 marzo alle 7:30 davanti alla scuola",
        { m ->
            m.notices.firstNotNullOfOrNull { n ->
                NoticeReader.read(n.title, emptyList(), n.publishedAt?.toLocalDate() ?: Dates.today()).doubts.takeIf { it.isNotEmpty() }?.let { d -> listOf(n.title) + d.map { it.quote } }
            }.orEmpty()
        },
        { SmartPrompts.noticeDates(it.first(), it.drop(1)) },
    ) { answer, lines ->
        val actions = SmartPrompts.readNoticeDates(answer, lines.size - 1)
        lines.drop(1).mapIndexed { i, t -> t to (actions[i]?.title ?: "Nessun promemoria") }
    }
    SmartTask.similar -> Trial(
        "Materia, argomento, poi una prova per riga", "Storia\nLa Seconda guerra mondiale\nIl Risorgimento\nIl fascismo in Italia\nLa Prima guerra mondiale",
        { m ->
            m.agenda.filter { it.isActiveTest && !it.day.isBefore(Dates.today()) }.sortedBy { it.day }.firstNotNullOfOrNull { t ->
                val topic = TestTopic.of(t.notes) ?: return@firstNotNullOfOrNull null
                m.smart.pastTopics(t).takeIf { it.size >= 2 }?.let { past -> listOf(t.subjectName.orEmpty(), topic) + past.map { it.second } }
            }.orEmpty()
        },
        { SmartPrompts.similar(it.getOrElse(1) { "" }, it.first(), it.drop(2)) },
    ) { answer, lines ->
        val past = lines.drop(2)
        SmartPrompts.readNumbers(answer, past.size).map { past[it] to "Da ripassare" }.ifEmpty { listOf(lines.getOrElse(1) { "" } to "Nessuna prova vicina") }
    }
    SmartTask.search -> Trial("Che cosa cerchi", "treno a vapore", null, { SmartPrompts.related(it.joinToString(" ")) }) { answer, lines ->
        val query = lines.joinToString(" ")
        listOf(query to SmartPrompts.readRelated(answer, query).joinToString(", ").ifEmpty { "Nessuna parola in più" })
    }
    SmartTask.timetable -> error("Ha la sua prova: TimetableTrial")
}

@Composable
private fun TextTrial(task: SmartTask, asker: Asker) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val trial = remember(task) { trialOf(task) }
    var text by rememberSaveable(task) { mutableStateOf(trial.example) }
    val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
    val prompt = if (lines.isEmpty()) "" else trial.prompt(lines)
    ListGroup(header = "Prova", footer = "Usa il motore al lavoro e ciò che hai cambiato qui sopra, senza toccare i dati di BCW.") {
        item("text") {
            SegCell {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(trial.label) })
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(onClick = { asker.ask(task, prompt, SmartDebug.tuning.maxTokens(task)) { trial.read(it, lines) } }, enabled = !asker.working && lines.isNotEmpty()) { Text(if (asker.working) "Aspetto…" else "Chiedi") }
                    trial.register?.let { register ->
                        TextButton(onClick = {
                            // Un testo su più righe sarebbe più di un avviso.
                            val found = register(model).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
                            if (found.isEmpty()) ui.toast("Nel registro non c'è niente di adatto") else text = found.joinToString("\n")
                        }) { Text("Prendi dal registro") }
                    }
                }
            }
        }
        item("prompt") { FullPrompt(prompt) }
        asker.answer?.let { answer -> item("answer") { SegCell { AnswerView(answer) } } }
    }
}

/** La domanda come arriva al modello, con i dati al loro posto. */
@Composable
private fun FullPrompt(prompt: String) {
    val ui = LocalUi.current
    var open by rememberSaveable { mutableStateOf(false) }
    SegCell(onClick = { open = !open }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Domanda completa", style = Theme.type.style(16, 500), modifier = Modifier.weight(1f))
            Text("${prompt.length} lettere", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
            Icon(if (open) "chevronUp" else "chevronDown", size = 20.dp, tint = Theme.scheme.onSurfaceVariant)
        }
        Collapsible(open) {
            Gap(8.dp)
            Raw(prompt)
            TextButton(onClick = { ui.copy(prompt) }) { Text("Copia") }
        }
    }
}

/** Le lezioni già scaricate e, appena pronto, ciò che il modello ne vede. */
private class Taught(val lessons: List<Lesson>, val evidence: TimetableEvidence?)

@Composable
private fun rememberTaught(): Taught {
    val model = LocalModel.current
    val byDay = model.lessonsByDay
    val lessons = remember(byDay) { byDay.values.flatten() }
    val evidence by produceState<TimetableEvidence?>(null, lessons) {
        value = if (lessons.isEmpty()) null else withContext(Dispatchers.Default) { TimetableEvidence(EffectiveSubjects.resolve(lessons, model.subjects)) }
    }
    return Taught(lessons, evidence)
}

/** L'orario di un giorno, dalle lezioni già scaricate. */
@Composable
private fun TimetableTrial(taught: Taught, asker: Asker) {
    val model = LocalModel.current
    val scope = rememberCoroutineScope()
    var weekday by rememberSaveable { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    val lessons = taught.lessons
    val days = taught.evidence?.weekdays.orEmpty()
    ListGroup(header = "Prova", footer = "Con le lezioni già scaricate; il generatore dell'orario ne scarica molte di più. Le ore che mancano, o poco credibili, le decidono le regole.") {
        item("lessons") {
            ButtonRow(if (loading) "Scarico le lezioni…" else "Scarica le ultime 8 settimane", "download", {
                loading = true
                scope.launch { try { model.ensureLessons(Dates.today().minusWeeks(8), Dates.today()) } finally { loading = false } }
            }, enabled = !loading, subtitle = "${lessons.size} lezioni pronte")
        }
        val current = taught.evidence
        if (current == null || days.isEmpty()) return@ListGroup
        val day = weekday.takeIf { it in days } ?: days.first()
        val prompt = current.prompt(day)
        item("day") { ListRow("Giorno", leading = { FormIcon("calendarDay") }, trailing = { SelectButton(days.map { it to Weekday.name(it) }, day, { weekday = it }) }) }
        item("ask") {
            ButtonRow(if (asker.working) "Aspetto la risposta…" else "Chiedi", "send", {
                val names = lessons.associate { lessonKey(it) to it.subjectName }
                asker.ask(SmartTask.timetable, prompt, SmartDebug.tuning.maxTokens(SmartTask.timetable)) { text ->
                    current.choices(day, text).entries.sortedBy { it.key.second }.map { (slot, keys) -> "${slot.second}ª ora" to keys.joinToString(" e ") { names[it] ?: it }.ifEmpty { "Nessuna lezione" } }
                }
            }, enabled = !asker.working)
        }
        item("prompt") { FullPrompt(prompt) }
        asker.answer?.let { answer -> item("answer") { SegCell { AnswerView(answer) } } }
    }
}

// MARK: - Ultime domande

@Composable
private fun LogPage() {
    val smart = LocalModel.current.smart
    val log = SmartDebug.log
    PageScaffold(title = "Ultime domande") {
        block("info") {
            ListGroup(footer = "Solo in memoria, finché BCW resta aperta: dentro ci sono i testi del tuo registro.") {
                item("clear") { ButtonRow("Svuota", "trash", { SmartDebug.clearLog() }, enabled = log.isNotEmpty(), subtitle = when (log.size) { 0 -> if (DebugOverrides.menuVisible) "Nessuna domanda finora" else "Si raccolgono con il menu di debug visibile"; 1 -> "Una domanda"; else -> "${log.size} domande" }) }
            }
        }
        if (log.isNotEmpty()) block("questions") {
            ListGroup {
                for (q in log) item("${q.id}") {
                    var open by rememberSaveable { mutableStateOf(false) }
                    SegCell(onClick = { open = !open }) {
                        Text(q.task?.title ?: "Domanda libera", style = Theme.type.style(16, 500))
                        Text("${Fmt.time(q.time)} · ${engineName(q.engine, smart)} · ${seconds(q.millis)}", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
                        if (q.error != null) Text(q.error, style = Theme.type.style(14), color = Theme.scheme.error)
                        Collapsible(open) {
                            Gap(12.dp)
                            QuestionText(q)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionText(q: SmartDebug.Question) {
    val ui = LocalUi.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (q.answer != null) {
            Label("Risposta")
            Raw(q.answer)
        }
        Label("Domanda")
        Raw(q.prompt)
        TextButton(onClick = { ui.copy("${q.prompt}\n\n---\n${q.answer ?: q.error}") }) { Text("Copia tutto") }
    }
}
