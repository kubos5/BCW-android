package com.bcw.classeviva.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bcw.classeviva.ui.theme.Theme

/**
 * Un widget vero (le stesse `RemoteViews` che riceve il launcher) dentro all'interfaccia dell'app, alla
 * misura data e nel tema chiaro o scuro scelto: per la galleria del menu di debug, per l'anteprima
 * della configurazione e per la schermata di BCW+. Gli angoli sono quelli dei widget del sistema, se
 * `cornerRadius` non ne dà altri. Con `interactive` spento i tocchi non arrivano al widget (che
 * altrimenti aprirebbe il suo collegamento).
 */
@Composable
fun RenderedWidget(
    kind: WidgetKind, preview: WidgetPreview, size: DpSize, dark: Boolean, modifier: Modifier = Modifier,
    interactive: Boolean = false, cornerRadius: Dp? = null,
) {
    RenderedWidget(rememberWidgetViews(kind, preview, size, dark), kind, size, dark, modifier, interactive, cornerRadius)
}

/**
 * Il widget composto in background, `null` finché non è pronto: per chi vuole mostrarlo solo quando
 * c'è (la schermata di BCW+ fa comparire i due widget insieme).
 */
@Composable
fun rememberWidgetViews(kind: WidgetKind, preview: WidgetPreview, size: DpSize, dark: Boolean): RemoteViews? {
    val context = LocalContext.current
    val themed = remember(context, dark) { themedContext(context, dark) }
    val views by produceState<RemoteViews?>(null, kind, preview, size, themed) {
        value = runCatching { Widgets.render(themed, kind, preview, size) }.getOrNull()
    }
    return views
}

/** Disegna le `RemoteViews` già composte da `rememberWidgetViews` (niente finché sono `null`). */
@Composable
fun RenderedWidget(
    views: RemoteViews?, kind: WidgetKind, size: DpSize, dark: Boolean, modifier: Modifier = Modifier,
    interactive: Boolean = false, cornerRadius: Dp? = null,
) {
    val context = LocalContext.current
    val themed = remember(context, dark) { themedContext(context, dark) }
    val radius = cornerRadius ?: widgetRadius(context)
    Box(
        modifier.size(size).clip(RoundedCornerShape(radius)).background(Theme.scheme.surfaceContainerHigh)
            .semantics { contentDescription = "Widget ${kind.title}" },
    ) {
        AndroidView(
            factory = { FrameLayout(it) },
            update = { frame ->
                // Si rifà solo con un widget nuovo, non a ogni ricomposizione.
                if (frame.tag === views) return@AndroidView
                frame.tag = views
                frame.removeAllViews()
                val remote = views ?: return@AndroidView
                val view = runCatching { remote.apply(themed, frame) }.getOrNull() ?: return@AndroidView
                frame.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
            modifier = Modifier.fillMaxSize(),
        )
        // Sopra al widget: i tocchi si fermano qui.
        if (!interactive) Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
    }
}

/** Il contesto con il tema chiaro o scuro forzato: i colori dei widget si scelgono quando si disegnano. */
internal fun themedContext(context: Context, dark: Boolean): Context {
    val config = Configuration(context.resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    }
    return context.createConfigurationContext(config)
}

/** Gli angoli dei widget del sistema (da Android 12), o quelli dello sfondo dei widget di BCW prima. */
@Composable
private fun widgetRadius(context: Context): Dp {
    val density = LocalDensity.current
    return remember(context, density) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            with(density) { context.resources.getDimension(android.R.dimen.system_app_widget_background_radius).toDp() }
        } else {
            24.dp
        }
    }
}
