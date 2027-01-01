package com.bcw.classeviva.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.bcw.classeviva.BCWActivity
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.R
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.util.Dates
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * I widget di BCW, come `BCWWidgetKind` di iOS: nome, descrizione e misure della galleria. Il
 * contenuto di ognuno è in `TimetableWidgets.kt`, `AgendaWidgets.kt` e `AverageWidget.kt`.
 */
enum class WidgetKind(val title: String, val description: String) {
    timetable("Orario", "L'orario di oggi e, finite le lezioni, quello del giorno seguente."),
    now("Lezione in corso", "La lezione in corso con il tempo che manca, poi la successiva."),
    agenda("Compiti e verifiche", "I prossimi compiti, verifiche ed eventi, giorno per giorno."),
    average("Media", "La media generale e quella del periodo in corso."),
    nextTest("Prossima verifica", "La prossima verifica con il conto alla rovescia.");

    /**
     * Le misure della galleria (quelle dei widget di iOS sull'iPhone: piccolo, medio e grande). Su
     * Android ogni widget si ridimensiona, quindi anche i piccoli di iOS hanno una forma larga.
     */
    val sizes: List<DpSize>
        get() = when (this) {
            timetable, average -> listOf(SMALL, MEDIUM, LARGE)
            agenda -> listOf(MEDIUM, LARGE)
            now, nextTest -> listOf(SMALL, MEDIUM)
        }

    /**
     * La misura dell'anteprima nella scelta dei widget: quella con cui si aggiunge (4 × 3 o 2 × 2 celle),
     * con le celle un po' più alte che larghe del launcher dei Pixel: così l'immagine riempie lo spazio e
     * Orario e Compiti si vedono nella forma grande, quella che avranno una volta aggiunti.
     */
    val previewSize: DpSize
        get() = when (this) {
            timetable, agenda -> DpSize(360.dp, 300.dp)
            now, average, nextTest -> DpSize(164.dp, 178.dp)
        }

    /** Il widget di questo tipo; con `preview` mostra quell'istantanea invece dei dati dell'app. */
    fun widget(preview: WidgetPreview? = null): BCWWidget = when (this) {
        timetable -> TimetableWidget(preview)
        now -> NowWidget(preview)
        agenda -> AgendaWidget(preview)
        average -> AverageWidget(preview)
        nextTest -> NextTestWidget(preview)
    }

    /** Il ricevitore registrato nel manifest. */
    val receiver: Class<out GlanceAppWidgetReceiver>
        get() = when (this) {
            timetable -> TimetableWidgetReceiver::class.java
            now -> NowWidgetReceiver::class.java
            agenda -> AgendaWidgetReceiver::class.java
            average -> AverageWidgetReceiver::class.java
            nextTest -> NextTestWidgetReceiver::class.java
        }

    companion object {
        val SMALL = DpSize(164.dp, 164.dp)
        val MEDIUM = DpSize(350.dp, 164.dp)
        val LARGE = DpSize(350.dp, 365.dp)

        fun of(receiver: String?): WidgetKind? = entries.firstOrNull { it.receiver.name == receiver }
    }
}

/**
 * Un'istantanea da mostrare al posto dei dati dell'app (galleria del menu di debug, configurazione,
 * anteprime della scelta dei widget, prove), con lo sfondo; `frozen` ferma il tempo che manca.
 */
class WidgetPreview(val snapshot: WidgetSnapshot, val background: WidgetBackground = WidgetBackground.system, val frozen: Boolean = false)

/**
 * Un widget di BCW: legge i dati dell'app (`WidgetSnapshot.from`) e lo sfondo scelto per quel
 * widget, e si dispone con la misura esatta che gli dà il launcher (come le famiglie di iOS, ma
 * continue: ogni widget si ridimensiona).
 */
abstract class BCWWidget(val kind: WidgetKind, private val preview: WidgetPreview?) : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    /** Ciò che il widget disegna: i dati dell'app e il tema. */
    private class Content(val settings: ThemeSettings, val light: BCWColors, val dark: BCWColors, val snapshot: WidgetSnapshot)

    private suspend fun load(context: Context): Content {
        val model = Widgets.model(context)
        val settings = ThemeSettings.from(model.preferences)
        val light = bcwColors(context, settings, dark = false)
        val dark = bcwColors(context, settings, dark = true)
        // Lo stato dell'app si legge sul thread principale, come fa l'interfaccia.
        return Content(settings, light, dark, preview?.snapshot ?: withContext(Dispatchers.Main) { WidgetSnapshot.from(model, light, dark) })
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loaded = Widgets.revision.value
        val first = load(context)
        provideContent {
            // Glance tiene viva la composizione per quasi un minuto e intanto non ripassa da qui: senza
            // rileggere i dati a ogni aggiornamento, dopo l'acquisto di BCW+ il widget resterebbe bloccato.
            val content by produceState(first) {
                if (preview == null) Widgets.revision.collect { if (it != loaded) value = load(context) }
            }
            val background = preview?.background ?: WidgetBackground.of(currentState<Preferences>()[Widgets.backgroundKey])
            val palette = remember(background, content) { WidgetPalette(content.light, content.dark, background, content.settings) }
            CompositionLocalProvider(LocalPalette provides palette, LocalFrozen provides (preview?.frozen == true)) {
                WidgetRoot(kind, content.snapshot)
            }
        }
    }
}

/** Margine del contenuto, come i widget di iOS. */
private val contentPadding = 16.dp

/**
 * Il contenitore di ogni widget: lo sfondo (la superficie del tema, o il contenitore per "Lezione in
 * corso" e "Prossima verifica"), gli angoli del launcher, il margine e il collegamento del tocco.
 */
@Composable
private fun WidgetRoot(kind: WidgetKind, snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    val size = LocalSize.current
    val pen = remember(palette) { Pen(context, palette) }
    val width = (size.width - contentPadding * 2).coerceAtLeast(40.dp)
    val height = (size.height - contentPadding * 2).coerceAtLeast(40.dp)
    val color = when {
        snapshot.locked -> palette.surface
        kind == WidgetKind.now -> palette.containerBackground { it.primaryContainer }
        kind == WidgetKind.nextTest -> palette.containerBackground { it.tertiaryContainer }
        else -> palette.surface
    }
    val shaped = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceModifier.background(color).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        GlanceModifier.shaped(R.drawable.widget_background, color)
    }
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().then(shaped).clickable(Widgets.open(context, link(kind, snapshot)))
            .padding(contentPadding),
    ) {
        WidgetBody(kind, snapshot, pen, width, height)
    }
}

@Composable
private fun WidgetBody(kind: WidgetKind, snapshot: WidgetSnapshot, pen: Pen, width: Dp, height: Dp) {
    if (snapshot.locked) {
        LockedContent(snapshot, pen, width, height)
        return
    }
    when (kind) {
        WidgetKind.timetable -> TimetableContent(snapshot, pen, width, height)
        WidgetKind.now -> NowContent(snapshot, pen, width, height)
        WidgetKind.agenda -> AgendaContent(snapshot, pen, width, height)
        WidgetKind.average -> AverageContent(snapshot, pen, width, height)
        WidgetKind.nextTest -> NextTestContent(snapshot, pen, width, height)
    }
}

/** Dove porta il tocco: il giorno mostrato nell'orario o nella Dashboard, i Voti o, senza BCW+, l'acquisto. */
private fun link(kind: WidgetKind, snapshot: WidgetSnapshot): String = when {
    snapshot.locked -> "bcw://plus"
    kind == WidgetKind.average -> "bcw://voti"
    kind == WidgetKind.timetable || kind == WidgetKind.now ->
        if (snapshot.signedIn && snapshot.hasTimetable) TimetableDay(snapshot).link else "bcw://orario"
    kind == WidgetKind.agenda ->
        AgendaDay.of(snapshot).firstOrNull()?.let { "bcw://dashboard?giorno=${Dates.dayKey(it.day)}" } ?: "bcw://dashboard"
    else -> nextTest(snapshot)?.let { "bcw://dashboard?giorno=${Dates.dayKey(it.day)}" } ?: "bcw://dashboard"
}

// MARK: - Widget e ricevitori (i nomi delle classi sono nel manifest)

class TimetableWidget(preview: WidgetPreview? = null) : BCWWidget(WidgetKind.timetable, preview)
class NowWidget(preview: WidgetPreview? = null) : BCWWidget(WidgetKind.now, preview)
class AgendaWidget(preview: WidgetPreview? = null) : BCWWidget(WidgetKind.agenda, preview)
class AverageWidget(preview: WidgetPreview? = null) : BCWWidget(WidgetKind.average, preview)
class NextTestWidget(preview: WidgetPreview? = null) : BCWWidget(WidgetKind.nextTest, preview)

class TimetableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimetableWidget()
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()
}

class AgendaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AgendaWidget()
}

class AverageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AverageWidget()
}

class NextTestWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextTestWidget()
}

// MARK: - Aggiornamenti

/** Aggiorna i widget quando cambiano i dati (orario, agenda, voti, tema) e l'ora (lezioni, mezzanotte). */
object Widgets {
    /** Lo sfondo scelto per un widget (stato di Glance del widget). */
    val backgroundKey = stringPreferencesKey("background")

    /** Cresce a ogni aggiornamento dei dati: i widget con la composizione ancora viva li rileggono. */
    val revision = MutableStateFlow(0)

    /** Ridisegna tutti i widget aggiunti. */
    suspend fun updateAll(context: Context) {
        revision.value += 1
        for (kind in WidgetKind.entries) redraw(context, kind)
    }

    /** Ridisegna i widget di un tipo, se ce ne sono. */
    suspend fun update(context: Context, kind: WidgetKind) {
        revision.value += 1
        redraw(context, kind)
    }

    private suspend fun redraw(context: Context, kind: WidgetKind) {
        if (count(context, kind) > 0) kind.widget().updateAll(context)
    }

    /** Quanti widget di un tipo ci sono nella schermata Home. */
    fun count(context: Context, kind: WidgetKind): Int {
        val manager = AppWidgetManager.getInstance(context) ?: return 0
        return runCatching { manager.getAppWidgetIds(ComponentName(context, kind.receiver)).size }.getOrDefault(0)
    }

    /** Quanti widget di BCW ci sono nella schermata Home (per il menu di debug e gli aggiornamenti a mezzanotte). */
    fun installedCount(context: Context): Int = WidgetKind.entries.sumOf { count(context, it) }

    /** Lo sfondo scelto per un widget (`Predefinito` se non l'ha mai scelto). */
    suspend fun background(context: Context, appWidgetId: Int): WidgetBackground {
        val id = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
        return WidgetBackground.of(getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[backgroundKey])
    }

    /** Sceglie lo sfondo di un widget e lo ridisegna. */
    suspend fun setBackground(context: Context, appWidgetId: Int, kind: WidgetKind, background: WidgetBackground) {
        val id = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
        updateAppWidgetState(context, id) { it[backgroundKey] = background.name }
        kind.widget().update(context, id)
    }

    fun model(context: Context): AppModel = (context.applicationContext as BCWApplication).model

    fun open(context: Context, link: String): Action = actionStartActivity(
        Intent(context, BCWActivity::class.java).setData(Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )

    /** Un thread solo per comporre le anteprime (Glance non vuole composizioni in parallelo). */
    private val composer by lazy { Executors.newSingleThreadExecutor { Thread(it, "bcw-widget").apply { isDaemon = true } }.asCoroutineDispatcher() }

    /**
     * Compone un widget come lo riceverebbe il launcher, con l'istantanea e lo sfondo dati (galleria
     * del menu di debug, anteprima della configurazione).
     */
    suspend fun render(context: Context, kind: WidgetKind, preview: WidgetPreview, size: DpSize): RemoteViews =
        withContext(composer) { kind.widget(preview).compose(context, size = size, state = emptyPreferences()) }
}
