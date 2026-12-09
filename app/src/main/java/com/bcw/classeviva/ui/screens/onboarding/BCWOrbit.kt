package com.bcw.classeviva.ui.screens.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.drawShapeOutline
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Le funzioni dell'account BCW che girano attorno alla nuvola nell'introduzione (iOS 4.1, richiesta
 * dell'utente, dallo schema con le orbite concentriche): tre sull'orbita interna e tre su quella
 * esterna, che girano in versi opposti. Toccandone una (o i puntini sotto la spiegazione) la
 * spiegazione cambia; finché non si tocca nulla le funzioni si alternano da sole.
 */
internal enum class BCWFeature(val icon: String, val title: String, val detail: String, val shape: String) {
    accounts("users", "Tutti i tuoi account insieme", "Abbina più account Classeviva e passa dall'uno all'altro con un solo accesso.", "cookie6Sided"),
    timetable("timetable", "L'orario ti segue", "Eventi, note, colori e file dell'orario sono uguali ovunque, e al sicuro se cambi telefono.", "clover4Leaf"),
    appearance("palette", "Impostazioni e aspetto", "Colori, tema e preferenze si sincronizzano. Scegli tu cosa tenere solo su questo dispositivo.", "flower"),
    homework("doneAll", "Compiti fatti", "Quello che segni come fatto resta fatto anche sugli altri dispositivi.", "pentagon"),
    devices("globe", "Su ogni dispositivo", "Entra con lo stesso account da Android, iPhone, iPad e dalla versione web di BCW.", "gem"),
    security("lock", "Credenziali cifrate", "Le password di Classeviva sono salvate cifrate sul server di BCW.", "cookie9Sided");

    /** Orbita interna (le prime tre) o esterna. */
    val isInner: Boolean get() = ordinal < 3

    /** Posizione di partenza, in gradi dall'alto in senso orario: quelle esterne a metà tra quelle interne. */
    val angle: Double get() = if (isInner) ordinal * 120.0 else 60.0 + (ordinal - 3) * 120.0

    val next: BCWFeature get() = entries[(ordinal + 1) % entries.size]
    val previous: BCWFeature get() = entries[(ordinal + entries.size - 1) % entries.size]
}

/**
 * Stato dell'orbita, condiviso tra la forma in cima (dove gira l'orbita) e il passaggio (dove c'è la
 * spiegazione): sono in due rami diversi dell'introduzione.
 */
@Stable
internal class BCWOrbitState {
    var selected by mutableStateOf(BCWFeature.accounts)
        private set

    /** Verso dell'ultimo cambio: la spiegazione scorre come un carosello (avanti = la nuova entra da destra). */
    var forward by mutableStateOf(true)
        private set

    /**
     * L'utente ha scelto una funzione (icona, puntini, tocco o scorrimento sulla card): le funzioni non si
     * alternano più da sole finché non tocca la nuvola (`resume`).
     */
    var userPicked by mutableStateOf(false)
        private set

    /** Niente orbita (modulo per creare l'account o accedere aperto): al suo posto torna la forma di sempre. */
    var hidden by mutableStateOf(false)

    /** Il tocco leggero della scelta, impostato da chi mostra l'introduzione. */
    internal var onPick: () -> Unit = {}

    /** Mostra una funzione. `forward` di serie dall'ordine delle funzioni; `byUser` ferma l'alternanza. */
    fun show(feature: BCWFeature, forward: Boolean? = null, byUser: Boolean = true) {
        if (byUser) {
            onPick()
            userPicked = true
        }
        if (feature == selected) return
        this.forward = forward ?: (feature.ordinal > selected.ordinal)
        selected = feature
    }

    /** Toccando la nuvola le funzioni riprendono ad alternarsi da sole (iOS 4.1, richiesta dell'utente). */
    fun resume() {
        if (!userPicked) return
        onPick()
        userPicked = false
    }

    companion object {
        /** Ogni quanto le funzioni si alternano da sole: la pillola dei puntini si riempie in questo tempo. */
        const val INTERVAL_MS = 4_500L

        /** Giro completo delle due orbite, in versi opposti. */
        const val INNER_PERIOD_MS = 54_000
        const val OUTER_PERIOD_MS = 80_000
    }
}

/** Lo stato dell'orbita, con il tocco leggero quando si sceglie. */
@Composable
internal fun rememberBCWOrbit(): BCWOrbitState {
    val haptics = LocalHapticFeedback.current
    val orbit = remember { BCWOrbitState() }
    orbit.onPick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    return orbit
}

/** Le funzioni possono alternarsi da sole (non con le animazioni ridotte). */
internal val autoAdvanceAllowed: Boolean
    @Composable get() = !Theme.reducedMotion

// MARK: - Orbita

/**
 * Le orbite con le funzioni (la nuvola al centro la disegna la forma in cima, così si trasforma dalla
 * forma del passaggio prima). Le icone partono dal centro e si sistemano sulle orbite; poi girano piano.
 * L'orbita interna è un cerchio, quella esterna ondulata come le linee di M3 Expressive.
 */
@Composable
internal fun BCWOrbit(diameter: Dp, orbit: BCWOrbitState, modifier: Modifier = Modifier) {
    val reduced = Theme.reducedMotion
    val density = LocalDensity.current
    val chip = (diameter.value * 0.15f).roundToInt().dp
    val innerRadius = diameter * 0.285f
    val outerRadius = diameter * 0.5f - chip * 0.58f
    val ring = Theme.scheme.outlineVariant

    // Comparsa: le orbite crescono e le icone partono dal centro, una dopo l'altra.
    val appear = remember { Animatable(if (reduced) 1f else 0f) }
    val chips = remember { List(BCWFeature.entries.size) { Animatable(if (reduced) 1f else 0f) } }
    val appearSpec = Theme.motion.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        launch { appear.animateTo(1f, appearSpec) }
        chips.forEachIndexed { index, animatable ->
            launch {
                delay(80L + index * 50L)
                animatable.animateTo(1f, appearSpec)
            }
        }
    }
    val spin = rememberInfiniteTransition(label = "orbitSpin")
    val innerTurn = spin.animateFloat(0f, if (reduced) 0f else 360f, infiniteRepeatable(tween(BCWOrbitState.INNER_PERIOD_MS, easing = LinearEasing)), label = "inner")
    val outerTurn = spin.animateFloat(0f, if (reduced) 0f else -360f, infiniteRepeatable(tween(BCWOrbitState.OUTER_PERIOD_MS, easing = LinearEasing)), label = "outer")

    val canResume = orbit.userPicked && autoAdvanceAllowed
    val resumeAllowed by rememberUpdatedState(autoAdvanceAllowed)
    Box(
        modifier.size(diameter)
            .semantics {
                contentDescription = "Funzioni dell'account BCW"
                if (canResume) customActions = listOf(CustomAccessibilityAction("Riprendi lo scorrimento automatico") { orbit.resume(); true })
            }
            // La funzione più vicina al tocco, dove si trova ora. La nuvola al centro (larga il 30%
            // dell'orbita) fa riprendere l'alternanza.
            .pointerInput(diameter) {
                detectTapGestures { position ->
                    val d = diameter.toPx()
                    val x = position.x - d / 2
                    val y = position.y - d / 2
                    if (hypot(x, y) < d * 0.17f) {
                        if (resumeAllowed) orbit.resume()
                        return@detectTapGestures
                    }
                    var best: BCWFeature? = null
                    var bestDistance = Float.MAX_VALUE
                    for (feature in BCWFeature.entries) {
                        val turn = if (feature.isInner) innerTurn.value else outerTurn.value
                        val angle = Math.toRadians(feature.angle + turn)
                        val radius = (if (feature.isInner) innerRadius else outerRadius).toPx()
                        val distance = hypot(x - radius * sin(angle).toFloat(), y + radius * cos(angle).toFloat())
                        if (distance < bestDistance) {
                            best = feature
                            bestDistance = distance
                        }
                    }
                    if (best != null && bestDistance < chip.toPx() * 1.1f) orbit.show(best)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        for (inner in listOf(true, false)) {
            val turn = if (inner) innerTurn else outerTurn
            val radius = if (inner) innerRadius else outerRadius
            // L'orbita e le sue tre funzioni girano insieme; le icone girano al contrario e restano dritte.
            Box(Modifier.size(diameter).graphicsLayer { rotationZ = turn.value }, contentAlignment = Alignment.Center) {
                val wave = remember(diameter, density) {
                    with(density) { wavyCircle(outerRadius.toPx(), max(1.5.dp.toPx(), diameter.toPx() * 0.008f), 18) }
                }
                Canvas(
                    Modifier.size(diameter).graphicsLayer {
                        val scale = 0.4f + 0.6f * appear.value
                        scaleX = scale
                        scaleY = scale
                        alpha = appear.value.coerceIn(0f, 1f)
                    },
                ) {
                    val stroke = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round)
                    if (inner) drawCircle(ring, innerRadius.toPx(), style = stroke)
                    else translate(center.x, center.y) { drawPath(wave, ring, style = stroke) }
                }
                for (feature in BCWFeature.entries.filter { it.isInner == inner }) {
                    val progress = chips[feature.ordinal]
                    FeatureChip(
                        feature, chip, selected = orbit.selected == feature, inner = inner,
                        modifier = Modifier
                            .graphicsLayer {
                                val p = progress.value
                                val angle = Math.toRadians(feature.angle)
                                val distance = radius.toPx() * p
                                translationX = distance * sin(angle).toFloat()
                                translationY = -distance * cos(angle).toFloat()
                                rotationZ = -turn.value
                                val scale = 0.3f + 0.7f * p
                                scaleX = scale
                                scaleY = scale
                                alpha = p.coerceIn(0f, 1f)
                            }
                            .semantics {
                                contentDescription = feature.title
                                role = Role.Button
                                selected = orbit.selected == feature
                                onClick { orbit.show(feature); true }
                            },
                    )
                }
            }
        }
    }
}

/** Una funzione sull'orbita: l'icona in una forma, piena nel primario quando è quella spiegata. */
@Composable
private fun FeatureChip(feature: BCWFeature, size: Dp, selected: Boolean, inner: Boolean, modifier: Modifier) {
    val s = Theme.scheme
    val chosen by animateFloatAsState(if (selected) 1f else 0f, Theme.motion.defaultSpatialSpec(), label = "chipChosen")
    val fill by animateColorAsState(if (selected) s.primary else if (inner) s.secondaryContainer else s.tertiaryContainer, Theme.motion.defaultEffectsSpec(), label = "chipFill")
    val ink by animateColorAsState(if (selected) s.onPrimary else if (inner) s.onSecondaryContainer else s.onTertiaryContainer, Theme.motion.defaultEffectsSpec(), label = "chipInk")
    val outline = s.primary
    // Più grande della forma: il contorno della scelta (4 dp attorno) resta dentro il livello.
    Box(modifier.size(size + 16.dp), contentAlignment = Alignment.Center) {
        Shaped(
            feature.shape, fill, size,
            Modifier
                .graphicsLayer {
                    val scale = 1f + 0.18f * chosen
                    scaleX = scale
                    scaleY = scale
                }
                .drawBehind {
                    if (chosen > 0.01f) scale(0.8f + 0.2f * chosen) {
                        drawShapeOutline(feature.shape, outline.copy(alpha = 0.4f * chosen.coerceIn(0f, 1f)), distance = 4.dp.toPx(), width = 2.dp.toPx())
                    }
                },
        ) { Icon(feature.icon, size = size * 0.46f, tint = ink) }
    }
}

/** Un cerchio con onde lungo il bordo (l'orbita esterna), centrato in zero: il raggio più esterno è `radius`. */
private fun wavyCircle(radius: Float, amplitude: Float, waves: Int): Path {
    val path = Path()
    val base = radius - amplitude
    val steps = max(90, waves * 16)
    for (step in 0..steps) {
        val t = step.toDouble() / steps * 2 * Math.PI
        val r = base + amplitude * sin(t * waves).toFloat()
        val x = r * cos(t).toFloat()
        val y = r * sin(t).toFloat()
        if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

// MARK: - Spiegazione

/**
 * La spiegazione della funzione scelta, sotto il titolo del passaggio: l'icona nella sua forma, titolo e
 * testo. È alta quanto la spiegazione più lunga, così cambiando funzione nulla si sposta. Funziona come
 * un carosello (iOS 4.1, richiesta dell'utente): si scorre di lato tra le funzioni, un tocco passa alla
 * successiva e la spiegazione scorre nel verso del cambio. Sotto, i puntini.
 */
@Composable
internal fun BCWFeatureCard(orbit: BCWOrbitState, autoAdvance: Boolean) {
    val reduced = Theme.reducedMotion
    val density = LocalDensity.current
    val shape = RoundedCornerShape(Theme.radii.xl)
    // Spostamento del dito sulla card: la spiegazione lo segue e, lasciata, esce da lì.
    var drag by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableStateOf<Pair<BCWFeature, Float>?>(null) }
    val returnSpec = Theme.motion.defaultSpatialSpec<Float>()
    val dragState = rememberDraggableState { delta -> drag += delta }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(shape).background(Theme.scheme.surfaceContainerLow)
                .draggable(
                    dragState, Orientation.Horizontal,
                    onDragStarted = { leaving = null },
                    onDragStopped = { velocity ->
                        val distance = drag
                        val threshold = with(density) { 56.dp.toPx() }
                        val fling = with(density) { 700.dp.toPx() }
                        val direction = when {
                            abs(distance) > threshold -> distance
                            abs(velocity) > fling && velocity * distance >= 0 -> velocity
                            else -> 0f
                        }
                        if (direction == 0f) {
                            animate(drag, 0f, animationSpec = returnSpec) { value, _ -> drag = value }
                        } else {
                            val forward = direction < 0
                            // Quella che esce resta dove l'ha lasciata il dito.
                            leaving = orbit.selected to distance
                            drag = 0f
                            orbit.show(if (forward) orbit.selected.next else orbit.selected.previous, forward = forward)
                        }
                    },
                )
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = androidx.compose.material3.ripple(), onClickLabel = "Funzione successiva") {
                    orbit.show(orbit.selected.next, forward = true)
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Funzione precedente") { orbit.show(orbit.selected.previous, forward = false); true },
                        CustomAccessibilityAction("Funzione successiva") { orbit.show(orbit.selected.next, forward = true); true },
                    )
                }
                .padding(16.dp),
        ) {
            // Tutte, invisibili: la card è alta quanto la più lunga.
            for (feature in BCWFeature.entries) FeatureExplanation(feature, Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {})
            AnimatedContent(
                orbit.selected,
                transitionSpec = { Transitions.sharedAxisX(if (orbit.forward) 1 else -1, reduced).using(null) },
                label = "bcwFeature",
            ) { feature ->
                FeatureExplanation(
                    feature,
                    Modifier.offset {
                        val moved = leaving?.takeIf { it.first == feature }?.second ?: if (feature == orbit.selected) drag else 0f
                        IntOffset(moved.roundToInt(), 0)
                    },
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Sempre lo stesso, anche dopo aver toccato un'icona (iOS 4.1, richiesta dell'utente).
            Text(
                "Tocca le icone per saperne di più", style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            FeatureDots(orbit, autoAdvance)
        }
    }
    // Uscita finita: lo spostamento lasciato non serve più.
    LaunchedEffect(orbit.selected) {
        delay(600)
        leaving = null
    }
}

/** Icona nella sua forma, titolo e testo di una funzione. */
@Composable
private fun FeatureExplanation(feature: BCWFeature, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Shaped(feature.shape, Theme.scheme.primaryContainer, 44.dp) {
            Icon(feature.icon, size = 22.dp, tint = Theme.scheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(feature.title, style = Theme.type.style(16, 600), color = Theme.scheme.onSurface)
            Text(feature.detail, style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
        }
    }
}

/**
 * Quale funzione è spiegata, tra tutte: la scelta è una pillola che, mentre le funzioni si alternano da
 * sole, si riempie nel tempo che resta (iOS 4.1, richiesta dell'utente). Si toccano anche i puntini.
 */
@Composable
private fun FeatureDots(orbit: BCWOrbitState, autoAdvance: Boolean) {
    val fill = rememberTimedFill(autoAdvance, orbit.selected)
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (feature in BCWFeature.entries) {
            val selected = orbit.selected == feature
            val width by animateDpAsState(if (selected) 24.dp else 6.dp, Theme.motion.defaultSpatialSpec(), label = "dot")
            Box(
                Modifier.height(24.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { orbit.show(feature) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(width).height(6.dp).clip(CircleShape).background(Theme.scheme.outlineVariant)) {
                    if (selected) {
                        Box(
                            Modifier.align(Alignment.CenterStart).height(6.dp)
                                .width(6.dp + 18.dp * fill.value).clip(CircleShape).background(Theme.scheme.primary),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Riempimento a tempo della funzione spiegata (da 0 a 1): riparte da vuoto a ogni cambio (`key`) e si
 * riempie in `INTERVAL_MS`, a tempo (non una molla: segna il tempo che manca al cambio). Con l'alternanza
 * ferma è pieno.
 */
@Composable
private fun rememberTimedFill(autoAdvance: Boolean, key: BCWFeature): Animatable<Float, *> {
    val fill = remember { Animatable(if (autoAdvance) 0f else 1f) }
    val settle = Theme.motion.defaultSpatialSpec<Float>()
    LaunchedEffect(key, autoAdvance) {
        if (autoAdvance) {
            fill.snapTo(0f)
            fill.animateTo(1f, tween(BCWOrbitState.INTERVAL_MS.toInt(), easing = LinearEasing))
        } else fill.animateTo(1f, settle)
    }
    return fill
}

// MARK: - Elenco (schermi larghi)

/**
 * Sugli schermi larghi, al posto della card con una funzione alla volta (iOS 4.1, richiesta dell'utente:
 * la colonna restava vuota): tutte le funzioni una sotto l'altra in una lista segmentata. Quella spiegata
 * nell'orbita è evidenziata e, mentre si alternano da sole, attorno alla sua forma si disegna un contorno
 * nel tempo che resta (con l'alternanza ferma è intero). Toccando una voce la si sceglie e l'alternanza si
 * ferma, come toccando le icone; la nuvola la fa ripartire.
 */
@Composable
internal fun BCWFeatureList(orbit: BCWOrbitState, autoAdvance: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (feature in BCWFeature.entries) FeatureListRow(feature, orbit, autoAdvance)
        }
        if (autoAdvanceAllowed) {
            Text("Tocca una funzione per fermarti lì", style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
private fun FeatureListRow(feature: BCWFeature, orbit: BCWOrbitState, autoAdvance: Boolean) {
    val s = Theme.scheme
    val selected = orbit.selected == feature
    val large = Theme.radii.li
    val small = Theme.radii.xs
    val first = feature == BCWFeature.entries.first()
    val last = feature == BCWFeature.entries.last()
    val shape = RoundedCornerShape(if (first) large else small, if (first) large else small, if (last) large else small, if (last) large else small)
    val background by animateColorAsState(if (selected) s.secondaryContainer else s.surfaceContainerLow, Theme.motion.defaultEffectsSpec(), label = "featureRow")
    val fill by animateColorAsState(if (selected) s.primary else s.surfaceContainerHighest, Theme.motion.defaultEffectsSpec(), label = "featureShape")
    Row(
        Modifier.fillMaxWidth().clip(shape).background(background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = androidx.compose.material3.ripple()) { orbit.show(feature) }
            .semantics { this.selected = selected; role = Role.Button }
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Shaped(feature.shape, fill, 44.dp) {
                Icon(feature.icon, size = 22.dp, tint = if (selected) s.onPrimary else s.onSurfaceVariant)
            }
            if (selected) TimedContour(feature.shape, autoAdvance, feature)
        }
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(feature.title, style = Theme.type.style(16, 600), color = if (selected) s.onSecondaryContainer else s.onSurface)
            Text(feature.detail, style = Theme.type.style(14), color = if (selected) s.onSecondaryContainer.copy(alpha = 0.8f) else s.onSurfaceVariant)
        }
    }
}

/** Il contorno della forma (a 4 dp) che si disegna nel tempo che resta al cambio, dall'alto in senso orario. */
@Composable
private fun TimedContour(shape: String, autoAdvance: Boolean, key: BCWFeature) {
    val fill = rememberTimedFill(autoAdvance, key)
    val color = Theme.scheme.primary
    Canvas(Modifier.size(44.dp)) {
        val path = ShapeContour.path(shape, size.width, 4.dp.toPx())
        val measure = PathMeasure()
        measure.setPath(path, false)
        val segment = Path()
        measure.getSegment(0f, measure.length * fill.value.coerceIn(0f, 1f), segment, true)
        drawPath(segment, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Il contorno di una forma di Material come un solo tracciato, in senso orario dal punto più in alto (con
 * `getSegment` si disegna a poco a poco): il bordo si cerca lungo raggi dal centro a passi uguali, quindi i
 * punti sono in ordine (le forme usate sono tutte stellate rispetto al centro). Il contorno sta a `gap`
 * dalla forma (grande `side`), lungo gli stessi raggi.
 */
private object ShapeContour {
    private const val COUNT = 240
    private val radii = HashMap<String, FloatArray>()

    fun path(name: String, side: Float, gap: Float): Path {
        val r = radii.getOrPut(name) { sample(name) }
        val path = Path()
        for (index in 0 until COUNT) {
            val angle = index.toDouble() / COUNT * 2 * Math.PI
            val radius = r[index] * side + gap
            val x = side / 2 + radius * sin(angle).toFloat()
            val y = side / 2 - radius * cos(angle).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    /** Distanza del bordo dal centro (forma di lato 1) lungo `COUNT` raggi, dall'alto in senso orario. */
    private fun sample(name: String): FloatArray {
        val polygon = ShapeNames.polygon(name)
        val points = ArrayList<Pair<Double, Float>>()
        for (cubic in polygon.cubics) {
            for (step in 0 until 16) {
                val t = step / 16f
                val u = 1 - t
                val x = u * u * u * cubic.anchor0X + 3 * u * u * t * cubic.control0X + 3 * u * t * t * cubic.control1X + t * t * t * cubic.anchor1X
                val y = u * u * u * cubic.anchor0Y + 3 * u * u * t * cubic.control0Y + 3 * u * t * t * cubic.control1Y + t * t * t * cubic.anchor1Y
                val dx = x - 0.5f
                val dy = y - 0.5f
                // Angolo dall'alto in senso orario (y verso il basso).
                var angle = atan2(dx.toDouble(), -dy.toDouble())
                if (angle < 0) angle += 2 * Math.PI
                points += angle to hypot(dx, dy)
            }
        }
        points.sortBy { it.first }
        val result = FloatArray(COUNT)
        if (points.isEmpty()) return result.also { it.fill(0.5f) }
        var cursor = 0
        for (index in 0 until COUNT) {
            val angle = index.toDouble() / COUNT * 2 * Math.PI
            while (cursor < points.size && points[cursor].first < angle) cursor++
            val after = points[cursor % points.size]
            val before = points[(cursor - 1 + points.size) % points.size]
            val a0 = before.first
            var a1 = after.first
            var target = angle
            if (a1 < a0) a1 += 2 * Math.PI
            if (target < a0) target += 2 * Math.PI
            val span = a1 - a0
            val f = if (span <= 1e-9) 0.0 else ((target - a0) / span).coerceIn(0.0, 1.0)
            result[index] = (before.second + (after.second - before.second) * f).toFloat()
        }
        return result
    }
}
