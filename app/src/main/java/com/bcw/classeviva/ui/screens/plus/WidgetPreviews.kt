package com.bcw.classeviva.ui.screens.plus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.theme.Theme

/**
 * I due widget piccoli della schermata di BCW+ (Orario e Lezione in corso), disegnati con Compose come
 * quelli veri di `widget/Widgets.kt` (Glance non si può mostrare dentro l'app), con i colori del tema e i
 * dati d'esempio di iOS (`WidgetSnapshot.sample`): a metà della seconda ora di un giorno di scuola.
 */
internal object WidgetPreviews {
    private class Tint(val light: Long, val dark: Long)

    private val italian = Tint(0x9E412B, 0xFFB4A3)
    private val english = Tint(0x29685F, 0x94D2C7)

    @Composable
    private fun color(tint: Tint) = Color(0xFF000000 or if (Theme.colors.isDark) tint.dark else tint.light)

    /** Sfondo pastello di un evento: la tinta al 18% sul contenitore basso (`eventFill` di iOS). */
    @Composable
    private fun fill(tint: Tint) = lerp(Theme.scheme.surfaceContainerLow, color(tint), 0.18f)

    /** Sfondo del widget Orario: la superficie del tema. */
    @Composable
    fun timetableBackground() = Theme.scheme.surface

    /** Sfondo del widget Lezione in corso: il contenitore primario (la superficie con il tema scuro). */
    @Composable
    fun nowBackground() = if (Theme.colors.isDark) Theme.scheme.surface else Theme.scheme.primaryContainer

    @Composable
    private fun Eyebrow(text: String, size: Double, color: Color) {
        Text(text.uppercase(), style = Theme.type.style(size, 750, tracking = 0.8), color = color, maxLines = 1)
    }

    /** Orario piccolo: il giorno, la lezione in corso nel contenitore primario e le due dopo. */
    @Composable
    fun Timetable() {
        val s = Theme.scheme
        val ink = s.onPrimaryContainer
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Oggi", style = Theme.type.style(17, 600, rounded = true), color = s.onSurface, maxLines = 1)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(Theme.radii.m)).background(s.primaryContainer)
                        .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.padding(vertical = 2.dp).width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(ink))
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Eyebrow("In corso", 9.5, ink.copy(alpha = 0.75f))
                        Text("Matematica", style = Theme.type.style(15, 600, rounded = true), color = ink, maxLines = 2)
                        Text("Fino alle 10:00 · 2B", style = Theme.type.style(11), color = ink.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                CompactRow(italian, "10:00", "Italiano")
                CompactRow(english, "11:10", "Inglese")
            }
        }
    }

    /** Riga stretta di una lezione: tinta, ora e materia. */
    @Composable
    private fun CompactRow(tint: Tint, time: String, title: String) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(1.5.dp)).background(color(tint)))
            Text(time, style = Theme.type.numeral(11, 500), color = Theme.scheme.onSurfaceVariant)
            Text(title, style = Theme.type.style(12, 600), color = Theme.scheme.onSurface, maxLines = 1)
        }
    }

    /** Lezione in corso piccolo: "Adesso", materia, aula, quanto manca, la barra della lezione e la successiva. */
    @Composable
    fun Now() {
        val ink = Theme.scheme.onPrimaryContainer
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Eyebrow("Adesso", 10.5, ink.copy(alpha = 0.8f))
                Spacer(Modifier.weight(1f))
                Shaped("cookie12Sided", ink.copy(alpha = 0.12f), 30.dp) { Icon("timetableFill", size = 15.dp, tint = ink) }
            }
            Text("Matematica", style = Theme.type.style(19, 600, rounded = true), color = ink, maxLines = 2, modifier = Modifier.padding(top = 1.dp))
            Text("2B", style = Theme.type.style(12), color = ink.copy(alpha = 0.85f), maxLines = 1, modifier = Modifier.padding(top = 1.dp))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("ancora", style = Theme.type.style(11.5, 500), color = ink, modifier = Modifier.alignByBaseline())
                Text("25:00", style = Theme.type.numeral(15, 700), color = ink, modifier = Modifier.alignByBaseline())
            }
            Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(0.58f).fillMaxHeight().clip(CircleShape).background(ink))
            }
            Row(
                Modifier.padding(top = 6.dp).height(20.dp).clip(CircleShape).background(ink.copy(alpha = 0.08f)).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon("chevronRight", size = 12.dp, tint = ink)
                Text("10:00 Italiano", style = Theme.type.style(11, 600), color = ink, maxLines = 1)
            }
        }
    }
}
