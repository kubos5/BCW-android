package com.bcw.classeviva.ui.shell

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Tab
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.launch

/** Spazio della shell: in fondo per la barra flottante, e se lo schermo è largo. */
@Stable
class ShellState {
    var bottomSpace by mutableStateOf(0.dp)
    var wide by mutableStateOf(false)
    /** Pagine che nascondono la barra di navigazione (ricerca, modifica dell'orario). */
    var barHiders by mutableIntStateOf(0)
    val hidesBar: Boolean get() = barHiders > 0
    /**
     * Gesto "indietro" predittivo in corso, compreso l'annullamento che torna a zero e, per la pagina
     * intera, il ritorno dopo il rilascio. `null` fuori dal gesto. Con una pagina sotto lo disegna la
     * pila della scheda (`TabStack`), senza la shell (`MainShell`).
     */
    var backGesture by mutableStateOf<BackGesture?>(null)
    /**
     * Menu aperto sopra la pagina (il menu del pulsante + dell'Orario): finché non è `null` la barra di
     * navigazione si vela come la pagina e un tocco sul velo chiama questa funzione, che chiude il menu.
     */
    var veil by mutableStateOf<(() -> Unit)?>(null)
}

/**
 * Un gesto "indietro" predittivo: dove è il dito ([progress] grezzo e [touchY] in px) e com'è finito.
 * Si legge nel disegno, così il gesto muove le pagine senza ricomporle. [peek]: c'è una pagina sotto
 * nella pila della scheda (altrimenti si rimpicciolisce tutto il contenuto). [corner]: raggio degli
 * angoli dello schermo in px. [fromRight]: il dito è partito dal bordo destro (la scheda resta al
 * centro); dal sinistro, o senza un bordo, la scheda va anche verso destra.
 */
@Stable
class BackGesture(val peek: Boolean, val startY: Float, val corner: Float, val fromRight: Boolean) {
    var progress by mutableFloatStateOf(0f)
    var touchY by mutableFloatStateOf(startY)
    /** Gesto completato: [progress] e [touchY] restano quelli del rilascio. */
    var committed by mutableStateOf(false)
    /** Tempo lineare (0..1) dell'animazione dopo il rilascio, che parte appena il gesto è completato. */
    var release by mutableFloatStateOf(0f)
    /** Scala in più del rimbalzo dopo un gesto veloce (1 = nessuna). */
    var fling by mutableFloatStateOf(1f)
}

val LocalShell = compositionLocalOf { ShellState() }

/** La scheda e se la pagina è quella in vista (per il nuovo tocco sulla scheda). */
data class PageContext(val tab: Tab, val isCurrent: Boolean, val isRoot: Boolean)

val LocalPageContext = compositionLocalOf<PageContext?> { null }

/** Barra superiore: titolo grande nella riga dei pulsanti per le pagine principali, freccia indietro per le altre. */
@Composable
fun AppBar(title: String, isRoot: Boolean, scrolled: Boolean, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit) {
    val bg = animateStateColor(scrolled, Theme.scheme.surface, Theme.scheme.surfaceContainer, label = "bar")
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(bg.value) }.windowInsetsPadding(WindowInsets.statusBars).height(64.dp)
            .padding(start = if (onBack != null) 4.dp else 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon("arrowBack", contentDescription = "Indietro") }
        }
        Text(
            title,
            style = if (isRoot) Theme.type.style(32, 500, rounded = true, tracking = -0.2) else Theme.type.style(22, 500, rounded = true),
            color = Theme.scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * Pagina di BCW: barra superiore (o una barra propria, es. la ricerca della Dashboard), una parte
 * ferma facoltativa sopra l'area che scorre, contenuto in una lista pigra con i margini di 16 dp,
 * trascinamento per aggiornare e spazio in fondo per la barra di navigazione flottante.
 */
@Composable
fun PageScaffold(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    topBar: (@Composable (scrolled: Boolean) -> Unit)? = null,
    fixed: (@Composable () -> Unit)? = null,
    onRefresh: (suspend () -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    gap: Dp = 16.dp,
    maxContentWidth: Dp = 840.dp,
    contentPadding: PaddingValues? = null,
    onReselect: (() -> Unit)? = null,
    reselectScrollsToTop: Boolean = true,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    veil: (() -> Unit)? = null,
    listModifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    val nav = LocalNavigator.current
    val page = LocalPageContext.current
    val shell = LocalShell.current
    val scope = rememberCoroutineScope()
    val isRoot = page?.isRoot ?: true
    val scrolled = listState.canScrollBackward

    // Nuovo tocco sulla scheda: in cima, poi alla pagina principale, poi l'azione della pagina.
    // Solo la pagina in vista ascolta, e solo i tocchi arrivati mentre è in vista.
    val reselect by rememberUpdatedState(onReselect)
    val scrollsToTop by rememberUpdatedState(reselectScrollsToTop)
    if (page != null && page.isCurrent) {
        LaunchedEffect(page.tab) {
            nav.reselections.collect { tab ->
                if (tab != page.tab) return@collect
                if (scrollsToTop && listState.canScrollBackward) listState.animateScrollToItem(0)
                else if (!page.isRoot) nav.popToRoot()
                else reselect?.invoke()
            }
        }
    }

    Box(modifier.fillMaxSize().background(Theme.scheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            if (topBar != null) topBar(scrolled)
            else AppBar(title, isRoot, scrolled, if (isRoot) null else ({ nav.pop() }), actions)
            if (fixed != null) {
                // La parte fissa (settimana o mese di Dashboard e Orario) è una superficie sola con la barra:
                // diventa `surface-container` quando la pagina è scorsa, come la barra (iOS 4.1, richiesta
                // dell'utente: prima restava sullo sfondo della pagina e il contenuto veniva tagliato di netto).
                val fixedBackground = animateStateColor(scrolled, Theme.scheme.surface, Theme.scheme.surfaceContainer, label = "fixed")
                Box(Modifier.fillMaxWidth().drawBehind { drawRect(fixedBackground.value) }) { fixed() }
            }
            var refreshing by remember { mutableStateOf(false) }
            val body = @Composable {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().then(listModifier),
                    contentPadding = contentPadding ?: PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp + shell.bottomSpace),
                    verticalArrangement = Arrangement.spacedBy(gap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    content()
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.align(Alignment.TopCenter).widthIn(max = maxContentWidth).fillMaxSize()) {
                    if (onRefresh != null) {
                        val state = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = {
                                scope.launch {
                                    refreshing = true
                                    try { onRefresh() } finally { refreshing = false }
                                }
                            },
                            state = state,
                            indicator = { PullToRefreshDefaults.LoadingIndicator(state = state, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter)) },
                        ) { body() }
                    } else body()
                }
            }
        }
        // Con un menu aperto (il pulsante +) il resto della pagina, barra compresa, si vela.
        MenuVeil(veil != null, onDismiss = { veil?.invoke() })
        // L'overlay (pulsanti flottanti, barre degli strumenti) sta sopra il velo, allineato in basso.
        if (overlay != null) Box(Modifier.fillMaxSize()) { overlay() }
    }
}

/**
 * Velo sopra la pagina mentre è aperto un menu flottante (il menu del pulsante +): la superficie al
 * 60%, come su iOS e sul web (`.fab-scrim`). Un tocco sul velo chiude il menu; il velo non legge
 * nulla allo screen reader (il menu si chiude anche con Indietro).
 */
@Composable
fun MenuVeil(visible: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, shape: Shape = RectangleShape) {
    val dismiss by rememberUpdatedState(onDismiss)
    AnimatedVisibility(
        visible, modifier.fillMaxSize(),
        enter = fadeIn(Theme.motion.defaultEffectsSpec()),
        exit = fadeOut(Theme.motion.fastEffectsSpec()),
    ) {
        val color = Theme.scheme.surface.copy(alpha = 0.6f)
        Box(
            Modifier.fillMaxSize()
                .drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), color) }
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
        )
    }
}

/**
 * Un avviso comparso in cima a una pagina ferma in cima si vede subito: la lista terrebbe fermo il primo
 * elemento che c'era già e l'avviso resterebbe nascosto sopra.
 */
@Composable
fun RevealBanner(listState: LazyListState, visible: Boolean) {
    val before = remember { booleanArrayOf(visible) }
    SideEffect {
        // Se la lista si è già misurata con l'avviso, la pagina che era in cima parte dal secondo elemento.
        val atTop = Snapshot.withoutReadObservation { listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset == 0 }
        if (visible && !before[0] && atTop) listState.requestScrollToItem(0)
        before[0] = visible
    }
}

/** Elemento della lista a tutta larghezza (le pagine stanno in una colonna larga al massimo 840 dp). */
fun LazyListScope.block(key: Any? = null, content: @Composable () -> Unit) {
    item(key = key) { Box(Modifier.fillMaxWidth()) { content() } }
}

@Composable
fun BottomSpacer() = Spacer(Modifier.height(LocalShell.current.bottomSpace))

/** Stato delle pagine che resta finché è aperta la sessione (come lo stato delle viste del web). */
class ScreenMemory {
    val values = HashMap<String, Any?>()
}

val LocalScreenMemory = compositionLocalOf { ScreenMemory() }

@Suppress("UNCHECKED_CAST")
@Composable
fun <T> rememberInSession(key: String, init: () -> T): T {
    val memory = LocalScreenMemory.current
    return memory.values.getOrPut(key) { init() } as T
}
