package com.bcw.classeviva.ui

import com.bcw.classeviva.ui.components.BCWModalSheet
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.ui.components.BCWLogo
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.ReleaseSheet
import com.bcw.classeviva.ui.components.UpdateSheet
import com.bcw.classeviva.ui.nav.Navigator
import com.bcw.classeviva.ui.screens.login.AddAccountSheet
import com.bcw.classeviva.ui.screens.login.LoginScreen
import com.bcw.classeviva.ui.screens.onboarding.OnboardingScreen
import com.bcw.classeviva.ui.screens.plus.PlusPaywall
import com.bcw.classeviva.ui.screens.settings.AccountsSection
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalScreenMemory
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.MainShell
import com.bcw.classeviva.ui.shell.ScreenMemory
import com.bcw.classeviva.ui.shell.ThemeReveal
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.shell.UiController
import com.bcw.classeviva.ui.shell.heldWhile
import com.bcw.classeviva.ui.theme.BCWTheme
import com.bcw.classeviva.ui.theme.MotionStyle
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.isDark
import com.bcw.classeviva.ui.theme.themeColors
import com.bcw.classeviva.ui.viewer.FileViewer
import kotlinx.coroutines.launch

/** Stato del blocco dell'app (impronta, volto o blocco schermo). */
class LockState {
    var locked by mutableStateOf(false)
}

@Composable
fun BCWRoot(model: AppModel, lock: LockState, onUnlock: () -> Unit, onSystemBars: (dark: Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui = remember { UiController(context, scope) }
    ui.isLocked = { lock.locked }
    val navigator = remember { Navigator() }
    // Alla prima apertura l'introduzione parte in bianco e nero, già dal primo disegno.
    remember {
        model.isFirstRun().also { first ->
            if (first) {
                ui.monochrome = true
                ui.onboarding = true
            }
            ui.updates.onLaunch(first)
        }
    }
    // Dopo un aggiornamento le note della versione nuova, a app pronta (mai sopra l'introduzione o il blocco).
    LaunchedEffect(model.phase, ui.onboarding, lock.locked) {
        if (model.phase == Phase.launching || ui.onboarding || lock.locked || ui.releaseSheet != null) return@LaunchedEffect
        ui.releaseSheet = ui.updates.pendingNotes()
    }
    // Versione più recente su GitHub (ogni 12 ore, rispettando "Più tardi"): le note della release nuova.
    LaunchedEffect(model.phase, ui.onboarding, lock.locked, ui.releaseSheet) {
        if (model.phase != Phase.signedIn || ui.onboarding || lock.locked || ui.releaseSheet != null) return@LaunchedEffect
        val release = ui.updates.automaticCheck(model.preferences.updateAlerts) ?: return@LaunchedEffect
        ui.updateRelease = release
    }
    val appSettings = ThemeSettings.from(model.preferences)
    val settings = appSettings.copy(monochrome = ui.onboarding && ui.monochrome)
    // Memoria delle pagine per sessione (account o demo): cambiando sessione si azzera.
    val sessionKey = "${model.isDemo}-${model.activeAccountID}-${model.cloud?.user?.id}"
    val memory = remember(sessionKey) { ScreenMemory() }
    LaunchedEffect(sessionKey) { navigator.reset() }

    val reveal = ui.reveal
    val systemDark = isSystemInDarkTheme()
    reveal.reduced = settings.motion == MotionStyle.reduced
    // Lette in questo momento: con due tocchi nello stesso fotogramma quelle composte sarebbero vecchie.
    reveal.settings = { ThemeSettings.from(model.preferences).copy(monochrome = ui.onboarding && ui.monochrome) }
    reveal.colors = { reveal.settings().let { themeColors(context, it, it.isDark(systemDark)) } }
    CompositionLocalProvider(LocalModel provides model, LocalUi provides ui, LocalNavigator provides navigator, LocalScreenMemory provides memory) {
        Box(Modifier.fillMaxSize()) {
            reveal.Host {
                reveal.Page(ThemeReveal.APP, appSettings) {
                    val alpha by animateFloatAsState(if (model.isChangingSession) 0f else 1f, tween(if (model.isChangingSession) 180 else 260), label = "session")
                    val reduced = Theme.reducedMotion
                    AnimatedContent(model.phase, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "phase", modifier = Modifier.alpha(alpha)) { phase ->
                        when (phase) {
                            Phase.launching -> Launching()
                            Phase.signedOut -> LoginScreen()
                            Phase.signedIn -> MainShell()
                        }
                    }
                }
                // L'introduzione aperta e, finché un cerchio non l'ha coperta, quella appena chiusa, con i suoi colori.
                for (id in if (ui.onboarding) reveal.leaving + ui.onboardingOpening else reveal.leaving) key(id) {
                    val open = ui.onboarding && id == ui.onboardingOpening
                    reveal.Page(id, settings) { OnboardingScreen(open) }
                }
            }
            val dark = settings.isDark(systemDark)
            LaunchedEffect(dark) { onSystemBars(dark) }
            AbovePages(settings, lock, onUnlock)
        }
    }
}

/** Ciò che sta sopra alle pagine: dialoghi e fogli comuni, avvisi e blocco. */
@Composable
private fun BoxScope.AbovePages(settings: ThemeSettings, lock: LockState, onUnlock: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    // I cerchi non lo toccano: con qualcosa di aperto il tema cambia subito, altrimenti a cerchi finiti.
    val open = ui.hasOverlay || ui.snackbar.currentSnackbarData != null || model.openedFile != null || lock.locked
    BCWTheme(settings.withColorsOf(heldWhile(ui.reveal.moving && !open, settings))) {
        // Il colore del contenuto predefinito (icone delle barre, testi senza colore) segue il tema: senza, era nero anche nel tema scuro.
        CompositionLocalProvider(LocalContentColor provides Theme.scheme.onSurface) {
            Overlays()
            OpenedTimetable(lock)
            SnackbarHost(ui.snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
            if (lock.locked) LockScreen(onUnlock)
        }
    }
}

@Composable
private fun Launching() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            BCWLogo(height = 56.dp, stacked = true)
            LoadingIndicator(Modifier.size(48.dp))
        }
    }
}

/** Dialoghi e fogli comuni a tutte le pagine. */
@Composable
private fun Overlays() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    ui.confirm?.let { request ->
        AlertDialog(
            onDismissRequest = { ui.confirm = null },
            title = { Text(request.title) },
            text = request.message?.let { { Text(it) } },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    for (extra in request.extra) {
                        TextButton(onClick = { ui.confirm = null; extra.run() }) { Text(extra.label, color = if (extra.destructive) Theme.scheme.error else Theme.scheme.primary) }
                    }
                    PrimaryButton(
                        onClick = { ui.confirm = null; request.confirm.run() },
                        colors = if (request.confirm.destructive) ButtonDefaults.buttonColors(containerColor = Theme.scheme.error, contentColor = Theme.scheme.onError) else ButtonDefaults.buttonColors(),
                    ) { Text(request.confirm.label) }
                }
            },
            dismissButton = { TextButton(onClick = { ui.confirm = null }) { Text(request.cancelLabel) } },
        )
    }
    if (ui.accountSwitcher) AccountSwitcherSheet { ui.accountSwitcher = false }
    if (ui.addAccount) AddAccountSheet { ui.addAccount = false }
    ui.releaseSheet?.let { release -> ReleaseSheet(release) { ui.releaseSheet = null } }
    ui.updateRelease?.let { release ->
        UpdateSheet(
            release,
            onSnooze = { ui.updates.snooze(release) },
            onDisableAlerts = { model.preferences.set("updateAlerts", false) },
            onDismiss = { ui.updateRelease = null },
        )
    }
    ui.viewer?.let { FileViewer(it) { ui.viewer = null } }
    // BCW+ (build del Play Store): dal banner delle Impostazioni, dalla scheda Orario, dall'introduzione e
    // dai widget bloccati. Sopra anche all'introduzione.
    if (PlusStore.isPaywallPresented) PlusPaywall { PlusStore.isPaywallPresented = false }
    // BCW+ arrivata da fuori (un codice, un pagamento approvato): il grazie appena niente lo copre, mai sopra
    // l'introduzione, il blocco o un altro foglio.
    val canThank = PlusStore.pendingThanks && model.phase != Phase.launching && !ui.isBlocked && !ui.hasOverlay
    LaunchedEffect(canThank) { if (canThank) PlusStore.presentThanks() }
    val candidates = ui.linkCandidates
    if (candidates.isNotEmpty() && model.isCloud) {
        val one = candidates.size == 1
        val names = candidates.joinToString(", ") { it.name }
        AlertDialog(
            onDismissRequest = { ui.linkCandidates = emptyList() },
            title = { Text(if (one) "Abbinare ${candidates[0].name} al tuo account BCW?" else "Abbinare ${candidates.size} account al tuo account BCW?") },
            text = { Text("${if (one) "Su questo dispositivo c'è un account Classeviva" else "Su questo dispositivo ci sono ${candidates.size} account Classeviva"} ($names). Abbinandoli li ritroverai con il tuo account BCW su ogni dispositivo, insieme al loro orario.") },
            confirmButton = {
                PrimaryButton(onClick = {
                    val list = candidates
                    ui.linkCandidates = emptyList()
                    scope.launch {
                        val failures = model.linkLocalAccounts(list)
                        if (failures.isEmpty()) ui.toast(if (list.size == 1) "Account abbinato." else "Account abbinati.")
                        else ui.ask("Alcuni account non sono stati abbinati", failures.joinToString("\n") { "${it.first.name}: ${it.second}" }, "OK") {}
                    }
                }) { Text(if (one) "Abbina" else "Abbina tutti") }
            },
            dismissButton = { TextButton(onClick = { ui.linkCandidates = emptyList() }) { Text("Non ora") } },
        )
    }
}

/**
 * Un orario di Class Timetable aperto da un'altra app ("Apri con BCW", come iOS 4.1): si importa
 * nell'account attivo, con l'anteprima, a app pronta (dopo l'avvio, il blocco e l'introduzione). Serve
 * un account.
 */
@Composable
private fun OpenedTimetable(lock: LockState) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember { mutableStateOf<com.bcw.classeviva.ui.screens.timetable.ClassTimetableImportRequest?>(null) }
    LaunchedEffect(model.openedFile, model.phase, lock.locked, ui.onboarding) {
        val uri = model.openedFile ?: return@LaunchedEffect
        if (model.phase == Phase.launching || lock.locked || ui.onboarding) return@LaunchedEffect
        // Azzerarlo riavvia questo effetto: la lettura va nello scope della vista, che resta.
        model.openedFile = null
        if (model.phase != Phase.signedIn || model.timetable.owner == null) {
            ui.ask("Importazione non riuscita", "Accedi a un account per importare l'orario.", "OK") {}
            return@LaunchedEffect
        }
        // Senza BCW+ l'orario è bloccato (build del Play Store): al posto dell'importazione la schermata dell'acquisto.
        if (!PlusStore.isUnlocked) {
            PlusStore.presentPaywall()
            return@LaunchedEffect
        }
        scope.launch { com.bcw.classeviva.ui.screens.timetable.openClassTimetable(ui, context, uri) { request = it } }
    }
    request?.let { com.bcw.classeviva.ui.screens.timetable.ClassTimetableImportSheet(it) { request = null } }
}

/** Popup degli account (dall'avatar della Dashboard, dal profilo e tenendo premuta la scheda Tu). */
@Composable
fun AccountSwitcherSheet(onDismiss: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState()
    BCWModalSheet(onDismissRequest = onDismiss, state = state) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Account", style = Theme.type.style(22, 500, rounded = true), color = Theme.scheme.onSurface, modifier = Modifier.padding(horizontal = 8.dp))
            AccountsSection(showsHeader = false, onSwitched = onDismiss)
            if (model.isCloud) {
                ListGroup {
                    item {
                        ButtonRow("Esci da BCW", "logout", {
                            ui.ask("Uscire dall'account BCW?", "Gli account abbinati, le loro cache e i loro orari spariranno da questo dispositivo (restano sul server).", "Esci", destructive = true) {
                                onDismiss()
                                scope.launch { model.cloudSignOut() }
                            }
                        }, destructive = true)
                    }
                }
            } else if (!model.isDemo && model.activeAccount != null) {
                ListGroup {
                    item {
                        ButtonRow("Esci da ${model.displayName}", "logout", {
                            ui.ask("Vuoi uscire da ${model.displayName}?", "Le credenziali di questo account verranno rimosse da questo dispositivo.", "Esci", destructive = true) {
                                onDismiss()
                                model.signOut()
                            }
                        }, destructive = true)
                    }
                }
            } else if (model.isDemo && model.accounts.isEmpty()) {
                // Solo nella demo senza account (iOS 4.1): con un account salvato si esce toccandolo.
                ListGroup(footer = model.demoExitMessage) {
                    item {
                        ButtonRow("Esci dalla demo", "logout", {
                            ui.ask("Vuoi uscire dalla demo?", model.demoExitMessage, "Esci", destructive = true) {
                                onDismiss()
                                model.signOut()
                            }
                        }, destructive = true)
                    }
                }
            }
        }
    }
}

/** Schermata del blocco: si sblocca con l'impronta, il volto o il blocco schermo. */
@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Box(Modifier.fillMaxSize().background(Theme.scheme.surface), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            com.bcw.classeviva.ui.components.Shaped("cookie12Sided", Theme.scheme.primaryContainer, 112.dp) {
                com.bcw.classeviva.ui.icons.Icon("lock", size = 48.dp, tint = Theme.scheme.onPrimaryContainer)
            }
            Text("BCW è bloccata", style = Theme.type.style(24, 500, rounded = true), color = Theme.scheme.onSurface)
            PrimaryButton(onClick = onUnlock) { Text("Sblocca") }
        }
    }
}
