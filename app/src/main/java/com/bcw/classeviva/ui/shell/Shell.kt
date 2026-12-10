package com.bcw.classeviva.ui.shell

import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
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
import androidx.compose.foundation.shape.CircleShape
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

    // Gesto "indietro" predittivo. Con una pagina sotto (si torna indietro nella pila della scheda) il
    // dito fa avanzare la transizione vera tra le due pagine (`TabStack`, `ShellState.backPeek`): la
    // pagina sotto è quella vera, con il suo stato, e al rilascio la transizione continua da dove è
    // arrivata. Prima sotto c'era una copia della pagina, con una velatura: al rilascio la copia
    // spariva mentre la pagina vera rientrava con la dissolvenza, e la pagina sotto si vedeva sparire
    // e ricomparire. Senza una pagina sotto (ricerca, ritorno alla Dashboard) il contenuto si
    // rimpicciolisce e si schiarisce e al rilascio si esegue l'azione del tasto indietro.
    val backProgress = remember { Animatable(0f) }
    val backScope = rememberCoroutineScope()
    val backSpec = Theme.motion.defaultSpatialSpec<Float>()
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
        try {
            events.collect { event ->
                // Specifiche di Android (predictive back, "full screen surface"): il progresso non si
                // usa lineare ma con una curva decelerata (0,0,0,1), così il gesto si vede subito.
                val e = 1f - (1f - event.progress) * (1f - event.progress)
                if (peek) shell.backPeek = e else backProgress.snapTo(event.progress)
            }
            // Gesto completato: si esegue l'azione di ritorno; la transizione continua da dove è.
            goBack()
            shell.backPeek = null
            backScope.launch { backProgress.animateTo(0f, backSpec) }
        } catch (cancelled: CancellationException) {
            // Gesto annullato: tutto torna al suo posto.
            shell.backPeek = null
            backScope.launch { backProgress.animateTo(0f, backSpec) }
        }
    }
    // La molla di ritorno può superare zero: il progresso va limitato a 0..1.
    val p = backProgress.value.coerceIn(0f, 1f)
    val backModifier = Modifier.graphicsLayer {
        val s = 1f - 0.08f * p
        scaleX = s
        scaleY = s
        alpha = 1f - 0.25f * p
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
                    Box(Modifier.weight(1f).fillMaxHeight().then(backModifier)) { TabsContent() }
                }
            } else {
                Box(Modifier.fillMaxSize()) {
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

/** Contenuto delle schede: dissolvenza tra le schede, asse condiviso tra le pagine di una scheda. */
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

/**
 * Le pagine di una scheda: asse condiviso tra una pagina e l'altra. La transizione è "cercabile"
 * (`SeekableTransitionState`, come la navigazione di Android): durante il gesto indietro il dito la
 * fa avanzare verso la pagina sotto, al rilascio continua con la molla, se il gesto si annulla torna
 * indietro.
 */
@Composable
private fun TabStack(tab: Tab, holder: androidx.compose.runtime.saveable.SaveableStateHolder, reduced: Boolean) {
    val nav = LocalNavigator.current
    val shell = LocalShell.current
    val stack = nav.stack(tab)
    val top = StackEntry(stack.size - 1, stack.last())
    val seek = remember { SeekableTransitionState(top) }
    // Il nome `transition` resta quello di `AnimatedContentScope` (la comparsa di ogni pagina).
    val pages = rememberTransition(seek, label = "pages")
    // Vero dall'inizio del gesto alla fine della sua transizione (anche dopo il rilascio).
    var predictive by remember { mutableStateOf(false) }
    val back = shell.backPeek.takeIf { nav.tab == tab && stack.size >= 2 }
    val commitSpec = Theme.motion.defaultSpatialSpec<Float>()
    // La pila cambiata mentre la scheda non era in vista (un collegamento verso un'altra scheda la
    // riporta alla pagina principale) cambia senza transizione: la scheda compare già sulla pagina.
    // `wasShown` è quello del disegno precedente (non uno stato: non fa ricomporre).
    val wasShown = remember { BooleanArray(1) }
    val instant = !wasShown[0]
    SideEffect { wasShown[0] = nav.tab == tab }
    if (back != null) {
        val below = StackEntry(stack.size - 2, stack[stack.size - 2])
        LaunchedEffect(back) {
            predictive = true
            seek.seekTo(back * PredictiveBack.SPAN, below)
        }
    } else {
        LaunchedEffect(top) {
            when {
                // Gesto completato: la pagina sotto è già il bersaglio, si finisce la transizione.
                predictive && seek.targetState == top && seek.currentState != top -> try {
                    seek.animateTo(top, commitSpec)
                } finally {
                    predictive = false
                }
                // Gesto annullato: la transizione torna indietro fino alla pagina di prima.
                predictive && seek.targetState != top -> try {
                    val going = Animatable(seek.fraction)
                    going.animateTo(0f, commitSpec) { launch { seek.seekTo(value.coerceIn(0f, 1f)) } }
                    seek.snapTo(top)
                } finally {
                    predictive = false
                }
                seek.currentState != top -> {
                    predictive = false
                    if (instant) seek.snapTo(top) else seek.animateTo(top)
                }
            }
        }
    }
    pages.AnimatedContent(
        transitionSpec = {
            if (predictive) PredictiveBack.transform()
            else Transitions.sharedAxisX(if (targetState.index >= initialState.index) 1 else -1, reduced)
        },
        contentKey = { "${it.index}-${it.page}" },
    ) { entry ->
        val key = "${tab.name}/${entry.index}/${entry.page}"
        // Durante il gesto la pagina che esce ha gli angoli arrotondati e quella sotto è velata.
        // Fuori dal gesto `snap()`: queste animazioni non allungano le transizioni normali.
        val corner by transition.animateDp(
            transitionSpec = { if (predictive) PredictiveBack.cornerFrames() else snap() },
            label = "corner",
        ) { if (it == EnterExitState.PostExit) PredictiveBack.CORNER else 0.dp }
        val scrim by transition.animateFloat(
            transitionSpec = { if (predictive) PredictiveBack.scrimFrames() else snap() },
            label = "scrim",
        ) { if (it == EnterExitState.PreEnter) PredictiveBack.SCRIM else 0f }
        val shaped = predictive
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    if (shaped && corner > 0.dp) {
                        clip = true
                        shape = RoundedCornerShape(corner)
                    } else clip = false
                }
                .drawWithContent {
                    drawContent()
                    if (shaped && scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
                },
        ) {
            holder.SaveableStateProvider(key) {
                CompositionLocalProvider(LocalPageContext provides PageContext(tab, nav.tab == tab && entry.index == nav.stack(tab).size - 1, entry.index == 0)) {
                    PageContent(entry.page)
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
