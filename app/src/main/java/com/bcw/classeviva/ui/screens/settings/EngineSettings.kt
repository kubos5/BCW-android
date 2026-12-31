package com.bcw.classeviva.ui.screens.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.engine.CloudModel
import com.bcw.classeviva.data.smart.engine.CloudSettings
import com.bcw.classeviva.data.smart.engine.DeviceModel
import com.bcw.classeviva.data.smart.engine.EngineException
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GeminiNano
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.data.smart.engine.SmartAssistant
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.ChipFlow
import com.bcw.classeviva.ui.components.Collapsible
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.ModelGains
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.SupportFooterLink
import com.bcw.classeviva.ui.components.SupportTopic
import com.bcw.classeviva.ui.components.WavyProgress
import com.bcw.classeviva.ui.shell.ConfirmRequest
import com.bcw.classeviva.ui.shell.DialogAction
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.isMetered
import kotlinx.coroutines.launch

/** Chi può leggere il registro, in un elenco solo: le regole, i modelli che questo telefono regge e il servizio dell'utente. */
internal enum class EngineChoice(val title: String, val icon: String) {
    rules("Solo regole", "tune"), nano("Gemini Nano", "android"), gemma("Gemma 4", "memory"), cloud("Servizio con la tua chiave", "cloud");

    val model: DeviceModel? get() = when (this) { nano -> DeviceModel.nano; gemma -> DeviceModel.gemma; else -> null }
}

/** Quello scelto. Su un telefono che non regge più nessun modello lavorano le regole. */
internal val SmartAssistant.choice: EngineChoice
    get() = when (effective) {
        EngineKind.rules -> EngineChoice.rules
        EngineKind.device -> when (deviceModel) { DeviceModel.nano -> EngineChoice.nano; DeviceModel.gemma -> EngineChoice.gemma; null -> EngineChoice.rules }
        EngineKind.cloud -> EngineChoice.cloud
    }

/** La scelta di chi legge il registro, nelle Impostazioni e nell'introduzione. Il servizio online chiede prima i suoi dati e il consenso. */
@Composable
internal fun EngineChoices(footer: String? = null) {
    val smart = LocalModel.current.smart
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var asksCloud by remember { mutableStateOf(false) }
    // Anche tornando a BCW: Gemini Nano può essere stato acceso nel frattempo.
    LifecycleResumeEffect(Unit) {
        val check = scope.launch { smart.nano.check() }
        onPauseOrDispose { check.cancel() }
    }
    val recommended = when (smart.recommended) { DeviceModel.nano -> EngineChoice.nano; DeviceModel.gemma -> EngineChoice.gemma; null -> EngineChoice.rules }
    ListGroup(footer = footer) {
        for (choice in EngineChoice.entries) if (choice.model == null || choice.model in smart.deviceModels) item(choice.name) {
            ListRow(
                choice.title,
                subtitle = when (choice) {
                    EngineChoice.rules -> "Niente da scaricare"
                    EngineChoice.nano -> if (smart.nano.isPreview) "In prova su questo telefono, da dove i testi non escono" else "È di Android, i testi restano sul telefono"
                    EngineChoice.gemma -> if (smart.gemma.state == GemmaModel.State.Ready) "Sul telefono, da dove i testi non escono" else "${size(ModelFile.BYTES)}, i testi restano sul telefono"
                    EngineChoice.cloud -> if (smart.cloud.isComplete) "${smart.cloud.host} · ${smart.cloud.model}" else "Un servizio online scelto da te"
                },
                leading = { FormIcon(choice.icon) },
                trailing = {
                    if (choice == recommended) Pill("Consigliato", color = Theme.scheme.tertiary)
                    RadioButton(smart.choice == choice, onClick = null)
                },
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    when {
                        choice.model != null -> smart.choose(choice.model!!)
                        choice == EngineChoice.rules -> smart.choose(EngineKind.rules)
                        smart.hasConsent -> smart.choose(EngineKind.cloud)
                        else -> asksCloud = true
                    }
                },
            )
        }
    }
    Collapsible(smart.nano.canBeEnabled) { SupportFooterLink(SupportTopic.geminiNano, "Scopri come usare Gemini Nano su questo Galaxy") }
    if (asksCloud) CloudSetup(edits = !smart.cloud.isComplete) { asksCloud = false }
}

/**
 * Impostazioni › Funzioni intelligenti › Modello: chi legge il registro, come sta quello scelto con i suoi comandi, e che cosa
 * cambia con un modello. Tutto ciò che riguarda i modelli sta qui, così la pagina prima parla solo di ciò che BCW fa.
 */
@Composable
fun SmartModelScreen() {
    PageScaffold(title = "Modello", gap = 24.dp) {
        block("choices") {
            val smart = LocalModel.current.smart
            LockedOptions(!PlusStore.isUnlocked) {
                Column {
                    EngineChoices(
                        listOfNotNull(
                            "Questo telefono non può usare un modello suo: non ha Gemini Nano, e per Gemma 4 servono 4 GB di memoria e un processore a 64 bit."
                                .takeIf { smart.deviceModels.isEmpty() && smart.nano.state != GeminiNano.State.unknown },
                            "Ciò che capisce un modello sugli altri dispositivi del tuo account BCW arriva anche qui.".takeIf { smart.shares && smart.choice == EngineChoice.rules },
                        ).joinToString(" ").ifEmpty { null },
                    )
                    // Quella di prima resta mentre si chiude.
                    var shown by remember { mutableStateOf(smart.choice) }
                    if (smart.choice != EngineChoice.rules) shown = smart.choice
                    Collapsible(smart.choice != EngineChoice.rules) {
                        Spacer(Modifier.height(16.dp))
                        ListGroup(footer = engineFooter(shown)) { item("status") { shown.model?.let { DeviceStatus(it, actions = true) } ?: CloudStatus() } }
                    }
                    // Con le regole o il servizio Gemma resta sul telefono: chi non lo vuole più riprende lo spazio da qui.
                    Collapsible(smart.choice.model == null && smart.gemma.state == GemmaModel.State.Ready) {
                        val ui = LocalUi.current
                        Spacer(Modifier.height(16.dp))
                        ListGroup { item("delete") {
                            ButtonRow("Elimina Gemma 4", "trash", { smart.gemma.delete(); ui.toast("Gemma 4 eliminato.") }, destructive = true, subtitle = "Non lo usi e occupa ${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)}")
                        } }
                    }
                }
            }
        }
        block("gains") { ModelGains(withModel = LocalModel.current.smart.choice != EngineChoice.rules) }
    }
}

@Composable
private fun engineFooter(choice: EngineChoice): String {
    val smart = LocalModel.current.smart
    return listOfNotNull(
        when (choice) {
            EngineChoice.cloud -> "Valgono le condizioni, l'età minima e i prezzi del servizio. La chiave resta cifrata su questo telefono; la prova manda una frase d'esempio, non i tuoi dati."
            EngineChoice.gemma -> "È un modello libero di Google, ridotto da BCW alle parole che servono in italiano. Lavora solo mentre BCW è aperta, con circa 1,2 GB di memoria."
            else -> "Lavora senza connessione, solo mentre BCW è aperta."
        },
        "Ciò che capisce arriva agli altri dispositivi del tuo account BCW, senza i testi.".takeIf { smart.shares },
    ).joinToString(" ")
}

internal fun size(bytes: Long) = if (bytes < 1_000_000_000) "${bytes / 1_000_000} MB" else String.format(java.util.Locale.ITALIAN, "%.1f GB", bytes / 1_000_000_000.0)

/**
 * A che punto è un modello del telefono: uguale nelle Impostazioni e nell'introduzione. Sono `data class` perché
 * si ricalcolano a ogni disegno: due stati uguali devono risultare uguali, o la pagina si ridisegnerebbe senza fine.
 */
internal sealed interface Install {
    /** Da scaricare; `detail` dice quanto pesa o, se è `failed`, perché l'ultima volta non è riuscito. */
    data class Missing(val action: String, val detail: String, val failed: Boolean) : Install
    data class Arriving(val title: String, val progress: Float?, val detail: String) : Install
    /** Sospeso dall'utente: riprende da dove era arrivato. */
    data class Paused(val progress: Float, val detail: String) : Install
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
        else -> Install.Ready("Gemini Nano è pronto", if (smart.nano.isPreview) "È un modello in prova di Google: può essere più lento e sbagliare di più." else null)
    }
    fun amount(progress: Float) = "${size((progress * ModelFile.BYTES).toLong())} di ${size(ModelFile.BYTES)}"
    return when (val state = smart.gemma.state) {
        // Finché non arriva niente la barra si muove da sola: ferma a zero sembrerebbe che non sia partito.
        is GemmaModel.State.Downloading -> Install.Arriving("Scarico Gemma 4…", state.progress.takeIf { it > 0 }, "${amount(state.progress)}. Puoi uscire da BCW: il download continua.")
        is GemmaModel.State.Waiting -> when {
            state.needsWifi && isMetered(context) -> Install.Arriving("In attesa del Wi-Fi…", state.progress, amount(state.progress))
            state.progress > 0 -> Install.Arriving("Riparte appena può…", state.progress, amount(state.progress))
            else -> Install.Arriving("Sta per partire…", null, amount(0f))
        }
        GemmaModel.State.Checking -> Install.Arriving("Controllo il file…", null, "Ci vuole meno di un minuto.")
        is GemmaModel.State.Paused -> Install.Paused(state.progress, "Hai già ${amount(state.progress)}: restano sul telefono e il download riprende da lì.")
        GemmaModel.State.Ready -> Install.Ready("Gemma 4 è pronto", "${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)} sul telefono")
        else -> {
            val failure = (state as? GemmaModel.State.Failed)?.message
            Install.Missing(
                if (failure != null) "Riprova" else "Scarica Gemma 4",
                failure ?: "${size(ModelFile.BYTES)} con il Wi-Fi, poi ne occupa ${size(ModelFile.BYTES + ModelFile.CACHE_BYTES)}",
                failure != null,
            )
        }
    }
}

/** Scarica un modello del telefono, o riprende; Gemma, senza Wi-Fi, solo dopo averlo chiesto. */
@Composable
internal fun rememberModelDownload(): (DeviceModel) -> Unit {
    val smart = LocalModel.current.smart
    val context = LocalContext.current
    var asksMetered by remember { mutableStateOf(false) }
    // Il download si segue dalla notifica, ma parte anche senza il permesso.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun start(wifiOnly: Boolean) {
        smart.gemma.startDownload(wifiOnly)
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (asksMetered) AlertDialog(
        onDismissRequest = { asksMetered = false },
        title = { Text("Scaricare con la rete mobile?") },
        text = {
            val left = ModelFile.BYTES - smart.gemma.partialBytes
            Text("${if (left < ModelFile.BYTES) "Mancano ${size(left)}" else "Gemma 4 pesa ${size(left)}"} e questa connessione ha un limite di dati. Se aspetti, il download parte da solo con il Wi-Fi.")
        },
        confirmButton = { PrimaryButton(onClick = { asksMetered = false; start(wifiOnly = true) }) { Text("Aspetta il Wi-Fi") } },
        dismissButton = { TextButton(onClick = { asksMetered = false; start(wifiOnly = false) }) { Text("Scarica ora") } },
    )
    return { model ->
        when {
            model == DeviceModel.nano -> smart.nano.download()
            isMetered(context) -> asksMetered = true
            else -> start(wifiOnly = true)
        }
    }
}

/** Ferma il download di Gemma, cioè lo annulla: se si perde qualcosa lo dice prima. */
@Composable
private fun rememberModelStop(): () -> Unit {
    val gemma = LocalModel.current.smart.gemma
    val ui = LocalUi.current
    fun stop() { gemma.stopDownload(); ui.toast("Download fermato.") }
    return {
        val part = gemma.partialBytes
        val goesOn = gemma.state is GemmaModel.State.Downloading || gemma.state is GemmaModel.State.Waiting
        if (part < 1_000_000) stop()
        else ui.ask(ConfirmRequest(
            "Fermare il download?",
            "I ${size(part)} già scaricati si cancellano, e la prossima volta si riparte da capo." + if (goesOn) " Per continuare più tardi basta sospenderlo." else "",
            DialogAction("Ferma", destructive = true, ::stop),
            extra = if (goesOn) listOf(DialogAction("Sospendi") { gemma.pauseDownload() }) else emptyList(),
            cancelLabel = "Indietro",
        ))
    }
}

/** Chi lavora mentre il modello scelto non può. */
@Composable
internal fun meanwhile(): String = LocalModel.current.smart.let { smart ->
    when {
        smart.isPaused -> "intanto lavorano le regole"
        smart.generator() === smart.nano -> "intanto lavora Gemini Nano"
        smart.generator() === smart.gemma -> "intanto lavora Gemma 4"
        else -> "intanto lavorano le regole"
    }
}

/** Come sta un modello del telefono; nelle Impostazioni con i suoi comandi, nell'introduzione li ha la pagina. */
@Composable
internal fun DeviceStatus(model: DeviceModel, actions: Boolean) {
    val smart = LocalModel.current.smart
    val ui = LocalUi.current
    val reduced = Theme.reducedMotion
    val download = rememberModelDownload()
    val stop = rememberModelStop()
    val stopButton = @Composable { TextButton(onClick = stop, colors = ButtonDefaults.textButtonColors(contentColor = Theme.scheme.error)) { Text("Ferma") } }
    val error = smart.errorOf(if (model == DeviceModel.nano) smart.nano else smart.gemma)
    AnimatedContent(installOf(model), contentKey = { it::class to model }, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "install") { install ->
        when (install) {
            is Install.Missing -> StatusCell(if (install.failed) "alertCircle" else "download", if (install.failed) "Non si è scaricato" else "Da scaricare", install.detail, problem = install.failed, buttons = if (actions) ({
                PrimaryButton(onClick = { download(model) }) { Text(install.action) }
                if (install.failed && model == DeviceModel.gemma && smart.gemma.partialBytes > 0) stopButton()
            }) else null)
            is Install.Arriving -> StatusCell("download", install.title, install.detail, progress = { WavyProgress(install.progress, Modifier.fillMaxWidth(), trackColor = Theme.scheme.primary.copy(alpha = 0.24f)) },
                buttons = if (actions && model == DeviceModel.gemma && smart.gemma.state != GemmaModel.State.Checking) ({
                    FilledTonalButton(onClick = { smart.gemma.pauseDownload() }) { Text("Sospendi") }
                    stopButton()
                }) else null)
            is Install.Paused -> StatusCell("pauseFill", "Download sospeso", install.detail, progress = { WavyProgress(install.progress, Modifier.fillMaxWidth(), trackColor = Theme.scheme.primary.copy(alpha = 0.24f), isStill = true) },
                buttons = if (actions) ({
                    PrimaryButton(onClick = { download(model) }) { Text("Riprendi") }
                    stopButton()
                }) else null)
            is Install.Ready -> {
                // Anche quando se ne usa un altro: scaricato, occupa comunque il suo spazio.
                val delete: (@Composable () -> Unit)? = if (actions && smart.gemma.state == GemmaModel.State.Ready) ({
                    TextButton(
                        onClick = { smart.gemma.delete(); ui.toast("Gemma 4 eliminato.") }, colors = ButtonDefaults.textButtonColors(contentColor = Theme.scheme.error),
                    ) { Text("Elimina Gemma 4") }
                }) else null
                val paused = smart.isPaused
                StatusCell(
                    if (paused) "leaf" else if (error != null) "alertCircle" else "checkCircle",
                    if (paused) "In pausa" else if (error != null) "Non ha risposto" else install.title,
                    if (paused) "Il telefono è in risparmio energetico: ${model.title} riprende da solo quando finisce, ${meanwhile()}." else error ?: install.detail,
                    problem = !paused && error != null, buttons = delete,
                )
            }
        }
    }
}

@Composable
private fun CloudStatus() {
    val smart = LocalModel.current.smart
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var edits by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var asksConsent by remember { mutableStateOf(false) }
    val error = smart.errorOf(CloudModel(smart.cloud))
    val buttons = @Composable {
        if (!smart.hasConsent) PrimaryButton(onClick = { asksConsent = true }) { Text("Rivedi cosa esce") }
        FilledTonalButton(onClick = { edits = true }, contentPadding = COMPACT) { Text("Modifica") }
        FilledTonalButton(onClick = {
            testing = true
            scope.launch {
                try { smart.testCloud(); ui.toast("Funziona.") } catch (e: EngineException) { ui.toast(e.message.orEmpty()) } finally { testing = false }
            }
        }, enabled = !testing, contentPadding = COMPACT) { Text(if (testing) "Provo…" else "Prova") }
        TextButton(onClick = { smart.deleteCloud(); ui.toast("Chiave eliminata.") }, contentPadding = COMPACT, colors = ButtonDefaults.textButtonColors(contentColor = Theme.scheme.error)) { Text("Elimina la chiave") }
    }
    // Una cella sola per i tre casi: se un errore arriva mentre si tocca un pulsante, il pulsante resta quello.
    val consent = smart.hasConsent
    StatusCell(
        if (!consent) "info" else if (error != null) "alertCircle" else "cloud",
        // Il consenso di una versione che mandava meno cose non basta più.
        if (!consent) "È cambiato cosa esce dal telefono" else if (error != null) "Il servizio non ha risposto" else smart.cloud.host,
        if (!consent) "Finché non lo rivedi lavorano le regole." else error ?: "I testi che servono vanno lì, senza passare da BCW.",
        problem = !consent || error != null, buttons = buttons,
    )
    if (edits) CloudSetup(edits = true) { edits = false }
    if (asksConsent) CloudSetup(edits = false) { asksConsent = false }
}

/** I tre pulsanti del servizio stanno su una riga anche sui telefoni comuni. */
private val COMPACT = PaddingValues(horizontal = 14.dp, vertical = 8.dp)

/** Lo stato del motore scelto e, sotto, ciò che si può fare. */
@Composable
private fun StatusCell(icon: String, title: String, detail: String?, problem: Boolean = false, progress: (@Composable () -> Unit)? = null, buttons: (@Composable () -> Unit)? = null) {
    Cell {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = if (detail == null) Alignment.CenterVertically else Alignment.Top) {
                FormIcon(icon, if (problem) Theme.scheme.error else Theme.scheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = Theme.type.style(16, 600), color = Theme.scheme.onSurface)
                    if (detail != null) Text(detail, style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
                }
            }
            if (progress != null) Box(Modifier.padding(top = 12.dp)) { progress() }
            if (buttons != null) ChipFlow(Modifier.padding(top = 8.dp)) { buttons() }
        }
    }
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
                PrimaryButton(onClick = {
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
        confirmButton = { PrimaryButton(onClick = { smart.acceptCloud(); onDismiss() }) { Text("Accetto") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}
