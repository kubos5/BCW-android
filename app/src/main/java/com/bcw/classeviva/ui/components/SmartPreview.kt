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

// MARK: - Anteprime delle funzioni intelligenti (introduzione)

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
