package com.bcw.classeviva.wear.surfaces

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.wear.compose.material3.ColorScheme as WearColorScheme
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.material3.CardColors
import androidx.wear.protolayout.material3.CardDefaults.filledTonalCardColors
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.DataCardStyle
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.graphicDataCard
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textDataCard
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.material3.titleCard
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.padding
import androidx.wear.protolayout.types.LayoutColor
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import androidx.wear.tiles.tile
import androidx.wear.tiles.timeInterval
import androidx.wear.tiles.timeline
import androidx.wear.tiles.timelineEntry
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.timetable.LiveLesson
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.MainActivity
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.TimetableMoment
import com.bcw.classeviva.wear.data.WatchAgenda
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.data.dayName
import com.bcw.classeviva.wear.ui.theme.gradeTone
import com.bcw.classeviva.wear.ui.theme.tintColors
import com.bcw.classeviva.wear.ui.theme.wearColors
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

private val Color.layout: LayoutColor get() = LayoutColor(toArgb())

/** I ruoli dell'app per i riquadri, che hanno una loro `ColorScheme` con gli stessi nomi. */
fun tileColors(c: WearColorScheme) = ColorScheme(
    primary = c.primary.layout, primaryDim = c.primaryDim.layout, primaryContainer = c.primaryContainer.layout,
    onPrimary = c.onPrimary.layout, onPrimaryContainer = c.onPrimaryContainer.layout,
    secondary = c.secondary.layout, secondaryDim = c.secondaryDim.layout, secondaryContainer = c.secondaryContainer.layout,
    onSecondary = c.onSecondary.layout, onSecondaryContainer = c.onSecondaryContainer.layout,
    tertiary = c.tertiary.layout, tertiaryDim = c.tertiaryDim.layout, tertiaryContainer = c.tertiaryContainer.layout,
    onTertiary = c.onTertiary.layout, onTertiaryContainer = c.onTertiaryContainer.layout,
    surfaceContainerLow = c.surfaceContainerLow.layout, surfaceContainer = c.surfaceContainer.layout,
    surfaceContainerHigh = c.surfaceContainerHigh.layout,
    onSurface = c.onSurface.layout, onSurfaceVariant = c.onSurfaceVariant.layout,
    outline = c.outline.layout, outlineVariant = c.outlineVariant.layout,
    background = c.background.layout, onBackground = c.onBackground.layout,
    error = c.error.layout, errorDim = c.errorDim.layout, errorContainer = c.errorContainer.layout,
    onError = c.onError.layout, onErrorContainer = c.onErrorContainer.layout,
)

/** Apre una schermata di BCW Companion: i riquadri possono passare all'activity solo degli extra. */
private fun Context.open(route: String): Clickable = clickable(
    ActionBuilders.LaunchAction.Builder().setAndroidActivity(
        ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name)
            .addKeyToExtraMapping(MainActivity.EXTRA_ROUTE, ActionBuilders.stringExtra(route)).build(),
    ).build(),
    id = route,
)

/**
 * Un riquadro di BCW Companion, con il layout e i componenti di Material 3 per i riquadri di Wear OS e i colori
 * dell'app. Come le complicazioni ha una linea temporale: il sistema passa da una lezione all'altra da solo.
 */
abstract class CompanionTile : Material3TileService() {
    /** I momenti in cui il contenuto cambia, dal più vicino (`now`). */
    protected open fun changes(now: Long, model: AppModel): List<Long> =
        listOf(now, LivePlan.dayStart(Dates.fromEpochMillis(now).toLocalDate().plusDays(1)))

    protected abstract fun MaterialScope.layout(time: Long, now: Long, model: AppModel): LayoutElement

    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val (model, state) = SurfaceState.of(this@CompanionTile)
        val now = System.currentTimeMillis()
        fun render(layout: MaterialScope.() -> LayoutElement) = themed(this@CompanionTile, requestParams.deviceConfiguration, model, layout)
        if (state != SurfaceState.ready) return tile(timeline(timelineEntry(render { messageTile(this@CompanionTile, state.title, state.message, Route.HOME) })))
        val times = changes(now, model)
        val entries = times.mapIndexed { index, time ->
            val end = times.getOrNull(index + 1)
            // L'ultima voce vale sempre: è quella che resta se il riquadro non viene aggiornato.
            timelineEntry(render { layout(time, now, model) }, end?.let { timeInterval(time.milliseconds, it.milliseconds) })
        }
        return tile(timeline(*entries.toTypedArray()), freshness = 6.hours)
    }

    companion object {
        /** I colori scelti in Aspetto, letti a ogni richiesta (quelli passati al servizio sarebbero fissi). */
        fun themed(context: Context, device: DeviceParameters, model: AppModel, layout: MaterialScope.() -> LayoutElement): LayoutElement {
            val settings = ThemeSettings.from(model.preferences)
            return materialScope(context, device, allowDynamicTheme = settings.dynamicColor, defaultColorScheme = tileColors(wearColors(settings)), layout = layout)
        }
    }
}

/** "Orario": la lezione in corso, o la prossima. */
class TimetableTile : CompanionTile() {
    override fun changes(now: Long, model: AppModel) = TimetableMoment.changes(now, model)

    override fun MaterialScope.layout(time: Long, now: Long, model: AppModel) =
        timetableTile(this@TimetableTile, TimetableMoment.at(time, model, now), time)
}

/** "Compiti e verifiche": quanti ne restano nei prossimi 14 giorni e la prossima verifica. */
class AgendaTile : CompanionTile() {
    override fun MaterialScope.layout(time: Long, now: Long, model: AppModel): LayoutElement {
        val moment = Dates.fromEpochMillis(time)
        val events = WatchAgenda.days(model, moment.toLocalDate()).flatMap { it.events }
        return agendaTile(
            this@AgendaTile,
            homework = events.count { it.kind == AgendaKind.homework && !model.preferences.isCompleted(it) },
            tests = events.count { it.kind == AgendaKind.test },
            nextTest = WatchAgenda.nextTest(model, moment)?.let { dayName(it.day, time) },
        )
    }
}

/** "Media": la media generale e quella del periodo in corso. */
class AverageTile : CompanionTile() {
    override fun MaterialScope.layout(time: Long, now: Long, model: AppModel): LayoutElement {
        val book = model.gradeBook
        val today = Dates.fromEpochMillis(time).toLocalDate()
        val period = book.activePeriods.firstOrNull { it.contains(today) } ?: book.activePeriods.lastOrNull()
        return averageTile(this@AverageTile, book.average(), period?.let { p -> book.average(p.position)?.let { p.name to it } })
    }
}

object Tiles {
    private val services = listOf(TimetableTile::class.java, AgendaTile::class.java, AverageTile::class.java)

    fun updateAll(context: Context) = services.forEach { TileService.getUpdater(context).requestUpdate(it) }
}

// MARK: Layout

private fun MaterialScope.edge(context: Context, label: String, route: String) =
    textEdgeButton(onClick = context.open(route)) { text(label.layoutString) }

/** Un riquadro senza dati: perché, e cosa fare. */
fun MaterialScope.messageTile(context: Context, title: String, message: String, route: String, button: String = "Apri"): LayoutElement = primaryLayout(
    titleSlot = { text(title.layoutString) },
    mainSlot = { text(message.layoutString, typography = Typography.TITLE_MEDIUM, color = colorScheme.onSurface, maxLines = 4) },
    bottomSlot = { edge(context, button, route) },
)

fun MaterialScope.timetableTile(context: Context, moment: TimetableMoment, time: Long): LayoutElement = when (moment) {
    is TimetableMoment.Today -> {
        val phase = moment.phase
        val lesson = phase.lesson
        val end = WatchTimetable.time(phase.end)
        when {
            phase.kind == LivePhase.Kind.lesson && lesson != null ->
                lessonTile(context, "In corso", lesson, "Fino alle $end", Route.NOW, phase.next?.let { "Poi ${it.title}" } ?: "Ultima lezione")
            lesson != null -> lessonTile(
                context, if (phase.kind == LivePhase.Kind.pause) phase.title ?: "Pausa" else "Oggi", lesson, "Dalle ${WatchTimetable.time(lesson.start)}",
                Route.TIMETABLE, plural(moment.lessons, "1 lezione", "# lezioni").takeIf { phase.kind == LivePhase.Kind.before } ?: phase.next?.let { "Poi ${it.title}" },
            )
            else -> messageTile(context, "Orario", "${phase.title ?: "Pausa"} fino alle $end", Route.TIMETABLE, "Orario")
        }
    }
    is TimetableMoment.Later -> lessonTile(
        context, dayName(moment.day, time), moment.lessons.first(), "Dalle ${WatchTimetable.time(moment.lessons.first().start)}", Route.TIMETABLE,
        "${plural(moment.lessons.size, "1 lezione", "# lezioni")}, fino alle ${WatchTimetable.time(moment.lessons.last().end)}",
    )
    TimetableMoment.Over -> messageTile(context, "Orario", "Nessuna lezione nei prossimi giorni", Route.TIMETABLE, "Orario")
    TimetableMoment.Missing -> messageTile(context, "Orario", "Crea l'orario con BCW sul telefono", Route.TIMETABLE)
}

/** Da questa larghezza in dp Material 3 considera grande lo schermo di un orologio. */
private const val LARGE_SCREEN = 225

/** Un'aula breve non va a capo a metà ("Aula" e, da solo, "12"). */
private fun String.unbroken() = if (length <= 12) replace(' ', '\u00A0') else this

private fun MaterialScope.lessonTile(context: Context, title: String, lesson: LiveLesson, detail: String, route: String, after: String?): LayoutElement {
    val tint = tintColors(lesson.tint)
    return primaryLayout(
        titleSlot = { text(title.layoutString) },
        mainSlot = {
            titleCard(
                onClick = context.open(route),
                title = { text(lesson.title.layoutString, maxLines = 2) },
                content = {
                    val details = listOfNotNull(detail, "Verifica".takeIf { lesson.isTest }, lesson.room.ifEmpty { null }?.unbroken()).joinToString(" · ")
                    // Sugli schermi grandi c'è posto anche per ciò che viene dopo.
                    val large = deviceConfiguration.screenWidthDp >= LARGE_SCREEN
                    text((if (large && after != null) "$details\n$after" else details).layoutString, maxLines = if (large) 3 else 2)
                },
                height = expand(),
                colors = CardColors(
                    backgroundColor = tint.container.layout, titleColor = tint.onContainer.layout, contentColor = tint.onContainer.layout,
                ),
            )
        },
        bottomSlot = { edge(context, "Orario", Route.TIMETABLE) },
    )
}

/** `nextTest`: il giorno della prossima verifica ("Domani"). */
fun MaterialScope.agendaTile(context: Context, homework: Int, tests: Int, nextTest: String?): LayoutElement = primaryLayout(
    titleSlot = { text((nextTest?.let { "Verifica ${it.lowercase()}" } ?: "Prossimi ${WatchAgenda.DAYS} giorni").layoutString) },
    mainSlot = {
        fun card(count: Int, one: String, more: String): MaterialScope.() -> LayoutElement = {
            textDataCard(
                onClick = context.open(Route.AGENDA), width = expand(), height = expand(), colors = filledTonalCardColors(),
                style = DataCardStyle.smallCompactDataCardStyle(), contentPadding = padding(4f),
                title = { text("$count".layoutString) }, content = { text((if (count == 1) one else more).layoutString) },
            )
        }
        buttonGroup {
            buttonGroupItem(card(homework, "compito", "compiti"))
            buttonGroupItem(card(tests, "verifica", "verifiche"))
        }
    },
    bottomSlot = { edge(context, "Compiti", Route.AGENDA) },
)

fun MaterialScope.averageTile(context: Context, average: Double?, period: Pair<String, Double>?): LayoutElement {
    if (average == null) return messageTile(context, "Media", "Nessun voto", Route.GRADES, "Voti")
    val tone = gradeTone(average)
    return primaryLayout(
        titleSlot = { text((period?.let { (name, value) -> "$name ${GradeFormat.average(value)}" } ?: "Voti").layoutString) },
        mainSlot = {
            graphicDataCard(
                onClick = context.open(Route.GRADES), height = expand(), colors = filledTonalCardColors(),
                graphic = {
                    circularProgressIndicator(
                        staticProgress = (average / 10).toFloat().coerceIn(0f, 1f),
                        colors = ProgressIndicatorColors(tone.color.layout, tone.container.layout),
                    )
                },
                title = { text(GradeFormat.average(average).layoutString) },
                content = { text("Media".layoutString) },
            )
        },
        bottomSlot = { edge(context, "Voti", Route.GRADES) },
    )
}
