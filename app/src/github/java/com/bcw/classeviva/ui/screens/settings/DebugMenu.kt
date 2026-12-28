package com.bcw.classeviva.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.News
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.engine.SmartDebug
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.platform.BackgroundRefresh
import com.bcw.classeviva.platform.LiveDemoStart
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.platform.ReminderScheduler
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.Stepper
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.ValueRow
import com.bcw.classeviva.ui.screens.timetable.TimeField
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.Widgets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Impostazioni › Debug (richiesta dell'utente, iOS 4.1), di serie nascosto: prove dell'interfaccia (BCW+
 * come nella build del Play Store, ora simulata, rete lenta o assente), schermate da aprire (introduzione
 * da un passaggio, BCW+, note di rilascio, avvisi), modello delle funzioni intelligenti (`DebugModelScreen`), widget, lezione in corso nelle notifiche (prova con un
 * orario finto), notifiche (di prova, novità di nuovo nuove, aggiornamento in background) e diagnostica da
 * copiare; le nightly da installare (`NightlyScreen`, 5.0). Le prove sono in `DebugOverrides`. Rispetto a iOS mancano le animazioni lente (su Android ci
 * sono le opzioni sviluppatore), la finestra dell'iPad, l'App Group e l'acquisto promosso dall'App Store.
 */
fun LazyListScope.debugPane() {
    // Un elemento della lista per sezione: si compone solo quello che si vede.
    block("debug-plus") {
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (DebugOverrides.isActive) {
                ListGroup(footer = "Alcune prove sono attive: l'app non si comporta come al solito.") {
                    item {
                        val model = LocalModel.current
                        ButtonRow("Togli tutte le prove", "x", {
                            val parent = DebugOverrides.demoParent
                            val asksOther = !SmartDebug.tuning.isDefault
                            DebugOverrides.reset()
                            if (asksOther) model.smart.refresh()
                            if (parent) model.restartDemo()
                        })
                    }
                }
            }
            PlusSection()
        }
    }
    block("debug-nightly") { NightlySection() }
    block("debug-screens") { ScreensSection() }
    block("debug-interface") { InterfaceSection() }
    block("debug-model") { ModelSection() }
    block("debug-network") { NetworkSection() }
    block("debug-demo") { DemoSection() }
    block("debug-widgets") { WidgetsSection() }
    block("debug-live") { LiveSection() }
    block("debug-notifications") { NotificationsSection() }
    block("debug-diagnostics") { DiagnosticsSection() }
}

// MARK: - BCW+

@Composable
private fun PlusSection() {
    ListGroup(
        header = "BCW+",
        footer = "Come la build del Play Store: senza BCW+ orario, funzioni intelligenti, widget e lezione in corso sono bloccati, con BCW+ ci sono l'emblema in Tu e il grazie. L'acquisto è finto e riesce dopo un secondo. La scelta resta anche riaprendo BCW.",
    ) {
        item {
            ListRow("Build", leading = { FormIcon("workspacePremium") }, trailing = {
                SelectButton(DebugOverrides.PlusState.entries.map { it to it.title }, DebugOverrides.plus, { DebugOverrides.plus = it })
            })
        }
        item { ButtonRow("Schermata di BCW+", "sparkles", { PlusStore.debugPresentPaywall(thanks = false) }) }
        item { ButtonRow("Grazie dopo l'acquisto", "favorite", { PlusStore.debugPresentPaywall(thanks = true) }) }
    }
}

// MARK: - Schermate

/** I passaggi dell'introduzione, nello stesso ordine di `Step` in `Onboarding.kt`. */
private val ONBOARDING_STEPS = listOf(
    0 to "Benvenuto", 1 to "Colori", 2 to "Interfaccia", 3 to "Dashboard", 4 to "Funzioni",
    5 to "Notifiche", 6 to "Funzioni intelligenti", 7 to "Modello", 8 to "Classeviva", 9 to "Account BCW", 10 to "Orario", 11 to "Fine",
)

@Composable
private fun ScreensSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(1) }
    var working by remember { mutableStateOf<String?>(null) }
    fun presentRelease(update: Boolean) {
        working = if (update) "update" else "notes"
        scope.launch {
            val release = ui.updates.debugLatestRelease()
            working = null
            when {
                release == null -> ui.toast("GitHub non risponde")
                update -> ui.updateRelease = release
                else -> ui.releaseSheet = release
            }
        }
    }
    ListGroup(
        header = "Schermate",
        footer = "L'introduzione si chiude con \"Salta\" senza cambiare nulla. L'errore compare in cima a Dashboard e Voti fino al prossimo aggiornamento.",
    ) {
        item {
            ListRow("Introduzione da", leading = { FormIcon("school") }, trailing = {
                SelectButton(ONBOARDING_STEPS, step, { step = it })
            })
        }
        item { ButtonRow("Apri l'introduzione", "presentation", { ui.presentOnboarding(model.preferences.currentAccent, fromStep = step) }) }
        item { ButtonRow("Note di rilascio", "newReleases", { presentRelease(update = false) }, subtitle = if (working == "notes") "Caricamento…" else null) }
        item { ButtonRow("Avviso di versione nuova", "systemUpdate", { presentRelease(update = true) }, subtitle = if (working == "update") "Caricamento…" else null) }
        item {
            ButtonRow("Errore in cima alla pagina", "alertTriangle", {
                model.lastError = "Errore di prova dal menu di debug."
                ui.toast("Errore mostrato in Dashboard e Voti")
            })
        }
    }
}

// MARK: - Interfaccia

@Composable
private fun InterfaceSection() {
    val minute = DebugOverrides.nowMinute
    ListGroup(
        header = "Interfaccia",
        footer = "L'ora simulata vale per l'orario (evento in corso, card \"Adesso\"), non per i widget né per la lezione in corso nelle notifiche. Vale finché BCW resta aperta.",
    ) {
        item {
            ToggleRow(
                "Ora simulata", minute != null, { on -> DebugOverrides.nowMinute = if (on) Dates.minuteOfDay(java.time.LocalDateTime.now()) else null },
                icon = "schedule", subtitle = minute?.let { "L'orario fa come se fossero le ${TimeOfDay.string(it)}" } ?: "Ora vera nell'orario",
            )
        }
        if (minute != null) item {
            ListRow("Ora", leading = { FormIcon("clock") }, trailing = {
                TimeField(minute, { DebugOverrides.nowMinute = it }, title = "Ora simulata")
            })
        }
    }
}

// MARK: - Rete e dati

@Composable
private fun NetworkSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    ListGroup(
        header = "Rete e dati",
        footer = "La rete simulata vale per le richieste a Classeviva, anche nella demo: lenta per vedere i caricamenti, assente per i dati salvati e gli errori.",
    ) {
        item {
            ListRow("Rete", leading = { FormIcon("wifiOff") }, trailing = {
                SelectButton(DebugOverrides.Network.entries.map { it to it.title }, DebugOverrides.network, { DebugOverrides.network = it })
            })
        }
        item { ButtonRow("Aggiorna tutto", "refresh", { scope.launch { model.refreshAll() } }) }
        item {
            ButtonRow("Svuota la cache e aggiorna", "trash", {
                model.client?.cache?.clear()
                scope.launch { model.refreshAll() }
                ui.toast("Cache svuotata")
            })
        }
        item {
            val route = when (model.client?.homeworkRouteName) {
                "app" -> "API dell'app"
                "appList" -> "API dell'app (elenco)"
                "siteToken" -> "Sito con il token"
                "siteSession" -> "Sito con la sessione"
                else -> if (model.isDemo) "Demo" else "Nessuna risposta"
            }
            ValueRow("Compiti da", route, icon = "listUnchecked")
        }
    }
}

// MARK: - Demo

/**
 * La demo come account genitore (4.1.2, richiesta dell'utente; prima solo con il file `demo-parent`):
 * nelle Assenze compaiono le giustificazioni online di assenze, ritardi e uscite.
 */
@Composable
private fun DemoSection() {
    val model = LocalModel.current
    ListGroup(
        header = "Demo",
        footer = "Con l'account genitore la demo ha la tessera di un genitore e nelle Assenze si possono giustificare assenze, ritardi e uscite. Cambiandolo la demo si riapre. Le giustificazioni restano nella demo: non arriva niente a Classeviva.",
    ) {
        item {
            ToggleRow("Demo come account genitore", DebugOverrides.demoParent, { on ->
                DebugOverrides.demoParent = on
                model.restartDemo()
            }, icon = "users", subtitle = if (DebugOverrides.demoParent) "Account genitore" else "Account studente")
        }
        if (!model.isDemo) item { ButtonRow("Apri la demo", "school", { model.startDemo() }) }
    }
}

// MARK: - Widget

@Composable
private fun WidgetsSection() {
    val ui = LocalUi.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { installed = Widgets.installedCount(context) }
    ListGroup(
        header = "Widget",
        footer = "I widget si ridisegnano da soli quando cambiano i dati e all'inizio e alla fine di ogni lezione; \"Ricarica\" li ridisegna subito.",
    ) {
        item {
            ToggleRow("Lezione in corso nei widget", DebugOverrides.widgetNowLesson, { on ->
                DebugOverrides.widgetNowLesson = on
                scope.launch { Widgets.updateAll(context) }
            }, icon = "timer", subtitle = "La prima lezione di oggi è iniziata da 20 minuti")
        }
        item {
            NavigationRow("Galleria dei widget", { nav.push(Page.WidgetGallery) }, subtitle = "Tutti i widget, in chiaro e scuro, con i dati o con l'esempio", leading = { FormIcon("widgets") })
        }
        item {
            ButtonRow("Ricarica i widget", "refresh", {
                scope.launch {
                    Widgets.updateAll(context)
                    installed = Widgets.installedCount(context)
                    ui.toast("Widget ricaricati")
                }
            })
        }
        item { ValueRow("Widget aggiunti", installed?.toString() ?: "…", icon = "dashboard") }
    }
}

// MARK: - Lezione in corso

@Composable
private fun LiveSection() {
    val context = LocalContext.current
    val ui = LocalUi.current
    var unit by rememberSaveable { mutableIntStateOf(60) }
    var start by rememberSaveable { mutableStateOf(LiveDemoStart.soon) }
    val promotion = LiveUpdates.canPromote(context)
    ListGroup(
        header = "Lezione in corso",
        footer = "La prova usa un orario finto attorno a adesso, anche senza account né lezioni, e resta finché non finisce. Con la scheda Orario nascosta o BCW+ bloccata non parte.",
    ) {
        item { ValueRow("Notifiche permesse", if (Notifier.canNotify(context)) "Sì" else "No", icon = "bellActive") }
        item {
            ValueRow(
                "In evidenza (Android 16)", when (promotion) { null -> "Non disponibile"; true -> "Sì"; false -> "No" },
                icon = "lockClock", subtitle = "Nella barra di stato e nella schermata di blocco",
            )
        }
        item { ValueRow("Notifica", LiveUpdates.status, icon = "timeline") }
        item {
            ListRow("Durata delle fasi", leading = { FormIcon("timer") }, trailing = {
                Stepper("$unit s", { unit = (unit - 30).coerceAtLeast(30) }, { unit = (unit + 30).coerceAtMost(600) }, canMinus = unit > 30, canPlus = unit < 600)
            })
        }
        item {
            ListRow("Inizio", leading = { FormIcon("schedule") }, trailing = {
                SelectButton(LiveDemoStart.entries.map { it to it.title }, start, { start = it })
            })
        }
        if (LiveUpdates.isDemoRunning) item { ButtonRow("Ferma la prova", "x", { LiveUpdates.stopDemo(context) }) }
        else item {
            ButtonRow("Avvia la prova", "add", {
                if (!LiveUpdates.startDemo(context, unit, start)) ui.toast("La prova non parte: servono il permesso delle notifiche, la scheda Orario e BCW+")
            })
        }
        item {
            ButtonRow("Chiudi la notifica", "trash", {
                LiveUpdates.stopToday(context)
                ui.toast("Notifica chiusa: oggi non riparte da sola")
            }, destructive = true)
        }
    }
}

// MARK: - Notifiche

@Composable
private fun NotificationsSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf<NewsKind?>(NewsKind.grades) }
    var working by remember { mutableStateOf(false) }
    var reminders by remember { mutableIntStateOf(ReminderScheduler.scheduledCount(context)) }
    ListGroup(
        header = "Notifiche",
        footer = "Le notifiche di prova arrivano anche con BCW aperta. \"Rendi nuove le ultime novità\" dimentica l'ultimo elemento visto di ogni tipo: al prossimo aggiornamento torna come novità (non nella demo).",
    ) {
        item { ValueRow("Permesso", if (Notifier.canNotify(context)) "Concesso" else "Negato", icon = "bellActive") }
        item { ValueRow("Promemoria in programma", reminders.toString(), icon = "calendarClock") }
        item {
            ListRow("Notifica di prova", leading = { FormIcon("bell") }, trailing = {
                SelectButton(NewsKind.entries.map<NewsKind, Pair<NewsKind?, String>> { it to it.title } + (null to "Promemoria"), kind, { kind = it })
            })
        }
        item {
            ButtonRow("Invia tra 5 secondi", "send", {
                if (!Notifier.canNotify(context)) {
                    ui.toast("Le notifiche di BCW sono spente")
                    return@ButtonRow
                }
                ui.toast("La notifica arriva tra 5 secondi")
                val chosen = kind
                // Nello scope dell'app: arriva anche chiudendo BCW subito dopo.
                model.scope.launch {
                    delay(5_000)
                    News.sendTest(context.applicationContext, chosen, model.preferences.notificationsHideDetails)
                }
            })
        }
        item {
            ButtonRow("Rendi nuove le ultime novità", "history", {
                val count = model.forgetLatestNews()
                if (count == 0) ui.toast("Niente da rendere nuovo (serve un account vero)")
                else {
                    ui.toast("Aggiornamento in corso: arrivano le notifiche dei tipi attivi")
                    scope.launch { model.refreshAll() }
                }
            })
        }
        item {
            ButtonRow("Ripianifica i promemoria", "repeat", {
                model.rescheduleReminders()
                reminders = ReminderScheduler.scheduledCount(context)
                ui.toast("Promemoria ripianificati")
            })
        }
        item {
            ButtonRow("Aggiornamento in background", "update", {
                if (working) return@ButtonRow
                working = true
                scope.launch {
                    BackgroundRefresh.run(context)
                    working = false
                    reminders = ReminderScheduler.scheduledCount(context)
                    ui.toast("Aggiornamento in background eseguito")
                }
            }, subtitle = if (working) "In corso…" else "Come lo esegue Android: novità, widget e lezione in corso", enabled = !working)
        }
    }
}

// MARK: - Diagnostica

@Composable
private fun DiagnosticsSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val account = when {
        model.isDemo -> "Demo"
        model.isCloud -> "Account BCW · ${model.accounts.size} Classeviva"
        model.accounts.isEmpty() -> "Nessuno"
        else -> "Classeviva · ${model.accounts.size}"
    }
    val system = "Android ${Build.VERSION.RELEASE} · ${Build.MODEL}"
    ListGroup(
        header = "Diagnostica",
        footer = "La diagnostica copiata non contiene nomi, credenziali né dati di Classeviva: si può incollare in una segnalazione su GitHub.",
    ) {
        item { ValueRow("Versione", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", icon = "info", monospaced = true) }
        item { ValueRow("Build compilata", BuildVariant.compiled.title, icon = "github") }
        item { ValueRow("Sistema", system, icon = "android", monospaced = true) }
        item { ValueRow("Accesso", account, icon = "userCircle") }
        item {
            ButtonRow("Copia la diagnostica", "copy", {
                val prefs = model.preferences
                val lines = listOf(
                    "BCW ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), build ${BuildVariant.compiled.title}" +
                        if (DebugOverrides.simulatesPlayStore) ", simulata: ${DebugOverrides.plus.title}" else "",
                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
                    "Accesso: $account",
                    "Compiti da: ${model.client?.homeworkRouteName ?: if (model.isDemo) "demo" else "nessuna risposta"}",
                    "Scheda Orario: ${if (prefs.showsTimetableTab) "sì" else "no"}, tema ${prefs.string("appearance")}, colori del sistema ${if (prefs.dynamicColor) "sì" else "no"}",
                    "Widget aggiunti: ${Widgets.installedCount(context)}",
                    "Funzioni intelligenti: ${model.smart.chosen.title}, al lavoro ${model.smart.generator()?.id?.takeIf { !it.startsWith("cloud-") } ?: if (model.smart.canWrite) "servizio online" else "solo regole"}" +
                        if (SmartDebug.tuning.isDefault) "" else ", domande o parametri cambiati",
                    "Lezione in corso: automatica ${if (prefs.liveUpdates) "sì" else "no"}, in evidenza ${LiveUpdates.canPromote(context)?.let { if (it) "sì" else "no" } ?: "non disponibile"}",
                    "Notifiche: permesso ${if (Notifier.canNotify(context)) "concesso" else "negato"}, novità ${NewsKind.entries.count { prefs.newsEnabled(it) }} tipi, promemoria ${ReminderScheduler.scheduledCount(context)}",
                )
                ui.copy(lines.joinToString("\n"), "Diagnostica copiata")
            })
        }
        item {
            ButtonRow("Ricontrolla gli aggiornamenti", "systemUpdate", {
                ui.updates.debugResetChecks()
                ui.toast("Al prossimo avvio BCW controlla le versioni nuove")
            }, subtitle = "Dimentica \"Più tardi\": all'apertura si controlla di nuovo")
        }
    }
}
