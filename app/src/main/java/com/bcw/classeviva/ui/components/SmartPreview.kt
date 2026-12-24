package com.bcw.classeviva.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.smart.DayFacts
import com.bcw.classeviva.data.smart.DaySummary
import com.bcw.classeviva.data.smart.SmartAgenda
import com.bcw.classeviva.data.smart.SmartContext
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.Transitions
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates

// MARK: - Le funzioni

/**
 * Una funzione intelligente (`key` è la sua preferenza). L'introduzione la spiega con `title` e `detail`; nelle Impostazioni
 * ha un nome breve e un esempio di ciò che si ottiene, etichetta e testo.
 */
internal class SmartFeature(val key: String, val icon: String, val title: String, val detail: String, val name: String, val label: String, val example: String)

internal val SMART_FEATURES = listOf(
    SmartFeature("smartEvents", "test", "Riconosci verifiche e compiti", "Anche se il docente li segna come eventi", "Verifiche e compiti", "Verifica", "Orale su Dante"),
    SmartFeature("smartSummary", "sparkles", "Riassunto della giornata", "Verifiche, compiti, eventi e voti in poche frasi", "Riassunto del giorno", "Domani", "Solo due compiti"),
    SmartFeature("smartSearch", "search", "Ricerca con le frasi", "Per esempio \"voti sotto il 6\"", "Ricerca con le frasi", "Cerca", "voti sotto il 6"),
    SmartFeature("smartNotices", "hourglass", "Scadenze delle comunicazioni", "Moduli, pagamenti e appuntamenti da ricordare", "Scadenze in Bacheca", "Entro venerdì", "Modulo firmato"),
    SmartFeature("smartStudy", "target", "Cosa studiare", "Lezioni, materiale e un piano fino alla verifica", "Cosa studiare", "Oggi", "Ripassa Dante"),
    SmartFeature("smartForecast", "trendingUp", "Previsione della media", "Dove può arrivare a fine periodo", "Media prevista", "A giugno", "da 7,2 a 7,6"),
)

// MARK: - Anteprime

/** Due avvisi finti di domani, letti dalle regole vere di BCW: le anteprime mostrano ciò che farebbe davvero. */
internal object SmartSample {
    private val subjects = listOf(Subject(1, "Storia", 0, listOf("Conti Laura")), Subject(2, "Italiano", 1, listOf("Verdi Marco")))
    private fun event(id: Long, notes: String, teacher: String): AgendaEvent {
        val begin = Dates.today().plusDays(1).atTime(9, 0)
        return AgendaEvent(id, "AGNT", begin, begin.plusHours(1), false, notes, teacher, null, null, null, null, AgendaKind.event)
    }

    /** Una prova segnata come evento, senza la materia: la capiscono le regole. */
    fun hidden() = event(-1, "Interrogo sul Risorgimento", "Conti Laura")
    /** Qui le regole chiedono; un modello risponde da solo. */
    fun unclear() = event(-2, "Orale sui Promessi sposi, ultimi quattro", "Verdi Marco")

    fun read(event: AgendaEvent, guess: AgendaKind? = null): AgendaEvent =
        SmartAgenda.read(listOf(event), SmartContext(Dates.today(), subjects, guesses = if (guess != null) mapOf(event.id to guess) else emptyMap())).single()

    fun summary(event: AgendaEvent): List<String> = DaySummary.sentences(DayFacts(event.day, Dates.now(), events = listOf(event)))
}

/** Lo sfondo delle anteprime con dentro pezzi veri di BCW: si guardano e basta, senza toccarli. */
@Composable
private fun SmartBackdrop(description: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.clearAndSetSemantics { contentDescription = description }) {
    NotificationBackdrop(description = description, content = content)
    Box(Modifier.matchParentSize().pointerInput(Unit) { })
}

@Composable
private fun PreviewLabel(text: String, icon: String? = null) {
    val ink = Theme.scheme.onPrimaryContainer
    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Icon(icon, size = 16.dp, tint = ink)
        Text(text, style = Theme.type.style(13, 650), color = ink)
    }
}

/** Un evento come nella Dashboard. */
@Composable
private fun PreviewEvent(event: AgendaEvent) {
    val reduced = Theme.reducedMotion
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.l)).background(Theme.scheme.surfaceContainerLowest).padding(16.dp)) {
        AnimatedContent(event, contentKey = { it.kind to it.smart?.question }, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "previewEvent") {
            AgendaEventRow(it, done = false, expanded = false, onToggleDone = {}, onExpand = {}, extra = { SmartEventNote(it) })
        }
    }
}

/** Un avviso com'è sul registro e come diventa in BCW, con il riassunto della giornata: cambia con gli interruttori. */
@Composable
internal fun SmartReadingPreview(events: Boolean, summary: Boolean) {
    val raw = remember { SmartSample.hidden() }
    val read = remember(raw) { SmartSample.read(raw) }
    val sentences = remember(read) { SmartSample.summary(read) }
    SmartBackdrop("Anteprima: il docente scrive \"${raw.notes}\" in un evento e BCW lo mostra come verifica di storia") {
        PreviewLabel("Sul registro")
        PreviewEvent(raw)
        PreviewLabel("In BCW", "sparkles")
        Box(Modifier.previewState(events && summary)) { DaySummaryCard(sentences) }
        PreviewEvent(if (events) read else raw)
    }
}

/** Lo stesso avviso poco chiaro letto dalle sole regole, che chiedono, e da un modello, che lo capisce. */
@Composable
internal fun ModelReadingPreview(withModel: Boolean) {
    val raw = remember { SmartSample.unclear() }
    val read = remember(raw, withModel) { SmartSample.read(raw, AgendaKind.test.takeIf { withModel }) }
    val reduced = Theme.reducedMotion
    SmartBackdrop("Anteprima di un avviso poco chiaro: " + if (withModel) "il modello capisce che è una verifica" else "con le sole regole BCW ti chiede se è una verifica") {
        AnimatedContent(withModel, transitionSpec = { Transitions.fadeThrough(reduced) }, label = "previewLabel") {
            PreviewLabel(if (it) "Con un modello capisce da sola" else "Con le sole regole, se ha un dubbio chiede", if (it) "sparkles" else "tune")
        }
        PreviewEvent(read)
    }
}

/** Dove un modello aggiunge qualcosa alle regole. */
private val MODEL_EXTRAS = listOf("Avvisi ambigui" to "test", "Ricerca estesa" to "search", "Orario preciso" to "timetable", "Nomi più corti" to "library")

/** Che cosa cambia con un modello: un avviso letto da chi si è scelto e le altre cose che fa meglio. Nelle Impostazioni e nell'introduzione. */
@Composable
internal fun ModelGains(withModel: Boolean) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    ModelReadingPreview(withModel)
    // Due per riga, larghe uguali: etichette corte, che ci stiano anche sui telefoni stretti.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in MODEL_EXTRAS.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, icon) in row) StatusChip(label, icon, modifier = Modifier.weight(1f))
        }
    }
}
