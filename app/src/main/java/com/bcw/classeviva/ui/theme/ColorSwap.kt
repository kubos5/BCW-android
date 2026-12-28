package com.bcw.classeviva.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs

/** Lo schema con ogni ruolo passato da [f], sempre nello stesso ordine. */
private inline fun ColorScheme.mapRoles(f: (Color) -> Color): ColorScheme = copy(
    primary = f(primary), onPrimary = f(onPrimary), primaryContainer = f(primaryContainer), onPrimaryContainer = f(onPrimaryContainer),
    inversePrimary = f(inversePrimary),
    secondary = f(secondary), onSecondary = f(onSecondary), secondaryContainer = f(secondaryContainer), onSecondaryContainer = f(onSecondaryContainer),
    tertiary = f(tertiary), onTertiary = f(onTertiary), tertiaryContainer = f(tertiaryContainer), onTertiaryContainer = f(onTertiaryContainer),
    surface = f(surface), onSurface = f(onSurface), background = f(background), onBackground = f(onBackground),
    surfaceVariant = f(surfaceVariant), onSurfaceVariant = f(onSurfaceVariant), surfaceTint = f(surfaceTint),
    inverseSurface = f(inverseSurface), inverseOnSurface = f(inverseOnSurface),
    error = f(error), onError = f(onError), errorContainer = f(errorContainer), onErrorContainer = f(onErrorContainer),
    outline = f(outline), outlineVariant = f(outlineVariant),
    surfaceBright = f(surfaceBright), surfaceDim = f(surfaceDim), surfaceContainer = f(surfaceContainer),
    surfaceContainerHigh = f(surfaceContainerHigh), surfaceContainerHighest = f(surfaceContainerHighest),
    surfaceContainerLow = f(surfaceContainerLow), surfaceContainerLowest = f(surfaceContainerLowest),
)

/** I colori di BCW con ogni ruolo passato da [f]. Ombra e velo restano: sono quasi neri in ogni tema. */
private inline fun BCWColors.mapRoles(f: (Color) -> Color): BCWColors {
    val tones = listOf(good, fair, poor, neutral).map { ToneColors(f(it.color), f(it.onColor), f(it.container), f(it.onContainer)) }
    return BCWColors(
        scheme = scheme.mapRoles(f), isDark = isDark, good = tones[0], fair = tones[1], poor = tones[2], neutral = tones[3],
        subjects = subjects.map { SubjectColors(f(it.color), f(it.container), f(it.onContainer)) },
        breakTint = f(breakTint), brand = f(brand), shadow = shadow, scrim = scrim,
    )
}

/** Tutti i ruoli in fila (ARGB): lo stesso posto è lo stesso ruolo in ogni tema. */
private fun BCWColors.roles(): IntArray {
    val list = ArrayList<Int>(96)
    mapRoles { list += it.toArgb(); it }
    return list.toIntArray()
}

/**
 * Le coppie di ruoli tra cui si passa animando (due a due, sempre nello stesso ordine): le barre che si
 * colorano, le righe e i pulsanti che si scelgono, gli interruttori. Un'animazione nuova tra altri due
 * ruoli va aggiunta qui: senza, [ColorSwap] la riconosce solo a grandi linee.
 */
private fun ColorScheme.transitions(): IntArray = listOf(
    surface, surfaceContainer,
    surfaceContainer, primary, surfaceContainerHigh, primary, surfaceContainerHighest, primary,
    secondaryContainer, primary, tertiaryContainer, primary,
    onSecondaryContainer, onPrimary, onTertiaryContainer, onPrimary, onSurfaceVariant, onPrimary,
    surfaceContainerLow, secondaryContainer, surfaceContainer, secondaryContainer, onSurfaceVariant, onSecondaryContainer,
    outline, primary, outline, onPrimary,
).map { it.toArgb() }.toIntArray()

/** Gli scarti da provare, dal più piccolo: al massimo due livelli su 255 per canale. */
private val NUDGES: List<IntArray> = buildList {
    for (r in -2..2) for (g in -2..2) for (b in -2..2) if (r != 0 || g != 0 || b != 0) add(intArrayOf(r, g, b))
}.sortedBy { (r, g, b) -> r * r + g * g + b * b }

/**
 * I colori con ogni ruolo diverso da tutti gli altri: dove due ruoli hanno lo stesso colore (in chiaro il
 * bianco dei testi sul primario e delle card, per esempio) uno si sposta di un livello su 255, che a
 * occhio non si vede. Serve a [ColorSwap], che da un colore disegnato risale al ruolo.
 */
fun BCWColors.distinct(): BCWColors {
    val used = HashSet<Int>()
    return mapRoles { color ->
        val c = color.toArgb()
        if (used.add(c)) return@mapRoles color
        for ((r, g, b) in NUDGES) {
            val red = (c shr 16 and 0xFF) + r
            val green = (c shr 8 and 0xFF) + g
            val blue = (c and 0xFF) + b
            if (red !in 0..255 || green !in 0..255 || blue !in 0..255) continue
            val moved = (c and 0xFF000000.toInt()) or (red shl 16) or (green shl 8) or blue
            if (used.add(moved)) return@mapRoles Color(moved)
        }
        color
    }
}

/**
 * Da un tema a un altro, colore per colore: dato un colore disegnato con il tema [from] dà quello che lo
 * stesso ruolo ha in [to]. La trasparenza resta com'è. Riconosce anche i colori a metà tra due ruoli
 * (`animateStateColor`, `mix`) e, con [previous] (il tema che c'era prima di [from]), quelli dei
 * componenti di Material che stanno ancora passando dall'uno all'altro. Un colore che non viene dal tema
 * resta quello che è.
 */
class ColorSwap(from: BCWColors, to: BCWColors, previous: BCWColors? = null) {
    private val source = from.roles()
    private val target = to.roles()
    private val before = previous?.roles()
    private val sourcePairs = from.scheme.transitions()
    private val targetPairs = to.scheme.transitions()
    private val known = HashMap<Int, Int>()

    /** I due temi hanno gli stessi colori: non c'è niente da cambiare. */
    val isIdentity = source.contentEquals(target)

    init {
        for (i in source.indices) known.getOrPut(source[i] and RGB) { target[i] and RGB }
        if (before != null) for (i in before.indices) known.getOrPut(before[i] and RGB) { target[i] and RGB }
    }

    fun map(argb: Int): Int {
        val rgb = argb and RGB
        return (argb and RGB.inv()) or known.getOrPut(rgb) { derived(rgb) }
    }

    /**
     * Un colore che non è un ruolo sta tra due colori del tema. Le coppie possibili sono migliaia e passano
     * vicine: prima si provano quelle di [transitions] e lo stesso ruolo nei due temi, poi tutte le altre.
     */
    private fun derived(rgb: Int): Int {
        var best = Float.MAX_VALUE
        var result = rgb
        fun consider(space: Space, c: FloatArray, a: FloatArray, b: FloatArray, mapped: (Float) -> Int) {
            val dx = b[0] - a[0]
            val dy = b[1] - a[1]
            val dz = b[2] - a[2]
            val length = dx * dx + dy * dy + dz * dz
            if (length < 1e-6f) return
            val t = ((c[0] - a[0]) * dx + (c[1] - a[1]) * dy + (c[2] - a[2]) * dz) / length
            if (t < 0f || t > 1f) return
            val away = maxOf(abs(a[0] + t * dx - c[0]), abs(a[1] + t * dy - c[1]), abs(a[2] + t * dz - c[2]))
            // A parità di scarto vincono i due ruoli più vicini tra loro (es. due superfici).
            val score = away + length * 0.004f
            if (away <= space.tolerance && score < best) {
                best = score
                result = mapped(t) and RGB
            }
        }
        for (space in spaces) {
            val c = space.of(rgb)
            if (before != null) for (i in source.indices) consider(space, c, space.of(before[i]), space.of(source[i])) { target[i] }
            for (i in sourcePairs.indices step 2) consider(space, c, space.of(sourcePairs[i]), space.of(sourcePairs[i + 1])) { t -> space.between(targetPairs[i], targetPairs[i + 1], t) }
        }
        if (best < Float.MAX_VALUE) return result
        for (space in spaces) {
            val c = space.of(rgb)
            val points = Array(source.size) { space.of(source[it]) }
            for (i in points.indices) for (j in i + 1 until points.size) consider(space, c, points[i], points[j]) { t -> space.between(target[i], target[j], t) }
        }
        return result
    }

    private class Space(val tolerance: Float, val of: (Int) -> FloatArray, val between: (Int, Int, Float) -> Int)

    private companion object {
        const val RGB = 0xFFFFFF

        val spaces = listOf(
            // Le animazioni di Compose e `lerp` passano da Oklab.
            Space(0.005f, { rgb -> opaque(rgb).convert(ColorSpaces.Oklab).let { floatArrayOf(it.red, it.green, it.blue) } }, { a, b, t -> lerp(opaque(a), opaque(b), t).toArgb() }),
            // `mix` media i canali.
            Space(0.004f, { rgb -> opaque(rgb).let { floatArrayOf(it.red, it.green, it.blue) } }, { a, b, t ->
                val x = opaque(a)
                val y = opaque(b)
                Color(x.red + (y.red - x.red) * t, x.green + (y.green - x.green) * t, x.blue + (y.blue - x.blue) * t).toArgb()
            }),
        )

        fun opaque(rgb: Int) = Color(rgb or RGB.inv())
    }
}
