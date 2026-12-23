package com.bcw.classeviva.ui.screens.plus

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusAvatarStyle
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.ui.components.BCWModalSheet
import com.bcw.classeviva.ui.components.Cell
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.MorphShape
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.StatusChip
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.components.drawShapeOutline
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.rememberSpin
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.Fonts
import com.bcw.classeviva.ui.theme.TextRole
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.RenderedWidget
import com.bcw.classeviva.widget.WidgetKind
import com.bcw.classeviva.widget.WidgetPreview
import com.bcw.classeviva.widget.WidgetSnapshot
import com.bcw.classeviva.widget.rememberWidgetViews
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// BCW+ (iOS 4.0 e 4.1: `PlusPaywallView`, `PlusViews`, `PlusAvatarRing` e `PlusEmblem`): si vede nella build
// del Play Store, e in quella GitHub solo quando il menu di debug la fa sembrare quella del Play Store.

// MARK: - Pezzi

/** Disegna una forma di Material grande `side`, con il centro spostato di (`dx`, `dy`) dal centro dell'area. */
fun DrawScope.drawSpinningShape(shape: Shape, side: Dp, dx: Dp, dy: Dp, angle: Float, color: Color) {
    val px = side.toPx()
    val left = size.width / 2 + dx.toPx() - px / 2
    val top = size.height / 2 + dy.toPx() - px / 2
    rotate(angle, pivot = Offset(left + px / 2, top + px / 2)) {
        translate(left, top) { drawOutline(shape.createOutline(Size(px, px), layoutDirection, this), color) }
    }
}

/** Il marchio: "BCW" e un "+" in una forma piena, come la scritta del logo. */
@Composable
fun PlusWordmark(size: Dp = 44.dp, color: Color = Theme.scheme.onPrimaryContainer, modifier: Modifier = Modifier) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "BCW+" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(size * 0.16f),
    ) {
        Text("BCW", style = Theme.type.style(size.value, 800, rounded = true, tracking = -size.value * 0.01), color = color)
        Shaped("cookie9Sided", Theme.scheme.primary, size * 1.02f) { Icon("plus", size = size * 0.7f, tint = Theme.scheme.onPrimary) }
    }
}

/** Una funzione di BCW+: icona in una forma nella tinta, titolo e spiegazione. */
@Composable
private fun PlusFeatureRow(icon: String, shape: String, tint: Color, title: String, text: String) {
    Cell {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Shaped(shape, tint.copy(alpha = 0.18f), 44.dp) { Icon(icon, size = 24.dp, tint = tint) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = Theme.type.style(17, 600), color = Theme.scheme.onSurface)
                Text(text, style = Theme.type.role(TextRole.bodyM), color = Theme.scheme.onSurfaceVariant)
            }
        }
    }
}

// MARK: - Schermata di BCW+

/** "Riscatta un codice" non si è aperto: il Play Store non c'è, o è la build GitHub. */
const val REDEEM_FAILED = "I codici di BCW+ si riscattano nel Play Store, che qui non si apre."

/** Margine della card in alto dal bordo del foglio, uguale in alto, a destra e a sinistra (come su iOS). */
private val SHEET_INSET = 6.dp

/** Raggio degli angoli in alto del foglio di Material 3 (`BottomSheetDefaults.ExpandedShape`). */
private val SHEET_RADIUS = 28.dp

/** Pulsante di chiusura: concentrico con l'angolo della card. */
private val CLOSE_INSET = 11.dp

/**
 * La schermata di BCW+ (build del Play Store): cosa sblocca (orario, funzioni intelligenti, lezione in
 * corso nelle notifiche, widget), con due widget d'esempio in anteprima, e l'acquisto unico. Dopo il pagamento diventa un
 * grazie e tutto è già sbloccato sotto (`PlusStore.isUnlocked` è stato di Compose). Si apre dal banner
 * delle Impostazioni, dalla scheda Orario, dall'introduzione e dai widget bloccati (`bcw://plus`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusPaywall(onDismiss: () -> Unit) {
    val ui = LocalUi.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Grazie mostrato: l'acquisto è appena riuscito, o BCW+ è arrivata da fuori (per esempio con un codice).
    var thanked by remember { mutableStateOf(PlusStore.opensOnThanks && PlusStore.isPurchased) }
    val close: () -> Unit = { ui.scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    val reduced = Theme.reducedMotion
    BCWModalSheet(onDismissRequest = onDismiss, state = state, dragHandle = null) {
        Box(Modifier.fillMaxWidth()) {
            AnimatedContent(
                thanked,
                transitionSpec = { Transitions.sharedAxisY(if (targetState) 1 else -1, reduced) },
                label = "plus",
            ) { thanks ->
                if (thanks) PlusThanks(close) else PlusOffer { thanked = true }
            }
            FilledTonalIconButton(
                onClick = close,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = SHEET_INSET + CLOSE_INSET, end = SHEET_INSET + CLOSE_INSET).size(40.dp),
            ) { Icon("x", size = 22.dp, contentDescription = "Chiudi") }
        }
    }
    // BCW+ arrivata da fuori mentre la schermata è aperta (un codice, un pagamento approvato). Dal menu di
    // debug la schermata si apre anche con BCW+ già attiva: conta solo se cambia.
    val purchasedBefore = remember { PlusStore.isPurchased }
    LaunchedEffect(PlusStore.isPurchased) { if (PlusStore.isPurchased && !purchasedBefore) thanked = true }
    DisposableEffect(Unit) { onDispose { PlusStore.opensOnThanks = false } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlusOffer(onThanks: () -> Unit) {
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val haptics = LocalHapticFeedback.current
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val reduced = Theme.reducedMotion
    val appeared = remember { Animatable(if (reduced) 1f else 0f) }
    val slow = Theme.motion.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        delay(50)
        appeared.animateTo(1f, slow)
    }
    val busy = PlusStore.isPurchasing || PlusStore.isRestoring
    fun thank() {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onThanks()
    }
    fun buy() {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        message = null
        if (activity == null) return
        scope.launch {
            when (val result = PlusStore.purchase(activity)) {
                PlusStore.PurchaseResult.Purchased -> thank()
                PlusStore.PurchaseResult.Pending -> message = "Acquisto in attesa di approvazione: BCW+ si attiverà da sola appena confermato." to false
                PlusStore.PurchaseResult.Cancelled -> Unit
                is PlusStore.PurchaseResult.Failed -> message = result.message to true
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(top = SHEET_INSET, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            PlusHero({ appeared.value }, Modifier.padding(horizontal = SHEET_INSET))
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                ListGroup(Modifier.graphicsLayer {
                    alpha = appeared.value.coerceIn(0f, 1f)
                    translationY = (1f - appeared.value) * 24.dp.toPx()
                }) {
                    item { PlusFeatureRow("timetable", "cookie9Sided", Theme.colors.subject(3).color, "Orario",
                        "Tieni traccia delle materie della settimana con note, file, e intervalli. Scegli i tuoi colori con le palette personalizzate, e lascia che BCW inserisca i dati in automatico.") }
                    item { PlusFeatureRow("sparkles", "softBurst", Theme.colors.subject(4).color, "Funzioni intelligenti",
                        "BCW riconosce le verifiche segnate male, riassume la giornata, prevede la media e ti aiuta a studiare. Puoi aggiungere anche un modello AI, sul telefono o con la tua chiave.") }
                    item { PlusFeatureRow("lockClock", "sunny", Theme.colors.subject(5).color, "Lezione in corso",
                        "Tieni traccia della lezione in corso direttamente dalle notifiche e dalla schermata di blocco.") }
                    item { PlusFeatureRow("widgets", "clover4Leaf", Theme.colors.subject(1).color, "Widget",
                        "Consulta il tuo orario, le prossime verifiche o i tuoi voti a colpo d'occhio direttamente dalla schermata Home.") }
                    item { PlusFeatureRow("cloud", "puffy", Theme.colors.subject(7).color, "Sempre con te",
                        "L'orario si sincronizza con il tuo account BCW, insieme agli allegati, su tutti i tuoi dispositivi.") }
                }
                FlowRow(
                    Modifier.fillMaxWidth().graphicsLayer {
                        alpha = appeared.value.coerceIn(0f, 1f)
                        translationY = (1f - appeared.value) * 32.dp.toPx()
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusChip("Pagamento unico", "check")
                    StatusChip("Niente abbonamento", "check")
                    StatusChip("Su tutti i tuoi dispositivi", "check")
                }
                Text(
                    "Tutto il resto di BCW resta gratuito: voti, agenda, bacheca, assenze, note e le altre funzioni. Il tuo acquisto sostiene lo sviluppo di BCW, un progetto indipendente e open source.",
                    style = Theme.type.role(TextRole.bodyS), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                )
            }
        }
        // Il pulsante dell'acquisto, sempre in fondo: il contenuto sfuma sotto di lui.
        val sheet = Theme.scheme.surfaceContainerLow
        Column(
            Modifier.fillMaxWidth()
                .drawBehind { drawRect(Brush.verticalGradient(0f to sheet.copy(alpha = 0f), 0.3f to sheet)) }
                .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // L'ultimo messaggio resta durante l'uscita.
            var shown by remember { mutableStateOf(message) }
            if (message != null) shown = message
            AnimatedVisibility(
                message != null,
                enter = fadeIn(Theme.motion.defaultEffectsSpec()) + expandVertically(Theme.motion.defaultSpatialSpec()),
                exit = fadeOut(Theme.motion.fastEffectsSpec()) + shrinkVertically(Theme.motion.defaultSpatialSpec()),
            ) {
                val (text, isError) = shown ?: ("" to false)
                val tint = if (isError) Theme.scheme.error else Theme.scheme.onSurfaceVariant
                Row(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 6.dp).padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (isError) "alertCircle" else "clock", size = 18.dp, tint = tint)
                    Text(text, style = Theme.type.style(13, 500), color = tint)
                }
            }
            Button(onClick = ::buy, enabled = !busy, modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().height(56.dp)) {
                if (PlusStore.isPurchasing) CircularProgressIndicator(Modifier.size(22.dp), color = Theme.scheme.onPrimary, strokeWidth = 2.5.dp)
                else Icon("lockOpen", size = 22.dp)
                Text("Sblocca per ${PlusStore.price}", style = Theme.type.style(16, 600), modifier = Modifier.padding(start = 10.dp))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                TextButton(onClick = {
                    message = null
                    scope.launch {
                        when (PlusStore.restore()) {
                            PlusStore.RestoreResult.found -> thank()
                            PlusStore.RestoreResult.notFound -> message = "Nessun acquisto di BCW+ trovato su questo account Google." to true
                            PlusStore.RestoreResult.unavailable -> message = "Google Play non risponde. Controlla la connessione e di aver fatto l'accesso nel Play Store." to true
                        }
                    }
                }, enabled = !busy) {
                    if (PlusStore.isRestoring) CircularProgressIndicator(Modifier.padding(end = 6.dp).size(14.dp), strokeWidth = 2.dp)
                    Text("Ripristina acquisti")
                }
                // Discreto: si usa di rado (richiesta dell'utente, iOS 4.1).
                TextButton(onClick = {
                    message = null
                    if (activity != null) scope.launch { if (!PlusStore.redeemCode(activity)) message = REDEEM_FAILED to true }
                }, enabled = !busy) { Text("Riscatta un codice") }
            }
        }
    }
}

/**
 * In cima: il marchio di BCW+ su un contenitore primario con forme che ruotano piano e, sopra, due
 * widget d'esempio leggermente inclinati. In alto gli angoli sono concentrici con quelli del foglio
 * (il raggio del foglio meno il margine), in basso sono quelli dell'app.
 */
@Composable
private fun PlusHero(appeared: () -> Float, modifier: Modifier = Modifier) {
    val s = Theme.scheme
    val cookie = ShapeNames.shape("cookie12Sided")
    val flower = ShapeNames.shape("flower")
    val clover = ShapeNames.shape("clover4Leaf")
    val big = rememberSpin(40_000)
    val middle = rememberSpin(55_000, reverse = true)
    val small = rememberSpin(30_000)
    val top = SHEET_RADIUS - SHEET_INSET
    val bottom = Theme.radii.xli
    Column(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(s.primaryContainer)
            .drawBehind {
                drawSpinningShape(cookie, 220.dp, 130.dp, (-90).dp, big.value, s.primary.copy(alpha = 0.14f))
                drawSpinningShape(flower, 180.dp, (-140).dp, 110.dp, middle.value, s.tertiary.copy(alpha = 0.16f))
                drawSpinningShape(clover, 70.dp, (-120).dp, (-100).dp, small.value, s.secondary.copy(alpha = 0.12f))
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        PlusWidgetShowcase(Modifier.padding(top = 36.dp).graphicsLayer {
            val t = appeared()
            val scale = 0.86f + 0.14f * t
            scaleX = scale
            scaleY = scale
            alpha = t.coerceIn(0f, 1f)
        })
        Column(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlusWordmark(44.dp)
            Text("Orario, widget e funzioni intelligenti", style = Theme.type.role(TextRole.titleM), color = s.onPrimaryContainer.copy(alpha = 0.85f), textAlign = TextAlign.Center)
        }
    }
}

/**
 * I widget veri Orario e Lezione in corso, piccoli, con i dati d'esempio all'ora attuale e i colori del
 * tema, inclinati e accavallati come carte (`PlusWidgetShowcase` di iOS). Compaiono insieme, con una
 * dissolvenza, quando sono pronti.
 */
@Composable
private fun PlusWidgetShowcase(modifier: Modifier = Modifier) {
    val dark = Theme.colors.isDark
    val preview = remember { WidgetPreview(WidgetSnapshot.sample(Dates.now())) }
    val timetable = rememberWidgetViews(WidgetKind.timetable, preview, WidgetKind.SMALL, dark)
    val now = rememberWidgetViews(WidgetKind.now, preview, WidgetKind.SMALL, dark)
    val shown by animateFloatAsState(if (timetable != null && now != null) 1f else 0f, Theme.motion.defaultEffectsSpec(), label = "showcase")
    Box(modifier.height(150.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Row(
            Modifier.graphicsLayer { scaleX = 0.82f; scaleY = 0.82f; alpha = shown },
            horizontalArrangement = Arrangement.spacedBy((-26).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShowcaseCard(Modifier.graphicsLayer { rotationZ = -6f; translationY = 6.dp.toPx() }) {
                RenderedWidget(timetable, WidgetKind.timetable, WidgetKind.SMALL, dark, cornerRadius = SHOWCASE_RADIUS)
            }
            ShowcaseCard(Modifier.graphicsLayer { rotationZ = 5f; translationY = (-4).dp.toPx() }) {
                RenderedWidget(now, WidgetKind.now, WidgetKind.SMALL, dark, cornerRadius = SHOWCASE_RADIUS)
            }
        }
    }
}

private val SHOWCASE_RADIUS = 26.dp

/** Una carta della vetrina: sempre alla misura del widget piccolo, anche se esce dai 150 dp della fila. */
@Composable
private fun ShowcaseCard(modifier: Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(SHOWCASE_RADIUS)
    Box(
        modifier.requiredSize(WidgetKind.SMALL)
            .dropShadow(shape, Shadow(radius = 14.dp, color = Theme.colors.shadow.copy(alpha = 0.18f), offset = DpOffset(0.dp, 8.dp))),
    ) { content() }
}

// MARK: - Grazie

/**
 * Dopo l'acquisto: una forma che diventa un cuore, il grazie e, in un gruppo, gli interruttori della
 * scheda Orario e della lezione in corso nelle notifiche, sempre visibili e accesi all'arrivo (anche se
 * la scheda era stata nascosta), e come aggiungere i widget.
 */
@Composable
private fun PlusThanks(done: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    var shape by remember { mutableStateOf("cookie12Sided") }
    val reduced = Theme.reducedMotion
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    val slow = Theme.motion.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        // Accesi all'arrivo: la scheda torna anche se era stata nascosta senza BCW+.
        prefs.set("showsTimetableTab", true)
        if (!prefs.liveUpdates) prefs.set("liveUpdates", true)
        LiveUpdates.refresh(ui.context)
        launch { shown.animateTo(1f, slow) }
        // La forma diventa un cuore con la molla, poco dopo che è comparsa.
        delay(350)
        shape = "heart"
    }
    val heartIcon by animateFloatAsState(if (shape == "heart") 0f else 1f, Theme.motion.defaultEffectsSpec(), label = "heartIcon")
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 56.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Box(
                Modifier.size(148.dp).graphicsLayer {
                    val t = shown.value
                    val scale = 0.4f + 0.6f * t
                    scaleX = scale
                    scaleY = scale
                    rotationZ = -40f * (1f - t)
                },
                contentAlignment = Alignment.Center,
            ) {
                MorphShape(shape, Theme.scheme.primary, Modifier.fillMaxSize())
                Icon("favoriteFill", size = 56.dp, tint = Theme.scheme.onPrimary, modifier = Modifier.graphicsLayer { alpha = heartIcon })
            }
            Column(
                Modifier.widthIn(max = 520.dp).graphicsLayer {
                    alpha = shown.value.coerceIn(0f, 1f)
                    translationY = (1f - shown.value) * 16.dp.toPx()
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Grazie!", style = Theme.type.style(36, 600, rounded = true), color = Theme.scheme.onSurface)
                Text(
                    "BCW+ è attiva: l'orario, le funzioni intelligenti, la lezione in corso e i widget sono sbloccati.",
                    style = Theme.type.role(TextRole.bodyL), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            ListGroup(Modifier.widthIn(max = 520.dp).graphicsLayer {
                alpha = shown.value.coerceIn(0f, 1f)
                translationY = (1f - shown.value) * 24.dp.toPx()
            }) {
                item { ToggleRow("Mostra scheda orario", prefs.showsTimetableTab, { prefs.set("showsTimetableTab", it) }, icon = "timetable", subtitle = "Tra le schede di BCW") }
                item {
                    ToggleRow("Mostra la lezione in corso", prefs.liveUpdates, { on ->
                        prefs.set("liveUpdates", on)
                        LiveUpdates.refresh(ui.context)
                    }, icon = "lockClock", subtitle = "Nelle notifiche e nella schermata di blocco")
                }
                item { ListRow("Aggiungi un modello AI", subtitle = "Se vuoi, in Impostazioni › Funzioni intelligenti", leading = { FormIcon("sparkles") }) }
                item {
                    ListRow(
                        "Aggiungi i widget", subtitle = "Tieni premuto uno spazio vuoto della schermata Home, poi Widget, e cerca BCW.",
                        leading = { FormIcon("widgets") },
                    )
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().background(Theme.scheme.surfaceContainerLow).padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                onClick = done,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().height(56.dp).graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) },
            ) { Text("Inizia", style = Theme.type.style(16, 600)) }
        }
    }
}

// MARK: - Scheda Orario bloccata

/**
 * La scheda Orario nella build del Play Store senza BCW+: solo una scritta con il prezzo, il pulsante per
 * scoprire BCW+ e quello per nascondere la scheda dalla barra (richiesta dell'utente, iOS 4.0).
 */
@Composable
fun TimetableLocked() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val haptics = LocalHapticFeedback.current
    PageScaffold(title = "Orario") {
        item(key = "locked") {
            Column(
                Modifier.fillParentMaxHeight(0.9f).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
            ) {
                Shaped("cookie12Sided", Theme.scheme.primaryContainer, 104.dp) { Icon("lock", size = 44.dp, tint = Theme.scheme.onPrimaryContainer) }
                Column(Modifier.widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("L'orario richiede BCW+", style = Theme.type.style(24, 550, rounded = true), color = Theme.scheme.onSurface, textAlign = TextAlign.Center)
                    Text(
                        "L'orario, con le funzioni intelligenti, la lezione in corso e i widget, si sblocca con un pagamento unico di ${PlusStore.price}.",
                        style = Theme.type.role(TextRole.bodyL), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                }
                Column(Modifier.padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        PlusStore.presentPaywall()
                    }, modifier = Modifier.height(48.dp)) {
                        Icon("lockOpen", size = 20.dp)
                        Text("Scopri BCW+", modifier = Modifier.padding(start = 8.dp))
                    }
                    TextButton(onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        model.preferences.set("showsTimetableTab", false)
                        ui.toast("Scheda nascosta: la rimetti in Impostazioni › Orario")
                    }) {
                        Icon("visibilityOff", size = 18.dp)
                        Text("Nascondi la scheda", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

// MARK: - Avatar in Tu

/** Spessore del bordo di BCW+ attorno all'avatar (usato anche dall'emblema), in proporzione all'avatar. */
fun plusRingLine(size: Dp): Dp = max(2f, (size.value * 0.022f).roundToInt().toFloat()).dp

/** Spazio tra l'avatar e il bordo di BCW+. */
fun plusRingGap(size: Dp): Dp = max(2.5f, (size.value * 0.04f).roundToInt().toFloat()).dp

/**
 * Con BCW+ acquistata: un bordo nel colore primario attorno all'avatar, che ne segue la forma a distanza
 * fissa e gira con lei. Con l'aspetto "Semplice" (o senza BCW+) l'avatar non cambia.
 */
@Composable
fun PlusAvatarRing(shape: String, size: Dp, rotation: () -> Float, style: PlusAvatarStyle, content: @Composable () -> Unit) {
    if (style == PlusAvatarStyle.plain || !PlusStore.isSupporter) {
        content()
        return
    }
    val line = plusRingLine(size)
    val gap = plusRingGap(size)
    val color = Theme.scheme.primary
    Box(Modifier.size(size + (gap + line) * 2), contentAlignment = Alignment.Center) {
        content()
        // Il tracciato sta a metà del tratto: a `gap` dall'avatar comincia il bordo.
        Canvas(Modifier.size(size)) {
            rotate(rotation()) { drawShapeOutline(shape, color, (gap + line / 2).toPx(), line.toPx()) }
        }
    }
}

/**
 * L'emblema (`PlusEmblem`) attorno all'avatar con il bordo di BCW+, fermo e senza tocchi. In Tu sta fuori
 * dal pulsante dell'avatar: premendo girano solo l'avatar e il bordo (richiesta dell'utente, iOS 4.1).
 */
@Composable
fun PlusEmblemDecoration(avatarSize: Dp, enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled || !PlusStore.isSupporter) {
        content()
        return
    }
    val metrics = EmblemMetrics(avatarSize)
    Box(Modifier.size(metrics.diameter.dp), contentAlignment = Alignment.Center) {
        PlusEmblem(avatarSize, Modifier.fillMaxSize())
        content()
    }
}

/** Misure dell'emblema in dp, in proporzione all'avatar (112 dp in Tu), come su iOS. */
private class EmblemMetrics(avatarSize: Dp) {
    val avatar = avatarSize.value
    val line = plusRingLine(avatarSize).value
    /** Raggio del cerchio (al centro del tratto) e di "SBLOCCATO" (al centro delle maiuscole). */
    val radius = (avatar * 0.685f).roundToInt().toFloat()
    val fontSize = (avatar * 0.165f).roundToInt().toFloat()
    /** "BCW+" un po' più grande di "SBLOCCATO": la base delle maiuscole resta dov'era, il testo cresce verso l'esterno. */
    val topFontSize = (avatar * 0.195f).roundToInt().toFloat()
    val cap = fontSize * CAP_HEIGHT
    val topCap = topFontSize * CAP_HEIGHT
    /** Raggio del centro delle maiuscole di "BCW+": la base sta a `radius - cap / 2`, come per "SBLOCCATO". */
    val topRadius = radius - cap / 2 + topCap / 2
    /** Lato della vista: fino alla cima di "BCW+", più un margine. */
    val diameter = ceil(2 * (topRadius + topCap / 2 + 2))
    val padding = max(3f, avatar * 0.035f)

    companion object {
        /** Altezza delle maiuscole di Google Sans Flex (`sCapHeight` 1432 su 2000 unità). */
        const val CAP_HEIGHT = 0.716f
    }
}

/**
 * L'emblema di BCW+ attorno all'avatar in Tu (disegno dell'utente, iOS 4.1): un cerchio nel colore
 * primario interrotto in alto da "BCW+" e in basso da "SBLOCCATO", scritte che seguono la curva (in alto
 * dritte verso l'esterno, in basso leggibili da sinistra a destra). Le estremità dei due archi sono
 * arrotondate e stanno a `padding` dalle scritte. Le misure sono in dp (non seguono la dimensione del testo
 * di sistema, come su iOS), altrimenti le scritte uscirebbero dal cerchio.
 */
@Composable
fun PlusEmblem(avatarSize: Dp, modifier: Modifier = Modifier) {
    val m = remember(avatarSize) { EmblemMetrics(avatarSize) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val ink = Theme.scheme.onSurface
    val primary = Theme.scheme.primary
    fun style(size: Float) = with(density) {
        TextStyle(fontFamily = Fonts.family(850, 100, size.roundToInt()), fontWeight = FontWeight(850), fontSize = size.dp.toSp(), color = ink)
    }
    val bottomLetters = remember(ink, density) { "SBLOCCATO".map { measurer.measure(it.toString(), style(m.fontSize)) } }
    val topLetters = remember(ink, density) { "BCW+".map { measurer.measure(it.toString(), style(m.topFontSize)) } }
    Canvas(modifier.size(m.diameter.dp).clearAndSetSemantics { contentDescription = "BCW+ sbloccato" }) {
        val center = Offset(size.width / 2, size.height / 2)

        /** Scrive le lettere lungo il cerchio, centrate in alto o in basso; restituisce metà dell'angolo occupato. */
        fun write(letters: List<TextLayoutResult>, top: Boolean): Float {
            val tracking = ((if (top) m.topFontSize else m.fontSize) * 0.08f).dp.toPx()
            val cap = (if (top) m.topCap else m.cap).dp.toPx()
            val r = (if (top) m.topRadius else m.radius).dp.toPx()
            val width = letters.sumOf { it.size.width.toDouble() }.toFloat() + tracking * (letters.size - 1)
            var offset = -width / 2
            for (layout in letters) {
                val w = layout.size.width.toFloat()
                // Angolo del centro della lettera, da sinistra a destra.
                val angle = (offset + w / 2) / r
                offset += w + tracking
                val point = Offset(center.x + r * sin(angle), if (top) center.y - r * cos(angle) else center.y + r * cos(angle))
                rotate((if (top) angle else -angle) * 180f / PI.toFloat(), pivot = point) {
                    // Il centro delle maiuscole sul cerchio.
                    drawText(layout, topLeft = Offset(point.x - w / 2, point.y - layout.firstBaseline + cap / 2))
                }
            }
            return width / 2 / r
        }

        val topHalf = write(topLetters, top = true)
        val bottomHalf = write(bottomLetters, top = false)
        // Gli archi: lo spazio delle scritte più il margine e la punta arrotondata del tratto.
        val r = m.radius.dp.toPx()
        val stroke = m.line.dp.toPx()
        val extra = (m.padding.dp.toPx() + stroke / 2) / r
        val sweep = PI.toFloat() - topHalf - bottomHalf - 2 * extra
        if (sweep <= 0f) return@Canvas
        // A destra dall'alto in basso, a sinistra dal basso in alto (angoli da +x in senso orario).
        val toDegrees = 180f / PI.toFloat()
        for (start in listOf(-PI.toFloat() / 2 + topHalf + extra, PI.toFloat() / 2 + bottomHalf + extra)) {
            drawArc(
                primary, startAngle = start * toDegrees, sweepAngle = sweep * toDegrees, useCenter = false,
                topLeft = Offset(center.x - r, center.y - r), size = Size(2 * r, 2 * r), style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
}
