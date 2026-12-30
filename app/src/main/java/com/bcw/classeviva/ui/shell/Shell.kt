package com.bcw.classeviva.ui.shell

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker1D
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.OpenedLink
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.nav.Tab
import com.bcw.classeviva.ui.screens.settings.SettingsPane
import com.bcw.classeviva.ui.screens.PageContent
import com.bcw.classeviva.ui.theme.Theme

/** Schede visibili: l'Orario si può nascondere (Impostazioni › Orario). */
fun visibleTabs(showsTimetable: Boolean) = Tab.entries.filter { showsTimetable || it != Tab.timetable }

/** La shell dell'app: le quattro schede con la barra flottante (telefoni) o laterale (tablet). */
@Composable
fun MainShell() {
    val model = LocalModel.current
    val nav = LocalNavigator.current
    val ui = LocalUi.current
    val shell = remember { ShellState() }
    val tabs = visibleTabs(model.preferences.showsTimetableTab)

    // Se la scheda Orario viene nascosta mentre è aperta si passa alla Dashboard.
    LaunchedEffect(tabs) { if (nav.tab !in tabs) nav.select(Tab.dashboard) }
    // Collegamenti dai widget, dalle notifiche e tra le schede: qui la scheda, il giorno lo sceglie la
    // scheda stessa (e poi cancella il collegamento). Con la scheda Orario nascosta l'orario di un giorno
    // apre la Dashboard su quel giorno.
    LaunchedEffect(model.openedLink) {
        val link = model.openedLink ?: return@LaunchedEffect
        val tab = Tab.entries.firstOrNull { it.name == link.tab }
        when {
            link.tab == OpenedLink.MODEL -> {
                nav.show(Tab.you, listOf(Page.Settings, Page.SettingsPane(SettingsPane.smart.name), Page.SmartModel))
                model.openedLink = null
            }
            tab == null -> model.openedLink = null
            tab == Tab.timetable && Tab.timetable !in tabs -> model.openedLink = OpenedLink("dashboard", link.day)
            else -> {
                nav.show(tab)
                // Voti e Tu non hanno un giorno da aprire; senza BCW+ la scheda Orario mostra l'invito
                // all'acquisto, e il giorno non deve restare in attesa fino all'acquisto.
                if (tab == Tab.grades || tab == Tab.you || (tab == Tab.timetable && !com.bcw.classeviva.data.PlusStore.isUnlocked)) model.openedLink = null
            }
        }
    }

    // Gesto "indietro" predittivo, come tra due attività di Android (`PredictiveBack`). Con una pagina
    // sotto nella pila della scheda il gesto lo disegna `TabStack`: la pagina in vista diventa una
    // scheda e sotto c'è la pagina vera, con il suo stato. Senza una pagina sotto (ricerca, ritorno
    // alla Dashboard) diventa una scheda tutto il contenuto, e al rilascio si esegue l'azione del tasto
    // indietro mentre la scheda torna a tutto schermo. Il tasto indietro e i gesti delle versioni di
    // Android senza il gesto predittivo non mandano avanzamenti: la pagina si chiude con la sua
    // animazione normale (`PageMotion`).
    val backScope = rememberCoroutineScope()
    val reducedMotion = Theme.reducedMotion
    val view = LocalView.current
    val density = LocalDensity.current
    val backEnabled = nav.searching || nav.canPop || nav.tab != Tab.dashboard
    fun goBack() {
        when {
            nav.searching -> nav.searching = false
            nav.canPop -> nav.pop()
            else -> nav.select(Tab.dashboard)
        }
    }
    PredictiveBackHandler(enabled = backEnabled) { events ->
        // Modo scelto all'inizio del gesto: resta lo stesso anche se il ritorno cambia la pila.
        val peek = !nav.searching && nav.canPop
        var gesture: BackGesture? = null
        val speed = VelocityTracker1D(isDataDifferential = false)
        try {
            events.collect { event ->
                val g = gesture ?: BackGesture(peek, event.touchY, screenCorner(view, density), event.swipeEdge == BackEventCompat.EDGE_RIGHT).also {
                    gesture = it
                    shell.backGesture = it
                }
                g.progress = event.progress
                g.touchY = event.touchY
                speed.addDataPoint(SystemClock.uptimeMillis(), PredictiveBack.eased(event.progress))
            }
            // Gesto completato: si esegue l'azione di ritorno e parte subito il rilascio (`release`),
            // che disegna chi disegna il gesto (la pila della scheda o la shell).
            val g = gesture
            g?.committed = true
            goBack()
            if (g != null) backScope.launch {
                val fling = if (reducedMotion) null else launch {
                    val velocity = PredictiveBack.flingVelocity(speed.calculateVelocity(), g.progress)
                    animate(PredictiveBack.FLING_REST, PredictiveBack.FLING_REST, velocity, PredictiveBack.FlingSpring) { v, _ ->
                        g.fling = (v / PredictiveBack.FLING_REST).coerceAtMost(1f)
                    }
                }
                try {
                    animate(0f, 1f, animationSpec = tween(if (reducedMotion) PageMotion.REDUCED else PredictiveBack.COMMIT, easing = LinearEasing)) { v, _ -> g.release = v }
                } finally {
                    fling?.cancel()
                    g.release = 1f
                    g.fling = 1f
                    if (shell.backGesture === g) shell.backGesture = null
                }
            }
        } catch (cancelled: CancellationException) {
            // Gesto annullato: il gesto torna a zero (da Android 14 il sistema lo porta già quasi a
            // zero prima di annullarlo), poi la pagina resta com'era.
            val g = gesture
            if (g != null) backScope.launch {
                try {
                    val from = g.progress
                    val fromY = g.touchY
                    animate(1f, 0f, animationSpec = tween(PredictiveBack.CANCEL, easing = FastOutSlowInEasing)) { v, _ ->
                        g.progress = from * v
                        g.touchY = g.startY + (fromY - g.startY) * v
                    }
                } finally {
                    if (shell.backGesture === g) shell.backGesture = null
                }
            }
        }
    }
    val backdrop = PredictiveBack.backdrop
    val surface = Theme.scheme.surface
    // Il contenuto intero come scheda (gesto senza una pagina sotto). Letto nel disegno.
    val backModifier = Modifier.graphicsLayer {
        val g = shell.backGesture?.takeIf { !it.peek } ?: return@graphicsLayer
        val release = if (g.committed) PageMotion.Emphasized.transform(g.release) else 0f
        if (reducedMotion) {
            alpha = lerp(1f - 0.25f * g.progress, 1f, release)
            return@graphicsLayer
        }
        val s = PredictiveBack.scale(g.progress)
        val margin = PredictiveBack.MARGIN.toPx()
        val x = PredictiveBack.shiftX(size.width, g.progress, g.fromRight, margin)
        val y = PredictiveBack.shiftY(size.height, s, g.touchY - g.startY, margin)
        card(lerp(s, 1f, release) * g.fling, lerp(x, 0f, release), lerp(y, 0f, release), lerp(PredictiveBack.corner(g.corner, g.progress), 0f, release))
    }
    // Dietro la scheda lo sfondo scuro del gesto.
    val backBackdrop = Modifier.drawBehind {
        val g = shell.backGesture
        drawRect(if (g != null && !g.peek && !reducedMotion) backdrop else surface)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Theme.scheme.surface)) {
        val wide = maxWidth >= 600.dp
        shell.wide = wide
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // La pillola sta sempre sopra l'area di sistema (barra gesture o tasti), con un piccolo margine.
        val barBottom = maxOf(14.dp, navInset + 6.dp)
        shell.bottomSpace = if (wide || shell.hidesBar) navInset else maxOf(64.dp + navInset, barBottom + 64.dp)
        CompositionLocalProvider(LocalShell provides shell) {
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxHeight()) {
                        NavigationRail(containerColor = Theme.scheme.surface, modifier = Modifier.fillMaxHeight()) {
                            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
                            for (tab in tabs) {
                                val selected = nav.tab == tab
                                NavigationRailItem(
                                    selected = selected, onClick = { nav.select(tab) },
                                    icon = { TabIcon(tab, selected) },
                                    label = { Text(tab.title) },
                                )
                            }
                        }
                        // Con il menu del pulsante + aperto anche la barra laterale si vela (come la pagina).
                        MenuVeil(shell.veil != null, { shell.veil?.invoke() }, Modifier.matchParentSize())
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().then(backBackdrop)) {
                        Box(Modifier.fillMaxSize().then(backModifier)) { TabsContent() }
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().then(backBackdrop)) {
                    TabsContent(foreground = Modifier.fillMaxSize().then(backModifier))
                    AnimatedVisibility(
                        visible = !shell.hidesBar,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = barBottom),
                        enter = slideInVertically(Theme.motion.defaultSpatialSpec()) { it * 2 } + fadeIn(),
                        exit = slideOutVertically(Theme.motion.fastSpatialSpec()) { it * 2 } + fadeOut(),
                    ) {
                        Box {
                            FloatingNavBar(tabs, nav.tab, onSelect = { nav.select(it) }, onLongPressYou = { ui.accountSwitcher = true })
                            // Con il menu del pulsante + aperto anche la barra si vela; un tocco chiude il menu.
                            MenuVeil(shell.veil != null, { shell.veil?.invoke() }, Modifier.matchParentSize(), RoundedCornerShape(28.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: Tab, selected: Boolean) {
    val model = LocalModel.current
    val badge = if (tab == Tab.you) model.unreadNoticesCount + model.unreadNotesCount else 0
    if (badge > 0) {
        BadgedBox(badge = { Badge { Text(badge.toString()) } }) { Icon(if (selected) tab.iconSelected else tab.icon) }
    } else Icon(if (selected) tab.iconSelected else tab.icon)
}

/** Contenuto delle schede: dissolvenza tra le schede, passaggi delle app di sistema tra le pagine di una scheda. */
@Composable
private fun TabsContent(foreground: Modifier = Modifier) {
    val nav = LocalNavigator.current
    val holder = rememberSaveableStateHolder()
    val reduced = Theme.reducedMotion
    Box(Modifier.fillMaxSize()) {
        // Le schede già aperte restano composte: tornarci è immediato, senza ricostruire liste,
        // grafici e caricamenti (con `AnimatedContent` ogni passaggio rifaceva la scheda da zero ed
        // era lento, soprattutto nella build debug). Quella non in vista non si misura, non si
        // disegna e non riceve tocchi. Il passaggio è la dissolvenza di M3 (fade through) con le
        // stesse durate di `Transitions.fadeThrough`.
        val visited = remember { mutableStateListOf(nav.tab) }
        if (nav.tab !in visited) visited += nav.tab
        // Dopo l'apertura le altre schede si preparano da nascoste, una alla volta: anche la prima
        // visita è immediata, e il lavoro non pesa sull'avvio.
        val showsTimetable = LocalModel.current.preferences.showsTimetableTab
        LaunchedEffect(Unit) {
            delay(1_200)
            for (t in visibleTabs(showsTimetable)) {
                if (t in visited) continue
                visited += t
                delay(400)
            }
        }
        val transition = updateTransition(nav.tab, label = "tabs")
        Box(Modifier.fillMaxSize().then(foreground)) {
            for (tab in visited) key(tab) {
                val alphaState = transition.animateFloat(
                    transitionSpec = {
                        when {
                            targetState == tab -> if (reduced) tween(150) else tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)
                            else -> if (reduced) tween(100) else tween(90, easing = FastOutSlowInEasing)
                        }
                    },
                    label = "alpha",
                ) { if (it == tab) 1f else 0f }
                val alpha by alphaState
                val scale by transition.animateFloat(
                    transitionSpec = {
                        if (targetState == tab && !reduced) tween(210, delayMillis = 90, easing = LinearOutSlowInEasing) else snap(delayMillis = 100)
                    },
                    label = "scale",
                ) { if (it == tab || reduced) 1f else 0.94f }
                val active = tab == nav.tab
                val activeState = rememberUpdatedState(active)
                // Una scheda si posiziona finché è quella aperta o si vede ancora (sta sfumando). Prima
                // contava `transition.isRunning`, che però diventa vero solo al fotogramma dopo il
                // cambio (e torna falso a ogni cambio di bersaglio): nel primo fotogramma la scheda di
                // prima non veniva posizionata, quella nuova era ancora trasparente e lo schermo restava
                // vuoto per 1-4 fotogrammi, poi la scheda di prima ricompariva e sfumava (il
                // "flickering"). Con `derivedStateOf` il posizionamento cambia solo quando la scheda
                // compare o sparisce, non a ogni fotogramma della dissolvenza.
                val shown by remember { derivedStateOf { activeState.value || alphaState.value > 0f } }
                Box(
                    Modifier.fillMaxSize().zIndex(if (active) 1f else 0f)
                        // Sempre la stessa catena di modificatori: nascosta, la scheda è misurata
                        // (Compose la rimisura solo se cambia qualcosa) ma non posizionata, quindi né
                        // disegnata né toccabile; tornandoci cambia solo il posizionamento.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(constraints.maxWidth, constraints.maxHeight) { if (shown) placeable.place(0, 0) }
                        }
                        .graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
                        // Le schede nascoste non esistono per TalkBack e per chi legge lo schermo.
                        .then(if (active) Modifier else Modifier.clearAndSetSemantics { }),
                ) {
                    TabStack(tab, holder, reduced)
                }
            }
        }
    }
}

/** Una pagina nella pila di una scheda (posizione e pagina). */
private data class StackEntry(val index: Int, val page: Page)

private fun pageKey(tab: Tab, index: Int, page: Page) = "${tab.name}/$index/$page"

/** Che cosa fanno le due pagine di una scheda (vedi [StackScene]). */
private enum class StackMode { Idle, Push, Pop, Gesture, Commit }

/**
 * Le pagine composte di una scheda e il passaggio in corso. [current] è la pagina in cima alla pila;
 * [other] è quella di prima che esce andando avanti, quella che si chiude tornando indietro (anche al
 * rilascio del gesto) o quella sotto durante il gesto. Sopra c'è sempre la pagina più in alto nella
 * pila, quindi l'ordine di disegno non cambia mai. [time] è il tempo lineare (0..1) di un passaggio
 * con un tocco o con il tasto indietro; quello del gesto è nel [BackGesture]. Le curve le applica il
 * disegno, che legge tutto senza ricomporre.
 */
@Stable
private class StackScene(initial: StackEntry) {
    var current by mutableStateOf(initial)
    var other by mutableStateOf<StackEntry?>(null)
    var mode by mutableStateOf(StackMode.Idle)
    var gesture by mutableStateOf<BackGesture?>(null)
    var reduced by mutableStateOf(false)
    val time = Animatable(0f)

    fun settle() {
        other = null
        mode = StackMode.Idle
        gesture = null
    }

    /** Le schede del gesto e lo sfondo scuro intorno. */
    val cards: Boolean get() = !reduced && (mode == StackMode.Gesture || mode == StackMode.Commit)

    /**
     * Posizione e opacità di una delle due pagine in questo fotogramma. Il ruolo della pagina si
     * calcola qui e non nella composizione: nel fotogramma in cui il passaggio parte la pila non si è
     * ancora ricomposta, e con il ruolo vecchio la pagina di prima diventava trasparente (un
     * fotogramma vuoto).
     */
    fun place(layer: GraphicsLayerScope, entry: StackEntry) = with(layer) {
        val isCurrent = entry == current
        val w = size.width
        val t = time.value
        when (mode) {
            StackMode.Idle -> Unit
            // Avanti: la pagina nuova (sopra) entra da destra e compare; quella di prima scivola a sinistra.
            StackMode.Push -> when {
                reduced -> if (isCurrent) alpha = t
                isCurrent -> {
                    translationX = PageMotion.SHIFT * w * (1f - PageMotion.Emphasized.transform(t))
                    alpha = PageMotion.fade(t * PageMotion.DURATION, PageMotion.ENTER_FADE_DELAY)
                }
                else -> translationX = -PageMotion.SHIFT * w * PageMotion.Emphasized.transform(t)
            }
            // Indietro: quella che si chiude (sopra) scivola a destra e sparisce; quella sotto rientra da sinistra.
            StackMode.Pop -> when {
                reduced -> if (!isCurrent) alpha = 1f - t
                isCurrent -> translationX = -PageMotion.SHIFT * w * (1f - PageMotion.Emphasized.transform(t))
                else -> {
                    translationX = PageMotion.SHIFT * w * PageMotion.Emphasized.transform(t)
                    alpha = 1f - PageMotion.fade(t * PageMotion.DURATION, PageMotion.EXIT_FADE_DELAY)
                }
            }
            // Gesto, annullamento e rilascio. Durante il gesto la scheda che si chiude è la pagina in
            // cima; dopo il rilascio la pila è già tornata indietro e la scheda è l'altra. Il rilascio
            // si anima da `BackGesture.release`, che parte subito: anche nei fotogrammi prima che la
            // pila si ricomponga la scheda si muove già.
            StackMode.Gesture, StackMode.Commit -> {
                val g = gesture ?: return@with
                val closing = (mode == StackMode.Gesture) == isCurrent
                val r = if (g.committed) g.release else 0f
                if (reduced) {
                    if (closing) alpha = (1f - (1f - PredictiveBack.REDUCED_ALPHA) * g.progress) * (1f - r)
                    return@with
                }
                val e = PageMotion.Emphasized.transform(r)
                val s = PredictiveBack.scale(g.progress)
                val margin = PredictiveBack.MARGIN.toPx()
                val x = PredictiveBack.shiftX(w, g.progress, g.fromRight, margin)
                val y = lerp(PredictiveBack.shiftY(size.height, s, g.touchY - g.startY, margin), 0f, e)
                val corner = PredictiveBack.corner(g.corner, g.progress)
                val least = PredictiveBack.BELOW_SHIFT.toPx()
                if (closing) {
                    // Scivola a destra di 96 dp da dov'era il suo lato sinistro, e sparisce.
                    card(lerp(s, 1f, e) * g.fling, lerp(x, w * (1f - s) / 2f + x + least, e), y, corner, alpha = (1f - PredictiveBack.CLOSING_FADE * r).coerceAtLeast(0f))
                } else {
                    // Cresce fino a tutto schermo.
                    val below = PredictiveBack.belowScale(size.height, g.corner)
                    card(lerp(s * below, 1f, e) * g.fling, lerp(-PredictiveBack.belowShift(w, below, least), 0f, e), y, lerp(corner, 0f, e))
                }
            }
        }
    }

    /** Velo sulla pagina sotto durante il gesto (solo nel tema chiaro). */
    fun scrim(entry: StackEntry, dark: Boolean): Float {
        if (dark || reduced || (mode != StackMode.Gesture && mode != StackMode.Commit)) return 0f
        val g = gesture ?: return 0f
        val below = (mode == StackMode.Gesture) != (entry == current)
        return if (below) PredictiveBack.SCRIM_LIGHT * (1f - (if (g.committed) g.release else 0f)) else 0f
    }
}

/**
 * Una pagina come scheda: scala e spostamento (px) intorno al centro, angoli di [corner] px sullo schermo
 * (il raggio si dà prima della scala, quindi va diviso per la scala).
 */
private fun GraphicsLayerScope.card(scale: Float, x: Float, y: Float, corner: Float, alpha: Float = 1f) {
    scaleX = scale
    scaleY = scale
    translationX = x
    translationY = y
    this.alpha = alpha
    if (corner >= 0.5f && scale > 0f) {
        shape = RoundedCornerShape(corner / scale)
        clip = true
    }
}

/** Raggio degli angoli dello schermo in px (Android 12 e successivi), altrimenti [PredictiveBack.CORNER]. */
private fun screenCorner(view: View, density: Density): Float {
    val radius = if (Build.VERSION.SDK_INT >= 31) view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0 else 0
    return if (radius > 0) radius.toFloat() else with(density) { PredictiveBack.CORNER.toPx() }
}

/** Le pagine che non sono in cima non ricevono tocchi (quella che si chiude resta sopra per qualche fotogramma). */
private val BlockTouches = Modifier.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

/**
 * Le pagine di una scheda, con i passaggi delle app di sistema di Android ([PageMotion]) e il gesto
 * indietro predittivo ([PredictiveBack]). Durante il gesto la pagina sotto è quella vera, con il suo
 * stato; al rilascio la stessa pagina cresce fino a tutto schermo, senza copie né ricomposizioni.
 */
@Composable
private fun TabStack(tab: Tab, holder: androidx.compose.runtime.saveable.SaveableStateHolder, reduced: Boolean) {
    val nav = LocalNavigator.current
    val shell = LocalShell.current
    val stack = nav.stack(tab)
    val top = StackEntry(stack.size - 1, stack.last())
    val scene = remember { StackScene(top) }
    // La pila cambiata mentre la scheda non era in vista (un collegamento verso un'altra scheda la
    // riporta alla pagina principale) cambia senza transizione: la scheda compare già sulla pagina.
    // `wasShown` è quello della composizione precedente (non uno stato: non fa ricomporre); `shown` va
    // letto qui, così la pila si ricompone quando la scheda compare o sparisce.
    val shown = nav.tab == tab
    val wasShown = remember { BooleanArray(1) }
    val instant = !wasShown[0]
    SideEffect { wasShown[0] = shown }

    // Le pagine tolte dalla pila non tengono il loro stato: riaperte, ripartono dall'inizio.
    val kept = remember { arrayOf(stack) }
    LaunchedEffect(stack) {
        val old = kept[0]
        for (i in old.indices) if (i >= stack.size || stack[i] != old[i]) holder.removeState(pageKey(tab, i, old[i]))
        kept[0] = stack
    }

    // Il gesto su questa scheda, finché il dito è sullo schermo o torna indietro annullato.
    val gesture = shell.backGesture?.takeIf { it.peek && !it.committed && shown }
    LaunchedEffect(top, gesture) {
        val g = scene.gesture
        when {
            // Rilascio del gesto: la pila è tornata alla pagina che stava sotto. Il tempo lo dà il gesto.
            scene.mode == StackMode.Gesture && g != null && g.committed && top == scene.other -> {
                scene.other = scene.current
                scene.current = top
                scene.mode = StackMode.Commit
                // Sparita la scheda che si chiude, la pagina sotto riceve già i tocchi.
                val closed = if (scene.reduced) 1f else 1f / PredictiveBack.CLOSING_FADE
                snapshotFlow { g.release }.first { it >= closed }
                scene.other = null
                snapshotFlow { g.release }.first { it >= 1f }
                scene.settle()
            }
            // Inizio del gesto sulla pagina in vista: sotto si compone la pagina precedente.
            gesture != null && scene.gesture !== gesture && stack.size >= 2 -> {
                scene.settle()
                scene.current = top
                scene.other = StackEntry(stack.size - 2, stack[stack.size - 2])
                scene.reduced = reduced
                scene.gesture = gesture
                scene.mode = StackMode.Gesture
            }
            // Gesto annullato e tornato a zero: resta la pagina in vista.
            scene.mode == StackMode.Gesture && gesture == null && top == scene.current -> scene.settle()
            top == scene.current -> Unit
            instant -> {
                scene.settle()
                scene.current = top
            }
            // Avanti o indietro con un tocco o con il tasto indietro.
            else -> {
                val forward = top.index >= scene.current.index
                scene.settle()
                scene.other = scene.current
                scene.current = top
                scene.reduced = reduced
                scene.mode = if (forward) StackMode.Push else StackMode.Pop
                scene.time.snapTo(0f)
                val duration = if (reduced) PageMotion.REDUCED else PageMotion.DURATION
                // Tornando indietro, sparita la pagina che si chiude non serve più tenerla sopra.
                val closed = if (forward || reduced) 2f else (PageMotion.EXIT_FADE_DELAY + PageMotion.FADE).toFloat() / PageMotion.DURATION
                scene.time.animateTo(1f, tween(duration, easing = LinearEasing)) {
                    if (value >= closed && scene.other != null) scene.other = null
                }
                scene.settle()
            }
        }
    }

    val backdrop = PredictiveBack.backdrop
    val surface = Theme.scheme.surface
    val scrimColor = Theme.scheme.scrim
    val dark = Theme.isDark
    val current = scene.current
    val entries = listOfNotNull(scene.other?.takeIf { it != current }, current).sortedWith(compareBy({ it.index }, { it == current }))
    Box(Modifier.fillMaxSize().drawBehind { drawRect(if (scene.cards) backdrop else surface) }) {
        for (entry in entries) key(entry.index, entry.page) {
            val isCurrent = entry == current
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { scene.place(this, entry) }
                    .drawWithContent {
                        drawContent()
                        val veil = scene.scrim(entry, dark)
                        if (veil > 0f) drawRect(scrimColor, alpha = veil)
                    }
                    // Le pagine che escono o stanno sotto non esistono per TalkBack e non si toccano.
                    .then(if (isCurrent) Modifier else BlockTouches.clearAndSetSemantics { }),
            ) {
                holder.SaveableStateProvider(pageKey(tab, entry.index, entry.page)) {
                    CompositionLocalProvider(LocalPageContext provides PageContext(tab, shown && entry.index == stack.size - 1, entry.index == 0)) {
                        PageContent(entry.page)
                    }
                }
            }
        }
    }
}

/**
 * Barra di navigazione flottante (come l'app iOS e il web): una pillola di 56 dp con i nomi delle
 * schede; quella aperta è piena nel primario con l'icona.
 *
 * Cambiando scheda tutto segue una molla sola per scheda (`expansion`: 0 = solo il nome, 1 = icona,
 * margini più larghi e pillola). L'icona e i margini crescono e calano con continuità, quindi i
 * nomi scorrono al loro posto senza salti; la pillola è la media delle schede pesata con le stesse
 * molle (la scheda di prima pesa 1 - p, quella nuova p) e arriva esatta sulla scheda nuova anche
 * se la molla va un po' oltre. Il colore chiaro del testo c'è solo dove passa la pillola: i nomi
 * sono disegnati due volte, scuri fuori dalla pillola e chiari dentro.
 * Prima le schede saltavano alla disposizione nuova e poi scivolavano indietro (FLIP): per qualche
 * fotogramma il nome della scheda nuova finiva sopra quello accanto ("OrarioVoti"), l'icona della
 * scheda di prima spariva di colpo e il nome nuovo diventava chiaro prima che arrivasse la pillola.
 */
@Composable
fun FloatingNavBar(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit, onLongPressYou: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val model = LocalModel.current
    val reduced = Theme.reducedMotion
    val spring = Theme.motion.defaultSpatialSpec<Float>()
    val expansion = remember(tabs) { tabs.associateWith { Animatable(if (it == selected) 1f else 0f) } }
    LaunchedEffect(selected, expansion, reduced) {
        for ((tab, value) in expansion) launch {
            val target = if (tab == selected) 1f else 0f
            if (reduced) value.snapTo(target) else value.animateTo(target, spring)
        }
    }
    // Posizione e larghezza di ogni scheda nella fila, misurate a ogni disposizione: la pillola e i
    // ritagli si disegnano dopo, nello stesso fotogramma.
    val bounds = remember { mutableStateMapOf<Tab, Pair<Float, Float>>() }
    val interactions = remember(tabs) { tabs.associateWith { MutableInteractionSource() } }
    val pillShape = RoundedCornerShape(22.dp)
    val primary = Theme.scheme.primary
    fun DrawScope.pill(): Path? {
        var weight = 0f
        var x = 0f
        var w = 0f
        for ((tab, value) in expansion) {
            val e = value.value
            val (bx, bw) = bounds[tab] ?: continue
            weight += e
            x += e * bx
            w += e * bw
        }
        if (weight < 0.001f) return null
        val outline = pillShape.createOutline(Size(w / weight, size.height), layoutDirection, this)
        return Path().apply {
            addOutline(outline)
            translate(Offset(x / weight, 0f))
        }
    }
    Surface(
        shape = RoundedCornerShape(28.dp), color = Theme.scheme.surfaceContainerHigh,
        modifier = Modifier.height(56.dp).shadow(8.dp, RoundedCornerShape(28.dp), ambientColor = Theme.colors.shadow, spotColor = Theme.colors.shadow),
    ) {
        Box(Modifier.padding(6.dp).drawBehind { pill()?.let { drawPath(it, primary) } }) {
            // Nomi scuri, fuori dalla pillola: questa fila riceve i tocchi e c'è per TalkBack.
            NavBarRow(
                tabs, selected, expansion, interactions, model, Theme.scheme.onSurfaceVariant,
                Modifier.drawWithContent { val p = pill(); if (p == null) drawContent() else clipPath(p, ClipOp.Difference) { this@drawWithContent.drawContent() } },
                onPlaced = { tab, x, w -> bounds[tab] = x to w },
                onClick = { tab -> haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(tab) },
                onLongPressYou = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPressYou() },
            )
            // Gli stessi nomi, chiari, solo dentro la pillola.
            NavBarRow(
                tabs, selected, expansion, interactions, model, Theme.scheme.onPrimary,
                Modifier.clearAndSetSemantics { }.drawWithContent { val p = pill() ?: return@drawWithContent; clipPath(p) { this@drawWithContent.drawContent() } },
            )
        }
    }
}

/** Una fila di schede della barra flottante; senza `onClick` è solo disegnata (il testo chiaro). */
@Composable
private fun NavBarRow(
    tabs: List<Tab>, selected: Tab, expansion: Map<Tab, Animatable<Float, AnimationVector1D>>,
    interactions: Map<Tab, MutableInteractionSource>, model: com.bcw.classeviva.data.AppModel, color: Color, modifier: Modifier,
    onPlaced: ((Tab, Float, Float) -> Unit)? = null, onClick: ((Tab) -> Unit)? = null, onLongPressYou: (() -> Unit)? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (tab in tabs) {
            val interaction = interactions.getValue(tab)
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) 0.95f else 1f, Theme.motion.fastSpatialSpec(), label = "press")
            val value = expansion.getValue(tab)
            // Per la disposizione la molla resta tra 0 e 1; il peso si legge a ogni fotogramma.
            val e = value.value.coerceIn(0f, 1f)
            // Il peso del carattere segue la scheda in cinque passi (550 → 650): famiglie già in cache.
            val weight = 550 + (e * 4).roundToInt() * 25
            val badge = if (tab == Tab.you) model.unreadNoticesCount + model.unreadNotesCount else 0
            Row(
                Modifier
                    .then(if (onPlaced != null) Modifier.onPlaced { c -> onPlaced(tab, c.positionInParent().x, c.size.width.toFloat()) } else Modifier)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .height(44.dp).clip(RoundedCornerShape(22.dp))
                    .then(
                        if (onClick != null) Modifier.combinedClickable(
                            interactionSource = interaction, indication = if (tab == selected) null else androidx.compose.material3.ripple(),
                            onLongClick = if (tab == Tab.you) onLongPressYou else null, onClick = { onClick(tab) },
                        ) else Modifier,
                    )
                    .padding(horizontal = 13.dp + 3.dp * e),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Spazio dell'icona (20 dp più 6 di distanza dal nome), che cresce con la scheda.
                if (e > 0f) {
                    Box(Modifier.width(26.dp * e), contentAlignment = Alignment.CenterStart) {
                        Icon(tab.iconSelected, size = 20.dp, tint = color, modifier = Modifier.requiredSize(20.dp).graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = e
                            scaleY = e
                            alpha = e
                        })
                    }
                }
                Text(tab.title, style = Theme.type.style(14, weight), color = color, maxLines = 1, softWrap = false)
                if (badge > 0) Badge(containerColor = Theme.scheme.error, modifier = Modifier.padding(start = 6.dp)) { Text(badge.toString()) }
            }
        }
    }
}

/** La pagina nasconde la barra di navigazione finché è in vista (ricerca, modifica dell'orario). */
@Composable
fun HidesNavigationBar(active: Boolean = true) {
    val shell = LocalShell.current
    DisposableEffect(active) {
        if (active) shell.barHiders += 1
        onDispose { if (active) shell.barHiders -= 1 }
    }
}
