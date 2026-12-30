package com.bcw.classeviva.ui.screens.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.smart.engine.CloudModel
import com.bcw.classeviva.ui.components.AutoShrinkText
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListHeader
import com.bcw.classeviva.ui.components.SMART_FEATURES
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.SmartFeature
import com.bcw.classeviva.ui.components.WavyProgress
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalNavigator
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.animateStateColor
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme

/**
 * Impostazioni › Funzioni intelligenti (disposizione della 5.0, richiesta dell'utente: prima era un elenco lungo di opzioni, ognuna
 * con il suo paragrafo). Due sole domande, in una schermata: chi legge il registro, in grande con il suo stato, e che cosa fa per te,
 * sei riquadri che si accendono con un tocco. Al posto delle spiegazioni ognuno mostra un esempio di ciò che si ottiene. Tutto ciò che
 * riguarda i modelli (scelta, download, chiave) sta nella pagina che si apre dal riquadro in cima.
 */
internal fun LazyListScope.smartPane() {
    block("reader") { if (PlusStore.isUnlocked) Reader() else PlusInvite() }
    block("features") { Features() }
    block("corrections") {
        val model = LocalModel.current
        val ui = LocalUi.current
        val count = model.preferences.eventCorrections.size
        if (count > 0 && PlusStore.isUnlocked) ListGroup {
            item("corrections") {
                ButtonRow("Togli le tue correzioni", "arrowUturn", {
                    model.preferences.clearEventCorrections()
                    model.rescheduleReminders()
                    ui.toast("Correzioni tolte.")
                }, subtitle = if (count == 1) "1 evento corretto da te" else "$count eventi corretti da te")
            }
        }
    }
}

// MARK: - Chi legge il registro

/** Il motore scelto e come sta. Tutto il riquadro apre la pagina del modello. */
@Composable
private fun Reader() {
    val nav = LocalNavigator.current
    val smart = LocalModel.current.smart
    val choice = smart.choice
    val name = when (choice) {
        EngineChoice.rules -> "Le regole di BCW"
        EngineChoice.cloud -> "Il tuo servizio"
        else -> choice.title
    }
    val install = choice.model?.let { installOf(it) }
    BigCard("Legge il registro", name, choice.icon, if (choice == EngineChoice.rules) "Aggiungi un modello" else "Cambia", onClick = { nav.push(Page.SmartModel) }) {
        val error = when (choice) {
            EngineChoice.rules -> null
            EngineChoice.nano -> smart.errorOf(smart.nano)
            EngineChoice.gemma -> smart.errorOf(smart.gemma)
            EngineChoice.cloud -> smart.errorOf(CloudModel(smart.cloud))
        }
        when {
            choice == EngineChoice.rules -> Note("checkCircle", "Fanno tutto da sole, senza scaricare niente")
            choice == EngineChoice.cloud && !smart.hasConsent -> Note("info", "Rivedi cosa esce dal telefono: ${meanwhile()}")
            install is Install.Missing -> Note(if (install.failed) "alertCircle" else "download", (if (install.failed) "Non si è scaricato: " else "Da scaricare: ") + meanwhile())
            install is Install.Paused -> {
                Note("pauseFill", "Download sospeso: ${meanwhile()}")
                WavyProgress(install.progress, Modifier.fillMaxWidth().padding(top = 10.dp), trackColor = Theme.scheme.onPrimaryContainer.copy(alpha = 0.2f), isStill = true)
            }
            install is Install.Arriving -> {
                Note("download", "Si sta scaricando: ${meanwhile()}")
                WavyProgress(install.progress, Modifier.fillMaxWidth().padding(top = 10.dp), trackColor = Theme.scheme.onPrimaryContainer.copy(alpha = 0.2f))
            }
            smart.isPaused -> Note("leaf", "In pausa con il risparmio energetico: ${meanwhile()}")
            error != null -> Note("alertCircle", error)
            choice == EngineChoice.cloud -> Note("cloud", "I testi che servono vanno a ${smart.cloud.host}")
            else -> Note("checkCircle", "Pronto. I testi non escono dal telefono")
        }
    }
}

/** Senza BCW+ al posto del motore c'è l'invito: sotto si vede che cosa si sblocca. */
@Composable
private fun PlusInvite() = BigCard("Si sbloccano con", "BCW+", "lock", "Scopri BCW+", onClick = { PlusStore.presentPaywall() }) {
    Note("checkCircle", "Un pagamento unico di ${PlusStore.price}, niente abbonamenti")
}

/** La cosa più importante della pagina, in grande. */
@Composable
private fun BigCard(label: String, value: String, icon: String, action: String, onClick: () -> Unit, status: @Composable ColumnScope.() -> Unit) {
    val ink = Theme.scheme.onPrimaryContainer
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.primaryContainer).clickable(onClickLabel = action, onClick = onClick).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = Theme.type.style(14, 600), color = ink)
                AutoShrinkText(value, Theme.type.style(30, 600, rounded = true), ink)
            }
            Shaped("cookie12Sided", Theme.scheme.primary, 60.dp) { Icon(icon, size = 28.dp, tint = Theme.scheme.onPrimary) }
        }
        Spacer(Modifier.height(8.dp))
        status()
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Theme.scheme.surface.copy(alpha = 0.6f)).heightIn(min = 40.dp).padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(action, style = Theme.type.style(14, 600), color = ink)
            Icon("chevronRight", size = 18.dp, tint = ink)
        }
    }
}

@Composable
private fun Note(icon: String, text: String) {
    val ink = Theme.scheme.onPrimaryContainer
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, size = 18.dp, tint = ink)
        Text(text, style = Theme.type.style(14), color = ink, modifier = Modifier.weight(1f))
    }
}

// MARK: - Che cosa fa per te

/** Le funzioni in riquadri attaccati, due per riga: tre sugli schermi larghi, una se il testo è molto grande. */
@Composable
private fun Features() {
    Column {
        ListHeader("Che cosa fa per te")
        BoxWithConstraints {
            val columns = when {
                maxWidth >= 600.dp -> 3
                maxWidth / LocalDensity.current.fontScale < 280.dp -> 1
                else -> 2
            }
            val rows = SMART_FEATURES.chunked(columns)
            val r = Theme.radii
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for ((y, row) in rows.withIndex()) Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for ((x, feature) in row.withIndex()) {
                        fun corner(top: Boolean, start: Boolean) = if (y == (if (top) 0 else rows.lastIndex) && x == (if (start) 0 else columns - 1)) r.xl else r.xs
                        FeatureTile(feature, RoundedCornerShape(corner(true, true), corner(true, false), corner(false, false), corner(false, true)), Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
        ListFooter(
            if (PlusStore.isUnlocked) "Gli esempi sono inventati. Il registro non cambia, e se BCW sbaglia un evento lo correggi tenendolo premuto."
            else "Gli esempi sono inventati.",
        )
    }
}

/** Una funzione: accesa ha il suo colore, e l'esempio si legge bene. Senza BCW+ ha un lucchetto e porta all'acquisto. */
@Composable
private fun FeatureTile(feature: SmartFeature, shape: Shape, modifier: Modifier) {
    val model = LocalModel.current
    val haptics = LocalHapticFeedback.current
    val locked = !PlusStore.isUnlocked
    val on = !locked && model.preferences.bool(feature.key)
    val color by animateStateColor(on, Theme.scheme.surfaceContainer, Theme.scheme.secondaryContainer, label = "tile")
    val ink by animateStateColor(on, Theme.scheme.onSurfaceVariant, Theme.scheme.onSecondaryContainer, label = "tileInk")
    // Senza BCW+ gli esempi restano pieni: servono a far vedere che cosa si sblocca.
    val strength by animateFloatAsState(if (on || locked) 1f else 0.5f, Theme.motion.defaultEffectsSpec(), label = "tileExample")
    Column(
        modifier.clip(shape).drawBehind { drawRect(color) }.then(
            if (locked) Modifier.clickable(onClickLabel = "Scopri BCW+") { PlusStore.presentPaywall() }
            else Modifier.toggleable(on, role = Role.Switch) { haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); model.setSmartFeature(feature.key, it) },
        ).padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(feature.icon, size = 24.dp, tint = ink)
            Spacer(Modifier.weight(1f))
            if (locked) Icon("lock", size = 20.dp, tint = ink) else Switch(on, onCheckedChange = null)
        }
        Spacer(Modifier.height(6.dp))
        Text(feature.name, style = Theme.type.style(15, 600), color = ink, modifier = Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
        Column(Modifier.fillMaxWidth().alpha(strength).clip(RoundedCornerShape(Theme.radii.m)).background(Theme.scheme.surfaceContainerLowest).padding(horizontal = 12.dp, vertical = 7.dp)) {
            Text(feature.label, style = Theme.type.style(11, 650, tracking = 0.3), color = Theme.scheme.primary, maxLines = 1)
            AutoShrinkText(feature.example, Theme.type.style(14, 500), Theme.scheme.onSurface)
        }
    }
}
