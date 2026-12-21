package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ButtonDefaults
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.AverageMode
import com.bcw.classeviva.data.BCWServer
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.ColorStyle
import com.bcw.classeviva.ui.theme.ContrastLevel
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.argbFromHex
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.wear.BuildConfig
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.platform.rememberNotificationPermission
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.WearScreen
import com.bcw.classeviva.wear.ui.theme.hasWatchFaceColors
import kotlinx.coroutines.launch

/** Impostazioni di BCW Companion: di serie le stesse del telefono, o separate. */
@Composable
fun SettingsScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val preferences = model.preferences
    val settings = ThemeSettings.from(preferences)
    val notifications = rememberNotificationPermission()
    var versionTaps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    WearScreen {
        title("Impostazioni")
        item("shared") {
            Switch("Uguali al telefono", preferences.companionSharesSettings, { preferences.set("companionSharesSettings", it) })
        }
        note(
            if (preferences.companionSharesSettings) "Colori, voti, orario e notifiche cambiano insieme su telefono e orologio."
            else "Le impostazioni valgono solo qui. Compiti fatti e orario passano comunque.",
            key = "shared-note",
        )

        section("Aspetto")
        if (hasWatchFaceColors(context)) item("dynamic") {
            Switch("Colori del quadrante", preferences.dynamicColor, { preferences.set("dynamicColor", it) }, "Al posto del colore scelto")
        }
        item("accent") {
            Row(
                "Colore", { nav.go(Route.ACCENT) }, AccentPresets.firstOrNull { it.first == settings.accent }?.second ?: "Personalizzato",
                enabled = !settings.dynamicColor, leading = { Swatch(settings.accent) },
            )
        }
        for (choice in listOf(Choices.STYLE, Choices.CONTRAST)) choiceRow(choice, model, enabled = !settings.dynamicColor) { nav.go(Route.choice(choice)) }

        section("Voti")
        choiceRow(Choices.AVERAGE, model) { nav.go(Route.choice(Choices.AVERAGE)) }
        item("weighted") { Switch("Media ponderata", preferences.weightedAverage, { preferences.set("weightedAverage", it) }, "Usa il peso dei voti") }

        section("Orario e compiti")
        item("tests") {
            Switch("Verifiche di Classeviva nell'orario", preferences.timetableShowsTests, { preferences.set("timetableShowsTests", it) })
        }
        item("hide-done") { Switch("Nascondi i compiti fatti", preferences.hideCompletedHomework, { preferences.set("hideCompletedHomework", it) }) }

        section("Notifiche")
        items(NewsKind.entries, { "news-${it.name}" }) { kind ->
            Switch(kind.title, preferences.newsEnabled(kind), { on ->
                preferences.setNews(kind, on)
                if (on) notifications.request()
            })
        }
        item("private") { Switch("Nascondi i dettagli", preferences.notificationsHideDetails, { preferences.set("notificationsHideDetails", it) }) }
        if (!notifications.isGranted && NewsKind.entries.any { preferences.newsEnabled(it) }) {
            item("permission") { Row("Consenti le notifiche", { notifications.request() }, "Ora sono bloccate da Wear OS", "bell") }
        }
        note("Con BCW sul telefono vicino le novità arrivano da lì; altrimenti le controlla l'orologio.", key = "news-note")

        if (BuildVariant.isPlayStore) {
            section("BCW+")
            item("plus") { Info("BCW Companion", if (PlusStore.isUnlocked) "Attiva con BCW+" else "Richiede BCW+") }
            item("restore") { RestoreRow() }
        }

        section("Informazioni")
        item("phone") { Info("Telefono", phoneStatus(model)) }
        if (model.isCloud) item("server") { Info("Server BCW", BCWServer.displayName) }
        item("version") {
            // Sette tocchi, a meno di un secondo e mezzo l'uno dall'altro, mostrano il menu di debug.
            Row("Versione", {
                if (DebugOverrides.isAvailable && !DebugOverrides.menuVisible) {
                    val now = System.currentTimeMillis()
                    versionTaps = if (now - lastTap < 1_500) versionTaps + 1 else 1
                    lastTap = now
                    if (versionTaps >= 7) DebugOverrides.menuVisible = true
                }
            }, if (versionTaps in 4..6) "Ancora ${7 - versionTaps} tocchi per il menu di debug" else "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                colors = ButtonDefaults.childButtonColors())
        }

        if (DebugOverrides.isAvailable && DebugOverrides.menuVisible) {
            section("Build GitHub")
            item("debug-menu") { Switch("Mostra il menu di debug", true, { DebugOverrides.menuVisible = it }) }
            item("debug") { Row("Debug", { nav.go(Route.DEBUG) }, icon = "tune") }
        }
    }
}

@Composable
private fun com.bcw.classeviva.wear.ui.components.WearItem.RestoreRow() {
    val model = LocalModel.current
    var message by remember { mutableStateOf<String?>(null) }
    Row("Ripristina acquisti", {
        model.scope.launch {
            message = when (PlusStore.restore()) {
                PlusStore.RestoreResult.found -> "BCW+ è attiva"
                PlusStore.RestoreResult.notFound -> "Nessun acquisto trovato"
                PlusStore.RestoreResult.unavailable -> "Google Play non risponde"
            }
        }
    }, message, "refresh", enabled = !PlusStore.isRestoring)
}

/** Com'è messo il collegamento con BCW sul telefono. */
fun phoneStatus(model: AppModel): String {
    val status = model.companion.status
    val received = model.companion.lastReceived?.let { Dates.fromEpochMillis(it) }
    return when {
        !status.isPaired && received == null -> "Non collegato"
        status.isPaired && !status.isInstalled -> "BCW non installata"
        status.isReachable -> "Collegato"
        received != null -> "Sincronizzato ${updateTime(received)}"
        else -> "Non raggiungibile"
    }
}

/** Un campione del colore d'accento. */
@Composable
fun Swatch(hex: String) = Box(Modifier.size(ButtonDefaults.IconSize).clip(CircleShape).background(Color(argbFromHex(hex))))

/** Il colore d'accento, tra quelli proposti nell'app. */
@Composable
fun AccentScreen() {
    val preferences = LocalModel.current.preferences
    val nav = LocalNav.current
    val current = ThemeSettings.from(preferences).accent
    WearScreen {
        title("Colore")
        items(AccentPresets, { it.first }) { (hex, name) ->
            Choice(name, hex == current, {
                preferences.set("accentColor", hex)
                nav.back()
            }, icon = { Swatch(hex) })
        }
        if (AccentPresets.none { it.first == current }) item("custom") { Choice("Personalizzato", true, {}, "Scelto sul telefono", icon = { Swatch(current) }) }
    }
}

/** Le impostazioni con più scelte: titolo, opzioni e valore di ognuna. */
object Choices {
    const val STYLE = "colorStyle"
    const val CONTRAST = "contrast"
    const val AVERAGE = "averageMode"

    data class Option(val value: String, val title: String, val detail: String? = null)

    fun title(key: String) = when (key) {
        STYLE -> "Stile dei colori"
        CONTRAST -> "Contrasto"
        else -> "Calcolo della media"
    }

    fun options(key: String): List<Option> = when (key) {
        STYLE -> ColorStyle.entries.map { Option(it.name, it.title, it.subtitle) }
        CONTRAST -> ContrastLevel.entries.map { Option(it.name, it.title) }
        else -> AverageMode.entries.map { Option(it.name, it.title) }
    }

    fun current(key: String, model: AppModel): String = when (key) {
        STYLE -> ThemeSettings.from(model.preferences).style.name
        CONTRAST -> ThemeSettings.from(model.preferences).contrast.name
        else -> model.preferences.averageMode.name
    }
}

private fun com.bcw.classeviva.wear.ui.components.WearList.choiceRow(key: String, model: AppModel, enabled: Boolean = true, onClick: () -> Unit) = item(key) {
    val value = Choices.current(key, model)
    Row(Choices.title(key), onClick, Choices.options(key).firstOrNull { it.value == value }?.title, enabled = enabled)
}

/** La pagina con le scelte di un'impostazione. */
@Composable
fun ChoiceScreen(key: String) {
    val model = LocalModel.current
    val nav = LocalNav.current
    val current = Choices.current(key, model)
    WearScreen {
        title(Choices.title(key))
        items(Choices.options(key), { it.value }) { option ->
            Choice(option.title, option.value == current, {
                model.preferences.set(key, option.value)
                nav.back()
            }, option.detail)
        }
    }
}
