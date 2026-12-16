package com.bcw.classeviva.ui.components

import androidx.compose.foundation.layout.Arrangement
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
import com.bcw.classeviva.data.ReleaseInfo
import com.bcw.classeviva.data.UpdateInstaller
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Una versione più recente su GitHub: le note e l'aggiornamento dentro all'app. "Aggiorna" scarica
 * l'APK (con l'impronta, se GitHub la dà) e passa all'installer di sistema, che chiede la conferma
 * all'utente (su iOS "Scarica da GitHub"). "Più tardi" e "Non avvisarmi più" li gestisce chi mostra il
 * foglio.
 */
@Composable
fun UpdateSheet(release: ReleaseInfo, onSnooze: () -> Unit, onDisableAlerts: () -> Unit, onDismiss: () -> Unit) {
    val ui = LocalUi.current
    var progress by remember { mutableFloatStateOf(-1f) }
    ReleaseSheetLayout(release, isUpdate = true, onDismiss = onDismiss) { close ->
        if (progress >= 0f) {
            WavyProgress(progress, Modifier.fillMaxWidth().padding(vertical = 8.dp))
            Text("Scarico l'aggiornamento…", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
            return@ReleaseSheetLayout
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
            Text("Aggiorna", Modifier.padding(start = 8.dp), style = Theme.type.style(15, 600))
        }
        Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onSnooze(); close() }) { Text("Più tardi") }
            TextButton(onClick = { onDisableAlerts(); close() }) { Text("Non avvisarmi più") }
        }
        Text(
            "Gli avvisi si riattivano in Impostazioni › Generale.", style = Theme.type.style(11), color = Theme.scheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}
