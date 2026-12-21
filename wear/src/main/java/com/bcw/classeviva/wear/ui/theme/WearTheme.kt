package com.bcw.classeviva.wear.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.dynamicColorScheme
import com.bcw.classeviva.data.Preferences
import com.bcw.classeviva.data.timetable.EntryTint
import com.bcw.classeviva.data.timetable.lightened
import com.bcw.classeviva.ui.theme.ColorEngine
import com.bcw.classeviva.ui.theme.MotionStyle
import com.bcw.classeviva.ui.theme.SubjectColors
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.ToneColors
import com.bcw.classeviva.ui.theme.Tones

/**
 * Il tema di BCW Companion: quello di Material 3 per Wear OS (sfondo nero, caratteri, forme e componenti del
 * sistema), con i colori generati dal colore d'accento scelto in Aspetto o, se richiesto, quelli del quadrante.
 */
@Composable
fun WearTheme(preferences: Preferences, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val settings = ThemeSettings.from(preferences)
    val scheme = remember(settings) { (if (settings.dynamicColor) dynamicColorScheme(context) else null) ?: wearColors(settings) }
    MaterialTheme(
        colorScheme = scheme,
        motionScheme = if (settings.motion == MotionStyle.expressive) MotionScheme.expressive() else MotionScheme.standard(),
        content = content,
    )
}

/** L'orologio ha i colori del quadrante (Wear OS 6 e successivi)? */
fun hasWatchFaceColors(context: Context): Boolean = dynamicColorScheme(context) != null

private var cached: Pair<ThemeSettings, ColorScheme>? = null

/** I ruoli di Material 3 per Wear OS dal colore d'accento (gli stessi per app, riquadri e complicazioni). */
fun wearColors(settings: ThemeSettings): ColorScheme = synchronized(ColorEngine) {
    cached?.takeIf { it.first == settings }?.let { return it.second }
    val roles = ColorEngine.wear(settings.accent, settings.style, settings.contrast)
    fun c(name: String) = Color(roles[name])
    ColorScheme(
        primary = c("primary"), primaryDim = c("primary-dim"), primaryContainer = c("primary-container"),
        onPrimary = c("on-primary"), onPrimaryContainer = c("on-primary-container"),
        secondary = c("secondary"), secondaryDim = c("secondary-dim"), secondaryContainer = c("secondary-container"),
        onSecondary = c("on-secondary"), onSecondaryContainer = c("on-secondary-container"),
        tertiary = c("tertiary"), tertiaryDim = c("tertiary-dim"), tertiaryContainer = c("tertiary-container"),
        onTertiary = c("on-tertiary"), onTertiaryContainer = c("on-tertiary-container"),
        surfaceContainerLow = c("surface-container-low"), surfaceContainer = c("surface-container"),
        surfaceContainerHigh = c("surface-container-high"),
        onSurface = c("on-surface"), onSurfaceVariant = c("on-surface-variant"),
        outline = c("outline"), outlineVariant = c("outline-variant"),
        // Lo sfondo delle app per Wear OS è nero (schermi OLED), come vuole Material 3 per gli orologi.
        background = Color.Black, onBackground = c("on-surface"),
        error = c("error"), errorDim = c("error-dim"), errorContainer = c("error-container"),
        onError = c("on-error"), onErrorContainer = c("on-error-container"),
    ).also { cached = settings to it }
}

/** I colori di una materia o di un evento dell'orario: accento, contenitore e testo sul contenitore. */
fun tintColors(tint: EntryTint): SubjectColors = when (tint) {
    is EntryTint.Subject -> Tones.dark.subject(tint.index)
    is EntryTint.Break -> derived(Tones.dark.breakTint)
    is EntryTint.Hex -> derived(Color(0xFF000000 or tint.hex.toLong()))
}

private fun derived(color: Color): SubjectColors {
    val rgb = (color.value shr 32).toInt() and 0xFFFFFF
    return SubjectColors(
        color = Color(0xFF000000 or lightened(rgb, 0.25).toLong()),
        container = color.copy(alpha = 0.42f).compositeOver(Color.Black),
        onContainer = Color(0xFF000000 or lightened(rgb, 0.75).toLong()),
    )
}

/** Il testo sul colore pieno di una materia (la lezione in corso). */
val SubjectColors.onColor: Color get() = if (color.luminance() > 0.3f) Color(0xFF101010) else Color(0xFFF7F7F7)

/** Il tono di una media o di un voto: buono da 6, sufficiente da 5,5, insufficiente sotto; neutro se non conta. */
fun gradeTone(value: Double?, counts: Boolean = true): ToneColors = when {
    value == null || !counts -> Tones.dark.neutral
    value >= 6 -> Tones.dark.good
    value >= 5.5 -> Tones.dark.fair
    else -> Tones.dark.poor
}
