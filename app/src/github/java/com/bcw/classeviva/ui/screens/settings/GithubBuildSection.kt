package com.bcw.classeviva.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import kotlinx.coroutines.launch

/**
 * Impostazioni › Generale › Build GitHub: il banner da rimostrare, gli avvisi delle nuove versioni e il
 * menu di debug. Solo nella build GitHub (sta in `src/github`, come tutto ciò che il Play Store non ammette).
 */
@Composable
internal fun GithubBuildSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    ListGroup(
        header = "Build GitHub",
        footer = "In questa build tutto è sbloccato, comprese le funzioni di BCW+. All'apertura BCW controlla su GitHub se c'è una versione più recente, che si installa dentro all'app.",
    ) {
        item { ToggleRow("Mostra il banner nelle Impostazioni", prefs.showsPlusBanner, { prefs.set("showsPlusBanner", it) }, icon = "github") }
        item { ToggleRow("Avvisa delle nuove versioni", prefs.updateAlerts, { prefs.set("updateAlerts", it) }, icon = "systemUpdate") }
        // Il menu di debug, di serie nascosto (richiesta dell'utente, iOS 4.1): la voce va in fondo alle Impostazioni.
        item { ToggleRow("Mostra il menu di debug", DebugOverrides.menuVisible, { DebugOverrides.menuVisible = it }, icon = "tune", subtitle = "In fondo alle Impostazioni") }
        item {
            ButtonRow("Cerca aggiornamenti", "update", {
                if (checking) return@ButtonRow
                checking = true
                scope.launch {
                    val result = ui.updates.latestUpdate()
                    checking = false
                    result.fold(
                        onSuccess = { release -> if (release == null) ui.toast("Hai già l'ultima versione di BCW") else ui.updateRelease = release },
                        onFailure = { ui.toast("Non riesco a contattare GitHub: riprova più tardi") },
                    )
                }
            }, enabled = !checking)
        }
    }
}
