package com.bcw.classeviva.ui.screens.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.platform.LiveProgress
import com.bcw.classeviva.platform.LiveTapAction
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.LiveUpdatePreview
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block

/** Sottotitolo della voce in Impostazioni › Orario. */
@Composable
fun liveUpdateSummary(): String {
    val model = LocalModel.current
    val p = model.preferences
    return when {
        !p.showsTimetableTab -> "Spenta con la scheda nascosta"
        !PlusStore.isUnlocked -> "Richiede BCW+"
        p.liveUpdates -> "Si avvia da sola"
        else -> "Solo dalla card di oggi"
    }
}

/**
 * Impostazioni › Orario › Lezione in corso (come "Attività in diretta" di iOS 4.1, richiesta dell'utente):
 * l'anteprima della notifica, l'avvio automatico, il tempo nella barra di stato di Android 16 e cosa fa
 * un tocco. Tutto solo su questo dispositivo. Con la scheda Orario nascosta la notifica è spenta e qui
 * non si accende; la scelta resta e torna riaccendendo la scheda.
 */
@Composable
fun LiveUpdateSettingsScreen() {
    val model = LocalModel.current
    val context = LocalContext.current
    val p = model.preferences
    val withPermission = rememberNotificationPermission()
    val notifications = Notifier.canNotify(context)
    val available = p.showsTimetableTab && PlusStore.isUnlocked
    // Il tempo nella barra di stato c'è solo con le notifiche in evidenza di Android 16.
    val promotion = LiveUpdates.canPromote(context)
    fun refresh() = LiveUpdates.refresh(context)
    PageScaffold(title = "Lezione in corso", gap = 24.dp) {
        block("preview") {
            LiveUpdatePreview(
                p.bool("liveActivityExtendedTime"), enabled = available && p.liveUpdates, showsChip = promotion != null,
                lessonOnly = LiveProgress.of(p.string("liveActivityProgress")) == LiveProgress.lesson,
            )
        }
        block("toggle") {
            ListGroup(
                footer = when {
                    !p.showsTimetableTab -> "Con la scheda Orario nascosta la lezione in corso è spenta: riaccendi la scheda per usarla."
                    !PlusStore.isUnlocked -> "La lezione in corso, con l'orario e i widget, si sblocca con BCW+."
                    !notifications -> "Le notifiche di BCW sono spente: accendile per vedere la lezione in corso."
                    else -> "La lezione in corso e il tempo che manca nelle notifiche e nella schermata di blocco, da mezz'ora prima della prima lezione. Si avvia anche dalla card di oggi, e ogni evento può fare eccezione."
                },
            ) {
                item {
                    ToggleRow(
                        "Lezione in corso", p.liveUpdates && p.showsTimetableTab, { on ->
                            if (on) withPermission { p.set("liveUpdates", true); refresh() } else { p.set("liveUpdates", false); refresh() }
                        }, icon = "lockClock", subtitle = "Si avvia da sola nei giorni di lezione", enabled = available,
                    )
                }
                item {
                    ToggleRow(
                        "Anche nei giorni di vacanza", p.liveUpdatesOnHolidays, { p.set("liveUpdatesOnHolidays", it); refresh() },
                        icon = "beach", subtitle = "Vacanze e chiusure del calendario scolastico", enabled = available,
                    )
                }
                if (!available && p.showsTimetableTab && !PlusStore.isUnlocked) item {
                    ButtonRow("Scopri BCW+", "lockOpen", { PlusStore.presentPaywall() })
                }
                // Android 16: le notifiche in evidenza si possono spegnere per app.
                if (promotion == false && available) item {
                    ButtonRow("Mostra in evidenza", "externalLink", {
                        val intent = Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }.onFailure {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        }
                    }, subtitle = "Android non la mostra nella barra di stato e nella schermata di blocco")
                }
            }
        }
        block("options") {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) {
                // Solo dove c'è la pillola nella barra di stato (Android 16), come la Dynamic Island su iOS.
                if (promotion != null && Build.VERSION.SDK_INT >= 36) {
                    ListGroup(header = "Barra di stato", footer = "Di serie il tempo nella pillola della barra di stato è compatto: 1h23, 45min. Nell'ultimo minuto conta i secondi.") {
                        item {
                            ToggleRow("Ora estesa", p.bool("liveActivityExtendedTime"), { on ->
                                p.set("liveActivityExtendedTime", on)
                                refresh()
                            }, icon = "timer", subtitle = "Come 1:23:45", enabled = available)
                        }
                    }
                }
                ListGroup(header = "Barra", footer = "Di serie la barra segue solo la lezione in corso, o l'attesa e l'intervallo. Con tutta la giornata ogni lezione ha un tratto nel colore della materia.") {
                    item {
                        ListRow("Avanzamento", leading = { FormIcon("timeline") }, enabled = available, trailing = {
                            SelectButton(
                                LiveProgress.entries.map { it to it.title }, LiveProgress.of(p.string("liveActivityProgress")),
                                { p.set("liveActivityProgress", it.name); refresh() }, androidx.compose.ui.Modifier.fillMaxWidth(0.55f), enabled = available, maxLines = 2,
                            )
                        })
                    }
                }
                ListGroup(header = "Tocco", footer = "«Mostra l'evento» apre la lezione in corso o la prossima, o l'intervallo; a lezioni finite il giorno.") {
                    item {
                        ListRow("Toccando la notifica", leading = { FormIcon("hand") }, enabled = available, trailing = {
                            SelectButton(
                                LiveTapAction.entries.map { it to it.title }, LiveTapAction.of(p.string("liveActivityTapAction")),
                                { p.set("liveActivityTapAction", it.name); refresh() }, enabled = available,
                            )
                        })
                    }
                }
            }
        }
    }
}
