package com.bcw.classeviva.ui.screens.settings

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.Nightly
import com.bcw.classeviva.data.NightlyChannel
import com.bcw.classeviva.data.ReleaseInfo
import com.bcw.classeviva.data.nightlyTrials
import com.bcw.classeviva.data.stableOver
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.InstallSheet
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.LoadingCard
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.ReleaseBlock
import com.bcw.classeviva.ui.components.ValueRow
import com.bcw.classeviva.ui.components.releaseBlocks
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Fmt
import androidx.compose.ui.unit.dp

/** Impostazioni › Debug: si passa alla nightly o, se è già installata, si cambia prova. */
@Composable
internal fun NightlySection() {
    val nav = LocalNavigator.current
    val installed = NightlyChannel.installed
    ListGroup(
        header = "Nightly",
        footer = if (installed != null) "BCW ti avvisa delle build nuove di questa prova e delle versioni stabili più recenti."
        else "Build di prova delle funzioni in lavorazione, da GitHub. Si installano al posto di BCW, con i tuoi dati, e torni alla stabile quando vuoi.",
    ) {
        if (installed != null) item { ValueRow("Installata", "${installed.name} ${installed.number}", icon = "wand") }
        item {
            NavigationRow(
                if (installed != null) "Cambia prova o torna alla stabile" else "Passa alla nightly", { nav.push(Page.Nightly) },
                subtitle = if (installed != null) null else "Scegli che cosa provare", leading = { FormIcon("update") },
            )
        }
    }
}

/** Che cosa provare: il primo paragrafo delle note, prima dell'elenco delle modifiche. */
private fun Nightly.summary(): String? = (releaseBlocks(release.notes).firstOrNull() as? ReleaseBlock.Paragraph)?.text

/**
 * Impostazioni › Debug › Nightly (richiesta dell'utente, 5.0): le funzioni in lavorazione da provare, una build per
 * categoria, e il ritorno alla stabile. Se ne installa una alla volta, al posto di BCW: da lì arrivano gli
 * aggiornamenti di quella categoria (`NightlyChannel`).
 */
@Composable
fun NightlyScreen() {
    val ui = LocalUi.current
    val installed = NightlyChannel.installed
    var attempt by remember { mutableIntStateOf(0) }
    var releases by remember { mutableStateOf<Result<List<ReleaseInfo>>?>(null) }
    var chosen by remember { mutableStateOf<ReleaseInfo?>(null) }
    LaunchedEffect(attempt) {
        releases = null
        releases = ui.updates.releases()
    }
    PageScaffold(title = "Nightly", gap = 24.dp, onRefresh = { releases = ui.updates.releases() }) {
        val list = releases?.getOrNull()
        val trials = list?.nightlyTrials(BuildConfig.VERSION_CODE).orEmpty()
        if (installed != null) block("installed") {
            val stable = list?.stableOver(BuildConfig.VERSION_CODE)
            ListGroup(
                header = "Installata",
                footer = if (list != null && trials.none { it.category == installed.category }) "Questa prova è finita: scegline un'altra o torna alla stabile." else null,
            ) {
                item { ValueRow(installed.name, "Build ${installed.number}", icon = "wand") }
                item {
                    ButtonRow(
                        "Torna alla stabile", "arrowUturn", { chosen = stable }, enabled = stable != null,
                        subtitle = when {
                            stable != null -> "BCW ${stable.version}"
                            list != null -> "Non c'è ancora una versione stabile da installare qui sopra"
                            else -> null
                        },
                    )
                }
            }
        }
        when {
            releases == null -> block("loading") { LoadingCard("Cerco le nightly…") }
            list == null -> block("error") {
                EmptyState("GitHub non risponde", "wifiOff", "Controlla la connessione e riprova.") {
                    Button(onClick = { attempt++ }) { Text("Riprova") }
                }
            }
            trials.isEmpty() -> block("empty") {
                EmptyState("Niente da provare", "update", "Quando esce una nightly la trovi qui.")
            }
            else -> block("trials") {
                ListGroup(
                    header = "Che cosa vuoi provare?",
                    footer = "Se ne installa una alla volta. Sono build di prova e possono avere problemi.",
                ) {
                    for (trial in trials) item(trial.category) {
                        val current = trial.category == installed?.category && trial.number <= installed.number
                        ListRow(
                            trial.name, multiline = true,
                            subtitle = listOfNotNull(
                                trial.summary(),
                                listOfNotNull("Build ${trial.number}", trial.release.publishedAt?.let { Fmt.dayMonth(it.toLocalDate()) }).joinToString(" · "),
                            ).joinToString("\n"),
                            onClick = if (current) null else ({ chosen = trial.release }),
                            trailing = {
                                if (current) Pill("Installata")
                                else {
                                    if (trial.category == installed?.category) Pill("Nuova", filled = true)
                                    Icon("chevronRight", size = 20.dp, tint = Theme.scheme.onSurfaceVariant)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    chosen?.let { InstallSheet(it) { chosen = null } }
}
