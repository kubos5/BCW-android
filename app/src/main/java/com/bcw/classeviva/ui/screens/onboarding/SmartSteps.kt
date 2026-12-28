package com.bcw.classeviva.ui.screens.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.ui.components.Collapsible
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.ModelGains
import com.bcw.classeviva.ui.components.SMART_FEATURES
import com.bcw.classeviva.ui.components.SmartReadingPreview
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.settings.DeviceStatus
import com.bcw.classeviva.ui.screens.settings.EngineChoice
import com.bcw.classeviva.ui.screens.settings.EngineChoices
import com.bcw.classeviva.ui.screens.settings.Install
import com.bcw.classeviva.ui.screens.settings.choice
import com.bcw.classeviva.ui.screens.settings.installOf
import com.bcw.classeviva.ui.screens.settings.rememberModelDownload
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.theme.Theme

// MARK: - Funzioni intelligenti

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
                if (unlocked) ToggleRow(f.title, p.bool(f.key), { model.setSmartFeature(f.key, it) }, icon = f.icon, subtitle = f.detail)
                else ListRow(f.title, subtitle = f.detail, leading = { FormIcon(f.icon) })
            }
        }
    }
}

// MARK: - Modello

/**
 * Chi legge il registro: solo le regole, un modello sul telefono o un servizio con la propria chiave. Un modello da
 * scaricare si scarica da qui e intanto si va avanti; l'esempio sotto mostra che cosa cambia.
 */
@Composable
internal fun ModelPage(onNext: () -> Unit) {
    val smart = LocalModel.current.smart
    val download = rememberModelDownload()
    val device = smart.choice.model
    val install = device?.let { installOf(it) }
    StepPage(
        "Aggiungi un modello",
        "Tutto quello che hai visto lo fanno già le regole di BCW. Un modello AI capisce anche gli avvisi scritti in modo strano.",
        actions = {
            val action = (install as? Install.Missing)?.action ?: "Riprendi il download".takeIf { install is Install.Paused }
            if (action != null) {
                Button(onClick = { download(device!!) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon("download", size = 20.dp)
                    Text(action, Modifier.padding(start = 8.dp), style = Theme.type.style(16, 600))
                }
                TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Lo farò dopo") }
            } else NextButton(onClick = onNext)
        },
    ) {
        Column {
            EngineChoices()
            // A che punto è quello scelto. L'ultimo resta mentre la riga si chiude.
            var last by remember { mutableStateOf(device) }
            if (device != null) last = device
            Collapsible(device != null) { last?.let { ListGroup(Modifier.padding(top = 12.dp)) { item("status") { DeviceStatus(it, actions = false) } } } }
        }
        ModelGains(withModel = smart.choice != EngineChoice.rules)
    }
}

/** Il modello scelto si sta ancora scaricando: `null` se è pronto o non serve. */
@Composable
internal fun arrivingModel(): String? {
    val device = LocalModel.current.smart.choice.model ?: return null
    return device.title.takeIf { installOf(device) is Install.Arriving }
}
