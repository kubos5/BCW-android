package com.bcw.classeviva.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.AverageMode
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.companion.CompanionStatus
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.ValueRow
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.ColorStyle
import com.bcw.classeviva.ui.theme.ContrastLevel
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * La voce Companion c'è sui telefoni, che si abbinano a un orologio Wear OS, e ovunque ci sia davvero un
 * orologio collegato (come su iOS, dove manca sull'iPad).
 */
@Composable
fun showsCompanion(): Boolean =
    LocalConfiguration.current.smallestScreenWidthDp < 600 || LocalModel.current.companion.status.isPaired

/** Lo stato di BCW Companion in una parola. */
val CompanionStatus.title: String
    get() = when {
        !isAvailable -> "Non disponibile"
        isReachable -> "Collegata"
        isInstalled -> "Installata"
        !isPaired -> "Nessun orologio"
        else -> "Non installata"
    }

/**
 * Impostazioni › Companion: BCW Companion su un orologio Wear OS (4.2, come `CompanionSettingsSection` di iOS).
 * Stato del collegamento, account da inviare all'orologio, impostazioni uguali al telefono o separate e, se
 * separate, quelle dell'orologio; sempre le notifiche dell'orologio, che sono solo sue.
 *
 * Le modifiche fatte qui vanno all'orologio con `CompanionLink.setWatchSetting` e arrivano anche se BCW Companion
 * è chiusa.
 */
@Composable
fun CompanionPane() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val link = model.companion
    val status = link.status
    val p = model.preferences
    val shares = p.companionSharesSettings
    LaunchedEffect(Unit) { link.refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (!PlusStore.isUnlocked) {
            ListGroup(footer = "BCW Companion è inclusa in BCW+, insieme a orario, widget e lezione in corso nelle notifiche.") {
                item {
                    NavigationRow("Sblocca BCW Companion", { PlusStore.presentPaywall() }, subtitle = "Con BCW+, ${PlusStore.price}", leading = { FormIcon("lock", Theme.scheme.primary) })
                }
            }
        }
        ListGroup(header = "Orologio", footer = statusFooter(status)) {
            item { ValueRow("BCW Companion", status.title, icon = "watch") }
            val last = link.lastReceived
            if (last != null && status.isInstalled) item { ValueRow("Ultimo contatto", lastContact(last), icon = "schedule") }
            if (status.isPaired && !status.isInstalled) item {
                if (BuildVariant.isPlayStore) ButtonRow("Installa sull'orologio", "download", {
                    openStoreOnWatch(context)
                    ui.toast("Continua sull'orologio")
                }) else ButtonRow("Scarica BCW Companion da GitHub", "download", { ui.openUrl("https://github.com/kubos5/BCW-android/releases/latest") })
            }
        }
        ListGroup(
            header = "Account",
            footer = "BCW Companion accede da sé a Classeviva e all'account BCW. Da qui le mandi gli account di questo telefono, senza scriverli sull'orologio.",
        ) {
            item {
                ButtonRow("Invia gli account all'orologio", "userPlus", {
                    scope.launch { ui.toast(if (link.sendAccounts()) "Account inviati" else "Orologio non raggiungibile: apri BCW Companion e riprova") }
                }, enabled = status.isInstalled && link.hasAccountsToSend)
            }
        }
        ListGroup(
            header = "Sincronizzazione",
            footer = if (shares) "Aspetto, voti e orario sono uguali su telefono e orologio: cambiandoli da una parte cambiano anche dall'altra."
            else "BCW Companion ha impostazioni sue, che cambi qui sotto o dall'orologio. Compiti fatti e orario restano in comune.",
        ) {
            item { ToggleRow("Impostazioni uguali al telefono", shares, { p.set("companionSharesSettings", it) }, icon = "link") }
        }
        if (!shares) WatchSettings(model)
        ListGroup(
            header = "Notifiche sull'orologio",
            footer = "BCW Companion controlla le novità da sé quando il telefono non l'ha fatto di recente, così non arrivano due volte. La prima volta l'orologio chiede il permesso.",
        ) {
            val kinds = (link.watchSettings["newsNotifications"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
            for (kind in NewsKind.entries) item(kind) {
                ToggleRow(kind.title, kind.name in kinds, { on ->
                    val next = NewsKind.entries.map { it.name }.filter { if (it == kind.name) on else it in kinds }
                    link.setWatchSetting("newsNotifications", JsonArray(next.map(::JsonPrimitive)))
                }, icon = kind.icon)
            }
            item("details") { WatchToggle(model, "notificationsHideDetails", "Nascondi i dettagli", "visibilityOff") }
        }
    }
}

private fun statusFooter(status: CompanionStatus): String? = when {
    !status.isAvailable -> "Il collegamento con l'orologio usa Google Play Services e un orologio con Wear OS abbinato a questo telefono."
    status.isPaired && !status.isInstalled && BuildVariant.isPlayStore -> "Si installa dal Play Store dell'orologio."
    status.isPaired && !status.isInstalled -> "Installa sull'orologio il file WEAR della release. Se hai BCW dal Play Store, prendi da lì anche BCW Companion: le due app si riconoscono solo se vengono dalla stessa parte."
    status.isInstalled && !status.isReachable -> "Le modifiche arrivano all'orologio appena torna vicino al telefono."
    else -> null
}

private fun lastContact(millis: Long): String {
    val date = Dates.fromEpochMillis(millis)
    return "${Fmt.relativeDayName(date.toLocalDate())} alle ${Fmt.time(date)}"
}

private fun openStoreOnWatch(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")).addCategory(Intent.CATEGORY_BROWSABLE)
    runCatching { RemoteActivityHelper(context).startRemoteActivity(intent) }
}

// MARK: - Impostazioni separate dell'orologio

/** Valore dell'orologio; finché non ha mandato i suoi si parte da quelli di questo telefono. */
private fun watchValue(model: AppModel, key: String): JsonElement? = model.companion.watchSettings[key] ?: model.preferences.values[key]

private fun watchBool(model: AppModel, key: String) = (watchValue(model, key) as? JsonPrimitive)?.booleanOrNull == true

private fun watchString(model: AppModel, key: String) = (watchValue(model, key) as? JsonPrimitive)?.contentOrNull

@Composable
private fun WatchToggle(model: AppModel, key: String, title: String, icon: String? = null) =
    ToggleRow(
        title, if (key == "notificationsHideDetails") (model.companion.watchSettings[key] as? JsonPrimitive)?.booleanOrNull == true else watchBool(model, key),
        { model.companion.setWatchSetting(key, JsonPrimitive(it)) }, icon = icon,
    )

@Composable
private fun WatchChoice(model: AppModel, key: String, title: String, options: List<Pair<String, String>>, default: String) {
    val current = watchString(model, key)?.takeIf { value -> options.any { it.first == value } } ?: default
    ListRow(title, trailing = { SelectButton(options, current, { model.companion.setWatchSetting(key, JsonPrimitive(it)) }, maxLines = 2) })
}

@Composable
private fun WatchSettings(model: AppModel) {
    ListGroup(header = "Aspetto sull'orologio", footer = "Sull'orologio BCW Companion usa sempre lo sfondo nero e il tema scuro di Wear OS.") {
        item {
            // Un colore scelto a mano (qui o sull'orologio) resta tra le scelte.
            val accent = watchString(model, "accentColor") ?: AccentPresets.first().first
            val custom = if (AccentPresets.any { it.first == accent }) emptyList() else listOf(accent to "Colore personalizzato")
            WatchChoice(model, "accentColor", "Colore", AccentPresets + custom, AccentPresets.first().first)
        }
        item { WatchChoice(model, "colorStyle", "Stile dei colori", ColorStyle.entries.map { it.name to it.title }, ColorStyle.tonalSpot.name) }
        item { WatchChoice(model, "contrast", "Contrasto", ContrastLevel.entries.map { it.name to it.title }, ContrastLevel.standard.name) }
    }
    ListGroup(header = "Voti sull'orologio") {
        item { WatchChoice(model, "averageMode", "Calcolo della media", AverageMode.entries.map { it.name to it.title }, AverageMode.subjectAverages.name) }
        item { WatchToggle(model, "weightedAverage", "Usa i pesi dei voti") }
    }
    ListGroup(header = "Orario e compiti sull'orologio") {
        item { WatchToggle(model, "timetableShowsTests", "Mostra le verifiche", "test") }
        item { WatchToggle(model, "hideCompletedHomework", "Nascondi i compiti fatti", "checklist") }
    }
}
