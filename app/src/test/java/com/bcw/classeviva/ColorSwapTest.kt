package com.bcw.classeviva

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.ColorSwap
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.themeColors
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Da un tema a un altro risalendo dal colore al ruolo (`ColorSwap`, usato dai cerchi dei colori). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ColorSwapTest {
    private fun colors(accent: String = "#a23e2f", dark: Boolean = false, mono: Boolean = false): BCWColors =
        themeColors(ApplicationProvider.getApplicationContext(), ThemeSettings(accent = accent, monochrome = mono), dark)

    private fun BCWColors.sample() = with(scheme) {
        listOf(
            primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, onSecondary, secondaryContainer, tertiaryContainer, onTertiary,
            surface, onSurface, onSurfaceVariant, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh,
            surfaceContainerHighest, surfaceBright, outline, outlineVariant, error, onError, inverseSurface, inverseOnSurface,
        ) + good.color + good.onColor + poor.container + subjects.map { it.color } + brand
    }

    /** Ogni ruolo torna quello dell'altro tema, anche dove i due avevano lo stesso colore (bianco e nero compreso). */
    @Test
    fun rolesAreExact() {
        val themes = AccentPresets.flatMap { listOf(colors(it.first), colors(it.first, dark = true)) } + colors(mono = true) + colors(dark = true, mono = true)
        for (from in themes) for (to in themes) {
            val swap = ColorSwap(from, to)
            val target = to.sample()
            from.sample().forEachIndexed { i, color -> assertEquals(target[i].toArgb(), swap.map(color.toArgb()), "ruolo $i") }
        }
    }

    @Test
    fun alphaStays() {
        val from = colors()
        val to = colors("#2f6db5", dark = true)
        val swap = ColorSwap(from, to)
        assertEquals(to.scheme.primary.copy(alpha = 0.5f).toArgb(), swap.map(from.scheme.primary.copy(alpha = 0.5f).toArgb()))
        assertEquals(0, swap.map(0) ushr 24)
    }

    /**
     * I colori a metà tra due ruoli (`animateStateColor`) e tra lo stesso ruolo di prima e di adesso. Più
     * coppie possono passare dallo stesso colore, quindi si riconosce quasi sempre, non sempre.
     */
    @Test
    fun colorsInBetween() {
        val pairs = listOf<Pair<(ColorScheme) -> Color, (ColorScheme) -> Color>>(
            ColorScheme::surface to ColorScheme::surfaceContainer, ColorScheme::surfaceContainerHigh to ColorScheme::primary,
            ColorScheme::secondaryContainer to ColorScheme::primary, ColorScheme::tertiaryContainer to ColorScheme::primary,
            ColorScheme::onSecondaryContainer to ColorScheme::onPrimary, ColorScheme::surfaceContainerLow to ColorScheme::secondaryContainer,
            ColorScheme::onSurfaceVariant to ColorScheme::onSecondaryContainer, ColorScheme::primary to ColorScheme::surfaceContainer,
        )
        val themes = listOf(colors(), colors("#2f7d55"), colors("#8a4fb0"), colors("#2f6db5", dark = true), colors("#b88a1e", dark = true))
        var total = 0
        var wrong = 0
        fun compare(expected: Color, actual: Int) {
            val e = expected.toArgb()
            total++
            if ((0..16 step 8).any { abs((e shr it and 0xFF) - (actual shr it and 0xFF)) > 12 }) wrong++
        }
        for (from in themes) for (to in themes + colors(mono = true)) if (from !== to) {
            val swap = ColorSwap(from, to, previous = to)
            for (t in listOf(0.1f, 0.25f, 0.5f, 0.75f, 0.9f)) {
                for ((a, b) in pairs) compare(lerp(a(to.scheme), b(to.scheme), t), swap.map(lerp(a(from.scheme), b(from.scheme), t).toArgb()))
                compare(to.scheme.primary, swap.map(lerp(to.scheme.primary, from.scheme.primary, t).toArgb()))
            }
        }
        assertTrue(wrong < total * 0.04, "$wrong colori su $total non riconosciuti")
    }

    @Test
    fun otherColorsStay() {
        val swap = ColorSwap(colors(), colors("#2f7d55", dark = true))
        for (c in listOf(Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047))) assertEquals(c.toArgb(), swap.map(c.toArgb()))
        assertTrue(ColorSwap(colors(), colors()).isIdentity)
    }
}
