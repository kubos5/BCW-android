package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.bcw.classeviva.data.smart.engine.CloudModel
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.DeviceModel
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.WavyProgress
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.isMetered
import kotlinx.coroutines.launch

/** Impostazioni › Funzioni intelligenti › Motore: solo regole, un modello sul telefono o un servizio con la propria chiave. */
@Composable
internal fun EngineSection() {
    val smart = LocalModel.current.smart
    var asksCloud by remember { mutableStateOf(false) }
    // Una colonna sola: con "Solo regole" sotto non c'è niente, e un blocco vuoto lascerebbe il suo spazio.
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ListGroup(header = "Motore", footer = "Le regole fanno già tutto da sole. Un modello in più legge gli avvisi scritti in modo strano, cerca per significato, accorcia i nomi delle materie e ricava l'orario. " +
            if (smart.shares) "Ciò che capisce arriva agli altri dispositivi del tuo account BCW, senza i testi." else "La scelta vale solo per questo telefono.") {
            for (kind in EngineKind.entries) item(kind.name) {
                ListRow(
                    kind.title,
                    subtitle = when (kind) {
                        EngineKind.rules -> "Nessun modello, niente da scaricare"
                        EngineKind.device -> "I testi non escono dal telefono"
                        EngineKind.cloud -> if (smart.cloud.isComplete) "${smart.cloud.host} · ${smart.cloud.model}" else "Un servizio online scelto da te"
                    },
                    leading = { FormIcon(when (kind) { EngineKind.rules -> "tune"; EngineKind.device -> "memory"; EngineKind.cloud -> "cloud" }) },
                    trailing = { RadioButton(smart.effective == kind, onClick = null) },
                    onClick = { if (kind != EngineKind.cloud || smart.hasConsent) smart.choose(kind) else asksCloud = true },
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

internal fun size(bytes: Long) = if (bytes < 1_000_000_000) "${bytes / 1_000_000} MB" else String.format(java.util.Locale.ITALIAN, "%.1f GB", bytes / 1_000_000_000.0)

/** I modelli che il telefono può usare: se ci sono Gemini Nano e Gemma si sceglie, altrimenti c'è solo il suo. */
@Composable
private fun DeviceEngine() {
    val smart = LocalModel.current.smart
    LaunchedEffect(Unit) { smart.nano.check() }
    if (smart.nano.state == GeminiNano.State.unknown) return
    val models = smart.deviceModels
    if (models.isEmpty()) {
        ListGroup(header = "Sul telefono") {
            item("unsupported") { ListRow("Questo telefono non può usare un modello", subtitle = "Non ha Gemini Nano, e per Gemma 4 servono 4 GB di memoria e un processore a 64 bit. BCW continua con le regole.", multiline = true, leading = { FormIcon("info") }) }
        }
        return
    }
    if (models.size > 1) ListGroup(header = "Modello sul telefono", footer = "Fanno le stesse cose e nessuno dei due manda i testi fuori dal telefono.") {
        for (choice in models) item(choice.name) {
            ListRow(
                choice.title,
                subtitle = when (choice) {
                    DeviceModel.nano -> "Fa parte di Android, che lo tiene aggiornato"
                    DeviceModel.gemma -> if (smart.gemma.state == GemmaModel.State.Ready) "Scaricato sul telefono" else "Da scaricare, ${size(ModelFile.BYTES)}"
                },
                leading = { FormIcon(if (choice == DeviceModel.nano) "android" else "download") },
                trailing = { RadioButton(smart.deviceModel == choice, onClick = null) },
                onClick = { smart.choose(choice) },
            )
        }
    }
    when (smart.deviceModel) {
        DeviceModel.nano -> NanoEngine()
        else -> GemmaEngine()
    }
}

/**
 * A che punto è un modello del telefono: uguale nelle Impostazioni e nell'introduzione. Sono `data class` perché
 * si ricalcolano a ogni disegno: due stati uguali devono risultare uguali, o la pagina si ridisegnerebbe senza fine.
 */
internal sealed interface Install {
    /** Da scaricare; `detail` dice quanto pesa o, se è `failed`, perché l'ultima volta non è riuscito. */
    data class Missing(val action: String, val detail: String, val failed: Boolean) : Install
    data class Arriving(val title: String, val progress: Float?, val detail: String) : Install
    data class Ready(val title: String, val detail: String?) : Install
}

@Composable
internal fun installOf(model: DeviceModel): Install {
    val smart = LocalModel.current.smart
    val context = LocalContext.current
    if (model == DeviceModel.nano) return when (smart.nano.state) {
        GeminiNano.State.downloadable -> Install.Missing(if (smart.nano.failure != null) "Riprova" else "Scarica Gemini Nano", smart.nano.failure ?: "Lo scarica Android, una volta sola", smart.nano.failure != null)
        GeminiNano.State.downloading -> smart.nano.progress.let { progress ->
            Install.Arriving("Android scarica Gemini Nano…", progress.fraction, when {
                progress.fraction != null -> "${size(progress.done)} di ${size(progress.total)}. Intanto puoi usare BCW."
                progress.done > 0 -> "${size(progress.done)} finora: Android non dice quanto manca. Intanto puoi usare BCW."
                else -> "Android non dice ancora a che punto è. Intanto puoi usare BCW."
            })
        }
        else -> Install.Ready("Gemini Nano è pronto", null)
    }
    fun amount(progress: Float) = "${size((progress * ModelFile.BYTES).toLong())} di ${size(ModelFile.BYTES)}"
    return when (val state = smart.gemma.state) {
        is GemmaModel.State.Downloading -> Install.Arriving("Scarico Gemma 4…", state.progress, "${amount(state.progress)}. Puoi uscire da BCW: il download continua.")
        is GemmaModel.State.Waiting -> Install.Arriving(if (state.needsWifi && isMetered(context)) "In attesa del Wi-Fi…" else "Riparte appena può…", state.progress, amount(state.progress))
        GemmaModel.State.Checking -> Install.Arriving("Controllo il file…", 1f, "Ci vuole meno di un minuto.")
        GemmaModel.State.Ready -> Install.Ready("Gemma 4 è pronto", "${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)} sul telefono")
        else -> {
            val failure = (state as? GemmaModel.State.Failed)?.message
            Install.Missing(
                if (failure != null) "Riprova" else if (smart.gemma.partialBytes > 0) "Riprendi il download" else "Scarica Gemma 4",
                failure ?: "${size(ModelFile.BYTES - smart.gemma.partialBytes)} con il Wi-Fi, poi ne occupa ${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)}",
                failure != null,
            )
        }
    }
}

/** Scarica un modello del telefono; Gemma, senza Wi-Fi, solo dopo averlo chiesto. */
@Composable
internal fun rememberModelDownload(): (DeviceModel) -> Unit {
    val smart = LocalModel.current.smart
    val context = LocalContext.current
    var asksMetered by remember { mutableStateOf(false) }
    if (asksMetered) AlertDialog(
        onDismissRequest = { asksMetered = false },
        title = { Text("Scaricare con la rete mobile?") },
        text = { Text("Gemma 4 pesa ${size(ModelFile.BYTES)} e questa connessione ha un limite di dati. Se aspetti, il download parte da solo con il Wi-Fi.") },
        confirmButton = { Button(onClick = { asksMetered = false; smart.gemma.startDownload(wifiOnly = true) }) { Text("Aspetta il Wi-Fi") } },
        dismissButton = { TextButton(onClick = { asksMetered = false; smart.gemma.startDownload(wifiOnly = false) }) { Text("Scarica ora") } },
    )
    return { model ->
        when {
            model == DeviceModel.nano -> smart.nano.download()
            isMetered(context) -> asksMetered = true
            else -> smart.gemma.startDownload(wifiOnly = true)
        }
    }
}

@Composable
private fun InstallRow(model: DeviceModel) {
    val download = rememberModelDownload()
    when (val install = installOf(model)) {
        is Install.Missing -> ButtonRow(install.action, "download", { download(model) }, subtitle = install.detail)
        is Install.Arriving -> DownloadRow(install.title, install.progress, install.detail)
        is Install.Ready -> ListRow(install.title, subtitle = install.detail, leading = { FormIcon("checkCircle", Theme.scheme.primary) })
    }
}

@Composable
private fun NanoEngine() {
    val smart = LocalModel.current.smart
    ListGroup(header = "Gemini Nano", footer = smart.errorOf(smart.nano) ?: "Lavora senza connessione, solo mentre BCW è aperta.") {
        item("install") { InstallRow(DeviceModel.nano) }
        // Scaricato e poi non più scelto: occupa comunque il suo spazio.
        if (smart.gemma.state == GemmaModel.State.Ready) item("delete") { DeleteGemma() }
    }
}

@Composable
private fun GemmaEngine() {
    val smart = LocalModel.current.smart
    val model = smart.gemma
    val note = smart.errorOf(model) ?: when {
        model.state == GemmaModel.State.Ready -> "Lavora senza connessione, solo mentre BCW è aperta. Al lavoro usa circa 1,2 GB di memoria."
        smart.nano.state == GeminiNano.State.ready -> "Un modello libero di Google, ridotto da BCW alle parole che servono in italiano. Finché non è pronto lavora Gemini Nano."
        else -> "Un modello libero di Google, ridotto da BCW alle parole che servono in italiano. Scaricato una volta, lavora senza connessione."
    }
    ListGroup(header = "Gemma 4", footer = note) {
        item("install") { InstallRow(DeviceModel.gemma) }
        if (model.state == GemmaModel.State.Ready) item("delete") { DeleteGemma() }
        if (model.state is GemmaModel.State.Downloading || model.state is GemmaModel.State.Waiting) item("cancel") { ButtonRow("Ferma", "x", { model.cancelDownload() }) }
    }
}

@Composable
private fun DeleteGemma() {
    val smart = LocalModel.current.smart
    val ui = LocalUi.current
    ButtonRow("Elimina Gemma 4", "trash", { smart.gemma.delete(); ui.toast("Gemma 4 eliminato.") }, destructive = true, subtitle = "Libera ${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)}")
}

@Composable
internal fun DownloadRow(title: String, progress: Float?, detail: String) {
    Cell {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = Theme.type.style(16, 500))
            WavyProgress(progress, Modifier.fillMaxWidth())
            Text(detail, style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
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
        footer = smart.errorOf(CloudModel(smart.cloud)) ?: "BCW parla direttamente con ${smart.cloud.host}: valgono le sue condizioni, la sua età minima e i suoi prezzi. La chiave resta cifrata su questo telefono.",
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
internal fun CloudSetup(edits: Boolean, onDismiss: () -> Unit) {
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
