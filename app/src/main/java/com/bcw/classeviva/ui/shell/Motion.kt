package com.bcw.classeviva.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.ReadOnlyComposable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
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

/**
 * Transizioni di Material 3 (asse condiviso, dissolvenza incrociata), come `Motion.swift` dell'app,
 * per i contenuti dentro una pagina. Le pagine di una scheda usano [PageMotion] e [PredictiveBack].
 */
object Transitions {
    /** Asse condiviso X: giorni, schede dei Voti, passaggi dell'introduzione. `dir` = +1 avanti, -1 indietro. */
    fun sharedAxisX(dir: Int, reduced: Boolean = false): ContentTransform {
        if (reduced) return fadeIn(tween(150)) togetherWith fadeOut(tween(100))
        return (axisSlideIn(dir) + fadeIn(pageFade(entering = true))) togetherWith (axisSlideOut(dir) + fadeOut(pageFade(entering = false)))
    }

    /**
     * Cambio del giorno scelto (Dashboard, Orario): asse condiviso nel verso del cambio. Con `dir` 0
     * (giorno chiesto da un collegamento mentre la scheda non era in vista) senza transizione: la
     * scheda compare già sul giorno.
     */
    fun dayChange(dir: Int, reduced: Boolean = false): ContentTransform =
        if (dir == 0) EnterTransition.None togetherWith ExitTransition.None else sharedAxisX(dir, reduced)

    /** Come [dayChange], ma solo lo scorrimento: la dissolvenza la fa la pagina con [pageFade] (vedi [AxisContent]). */
    fun daySlide(dir: Int, reduced: Boolean = false): ContentTransform =
        if (dir == 0 || reduced) EnterTransition.None togetherWith ExitTransition.None else axisSlideIn(dir) togetherWith axisSlideOut(dir)

    /** La dissolvenza dell'asse condiviso per chi la disegna da sé: chi esce svanisce subito, chi entra compare dopo. */
    fun pageFade(entering: Boolean, reduced: Boolean = false): FiniteAnimationSpec<Float> = when {
        reduced -> tween(if (entering) 150 else 100)
        entering -> tween(210, delayMillis = 60, easing = LinearOutSlowInEasing)
        else -> tween(90, easing = FastOutSlowInEasing)
    }

    private fun axisSlideIn(dir: Int) = slideInHorizontally(axisSpring) { (it * 0.18f * (if (dir < 0) -1 else 1)).toInt() }
    private fun axisSlideOut(dir: Int) = slideOutHorizontally(axisSpring) { (-it * 0.18f * (if (dir < 0) -1 else 1)).toInt() }
    private val axisSpring = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 700f)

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
 * Contenuto di una pagina che cambia di lato con l'asse condiviso (giorni, settimane, schede dei Voti): mentre scorre arriva
 * fino ai bordi dello schermo. `AnimatedContent` da solo lo taglia alla sua larghezza, cioè al margine della pagina, finché
 * l'animazione non è finita (visto dall'utente scorrendo in fretta tra i giorni). In altezza invece va tagliato, perché
 * l'altezza si anima e sotto può esserci altro.
 *
 * Un contenuto che si sposta anche dentro la sua pagina (il dito nel cambio di giorno) non deve usare `fadeIn` e `fadeOut`:
 * mentre è semitrasparente un livello è tagliato alla sua misura, quindi la trasparenza va data al contenuto già spostato
 * (`daySlide`, `pageFade`, `SwipedDay`).
 */
@Composable
fun <S> AxisContent(
    target: S, label: String, modifier: Modifier = Modifier, transform: AnimatedContentTransitionScope<S>.() -> ContentTransform, content: @Composable AnimatedContentScope.(S) -> Unit,
) {
    val change = updateTransition(target, label)
    change.AnimatedContent(
        modifier.drawWithContent {
            if (change.currentState == change.targetState) drawContent()
            else clipRect(left = -size.width * 2, right = size.width * 3) { this@drawWithContent.drawContent() }
        },
        transitionSpec = { transform() using SizeTransform(clip = false) },
        content = content,
    )
}

/**
 * Passaggio tra le pagine di una scheda come nelle app di sistema di Android (richiesta dell'utente,
 * dicembre 2026, con la registrazione delle Impostazioni di un Pixel 9 Pro come riferimento): sono le
 * animazioni `activity_open_*` e `activity_close_*` di Android 14 e successivi, misurate fotogramma
 * per fotogramma sulla registrazione.
 *
 * Avanti: la pagina nuova arriva da destra (dal 10% della larghezza) sopra quella di prima e compare
 * in 83 ms dopo 50 ms; quella di prima scivola del 10% a sinistra e resta sotto, intera. Indietro: la
 * pagina che si chiude resta sopra, scivola del 10% a destra e sparisce in 83 ms dopo 35 ms, mentre
 * quella sotto rientra da sinistra. Tutto in 450 ms con la curva enfatizzata di Android.
 * Con le animazioni ridotte resta una dissolvenza breve, senza movimento.
 */
object PageMotion {
    const val DURATION = 450
    const val SHIFT = 0.1f
    const val ENTER_FADE_DELAY = 50
    const val EXIT_FADE_DELAY = 35
    const val FADE = 83
    const val REDUCED = 150

    /**
     * `fast_out_extra_slow_in` di Android, la curva "enfatizzata" di Material 3. È un tracciato di due
     * cubiche unite in (1/6, 0,4): la prima è l'enfatizzata accelerata (0,3; 0; 0,8; 0,15), la seconda
     * l'enfatizzata decelerata (0,05; 0,7; 0,1; 1). Composta così, senza `PathEasing`, che usa una
     * libreria nativa assente nelle prove.
     */
    val Emphasized: Easing = object : Easing {
        private val split = 1f / 6f
        private val accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
        private val decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        override fun transform(fraction: Float): Float = when {
            fraction <= 0f -> 0f
            fraction >= 1f -> 1f
            fraction < split -> 0.4f * accelerate.transform(fraction / split)
            else -> 0.4f + 0.6f * decelerate.transform((fraction - split) / (1f - split))
        }
    }

    /** Opacità di una dissolvenza lineare di [FADE] ms che parte dopo [delay] ms, al tempo [ms]. */
    fun fade(ms: Float, delay: Int): Float = ((ms - delay) / FADE).coerceIn(0f, 1f)
}

/**
 * Gesto "indietro" predittivo come tra due attività di Android 16 (misurato sulla stessa registrazione).
 * La pagina che si chiude diventa una scheda al centro, con gli angoli dello schermo, che si
 * rimpicciolisce fino all'85% seguendo il dito con la curva del gesto di Android e lo segue anche in
 * verticale, frenata e mai oltre 8 dp dal bordo. Dietro, la pagina sotto è più piccola ancora (90%
 * della scheda) e spostata di 96 dp a sinistra: se ne vede una striscia sul bordo, con le icone e le
 * prime lettere. Intorno c'è lo sfondo scuro ([backdrop]).
 * Al rilascio la scheda scivola a destra e sparisce in 60 ms, mentre la pagina sotto cresce fino a
 * riempire lo schermo e perde gli angoli (300 ms, curva enfatizzata). Annullato, il gesto torna a zero
 * e la scheda si riallarga.
 */
object PredictiveBack {
    const val SCALE = 0.85f
    const val BELOW_SCALE = 0.9f
    val BELOW_SHIFT: Dp = 96.dp
    val MARGIN: Dp = 8.dp
    /** Angoli delle schede se lo schermo non dice i suoi (Android 12 e successivi lo dicono). */
    val CORNER: Dp = 28.dp
    const val COMMIT = 300
    const val CANCEL = 250
    /** La scheda che si chiude sparisce nel primo quinto del rilascio (opacità 1 - 5t, come Android). */
    const val CLOSING_FADE = 5f
    /** Velo sulla pagina sotto, solo nel tema chiaro (in quello scuro Android non la vela). */
    const val SCRIM_LIGHT = 0.2f
    /** Opacità della pagina che si chiude, a gesto pieno, con le animazioni ridotte. */
    const val REDUCED_ALPHA = 0.5f

    /** `BACK_GESTURE` di Android: l'avanzamento grezzo del gesto diventa subito visibile. */
    val GestureEasing: Easing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

    fun eased(progress: Float): Float = GestureEasing.transform(progress.coerceIn(0f, 1f))

    /** Scala della scheda che si chiude per un avanzamento grezzo del gesto. */
    fun scale(progress: Float): Float = 1f - (1f - SCALE) * eased(progress)

    /** Angoli della scheda: crescono in fretta all'inizio del gesto (sui telefoni coincidono con lo schermo). */
    fun corner(radius: Float, progress: Float): Float = radius * (eased(progress) * 3f).coerceAtMost(1f)

    /**
     * Spostamento verticale della scheda (px) quando il dito si sposta di [dy] dall'inizio del gesto:
     * frenato (fino a metà altezza) e limitato in modo che la scheda resti a [margin] dal bordo.
     */
    fun shiftY(height: Float, scale: Float, dy: Float, margin: Float): Float {
        val half = height / 2f
        if (half <= 0f || dy == 0f) return 0f
        val ratio = min(half, abs(dy)) / half
        val eased = 1f - (1f - ratio) * (1f - ratio)
        return max(0f, (height - height * scale) / 2f - margin) * eased * sign(dy)
    }

    /** Sfondo intorno alle schede: scuro come su Android, ma dai ruoli del tema (mai nero puro). */
    val backdrop: Color
        @Composable @ReadOnlyComposable get() = if (Theme.isDark) Theme.scheme.surfaceContainerLowest else Theme.scheme.surfaceDim
}
