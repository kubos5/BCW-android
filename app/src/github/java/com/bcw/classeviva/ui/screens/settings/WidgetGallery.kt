package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.bcw.classeviva.ui.components.ConnectedGroup
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.PageScaffold
import com.bcw.classeviva.ui.shell.block
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.ui.theme.isDarkTheme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.RenderedWidget
import com.bcw.classeviva.widget.WidgetBackground
import com.bcw.classeviva.widget.WidgetKind
import com.bcw.classeviva.widget.WidgetPreview
import com.bcw.classeviva.widget.WidgetSnapshot
import com.bcw.classeviva.widget.wallpaper

/** I dati della galleria: quelli dell'app, l'esempio della galleria dei widget o gli stati vuoti (come su iOS). */
private enum class GallerySource(val title: String) {
    app("App"), sample("Esempio"), signedOut("Senza account"), empty("Vuoto"),
}

/**
 * Impostazioni › Debug › Galleria dei widget, come la galleria di prova di iOS: i widget veri (le stesse
 * `RemoteViews` del launcher) alle misure della galleria di iOS, con i dati dell'app, l'esempio o gli
 * stati vuoti, nel tema chiaro o scuro e con lo sfondo predefinito o nel colore del tema. Toccandoli si
 * prova il collegamento che aprono.
 */
@Composable
fun WidgetGalleryScreen() {
    val model = LocalModel.current
    val context = LocalContext.current
    val settings = ThemeSettings.from(model.preferences)
    val systemDark = isDarkTheme(settings)
    var dark by rememberSaveable { mutableStateOf(systemDark) }
    var source by rememberSaveable { mutableStateOf(GallerySource.app) }
    var background by rememberSaveable { mutableStateOf(WidgetBackground.system) }
    // L'istantanea si legge qui, sul thread principale, come fa il widget.
    val snapshot = remember(source, settings, model.phase, model.agenda) {
        val now = Dates.now()
        when (source) {
            GallerySource.app -> WidgetSnapshot.from(model, bcwColors(context, settings, dark = false), bcwColors(context, settings, dark = true), now)
            GallerySource.sample -> WidgetSnapshot.sample(now)
            GallerySource.signedOut -> WidgetSnapshot.signedOut(now)
            GallerySource.empty -> WidgetSnapshot.empty(now)
        }
    }
    val preview = remember(snapshot, background) { WidgetPreview(snapshot, background) }
    PageScaffold(title = "Galleria dei widget", gap = 20.dp) {
        block("controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectedGroup(listOf(false, true), dark, { dark = it }, height = 44.dp) { option, _ ->
                    Text(if (option) "Scuro" else "Chiaro", style = Theme.type.style(14, 600))
                }
                ConnectedGroup(GallerySource.entries, source, { source = it }, height = 44.dp) { option, _ ->
                    Text(option.title, style = Theme.type.style(13, 600), maxLines = 1)
                }
                ConnectedGroup(WidgetBackground.entries, background, { background = it }, height = 44.dp) { option, _ ->
                    Text(option.title, style = Theme.type.style(14, 600))
                }
                ListFooter("Le misure sono quelle della galleria di iOS; su Android ogni widget si ridimensiona. Toccali per provare il collegamento.")
            }
        }
        for (kind in WidgetKind.entries) {
            block("kind-${kind.name}") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val available = maxWidth - 24.dp
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(wallpaper(dark)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            kind.title, style = Theme.type.style(16, 650),
                            color = if (dark) Color(0xFFE8EEF6) else Color(0xFF1C2430), modifier = Modifier.padding(start = 4.dp),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (size in kind.sizes) {
                                RenderedWidget(kind, preview, DpSize(min(size.width, available), size.height), dark, interactive = true)
                            }
                        }
                    }
                }
            }
        }
    }
}
