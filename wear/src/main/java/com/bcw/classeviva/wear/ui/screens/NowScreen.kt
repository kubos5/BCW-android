package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.WatchClock
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.data.rememberClock
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Tag
import com.bcw.classeviva.wear.ui.rememberAmbientState
import com.bcw.classeviva.wear.ui.theme.tintColors
import java.util.Locale

/**
 * L'evento in corso in una schermata sola, senza scorrere: l'avanzamento sul bordo dello schermo e al centro il
 * tempo che manca. Resta visibile in modalità ambiente, senza secondi né grandi riempimenti.
 */
@Composable
fun NowScreen() {
    val model = LocalModel.current
    val ambient = rememberAmbientState()
    val ticking by rememberClock(seconds = !ambient.isAmbient)
    // In modalità ambiente i timer si fermano: l'ora cambia con gli aggiornamenti del sistema.
    var ambientNow by remember { mutableLongStateOf(0L) }
    LaunchedEffect(ambient.isAmbient, ambient.tick) { ambientNow = WatchClock.millis() }
    val now = if (ambient.isAmbient) maxOf(ambientNow, ticking) else ticking
    val event = WatchTimetable.currentEvent(now, model)
    if (event == null) WearScreenMessage("timetable", "Nessun evento al momento")
    else CurrentEvent(event, now, ambient.isAmbient)
}

/** Dove l'anello lascia posto all'ora in alto. */
private const val START_ANGLE = 295.5f
private const val END_ANGLE = 244.5f

@Composable
private fun CurrentEvent(event: LivePhase, now: Long, ambient: Boolean) {
    val nav = LocalNav.current
    val tint = tintColors(WatchTimetable.tint(event))
    val isLesson = event.kind == LivePhase.Kind.lesson
    val progress = ((now - event.start).toFloat() / (event.end - event.start)).coerceIn(0f, 1f)
    val eventID = event.eventID
    val day = Dates.fromEpochMillis(event.start).toLocalDate()
    ScreenScaffold {
        Box(
            Modifier.fillMaxSize().clickable(enabled = eventID != null, onClickLabel = "Apri il dettaglio") { eventID?.let { nav.go(Route.lesson(it, day)) } },
            Alignment.Center,
        ) {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize().padding(CircularProgressIndicatorDefaults.FullScreenPadding),
                startAngle = START_ANGLE, endAngle = END_ANGLE,
                strokeWidth = if (ambient) 3.dp else CircularProgressIndicatorDefaults.largeStrokeWidth,
                colors = ProgressIndicatorDefaults.colors(
                    indicatorColor = tint.color,
                    trackColor = if (ambient) MaterialTheme.colorScheme.outlineVariant else tint.container.copy(alpha = 0.7f),
                ),
            )
            val height = LocalConfiguration.current.screenHeightDp
            Column(
                Modifier.fillMaxWidth(0.72f).padding(top = if (height >= 225) 14.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("ANCORA", style = MaterialTheme.typography.labelSmall, color = if (ambient) MaterialTheme.colorScheme.onSurfaceVariant else tint.color)
                Text(
                    remaining(event.end - now, ambient), maxLines = 1, color = MaterialTheme.colorScheme.onSurface,
                    style = if (height >= 225) MaterialTheme.typography.numeralLarge else MaterialTheme.typography.numeralMedium,
                )
                val title = WatchTimetable.title(event)
                Text(
                    title, color = if (ambient) MaterialTheme.colorScheme.onSurface else tint.onContainer, textAlign = TextAlign.Center,
                    style = if (title.length > 20) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val isTest = isLesson && event.lesson?.isTest == true && !ambient
                // Con il testo ingrandito anche l'orario lascia il posto a un nome lungo con la verifica.
                val crowded = isTest && title.length > 20 && height / LocalDensity.current.fontScale < 180
                // Su uno schermo piccolo un nome su due righe e "Verifica" non lasciano posto per l'aula.
                val room = event.lesson?.room.orEmpty().takeIf { isLesson && !(isTest && title.length > 20 && height < 225) }.orEmpty()
                if (!crowded) Detail(if (room.length > 6 && height < 225 || room.isEmpty()) WatchTimetable.range(event) else "${WatchTimetable.range(event)} · $room")
                val teacher = event.lesson?.teacher.orEmpty()
                if (room.length > 6 && height < 225) Detail(room)
                else if (isLesson && !isTest && teacher.isNotEmpty() && title.length <= 40) Detail(teacher)
                if (isTest) Box(Modifier.padding(top = 3.dp)) { Tag("Verifica", "test") }
            }
        }
    }
}

@Composable
private fun Detail(text: String) = Text(
    text, Modifier.widthIn(max = 150.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

/** "38:05", "1:22:05"; in modalità ambiente solo i minuti ("38 min", "1 h 22"). */
private fun remaining(millis: Long, ambient: Boolean): String {
    val seconds = ((millis + 999) / 1000).coerceAtLeast(0)
    if (ambient) {
        val minutes = (seconds + 59) / 60
        return if (minutes >= 60) "${minutes / 60} h ${minutes % 60}" else "$minutes min"
    }
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

@Composable
fun WearScreenMessage(icon: String, title: String, text: String? = null) =
    com.bcw.classeviva.wear.ui.components.WearScreen { empty(icon, title, text) }
