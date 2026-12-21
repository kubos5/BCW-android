package com.bcw.classeviva.wear.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardColors
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextDefaults
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bcw.classeviva.ui.icons.Symbols

/** Un'icona di Material Symbols per nome (le stesse dell'app per il telefono). */
@Composable
fun Symbol(name: String, size: Dp = ButtonDefaults.IconSize, tint: Color = Color.Unspecified, description: String? = null, modifier: Modifier = Modifier) {
    val color = if (tint == Color.Unspecified) androidx.wear.compose.material3.LocalContentColor.current else tint
    Icon(Symbols.vector(name), description, modifier.size(size), color)
}

/**
 * Una schermata di BCW Companion: la struttura consigliata da Material 3 per Wear OS, cioè `ScreenScaffold` con
 * l'indicatore di scorrimento e l'eventuale pulsante sul bordo, e una `TransformingLazyColumn` i cui elementi si
 * trasformano avvicinandosi ai bordi dello schermo rotondo.
 */
@Composable
fun WearScreen(
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    content: WearList.() -> Unit,
) {
    val spec = rememberTransformationSpec()
    val list: @Composable BoxScope.(androidx.compose.foundation.layout.PaddingValues) -> Unit = { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxWidth()) {
            WearList(this, spec).content()
        }
    }
    if (edgeButton != null) ScreenScaffold(scrollState = state, edgeButton = edgeButton, content = list)
    else ScreenScaffold(scrollState = state, content = list)
}

/** Costruisce gli elementi di una `WearScreen`: ogni elemento riceve un `WearItem` con altezza e trasformazione. */
@Stable
class WearList(private val scope: TransformingLazyColumnScope, private val spec: TransformationSpec) {
    fun item(key: Any? = null, content: @Composable WearItem.() -> Unit) =
        scope.item(key) { WearItem(this, spec).content() }

    fun <T> items(list: List<T>, key: (T) -> Any, content: @Composable WearItem.(T) -> Unit) =
        scope.items(list.size, key = { key(list[it]) }) { index -> WearItem(this, spec).content(list[index]) }

    /** Il titolo della schermata. */
    fun title(text: String) = item("title") {
        ListHeader(
            modifier = height(Modifier, top = ListHeaderDefaults.minimumTopListContentPadding),
            transformation = transformation,
        ) { Text(text) }
    }

    /** Il titolo di una sezione. */
    fun section(text: String, key: Any = "section-$text") = item(key) {
        ListSubHeader(modifier = height(), transformation = transformation) { Text(text) }
    }

    /** Un testo tra le voci: spiegazioni e piè delle sezioni. */
    fun note(text: String, key: Any = "note-$text", color: @Composable () -> Color = { MaterialTheme.colorScheme.onSurfaceVariant }) = item(key) {
        Text(
            text, plain(Modifier.padding(horizontal = 10.dp)), color = color(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            maxLines = 12, overflow = TextOverflow.Ellipsis,
        )
    }

    /** Pagina senza contenuto: icona, titolo e spiegazione. */
    fun empty(icon: String, title: String, text: String? = null) {
        item("empty-icon") { EmptyIcon(icon, plain(top = TextDefaults.minimumTopListContentPadding)) }
        item("empty-title") {
            Text(title, plain(Modifier.padding(horizontal = 6.dp)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        if (text != null) note(text)
    }
}

/** Il posto di un elemento nella lista: le sue misure e la trasformazione vicino ai bordi. */
@Stable
class WearItem(private val scope: TransformingLazyColumnItemScope, private val spec: TransformationSpec) {
    val transformation: SurfaceTransformation = with(scope) { SurfaceTransformation(spec) }

    fun height(modifier: Modifier = Modifier, top: Dp? = null, bottom: Dp? = null): Modifier = with(scope) {
        var result = modifier.fillMaxWidth().transformedHeight(this, spec)
        if (top != null || bottom != null) result = result.minimumVerticalContentPadding(top ?: 0.dp, bottom ?: 0.dp)
        result
    }

    /** Come `height`, per testi e anelli: gli elementi senza un componente di Material che li trasformi da sé. */
    fun plain(modifier: Modifier = Modifier, top: Dp? = null, bottom: Dp? = null): Modifier =
        Modifier.graphicsLayer { with(transformation) { applyContainerTransformation() } }
            .then(height(modifier, top, bottom))
            .graphicsLayer { with(transformation) { applyContentTransformation() } }

    val buttonModifier: Modifier
        @Composable get() = ButtonDefaults.minimumVerticalListContentPadding.let { height(top = it, bottom = it) }

    val cardModifier: Modifier
        @Composable get() = CardDefaults.minimumVerticalListContentPadding.let { height(top = it, bottom = it) }

    /** Una voce che apre qualcosa o fa un'azione. */
    @Composable
    fun Row(
        label: String,
        onClick: () -> Unit,
        secondary: String? = null,
        icon: String? = null,
        colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
        enabled: Boolean = true,
        leading: (@Composable BoxScope.() -> Unit)? = icon?.let { name -> { Symbol(name) } },
    ) = Button(
        onClick = onClick, modifier = buttonModifier, enabled = enabled, colors = colors, transformation = transformation,
        icon = leading,
        secondaryLabel = secondary?.takeIf { it.isNotEmpty() }?.let { text -> { Text(text) } },
    ) { Text(label) }

    /** Un valore da leggere: etichetta e, sotto, il dato. */
    @Composable
    fun Info(label: String, value: String, style: TextStyle = MaterialTheme.typography.titleMedium) = Panel {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = style)
    }

    /** Una card che non si tocca. */
    @Composable
    fun Panel(colors: CardColors = CardDefaults.cardColors(), content: @Composable ColumnScope.() -> Unit) =
        Card(modifier = cardModifier, colors = colors, transformation = transformation, content = content)

    @Composable
    fun Switch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, secondary: String? = null, enabled: Boolean = true) = SwitchButton(
        checked = checked, onCheckedChange = onChange, modifier = buttonModifier, enabled = enabled, transformation = transformation,
        secondaryLabel = secondary?.let { text -> { Text(text) } },
    ) { Text(label) }

    @Composable
    fun Choice(label: String, selected: Boolean, onSelect: () -> Unit, secondary: String? = null, icon: (@Composable BoxScope.() -> Unit)? = null) = RadioButton(
        selected = selected, onSelect = onSelect, modifier = buttonModifier, transformation = transformation, icon = icon,
        secondaryLabel = secondary?.let { text -> { Text(text) } },
    ) { Text(label) }
}

@Composable
private fun EmptyIcon(icon: String, modifier: Modifier) = androidx.compose.foundation.layout.Box(modifier, androidx.compose.ui.Alignment.Center) {
    Symbol(icon, ButtonDefaults.ExtraLargeIconSize, MaterialTheme.colorScheme.primary)
}

/** Schermi rotondi grandi (da 225 dp): c'è posto per un dettaglio in più. */
val isLargeScreen: Boolean
    @Composable get() = LocalConfiguration.current.screenWidthDp >= 225

/** Con il testo ingrandito nelle impostazioni dell'orologio due dati non stanno più uno accanto all'altro. */
val isLargeText: Boolean
    @Composable get() = LocalDensity.current.fontScale > 1f

fun Modifier.describe(text: String): Modifier = semantics { contentDescription = text }
