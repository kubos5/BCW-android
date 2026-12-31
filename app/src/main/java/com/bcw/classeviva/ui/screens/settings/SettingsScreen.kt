package com.bcw.classeviva.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.AppearanceMode
import com.bcw.classeviva.data.AverageMode
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.DashboardMode
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.SyncCategory
import com.bcw.classeviva.data.TitleAbbreviation
import com.bcw.classeviva.data.Preferences
import com.bcw.classeviva.data.timetable.Alignment as TTAlignment
import com.bcw.classeviva.platform.AppIcon
import com.bcw.classeviva.platform.AppIcons
import com.bcw.classeviva.platform.Platform
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.IconBadge
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListGroupScope
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.NavigationRow
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.ReminderPreview
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.Stepper
import com.bcw.classeviva.ui.components.SupportTopic
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.ValueRow
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.screens.timetable.ClassTimetableSection
import com.bcw.classeviva.ui.screens.timetable.TimetableBackupSection
import com.bcw.classeviva.ui.screens.timetable.requestAlignment
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.ColorEngine
import com.bcw.classeviva.ui.theme.ColorStyle
import com.bcw.classeviva.ui.theme.ContrastLevel
import com.bcw.classeviva.ui.theme.CornerStyle
import com.bcw.classeviva.ui.theme.MotionStyle
import com.bcw.classeviva.ui.theme.RoundedText
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.argbFromHex
import com.bcw.classeviva.ui.theme.hexFromArgb
import com.bcw.classeviva.ui.theme.normalizeHex
import com.materialkolor.hct.Hct
import kotlinx.coroutines.launch

const val VERSION = BuildConfig.VERSION_NAME

enum class SettingsPane(val title: String, val icon: String) {
    general("Generale", "gear"),
    appearance("Aspetto", "palette"),
    /** Dalla 5.0: ciò che BCW ricava dai testi del registro, con regole o con un modello. */
    smart("Funzioni intelligenti", "sparkles"),
    grades("Voti", "graduationCap"),
    dashboard("Dashboard", "dashboard"),
    timetable("Orario", "timetable"),
    notifications("Notifiche", "bellActive"),
    accounts("Account", "users"),
    /** Menu di debug: solo nella build GitHub e se l'utente lo mostra (`DebugOverrides.menuVisible`, di serie spento). */
    debug("Debug", "tune"),
}

@Composable
private fun paneTint(p: SettingsPane) = when (p) {
    SettingsPane.general -> Theme.scheme.onSurfaceVariant
    SettingsPane.appearance -> Theme.scheme.tertiary
    SettingsPane.grades -> Theme.colors.subject(1).color
    SettingsPane.dashboard -> Theme.scheme.primary
    SettingsPane.timetable -> Theme.colors.subject(3).color
    SettingsPane.notifications -> Theme.colors.fair.color
    SettingsPane.smart -> Theme.scheme.tertiary
    SettingsPane.accounts -> Theme.colors.subject(5).color
    SettingsPane.debug -> Theme.scheme.error
}

/** Impostazioni: elenco delle sottopagine. */
@Composable
fun SettingsScreen() {
    val nav = LocalNavigator.current
    // BCW+, il grazie dopo l'acquisto o la build GitHub (`PlusBanner`).
    val showsBanner = showsPlusBanner(LocalModel.current.preferences.showsPlusBanner)
    val fadeIn = Theme.motion.defaultEffectsSpec<Float>()
    val fadeOut = Theme.motion.fastEffectsSpec<Float>()
    val placement = Theme.motion.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
    PageScaffold(title = "Impostazioni") {
        if (showsBanner) item(key = "plusBanner") {
            Box(Modifier.fillMaxWidth().animateItem(fadeInSpec = fadeIn, placementSpec = placement, fadeOutSpec = fadeOut)) { PlusBanner() }
        }
        val groups = listOfNotNull(
            listOf(SettingsPane.general, SettingsPane.appearance, SettingsPane.smart),
            listOf(SettingsPane.grades, SettingsPane.dashboard, SettingsPane.timetable, SettingsPane.notifications),
            listOf(SettingsPane.accounts),
            // Il menu di debug in fondo, solo se l'utente lo mostra (richiesta dell'utente, iOS 4.1).
            if (DebugOverrides.menuVisible) listOf(SettingsPane.debug) else null,
        )
        for ((i, group) in groups.withIndex()) item(key = "g$i") {
            ListGroup(Modifier.animateItem(fadeInSpec = fadeIn, placementSpec = placement, fadeOutSpec = fadeOut)) {
                for (p in group) item(p) {
                    NavigationRow(p.title, { nav.push(if (p == SettingsPane.accounts) Page.Account else Page.SettingsPane(p.name)) }, leading = { IconBadge(p.icon, paneTint(p)) })
                }
            }
        }
    }
}

@Composable
fun SettingsPaneScreen(name: String) {
    val pane = runCatching { SettingsPane.valueOf(name) }.getOrDefault(SettingsPane.general)
    PageScaffold(title = pane.title, gap = 24.dp) {
        when (pane) {
            SettingsPane.general -> generalPane()
            SettingsPane.appearance -> block("appearance") { AppearancePane() }
            SettingsPane.grades -> block("grades") { GradesPane() }
            SettingsPane.dashboard -> block("dashboard") { DashboardPane() }
            SettingsPane.timetable -> block("timetable") { TimetablePane() }
            SettingsPane.notifications -> block("notifications") { NotificationsPane() }
            SettingsPane.smart -> smartPane()
            SettingsPane.accounts -> block("accounts") { AccountsContent() }
            SettingsPane.debug -> debugPane()
        }
    }
}

// MARK: - Generale

private fun androidx.compose.foundation.lazy.LazyListScope.generalPane() {
    block("security") { SecuritySection() }
    block("data") {
        val model = LocalModel.current
        val ui = LocalUi.current
        val scope = rememberCoroutineScope()
        ListGroup(header = "Dati") {
            item { ButtonRow("Aggiorna tutto", "refresh", { scope.launch { model.refreshAll() } }) }
            item { ButtonRow("Azzera compiti segnati come fatti", "listUnchecked", {
                ui.ask("Azzerare i compiti fatti?", "Tutti i compiti torneranno da fare.", "Azzera", destructive = true) {
                    model.preferences.clearCompleted()
                    model.rescheduleReminders()
                }
            }) }
        }
    }
    block("about") { AboutSection() }
    block("plus") { PlusSettingsSection() }
    block("onboarding") {
        val model = LocalModel.current
        val ui = LocalUi.current
        ListGroup { item { ButtonRow("Rivedi l'introduzione", "sparkles", { ui.presentOnboarding(model.preferences.currentAccent) }) } }
    }
    block("github") { GithubSection() }
}

/**
 * Informazioni: versione e build, note di rilascio e Classeviva sul web. Sette tocchi di fila su
 * "Versione" mostrano il menu di debug (richiesta dell'utente, iOS 4.1: come le opzioni sviluppatore di
 * Android), utile quando la voce in "Build GitHub" non c'è (build del Play Store simulata). Nella build
 * del Play Store vera il menu non esiste.
 */
@Composable
private fun AboutSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var loadingNotes by remember { mutableStateOf(false) }
    // Tocchi di fila su "Versione" (entro 2 secondi l'uno dall'altro): numero e istante dell'ultimo.
    val taps = remember { longArrayOf(0L, 0L) }
    fun versionTapped() {
        val now = android.os.SystemClock.uptimeMillis()
        val count = if (now - taps[1] < 2000) taps[0] + 1 else 1
        taps[0] = count
        taps[1] = now
        if (DebugOverrides.menuVisible) {
            if (count >= 3) ui.toast("Il menu di debug è già attivo")
            return
        }
        if (count >= 7) {
            taps[0] = 0
            taps[1] = 0
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
            DebugOverrides.menuVisible = true
            ui.toast("Menu di debug attivo: lo trovi in fondo alle Impostazioni")
        } else if (count >= 3) {
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            val left = 7 - count
            ui.toast(if (left == 1L) "Ancora 1 tocco per il menu di debug" else "Ancora $left tocchi per il menu di debug")
        }
    }
    ListGroup(
        header = "Informazioni",
        footer = if (model.isCloud) "BCW (Better ClasseViVa) è un'app non ufficiale, non affiliata a Gruppo Spaggiari Parma S.p.A. Le credenziali sono salvate cifrate nel tuo account BCW e su questo dispositivo."
        else "BCW (Better ClasseViVa) è un'app non ufficiale, non affiliata a Gruppo Spaggiari Parma S.p.A. Le credenziali restano cifrate su questo dispositivo e vanno solo ai server di Classeviva.",
    ) {
        item { ValueRow("Versione", VERSION, monospaced = true, onClick = if (DebugOverrides.isAvailable) ::versionTapped else null) }
        item { ValueRow("Build", BuildVariant.current.title, monospaced = true) }
        item {
            ListRow("Note di rilascio", subtitle = "Le novità dell'ultima versione di BCW", leading = { FormIcon("newReleases") }, enabled = !loadingNotes, onClick = {
                loadingNotes = true
                scope.launch {
                    val result = ui.updates.latestNotes()
                    loadingNotes = false
                    result.fold(
                        onSuccess = { release -> if (release != null) ui.releaseSheet = release else ui.toast("Non ci sono ancora note di rilascio su GitHub") },
                        onFailure = { ui.toast("Non riesco a contattare GitHub: riprova più tardi") },
                    )
                }
            }, trailing = {
                if (loadingNotes) androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon("chevronRight", size = 18.dp, tint = Theme.scheme.onSurfaceVariant)
            })
        }
        item { ListRow("Apri Classeviva sul web", leading = { FormIcon("compass") }, onClick = { ui.openUrl("https://web.spaggiari.eu") }, trailing = { Icon("externalLink", size = 18.dp, tint = Theme.scheme.onSurfaceVariant) }) }
    }
}

private data class GithubLink(val title: String, val subtitle: String, val icon: String, val url: String)

/** Le tre versioni di BCW, poi il backend e l'autore, in gruppi a parte (come Impostazioni > Generale > Su GitHub del web 3.3.1). */
private val githubLinkGroups = listOf(
    listOf(
        GithubLink("BCW", "BCW per iOS", "ios", "https://github.com/kubos5/BCW"),
        GithubLink("BCW-web", "BCW per Web", "globe", "https://github.com/kubos5/BCW-web"),
        GithubLink("BCW-android", "BCW per Android", "android", "https://github.com/kubos5/BCW-android"),
    ),
    listOf(GithubLink("BCW-api", "Backend", "api", "https://github.com/kubos5/BCW-api")),
    listOf(
        GithubLink("kubos5", "Autore di BCW <3", "favorite", "https://github.com/kubos5"),
        GithubLink("mikqsdev", "Contributore di BCW per Android", "volunteer", "https://github.com/mikqsdev"),
    ),
)

@Composable
private fun GithubSection() {
    val ui = LocalUi.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        githubLinkGroups.forEachIndexed { index, links ->
            ListGroup(header = if (index == 0) "Su GitHub" else null) {
                for (link in links) item(link.title) {
                    ListRow(
                        link.title, subtitle = link.subtitle, leading = { FormIcon(link.icon) },
                        onClick = { ui.openUrl(link.url) },
                        trailing = { Icon("externalLink", size = 18.dp, tint = Theme.scheme.onSurfaceVariant) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SecuritySection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val available = Platform.lockAvailable(context)
    ListGroup(header = "Sicurezza", footer = "BCW si blocca all'apertura e quando torni dopo averla lasciata in secondo piano. Si sblocca con l'impronta, il volto o il blocco schermo del telefono.") {
        item {
            ToggleRow("Blocca con lo sblocco del telefono", model.preferences.useLock && available, { on ->
                if (!on) model.preferences.set("useLock", false)
                else Platform.authenticate(context, "Attiva il blocco di BCW") { ok ->
                    if (ok) {
                        model.preferences.set("useLock", true)
                        ui.toast("Blocco attivato.")
                    }
                }
            }, icon = "lock", enabled = available, subtitle = if (available) null else "Imposta un blocco schermo nelle impostazioni del telefono")
        }
    }
}

// MARK: - Aspetto

@Composable
private fun AppearancePane() {
    val model = LocalModel.current
    val p = model.preferences
    val dark = Theme.isDark
    var picking by remember { mutableStateOf(false) }
    val dynamic = p.dynamicColor
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        ListGroup(header = "Tema") {
            item { ThemePreview() }
            item {
                ListRow("Tema", leading = { FormIcon("sun") }, trailing = {
                    SelectButton(AppearanceMode.entries.map { it to it.title }, p.appearance, { p.set("appearance", it.name) })
                })
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) item {
                ToggleRow("Colori del sistema", dynamic, { p.set("dynamicColor", it) }, icon = "colorize", subtitle = "Dallo sfondo del telefono (Material You), solo su questo dispositivo")
            }
        }
        ListGroup(
            header = "Colore d'accento",
            footer = if (dynamic) "Con i colori del sistema BCW usa quelli dello sfondo del telefono: il colore d'accento torna quando li spegni."
            else "Tutti i colori di BCW (pulsanti, superfici, schede) sono generati dal colore scelto con i colori dinamici di Material 3, nel tema chiaro e in quello scuro. I colori di materie, voti e assenze non cambiano.",
        ) {
            item {
                AccentPicker(p.string("accentColor"), ColorStyle.entries.firstOrNull { it.name == p.string("colorStyle") } ?: ColorStyle.tonalSpot, dark,
                    enabled = !dynamic, onPick = { p.set("accentColor", it) }, onCustom = { picking = true })
            }
            colorStyleRow(p, enabled = !dynamic)
            contrastRow(p, enabled = !dynamic)
        }
        ListGroup(
            header = "Icona dell'app",
            footer = if (AppIcons.keepsHomeIcon) "L'icona cambia quando esci da BCW; spenta, resta viola. Se nella Home usi le icone a tema, il colore lo sceglie Android."
            else "L'icona cambia quando esci da BCW; spenta, resta viola. Con questa versione di Android cambiando può sparire dalla Home: si rimette dall'elenco delle app.",
        ) {
            item {
                val context = LocalContext.current
                ToggleRow("Icona dinamica", p.dynamicIcon, { p.set("dynamicIcon", it) }, subtitle = "Segue il colore di BCW", leading = { AppIconPreview(AppIcons.wanted(context, p)) })
            }
        }
        ListGroup(
            header = "Forme e movimento",
            footer = "Espressive: molle con un piccolo rimbalzo. Standard: senza rimbalzo. Ridotte: animazioni brevi, senza movimenti ampi.",
        ) {
            shapeMotionRows(p)
            if (!p.isDefaultAppearance) item { ButtonRow("Ripristina l'aspetto di BCW", "refresh", { p.resetAppearance() }) }
        }
    }
    if (picking) ColorPickerDialog(normalizeHex(p.string("accentColor")) ?: DEFAULT_ACCENT, onDismiss = { picking = false }) { p.set("accentColor", it) }
}

/** L'icona dell'app in piccolo, tonda come nel launcher dei Pixel. */
@Composable
private fun AppIconPreview(icon: AppIcon) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(colorResource(icon.background)), contentAlignment = Alignment.Center) {
        // Il launcher mostra i 72 dp al centro dei 108 dell'icona.
        Image(painterResource(icon.logo), contentDescription = null, Modifier.requiredSize(60.dp))
    }
}

/** Stile dei colori (Impostazioni › Aspetto e introduzione). */
fun ListGroupScope.colorStyleRow(p: Preferences, enabled: Boolean = true) = item {
    val style = ColorStyle.entries.firstOrNull { it.name == p.string("colorStyle") } ?: ColorStyle.tonalSpot
    ListRow("Stile dei colori", subtitle = style.subtitle, leading = { FormIcon("colorStyle") }, enabled = enabled, trailing = {
        SelectButton(ColorStyle.entries.map { it to it.title }, style, { p.set("colorStyle", it.name) })
    })
}

/** Contrasto tra i colori (Impostazioni › Aspetto e introduzione). */
fun ListGroupScope.contrastRow(p: Preferences, enabled: Boolean = true) = item {
    ListRow("Contrasto", leading = { FormIcon("contrast") }, enabled = enabled, trailing = {
        SelectButton(ContrastLevel.entries.map { it to it.title }, ContrastLevel.entries.firstOrNull { it.name == p.string("contrast") } ?: ContrastLevel.standard, { p.set("contrast", it.name) })
    })
}

/** Angoli, animazioni e caratteri arrotondati (Impostazioni › Aspetto e introduzione). */
fun ListGroupScope.shapeMotionRows(p: Preferences) {
    item {
        ListRow("Angoli", leading = { FormIcon("corners") }, trailing = {
            SelectButton(CornerStyle.entries.map { it to it.title }, CornerStyle.entries.firstOrNull { it.name == p.string("corners") } ?: CornerStyle.standard, { p.set("corners", it.name) })
        })
    }
    item {
        ListRow("Animazioni", leading = { FormIcon("motion") }, trailing = {
            SelectButton(MotionStyle.entries.map { it to it.title }, MotionStyle.entries.firstOrNull { it.name == p.string("motion") } ?: MotionStyle.expressive, { p.set("motion", it.name) })
        })
    }
    item {
        ListRow("Caratteri arrotondati", leading = { FormIcon("textStyle") }, trailing = {
            SelectButton(RoundedText.entries.map { it to it.title }, RoundedText.entries.firstOrNull { it.name == p.string("roundedText") } ?: RoundedText.titles, { p.set("roundedText", it.name) })
        })
    }
}

/**
 * Chiede il permesso delle notifiche (Android 13 e successivi) prima di `action`; senza permesso
 * lo dice con un avviso.
 */
@Composable
fun rememberNotificationPermission(): (action: () -> Unit) -> Unit {
    val ui = LocalUi.current
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending?.invoke() else ui.toast("Senza il permesso BCW non può mostrare notifiche.")
        pending = null
    }
    return { action ->
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pending = action
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else action()
    }
}

/** Piccola anteprima dei componenti con i colori e le forme scelti. */
@Composable
fun ThemePreview() {
    Cell {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Shaped("cookie9Sided", Theme.scheme.primaryContainer, 56.dp) { Icon("palette", tint = Theme.scheme.onPrimaryContainer) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Anteprima", style = Theme.type.style(16, 600), color = Theme.scheme.onSurface)
                Text("Pulsanti, schede e forme", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Theme.scheme.primary).padding(horizontal = 12.dp, vertical = 6.dp)) { Text("Primario", style = Theme.type.style(12, 600), color = Theme.scheme.onPrimary) }
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Theme.scheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 6.dp)) { Text("Tonale", style = Theme.type.style(12, 600), color = Theme.scheme.onSecondaryContainer) }
                    Box(Modifier.clip(RoundedCornerShape(Theme.radii.s)).background(Theme.scheme.tertiaryContainer).padding(horizontal = 10.dp, vertical = 6.dp)) { Text("Terziario", style = Theme.type.style(12, 600), color = Theme.scheme.onTertiaryContainer) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in listOf(Theme.scheme.primary, Theme.scheme.secondaryContainer, Theme.scheme.tertiaryContainer, Theme.scheme.surfaceContainerHighest)) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(c))
                }
            }
        }
    }
}

/** Campioni dei colori d'accento (come quelli di Android) e un colore qualsiasi. */
@Composable
fun AccentPicker(current: String, style: ColorStyle, dark: Boolean, enabled: Boolean = true, onPick: (String) -> Unit, onCustom: () -> Unit) {
    val accent = normalizeHex(current) ?: DEFAULT_ACCENT
    val isPreset = AccentPresets.any { it.first == accent }
    Cell(enabled = enabled) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((hex, name) in AccentPresets) Swatch(hex, style, dark, hex == accent, name) { if (enabled) onPick(hex) }
                val selectedCustom = !isPreset
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(if (selectedCustom) Color(argbFromHex(accent)) else Theme.scheme.surfaceContainerHighest)
                        .clickable(enabled = enabled, onClick = onCustom),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (selectedCustom) "check" else "colorize", tint = if (selectedCustom) Color.White else Theme.scheme.onSurfaceVariant, contentDescription = "Scegli un colore qualsiasi")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(Color(argbFromHex(accent))))
                Text(accent.uppercase(), style = Theme.type.numeral(14, 600), color = Theme.scheme.onSurface, modifier = Modifier.weight(1f))
                if (accent != DEFAULT_ACCENT) TextButton(onClick = { onPick(DEFAULT_ACCENT) }, enabled = enabled) {
                    Icon("refresh", size = 18.dp); Text("Colore di BCW", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun Swatch(hex: String, style: ColorStyle, dark: Boolean, selected: Boolean, name: String, onClick: () -> Unit) {
    val colors = remember(hex, style, dark) { ColorEngine.swatch(hex, style, dark).map { Color(it) } }
    Box(
        Modifier.size(52.dp).clip(CircleShape).then(if (selected) Modifier.border(3.dp, Theme.scheme.primary, CircleShape) else Modifier).clickable(onClick = onClick).padding(if (selected) 5.dp else 0.dp).clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.matchParentSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(colors[0]))
            // La riga deve riempire l'altezza: senza fillMaxWidth/fillMaxHeight i campioni in basso sono alti 0.
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().background(colors[1]))
                Box(Modifier.weight(1f).fillMaxHeight().background(colors[2]))
            }
        }
        if (selected) Icon("check", size = 20.dp, tint = Color.White, contentDescription = name)
    }
}

/** Un colore qualsiasi: tonalità, croma e tono (HCT, come i colori di Material) o il codice esadecimale. */
@Composable
fun ColorPickerDialog(initial: String, onDismiss: () -> Unit, title: String = "Colore d'accento", confirmLabel: String = "Usa questo colore", onPick: (String) -> Unit) {
    val hct = remember { Hct.fromInt(argbFromHex(initial)) }
    var hue by remember { mutableFloatStateOf(hct.hue.toFloat()) }
    var chroma by remember { mutableFloatStateOf(hct.chroma.toFloat().coerceAtMost(120f)) }
    var toneValue by remember { mutableFloatStateOf(hct.tone.toFloat()) }
    var text by remember { mutableStateOf(initial.uppercase()) }
    val argb = Hct.from(hue.toDouble(), chroma.toDouble(), toneValue.toDouble()).toInt()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().padding(bottom = 8.dp).size(64.dp).clip(RoundedCornerShape(Theme.radii.l)).background(Color(argb)))
                Text("Tonalità", style = Theme.type.style(13, 600))
                Slider(hue, { hue = it; text = hexFromArgb(Hct.from(it.toDouble(), chroma.toDouble(), toneValue.toDouble()).toInt()).uppercase() }, valueRange = 0f..360f)
                Text("Saturazione", style = Theme.type.style(13, 600))
                Slider(chroma, { chroma = it; text = hexFromArgb(Hct.from(hue.toDouble(), it.toDouble(), toneValue.toDouble()).toInt()).uppercase() }, valueRange = 0f..120f)
                Text("Luminosità", style = Theme.type.style(13, 600))
                Slider(toneValue, { toneValue = it; text = hexFromArgb(Hct.from(hue.toDouble(), chroma.toDouble(), it.toDouble()).toInt()).uppercase() }, valueRange = 10f..90f)
                OutlinedTextField(text, { value ->
                    text = value
                    normalizeHex(value.let { if (it.startsWith("#")) it else "#$it" })?.let { hex ->
                        val h = Hct.fromInt(argbFromHex(hex))
                        hue = h.hue.toFloat(); chroma = h.chroma.toFloat().coerceAtMost(120f); toneValue = h.tone.toFloat()
                    }
                }, label = { Text("Codice") }, singleLine = true)
            }
        },
        confirmButton = { PrimaryButton(onClick = { onPick(hexFromArgb(argb)); onDismiss() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}

// MARK: - Voti, Dashboard

@Composable
private fun GradesPane() {
    val p = LocalModel.current.preferences
    ListGroup(header = "Voti", footer = "I voti blu, annullati o \"non fa media\" sono sempre esclusi. I pesi sono quelli impostati dai docenti su Classeviva.") {
        item { ListRow("Calcolo della media", trailing = { SelectButton(AverageMode.entries.map { it to it.title }, p.averageMode, { p.set("averageMode", it.name) }, Modifier.fillMaxWidth(0.55f), maxLines = 2) }) }
        item { ToggleRow("Usa i pesi dei voti", p.weightedAverage, { p.set("weightedAverage", it) }) }
        item {
            ListRow("Media obiettivo", trailing = {
                val t = p.targetAverage
                Stepper(GradeFormat.short(t), { p.set("targetAverage", maxOf(4.0, t - 0.25)) }, { p.set("targetAverage", minOf(10.0, t + 0.25)) }, t > 4, t < 10)
            })
        }
    }
}

@Composable
private fun DashboardPane() {
    val model = LocalModel.current
    val p = model.preferences
    val desktop = com.bcw.classeviva.ui.shell.LocalShell.current.wide
    ListGroup(header = "Dashboard", footer = "La vista Lista mostra in alto la settimana, la vista Calendario il mese intero. Il layout mobile è quello degli schermi stretti, con la barra in basso; il layout desktop quello degli schermi larghi, con la barra di lato (tablet, telefono in orizzontale). \"Nei prossimi giorni\" c'è nella vista Lista. Il titolo abbreviato mostra la data in forma breve (es. \"Gio 1 ott\"); in automatico si rimpicciolisce solo se il nome completo non entra.") {
        // Una vista per layout (4.1.2), sincronizzate a parte: "In uso" dice quale si vede ora.
        for (d in listOf(false, true)) item(if (d) "viewDesktop" else "viewMobile") {
            ListRow(if (d) "Vista nel layout desktop" else "Vista nel layout mobile", subtitle = if (d == desktop) "In uso ora" else null,
                trailing = { SelectButton(DashboardMode.entries.map { it to it.title }, p.dashboardMode(d), { p.set(p.dashboardModeKey(d), it.name) }) })
        }
        item { ToggleRow("Mostra \"Nei prossimi giorni\"", p.showUpcomingDays, { p.set("showUpcomingDays", it) }) }
        item {
            if (com.bcw.classeviva.data.PlusStore.isUnlocked) ToggleRow("Riassunto della giornata", p.smartSummary, { p.set("smartSummary", it); model.smart.refresh() }, subtitle = "Verifiche, compiti, eventi e voti in poche frasi")
            else ListRow("Riassunto della giornata", subtitle = "Si sblocca con BCW+", onClick = { com.bcw.classeviva.data.PlusStore.presentPaywall() },
                trailing = { Icon("lock", size = 20.dp, tint = Theme.scheme.onSurfaceVariant) })
        }
        item { ListRow("Abbrevia il titolo", trailing = { SelectButton(TitleAbbreviation.entries.map { it to it.title }, p.titleAbbreviation, { p.set("titleAbbreviation", it.name) }) }) }
    }
}

// MARK: - Orario

@Composable
private fun TimetablePane() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val nav = LocalNavigator.current
    val p = model.preferences
    val store = model.timetable
    val synced = model.isActiveLinked && p.syncs(SyncCategory.timetable)
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Build del Play Store senza BCW+: attivi solo l'invito e la scheda; il resto si vede, spento (come iOS).
        val locked = !com.bcw.classeviva.data.PlusStore.isUnlocked
        if (locked) {
            ListGroup(footer = "L'orario, con la lezione in corso nelle notifiche e i widget, si sblocca con BCW+: un pagamento unico di ${com.bcw.classeviva.data.PlusStore.price}.") {
                item {
                    NavigationRow(
                        "L'orario richiede BCW+", { com.bcw.classeviva.data.PlusStore.presentPaywall() }, subtitle = "Scopri BCW+",
                        leading = { FormIcon("lock", Theme.scheme.primary) },
                    )
                }
            }
        }
        ListGroup(header = "Scheda", footer = "Nascosta, la scheda sparisce dalla barra e la lezione in corso nelle notifiche si spegne; i widget continuano a usare l'orario. Per riaverla torna qui.") {
            item { ToggleRow("Mostra la scheda Orario", p.showsTimetableTab, { p.set("showsTimetableTab", it) }, icon = "timetable") }
        }
        LockedOptions(locked) {
            ListGroup(header = "Vista e allineamento", footer = "Automatico: gli eventi iniziano all'ora o alla mezz'ora e durano 30 o 60 minuti. Libero: qualsiasi orario e durata. Le verifiche nascoste sono nel menu ⋯ dell'orario.") {
                item {
                    ListRow("Allineamento", leading = { FormIcon(store.alignment.icon) }, trailing = {
                        SelectButton(TTAlignment.entries.map { it to it.shortTitle }, store.alignment, { requestAlignment(ui, store, it) })
                    })
                }
                item { ToggleRow("Mostra le verifiche nella lista", p.timetableShowsTests, { p.set("timetableShowsTests", it) }, icon = "test") }
            }
            ListGroup(header = "Oggi", footer = "La card mostra l'evento in corso o il prossimo, con il tempo che manca. Nascosta, la lezione in corso parte comunque da sola se è attiva qui sotto.") {
                item { ToggleRow("Card dell'evento in corso", p.timetableShowsNowCard, { p.set("timetableShowsNowCard", it) }, icon = "schedule", subtitle = "In cima all'orario di oggi") }
                item { NavigationRow("Lezione in corso", { nav.push(Page.LiveUpdates) }, subtitle = liveUpdateSummary(), leading = { FormIcon("timer") }) }
            }
            TimetableBackupSection()
            // Da un'altra app (iOS 4.1, richiesta dell'utente): gli orari esportati da Class Timetable.
            ClassTimetableSection()
            TimetableSyncSection()
        }
    }
}

/**
 * Le opzioni dell'orario e delle funzioni intelligenti, spente e al 50% di opacità senza BCW+ (richiesta dell'utente, iOS 4.0): sopra c'è
 * un velo che ferma i tocchi (non lo scorrimento della pagina) e TalkBack non le legge.
 */
@Composable
internal fun LockedOptions(locked: Boolean, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val alpha by animateFloatAsState(if (locked) 0.5f else 1f, Theme.motion.defaultEffectsSpec(), label = "locked")
    Box {
        Column(
            Modifier.graphicsLayer { this.alpha = alpha }.then(if (locked) Modifier.clearAndSetSemantics { } else Modifier),
            verticalArrangement = Arrangement.spacedBy(24.dp), content = content,
        )
        if (locked) Box(Modifier.matchParentSize().pointerInput(Unit) { })
    }
}

@Composable
private fun TimetableSyncSection() {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    if (!model.isCloud) {
        ListGroup(header = "Sincronizzazione", footer = "Con un account BCW l'orario, con i file, si sincronizza su tutti i tuoi dispositivi e sul web.") {
            item { ButtonRow("Accedi con un account BCW…", "cloud", { nav.push(Page.Account) }) }
        }
        return
    }
    if (!model.isDemo && !model.isActiveLinked) {
        ListGroup(header = "Sincronizzazione") {
            item { ListRow("Solo su questo telefono", subtitle = "Un account con SPID o CIE non è abbinato all'account BCW, quindi il suo orario non si sincronizza.", multiline = true, leading = { FormIcon("cloud") }) }
        }
        return
    }
    val on = model.preferences.syncs(SyncCategory.timetable)
    ListGroup(
        header = "Sincronizzazione",
        footer = when {
            model.isDemo -> "L'orario della demo non si sincronizza."
            on -> "L'orario di questo account, con i file allegati, si sincronizza con l'account BCW ${model.cloudUser?.username ?: ""}."
            else -> "L'orario resta solo su questo dispositivo. Riaccendendo la sincronizzazione vince il lato cambiato nel frattempo (se sono cambiati entrambi, questo dispositivo)."
        },
    ) {
        if (!model.isDemo) item { SyncCategoryRow(SyncCategory.timetable, "Sincronizza l'orario", "backup") }
        if (on || model.isDemo) {
            item { ValueRow("Sincronizzazione", syncStatusText(model.sync), icon = "cloud", subtitle = model.sync.fileWarning) }
            item {
                val scope = rememberCoroutineScope()
                ButtonRow("Sincronizza ora", "refresh", { scope.launch { syncNow(model) } }, enabled = model.sync.status != com.bcw.classeviva.data.SyncStatus.syncing && !model.isDemo)
            }
        }
    }
}

// MARK: - Notifiche

/**
 * Impostazioni › Notifiche (come iOS 4.1, richiesta dell'utente): in alto le novità, poi i dettagli da
 * nascondere e la sottopagina dei promemoria (prima i promemoria stavano in cima, sulla pagina).
 */
@Composable
private fun NotificationsPane() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val p = model.preferences
    val withPermission = rememberNotificationPermission()
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        // Come l'avviso di "Aggiorna app in background" di iOS 4.0: con BCW limitata in background (batteria)
        // Android non esegue l'aggiornamento e le novità arrivano solo aprendo l'app. Si ricontrolla al ritorno.
        var restricted by remember { mutableStateOf(false) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            restricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                (context.getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted == true)
            onPauseOrDispose { }
        }
        ListGroup(header = "Novità", footer = "Una notifica per ogni novità, anche con BCW in secondo piano. È Android a decidere quando aggiornare: possono arrivare con un po' di ritardo. La prima volta BCW ricorda ciò che c'è già senza notificarlo.") {
            if (restricted && NewsKind.entries.any { p.newsEnabled(it) }) item("restricted") {
                ListRow(
                    "Aggiornamento in background limitato",
                    subtitle = "Le notifiche arrivano solo aprendo BCW. Tocca per togliere il limite nelle impostazioni di Android.",
                    titleColor = Theme.scheme.error,
                    multiline = true,
                    leading = { FormIcon("alertTriangle", Theme.scheme.error) },
                    onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                    },
                    trailing = { Icon("externalLink", size = 18.dp, tint = Theme.scheme.onSurfaceVariant) },
                )
            }
            for (kind in NewsKind.entries) item(kind) {
                ToggleRow(kind.title, p.newsEnabled(kind), { on ->
                    if (on) withPermission { p.setNews(kind, true); com.bcw.classeviva.platform.BackgroundRefresh.schedule(context, model) }
                    else { p.setNews(kind, false); com.bcw.classeviva.platform.BackgroundRefresh.schedule(context, model) }
                }, icon = kind.icon)
            }
            // La domanda del sito di supporto sulle notifiche in ritardo (iOS 4.1).
            item("late") {
                ListRow(
                    "Le notifiche arrivano in ritardo?", titleColor = Theme.scheme.primary,
                    leading = { FormIcon("help", Theme.scheme.primary) },
                    onClick = { ui.openUrl(SupportTopic.lateNotifications.url) },
                )
            }
        }
        ListGroup(
            header = "Privacy",
            footer = "Le notifiche dicono solo cosa c'è di nuovo, per esempio «Nuovo voto di matematica»: il resto lo vedi aprendo BCW. Utile per la privacy, o per non rovinarti la sorpresa.",
        ) {
            item {
                ToggleRow("Nascondi i dettagli", p.notificationsHideDetails, { on ->
                    p.set("notificationsHideDetails", on)
                    // I promemoria già programmati vanno riscritti.
                    model.rescheduleReminders()
                }, icon = "visibilityOff", subtitle = "Niente voti, testi o docenti nelle notifiche")
            }
        }
        ListGroup {
            item {
                NavigationRow(
                    "Promemoria", { nav.push(Page.Reminders) },
                    subtitle = if (p.homeworkReminders) "La sera prima, alle ${p.reminderHour}:00" else "Spenti",
                    leading = { FormIcon("bell") },
                )
            }
        }
        ListGroup {
            item {
                ListRow("Impostazioni delle notifiche di Android", leading = { FormIcon("gear") }, onClick = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                }, trailing = { Icon("externalLink", size = 18.dp, tint = Theme.scheme.onSurfaceVariant) })
            }
        }
    }
}

/**
 * Impostazioni › Notifiche › Promemoria (dallo schema dell'utente, iOS 4.1): in alto l'anteprima della
 * notifica, sotto l'interruttore, l'orario e l'esportazione dell'agenda.
 */
@Composable
fun ReminderSettingsScreen() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val p = model.preferences
    val withPermission = rememberNotificationPermission()
    val hours = (14..22).map { it to "$it:00" }
    PageScaffold(title = "Promemoria", gap = 24.dp) {
        block("preview") { ReminderPreview(p.reminderHour, p.homeworkReminders, p.notificationsHideDetails) }
        block("toggle") {
            ListGroup(footer = "Ricevi una notifica la sera prima di ogni compito o verifica. I compiti segnati come fatti vengono saltati.") {
                item {
                    ToggleRow("Promemoria compiti e verifiche", p.homeworkReminders, { on ->
                        if (on) withPermission { p.set("homeworkReminders", true); model.rescheduleReminders() }
                        else { p.set("homeworkReminders", false); model.rescheduleReminders() }
                    }, icon = "bell")
                }
            }
        }
        block("options") {
            ListGroup(footer = "Esportando l'agenda nel calendario, ogni compito e verifica avrà un avviso all'orario scelto.") {
                // Sempre al suo posto (come nello schema), spenta finché i promemoria sono spenti.
                item {
                    ListRow("Orario", leading = { FormIcon("clock") }, enabled = p.homeworkReminders, trailing = {
                        SelectButton(hours, p.reminderHour, { p.set("reminderHour", it); model.rescheduleReminders() }, enabled = p.homeworkReminders)
                    })
                }
                item { ButtonRow("Esporta l'agenda nel calendario", "calendarPlus", { com.bcw.classeviva.ui.screens.exportAgenda(model, ui) }) }
            }
        }
    }
}
