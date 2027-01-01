package com.bcw.classeviva.ui.screens.onboarding

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.delay
import com.bcw.classeviva.ui.components.MorphShape
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.WavyProgress
import com.bcw.classeviva.ui.components.SelectButton
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.bcw.classeviva.data.SavedAccount
import com.bcw.classeviva.data.accountColorID
import com.bcw.classeviva.data.accountInitials
import com.bcw.classeviva.ui.components.NewsPreview
import com.bcw.classeviva.ui.components.NotificationsOverviewPreview
import com.bcw.classeviva.ui.components.SupportTopic
import com.bcw.classeviva.ui.components.drawShapeOutline
import com.bcw.classeviva.ui.components.subjectColor
import com.bcw.classeviva.ui.screens.settings.CloudSection
import com.bcw.classeviva.ui.screens.timetable.BCWSheet
import com.bcw.classeviva.ui.screens.timetable.DraftWeekGlance
import com.bcw.classeviva.ui.screens.timetable.SheetCloseButton
import com.bcw.classeviva.ui.screens.timetable.rememberSheetHandle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.toPath
import com.bcw.classeviva.data.AppearanceMode
import com.bcw.classeviva.data.DashboardMode
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.timetable.GenerationSettings
import com.bcw.classeviva.data.timetable.TimetableDraft
import com.bcw.classeviva.platform.BackgroundRefresh
import com.bcw.classeviva.platform.Platform
import com.bcw.classeviva.ui.components.ArrowText
import com.bcw.classeviva.ui.components.Avatar
import com.bcw.classeviva.ui.components.BCWLogo
import com.bcw.classeviva.ui.components.ConnectedGroup
import com.bcw.classeviva.ui.components.ErrorBox
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.noRippleClickable
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.login.ClassevivaForm
import com.bcw.classeviva.ui.screens.login.CloudForm
import com.bcw.classeviva.ui.screens.login.LoginFooter
import com.bcw.classeviva.ui.screens.settings.ColorPickerDialog
import com.bcw.classeviva.ui.screens.settings.contrastRow
import com.bcw.classeviva.ui.screens.settings.rememberNotificationPermission
import com.bcw.classeviva.ui.screens.timetable.GenerationFields
import com.bcw.classeviva.ui.screens.timetable.makeTimetableDraft
import com.bcw.classeviva.ui.shell.animateStateColor
import com.bcw.classeviva.ui.shell.ConfirmRequest
import com.bcw.classeviva.ui.shell.DialogAction
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.ColorEngine
import com.bcw.classeviva.ui.theme.ColorStyle
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.normalizeHex
import com.bcw.classeviva.ui.theme.themeColors
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.ui.shell.keepsOwnColors
import com.bcw.classeviva.ui.shell.rememberSpin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

/**
 * I passaggi dell'introduzione: forma in cima, icona al centro, dimensione della forma.
 * Accoglienza, colori, tema, Dashboard, funzioni, notifiche, funzioni intelligenti e modello (5.0, `SmartSteps.kt`;
 * il modello solo con BCW+), accesso a Classeviva, account BCW, orario ricavato dalle lezioni (con la scheda
 * Orario e un account), fine. Come iOS 4.1 "Forme e movimento" non c'è più (si sceglie in Impostazioni › Aspetto)
 * e le notifiche hanno un passaggio loro.
 */
private enum class Step(val shape: String, val icon: String?, val size: Int) {
    welcome("cookie12Sided", null, 196),
    colors("flower", "palette", 104),
    appearance("softBurst", "sparkles", 84),
    dashboard("gem", "dashboard", 84),
    features("puffy", "tune", 84),
    notifications("clover8Leaf", "bellActive", 84),
    smart("softBoom", "lightbulb", 84),
    model("cookie6Sided", "memory", 84),
    classeviva("cookie9Sided", "graduationCap", 84),
    bcw("sunny", "cloud", 84),
    timetable("cookie7Sided", "wand", 84),
    done("verySunny", "check", 196),
}

/** Il passaggio aperto dice se è scorso, per lo sfondo della parte ferma in alto. */
private val LocalReportScroll = staticCompositionLocalOf<(Boolean) -> Unit> { {} }
private val NO_SCROLL_REPORT: (Boolean) -> Unit = {}

private val SATELLITES_A = listOf("pill", "gem", "cookie6Sided", "pentagon", "sunny", "clover4Leaf", "pentagon", "flower", "puffyDiamond", "arch", "pill", "flower")
private val SATELLITES_B = listOf("cookie9Sided", "pill", "sunny", "gem", "puffy", "softBoom", "gem", "sunny", "pill", "cookie7Sided", "clover4Leaf", "clover8Leaf")

/** Le forme dei campioni dei colori: ogni colore la sua. */
private val SWATCH_SHAPES = listOf("cookie9Sided", "sunny", "clover4Leaf", "cookie6Sided", "gem", "softBurst", "flower", "puffy", "cookie12Sided", "pentagon")

/**
 * Introduzione (come nell'app): alla prima apertura e, a richiesta, da Impostazioni › Generale ›
 * Rivedi l'introduzione. Finché non si sceglie un colore BCW è in bianco e nero; i colori arrivano
 * con un cerchio che si allarga dal campione toccato. In cima a ogni passaggio una forma di M3
 * Expressive che si trasforma nella successiva; sotto il contenuto che scorre di lato (asse
 * condiviso) e le azioni ferme in fondo. Appena chiusa ([open] falso) resta finché il cerchio non l'ha
 * coperta: si muove ancora, ma il gesto indietro è già dell'app.
 */
@Composable
fun OnboardingScreen(open: Boolean = true) {
    val focus = LocalFocusManager.current
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    val haptics = LocalHapticFeedback.current
    // Dal menu di debug l'introduzione può partire da un altro passaggio (`UiController.onboardingStart`).
    var step by rememberSaveable { mutableStateOf(Step.entries.getOrElse(ui.onboardingStart) { Step.welcome }.also { ui.onboardingStart = 0 }) }
    var dir by rememberSaveable { mutableIntStateOf(1) }
    // Il colore è scelto quando BCW non è più in bianco e nero.
    var chosen by rememberSaveable { mutableStateOf(!ui.monochrome) }
    var draft by remember { mutableStateOf<TimetableDraft?>(null) }
    // Le ore scelte per l'orario restano tornando dall'anteprima.
    var generation by remember { mutableStateOf(model.timetable.timetable.generation) }
    // C'è già un orario (sul dispositivo o nell'account BCW appena aperto): il passaggio non serve.
    var hasTimetable by rememberSaveable { mutableStateOf(!model.timetable.isEmpty) }
    var checkingTimetable by remember { mutableStateOf(false) }
    // "Oppure accedi con un account BCW" (passaggio di Classeviva): il passaggio dopo parte dal modulo di accesso.
    var bcwSignIn by rememberSaveable { mutableStateOf(false) }
    // "Salta" chiede conferma (iOS 4.1, richiesta dell'utente).
    var confirmingSkip by remember { mutableStateOf(false) }
    var rootOnScreen by remember { mutableStateOf(Offset.Zero) }
    // Centro di "Salta" in alto: rivedendo l'introduzione con un accesso fatto il cerchio parte da lì.
    var topSkipCenter by remember { mutableStateOf<Offset?>(null) }
    // Le funzioni dell'account BCW attorno alla nuvola (forma in cima e spiegazione nel passaggio).
    val orbit = rememberBCWOrbit()
    // Altezza di cui ha bisogno il passaggio dell'account BCW sotto l'orbita (titolo, spiegazione, card
    // e azioni): l'orbita prende solo lo spazio che resta. E la misura della colonna sotto la barra.
    var bcwPageHeight by remember { mutableStateOf(0.dp) }
    var column by remember { mutableStateOf(DpSize.Zero) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val steps = Step.entries.filter {
        when (it) {
            Step.timetable -> prefs.showsTimetableTab && model.phase == Phase.signedIn && !hasTimetable
            // Il modello serve alle funzioni intelligenti, che sono di BCW+: arriva subito dopo averla sbloccata.
            Step.model -> PlusStore.isUnlocked
            else -> true
        }
    }
    // Se il telefono ha Gemini Nano lo dice Android, con calma: si chiede prima di arrivare al passaggio.
    LaunchedEffect(PlusStore.isUnlocked) { if (PlusStore.isUnlocked) model.smart.nano.check() }
    // Un passaggio sparito (l'orario, spegnendo la scheda) porta al successivo.
    val current = if (step in steps) step else steps.firstOrNull { it.ordinal > step.ordinal } ?: Step.done
    val index = steps.indexOf(current)
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    fun go(delta: Int, checked: Boolean = false, signIn: Boolean = false) {
        // Prima del passaggio dell'orario si guarda se l'orario c'è già: con l'account BCW appena
        // aperto può essere sul server e non ancora su questo dispositivo (al massimo 4 secondi).
        if (!checked && delta > 0 && current == Step.bcw && prefs.showsTimetableTab && model.phase == Phase.signedIn) {
            if (checkingTimetable) return
            checkingTimetable = true
            scope.launch {
                withTimeoutOrNull(4_000) {
                    val id = model.activeAccountID
                    if (model.isCloud && !model.isDemo && id != null) model.sync.pullTimetableNow(id)
                }
                hasTimetable = !model.timetable.isEmpty
                checkingTimetable = false
                // Già controllato: senza `checked` questa chiamata (con il passaggio di prima) ricontrollava
                // all'infinito. Se l'orario c'è, il passaggio sparisce e si va al successivo.
                go(delta, checked = true)
            }
            return
        }
        val target = if (delta > 0) steps.firstOrNull { it.ordinal > current.ordinal } else steps.lastOrNull { it.ordinal < current.ordinal }
        if (target == null) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        dir = if (delta > 0) 1 else -1
        if (target == Step.bcw) {
            bcwSignIn = signIn
            // Con il modulo aperto l'orbita non c'è: lo si dice subito, o comparirebbe per un attimo.
            orbit.hidden = signIn
        }
        step = target
    }

    fun finish(center: Offset?) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        // L'introduzione resta finché il cerchio non la copre: la tastiera, se era aperta, si chiude subito.
        focus.clearFocus()
        model.markOnboardingCompleted()
        ui.reveal(center) {
            ui.monochrome = false
            ui.onboarding = false
            ui.onboardingReplay = false
            ui.previousAccent = null
        }
    }

    /**
     * "Salta" (in alto) e "Salta introduzione" (accoglienza) chiedono prima conferma, tranne quando
     * l'introduzione è rivista con un accesso già fatto (iOS 4.1, richiesta dell'utente): allora il
     * cerchio dei colori parte subito dal pulsante toccato (`center`). Rivista dall'accesso, o alla
     * prima apertura, la conferma resta.
     */
    fun skip(center: Offset?) {
        if (ui.onboardingReplay && (model.phase == Phase.signedIn || model.isCloud)) {
            finish(center)
            return
        }
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        confirmingSkip = true
    }

    // L'orbita dell'account BCW si vede nel suo passaggio, senza account BCW e senza il modulo aperto.
    val bcwSignedIn = model.isCloud || OnboardingDebug.bcwUser != null
    val showsOrbit = current == Step.bcw && !bcwSignedIn && !orbit.hidden

    /**
     * Diametro dell'orbita sul telefono: la pagina sotto non deve scorrere, quindi l'orbita prende lo
     * spazio lasciato da barra (56), margini della forma (8 + 8) e pagina, con un punto di scarto per gli
     * arrotondamenti; al massimo il 38% dell'altezza e 330 dp. Sotto i 180 dp (schermi piccoli) la
     * pagina scorre. Solo con le misure vere: un diametro provvisorio farebbe cambiare tutto subito dopo.
     */
    fun narrowOrbit(): Dp? {
        if (!showsOrbit || bcwPageHeight <= 0.dp || column == DpSize.Zero) return null
        val fit = column.height - 16.dp - bcwPageHeight - 1.dp
        val d = maxOf(180.dp, minOf(column.width - 40.dp, (column.height + 56.dp) * 0.38f, 330.dp, fit))
        return kotlin.math.floor(d.value).dp
    }

    BackHandler(enabled = open && index > 0) {
        if (current == Step.timetable && draft != null) {
            dir = -1
            draft = null
        } else go(-1)
    }

    val reduced = Theme.reducedMotion
    // Barra e forma restano ferme in alto e il passaggio scorre sotto (iOS 4.1, richiesta dell'utente):
    // come la barra delle pagine diventano `surface-container` quando il passaggio è scorso. Lo sfondo
    // va dal bordo dello schermo (sotto la barra di stato) al fondo della forma.
    var pageScrolled by remember { mutableStateOf(false) }
    val reportScroll: (Boolean) -> Unit = remember { { pageScrolled = it } }
    LaunchedEffect(current) { pageScrolled = false }
    var boxTop by remember { mutableFloatStateOf(0f) }
    var barBottom by remember { mutableFloatStateOf(0f) }
    var heroBottom by remember { mutableFloatStateOf(0f) }
    var wideLayout by remember { mutableStateOf(false) }
    val headerBackground = animateStateColor(pageScrolled && !wideLayout, Theme.scheme.surface, Theme.scheme.surfaceContainer, label = "obHeader")
    // L'introduzione copre l'app: i tocchi non arrivano alle pagine sotto.
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Theme.scheme.surface)
            .drawBehind {
                val bottom = (if (typing) barBottom else maxOf(barBottom, heroBottom)) - boxTop
                if (bottom > 0f) drawRect(headerBackground.value, size = androidx.compose.ui.geometry.Size(size.width, bottom))
            }
            .noRippleClickable {}
            .onGloballyPositioned { rootOnScreen = it.positionOnScreen(); boxTop = it.boundsInRoot().top },
    ) {
        val wide = maxWidth >= 840.dp
        SideEffect { wideLayout = wide }
        // Sugli schermi larghi e alti (tablet) tutte le funzioni dell'account BCW in elenco: c'è lo spazio.
        val roomy = wide && maxHeight >= 640.dp
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            if (current != Step.welcome && current != Step.done) {
                Row(
                    Modifier.fillMaxWidth().height(56.dp).onGloballyPositioned { barBottom = it.boundsInRoot().bottom }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = {
                        if (current == Step.timetable && draft != null) { dir = -1; draft = null } else go(-1)
                    }) { Icon("arrowBack", contentDescription = "Indietro") }
                    // La barra di iOS (`WavyProgress`): onda che cresce con la parte piena e si ferma con le animazioni ridotte.
                    WavyProgress(index.toFloat() / maxOf(1, steps.size - 1), Modifier.weight(1f))
                    TextButton(onClick = { skip(topSkipCenter) }, modifier = Modifier.onGloballyPositioned { topSkipCenter = it.boundsInRoot().center }) { Text("Salta") }
                }
            } else Spacer(Modifier.height(56.dp).onGloballyPositioned { barBottom = it.boundsInRoot().bottom })
            val pageKey = if (current == Step.timetable && draft != null) "timetable-preview" else current.name
            val page = @Composable { key: String ->
                // Solo il passaggio aperto dice se è scorso: quello che esce non conta più.
                CompositionLocalProvider(LocalReportScroll provides if (key == pageKey) reportScroll else NO_SCROLL_REPORT) {
                    StepContent(
                        key = key, chosen = chosen, onChosen = { chosen = true }, draft = draft, onDraft = { dir = if (it != null) 1 else -1; draft = it },
                        generation = generation, onGeneration = { generation = it }, onNext = { go(1) }, onFinish = ::finish, onSkip = ::skip,
                        onBack = { go(-1) }, bcwSignIn = bcwSignIn, onBcwSignIn = { go(1, signIn = true) },
                        orbit = orbit, roomy = roomy, onBcwPageHeight = { if (!orbit.hidden) bcwPageHeight = it },
                    )
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize().widthIn(max = 1100.dp).align(Alignment.CenterHorizontally).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        // Sugli schermi larghi l'orbita riempie la colonna (al massimo 460 dp).
                        val area = if (showsOrbit) maxOf(180.dp, minOf(maxWidth, maxHeight - 24.dp, 460.dp)) else null
                        Hero(current, scale = 1.6f, orbit = orbit, orbitDiameter = area)
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        AnimatedContent(pageKey, transitionSpec = { Transitions.sharedAxisX(dir, reduced) }, label = "obPage") { page(it) }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().widthIn(max = 560.dp).align(Alignment.CenterHorizontally)
                        .onSizeChanged { column = with(density) { DpSize(it.width.toDp(), it.height.toDp()) } },
                ) {
                    if (!typing) {
                        Box(Modifier.onGloballyPositioned { heroBottom = it.boundsInRoot().bottom }) {
                            Hero(current, scale = 1f, orbit = orbit, orbitDiameter = narrowOrbit())
                        }
                    }
                    AnimatedContent(pageKey, transitionSpec = { Transitions.sharedAxisX(dir, reduced) }, label = "obPage", modifier = Modifier.weight(1f)) { page(it) }
                }
            }
        }
    }
    if (confirmingSkip) {
        // Il cerchio dei colori parte dal pulsante "Salta" del dialogo (iOS 4.1, richiesta dell'utente):
        // il dialogo è una finestra a parte, quindi si passa dalle coordinate dello schermo.
        var skipCenter by remember { mutableStateOf<Offset?>(null) }
        ui.reveal.Current { AlertDialog(
            onDismissRequest = { confirmingSkip = false },
            title = { Text("Saltare l'introduzione?") },
            text = {
                Text(if (ui.onboardingReplay) "Le scelte fatte finora restano."
                else "Le scelte fatte finora restano. Potrai rivederla quando vuoi da Impostazioni › Generale.")
            },
            confirmButton = {
                TextButton(
                    onClick = { confirmingSkip = false; finish(skipCenter) },
                    modifier = Modifier.onGloballyPositioned { c ->
                        val p = c.positionOnScreen()
                        skipCenter = Offset(p.x - rootOnScreen.x + c.size.width / 2f, p.y - rootOnScreen.y + c.size.height / 2f)
                    },
                ) { Text("Salta", style = Theme.type.style(14, 700)) }
            },
            dismissButton = { TextButton(onClick = { confirmingSkip = false }) { Text("Annulla") } },
        ) }
    }
}

@Composable
private fun StepContent(
    key: String, chosen: Boolean, onChosen: () -> Unit, draft: TimetableDraft?, onDraft: (TimetableDraft?) -> Unit,
    generation: GenerationSettings, onGeneration: (GenerationSettings) -> Unit, onNext: () -> Unit, onFinish: (Offset?) -> Unit,
    onSkip: (Offset?) -> Unit, onBack: () -> Unit, bcwSignIn: Boolean, onBcwSignIn: () -> Unit, orbit: BCWOrbitState, roomy: Boolean, onBcwPageHeight: (Dp) -> Unit,
) {
    when (key) {
        Step.welcome.name -> CenterPage(
            "Ciao! Questa è BCW",
            "Better ClasseViVa: voti, compiti, orario e comunicazioni di Classeviva, in un'app fatta su misura per te.",
        ) { _ ->
            NextButton("Inizia", onClick = onNext)
            var skipCenter by remember { mutableStateOf<Offset?>(null) }
            TextButton(
                onClick = { onSkip(skipCenter) },
                modifier = Modifier.fillMaxWidth().height(48.dp).onGloballyPositioned { skipCenter = it.boundsInRoot().center },
            ) { Text("Salta introduzione") }
        }
        Step.colors.name -> ColorsPage(chosen, onChosen, onNext)
        Step.appearance.name -> AppearancePage(onNext)
        Step.dashboard.name -> DashboardPage(onNext)
        Step.features.name -> FeaturesPage(onNext)
        Step.notifications.name -> NotificationsPage(onNext)
        Step.smart.name -> SmartPage(onNext)
        Step.model.name -> ModelPage(onNext)
        Step.classeviva.name -> ClassevivaPage(onNext, onBcwSignIn)
        Step.bcw.name -> BCWPage(onNext, onBack, bcwSignIn, orbit, roomy, onBcwPageHeight)
        Step.timetable.name -> TimetableSetupPage(generation, onGeneration, onDraft, onNext)
        "timetable-preview" -> if (draft != null) TimetablePreviewPage(draft, onDraft, onNext)
        else -> DonePage(onFinish)
    }
}

// MARK: - Impaginazione

/**
 * Il collegamento sotto al titolo di un passaggio, al posto della spiegazione, con una freccia in fondo che
 * dice che si tocca: verso destra se porta a un'altra schermata, verso l'esterno se apre un sito ([external]).
 */
internal class StepLink(val title: String, val external: Boolean, val onClick: () -> Unit)

/** La pagina del sito che spiega l'account BCW ("Scopri di più"). Va pubblicata prima della 5.0. */
private const val ACCOUNT_PAGE = "https://bcw.kubos5.com/account"

/**
 * Titolo, spiegazione (o un collegamento, [link]) e contenuto che scorrono, con le azioni ferme in fondo;
 * senza né l'una né l'altro resta solo il titolo.
 */
@Composable
internal fun StepPage(
    title: String, subtitle: String?, actions: @Composable ColumnScope.() -> Unit,
    onNeededHeight: ((Dp) -> Unit)? = null, link: StepLink? = null, content: @Composable ColumnScope.() -> Unit,
) {
    // Altezza di cui ha bisogno la pagina senza scorrere (contenuto e azioni), per chi la chiede.
    val density = LocalDensity.current
    var contentHeight by remember { mutableIntStateOf(0) }
    var actionsHeight by remember { mutableIntStateOf(0) }
    if (onNeededHeight != null && contentHeight > 0 && actionsHeight > 0) {
        val needed = with(density) { (contentHeight + actionsHeight).toDp() }
        LaunchedEffect(needed) { onNeededHeight(needed) }
    }
    val scroll = rememberScrollState()
    val report = LocalReportScroll.current
    val scrolled = scroll.canScrollBackward
    LaunchedEffect(scrolled, report) { report(scrolled) }
    Column(Modifier.fillMaxSize()) {
        Column(
            // `wrapContentHeight`: con il `weight` il contenuto sarebbe alto almeno quanto lo spazio visibile.
            Modifier.weight(1f).verticalScroll(scroll).wrapContentHeight(Alignment.Top).onSizeChanged { contentHeight = it.height }
                .padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Titolo e spiegazione centrati, sotto la forma (iOS 4.1, richiesta dell'utente).
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = Theme.type.display(30, lineHeight = 36.sp), color = Theme.scheme.onSurface, textAlign = TextAlign.Center)
                if (subtitle != null) Text(subtitle, style = Theme.type.style(15, lineHeight = 21.sp), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                if (link != null) {
                    Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = link.onClick).padding(horizontal = 14.dp, vertical = 6.dp)) {
                        ArrowText(link.title, Theme.type.style(15, 600, lineHeight = 21.sp).copy(textAlign = TextAlign.Center), iconSize = 18.sp, external = link.external, color = Theme.scheme.primary)
                    }
                }
            }
            content()
        }
        Column(
            Modifier.fillMaxWidth().onSizeChanged { actionsHeight = it.height }.padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = actions,
        )
    }
}

/** Accoglienza e fine: titolo grande, testo e pulsanti; `center()` è il centro del pulsante toccato. */
@Composable
private fun CenterPage(title: String, text: String, actions: @Composable ColumnScope.(center: () -> Offset?) -> Unit) {
    var bounds by remember { mutableStateOf<Offset?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text(title, style = Theme.type.display(40, lineHeight = 46.sp), color = Theme.scheme.onSurface, textAlign = TextAlign.Center)
            Text(text, style = Theme.type.style(16, lineHeight = 23.sp), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 16.dp).onGloballyPositioned { bounds = it.boundsInRoot().center },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { actions { bounds } }
    }
}

/** Il pulsante principale: "Continua" con la freccia. */
@Composable
internal fun NextButton(title: String = "Continua", enabled: Boolean = true, loading: Boolean = false, onClick: () -> Unit) {
    PrimaryButton(onClick = onClick, enabled = enabled && !loading, modifier = Modifier.fillMaxWidth().height(56.dp), textSize = 16) {
        if (loading) LoadingIndicator(Modifier.size(28.dp), color = LocalContentColor.current)
        else {
            Text(title)
            Icon("arrowBack", size = 20.dp, modifier = Modifier.padding(start = 8.dp).rotate(180f))
        }
    }
}

// MARK: - Forma in cima

/**
 * La forma di ogni passaggio, che si trasforma nella successiva con una molla e ruota lentamente,
 * con l'icona al centro (nell'accoglienza il logo) e altre due forme più piccole attorno.
 */
@Composable
private fun Hero(step: Step, scale: Float, orbit: BCWOrbitState? = null, orbitDiameter: Dp? = null) {
    val index = step.ordinal
    val side = if (index % 2 == 0) 1 else -1
    val big = step.size >= 190
    val a = if (big) Triple(0.56f * side, -0.42f, 0.24f) else Triple(0.62f * side, -0.42f, 0.3f)
    val b = if (big) Triple(-0.6f * side, 0.36f, 0.3f) else Triple(-0.66f * side, 0.34f, 0.38f)
    // Con l'orbita dell'account BCW la forma al centro ne è il 30% e le due forme piccole lasciano il
    // posto alle orbite.
    val orbiting = orbit != null && orbitDiameter != null
    val sizeTarget = if (orbiting) kotlin.math.round(orbitDiameter!!.value * 0.3f).dp else (step.size * scale).dp
    val heightTarget = when {
        orbiting -> orbitDiameter!! + 16.dp
        big -> (step.size * scale * 1.3f).dp
        else -> (step.size * scale * 1.75f).dp
    }
    val size by animateDpAsState(sizeTarget, Theme.motion.slowSpatialSpec(), label = "heroSize")
    val height by animateDpAsState(heightTarget, Theme.motion.slowSpatialSpec(), label = "heroHeight")
    // L'ultimo diametro resta mentre l'orbita esce.
    var lastDiameter by remember { mutableStateOf(orbitDiameter ?: 0.dp) }
    if (orbitDiameter != null) lastDiameter = orbitDiameter
    val diameter by animateDpAsState(lastDiameter, Theme.motion.defaultSpatialSpec(), label = "orbitDiameter")
    val reduced = Theme.reducedMotion
    val angle = rememberSpin(24_000)
    val s = Theme.scheme
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            orbiting,
            enter = if (reduced) fadeIn() else fadeIn(Theme.motion.defaultEffectsSpec()) + scaleIn(Theme.motion.defaultSpatialSpec(), initialScale = 0.6f),
            exit = if (reduced) fadeOut() else fadeOut(Theme.motion.fastEffectsSpec()) + scaleOut(Theme.motion.defaultSpatialSpec(), targetScale = 0.6f),
        ) { if (orbit != null && diameter > 0.dp) BCWOrbit(diameter, orbit) }
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                !orbiting,
                enter = if (reduced) fadeIn() else fadeIn(Theme.motion.defaultEffectsSpec()) + scaleIn(Theme.motion.defaultSpatialSpec(), initialScale = 0.3f),
                exit = if (reduced) fadeOut() else fadeOut(Theme.motion.fastEffectsSpec()) + scaleOut(Theme.motion.defaultSpatialSpec(), targetScale = 0.3f),
            ) {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    MorphShape(SATELLITES_A[index], s.tertiaryContainer, Modifier.offset { IntOffset((size * a.first).roundToPx(), (size * a.second).roundToPx()) }.size(size * a.third)) { -angle.value * 1.5f }
                    MorphShape(SATELLITES_B[index], s.secondaryContainer, Modifier.offset { IntOffset((size * b.first).roundToPx(), (size * b.second).roundToPx()) }.size(size * b.third)) { angle.value * 1.2f }
                }
            }
            MorphShape(step.shape, s.primaryContainer, Modifier.fillMaxSize()) { angle.value }
            AnimatedContent(step.icon, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "heroCenter") { icon ->
                if (icon == null) BCWLogo(height = size * 0.27f, stacked = true)
                else Icon(icon, size = size * 0.42f, tint = s.onPrimaryContainer)
            }
            if (step == Step.done && !reduced) ShapeBurst(size)
        }
    }
}

/** Coriandoli di forme che escono dal centro, ruotano e svaniscono (pagina finale). */
@Composable
private fun ShapeBurst(size: Dp) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(1400)) }
    val s = Theme.scheme
    val colors = listOf(s.primary, s.tertiary, s.secondary, s.primaryContainer, s.tertiaryContainer)
    val names = listOf("cookie9Sided", "sunny", "pill", "clover4Leaf", "gem", "flower", "puffy", "pentagon")
    val scale = size.value / 196f
    for (i in 0 until 18) {
        val angle = (i * 20 + if (i % 2 == 0) 6 else -6) * PI / 180
        val distance = (if (i % 3 == 0) 190 else if (i % 2 == 0) 150 else 120) * scale
        val piece = if (i % 3 == 0) 26 else 16
        val p = t.value
        val eased = 1 - (1 - p) * (1 - p) * (1 - p)
        Shaped(
            names[i % names.size], colors[i % colors.size], piece.dp,
            Modifier.offset(x = (cos(angle) * distance * eased).dp, y = (sin(angle) * distance * eased).dp).alpha((1 - p * p).coerceIn(0f, 1f)).scale(0.4f + 0.6f * eased),
            rotation = (if (i % 2 == 0) 180f else -220f) * eased,
        ) {}
    }
}

// MARK: - Colori

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorsPage(chosen: Boolean, onChosen: () -> Unit, onNext: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    val haptics = LocalHapticFeedback.current
    val accent = normalizeHex(prefs.string("accentColor")) ?: DEFAULT_ACCENT
    val style = ColorStyle.entries.firstOrNull { it.name == prefs.string("colorStyle") } ?: ColorStyle.tonalSpot
    val dark = Theme.isDark
    val isCustom = AccentPresets.none { it.first == accent }
    var picking by remember { mutableStateOf(false) }
    var customCenter by remember { mutableStateOf<Offset?>(null) }
    var nextCenter by remember { mutableStateOf<Offset?>(null) }
    // Rivedendo l'introduzione il colore di prima ha un contorno attorno alla sua forma (iOS 4.1).
    val previous = ui.previousAccent
    val previousIsCustom = previous != null && AccentPresets.none { it.first == previous }

    // I colori di ogni campione si preparano subito: al tocco il cerchio parte senza aspettarli.
    val context = LocalContext.current
    val settings = ThemeSettings.from(prefs)
    LaunchedEffect(style, settings.contrast, dark) {
        withContext(Dispatchers.Default) {
            for ((hex, _) in AccentPresets) themeColors(context, settings.copy(accent = hex, dynamicColor = false), dark).roles
        }
    }

    // BCW esce dal bianco e nero con un cerchio che parte dal campione.
    fun choose(hex: String, center: Offset?) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        ui.reveal(center) {
            ui.monochrome = false
            prefs.setAll(mapOf("dynamicColor" to JsonPrimitive(false), "accentColor" to JsonPrimitive(hex)))
            onChosen()
        }
    }

    // "Continua": rivedendo l'introduzione senza scegliere un colore si tengono i colori di prima, che
    // tornano con il cerchio dal pulsante.
    fun proceed() {
        if (!chosen && ui.onboardingReplay) {
            ui.reveal(nextCenter) {
                ui.monochrome = false
                onChosen()
            }
        }
        onNext()
    }

    StepPage(
        "Scegli i tuoi colori",
        if (previous == null) "Da qui comincia tutto: l'app prende il colore che tocchi. Potrai cambiarlo quando vuoi in Impostazioni › Aspetto."
        else "Da qui comincia tutto: l'app prende il colore che tocchi. Quello con il bordo è il colore che hai ora.",
        actions = {
            Box(Modifier.fillMaxWidth().onGloballyPositioned { nextCenter = it.boundsInRoot().center }) {
                NextButton(enabled = chosen || ui.onboardingReplay, onClick = ::proceed)
            }
        },
    ) {
        // Quattro per riga, ognuna distribuita con lo stesso spazio: l'ultima, più corta, resta centrata.
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(16.dp), maxItemsInEachRow = 4) {
            AccentPresets.forEachIndexed { i, (hex, name) ->
                val colors = remember(hex, style, dark) { ColorEngine.swatch(hex, style, dark).map { Color(it) } }
                var center by remember { mutableStateOf<Offset?>(null) }
                ColorSwatch(name.replace(" (BCW)", ""), SWATCH_SHAPES[i % SWATCH_SHAPES.size], chosen && hex == accent, previous = hex == previous,
                    modifier = Modifier.onGloballyPositioned { center = it.boundsInRoot().center },
                    fill = { m -> SplitFill(colors, m) }) { choose(hex, center) }
            }
            ColorSwatch("Altro", "arch", chosen && isCustom, previous = previousIsCustom, modifier = Modifier.onGloballyPositioned { customCenter = it.boundsInRoot().center },
                fill = { m -> Box(m.background(Brush.sweepGradient(listOf(Color(0xFFE53935), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFFE53935))))) }) {
                picking = true
            }
        }
    }
    if (picking) ui.reveal.Current {
        ColorPickerDialog(accent, onDismiss = { picking = false }, title = "Scegli un colore", confirmLabel = "Usa questo colore") { hex ->
            normalizeHex(hex)?.let { choose(it, customCenter) }
        }
    }
}

@Composable
private fun SplitFill(colors: List<Color>, modifier: Modifier) {
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().background(colors[0]))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Box(Modifier.weight(1f).fillMaxHeight().background(colors[1]))
            Box(Modifier.weight(1f).fillMaxHeight().background(colors[2]))
        }
    }
}

/**
 * Un colore del tema: una forma di M3 Expressive con il primario sopra, il secondario e il terziario
 * sotto. Il colore di prima (`previous`, rivedendo l'introduzione) ha un contorno tenue che segue la
 * forma, a distanza fissa anche quando il campione si ingrandisce (iOS 4.1).
 */
@Composable
private fun ColorSwatch(name: String, shape: String, selected: Boolean, previous: Boolean = false, modifier: Modifier, fill: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    // Letti nel disegno: il campione cambia misura senza ricomporsi a ogni fotogramma.
    val scale = animateFloatAsState(if (selected) 1.08f else 1f, Theme.motion.fastSpatialSpec(), label = "swatch")
    val ring = animateFloatAsState(if (previous) 1f else 0f, Theme.motion.defaultEffectsSpec(), label = "previousRing")
    val outline = Theme.scheme.outline
    Column(
        Modifier.width(80.dp).clip(RoundedCornerShape(Theme.radii.l)).clickable(onClickLabel = name, onClick = onClick).padding(vertical = 10.dp)
            .semantics { if (previous) stateDescription = "Colore attuale" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier.size(60.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }.drawBehind {
                if (ring.value > 0.01f) drawShapeOutline(shape, outline.copy(alpha = ring.value), distance = 5.dp.toPx(), width = 2.dp.toPx())
            }.keepsOwnColors(),
            contentAlignment = Alignment.Center,
        ) {
            fill(Modifier.fillMaxSize().clip(ShapeNames.shape(shape)))
            if (selected) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
                    Icon("check", size = 18.dp, tint = Color.Black)
                }
            }
        }
        Text(name, style = Theme.type.style(12, if (selected || previous) 650 else 500), color = Theme.scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// MARK: - Tema

@Composable
private fun AppearancePage(onNext: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val p = model.preferences
    var center by remember { mutableStateOf<Offset?>(null) }
    val icons = mapOf(AppearanceMode.system to "contrast", AppearanceMode.light to "sun", AppearanceMode.dark to "circleFill")
    StepPage(
        "Com'è la tua app?",
        "Chiara o scura, e con quanto contrasto tra i colori. Si cambia anche dopo, in Impostazioni › Aspetto.",
        actions = { NextButton(onClick = onNext) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tema", style = Theme.type.style(14, 650), color = Theme.scheme.primary, modifier = Modifier.padding(start = 16.dp))
            // Anche chiaro e scuro arrivano con il cerchio, dal gruppo di pulsanti.
            ConnectedGroup(AppearanceMode.entries, p.appearance, { mode ->
                if (mode != p.appearance) ui.reveal(center) { p.set("appearance", mode.name) }
            }, modifier = Modifier.onGloballyPositioned { center = it.boundsInRoot().center }, height = 72.dp) { mode, _ ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(icons.getValue(mode), size = 22.dp)
                    Text(mode.title, maxLines = 1)
                }
            }
        }
        ListGroup(footer = "Più contrasto rende testi e pulsanti più netti sullo sfondo.") {
            contrastRow(p, enabled = !p.dynamicColor)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) item {
                ToggleRow("Colori del sistema", p.dynamicColor, { on -> ui.reveal(center) { p.set("dynamicColor", on) } }, icon = "colorize",
                    subtitle = "Dallo sfondo del telefono (Material You), al posto del colore scelto")
            }
        }
    }
}

// MARK: - Dashboard

@Composable
private fun DashboardPage(onNext: () -> Unit) {
    val p = LocalModel.current.preferences
    val haptics = LocalHapticFeedback.current
    // La vista del layout in cui si sta facendo l'introduzione (come la shell: desktop da 600 dp).
    val desktop = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val mode = p.dashboardMode(desktop)
    StepPage(
        "Come vuoi la Dashboard?",
        "È la prima cosa che vedi: i prossimi compiti, le verifiche e gli eventi. Si cambia anche dopo, in Impostazioni › Dashboard.",
        actions = { NextButton(onClick = onNext) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (m in DashboardMode.entries) {
                    PreviewChoice(
                        if (m == DashboardMode.list) "Lista" else "Calendario", if (m == DashboardMode.list) "Vista compatta" else "Vista estesa",
                        selected = mode == m, modifier = Modifier.weight(1f),
                        onClick = { if (mode != m) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); p.set(p.dashboardModeKey(desktop), m.name) } },
                    ) { DashboardPreview(m) }
                }
            }
            // Il consiglio sotto la scelta (iOS 4.1, schema dell'utente): la Lista. iOS consiglia il
            // Calendario sull'iPad, dove ha "Nei prossimi giorni" accanto; su Android quella vista non c'è.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (m in DashboardMode.entries) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (m == DashboardMode.list) RecommendationBadge("Consigliato")
                    }
                }
            }
        }
    }
}

/** Il consiglio sotto una scelta: una pillola tonale piccola con il pollice in su. */
@Composable
private fun RecommendationBadge(title: String) {
    Row(
        Modifier.height(28.dp).clip(CircleShape).background(Theme.scheme.tertiaryContainer).padding(start = 10.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon("thumbsUp", size = 16.dp, tint = Theme.scheme.onTertiaryContainer)
        Text(title, style = Theme.type.style(13, 600), color = Theme.scheme.onTertiaryContainer, maxLines = 1)
    }
}

/**
 * Una scelta tra due, in una scheda grande con un'anteprima stilizzata: titolo e spiegazione
 * centrati sotto, la spunta in alto a destra sopra l'anteprima (come sul web e nell'app).
 */
@Composable
private fun PreviewChoice(title: String, subtitle: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, preview: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val radius by animateDpAsState(if (pressed) Theme.radii.l else Theme.radii.xl, Theme.motion.fastSpatialSpec(), label = "choiceRadius")
    val shape = RoundedCornerShape(radius)
    val check by animateFloatAsState(if (selected) 1f else 0f, Theme.motion.defaultSpatialSpec(), label = "choiceCheck")
    val ink = if (selected) Theme.scheme.onSecondaryContainer else Theme.scheme.onSurface
    Box(
        modifier.clip(shape).background(if (selected) Theme.scheme.secondaryContainer else Theme.scheme.surfaceContainerLow)
            .then(if (selected) Modifier.border(2.dp, Theme.scheme.primary, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick),
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(Theme.radii.l)).background(Theme.scheme.surfaceContainerHigh).padding(10.dp)) { preview() }
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = Theme.type.style(15, 650), color = ink, textAlign = TextAlign.Center)
                Text(subtitle, style = Theme.type.style(12), color = if (selected) ink else Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (check > 0.01f) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(16.dp).size(24.dp).scale(check).clip(CircleShape).background(Theme.scheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) { Icon("checkCircleFill", size = 24.dp, tint = Theme.scheme.primary) }
        }
    }
}

@Composable
private fun DashboardPreview(mode: DashboardMode) {
    val s = Theme.scheme
    val row = @Composable { accent: Boolean -> Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(6.dp)).background(if (accent) s.primaryContainer else s.surfaceContainerHighest)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (mode == DashboardMode.list) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until 5) Box(Modifier.weight(if (i == 2) 1.4f else 1f).height(26.dp).clip(RoundedCornerShape(8.dp)).background(if (i == 2) s.primary else s.surfaceContainerHighest))
            }
            Box(Modifier.width(70.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(s.onSurface.copy(alpha = 0.7f)))
            row(true); row(false); row(false)
        } else {
            for (w in 0 until 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (d in 0 until 7) Box(Modifier.weight(1f).height(14.dp).clip(CircleShape).background(if (w == 1 && d == 3) s.primary else s.surfaceContainerHighest))
                }
            }
            row(true); row(false)
        }
    }
}

// MARK: - Funzioni

@Composable
private fun FeaturesPage(onNext: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val p = model.preferences
    val lockAvailable = Platform.lockAvailable(context)
    val withPermission = rememberNotificationPermission()
    StepPage("Cosa ti serve?", "Puoi tenere tutto così com'è: ogni scelta si cambia in Impostazioni.", actions = { NextButton(onClick = onNext) }) {
        ListGroup(header = "Orario") {
            item {
                ToggleRow("Scheda Orario", p.showsTimetableTab, { on ->
                    p.set("showsTimetableTab", on)
                    com.bcw.classeviva.platform.LiveUpdates.refresh(context)
                }, icon = "timetable", subtitle = "Il tuo orario settimanale, tra Dashboard e Voti")
            }
            // Senza la scheda Orario le due voci sotto sono spente e grigie (iOS 4.1, richiesta dell'utente).
            val timetable = p.showsTimetableTab
            item {
                ToggleRow("Lezione in corso", p.liveUpdates && timetable, { on ->
                    val apply = {
                        p.set("liveUpdates", on)
                        com.bcw.classeviva.platform.LiveUpdates.refresh(context)
                    }
                    if (on) withPermission(apply) else apply()
                }, icon = "lockClock", subtitle = "Nelle notifiche e nella schermata di blocco", enabled = timetable)
            }
            item { ToggleRow("Verifiche nell'orario", p.timetableShowsTests, { p.set("timetableShowsTests", it) }, icon = "test", subtitle = "Segna nella lista le verifiche di Classeviva", enabled = timetable) }
        }
        ListGroup(header = "Sicurezza") {
            item {
                ToggleRow("Blocca con lo sblocco del telefono", p.useLock && lockAvailable, { on ->
                    if (!on) p.set("useLock", false)
                    else Platform.authenticate(context, "Attiva il blocco di BCW") { ok ->
                        if (ok) {
                            p.set("useLock", true)
                            ui.toast("Blocco attivato.")
                        }
                    }
                }, icon = "lock", enabled = lockAvailable,
                    subtitle = if (lockAvailable) "Impronta, volto o blocco schermo, ogni volta che torni su BCW" else "Imposta un blocco schermo nelle impostazioni del telefono")
            }
        }
    }
}

// MARK: - Notifiche

/**
 * "Non perderti le cose importanti" (iOS 4.1, prima le notifiche stavano in "Cosa ti serve?"):
 * l'anteprima delle notifiche, che cambia con le scelte, poi le novità, con sotto "Scegli le novità"
 * (i tipi uno per uno e i dettagli da nascondere, in un foglio), e a parte i promemoria.
 */
@Composable
private fun NotificationsPage(onNext: () -> Unit) {
    val model = LocalModel.current
    val context = LocalContext.current
    val p = model.preferences
    val withPermission = rememberNotificationPermission()
    var choosingNews by remember { mutableStateOf(false) }
    val news = NewsKind.entries.any { p.newsEnabled(it) }
    StepPage(
        "Non perderti le cose importanti",
        "Nuovi voti, comunicazioni e compiti ti raggiungono anche con BCW chiusa. Si cambia anche dopo, in Impostazioni › Notifiche.",
        actions = { NextButton(onClick = onNext) },
    ) {
        NotificationsOverviewPreview(news = news, reminders = p.homeworkReminders, hidingDetails = p.notificationsHideDetails, reminderHour = p.reminderHour)
        ListGroup {
            item {
                ToggleRow("Novità", news, { on ->
                    val apply = {
                        for (kind in NewsKind.entries) p.setNews(kind, on)
                        BackgroundRefresh.schedule(context, model)
                    }
                    if (on) withPermission(apply) else apply()
                }, icon = "bellActive", subtitle = "Voti, comunicazioni, note, assenze e compiti")
            }
            item {
                ListRow("Scegli le novità", subtitle = newsSummary(p), leading = { FormIcon("tune") }, onClick = { choosingNews = true },
                    trailing = { Icon("chevronRight", size = 20.dp, tint = Theme.scheme.onSurfaceVariant) })
            }
        }
        ListGroup {
            item {
                ToggleRow("Promemoria", p.homeworkReminders, { on ->
                    if (on) withPermission { p.set("homeworkReminders", true); model.rescheduleReminders() }
                    else { p.set("homeworkReminders", false); model.rescheduleReminders() }
                }, icon = "bell", subtitle = "La sera prima di compiti e verifiche")
            }
            // L'orario direttamente qui (iOS 4.1, richiesta dell'utente), come in Impostazioni › Notifiche ›
            // Promemoria: sempre al suo posto, spento e grigio finché i promemoria sono spenti.
            item {
                ListRow("Orario", leading = { FormIcon("clock") }, enabled = p.homeworkReminders, trailing = {
                    SelectButton((14..22).map { it to "$it:00" }, p.reminderHour, { p.set("reminderHour", it); model.rescheduleReminders() }, enabled = p.homeworkReminders)
                })
            }
        }
    }
    if (choosingNews) NewsChoicesSheet { choosingNews = false }
}

/** Quanti tipi di novità sono accesi e se i dettagli sono nascosti. */
private fun newsSummary(p: com.bcw.classeviva.data.Preferences): String {
    val count = NewsKind.entries.count { p.newsEnabled(it) }
    val total = NewsKind.entries.size
    val kinds = when (count) {
        total -> "Tutti i tipi"
        0 -> "Nessun tipo"
        1 -> "1 tipo su $total"
        else -> "$count tipi su $total"
    }
    return if (p.notificationsHideDetails) "$kinds, senza dettagli" else kinds
}

/**
 * "Scegli le novità" dell'introduzione (iOS 4.1, richiesta dell'utente): ogni tipo di novità acceso o
 * spento come in Impostazioni › Notifiche, e i dettagli da nascondere. In cima un'anteprima, perché
 * sotto il foglio quella della pagina non si vede.
 */
@Composable
private fun NewsChoicesSheet(onDismiss: () -> Unit) {
    val model = LocalModel.current
    val context = LocalContext.current
    val p = model.preferences
    val withPermission = rememberNotificationPermission()
    val handle = rememberSheetHandle()
    BCWSheet("Novità", onDismiss, handle, leading = { SheetCloseButton { handle.close() } }) {
        NewsPreview(grades = p.newsEnabled(NewsKind.grades), notices = p.newsEnabled(NewsKind.notices), hidingDetails = p.notificationsHideDetails)
        ListGroup(header = "Novità", footer = "Una notifica per ogni novità, anche con BCW chiusa.") {
            for (kind in NewsKind.entries) item(kind) {
                ToggleRow(kind.title, p.newsEnabled(kind), { on ->
                    // Accendendo un tipo Android chiede il permesso; senza, resta spento.
                    if (on) withPermission { p.setNews(kind, true); BackgroundRefresh.schedule(context, model) }
                    else { p.setNews(kind, false); BackgroundRefresh.schedule(context, model) }
                }, icon = kind.icon)
            }
        }
        ListGroup(header = "Privacy", footer = "Le notifiche dicono solo cosa c'è di nuovo: utile per la privacy, o per non rovinarti la sorpresa. Vale anche per i promemoria.") {
            item {
                ToggleRow("Nascondi i dettagli", p.notificationsHideDetails, { on ->
                    p.set("notificationsHideDetails", on)
                    model.rescheduleReminders()
                }, icon = "visibilityOff", subtitle = "Niente voti, testi o docenti")
            }
        }
    }
}

// MARK: - Classeviva

/**
 * L'accesso a Classeviva, spiegato. Chi ha già un account vede "Sei già dentro" (schema dell'utente,
 * iOS 4.1): un account in una card grande, più account in card una sotto l'altra, e può aggiungerne un
 * altro o uscire. Con più account "Esci da Classeviva…" fa scorrere le card e mostra "Esci" accanto a
 * ognuna, con "Esci da tutti" e "Annulla"; finché si sceglie, "Continua" è spento. Con l'account BCW
 * uscire vuol dire scollegare dall'account BCW, quindi si conferma sempre.
 */
@Composable
private fun ClassevivaPage(onNext: () -> Unit, onBcwSignIn: () -> Unit) {
    val model = LocalModel.current
    // Nelle prove (solo build di prova) gli account finti di `OnboardingDebug`.
    var previewAccounts by remember { mutableStateOf(OnboardingDebug.accounts) }
    if ((model.phase == Phase.signedIn && !model.isDemo) || previewAccounts != null) {
        SignedInAccounts(onNext, previewAccounts) { removed ->
            previewAccounts = previewAccounts?.filter { a -> removed.none { it.id == a.id } }?.ifEmpty { null }
        }
        return
    }
    StepPage(
        "Accedi a Classeviva",
        // Testi scelti dall'utente: al posto della spiegazione il collegamento all'account BCW, e in fondo solo
        // l'affiliazione. Con l'account BCW già aperto qui si abbina il primo account: il collegamento non serve.
        subtitle = null,
        link = if (model.isCloud) null else StepLink("Oppure accedi con un account BCW", external = false, onClick = onBcwSignIn),
        actions = { TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Più tardi") } },
    ) {
        ClassevivaForm(adding = false, onDone = onNext, onDemo = onNext, notes = false)
        LoginFooter(cloud = false, replay = false)
    }
}

/** Quanto la card esce a sinistra scegliendo da quale account uscire, e la larghezza di "Esci". */
private val EXIT_SLIDE = 46.dp
private val EXIT_WIDTH = 84.dp

@Composable
private fun SignedInAccounts(onNext: () -> Unit, preview: List<SavedAccount>?, onPreviewRemoved: (List<SavedAccount>) -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val accounts = preview ?: model.accounts
    val cloud = model.isCloud && preview == null
    var exiting by remember { mutableStateOf(false) }
    var unlinking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf<SupportTopic?>(null) }
    // Con un account solo non si sceglie più niente.
    LaunchedEffect(accounts.size) { if (accounts.size < 2) exiting = false }
    val bcw = model.cloudUser?.username ?: ""

    /** Toglie account dal dispositivo (senza account BCW). */
    fun remove(removed: List<SavedAccount>) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (preview != null) onPreviewRemoved(removed)
        else if (!model.isCloud && removed.size == model.accounts.size) model.removeAllAccounts() else for (a in removed) model.removeAccount(a.id)
    }

    /** Con l'account BCW si scollega sul server, un account alla volta. */
    fun unlink(ids: List<String>) {
        unlinking = true
        scope.launch {
            try {
                for (id in ids) model.unlinkAccount(id)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            } catch (e: Exception) {
                error = e.message
                help = SupportTopic.forCloud(e)
            } finally {
                unlinking = false
            }
        }
    }

    /** Uscita da confermare: da un account (`account`) o da tutti (`null`). */
    fun confirmExit(account: SavedAccount?) {
        // Con SPID o CIE l'account non è abbinato all'account BCW: si esce e basta.
        val linked = cloud && account?.staysOnDevice != true
        val title = when {
            account != null && linked -> "Scollegare ${account.name}?"
            account != null -> "Vuoi uscire da ${account.name}?"
            cloud -> "Scollegare tutti gli account?"
            else -> "Vuoi uscire da tutti gli account?"
        }
        val message = when {
            account != null && linked -> "${account.name} non sarà più disponibile con l'account BCW $bcw, su nessun dispositivo, e il suo orario verrà eliminato dal server. Il registro su Classeviva non cambia."
            account != null -> "Le credenziali di questo account verranno rimosse da questo dispositivo."
            cloud -> "Gli account non saranno più disponibili con l'account BCW $bcw, su nessun dispositivo, e i loro orari verranno eliminati dal server. Il registro su Classeviva non cambia."
            else -> "Le credenziali di tutti gli account verranno rimosse da questo dispositivo."
        }
        ui.ask(ConfirmRequest(title, message, DialogAction(if (linked) "Scollega" else "Esci", destructive = true) {
            error = null
            if (!linked) {
                if (account != null) remove(listOf(account)) else {
                    exiting = false
                    remove(accounts)
                }
            } else unlink(if (account != null) listOf(account.id) else model.accounts.map { it.id })
        }))
    }

    StepPage(
        "Sei già dentro",
        if (cloud && accounts.none { it.staysOnDevice }) "Account Classeviva abbinati all'account BCW" else "Account Classeviva",
        actions = { NextButton(enabled = !exiting && !unlinking, onClick = onNext) },
    ) {
        if (accounts.size <= 1) {
            val account = accounts.firstOrNull()
            val card = if (preview == null) model.card else null
            AccountHero(
                initials = card?.initials ?: account?.let(::accountInitials) ?: model.initials,
                name = if (card == null) account?.name ?: model.displayName else model.displayName,
                detail = card?.schoolDescription ?: account?.school,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEachIndexed { index, account ->
                    val linked = cloud && !account.staysOnDevice
                    ExitableAccountCard(account, index, active = account.id == model.activeAccountID, exiting = exiting, linked = linked) {
                        if (linked) confirmExit(account) else remove(listOf(account))
                    }
                }
            }
        }
        error?.let { ErrorBox(it, help) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (exiting) {
                PrimaryButton(
                    onClick = { confirmExit(null) }, modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Theme.scheme.errorContainer, contentColor = Theme.scheme.onErrorContainer),
                ) { Text(if (cloud) "Scollega tutti" else "Esci da tutti") }
                OutlinedButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); exiting = false }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Annulla") }
            } else {
                FilledTonalButton(onClick = { ui.addAccount = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Icon("plus", size = 18.dp)
                    Text(if (cloud) "Aggiungi un altro account" else "Aggiungi account", Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        if (accounts.size > 1) exiting = true
                        else (accounts.firstOrNull { it.id == model.activeAccountID } ?: accounts.firstOrNull())?.let(::confirmExit)
                    },
                    enabled = !unlinking, modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    val many = accounts.size > 1
                    val unlinks = cloud && (many || accounts.firstOrNull()?.staysOnDevice != true)
                    Icon(if (unlinks) "minusCircle" else "logout", size = 18.dp)
                    Text(if (unlinks) (if (many) "Scollega da BCW…" else "Scollega da BCW") else (if (many) "Esci da Classeviva…" else "Esci da Classeviva"), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/**
 * Un account tra più, con "Esci" accanto scegliendo da quale uscire: la card esce dal bordo sinistro
 * come una voce da eliminare, quanto basta a tagliare l'avatar (il nome resta intero).
 */
@Composable
private fun ExitableAccountCard(account: SavedAccount, index: Int, active: Boolean, exiting: Boolean, linked: Boolean, onExit: () -> Unit) {
    val slide by animateDpAsState(if (exiting) EXIT_SLIDE else 0.dp, Theme.motion.defaultSpatialSpec(), label = "exitSlide")
    val reveal by animateFloatAsState(if (exiting) 1f else 0f, Theme.motion.defaultSpatialSpec(), label = "exitButton")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AccountCard(
            account, active, index,
            Modifier.weight(1f).layout { measurable, constraints ->
                // La card si allarga a sinistra di `slide` e resta della larghezza che aveva.
                val extra = slide.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
            },
        )
        if (reveal > 0.01f) {
            Box(Modifier.width((EXIT_WIDTH + 10.dp) * reveal).alpha(reveal), contentAlignment = Alignment.CenterEnd) {
                PrimaryButton(
                    onClick = onExit, modifier = Modifier.width(EXIT_WIDTH).height(40.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Theme.scheme.errorContainer, contentColor = Theme.scheme.onErrorContainer),
                ) { Text(if (linked) "Scollega" else "Esci", maxLines = 1) }
            }
        }
    }
}

/**
 * Un account in grande ("Sei già dentro"): l'avatar e il nome in una card con forme di M3 Expressive
 * negli angoli. L'account BCW ha la nuvola al posto delle iniziali (iOS 4.1, richiesta dell'utente).
 */
@Composable
private fun AccountHero(initials: String? = null, icon: String? = null, name: String, detail: String?, shape: String = "cookie12Sided") {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).semantics(mergeDescendants = true) {}) {
        CardDecoration(index = 0, large = true, modifier = Modifier.matchParentSize())
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) Shaped(shape, Theme.scheme.secondaryContainer, 96.dp) { Icon(icon, size = 44.dp, tint = Theme.scheme.onSecondaryContainer) }
            else Avatar(initials ?: "", 96.dp, shape = shape)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = Theme.type.display(22), color = Theme.scheme.onSurface, textAlign = TextAlign.Center)
                if (detail != null) Text(detail, style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Un account tra più ("Sei già dentro"): avatar, nome e scuola in una card. */
@Composable
private fun AccountCard(account: SavedAccount, active: Boolean, index: Int, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(Theme.radii.xl)).semantics(mergeDescendants = true) {}) {
        CardDecoration(index = index, large = false, modifier = Modifier.matchParentSize())
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(accountInitials(account), 44.dp, color = subjectColor(accountColorID(account)), shape = "cookie9Sided")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(account.name, style = Theme.type.title(17), color = Theme.scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(account.school ?: account.credentials.username, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (active) Icon("check", tint = Theme.scheme.primary, contentDescription = "In uso")
        }
    }
}

/** Lo sfondo delle card degli account: il contenitore con due forme negli angoli, tagliate dai bordi (come nello schema). */
@Composable
private fun CardDecoration(index: Int, large: Boolean, modifier: Modifier) {
    val pairs = listOf("softBurst" to "arch", "flower" to "pill", "sunny" to "clover4Leaf", "puffy" to "gem")
    val (a, b) = pairs[index % pairs.size]
    val size = if (large) 130.dp else 64.dp
    val s = Theme.scheme
    Box(modifier.background(s.surfaceContainerLow)) {
        Shaped(a, s.primaryContainer.copy(alpha = 0.55f), size, Modifier.align(Alignment.TopEnd).offset(x = size * 0.3f, y = -size * 0.32f), rotation = 18f) {}
        Shaped(
            b, s.tertiaryContainer.copy(alpha = 0.5f), size * 0.8f,
            // Nella card grande in basso a sinistra; in quelle piccole in basso, lontano dall'avatar.
            Modifier.align(if (large) Alignment.BottomStart else Alignment.BottomCenter).offset(x = if (large) -size * 0.28f else size * 0.9f, y = size * 0.4f),
            rotation = -24f,
        ) {}
    }
}

// MARK: - Account BCW

/**
 * L'account BCW, facoltativo: a cosa serve, e crearlo o accedere. Le funzioni girano attorno alla nuvola
 * in cima (`BCWOrbit`, iOS 4.1, richiesta dell'utente) e qui c'è la spiegazione di quella scelta; sugli
 * schermi larghi e alti tutte le funzioni in elenco. Chi è già dentro (schema dell'utente, iOS 4.1) vede
 * l'account in grande, "Rivedi impostazioni" (account e voci da sincronizzare, come in Impostazioni ›
 * Account) e l'uscita.
 */
@Composable
private fun BCWPage(onNext: () -> Unit, onBack: () -> Unit, signIn: Boolean, orbit: BCWOrbitState, roomy: Boolean, onPageHeight: (Dp) -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    // Arrivando da "Oppure accedi con un account BCW" il modulo è già aperto, e "Indietro" torna a Classeviva.
    val direct = rememberSaveable { signIn }
    var choice by rememberSaveable { mutableStateOf(if (signIn) "signIn" else "none") }
    var reviewing by remember { mutableStateOf(false) }
    // L'orbita si vede senza il modulo aperto.
    LaunchedEffect(choice) { orbit.hidden = choice != "none" }
    // Finché non si tocca nulla le funzioni si alternano da sole (non con le animazioni ridotte). L'attesa
    // riparte a ogni cambio, come la pillola dei puntini che si riempie.
    val cycles = choice == "none" && !orbit.userPicked && autoAdvanceAllowed && !model.isCloud && OnboardingDebug.bcwUser == null
    LaunchedEffect(orbit.selected, cycles) {
        if (!cycles) return@LaunchedEffect
        delay(BCWOrbitState.INTERVAL_MS)
        orbit.show(orbit.selected.next, forward = true, byUser = false)
    }
    val subtitle = "È facoltativo. Con un nome utente e una password ritrovi tutto su ogni dispositivo, anche nell'app per iPhone e iPad e sul web."
    // Nelle prove (solo build di prova) l'account BCW finto di `OnboardingDebug`.
    val previewUser = OnboardingDebug.bcwUser
    if (model.isCloud || previewUser != null) {
        val username = previewUser ?: model.cloudUser?.username ?: ""
        StepPage("Sei già dentro", "Account BCW", actions = { NextButton(onClick = onNext) }) {
            AccountHero(icon = "cloud", name = username, detail = com.bcw.classeviva.data.BCWServer.displayName, shape = "cookie9Sided")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { reviewing = true }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Icon("tune", size = 18.dp)
                    Text("Rivedi impostazioni", Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = {
                    ui.ask(ConfirmRequest(
                        "Vuoi uscire dall'account BCW $username?",
                        "Gli account Classeviva abbinati e i loro dati verranno rimossi da questo dispositivo. Restano nel tuo account BCW: li ritroverai accedendo di nuovo.",
                        DialogAction("Esci", destructive = true) { ui.scope.launch { model.cloudSignOut() } },
                    ))
                }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Icon("logout", size = 18.dp)
                    Text("Esci da BCW", Modifier.padding(start = 8.dp))
                }
            }
        }
        if (reviewing) CloudReviewSheet { reviewing = false }
        return
    }
    if (choice == "none") {
        StepPage("Crea un account BCW", subtitle, onNeededHeight = onPageHeight, actions = {
            PrimaryButton(onClick = { choice = "create" }, modifier = Modifier.fillMaxWidth().height(56.dp), textSize = 16) {
                Icon("userPlus", size = 20.dp)
                Text("Crea un account BCW", Modifier.padding(start = 8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { choice = "signIn" }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Ho già un account") }
                TextButton(onClick = onNext, modifier = Modifier.weight(1f).height(48.dp)) { Text("No, grazie") }
            }
        }) {
            if (roomy) BCWFeatureList(orbit, autoAdvance = cycles) else BCWFeatureCard(orbit, autoAdvance = cycles)
        }
        return
    }
    val create = choice == "create"
    // Con il modulo aperto, al posto della spiegazione, la pagina del sito (richiesta dell'utente).
    val more = StepLink("Scopri di più", external = true) { ui.openUrl(ACCOUNT_PAGE) }
    StepPage(if (create) "Crea un account BCW" else "Accedi con un account BCW", subtitle = null, link = more, actions = {
        TextButton(onClick = { if (direct) onBack() else choice = "none" }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Indietro") }
    }) {
        CloudForm(create, onToggleRegister = { choice = if (create) "signIn" else "create" }, compact = false, onDone = onNext, notes = false)
        LoginFooter(cloud = true, replay = false)
    }
}

/**
 * "Rivedi impostazioni" dell'introduzione (con l'account BCW): le sezioni "Account BCW" e "Da
 * sincronizzare" di Impostazioni › Account, in un foglio. Senza "Esci da BCW", che sta già nella pagina
 * sotto (iOS 4.1, richiesta dell'utente); uscendo dall'account BCW il foglio si chiude.
 */
@Composable
private fun CloudReviewSheet(onDismiss: () -> Unit) {
    val model = LocalModel.current
    val handle = rememberSheetHandle()
    LaunchedEffect(model.isCloud) { if (!model.isCloud) handle.close() }
    BCWSheet("Account BCW", onDismiss, handle, leading = { SheetCloseButton { handle.close() } }) {
        CloudSection(showsSignOut = false)
    }
}

// MARK: - Orario

/**
 * L'orario ricavato dalle lezioni già registrate: quando cominciano le ore (gli stessi campi del
 * foglio del generatore), poi un'anteprima della settimana e la scelta se applicarla. La bozza
 * resta qui, così sotto l'Orario non va in anteprima.
 */
@Composable
private fun TimetableSetupPage(settings: GenerationSettings, onSettings: (GenerationSettings) -> Unit, onDraft: (TimetableDraft?) -> Unit, onNext: () -> Unit) {
    val model = LocalModel.current
    val store = model.timetable
    val scope = rememberCoroutineScope()
    var generating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val events = store.timetable.entries.size
    val intro = if (events > 0) "Hai già un orario con ${plural(events, "1 evento", "# eventi")}. Puoi ricavarne un altro" else "BCW può ricavarlo"
    StepPage(
        "Crea il tuo orario",
        "$intro dalle lezioni già registrate su Classeviva: indica quando comincia la prima ora e quanto dura. Prima di applicarlo vedrai un'anteprima.",
        actions = {
            // Build del Play Store senza BCW+: il lucchetto al posto della bacchetta, e il tocco apre la
            // schermata dell'acquisto (dopo il pagamento il pulsante torna quello di sempre, come iOS 4.1).
            val locked = !PlusStore.isUnlocked
            PrimaryButton(onClick = {
                if (locked) {
                    PlusStore.presentPaywall()
                    return@PrimaryButton
                }
                scope.launch {
                    generating = true
                    error = null
                    try {
                        onDraft(makeTimetableDraft(model, settings))
                    } catch (e: Exception) {
                        error = e.message
                    } finally {
                        generating = false
                    }
                }
            }, enabled = !generating, modifier = Modifier.fillMaxWidth().height(56.dp), textSize = 16) {
                if (generating) LoadingIndicator(Modifier.size(28.dp), color = LocalContentColor.current) else Icon(if (locked) "lock" else "wand", size = 20.dp)
                Text("Crea l'anteprima", Modifier.padding(start = 8.dp))
            }
            TextButton(onClick = onNext, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Lo farò dopo") }
        },
    ) {
        GenerationFields(settings, onSettings)
        arrivingModel()?.let { if (!model.smart.canWrite) ListFooter("$it si sta ancora scaricando: per ora l'orario lo ricava BCW con le regole.") }
        error?.let { ErrorBox(it) }
    }
}

@Composable
private fun TimetablePreviewPage(draft: TimetableDraft, onDraft: (TimetableDraft?) -> Unit, onNext: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val store = model.timetable
    val haptics = LocalHapticFeedback.current
    val lessons = draft.entries.count { !it.isBreak }
    fun apply(replacing: Boolean) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        // Con ore fuori dalle mezz'ore l'orario passa da sé all'allineamento libero.
        store.applyEntries(draft.entries, draft.settings, replacing)
        onDraft(null)
        onNext()
    }
    StepPage(
        "Ecco la tua settimana",
        "${plural(lessons, "1 lezione ricavata", "# lezioni ricavate")} da ${plural(draft.analyzedDays, "1 giorno", "# giorni")} di registro. ${draft.modelNote?.let { "$it " }.orEmpty()}Controlla che torni: potrai cambiarla quando vuoi nella scheda Orario.",
        actions = {
            NextButton("Applica l'orario") {
                if (store.isEmpty) apply(true)
                else ui.ask(ConfirmRequest(
                    title = "Hai già un orario",
                    message = "Sostituendolo, eventi, note, file e verifiche segnate a mano dell'orario attuale verranno eliminati.",
                    confirm = DialogAction("Sostituisci l'orario attuale", destructive = true) { apply(true) },
                    extra = listOf(DialogAction("Aggiungi solo dove è libero") { apply(false) }),
                ))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onDraft(null) }, modifier = Modifier.weight(1f).height(48.dp)) { Text("Cambia le ore") }
                TextButton(onClick = onNext, modifier = Modifier.weight(1f).height(48.dp)) { Text("Non ora") }
            }
        },
    ) {
        DraftWeekGlance(draft.entries)
    }
}

// MARK: - Fine

@Composable
private fun DonePage(onFinish: (Offset?) -> Unit) {
    val model = LocalModel.current
    val signedIn = model.phase == Phase.signedIn
    val firstName = model.displayName.split(" ").firstOrNull().orEmpty()
    val arriving = arrivingModel()?.let { " $it si sta ancora scaricando: quando è pronto si accende da solo." }.orEmpty()
    CenterPage(
        // Niente nome con un account genitore: sulla tessera c'è quello dello studente (iOS 4.1).
        if (signedIn && !model.isDemo && !model.isParentAccount && firstName.isNotEmpty()) "Tutto pronto, $firstName!" else "Tutto pronto!",
        if (signedIn) "BCW è fatta su misura per te. Puoi rivedere questa introduzione quando vuoi, in Impostazioni › Generale.$arriving"
        else "Manca solo l'accesso a Classeviva: lo trovi nella prossima schermata.$arriving",
    ) { center ->
        NextButton(if (signedIn) "Apri BCW" else "Vai all'accesso") { onFinish(center()) }
    }
}
