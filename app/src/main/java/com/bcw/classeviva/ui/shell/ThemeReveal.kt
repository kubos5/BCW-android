package com.bcw.classeviva.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.BCWTheme
import com.bcw.classeviva.ui.theme.ColorSwap
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Durata e curva del cerchio, come `revealTheme` del web. */
private const val REVEAL_DURATION = 1150
private val revealEasing = CubicBezierEasing(0.42f, 0f, 0.18f, 1f)

/** Opacità dell'anello lungo il cerchio: compare, resta un po' e svanisce (come sul web). */
private fun ringAlpha(t: Float): Float = when {
    t < 0.12f -> 0.5f * t / 0.12f
    t < 0.6f -> 0.5f - 0.2f * (t - 0.12f) / 0.48f
    else -> 0.3f * (1f - (t - 0.6f) / 0.4f)
}.coerceIn(0f, 1f)

/**
 * Il cambio di tema con un cerchio che si allarga dal punto toccato (come `revealTheme` del web). Sul bordo
 * un anello del nuovo colore primario separa il dentro dal fuori: nasce spesso e si assottiglia.
 *
 * Dentro e fuori dal cerchio c'è la stessa schermata, dal vivo: niente fotografie (richiesta dell'utente,
 * 5.0). A ogni fotogramma si disegna una volta con i colori di prima, su tutto lo schermo, e una con quelli
 * nuovi dentro al cerchio. La schermata è composta una volta sola, con il tema nuovo; i colori di prima li
 * rimette [RecolorCanvas] mentre si disegna. Così animazioni, scorrimento e tocchi continuano da tutte e due
 * le parti, sempre allo stesso punto.
 *
 * Un cerchio nuovo può partire mentre altri si stanno ancora allargando: ognuno ricorda che cosa c'era prima
 * di lui ([Look]) e si disegnano uno sopra l'altro, dal più vecchio al più nuovo.
 */
@Stable
class ThemeReveal(private val scope: CoroutineScope) {
    /** Una schermata intera con i suoi colori: [page] è 0 per l'app, altrimenti l'apertura dell'introduzione. */
    class Look(val page: Int, val colors: BCWColors)

    /** Un cerchio che si allarga da [origin], e ciò che sta coprendo. */
    inner class Circle(val origin: Offset, val before: Look) {
        internal val progress = Animatable(0f)
        /** Distanza dell'angolo più lontano: a quel raggio il cerchio copre tutto lo schermo. */
        private val far = size.toRect().run { listOf(topLeft, topRight, bottomLeft, bottomRight) }.maxOf { (it - origin).getDistance() }
        private val path = Path()
        private var swapFrom: BCWColors? = null
        private var swap: ColorSwap? = null

        private val eased get() = revealEasing.transform(progress.value)
        internal val covers get() = progress.value > 0f && eased * far >= far - 1f

        private fun DrawScope.radius() = 0.5f + eased * (far + 8.dp.toPx())

        internal fun DrawScope.hole(): Path = path.apply {
            rewind()
            addOval(Rect(origin, radius()))
        }

        internal fun DrawScope.ring(colors: BCWColors) {
            // Il tratto è centrato sul bordo del cerchio: metà sopra la schermata di prima, metà sopra la nuova.
            val width = (26f + (2f - 26f) * eased).dp.toPx()
            drawCircle(colors.scheme.primary.copy(alpha = ringAlpha(progress.value)), radius(), origin, style = Stroke(width))
        }

        /** Come tornare ai colori di prima da quelli con cui la schermata è composta adesso (`null` = sono gli stessi). */
        internal fun swap(now: BCWColors): ColorSwap? {
            if (swapFrom !== now) {
                swapFrom = now
                swap = ColorSwap(now, before.colors, previous = circles.last().before.takeIf { it.page == before.page }?.colors).takeIf { !it.isIdentity }
            }
            return swap
        }
    }

    /** I cerchi che si stanno allargando, dal primo partito. */
    val circles = mutableStateListOf<Circle>()
    /** Le introduzioni che non sono più aperte ma che un cerchio non ha ancora coperto del tutto. */
    val leaving: List<Int> get() = circles.map { it.before.page }.filter { it != APP && it != page() }.distinct()

    /** La schermata aperta e i suoi colori, dalle impostazioni di adesso. */
    internal var page: () -> Int = { APP }
    internal var colors: () -> BCWColors? = { null }
    internal var reduced = false

    internal var size = Size.Zero
    /** I colori con cui ogni schermata è composta. */
    private val composed = HashMap<Int, BCWColors>()
    /** La schermata che si sta disegnando: le altre, composte anche loro, saltano il giro. */
    private var drawing = APP
    private val recolor = RecolorCanvas()
    private val recolorCanvas = Canvas(recolor)

    /** Applica [change] con un cerchio da [point] (o dal centro). Con le animazioni ridotte il cambio è immediato. */
    fun start(point: Offset?, change: () -> Unit) {
        val now = colors()
        if (reduced || size.isEmpty() || now == null) return change()
        val circle = Circle(point ?: size.center, Look(page(), now))
        change()
        circles += circle
        scope.launch {
            // Nel primo fotogramma la schermata si ricompone con il tema nuovo, e può essere lungo: il
            // cerchio parte da quello dopo, altrimenti salterebbe l'inizio.
            withFrameNanos {}
            circle.progress.animateTo(1f, tween(REVEAL_DURATION, easing = LinearEasing))
            // Ha coperto tutto: ciò che stava sotto, con i cerchi partiti prima, non si vede più.
            circles.removeRange(0, circles.indexOf(circle) + 1)
        }
    }

    internal fun ContentDrawScope.draw() {
        // Sotto un cerchio che copre già tutto lo schermo non c'è niente da disegnare.
        val first = circles.indexOfLast { it.covers }
        for (i in first..circles.lastIndex) {
            val circle = circles.getOrNull(i)
            // Ciò che il cerchio scopre: quello che c'era prima del cerchio dopo, o la schermata di adesso.
            val before = circles.getOrNull(i + 1)
            if (circle == null || i == first) look(before)
            else with(circle) {
                clipPath(hole()) { this@draw.look(before) }
                ring(before?.before?.colors ?: composed[page()] ?: this.before.colors)
            }
        }
    }

    /** La schermata com'era prima di [circle], o quella di adesso. */
    private fun ContentDrawScope.look(circle: Circle?) {
        drawing = circle?.before?.page ?: page()
        val swap = composed[drawing]?.let { circle?.swap(it) }
        if (swap == null) return drawContent()
        val canvas = drawContext.canvas
        recolor.with(canvas.nativeCanvas, swap) {
            drawContext.canvas = recolorCanvas
            try {
                drawContent()
            } finally {
                drawContext.canvas = canvas
            }
        }
    }

    /** Dove i cerchi si allargano: dentro ci sono le schermate ([Page]), una sola aperta. */
    @Composable
    fun Host(content: @Composable BoxScope.() -> Unit) {
        Box(Modifier.fillMaxSize().onSizeChanged { size = it.toSize() }.drawWithContent { draw() }, content = content)
    }

    /**
     * Una schermata intera, con il suo tema. Quelle non aperte (l'app sotto l'introduzione, un'introduzione che
     * un cerchio sta coprendo) restano composte ma non ricevono tocchi e per TalkBack non esistono.
     */
    @Composable
    fun Page(id: Int, settings: ThemeSettings, content: @Composable BoxScope.() -> Unit) {
        val open = id == page()
        BCWTheme(settings) {
            val colors = Theme.colors
            SideEffect { composed[id] = colors }
            DisposableEffect(id) { onDispose { composed.remove(id) } }
            CompositionLocalProvider(LocalContentColor provides colors.scheme.onSurface) {
                Box(
                    Modifier.fillMaxSize().zIndex(if (open) 1f else 0f)
                        .drawWithContent { if (drawing == id) drawContent() }
                        .background(colors.scheme.surface)
                        // Ferma i tocchi: alle schermate sotto non arrivano.
                        .pointerInput(Unit) {}
                        .then(if (open) Modifier else Modifier.clearAndSetSemantics {}),
                    content = content,
                )
            }
        }
    }

    companion object {
        /** La pagina dell'app; le introduzioni sono 1, 2, 3… ([UiController.onboardingOpening]). */
        const val APP = 0
    }
}

/**
 * Colori che non dipendono dal tema (i campioni dell'introduzione): un cerchio non li cambia, anche se
 * coincidono con quelli del tema scelto.
 */
fun Modifier.keepsOwnColors(): Modifier = drawWithContent {
    val canvas = drawContext.canvas.nativeCanvas
    if (canvas is RecolorCanvas) canvas.keepingColors { drawContent() } else drawContent()
}
