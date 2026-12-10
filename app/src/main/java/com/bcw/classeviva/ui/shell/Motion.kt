package com.bcw.classeviva.ui.shell

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.bcw.classeviva.ui.theme.Theme
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.KeyframesSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Colore che passa da [off] a [on] con l'animazione degli effetti quando cambia [active] (pagina scorsa,
 * giorno scelto), ma che segue subito un cambio di tema (chiaro e scuro, accento, contrasto).
 * `animateColorAsState` animava anche quello: per qualche fotogramma la barra in alto restava del tema
 * di prima, un lampo chiaro sopra la pagina già scura. Va letto nel disegno (`drawBehind`), così
 * l'animazione ridisegna senza ricomporre.
 */
@Composable
fun animateStateColor(active: Boolean, off: Color, on: Color, label: String = "stateColor"): State<Color> {
    val fraction = animateFloatAsState(if (active) 1f else 0f, Theme.motion.defaultEffectsSpec(), label = label)
    val colors = rememberUpdatedState(off to on)
    return remember { derivedStateOf { lerp(colors.value.first, colors.value.second, fraction.value) } }
}

/**
 * Rotazione infinita e lenta, in gradi (un giro ogni `periodMillis`), per le forme decorative: va letta
 * nel disegno, così la forma gira senza ricomporre niente. Con le animazioni ridotte resta ferma a 0 e
 * non c'è nessuna animazione che chiede fotogrammi a vuoto.
 */
@Composable
fun rememberSpin(periodMillis: Int, reverse: Boolean = false): State<Float> {
    if (Theme.reducedMotion) return remember { mutableFloatStateOf(0f) }
    val turn = rememberInfiniteTransition(label = "spin")
    return turn.animateFloat(0f, if (reverse) -360f else 360f, infiniteRepeatable(tween(periodMillis, easing = LinearEasing)), label = "spin")
}

/** Transizioni di Material 3 (asse condiviso, dissolvenza incrociata), come `Motion.swift` dell'app. */
object Transitions {
    /** Asse condiviso X: giorni, schede dei Voti, pagine avanti e indietro. `dir` = +1 avanti, -1 indietro. */
    fun sharedAxisX(dir: Int, reduced: Boolean = false): ContentTransform {
        if (reduced) return fadeIn(tween(150)) togetherWith fadeOut(tween(100))
        val d = if (dir < 0) -1 else 1
        val slide = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 700f)
        return (slideInHorizontally(slide) { (it * 0.18f * d).toInt() } + fadeIn(tween(210, delayMillis = 60, easing = LinearOutSlowInEasing))) togetherWith
            (slideOutHorizontally(slide) { (-it * 0.18f * d).toInt() } + fadeOut(tween(90, easing = FastOutSlowInEasing)))
    }

    /**
     * Cambio del giorno scelto (Dashboard, Orario): asse condiviso nel verso del cambio. Con `dir` 0
     * (giorno chiesto da un collegamento mentre la scheda non era in vista) senza transizione: la
     * scheda compare già sul giorno.
     */
    fun dayChange(dir: Int, reduced: Boolean = false): ContentTransform =
        if (dir == 0) EnterTransition.None togetherWith ExitTransition.None else sharedAxisX(dir, reduced)

    /** Asse condiviso Y (es. passaggi dell'introduzione). */
    fun sharedAxisY(dir: Int, reduced: Boolean = false): ContentTransform {
        if (reduced) return fadeIn(tween(150)) togetherWith fadeOut(tween(100))
        val d = if (dir < 0) -1 else 1
        val slide = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 600f)
        return (slideInVertically(slide) { (it * 0.12f * d).toInt() } + fadeIn(tween(210, delayMillis = 60))) togetherWith
            (slideOutVertically(slide) { (-it * 0.12f * d).toInt() } + fadeOut(tween(90)))
    }

    /** Dissolvenza incrociata di M3: contenuti senza relazione (ricerca, Lista/Giorno, schede). */
    fun fadeThrough(reduced: Boolean = false): ContentTransform {
        if (reduced) return fadeIn(tween(150)) togetherWith fadeOut(tween(100))
        return (fadeIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing)) + scaleIn(tween(210, delayMillis = 90, easing = LinearOutSlowInEasing), initialScale = 0.94f)) togetherWith
            fadeOut(tween(90, easing = FastOutSlowInEasing))
    }
}

/**
 * Gesto "indietro" predittivo verso la pagina sotto (specifiche di Android, "full screen surface"):
 * la pagina in vista si restringe al 90% verso il bordo destro e prende gli angoli arrotondati, la
 * pagina sotto passa dal 110% al 100% e compare dopo il 35% del gesto, velata. Il gesto copre la
 * prima parte della transizione (`SPAN`); al rilascio il resto la fa sparire e toglie il velo.
 * Tempi lineari: la transizione è "cercata" dal dito, la curva è già nel progresso del gesto.
 */
object PredictiveBack {
    const val DURATION = 600
    const val SPAN = 0.7f
    const val SCRIM = 0.32f
    val CORNER: Dp = 32.dp
    private const val HELD = (DURATION * SPAN).toInt()

    fun transform(): ContentTransform {
        val enter = scaleIn(
            keyframes { durationMillis = DURATION; 1.1f at 0 using LinearEasing; 1f at HELD },
            initialScale = 1.1f,
        ) + fadeIn(keyframes { durationMillis = DURATION; 0f at 0; 0f at (HELD * 0.35f).toInt() using LinearEasing; 1f at HELD })
        val exit = scaleOut(
            keyframes { durationMillis = DURATION; 1f at 0 using LinearEasing; 0.9f at HELD },
            targetScale = 0.9f, transformOrigin = TransformOrigin(1f, 0.5f),
        ) + fadeOut(keyframes { durationMillis = DURATION; 1f at 0; 1f at HELD using LinearEasing; 0f at DURATION })
        // La pagina sotto resta sotto quella che esce.
        return (enter togetherWith exit).apply { targetContentZIndex = -1f }
    }

    fun cornerFrames(): KeyframesSpec<Dp> = keyframes { durationMillis = DURATION; 0.dp at 0 using LinearEasing; CORNER at HELD }

    fun scrimFrames(): KeyframesSpec<Float> = keyframes { durationMillis = DURATION; SCRIM at 0; SCRIM at HELD using LinearEasing; 0f at DURATION }
}
