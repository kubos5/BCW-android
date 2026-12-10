package com.bcw.classeviva.ui.screens.timetable

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.data.timetable.timetableLayout
import com.bcw.classeviva.ui.components.mix
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.delay

/**
 * La settimana di un'anteprima (introduzione e importazione da Class Timetable, come `DraftWeekGlance`
 * di iOS): una colonna per giorno, con le lezioni come pillole nella loro tinta che compaiono una dopo
 * l'altra. Gli intervalli stanno sopra le lezioni, come nella vista Giorno: una pillola nel loro colore
 * staccata dalle lezioni da un filo dello sfondo, e un intervallo tra due ore uguali le divide (iOS 4.1).
 */
@Composable
fun DraftWeekGlance(entries: List<TimetableEntry>, modifier: Modifier = Modifier) {
    val hourHeight = 40.dp
    val days = (1..7).map { w -> w to entries.filter { it.weekday == w } }.filter { it.second.isNotEmpty() }
    val first = ((entries.minOfOrNull { it.start } ?: 480) / 60) * 60
    val last = maxOf(first + 60, ((entries.maxOfOrNull { it.end } ?: 840) + 59) / 60 * 60)
    val height = hourHeight * ((last - first) / 60f)
    val appear = remember { Animatable(0f) }
    val background = Theme.scheme.surfaceContainerLow
    val reduced = Theme.reducedMotion
    LaunchedEffect(entries, reduced) {
        // Con le animazioni ridotte la settimana c'è subito, senza le lezioni che crescono.
        if (reduced) {
            appear.snapTo(1f)
            return@LaunchedEffect
        }
        appear.snapTo(0f)
        delay(150)
        appear.animateTo(1f, tween(900))
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(background).padding(10.dp)
            .clearAndSetSemantics { contentDescription = "Anteprima della settimana" },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        days.forEachIndexed { column, (w, dayEntries) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Weekday.shortName(w), style = Theme.type.style(12, 600), color = Theme.scheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
                    val width = maxWidth
                    // Come nella vista Lista: un intervallo sul passaggio tra due ore uguali le divide.
                    val layout = timetableLayout(dayEntries, splitAtBreaks = true)
                    var order = 0
                    for (cluster in layout.clusters) {
                        for (placed in cluster.blocks) {
                            val block = placed.block
                            val entry = block.entries.first()
                            val i = column + order++ % 6
                            val local = ((appear.value * 12f) - i).coerceIn(0f, 1f)
                            val tint = entryColor(entry)
                            Box(
                                Modifier.offset(x = width * (placed.column.toFloat() / cluster.columns), y = hourHeight * ((block.start - first) / 60f))
                                    .width(width / cluster.columns - 2.dp).height(maxOf(14.dp, hourHeight * ((block.end - block.start) / 60f) - 3.dp))
                                    .scale(0.86f + 0.14f * local).alpha(local)
                                    .clip(RoundedCornerShape(Theme.radii.m)).background(tint.mix(Theme.scheme.surface, 0.55f)).padding(horizontal = 4.dp, vertical = 3.dp),
                            ) {
                                Text(entry.title.ifEmpty { "Senza titolo" }, style = Theme.type.style(10, 600, lineHeight = 12.sp), color = Theme.scheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    val local = ((appear.value * 12f) - (column + order)).coerceIn(0f, 1f)
                    for (entry in layout.breaks) {
                        Box(
                            Modifier.offset(y = hourHeight * ((entry.start - first) / 60f))
                                .width(width - 2.dp).height(maxOf(5.dp, hourHeight * ((entry.end - entry.start) / 60f) - 1.dp))
                                .alpha(local)
                                .clip(CircleShape).background(entryColor(entry)).border(1.5.dp, background, CircleShape),
                        )
                    }
                }
            }
        }
    }
}
