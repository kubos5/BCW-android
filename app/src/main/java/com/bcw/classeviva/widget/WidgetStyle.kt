package com.bcw.classeviva.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider as GlanceColor
import com.bcw.classeviva.R
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.CornerStyle
import com.bcw.classeviva.ui.theme.RoundedText
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.ToneColors

/** Sfondo del widget, scelto per ogni widget (tieni premuto il widget › Personalizza), come su iOS. */
enum class WidgetBackground(val title: String) {
    /** Quello di sempre: la superficie del tema, chiara o scura come il telefono. */
    system("Predefinito"),

    /** Il colore del tema (il tono di "Tonale" in Aspetto), con il resto del widget in tinta. */
    theme("Colore del tema");

    companion object {
        fun of(value: String?): WidgetBackground = entries.firstOrNull { it.name == value } ?: system
    }
}

/** La tinta di una materia nel tema di questi ruoli. */
fun WidgetTint.on(roles: WidgetRoles): Color = if (roles.isDark) dark else light

/** Colore con trasparenza mescolato sopra un fondo (come `color-mix` del CSS). */
internal fun Color.over(base: Color, amount: Float): Color = Color(
    red = red * amount + base.red * (1 - amount), green = green * amount + base.green * (1 - amount),
    blue = blue * amount + base.blue * (1 - amount), alpha = 1f,
)

/**
 * I ruoli di Material 3 del tema per i widget (chiaro o scuro), come `WidgetPalette` di iOS. Con lo
 * sfondo "Colore del tema", in chiaro la superficie diventa il contenitore secondario (il tono del
 * pulsante "Tonale" in Aspetto, scelta dell'utente su iOS: il primario era troppo acceso) e le card
 * sono veli del colore del testo; primario e contenitore primario restano, per la lezione in corso.
 * In scuro lo sfondo resta quello dell'app (scelta dell'utente: i contenitori erano troppo chiari).
 */
class WidgetRoles(c: BCWColors, background: WidgetBackground) {
    private val s = c.scheme
    val isDark = c.isDark
    private val themed = background == WidgetBackground.theme && !c.isDark
    private val tonal = s.secondaryContainer
    private val onTonal = s.onSecondaryContainer
    private fun veil(amount: Float) = onTonal.over(tonal, amount)

    val surface = if (themed) tonal else s.surface
    val onSurface = if (themed) onTonal else s.onSurface
    val onSurfaceVariant = if (themed) veil(0.8f) else s.onSurfaceVariant
    val outline = if (themed) veil(0.6f) else s.outline
    val outlineVariant = if (themed) veil(0.25f) else s.outlineVariant
    val containerLow = if (themed) veil(0.06f) else s.surfaceContainerLow
    val container = if (themed) veil(0.1f) else s.surfaceContainer
    val containerHigh = if (themed) veil(0.16f) else s.surfaceContainerHigh
    val containerHighest = if (themed) veil(0.22f) else s.surfaceContainerHighest
    val primary = s.primary
    val onPrimary = s.onPrimary
    val primaryContainer = s.primaryContainer
    val onPrimaryContainer = s.onPrimaryContainer
    val secondaryContainer = if (themed) veil(0.14f) else s.secondaryContainer
    val onSecondaryContainer = s.onSecondaryContainer
    val tertiary = s.tertiary
    val onTertiary = s.onTertiary
    val tertiaryContainer = if (themed) tonal else s.tertiaryContainer
    val onTertiaryContainer = if (themed) onTonal else s.onTertiaryContainer
    val good = c.good
    private val fair = c.fair
    private val poor = c.poor
    private val neutral = c.neutral

    /** Toni delle medie (bene, sufficiente, insufficiente, neutro), come `Theme.tone`. */
    fun tone(value: Double?): ToneColors = when {
        value == null -> neutral
        value >= 6 -> good
        value >= 5.5 -> fair
        else -> poor
    }
}

/** Angoli (come `CornerRadii` dell'app, Impostazioni › Aspetto › Angoli). */
class WidgetRadii(corners: CornerStyle) {
    val xs: Dp
    val s: Dp
    val m: Dp
    val l: Dp

    init {
        val values = when (corners) {
            CornerStyle.square -> listOf(2, 4, 8, 10)
            CornerStyle.standard -> listOf(4, 8, 12, 16)
            CornerStyle.round -> listOf(6, 12, 16, 22)
        }
        xs = values[0].dp; s = values[1].dp; m = values[2].dp; l = values[3].dp
    }
}

/**
 * I colori e le misure di un widget: i ruoli del tema chiaro e scuro (ogni colore è una coppia, che
 * il launcher sceglie con il tema del telefono), lo sfondo scelto, gli angoli e l'arrotondamento del
 * testo di Impostazioni › Aspetto.
 */
class WidgetPalette(light: BCWColors, dark: BCWColors, val background: WidgetBackground, settings: ThemeSettings) {
    val day = WidgetRoles(light, background)
    val night = WidgetRoles(dark, background)
    val corners = settings.corners
    val radii = WidgetRadii(settings.corners)

    /** Arrotondamento (asse ROND) dei titoli e del testo, come la scala dei caratteri dell'app. */
    val rondDisplay: Int
    val rondBody: Int

    init {
        val (display, body) = when (settings.roundedText) {
            RoundedText.titles -> 50 to 30
            RoundedText.all -> 100 to 100
            RoundedText.none -> 0 to 0
        }
        rondDisplay = display; rondBody = body
    }

    fun of(pick: (WidgetRoles) -> Color): GlanceColor = ColorProvider(day = pick(day), night = pick(night))

    /**
     * `pick` con opacità `amount` sopra `base`, già mescolato in un colore pieno. I widget non sanno
     * disegnare i colori trasparenti: `ColorFilter.tint` li scurisce sulle scritte e li schiarisce
     * sulle forme, quindi ogni velo si calcola qui, sul fondo che ha sotto.
     */
    fun mix(pick: (WidgetRoles) -> Color, amount: Float, base: (WidgetRoles) -> Color): GlanceColor =
        of { pick(it).over(base(it), amount) }

    // Testo e icone.
    val ink get() = of { it.onSurface }
    val secondaryInk get() = of { it.onSurfaceVariant }
    val accent get() = of { it.primary }

    // Superfici.
    val surface get() = of { it.surface }
    val card get() = of { it.container }

    fun tint(t: WidgetTint): GlanceColor = ColorProvider(day = t.light, night = t.dark)

    /** Sfondo pastello di un evento, come `EntryFill` nell'app: la tinta al 18% sul contenitore basso. */
    fun eventBase(t: WidgetTint): (WidgetRoles) -> Color = { t.on(it).over(it.containerLow, 0.18f) }

    fun eventFill(t: WidgetTint): GlanceColor = of(eventBase(t))

    fun tone(value: Double?): GlanceColor = of { it.tone(value).color }
    fun toneContainer(value: Double?): GlanceColor = of { it.tone(value).container }

    /**
     * Sfondo dei widget che stanno in un contenitore ("Lezione in corso", "Prossima verifica"): con il
     * colore del tema è quello di tutti; in scuro il contenitore è troppo chiaro per uno sfondo, quindi
     * è la superficie.
     */
    fun containerRole(container: (WidgetRoles) -> Color): (WidgetRoles) -> Color =
        { if (it.isDark || background == WidgetBackground.theme) it.surface else container(it) }

    fun containerBackground(container: (WidgetRoles) -> Color): GlanceColor = of(containerRole(container))

    /** Righe di una lista segmentata: angoli `outer` all'esterno del gruppo, piccoli tra una riga e l'altra. */
    fun rowShape(index: Int, count: Int, large: Boolean): Int {
        val position = when {
            count == 1 -> 0
            index == 0 -> 1
            index == count - 1 -> 3
            else -> 2
        }
        val table = when (corners) {
            CornerStyle.square -> if (large) squareL else squareS
            CornerStyle.standard -> if (large) standardL else standardS
            CornerStyle.round -> if (large) roundL else roundS
        }
        return table[position]
    }

    /** Riquadro con tutti gli angoli `m` (la lezione in evidenza nel widget piccolo). */
    val cardShape: Int
        get() = when (corners) {
            CornerStyle.square -> R.drawable.widget_r_square_m
            CornerStyle.standard -> R.drawable.widget_r_standard_m
            CornerStyle.round -> R.drawable.widget_r_round_m
        }

    /** Riquadro con tutti gli angoli `l` (la data nel widget Compiti e verifiche). */
    val largeShape: Int get() = rowShape(0, 1, large = true)

    private companion object {
        val squareS = intArrayOf(R.drawable.widget_r_square_s_single, R.drawable.widget_r_square_s_top, R.drawable.widget_r_square_s_middle, R.drawable.widget_r_square_s_bottom)
        val squareL = intArrayOf(R.drawable.widget_r_square_l_single, R.drawable.widget_r_square_l_top, R.drawable.widget_r_square_l_middle, R.drawable.widget_r_square_l_bottom)
        val standardS = intArrayOf(R.drawable.widget_r_standard_s_single, R.drawable.widget_r_standard_s_top, R.drawable.widget_r_standard_s_middle, R.drawable.widget_r_standard_s_bottom)
        val standardL = intArrayOf(R.drawable.widget_r_standard_l_single, R.drawable.widget_r_standard_l_top, R.drawable.widget_r_standard_l_middle, R.drawable.widget_r_standard_l_bottom)
        val roundS = intArrayOf(R.drawable.widget_r_round_s_single, R.drawable.widget_r_round_s_top, R.drawable.widget_r_round_s_middle, R.drawable.widget_r_round_s_bottom)
        val roundL = intArrayOf(R.drawable.widget_r_round_l_single, R.drawable.widget_r_round_l_top, R.drawable.widget_r_round_l_middle, R.drawable.widget_r_round_l_bottom)
    }
}

/** La tavolozza del widget che si sta componendo. */
val LocalPalette = staticCompositionLocalOf<WidgetPalette> { error("Nessuna tavolozza dei widget") }

/** Widget fermo (le anteprime della scelta dei widget): il tempo che manca non scorre. */
val LocalFrozen = staticCompositionLocalOf { false }

/**
 * Prepara i testi di un widget prima di disporli (servono le misure per scegliere cosa entra): Google
 * Sans Flex con l'arrotondamento del tema, misure in dp.
 */
class Pen(val context: Context, private val palette: WidgetPalette) {
    /** I titoli e i numeri grandi, come `Theme.type.display` nell'app (gli `h1` e `h2` della landing page). */
    val display = WidgetArt.Face(820, palette.rondDisplay, stretch = 110, opsz = 18)

    /** I titoli piccoli, come `Theme.type.title` nell'app (gli `h3` della landing page). */
    val title = WidgetArt.Face(750, palette.rondDisplay, stretch = 106, opsz = 18)

    private fun body(weight: Int) = WidgetArt.Face(weight, palette.rondBody)

    fun text(
        text: String, size: Float, maxWidth: Dp, weight: Int = 400, maxLines: Int = 1,
        tabular: Boolean = false, tracking: Float = 0f, strike: Boolean = false, minScale: Float = 1f, center: Boolean = false,
        tight: Boolean = false,
    ): WidgetArt.Drawn = WidgetArt.text(
        context, text, size, body(weight), maxWidth.value.coerceAtLeast(1f),
        maxLines, center, tabular, tracking, strike, minScale, tight,
    )

    /** Un titolo o un numero in primo piano, con il carattere della landing page (`display` o `title`). */
    fun text(
        text: String, size: Float, maxWidth: Dp, face: WidgetArt.Face, maxLines: Int = 1, minScale: Float = 1f,
        center: Boolean = false, tight: Boolean = false,
    ): WidgetArt.Drawn = WidgetArt.text(
        context, text, size, face, maxWidth.value.coerceAtLeast(1f), maxLines, center, minScale = minScale, tight = tight,
    )

    fun width(text: String, size: Float, weight: Int = 400, tabular: Boolean = false, tracking: Float = 0f): Dp =
        WidgetArt.width(context, text, size, body(weight), tabular, tracking).dp

    fun lineHeight(size: Float, weight: Int = 400): Dp = lineHeight(size, body(weight))

    fun lineHeight(size: Float, face: WidgetArt.Face): Dp = WidgetArt.lineHeight(context, size, face).dp

    fun descent(size: Float, weight: Int = 400): Dp = descent(size, body(weight))

    fun descent(size: Float, face: WidgetArt.Face): Dp = WidgetArt.descent(context, size, face).dp

    /** Etichetta in maiuscoletto sopra a un contenuto (es. "ADESSO", "IN CORSO"). */
    fun eyebrow(text: String, size: Float = 11f, maxWidth: Dp = 200.dp): WidgetArt.Drawn =
        text(text.uppercase(java.util.Locale.ITALIAN), size, maxWidth, weight = 750, tracking = 0.8f, minScale = 0.8f)
}

// MARK: - Componenti

/**
 * Un testo preparato da `Pen`, colorato. L'immagine ha la misura fissa del testo: in Glance la misura
 * comprende il margine, quindi un margine nello stesso modificatore schiaccerebbe il testo; `modifier`
 * va su un contenitore attorno.
 */
@Composable
fun Ink(drawn: WidgetArt.Drawn, color: GlanceColor, modifier: GlanceModifier = GlanceModifier, description: String? = null) {
    if (modifier === GlanceModifier) {
        InkImage(drawn, color, description)
    } else {
        Box(modifier) { InkImage(drawn, color, description) }
    }
}

@Composable
private fun InkImage(drawn: WidgetArt.Drawn, color: GlanceColor, description: String?) {
    Image(
        provider = ImageProvider(drawn.bitmap), contentDescription = description, colorFilter = ColorFilter.tint(color),
        contentScale = ContentScale.Fit, modifier = GlanceModifier.width(drawn.widthDp.dp).height(drawn.heightDp.dp),
    )
}

/** Un'icona Material Symbols (gli stessi tracciati dell'app), colorata. */
@Composable
fun WidgetIcon(name: String, size: Dp, color: GlanceColor, modifier: GlanceModifier = GlanceModifier) {
    Image(
        provider = ImageProvider(WidgetArt.icon(LocalContext.current, name, size.value)), contentDescription = null,
        colorFilter = ColorFilter.tint(color), modifier = modifier.size(size),
    )
}

/** Una forma di Material 3 Expressive piena, con un'icona al centro. */
@Composable
fun ShapedIcon(shape: String, size: Dp, fill: GlanceColor, icon: String, iconSize: Dp, iconColor: GlanceColor, modifier: GlanceModifier = GlanceModifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Image(
            provider = ImageProvider(WidgetArt.shape(LocalContext.current, shape, size.value)), contentDescription = null,
            colorFilter = ColorFilter.tint(fill), modifier = GlanceModifier.size(size),
        )
        WidgetIcon(icon, iconSize, iconColor)
    }
}

/** Sfondo con una forma (angoli per riga o riquadro), colorato. */
fun GlanceModifier.shaped(shape: Int, color: GlanceColor): GlanceModifier =
    background(ImageProvider(shape), colorFilter = ColorFilter.tint(color))

/** Chip di stato (come `StatusChip` nell'app): piccola pillola con icona. */
@Composable
fun WidgetChip(pen: Pen, text: String, icon: String?, container: GlanceColor, foreground: GlanceColor) {
    Row(
        GlanceModifier.height(20.dp).shaped(R.drawable.widget_pill, container).padding(start = if (icon == null) 8.dp else 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            WidgetIcon(icon, 12.dp, foreground)
            Spacer(GlanceModifier.width(4.dp))
        }
        Ink(pen.text(text, 11f, 160.dp, weight = 650), foreground, description = text)
    }
}

/** Larghezza di un chip (per decidere quali entrano). */
fun chipWidth(pen: Pen, text: String, icon: Boolean): Dp =
    (if (icon) 6.dp + 12.dp + 4.dp else 8.dp) + pen.width(text, 11f, 650) + 8.dp

/**
 * Stato vuoto di un widget: icona in una forma di M3 Expressive, titolo e invito. `onContainer` è il
 * colore del testo quando il widget sta in un contenitore (la forma prende il colore pieno del ruolo)
 * e `base` lo sfondo del widget.
 */
@Composable
fun WidgetEmptyState(
    pen: Pen, icon: String, title: String, message: String?, width: Dp, compact: Boolean = false,
    container: ((WidgetRoles) -> Color)? = null, onContainer: ((WidgetRoles) -> Color)? = null,
    onRole: ((WidgetRoles) -> Color)? = null, base: ((WidgetRoles) -> Color)? = null,
) {
    val palette = LocalPalette.current
    val shapeFill = if (container != null) palette.of(container) else palette.of { it.primaryContainer }
    val iconColor = if (onRole != null) palette.of(onRole) else palette.of { it.onPrimaryContainer }
    val titleColor = if (onContainer != null) palette.of(onContainer) else palette.ink
    val messageColor = if (onContainer != null) palette.mix(onContainer, 0.85f, base ?: { it.surface }) else palette.secondaryInk
    Column(GlanceModifier.fillMaxSize()) {
        ShapedIcon("cookie9Sided", if (compact) 36.dp else 44.dp, shapeFill, icon, if (compact) 18.dp else 22.dp, iconColor)
        Spacer(GlanceModifier.defaultWeight())
        Ink(pen.text(title, if (compact) 15f else 17f, width, pen.display, maxLines = 2, minScale = 0.75f), titleColor, description = title)
        if (message != null) {
            Spacer(GlanceModifier.height(if (compact) 6.dp else 8.dp))
            Ink(pen.text(message, 12f, width, maxLines = 3, minScale = 0.85f), messageColor, description = message)
        }
    }
}

/** Nomi dei giorni come nell'app ("Oggi", "Domani", "Lunedì", "Ven 23"), rispetto al giorno dell'istantanea. */
object WidgetDates {
    fun offset(day: java.time.LocalDate, today: java.time.LocalDate): Int = java.time.temporal.ChronoUnit.DAYS.between(today, day).toInt()

    /** "Oggi", "Domani", "Ieri" o il nome del giorno ("Lunedì"). */
    fun relativeName(day: java.time.LocalDate, today: java.time.LocalDate): String = when (offset(day, today)) {
        0 -> "Oggi"
        1 -> "Domani"
        -1 -> "Ieri"
        else -> com.bcw.classeviva.util.Fmt.weekdayLong(day)
    }

    /** "Oggi", "Domani" o "Ven 23". */
    fun relativeShort(day: java.time.LocalDate, today: java.time.LocalDate): String = when (offset(day, today)) {
        0 -> "Oggi"
        1 -> "Domani"
        else -> "${com.bcw.classeviva.util.Fmt.weekdayShort(day)} ${day.dayOfMonth}"
    }
}
