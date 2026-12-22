package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.EmbeddingModel
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.WavyProgress
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Impostazioni › Funzioni intelligenti › Motore: solo regole, un modello sul telefono o un servizio con la propria chiave. */
internal fun LazyListScope.engineBlocks() {
    block("engine") {
        val smart = LocalModel.current.smart
        val unlocked = PlusStore.isUnlocked
        var asksCloud by remember { mutableStateOf(false) }
        // Una colonna sola: con "Solo regole" sotto non c'è niente, e un blocco vuoto lascerebbe il suo spazio.
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            ListGroup(
                header = "Motore",
                footer = if (unlocked) "Le regole fanno già tutto da sole. Un modello in più legge gli avvisi scritti in modo strano e cerca per significato; se sa scrivere accorcia i nomi delle materie e ricava l'orario. La scelta vale solo per questo telefono."
                else "Le regole sono gratis e fanno già tutto da sole. I modelli, che leggono gli avvisi scritti in modo strano e cercano anche per significato, si sbloccano con BCW+.",
            ) {
                for (kind in EngineKind.entries) item(kind.name) {
                    val locked = !unlocked && kind != EngineKind.rules
                    ListRow(
                        kind.title,
                        subtitle = when (kind) {
                            EngineKind.rules -> "Nessun modello, niente da scaricare"
                            EngineKind.device -> "I testi non escono dal telefono"
                            EngineKind.cloud -> if (smart.cloud.isComplete) "${smart.cloud.host} · ${smart.cloud.model}" else "Un servizio online scelto da te"
                        },
                        leading = { FormIcon(when (kind) { EngineKind.rules -> "tune"; EngineKind.device -> "memory"; EngineKind.cloud -> "cloud" }) },
                        trailing = { if (locked) Icon("lock", size = 20.dp, tint = Theme.scheme.onSurfaceVariant, contentDescription = "Richiede BCW+") else RadioButton(smart.effective == kind, onClick = null) },
                        onClick = {
                            when {
                                locked -> PlusStore.presentPaywall()
                                kind != EngineKind.cloud || smart.hasConsent -> smart.choose(kind)
                                else -> asksCloud = true
                            }
                        },
                    )
                }
            }
            when (smart.effective) {
                EngineKind.rules -> {}
                EngineKind.device -> DeviceEngine()
                EngineKind.cloud -> CloudEngine()
            }
        }
        if (asksCloud) CloudSetup(edits = !smart.cloud.isComplete) { asksCloud = false }
    }
}

private fun megabytes(bytes: Long) = "${(bytes / 1_000_000.0).roundToInt()} MB"

/** Gemini Nano dove c'è; altrimenti il modello da scaricare. */
@Composable
private fun DeviceEngine() {
    val smart = LocalModel.current.smart
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { smart.nano.check() }
    var asksMetered by remember { mutableStateOf(false) }
    val nano = smart.nano.state
    if (nano == GeminiNano.State.unknown) return
    if (nano != GeminiNano.State.unavailable) {
        ListGroup(header = "Sul telefono", footer = "Gemini Nano fa parte di Android e lavora senza connessione. ${smart.lastError.orEmpty()}".trim()) {
            when (nano) {
                GeminiNano.State.downloadable -> item("download") {
                    ButtonRow("Scarica Gemini Nano", "download", {
                        scope.launch {
                            try { smart.nano.download(); smart.refresh() } catch (e: EngineException) { ui.toast(e.message.orEmpty()) }
                        }
                    }, subtitle = "Lo scarica Android, una volta sola")
                }
                GeminiNano.State.downloading -> item("progress") {
                    val (total, done) = smart.nano.downloaded ?: (0L to 0L)
                    DownloadRow("Android sta scaricando Gemini Nano…", if (total > 0) done.toFloat() / total else 0f, null)
                }
                else -> item("ready") { ListRow("Gemini Nano è pronto", leading = { FormIcon("checkCircle", Theme.scheme.primary) }) }
            }
        }
        return
    }
    val model = smart.embedding
    if (!EmbeddingModel.isSupported(context) && smart.testEmbedder == null) {
        ListGroup(header = "Sul telefono") {
            item("unsupported") { ListRow("Questo telefono non può usare un modello", subtitle = "Non ha Gemini Nano, e per quello da scaricare servono 3 GB di memoria e un processore a 64 bit. BCW continua con le regole.", multiline = true, leading = { FormIcon("info") }) }
        }
        return
    }
    fun start() { if (EmbeddingModel.isMetered(context)) asksMetered = true else model.startDownload() }
    ListGroup(
        header = "Sul telefono",
        footer = smart.lastError ?: "Questo telefono non ha Gemini Nano: puoi scaricare EmbeddingGemma, un modello di Google che lavora senza connessione. Si scarica da Hugging Face; quando lavora occupa circa 330 MB di memoria.",
    ) {
        when (val state = model.state) {
            is EmbeddingModel.State.Downloading -> {
                item("progress") { DownloadRow("Scarico il modello…", state.progress, "${megabytes((state.progress * EmbeddingModel.BYTES).toLong())} di ${megabytes(EmbeddingModel.BYTES)}") }
                item("cancel") { ButtonRow("Ferma", "x", { model.cancelDownload() }) }
            }
            EmbeddingModel.State.Ready -> {
                item("ready") { ListRow("Il modello è pronto", subtitle = "${megabytes(EmbeddingModel.BYTES)} sul telefono", leading = { FormIcon("checkCircle", Theme.scheme.primary) }) }
                item("delete") { ButtonRow("Elimina il modello", "trash", { model.delete(); ui.toast("Modello eliminato.") }, destructive = true) }
            }
            else -> item("download") {
                val left = EmbeddingModel.BYTES - model.partialBytes
                ButtonRow(
                    if (state is EmbeddingModel.State.Failed) "Riprova" else if (model.partialBytes > 0) "Riprendi il download" else "Scarica il modello", "download", ::start,
                    subtitle = (state as? EmbeddingModel.State.Failed)?.message ?: "${megabytes(left)}, meglio con il Wi-Fi",
                )
            }
        }
    }
    if (asksMetered) AlertDialog(
        onDismissRequest = { asksMetered = false },
        title = { Text("Scaricare con la rete mobile?") },
        text = { Text("Il modello pesa ${megabytes(EmbeddingModel.BYTES)} e questa connessione ha un limite di dati.") },
        confirmButton = { Button(onClick = { asksMetered = false; model.startDownload() }) { Text("Scarica") } },
        dismissButton = { TextButton(onClick = { asksMetered = false }) { Text("Annulla") } },
    )
}

@Composable
private fun DownloadRow(title: String, progress: Float, detail: String?) {
    Cell {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = Theme.type.style(16, 500))
            WavyProgress(progress, Modifier.fillMaxWidth())
            if (detail != null) Text(detail, style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CloudEngine() {
    val smart = LocalModel.current.smart
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var edits by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var asksConsent by remember { mutableStateOf(false) }
    ListGroup(
        header = "Il tuo servizio",
        footer = smart.lastError ?: "BCW parla direttamente con ${smart.cloud.host}: valgono le sue condizioni, la sua età minima e i suoi prezzi. La chiave resta cifrata su questo telefono.",
    ) {
        // Il consenso di una versione che mandava meno cose non basta più: finché non lo rivedi lavorano le regole.
        if (!smart.hasConsent) item("consent") { ButtonRow("Rivedi cosa esce dal telefono", "info", { asksConsent = true }, subtitle = "È cambiato: fino ad allora lavorano le regole") }
        item("edit") { ListRow("Indirizzo, modello e chiave", subtitle = "${smart.cloud.host} · ${smart.cloud.model}", leading = { FormIcon("key") }, onClick = { edits = true }) }
        item("test") {
            ButtonRow(if (testing) "Provo il servizio…" else "Prova il servizio", "send", {
                testing = true
                scope.launch {
                    try { smart.testCloud(); ui.toast("Funziona.") } catch (e: EngineException) { ui.toast(e.message.orEmpty()) } finally { testing = false }
                }
            }, enabled = !testing, subtitle = "Manda una frase d'esempio, non i tuoi dati")
        }
        item("delete") { ButtonRow("Elimina la chiave", "trash", { smart.deleteCloud(); ui.toast("Chiave eliminata.") }, destructive = true) }
    }
    if (edits) CloudSetup(edits = true) { edits = false }
    if (asksConsent) CloudSetup(edits = false) { asksConsent = false }
}

/** Prima i dati del servizio, poi il consenso: cosa gli arriva e cosa no. */
@Composable
private fun CloudSetup(edits: Boolean, onDismiss: () -> Unit) {
    val smart = LocalModel.current.smart
    var asksConsent by remember { mutableStateOf(!edits) }
    if (!asksConsent) {
        var address by remember { mutableStateOf(smart.cloud.address) }
        var name by remember { mutableStateOf(smart.cloud.model) }
        var key by remember { mutableStateOf(smart.cloud.key) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Il tuo servizio") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Va bene qualsiasi servizio con API compatibili con quelle di OpenAI. Indirizzo, nome del modello e chiave li trovi nel suo sito.", style = Theme.type.style(14))
                    OutlinedTextField(address, { address = it; error = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Indirizzo delle API") }, placeholder = { Text("https://…/v1") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(name, { name = it; error = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Modello") }, keyboardOptions = KeyboardOptions(autoCorrectEnabled = false))
                    PasswordField(key, { key = it; error = null }, "Chiave")
                    error?.let { Text(it, color = Theme.scheme.error, style = Theme.type.style(13)) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val settings = CloudSettings(address, name, key)
                    when {
                        settings.base == null -> error = "L'indirizzo non è valido: deve cominciare con https."
                        !settings.isComplete -> error = "Servono anche il modello e la chiave."
                        else -> { smart.saveCloud(settings); if (smart.hasConsent) { smart.choose(EngineKind.cloud); onDismiss() } else asksConsent = true }
                    }
                }) { Text("Continua") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
        )
    } else AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mandare i testi a ${smart.cloud.host}?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Escono dal telefono i testi degli avvisi dell'agenda che le regole non capiscono, il titolo e le frasi con una data delle comunicazioni che apri (anche degli allegati), gli argomenti delle prove, i nomi delle materie e, quando lo chiedi tu, le parole che cerchi e in quali ore si è svolta ogni materia. A volte contengono nomi di persone.", style = Theme.type.style(14))
                Text("Non escono mai i voti, i file interi e le credenziali di Classeviva.", style = Theme.type.style(14))
                Text("Quello che il servizio fa dei testi dipende dalle sue condizioni: leggile, soprattutto se è gratuito, e controlla l'età minima.", style = Theme.type.style(14))
            }
        },
        confirmButton = { Button(onClick = { smart.acceptCloud(); onDismiss() }) { Text("Accetto") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}
