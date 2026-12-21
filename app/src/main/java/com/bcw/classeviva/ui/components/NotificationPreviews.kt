package com.bcw.classeviva.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.R
import com.bcw.classeviva.data.News
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.Reminders
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.Theme

// MARK: - Anteprima delle notifiche (iOS 4.1: `NotificationViews.swift`)

/** Il contenuto in bianco e nero con `value` = 0, a colori con 1 (le notifiche di un tipo spento). */
fun Modifier.saturation(value: Float): Modifier = drawWithCache {
    val paint = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(value.coerceIn(0f, 1f)) }) }
    onDrawWithContent {
        if (value >= 1f) drawContent()
        else drawIntoCanvas { canvas ->
            canvas.saveLayer(Rect(Offset.Zero, size), paint)
            drawContent()
            canvas.restore()
        }
    }
}

/**
 * Una notifica finta con l'icona di BCW, per le anteprime delle Impostazioni e dell'introduzione:
 * forma, icona e righe sono quelle delle notifiche di Android, così si riconosce subito (su iOS è una
 * notifica di iOS).
 */
@Composable
fun NotificationMock(title: String, message: String, modifier: Modifier = Modifier, time: String = "ora") {
    val s = Theme.scheme
    val reduced = Theme.reducedMotion
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(s.surfaceContainerLowest.copy(alpha = if (Theme.isDark) 0.86f else 0.92f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(s.primary), contentAlignment = Alignment.Center) {
            Image(painterResource(com.bcw.classeviva.core.R.drawable.ic_notification), contentDescription = null, modifier = Modifier.size(20.dp), colorFilter = ColorFilter.tint(s.onPrimary))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AnimatedContent(title, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "mockTitle", modifier = Modifier.weight(1f, fill = false)) {
                    Text(it, style = Theme.type.style(15, 600), color = s.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("· $time", style = Theme.type.style(13), color = s.onSurfaceVariant, maxLines = 1)
            }
            AnimatedContent(message, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "mockMessage") {
                Text(it, style = Theme.type.style(14), color = s.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Lo sfondo delle anteprime: come una schermata di blocco, una sfumatura nei colori del tema. */
@Composable
fun NotificationBackdrop(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val s = Theme.scheme
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl))
            .background(Brush.linearGradient(listOf(s.primaryContainer, s.tertiaryContainer.mix(s.surfaceContainerHigh, 0.3f))))
            .padding(14.dp)
            .semantics(mergeDescendants = false) { contentDescription = "Anteprima delle notifiche" },
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

/** Una notifica di un tipo spento resta, sbiadita e in grigio: si capisce cosa si perde. */
@Composable
private fun Modifier.previewState(on: Boolean): Modifier {
    val spec = Theme.motion.defaultEffectsSpec<Float>()
    val amount by animateFloatAsState(if (on) 1f else 0f, spec, label = "previewState")
    return this.graphicsLayer {
        alpha = 0.4f + 0.6f * amount
        val scale = 0.97f + 0.03f * amount
        scaleX = scale
        scaleY = scale
    }.saturation(amount)
}

/** Anteprima del promemoria della sera prima, all'orario scelto e con o senza dettagli. */
@Composable
fun ReminderPreview(hour: Int, enabled: Boolean, hidingDetails: Boolean) {
    val (title, body) = Reminders.sample(hidingDetails)
    NotificationBackdrop {
        NotificationMock(title, body, Modifier.previewState(enabled), time = "$hour:00")
    }
}

/** Anteprima delle novità e del promemoria (introduzione): tre notifiche, spente se il loro tipo è spento. */
@Composable
fun NotificationsOverviewPreview(news: Boolean, reminders: Boolean, hidingDetails: Boolean, reminderHour: Int) {
    val grade = News.sample(NewsKind.grades, hidingDetails)
    val notice = News.sample(NewsKind.notices, hidingDetails)
    val reminder = Reminders.sample(hidingDetails)
    NotificationBackdrop {
        NotificationMock(grade.first, grade.second, Modifier.previewState(news))
        NotificationMock(notice.first, notice.second, Modifier.previewState(news), time = "5 min fa")
        NotificationMock(reminder.first, reminder.second.lines().first(), Modifier.previewState(reminders), time = "$reminderHour:00")
    }
}

/** Anteprima delle novità di "Scegli le novità": un voto e una comunicazione, spenti se il loro tipo è spento. */
@Composable
fun NewsPreview(grades: Boolean, notices: Boolean, hidingDetails: Boolean) {
    val grade = News.sample(NewsKind.grades, hidingDetails)
    val notice = News.sample(NewsKind.notices, hidingDetails)
    NotificationBackdrop {
        NotificationMock(grade.first, grade.second, Modifier.previewState(grades))
        NotificationMock(notice.first, notice.second, Modifier.previewState(notices), time = "5 min fa")
    }
}

/**
 * Anteprima della notifica "Lezione in corso" (Impostazioni › Orario › Lezione in corso): in alto la
 * pillola della barra di stato con il tempo (compatto o, con "Ora estesa", il conto alla rovescia), sotto
 * la notifica con la forma della materia, il tempo che manca e la giornata divisa nei colori delle materie.
 */
@Composable
fun LiveUpdatePreview(extended: Boolean, enabled: Boolean, showsChip: Boolean, lessonOnly: Boolean = true) {
    val s = Theme.scheme
    val c = Theme.colors
    val reduced = Theme.reducedMotion
    val math = c.subject(2).color
    NotificationBackdrop {
        if (showsChip) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).previewState(enabled), verticalAlignment = Alignment.CenterVertically) {
                Text("9:35", style = Theme.type.style(13, 600), color = s.onSurface)
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                Row(
                    Modifier.clip(CircleShape).background(math).padding(start = 4.dp, end = 9.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Shaped("cookie12Sided", s.surface, 16.dp) {}
                    AnimatedContent(if (extended) "24:59" else "25min", transitionSpec = { Transitions.fadeThrough(reduced) }, label = "liveChip") {
                        Text(it, style = Theme.type.numeral(12, 650), color = s.surface)
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().previewState(enabled).clip(RoundedCornerShape(24.dp))
                .background(s.surfaceContainerLowest.copy(alpha = if (Theme.isDark) 0.86f else 0.92f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Image(painterResource(com.bcw.classeviva.core.R.drawable.ic_notification), contentDescription = null, modifier = Modifier.size(16.dp), colorFilter = ColorFilter.tint(s.primary))
                Text("BCW · Adesso · 1 di 3 · 24:59", style = Theme.type.style(12), color = s.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Matematica", style = Theme.type.style(15, 600), color = s.onSurface, maxLines = 1)
                    Text("2B · Rossi Giorgio", style = Theme.type.style(14), color = s.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Shaped("cookie12Sided", math, 40.dp) {
                    Text("Ma", style = Theme.type.style(15, 700, rounded = true), color = s.surface)
                }
            }
            // Solo la lezione (di serie) o tutta la giornata, come la scelta in "Barra".
            AnimatedContent(lessonOnly, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "liveBar") { only ->
                if (only) LiveDayBar(listOf(1f to math), progress = 0.5f, tracker = math)
                else LiveDayBar(listOf(2f to math, 1f to c.breakTint, 2f to c.subject(3).color, 2f to c.subject(1).color), progress = 0.3f, tracker = math)
            }
        }
    }
}

/** La giornata nella barra della notifica: tratti nei colori delle materie, il passato pieno e la forma che avanza. */
@Composable
private fun LiveDayBar(segments: List<Pair<Float, androidx.compose.ui.graphics.Color>>, progress: Float, tracker: androidx.compose.ui.graphics.Color) {
    val total = segments.sumOf { it.first.toDouble() }.toFloat()
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().height(18.dp), contentAlignment = Alignment.CenterStart) {
        Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            var start = 0f
            for ((length, color) in segments) {
                val done = start / total < progress
                Box(Modifier.weight(length).fillMaxHeight().clip(CircleShape).background(if (done) color else color.copy(alpha = 0.35f)))
                start += length
            }
        }
        val side = 18.dp
        Shaped("cookie12Sided", tracker, side, Modifier.offset(x = (maxWidth * progress - side / 2).coerceIn(0.dp, maxWidth - side))) {}
    }
}
