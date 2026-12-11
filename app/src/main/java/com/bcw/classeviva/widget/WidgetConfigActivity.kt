package com.bcw.classeviva.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.ui.components.ConnectedGroup
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.ListHeader
import com.bcw.classeviva.ui.shell.AppBar
import com.bcw.classeviva.ui.theme.BCWTheme
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.ui.theme.isDarkTheme
import kotlinx.coroutines.launch

/**
 * Le opzioni di un widget (tieni premuto il widget › Personalizza; prima di Android 12 si apre quando lo
 * si aggiunge), come "Modifica widget" di iOS: lo sfondo, "Predefinito" o "Colore del tema", con
 * l'anteprima del widget vero nel tema chiaro e nello scuro (il colore del tema cambia solo il chiaro).
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Tornando indietro all'aggiunta il widget non si aggiunge (prima di Android 12); dopo resta com'era.
        setResult(RESULT_CANCELED, result)
        val manager = AppWidgetManager.getInstance(this)
        val kind = manager?.getAppWidgetInfo(id)?.provider?.className?.let(WidgetKind::of)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID || kind == null) {
            finish()
            return
        }
        val model = (application as BCWApplication).model
        enableEdgeToEdge()
        setContent {
            val settings = ThemeSettings.from(model.preferences)
            BCWTheme(settings) {
                val dark = isDarkTheme(settings)
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                WidgetConfigScreen(
                    kind = kind, appWidgetId = id, size = currentSize(manager, id, kind),
                    onDone = { background ->
                        setResult(RESULT_OK, result)
                        // Nello scope dell'app: il salvataggio finisce anche se l'attività si chiude prima.
                        model.scope.launch {
                            runCatching { Widgets.setBackground(applicationContext, id, kind, background) }
                            finish()
                        }
                    },
                    onBack = ::finish,
                )
            }
        }
    }

    /** La misura del widget nella schermata Home in verticale (all'aggiunta può non esserci ancora). */
    private fun currentSize(manager: AppWidgetManager, id: Int, kind: WidgetKind): DpSize {
        val options = runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
        val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        return if (width > 40 && height > 40) DpSize(width.dp, height.dp)
        else if (kind == WidgetKind.agenda) WidgetKind.MEDIUM else WidgetKind.SMALL
    }
}

/** Lo sfondo della schermata Home dietro alle anteprime, chiaro o scuro (come la galleria dei widget di iOS). */
internal fun wallpaper(dark: Boolean) = if (dark) Color(0xFF1C2430) else Color(0xFFC9D6E6)

@Composable
private fun WidgetConfigScreen(kind: WidgetKind, appWidgetId: Int, size: DpSize, onDone: (WidgetBackground) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val model = Widgets.model(context)
    var background by rememberSaveable { mutableStateOf<WidgetBackground?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(appWidgetId) {
        if (background == null) background = runCatching { Widgets.background(context, appWidgetId) }.getOrDefault(WidgetBackground.system)
    }
    // I dati del widget (letti sul thread principale, come l'interfaccia).
    val snapshot = remember {
        val settings = ThemeSettings.from(model.preferences)
        WidgetSnapshot.from(model, bcwColors(context, settings, dark = false), bcwColors(context, settings, dark = true))
    }
    val listState = rememberLazyListState()
    Column(Modifier.fillMaxSize().background(Theme.scheme.surface)) {
        AppBar(kind.title, isRoot = false, scrolled = listState.canScrollBackward, onBack = onBack, actions = {})
        LazyColumn(
            state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item("preview") {
                val chosen = background ?: WidgetBackground.system
                Previews(kind, WidgetPreview(snapshot, chosen), size)
            }
            item("background") {
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                    ListHeader("Sfondo")
                    ConnectedGroup(
                        WidgetBackground.entries, background ?: WidgetBackground.system, { background = it },
                    ) { option, _ -> Text(option.title, style = Theme.type.style(14, 600)) }
                    ListFooter("Quello predefinito segue il tema chiaro o scuro del telefono; il colore del tema usa quello di BCW. In scuro lo sfondo resta quello dell'app.")
                }
            }
        }
        Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(16.dp), contentAlignment = Alignment.Center) {
            Button(
                onClick = { if (!saving) { saving = true; onDone(background ?: WidgetBackground.system) } },
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(min = 56.dp),
            ) { Text("Fatto", style = Theme.type.style(16, 600)) }
        }
    }
}

/** Il widget nel tema chiaro e nello scuro, affiancati se c'è spazio, sullo sfondo di una schermata Home. */
@Composable
private fun Previews(kind: WidgetKind, preview: WidgetPreview, size: DpSize) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth
        val padding = 12.dp
        // I widget stretti (come il piccolo di iOS) stanno affiancati, anche un po' più stretti.
        val half = (available - 12.dp - padding * 4) / 2
        val sideBySide = size.width <= 200.dp && half >= 140.dp
        val width: Dp = if (sideBySide) min(size.width, half) else min(size.width, available - padding * 2)
        val shown = DpSize(width, size.height.coerceIn(110.dp, 420.dp))
        val stage = @Composable { dark: Boolean ->
            Column(
                Modifier.clip(RoundedCornerShape(Theme.radii.xl)).background(wallpaper(dark)).padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RenderedWidget(kind, preview, shown, dark)
                Text(
                    if (dark) "Tema scuro" else "Tema chiaro", style = Theme.type.style(13, 600),
                    color = if (dark) Color(0xFFE8EEF6) else Color(0xFF1C2430),
                )
            }
        }
        if (sideBySide) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                stage(false)
                stage(true)
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                stage(false)
                stage(true)
            }
        }
    }
}
