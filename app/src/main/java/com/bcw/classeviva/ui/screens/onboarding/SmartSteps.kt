package com.bcw.classeviva.ui.screens.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.engine.DeviceModel
import com.bcw.classeviva.data.smart.engine.EngineKind
import com.bcw.classeviva.data.smart.engine.GemmaModel
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.ui.components.Collapsible
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.ModelReadingPreview
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.SmartReadingPreview
import com.bcw.classeviva.ui.components.StatusChip
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.settings.CloudSetup
import com.bcw.classeviva.ui.screens.settings.DownloadRow
import com.bcw.classeviva.ui.screens.settings.Install
import com.bcw.classeviva.ui.screens.settings.installOf
import com.bcw.classeviva.ui.screens.settings.rememberModelDownload
import com.bcw.classeviva.ui.screens.settings.size
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.Theme

// MARK: - Funzioni intelligenti

private class SmartFeature(val key: String, val icon: String, val title: String, val detail: String)

private val SMART_FEATURES = listOf(
    SmartFeature("smartEvents", "test", "Riconosci verifiche e compiti", "Anche se il docente li segna come eventi"),
    SmartFeature("smartSummary", "sparkles", "Riassunto della giornata", "Verifiche, compiti, eventi e voti in poche frasi"),
    SmartFeature("smartSearch", "search", "Ricerca con le frasi", "Per esempio \"voti sotto il 6\""),
    SmartFeature("smartNotices", "hourglass", "Scadenze delle comunicazioni", "Moduli, pagamenti e appuntamenti da ricordare"),
    SmartFeature("smartStudy", "target", "Cosa studiare", "Lezioni, materiale e un piano fino alla verifica"),
    SmartFeature("smartForecast", "trendingUp", "Previsione della media", "Dove può arrivare a fine periodo"),
)

/**
 * Ciò che BCW fa da sola leggendo il registro: un esempio che cambia con gli interruttori, e le funzioni una per una.
 * Fanno tutte parte di BCW+: nella build del Play Store, senza, si vedono e si può scoprire BCW+ o andare avanti.
 */
@Composable
internal fun SmartPage(onNext: () -> Unit) {
    val model = LocalModel.current
    val p = model.preferences
    val unlocked = PlusStore.isUnlocked
    StepPage(
        "BCW ti dà una mano",
        if (unlocked) "Legge quello che scrivono i docenti e lo mette in ordine per te. Spegni ciò che non ti serve."
        else "Legge quello che scrivono i docenti e lo mette in ordine per te. Queste funzioni fanno parte di BCW+.",
        actions = {
            if (unlocked) NextButton(onClick = onNext)
            else {
                Button(onClick = { PlusStore.presentPaywall() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon("lock", size = 20.dp)
                    Text("Scopri BCW+", Modifier.padding(start = 8.dp), style = Theme.type.style(16, 600))
                }
                TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Continua senza") }
            }
        },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmartReadingPreview(events = !unlocked || p.smartEvents, summary = !unlocked || p.smartSummary)
            Text("Dati di esempio, non veri.", style = Theme.type.style(12, tracking = 0.3), color = Theme.scheme.onSurfaceVariant)
        }
        ListGroup {
            for (f in SMART_FEATURES) item(f.key) {
                if (unlocked) ToggleRow(f.title, p.bool(f.key), { p.set(f.key, it); model.remindersChanged(); model.smart.refresh() }, icon = f.icon, subtitle = f.detail)
                else ListRow(f.title, subtitle = f.detail, leading = { FormIcon(f.icon) })
            }
        }
    }
}

// MARK: - Modello

/** Dove un modello aggiunge qualcosa alle regole. */
private val MODEL_EXTRAS = listOf("Avvisi ambigui" to "test", "Ricerca estesa" to "search", "Orario preciso" to "timetable", "Nomi più corti" to "library")

private enum class ModelChoice { rules, nano, gemma, cloud }

/**
 * Chi legge il registro: solo le regole, un modello sul telefono o un servizio con la propria chiave. Un modello da
 * scaricare si scarica da qui e intanto si va avanti; l'esempio sotto mostra che cosa cambia.
 */
@Composable
internal fun ModelPage(onNext: () -> Unit) {
    val smart = LocalModel.current.smart
    val haptics = LocalHapticFeedback.current
    val download = rememberModelDownload()
    var asksCloud by remember { mutableStateOf(false) }
    val device = smart.deviceModel.takeIf { smart.effective == EngineKind.device }
    val install = device?.let { installOf(it) }
    val chosen = when (smart.effective) {
        EngineKind.rules -> ModelChoice.rules
        EngineKind.device -> if (device == DeviceModel.nano) ModelChoice.nano else ModelChoice.gemma
        EngineKind.cloud -> ModelChoice.cloud
    }
    val choices = listOfNotNull(ModelChoice.rules, ModelChoice.nano.takeIf { DeviceModel.nano in smart.deviceModels }, ModelChoice.gemma.takeIf { DeviceModel.gemma in smart.deviceModels }, ModelChoice.cloud)
    val recommended = when (smart.recommended) { DeviceModel.nano -> ModelChoice.nano; DeviceModel.gemma -> ModelChoice.gemma; null -> ModelChoice.rules }
    fun choose(choice: ModelChoice) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        when (choice) {
            ModelChoice.rules -> smart.choose(EngineKind.rules)
            ModelChoice.nano -> smart.choose(DeviceModel.nano)
            ModelChoice.gemma -> smart.choose(DeviceModel.gemma)
            ModelChoice.cloud -> if (smart.hasConsent) smart.choose(EngineKind.cloud) else asksCloud = true
        }
    }
    StepPage(
        "Aggiungi un modello",
        "Tutto quello che hai visto lo fanno già le regole di BCW. Un modello AI capisce anche gli avvisi scritti in modo strano.",
        actions = {
            if (install is Install.Missing) {
                Button(onClick = { download(device) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon("download", size = 20.dp)
                    Text(install.action, Modifier.padding(start = 8.dp), style = Theme.type.style(16, 600))
                }
                TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Lo farò dopo") }
            } else NextButton(onClick = onNext)
        },
    ) {
        Column {
            ListGroup {
                for (choice in choices) item(choice.name) {
                    ListRow(
                        when (choice) { ModelChoice.rules -> "Solo regole"; ModelChoice.nano -> DeviceModel.nano.title; ModelChoice.gemma -> DeviceModel.gemma.title; ModelChoice.cloud -> EngineKind.cloud.title },
                        subtitle = when (choice) {
                            ModelChoice.rules -> "Niente da scaricare"
                            ModelChoice.nano -> "È di Android, i testi restano sul telefono"
                            ModelChoice.gemma -> if (smart.gemma.state == GemmaModel.State.Ready) "Sul telefono, da dove i testi non escono" else "${size(ModelFile.BYTES)}, i testi restano sul telefono"
                            ModelChoice.cloud -> if (smart.cloud.isComplete) "${smart.cloud.host} · ${smart.cloud.model}" else "Un servizio online scelto da te"
                        },
                        leading = { FormIcon(when (choice) { ModelChoice.rules -> "tune"; ModelChoice.nano -> "android"; ModelChoice.gemma -> "memory"; ModelChoice.cloud -> "cloud" }) },
                        trailing = {
                            if (choice == recommended) Pill("Consigliato", color = Theme.scheme.tertiary)
                            RadioButton(chosen == choice, onClick = null)
                        },
                        onClick = { choose(choice) },
                    )
                }
            }
            // A che punto è quello scelto. L'ultimo resta mentre la riga si chiude.
            var last by remember { mutableStateOf(install) }
            if (install != null) last = install
            Collapsible(install != null) { last?.let { InstallStatus(it) } }
        }
        ModelReadingPreview(withModel = chosen != ModelChoice.rules)
        // Due per riga, larghe uguali: etichette corte, che ci stiano anche sui telefoni stretti.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in MODEL_EXTRAS.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((label, icon) in row) StatusChip(label, icon, modifier = Modifier.weight(1f))
            }
        }
    }
    if (asksCloud) CloudSetup(edits = !smart.cloud.isComplete) { asksCloud = false }
}

@Composable
private fun InstallStatus(install: Install) {
    val reduced = Theme.reducedMotion
    ListGroup(Modifier.padding(top = 12.dp)) {
        item("status") {
            AnimatedContent(install, contentKey = { it::class }, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "install") {
                when (it) {
                    is Install.Missing -> ListRow(if (it.failed) "Non si è scaricato" else "Da scaricare", subtitle = it.detail, leading = { FormIcon(if (it.failed) "alertCircle" else "download", if (it.failed) Theme.scheme.error else Theme.scheme.primary) })
                    is Install.Arriving -> DownloadRow(it.title, it.progress, it.detail)
                    is Install.Ready -> ListRow(it.title, subtitle = it.detail, leading = { FormIcon("checkCircle", Theme.scheme.primary) })
                }
            }
        }
    }
}

/** Il modello scelto si sta ancora scaricando: `null` se è pronto o non serve. */
@Composable
internal fun arrivingModel(): String? {
    val smart = LocalModel.current.smart
    val device = smart.deviceModel?.takeIf { smart.effective == EngineKind.device } ?: return null
    return device.title.takeIf { installOf(device) is Install.Arriving }
}
