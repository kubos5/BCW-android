package com.bcw.classeviva.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.NightlyChannel
import com.bcw.classeviva.data.ReleaseInfo
import com.bcw.classeviva.data.UpdateInstaller
import com.bcw.classeviva.data.asNightly
import com.bcw.classeviva.data.versionParts
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** La versione installata, da dire accanto a quella nuova. */
private fun installedText(release: ReleaseInfo): String {
    val nightly = NightlyChannel.installed ?: return "Hai la ${versionParts(BuildConfig.VERSION_NAME).joinToString(".")}"
    return if (release.asNightly()?.category == nightly.category) "Hai la build ${nightly.number}"
    else "Hai la nightly ${nightly.name} ${nightly.number}"
}

/**
 * Una versione più recente su GitHub: le note e l'aggiornamento dentro all'app. "Aggiorna" scarica
 * l'APK (con l'impronta, se GitHub la dà) e passa all'installer di sistema, che chiede la conferma
 * all'utente (su iOS "Scarica da GitHub"). "Più tardi" e "Non avvisarmi più" li gestisce chi mostra il
 * foglio. Con una nightly installata può essere un'altra build della stessa prova o una stabile uscita dopo.
 */
@Composable
fun UpdateSheet(release: ReleaseInfo, onSnooze: () -> Unit, onDisableAlerts: () -> Unit, onDismiss: () -> Unit) {
    val nightly = release.asNightly()
    val title = if (nightly != null) "Nuova build di ${nightly.name}" else "È disponibile BCW ${release.version}"
    val installed = installedText(release) + if (nightly != null) ", questa è la ${nightly.number}" else ""
    ReleaseSheetLayout(release, title, isUpdate = true, onDismiss = onDismiss, installed = installed) { close ->
        InstallActions(release, "Aggiorna", onDismiss) {
            Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onSnooze(); close() }) { Text("Più tardi") }
                TextButton(onClick = { onDisableAlerts(); close() }) { Text("Non avvisarmi più") }
            }
            SheetNote(
                if (nightly == null && NightlyChannel.isInstalled) "Installandola lasci le nightly e torni alla versione stabile, con i tuoi dati."
                else "Gli avvisi si riattivano in Impostazioni › Generale.",
            )
        }
    }
}

/** Una nightly scelta a mano, o la stabile a cui tornare (Impostazioni › Debug › Nightly): le note e l'installazione. */
@Composable
fun InstallSheet(release: ReleaseInfo, onDismiss: () -> Unit) {
    val nightly = release.asNightly()
    val title = if (nightly != null) "Prova ${nightly.name}" else "Torna a BCW ${release.version}"
    ReleaseSheetLayout(release, title, isUpdate = true, onDismiss = onDismiss, installed = nightly?.let { "Build ${it.number}" } ?: installedText(release)) { close ->
        InstallActions(release, if (nightly != null) "Installa la nightly" else "Installa la stabile", onDismiss) {
            TextButton(onClick = close, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Annulla") }
            SheetNote(
                if (nightly != null) "Si installa al posto di BCW, con i tuoi dati. È una build di prova e può avere problemi: torni alla stabile da Impostazioni › Debug › Nightly."
                else "Si installa al posto della nightly, con i tuoi dati.",
            )
        }
    }
}

@Composable
private fun SheetNote(text: String) = Text(
    text, style = Theme.type.style(11), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
)

/** Il pulsante che scarica e installa, con sotto `others`; durante il download c'è solo l'avanzamento. */
@Composable
private fun ColumnScope.InstallActions(release: ReleaseInfo, label: String, onDismiss: () -> Unit, others: @Composable ColumnScope.() -> Unit) {
    val ui = LocalUi.current
    var progress by remember { mutableFloatStateOf(-1f) }
    if (progress >= 0f) {
        WavyProgress(progress, Modifier.fillMaxWidth().padding(vertical = 8.dp))
        Text("Scarico l'aggiornamento…", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
        return
    }
    Button(
        onClick = {
            val asset = release.apk ?: run {
                ui.openUrl(release.url)
                return@Button
            }
            val installer = UpdateInstaller(ui.context)
            if (!installer.canInstall()) {
                installer.requestInstallPermission()
                ui.toast("Attiva l'installazione per BCW, poi riprova.")
                return@Button
            }
            ui.scope.launch(Dispatchers.IO) {
                val result = installer.download(asset) { p -> progress = p }
                result.fold(
                    onSuccess = { prepared ->
                        installer.install(prepared.file) { message ->
                            if (message == null) ui.toast("Conferma l'installazione a schermo.")
                            else ui.toast(message)
                        }
                        onDismiss()
                    },
                    onFailure = {
                        progress = -1f
                        ui.toast(it.message ?: "Il download non è riuscito.")
                    },
                )
            }
        },
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) {
        Icon("download", size = 18.dp)
        Text(label, Modifier.padding(start = 8.dp), style = Theme.type.style(15, 600))
    }
    others()
}
