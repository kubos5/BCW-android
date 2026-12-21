package com.bcw.classeviva.ui.theme

import android.os.Build
import androidx.compose.runtime.Immutable
import com.bcw.classeviva.data.AppearanceMode
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.Preferences

enum class CornerStyle(val title: String) { square("Meno arrotondati"), standard("Standard"), round("Più arrotondati") }
enum class MotionStyle(val title: String) { expressive("Espressive"), standard("Standard"), reduced("Ridotte") }
enum class RoundedText(val title: String) { titles("Solo i titoli"), all("Tutto il testo"), none("Nessuno") }

/** Le scelte di Impostazioni › Aspetto che decidono il tema. */
@Immutable
data class ThemeSettings(
    val appearance: AppearanceMode = AppearanceMode.system,
    val accent: String = DEFAULT_ACCENT,
    val style: ColorStyle = ColorStyle.tonalSpot,
    val contrast: ContrastLevel = ContrastLevel.standard,
    val corners: CornerStyle = CornerStyle.standard,
    val motion: MotionStyle = MotionStyle.expressive,
    val roundedText: RoundedText = RoundedText.titles,
    val dynamicColor: Boolean = false,
    /** In bianco e nero (prima apertura, finché non si sceglie un colore nell'introduzione). */
    val monochrome: Boolean = false,
) {
    companion object {
        fun from(p: Preferences) = ThemeSettings(
            appearance = p.appearance,
            accent = normalizeHex(p.string("accentColor")) ?: DEFAULT_ACCENT,
            style = runCatching { ColorStyle.valueOf(p.string("colorStyle")) }.getOrDefault(ColorStyle.tonalSpot),
            contrast = runCatching { ContrastLevel.valueOf(p.string("contrast")) }.getOrDefault(ContrastLevel.standard),
            corners = runCatching { CornerStyle.valueOf(p.string("corners")) }.getOrDefault(CornerStyle.standard),
            motion = runCatching { MotionStyle.valueOf(p.string("motion")) }.getOrDefault(MotionStyle.expressive),
            roundedText = runCatching { RoundedText.valueOf(p.string("roundedText")) }.getOrDefault(RoundedText.titles),
            dynamicColor = p.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        )
    }
}

private val themeCache = HashMap<Triple<String, ColorStyle, ContrastLevel>, ColorEngine.Theme>()

fun generatedTheme(accent: String, style: ColorStyle, contrast: ContrastLevel): ColorEngine.Theme = synchronized(themeCache) {
    themeCache.getOrPut(Triple(accent, style, contrast)) { ColorEngine.build(accent, style, contrast) }
}
