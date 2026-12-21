package com.bcw.classeviva.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.Dialog
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.companion.CompanionLink
import com.bcw.classeviva.data.companion.NowScene
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.wear.platform.BackgroundRefresh
import com.bcw.classeviva.wear.platform.Diagnostics
import com.bcw.classeviva.wear.platform.Surfaces
import com.bcw.classeviva.wear.platform.rememberNotificationPermission
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.WearList
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.screens.phoneStatus
import com.bcw.classeviva.wear.ui.screens.updateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun removePlusTest() {
    DebugOverrides.plus = DebugOverrides.PlusState.automatic
}

/** Le scelte che si aprono in un `Dialog` sopra il menu. */
private enum class Picker(val title: String) { scene("Adesso mostra"), plus("Build"), network("Rete"), notification("Notifica di prova") }

/** Una notifica di prova: un tipo di novità o, con `null`, un promemoria. */
private fun title(kind: NewsKind?) = kind?.title ?: "Promemoria"

/**
 * Menu di debug di BCW Companion (solo build GitHub, anche in Release), come quello dell'app per il telefono:
 * cambia solo come BCW si mostra, niente arriva a Classeviva o all'account BCW.
 */
@Composable
fun DebugScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val permission = rememberNotificationPermission()
    var picker by remember { mutableStateOf<Picker?>(null) }
    var kind by remember { mutableStateOf<NewsKind?>(NewsKind.grades) }
    var result by remember { mutableStateOf<Pair<String, String>?>(null) }

    /** L'esito di un'azione, scritto in fondo alla sua sezione. */
    fun WearList.result(section: String) {
        result?.takeIf { it.first == section }?.let { note(it.second, key = "result-$section") }
    }

    WearScreen {
        title("Debug")
        item("reset") {
            Row("Togli tutte le prove", { DebugOverrides.reset() }, if (DebugOverrides.isActive) "Ce ne sono di attive" else "Nessuna attiva", enabled = DebugOverrides.isActive)
        }

        section("Adesso e orario")
        item("scene") { Row(Picker.scene.title, { picker = Picker.scene }, DebugOverrides.scene.title) }
        item("clock") {
            Switch("Ora simulata", DebugOverrides.nowMinute != null, { on -> DebugOverrides.nowMinute = if (on) Dates.minuteOfDay(Dates.now()) else null },
                DebugOverrides.nowMinute?.let(TimeOfDay::string))
        }
        DebugOverrides.nowMinute?.let { minute ->
            item("clock-back") { Row("10 minuti prima", { DebugOverrides.nowMinute = (minute - 10).coerceAtLeast(0) }) }
            item("clock-forward") { Row("10 minuti dopo", { DebugOverrides.nowMinute = (minute + 10).coerceAtMost(24 * 60 - 1) }) }
        }
        note("L'evento finto e l'ora simulata valgono finché l'app resta aperta.")

        section("BCW+")
        item("plus") { Row(Picker.plus.title, { picker = Picker.plus }, DebugOverrides.plus.title) }
        note("Senza BCW+ resta solo la schermata dell'acquisto, che qui è finto e riesce subito.")

        section("Rete, dati e demo")
        item("network") { Row(Picker.network.title, { picker = Picker.network }, DebugOverrides.network.title) }
        item("refresh") { Row(if (model.isRefreshing) "Aggiornamento…" else "Aggiorna tutto", { model.scope.launch { model.refreshAll() } }, enabled = !model.isRefreshing) }
        item("cache") {
            Row("Svuota la cache e aggiorna", {
                model.client?.cache?.clear()
                model.scope.launch { model.refreshAll() }
                result = "data" to "Cache svuotata."
            })
        }
        item("error") {
            Row("Errore di prova", {
                model.lastError = "Errore di prova dal menu di debug."
                result = "data" to "L'errore resta nella schermata iniziale fino al prossimo aggiornamento."
            })
        }
        if (model.isDemo) item("demo-timetable") {
            Row("Crea l'orario della demo", {
                model.scope.launch {
                    result = "data" to if (createDemoTimetable(model)) "Orario creato dalle lezioni della demo." else "La demo ha già un orario."
                }
            })
        } else item("demo") { Row("Apri la demo", { model.startDemo() }) }
        item("login") { Row("Schermata di accesso", { nav.go(Route.login(Route.CLASSEVIVA)) }) }
        result("data")

        section("Riquadri e complicazioni")
        item("surface-lesson") { Switch("Lezione in corso", DebugOverrides.widgetNowLesson, { DebugOverrides.widgetNowLesson = it; Surfaces.updateAll(context) }, "La prima lezione di oggi cominciata da 20 minuti") }
        item("surface-reload") {
            Row("Ricarica", {
                Surfaces.updateAll(context)
                result = "surfaces" to "Richiesto l'aggiornamento di riquadri e complicazioni."
            })
        }
        result("surfaces")

        section("Notifiche")
        item("permission") { Row("Permesso", { permission.request() }, if (permission.isGranted) "Concesso" else "Negato", enabled = !permission.isGranted) }
        item("notification-kind") { Row(Picker.notification.title, { picker = Picker.notification }, title(kind)) }
        item("notification") {
            Row("Invia tra 5 secondi", {
                val chosen = kind
                model.scope.launch {
                    result = "news" to if (Notifier.canNotify(context)) "Arriva tra 5 secondi." else "Le notifiche di BCW Companion sono spente."
                    delay(5_000)
                    Diagnostics.testNotification(context.applicationContext, model, chosen)
                }
            })
        }
        item("news") {
            Row("Rendi nuove le ultime novità", {
                if (model.forgetLatestNews() == 0) result = "news" to "Serve un account vero, con dati già scaricati."
                else {
                    result = "news" to "Aggiornamento in corso: arrivano i tipi attivi."
                    model.scope.launch { model.refreshAll() }
                }
            })
        }
        item("background") {
            Row("Aggiornamento in background", {
                result = "news" to "In corso…"
                model.scope.launch {
                    BackgroundRefresh.run(context)
                    result = "news" to "Aggiornamento in background eseguito."
                }
            })
        }
        result("news")

        val link = model.companion
        section("Telefono")
        item("phone") { Info("Stato", phoneStatus(model)) }
        item("contact") { Info("Ultimo contatto", link.lastReceived?.let { updateTime(Dates.fromEpochMillis(it)) } ?: "Mai") }
        item("ping") {
            Row("Prova il collegamento", { link.debugPing() }, when (val ping = link.ping) {
                CompanionLink.Ping.None -> null
                CompanionLink.Ping.Waiting -> "In attesa…"
                is CompanionLink.Ping.Answered -> "Risposta in ${ping.milliseconds} ms"
                CompanionLink.Ping.Failed -> "Nessuna risposta"
            })
        }
        item("sync") {
            Row("Sincronizza ora", {
                link.debugSyncNow()
                result = "phone" to "Impostazioni e orari inviati al telefono."
            })
        }
        item("send-status") {
            Row("Invia la diagnostica al telefono", {
                link.debugSendStatus()
                result = "phone" to "La trovi in BCW sul telefono, in Impostazioni › Debug."
            })
        }
        result("phone")

        section("Diagnostica")
        item("d-version") { Info("Versione", Diagnostics.version) }
        item("d-build") { Info("Build compilata", BuildVariant.compiled.title) }
        item("d-system") { Info("Sistema", Diagnostics.system) }
        item("d-model") { Info("Modello", Diagnostics.model) }
        item("d-screen") { Info("Schermo", Diagnostics.screen(context)) }
        item("d-account") { Info("Accesso", Diagnostics.account(model)) }
    }

    // L'ultima scelta aperta resta disegnata mentre il dialogo si chiude.
    var shown by remember { mutableStateOf(Picker.scene) }
    picker?.let { shown = it }
    Dialog(picker != null, { picker = null }) {
        when (shown) {
            Picker.scene -> PickerList(shown, NowScene.entries, DebugOverrides.scene, { it.title }) { DebugOverrides.scene = it; picker = null }
            Picker.plus -> PickerList(shown, DebugOverrides.PlusState.entries, DebugOverrides.plus, { it.title }) { DebugOverrides.plus = it; picker = null }
            Picker.network -> PickerList(shown, DebugOverrides.Network.entries, DebugOverrides.network, { it.title }) { DebugOverrides.network = it; picker = null }
            Picker.notification -> PickerList(shown, NewsKind.entries + null, kind, ::title) { kind = it; picker = null }
        }
    }
}

@Composable
private fun <T> PickerList(picker: Picker, options: List<T>, selected: T, title: (T) -> String, onSelect: (T) -> Unit) = WearScreen {
    title(picker.title)
    items(options, { title(it) }) { option -> Choice(title(option), option == selected, { onSelect(option) }) }
}
