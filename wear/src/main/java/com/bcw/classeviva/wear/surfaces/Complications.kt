package com.bcw.classeviva.wear.surfaces

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import androidx.annotation.DrawableRes
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.GradeFormat
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.plural
import com.bcw.classeviva.wear.R
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.data.TimetableMoment
import com.bcw.classeviva.wear.data.WatchAgenda
import com.bcw.classeviva.wear.data.WatchTimetable
import com.bcw.classeviva.wear.data.WatchYear
import com.bcw.classeviva.wear.data.dayName
import java.time.Instant
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Il contenuto di una complicazione, uguale per tutti i formati: il quadrante sceglie il formato e lo disegna nel
 * suo stile. Il testo breve ha al massimo 7 caratteri.
 */
data class ComplicationContent(
    @DrawableRes val icon: Int,
    /** Testo breve e, sopra o sotto, il suo titolo. */
    val short: ComplicationText,
    val shortTitle: String? = null,
    /** Testo lungo e la riga più piccola. */
    val long: String,
    val longTitle: String? = null,
    val value: Float = 0f,
    val max: Float = 1f,
    val description: String,
    val route: String,
) {
    fun data(type: ComplicationType, context: Context): ComplicationData? {
        val image = MonochromaticImage.Builder(Icon.createWithResource(context, icon)).build()
        val tap = openIntent(context, route)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(short, plain(description))
                .setTitle(shortTitle?.let(::plain)).setMonochromaticImage(image).setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain(long), plain(description))
                .setTitle(longTitle?.let(::plain)).setMonochromaticImage(image).setTapAction(tap).build()
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(value.coerceIn(0f, max), 0f, max, plain(description))
                .setText(short).setTitle(shortTitle?.let(::plain)).setMonochromaticImage(image).setTapAction(tap).build()
            else -> null
        }
    }
}

fun plain(text: String): ComplicationText = PlainComplicationText.Builder(text).build()

/** Il tempo che manca, aggiornato dal quadrante ("38m"). */
private fun remaining(end: Long): ComplicationText = TimeDifferenceComplicationText.Builder(
    TimeDifferenceStyle.SHORT_SINGLE_UNIT, CountDownTimeReference(Instant.ofEpochMilli(end)),
).setMinimumTimeUnit(TimeUnit.MINUTES).build()

/** Le tre lettere di una materia ("MAT"). */
private fun initials(title: String): String = title.take(3).uppercase(Locale.ITALIAN)

/**
 * Una complicazione di BCW Companion. Legge i dati dall'app stessa (il servizio gira nel suo processo) e dà al
 * quadrante una linea temporale: cambia da sola all'ora giusta, senza svegliare l'app.
 */
abstract class CompanionComplication(@DrawableRes private val icon: Int, private val route: String) : SuspendingTimelineComplicationDataSourceService() {
    /** I momenti in cui il contenuto cambia, dal più vicino (`now`). */
    protected open fun changes(now: Long, model: AppModel, type: ComplicationType): List<Long> =
        listOf(now, LivePlan.dayStart(Dates.fromEpochMillis(now).toLocalDate().plusDays(1)))

    protected abstract fun content(time: Long, now: Long, model: AppModel): ComplicationContent

    /** L'esempio nell'elenco delle complicazioni. */
    protected abstract val sample: ComplicationContent

    override fun getPreviewData(type: ComplicationType): ComplicationData? = sample.data(type, this)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline? {
        val (model, state) = SurfaceState.of(this)
        val type = request.complicationType
        if (state != SurfaceState.ready) {
            val short = if (state == SurfaceState.locked) "BCW+" else "Accedi"
            val content = ComplicationContent(icon, plain(short), long = state.message, longTitle = "BCW", description = state.message, route = Route.HOME)
            return content.data(type, this)?.let { ComplicationDataTimeline(it, emptyList()) }
        }
        val now = System.currentTimeMillis()
        val times = changes(now, model, type)
        // L'ultimo tratto non ha una fine: è il contenuto che resta se nessuno aggiorna la complicazione.
        val last = content(times.last(), now, model).data(type, this) ?: return null
        return ComplicationDataTimeline(last, times.zipWithNext().mapNotNull { (start, end) ->
            content(start, now, model).data(type, this)?.let { TimelineEntry(TimeInterval(Instant.ofEpochMilli(start), Instant.ofEpochMilli(end)), it) }
        })
    }
}

/** "Lezione in corso": l'avanzamento della lezione, o quando comincia la prossima. */
class LessonComplication : CompanionComplication(R.drawable.ic_timetable, Route.NOW) {
    /** L'anello avanza di dodicesimi d'ora. */
    override fun changes(now: Long, model: AppModel, type: ComplicationType) =
        TimetableMoment.changes(now, model, step = if (type == ComplicationType.RANGED_VALUE) 5 * 60_000L else null)

    override fun content(time: Long, now: Long, model: AppModel) = content(TimetableMoment.at(time, model, now), time)

    override val sample = ComplicationContent(
        R.drawable.ic_timetable, plain("38m"), "MAT", "Matematica", "Fino alle 09:55 · Aula 12", 0.4f,
        description = "Matematica, fino alle 09:55", route = Route.NOW,
    )

    companion object {
        fun content(moment: TimetableMoment, time: Long): ComplicationContent {
            fun make(short: ComplicationText, title: String?, long: String, longTitle: String?, value: Float = 0f, route: String = Route.TIMETABLE) =
                ComplicationContent(R.drawable.ic_timetable, short, title, long, longTitle, value, description = listOfNotNull(long, longTitle).joinToString(", "), route = route)
            return when (moment) {
                is TimetableMoment.Today -> {
                    val phase = moment.phase
                    val lesson = phase.lesson
                    val end = WatchTimetable.time(phase.end)
                    val value = ((time - phase.start).toFloat() / (phase.end - phase.start)).coerceIn(0f, 1f)
                    when (phase.kind) {
                        LivePhase.Kind.lesson -> make(
                            remaining(phase.end), lesson?.title?.let(::initials), lesson?.title.orEmpty(),
                            listOfNotNull("Fino alle $end", lesson?.room?.ifEmpty { null }).joinToString(" · "), value, Route.NOW,
                        )
                        LivePhase.Kind.pause -> make(
                            remaining(phase.end), lesson?.title?.let(::initials) ?: "Pausa", phase.title ?: "Pausa",
                            lesson?.let { "Alle ${WatchTimetable.time(it.start)} ${it.title}" } ?: "Fino alle $end", value,
                            if (phase.breakID != null) Route.NOW else Route.TIMETABLE,
                        )
                        else -> make(
                            plain(lesson?.let { WatchTimetable.time(it.start) } ?: end), lesson?.title?.let(::initials), lesson?.title.orEmpty(),
                            lesson?.let { listOfNotNull("Alle ${WatchTimetable.time(it.start)}", it.room.ifEmpty { null }).joinToString(" · ") },
                        )
                    }
                }
                is TimetableMoment.Later -> {
                    val first = moment.lessons.first()
                    val start = WatchTimetable.time(first.start)
                    make(plain(start), dayName(moment.day, time).take(3), first.title, "${dayName(moment.day, time)} alle $start")
                }
                TimetableMoment.Over -> make(plain("Finite"), null, "Lezioni finite", null)
                TimetableMoment.Missing -> make(plain("Vuoto"), null, "Nessun orario", null)
            }
        }
    }
}

/** "Prossima verifica": giorno e materia. */
class NextTestComplication : CompanionComplication(R.drawable.ic_test, Route.AGENDA) {
    override fun content(time: Long, now: Long, model: AppModel): ComplicationContent {
        val test = WatchAgenda.nextTest(model, Dates.fromEpochMillis(time))
            ?: return ComplicationContent(R.drawable.ic_test, plain("Nessuna"), null, "Nessuna verifica", "Nei prossimi 14 giorni", description = "Nessuna verifica in programma", route = Route.AGENDA)
        val subject = test.subjectName ?: test.title.nameCased()
        val day = dayName(test.day, time)
        val title = if (test.isFullDay) day else "$day alle ${Fmt.time(test.begin)}"
        return ComplicationContent(
            R.drawable.ic_test, plain(Fmt.shortDay(test.day)), initials(subject), subject, "Verifica · $title",
            description = "Verifica di $subject, $title", route = Route.AGENDA,
        )
    }

    override val sample = ComplicationContent(
        R.drawable.ic_test, plain("22 dic"), "FIS", "Fisica", "Verifica · Domani", description = "Verifica di Fisica, domani", route = Route.AGENDA,
    )
}

/** "Media": la media generale su 10 e quella del periodo in corso. */
class AverageComplication : CompanionComplication(R.drawable.ic_grades, Route.GRADES) {
    override fun content(time: Long, now: Long, model: AppModel): ComplicationContent {
        val book = model.gradeBook
        val average = book.average() ?: return ComplicationContent(
            R.drawable.ic_grades, plain("–"), "Media", "Nessun voto", null, 0f, 10f, "Nessun voto", Route.GRADES,
        )
        val text = GradeFormat.average(average)
        val today = Dates.fromEpochMillis(time).toLocalDate()
        val period = (book.activePeriods.firstOrNull { it.contains(today) } ?: book.activePeriods.lastOrNull())
            ?.let { p -> book.average(p.position)?.let { "${p.name} ${GradeFormat.average(it)}" } }
        return ComplicationContent(R.drawable.ic_grades, plain(text), "Media", "Media $text", period, average.toFloat(), 10f, "Media generale $text", Route.GRADES)
    }

    override val sample = ComplicationContent(
        R.drawable.ic_grades, plain("7,42"), "Media", "Media 7,42", "Pentamestre 7,60", 7.42f, 10f, "Media generale 7,42", Route.GRADES,
    )
}

/** "Anno scolastico": quanta parte dei giorni di lezione è passata. */
class YearComplication : CompanionComplication(R.drawable.ic_calendar, Route.CALENDAR) {
    override fun content(time: Long, now: Long, model: AppModel): ComplicationContent {
        val year = WatchYear.of(model.calendarDays, Dates.fromEpochMillis(time).toLocalDate()) ?: return ComplicationContent(
            R.drawable.ic_calendar, plain("–"), "Anno", "Anno scolastico", "Calendario non ancora pubblicato", 0f, 100f, "Calendario scolastico non ancora pubblicato", Route.CALENDAR,
        )
        val left = plural(year.remaining, "1 giorno al termine", "# giorni al termine")
        return ComplicationContent(
            R.drawable.ic_calendar, plain("${year.percent}%"), "Anno", "${year.percent}% dell'anno", left, year.percent.toFloat(), 100f,
            "${year.percent}% dell'anno scolastico, $left", Route.CALENDAR,
        )
    }

    override val sample = ComplicationContent(
        R.drawable.ic_calendar, plain("39%"), "Anno", "39% dell'anno", "110 giorni al termine", 39f, 100f, "39% dell'anno scolastico", Route.CALENDAR,
    )
}

object Complications {
    val services = listOf(LessonComplication::class.java, NextTestComplication::class.java, AverageComplication::class.java, YearComplication::class.java)

    fun updateAll(context: Context) = services.forEach {
        ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, it)).requestUpdateAll()
    }
}
