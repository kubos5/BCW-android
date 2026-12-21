package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.companion.CompanionDebugMessage.Action
import com.bcw.classeviva.data.companion.CompanionDebugState
import com.bcw.classeviva.data.companion.CompanionLink
import com.bcw.classeviva.data.companion.NowScene
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.ValueRow
import com.bcw.classeviva.ui.screens.timetable.TimeField
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt

/**
 * Impostazioni › Debug, parte di BCW Companion (4.2, come su iOS): stato e prova del collegamento con l'orologio,
 * il dialogo dell'accesso con il telefono e le prove dell'orologio, comandate da qui con `CompanionLink` (le stesse
 * del menu di debug di BCW Companion).
 */
@Composable
internal fun CompanionDebugSection() {
    if (!showsCompanion()) return
    val link = LocalModel.current.companion
    val ui = LocalUi.current
    val installed = link.status.isInstalled
    LaunchedEffect(link.status.isReachable) { if (link.status.isReachable) link.debugRequestStatus() }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ListGroup(
            header = "BCW Companion",
            footer = "La risposta arriva anche con BCW Companion chiusa, se l'orologio è vicino. Sincronizzando partono adesso impostazioni e orari.",
        ) {
            item { ValueRow("Collegamento", link.status.title, icon = "watch") }
            item { ValueRow("Ultimo contatto", link.lastReceived?.let { Dates.fromEpochMillis(it) }?.let { "${Fmt.shortDay(it.toLocalDate())}, ${Fmt.time(it)}" } ?: "Mai", icon = "schedule") }
            item { ButtonRow("Prova il collegamento", "link", link::debugPing, enabled = installed, subtitle = pingText(link)) }
            item {
                ButtonRow("Sincronizza ora", "refresh", {
                    link.debugSyncNow()
                    ui.toast("Dati inviati all'orologio")
                }, enabled = installed)
            }
            item {
                ButtonRow("Dialogo \"Accedere sull'orologio?\"", "userPlus", { link.pendingAccountRequest = true }, subtitle = "Come se l'orologio avesse chiesto gli account")
            }
        }
        WatchOverrides(link)
        WatchCommands(link)
    }
}

private fun pingText(link: CompanionLink): String? = when (val ping = link.ping) {
    CompanionLink.Ping.None -> null
    CompanionLink.Ping.Waiting -> "In attesa della risposta…"
    is CompanionLink.Ping.Answered -> "Risposta in ${ping.milliseconds} ms"
    CompanionLink.Ping.Failed -> "Nessuna risposta: apri BCW Companion e riprova"
}

/** Le prove dell'orologio, comandate dal telefono. */
@Composable
private fun WatchOverrides(link: CompanionLink) {
    val installed = link.status.isInstalled
    val state = link.watchDebug ?: CompanionDebugState()
    fun change(next: CompanionDebugState) = link.debugApply(next)
    ListGroup(
        header = "Prove sull'orologio",
        footer = when {
            !installed -> "Serve BCW Companion installata su un orologio abbinato."
            link.watchDebug == null -> "Le prove attive si leggono quando l'orologio risponde."
            else -> "Le stesse del menu di debug dell'orologio: cambiano subito."
        },
    ) {
        item {
            ToggleRow(
                "Menu di debug sull'orologio", state.menuVisible ?: false, { change(state.copy(menuVisible = it)) }, icon = "tune",
                subtitle = "In fondo alle Impostazioni di BCW Companion", enabled = installed,
            )
        }
        item {
            ListRow("Adesso mostra", leading = { FormIcon("timer") }, enabled = installed, trailing = {
                SelectButton(NowScene.entries.map { it to it.title }, state.scene, { change(state.copy(scene = it)) }, enabled = installed)
            })
        }
        item {
            ListRow("Build", leading = { FormIcon("workspacePremium") }, enabled = installed, trailing = {
                SelectButton(DebugOverrides.PlusState.entries.map { it.name to it.title }, state.plus, { change(state.copy(plus = it)) }, enabled = installed)
            })
        }
        item {
            ListRow("Rete", leading = { FormIcon("wifiOff") }, enabled = installed, trailing = {
                SelectButton(DebugOverrides.Network.entries.map { it.name to it.title }, state.network, { change(state.copy(network = it)) }, enabled = installed)
            })
        }
        val minute = state.clockMinute
        item {
            ToggleRow(
                "Ora simulata", minute != null, { on -> change(state.copy(clockMinute = if (on) Dates.nowMinute() else null)) }, icon = "schedule",
                subtitle = minute?.let { "L'orologio fa come se fossero le ${TimeOfDay.string(it)}" } ?: "Ora vera nell'orario", enabled = installed,
            )
        }
        if (minute != null) item {
            ListRow("Ora", leading = { FormIcon("clock") }, trailing = { TimeField(minute, { change(state.copy(clockMinute = it)) }, title = "Ora simulata") })
        }
        item {
            ToggleRow(
                "Lezione in corso nelle complicazioni", state.widgetNowLesson, { change(state.copy(widgetNowLesson = it)) }, icon = "widgets",
                subtitle = "La prima lezione di oggi è iniziata da 20 minuti", enabled = installed,
            )
        }
        item { ButtonRow("Togli tutte le prove dell'orologio", "x", { change(CompanionDebugState(menuVisible = state.menuVisible)) }, enabled = installed) }
    }
}

@Composable
private fun WatchCommands(link: CompanionLink) {
    val ui = LocalUi.current
    val installed = link.status.isInstalled
    var kind by rememberSaveable { mutableStateOf<NewsKind?>(NewsKind.grades) }
    fun command(action: Action, message: String) {
        link.debugCommand(action)
        ui.toast(message)
    }
    ListGroup(header = "Comandi all'orologio", footer = "La diagnostica non contiene nomi, credenziali né dati di Classeviva.") {
        item { ButtonRow("Aggiorna i dati", "refresh", { command(Action.refresh, "Aggiornamento chiesto all'orologio") }, enabled = installed) }
        item { ButtonRow("Ricarica riquadri e complicazioni", "widgets", { command(Action.reloadWidgets, "Riquadri e complicazioni in ricarica") }, enabled = installed) }
        item { ButtonRow("Apri la demo", "school", { command(Action.startDemo, "Demo aperta sull'orologio") }, enabled = installed) }
        item {
            ListRow("Notifica di prova", leading = { FormIcon("bell") }, enabled = installed, trailing = {
                SelectButton(NewsKind.entries.map<NewsKind, Pair<NewsKind?, String>> { it to it.title } + (null to "Promemoria"), kind, { kind = it }, enabled = installed)
            })
        }
        item {
            ButtonRow("Invia tra 5 secondi", "send", {
                link.debugCommand(Action.testNotification, news = kind)
                ui.toast("Notifica chiesta all'orologio")
            }, enabled = installed)
        }
        val report = link.watchReport
        if (report != null) {
            item { ListRow("Diagnostica", subtitle = report, multiline = true, leading = { FormIcon("info") }) }
            item { ButtonRow("Copia la diagnostica dell'orologio", "copy", { ui.copy(report, "Diagnostica copiata") }) }
        } else item { ButtonRow("Chiedi la diagnostica", "info", { command(Action.requestStatus, "Diagnostica chiesta all'orologio") }, enabled = installed) }
    }
}
