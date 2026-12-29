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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.bcw.classeviva.ui.theme.rememberThemeColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Durata e curva del cerchio, come `revealTheme` del web. */
private const val REVEAL_DURATION = 1150
/** Quanto ci mettono i componenti ad arrivare ai colori nuovi, dopo la ricomposizione alla fine dei cerchi (nanosecondi). */
private const val SETTLE_DURATION = 500_000_000L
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
 * nuovi dentro al cerchio. La schermata è composta una volta sola; gli altri colori li mette [RecolorCanvas]
 * mentre si disegna. Così animazioni, scorrimento e tocchi continuano da tutte e due le parti, sempre allo
 * stesso punto.
 *
 * Finché c'è un cerchio la schermata resta composta con il tema che aveva: ricomporla tutta con quello nuovo
 * la fermava per circa 80 ms a ogni tocco (Pixel 9 Pro), proprio mentre il cerchio partiva. Si ricompone una
 * volta sola a cerchi finiti, quando sullo schermo i colori sono già quelli.
 *
 * Un cerchio nuovo può partire mentre altri si stanno ancora allargando: ognuno ricorda che cosa c'era prima
 * di lui ([Look]) e si disegnano uno sopra l'altro, dal più vecchio al più nuovo.
 */
@Stable
class ThemeReveal(private val scope: CoroutineScope) {
    /** Una schermata intera con i suoi colori: [page] è 0 per l'app, altrimenti l'apertura dell'introduzione. */
    class Look(val page: Int, val colors: BCWColors) {
        private var composed: BCWColors? = null
        private var fading: BCWColors? = null
        private var swap: ColorSwap? = null

        /** Come arrivare a questi colori da quelli con cui la schermata è composta (`null` = sono gli stessi). */
        internal fun swap(from: Composed): ColorSwap? {
            if (composed !== from.colors || fading !== from.fading) {
                composed = from.colors
                fading = from.fading
                swap = if (from.colors === colors && from.fading == null) null
                else ColorSwap(from.colors, colors, from.fading).takeIf { from.fading != null || !it.isIdentity }
            }
            return swap
        }
    }

    /**
     * I colori di una schermata: quelli con cui è composta ([colors]) e quelli che deve avere ([goal]). Appena
     * ricomposta, [fading] sono i colori che aveva: alcuni componenti di Material ci mettono un po' a lasciarli.
     */
    internal class Composed(var colors: BCWColors, var goal: BCWColors) {
        var fading: BCWColors? = null
    }

    /** Un cerchio che si allarga da [origin], e ciò che sta coprendo. */
    inner class Circle(val origin: Offset, val before: Look) {
        internal val progress = Animatable(0f)
        /** Passato il fotogramma del tocco si comincia a disegnarlo. */
        internal var ready by mutableStateOf(false)
        /** Distanza dell'angolo più lontano: a quel raggio il cerchio copre tutto lo schermo. */
        private val far = size.toRect().run { listOf(topLeft, topRight, bottomLeft, bottomRight) }.maxOf { (it - origin).getDistance() }
        private val path = Path()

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
    }

    /** I cerchi che si stanno allargando, dal primo partito. */
    val circles = mutableStateListOf<Circle>()
    /** Le introduzioni che non sono più aperte ma che un cerchio non ha ancora coperto del tutto. */
    val leaving: List<Int> get() = circles.map { it.before.page }.filter { it != APP && it != page() }.distinct()

    /** C'è almeno un cerchio: le schermate non si ricompongono con il tema nuovo. */
    internal val moving by derivedStateOf { circles.isNotEmpty() }
    /** Appena ricomposta: i componenti stanno ancora passando ai colori nuovi. */
    private var settling = false
    /** Il fotogramma in cui [settling] è arrivato: chi disegna lo segue, così si ridisegna a ognuno. */
    private var frame by mutableLongStateOf(0L)

    /** La schermata aperta, le sue impostazioni e i suoi colori, letti in questo momento. */
    internal var page: () -> Int = { APP }
    internal var settings: () -> ThemeSettings = { ThemeSettings() }
    internal var colors: () -> BCWColors? = { null }
    internal var reduced = false

    internal var size = Size.Zero
    private val composed = HashMap<Int, Composed>()
    /** La schermata aperta come deve essere adesso, dentro all'ultimo cerchio. */
    private var latest: Look? = null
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
            // Nel primo fotogramma può comporsi una schermata intera (l'introduzione che si apre), ed essere
            // lungo: il cerchio parte da quello dopo, altrimenti salterebbe l'inizio.
            withFrameNanos {}
            circle.ready = true
            circle.progress.animateTo(1f, tween(REVEAL_DURATION, easing = LinearEasing))
            settling = circles.last() === circle
            // Ha coperto tutto: ciò che stava sotto, con i cerchi partiti prima, non si vede più.
            circles.removeRange(0, circles.indexOf(circle) + 1)
            if (settling) settle()
        }
    }

    /**
     * Tolto l'ultimo cerchio la schermata si ricompone con il tema nuovo. Ciò che anima da sé il proprio colore
     * riparte da quello vecchio: per un momento si disegna ancora attraverso [RecolorCanvas], che lo porta
     * subito a quello nuovo.
     */
    private suspend fun settle() {
        val start = withFrameNanos { it }
        while (frame - start < SETTLE_DURATION) withFrameNanos { frame = it }
        settling = false
        for (page in composed.values) page.fading = null
        frame++
    }

    internal fun ContentDrawScope.draw() {
        frame
        // Sotto un cerchio che copre già tutto lo schermo non c'è niente da disegnare.
        val first = circles.indexOfLast { it.covers }
        for (i in first..circles.lastIndex) {
            val circle = circles.getOrNull(i)
            // Ciò che il cerchio scopre: quello che c'era prima del cerchio dopo, o la schermata di adesso.
            val before = circles.getOrNull(i + 1)
            if (circle == null || i == first) look(before)
            // Al fotogramma del tocco basta l'aggiornamento della schermata: quello che il cerchio scopre si prepara
            // nel successivo, a cerchio ancora chiuso.
            else if (circle.ready) with(circle) {
                clipPath(hole()) { this@draw.look(before) }
                ring(before?.before?.colors ?: composed[page()]?.goal ?: this.before.colors)
            }
        }
    }

    /** La schermata com'era prima di [circle], o quella di adesso. */
    private fun ContentDrawScope.look(circle: Circle?) {
        val look = circle?.before ?: latest()
        drawing = look?.page ?: page()
        val swap = composed[drawing]?.let { look?.swap(it) } ?: return drawContent()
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

    private fun latest(): Look? {
        val page = page()
        val goal = composed[page]?.goal ?: return null
        return latest?.takeIf { it.page == page && it.colors === goal } ?: Look(page, goal).also { latest = it }
    }

    /** Dove i cerchi si allargano: dentro ci sono le schermate ([Page]), una sola aperta. */
    @Composable
    fun Host(content: @Composable BoxScope.() -> Unit) {
        Box(Modifier.fillMaxSize().onSizeChanged { size = it.toSize() }.drawWithContent { draw() }, content = content)
    }

    /**
     * Una schermata intera, con il suo tema. Quelle non aperte (l'app sotto l'introduzione, un'introduzione che
     * un cerchio sta coprendo) restano composte ma non ricevono tocchi e per TalkBack non esistono. I colori di
     * [settings] valgono per la schermata aperta, e a cerchi finiti; fino ad allora li mette chi disegna.
     */
    @Composable
    fun Page(id: Int, settings: ThemeSettings, content: @Composable BoxScope.() -> Unit) {
        val open = id == page()
        val shown = settings.withColorsOf(heldWhile(!open || moving, settings))
        val goal = rememberThemeColors(settings)
        val colors = rememberThemeColors(shown)
        SideEffect {
            val now = composed.getOrPut(id) { Composed(colors, goal) }
            if (now.colors !== colors) now.fading = now.colors.takeIf { settling }
            now.colors = colors
            now.goal = goal
        }
        DisposableEffect(id) { onDispose { composed.remove(id) } }
        BCWTheme(shown) {
            CompositionLocalProvider(LocalContentColor provides Theme.scheme.onSurface) {
                Box(
                    Modifier.fillMaxSize().zIndex(if (open) 1f else 0f)
                        .drawWithContent { if (drawing == id) drawContent() }
                        .background(Theme.scheme.surface)
                        // Ferma i tocchi: alle schermate sotto non arrivano.
                        .pointerInput(Unit) {}
                        .then(if (open) Modifier else Modifier.clearAndSetSemantics {}),
                    content = content,
                )
            }
        }
    }

    /** [content] con il tema di adesso, anche durante un cerchio: per i dialoghi, che stanno in una finestra a parte. */
    @Composable
    fun Current(content: @Composable () -> Unit) = BCWTheme(settings(), content)

    companion object {
        /** La pagina dell'app; le introduzioni sono 1, 2, 3… ([UiController.onboardingOpening]). */
        const val APP = 0
    }
}

/** [value], ma fermo all'ultimo di prima finché [held] è vero. */
@Composable
internal fun <T> heldWhile(held: Boolean, value: T): T {
    val last = remember { arrayOf<Any?>(value) }
    if (!held) last[0] = value
    @Suppress("UNCHECKED_CAST")
    return last[0] as T
}

/**
 * Colori che non dipendono dal tema (i campioni dell'introduzione): un cerchio non li cambia, anche se
 * coincidono con quelli del tema scelto.
 */
fun Modifier.keepsOwnColors(): Modifier = drawWithContent {
    val canvas = drawContext.canvas.nativeCanvas
    if (canvas is RecolorCanvas) canvas.keepingColors { drawContent() } else drawContent()
}
