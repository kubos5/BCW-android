package com.bcw.classeviva.platform

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import androidx.core.graphics.drawable.IconCompat
import androidx.graphics.shapes.toPath
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.R
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.timetable.EntryTint
import com.bcw.classeviva.data.timetable.LiveActivityChoice
import com.bcw.classeviva.data.timetable.LiveItem
import com.bcw.classeviva.data.timetable.LiveLesson
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.icons.IconPaths
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.WidgetKind
import com.bcw.classeviva.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Come parte la prova della lezione in corso dal menu di debug (come `DemoStart` di iOS). */
enum class LiveDemoStart(val title: String) {
    soon("Tra una fase"),
    running("Lezione in corso"),
    last("Ultima lezione"),
    scheduled("Programmata tra 30 s"),
}

/**
 * Cosa fa un tocco sulla notifica (Impostazioni › Orario › Lezione in corso, come
 * `LiveActivityTapAction` di iOS 4.1, chiave `liveActivityTapAction`).
 */
enum class LiveTapAction(val title: String) {
    `open`("Apri BCW"),
    timetable("Apri l'orario"),
    event("Mostra l'evento");

    companion object {
        fun of(value: String): LiveTapAction = entries.firstOrNull { it.name == value } ?: timetable
    }
}

/**
 * Cosa segue la barra della notifica (Impostazioni › Orario › Lezione in corso, chiave
 * `liveActivityProgress`, solo su questo dispositivo): di serie, dalla 4.1.2, solo la lezione in corso
 * (o l'attesa e l'intervallo in corso); altrimenti tutta la giornata, divisa nei colori delle materie.
 */
enum class LiveProgress(val title: String) {
    lesson("Solo la lezione in corso"),
    day("Tutta la giornata");

    companion object {
        fun of(value: String): LiveProgress = entries.firstOrNull { it.name == value } ?: lesson
    }
}

/**
 * La lezione in corso in una notifica che si aggiorna da sola, come l'attività in diretta dell'app iOS
 * (su Android 16 è un Live Update: in evidenza nella barra di stato e nella schermata di blocco).
 *
 * Il contenuto segue le fasi del giorno (`LivePlan`): mezz'ora prima della prima lezione il conto alla
 * rovescia all'inizio, poi la lezione con il tempo che manca, intervalli e ore libere con la lezione dopo,
 * "Lezioni finite" per dieci minuti. Il tempo è un cronometro di sistema, che conta da solo; la barra
 * divide la giornata nei colori delle materie, con un punto sulle verifiche e la forma della fase che
 * avanza. Nella barra di stato il tempo è compatto ("1h39", "45min"), o esteso con "Ora estesa".
 *
 * Parte da sola nei giorni di lezione (`liveUpdates`) o dalla card in cima all'orario di oggi; fermata (dal
 * pulsante "Ferma per oggi", dalla card o togliendola dalle notifiche) quel giorno non riparte da sola. Con
 * la scheda Orario nascosta o BCW+ bloccata non c'è. Lo stesso allarme ridisegna i widget all'inizio e alla
 * fine di ogni evento.
 */
object LiveUpdates {
    private const val TAG = "bcw.live"
    private const val ACTION_PHASE = "com.bcw.classeviva.LIVE"
    private const val ACTION_TICK = "com.bcw.classeviva.LIVE_TICK"
    private const val ACTION_WIDGETS = "com.bcw.classeviva.WIDGETS_TICK"
    private const val ACTION_DISMISSED = "com.bcw.classeviva.LIVE_DISMISSED"
    private const val ACTION_STOP = "com.bcw.classeviva.LIVE_STOP"

    /** Il giorno in cui la notifica è in vista (per il pulsante della card in cima all'orario). */
    var shownDay by mutableStateOf<LocalDate?>(null)
        private set

    /** La prova del menu di debug è in corso (anche se non ancora in vista). */
    var isDemoRunning by mutableStateOf(false)
        private set

    /** Cosa mostra la notifica, per il menu di debug. */
    var status by mutableStateOf("Nessuna")
        private set

    private fun state(context: Context) = context.getSharedPreferences("bcw.live", Context.MODE_PRIVATE)

    private fun broadcast(context: Context, action: String, request: Int) = PendingIntent.getBroadcast(
        context, request, Intent(context, LiveUpdateReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Android 16 la mette in evidenza (barra di stato, schermata di blocco); `null` prima di Android 16. */
    fun canPromote(context: Context): Boolean? =
        if (Build.VERSION.SDK_INT >= 36) context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications() else null

    /** La notifica può esserci: scheda Orario visibile e BCW+ sbloccata (come l'attività in diretta di iOS). */
    fun isAvailable(model: AppModel): Boolean = model.preferences.showsTimetableTab && PlusStore.isUnlocked

    // MARK: Avvio a mano

    /** Avvia (anche con l'impostazione spenta) o ferma la notifica per oggi. */
    fun setToday(context: Context, on: Boolean) {
        val today = Dates.dayKey(LocalDate.now())
        val edit = state(context).edit().putString(if (on) "forced" else "stopped", today).remove(if (on) "stopped" else "forced")
        if (!on) clearDemo(edit)
        edit.apply()
        refresh(context)
    }

    /** Menu di debug: chiude subito la notifica, anche quella della prova; oggi non riparte da sola. */
    fun stopToday(context: Context) = setToday(context, false)

    internal fun onDismissed(context: Context) {
        val edit = state(context).edit().putString("stopped", Dates.dayKey(LocalDate.now())).remove("forced")
        clearDemo(edit)
        edit.apply()
        shownDay = null
        refresh(context)
    }

    // MARK: Prova

    /**
     * Menu di debug: un orario finto attorno a adesso, anche senza account né lezioni (`sampleItems`),
     * con fasi da `unit` secondi. Resta finché non finisce, anche riaprendo BCW. `false` se non può
     * partire (notifiche spente, scheda Orario nascosta o BCW+ bloccata).
     */
    fun startDemo(context: Context, unit: Int, start: LiveDemoStart): Boolean {
        val app = context.applicationContext as? BCWApplication ?: return false
        if (!Notifier.canNotify(context) || !isAvailable(app.model)) return false
        val now = System.currentTimeMillis() / 1000 * 1000
        val step = unit.coerceAtLeast(10) * 1000L
        val delay = if (start == LiveDemoStart.scheduled) 30_000L else 0L
        val first = when (start) {
            LiveDemoStart.soon, LiveDemoStart.scheduled -> now + delay + step
            LiveDemoStart.running -> now + step - 2 * step
            LiveDemoStart.last -> now + step - 7 * step
        }
        state(context).edit()
            .putLong("demoStart", first).putLong("demoUnit", step).putLong("demoFrom", now + delay)
            // Una prova nuova parte anche se oggi la notifica è stata fermata.
            .remove("stopped")
            .apply()
        refresh(context)
        return true
    }

    /** Menu di debug: ferma la prova; la notifica torna quella dell'orario vero (se c'è). */
    fun stopDemo(context: Context) {
        val edit = state(context).edit()
        clearDemo(edit)
        edit.apply()
        refresh(context)
    }

    private fun clearDemo(edit: android.content.SharedPreferences.Editor) {
        edit.remove("demoStart").remove("demoUnit").remove("demoFrom")
        isDemoRunning = false
    }

    // MARK: Aggiornamento

    /** Il piano di oggi e da quando mostrarlo. */
    private class Source(val plan: LivePlan, val showFrom: Long, val demo: Boolean, val day: LocalDate)

    private fun source(context: Context, model: AppModel, now: Long): Source? {
        val saved = state(context)
        val today = LocalDate.now()
        val demoStart = saved.getLong("demoStart", 0)
        if (demoStart > 0) {
            val unit = saved.getLong("demoUnit", 60_000)
            val plan = LivePlan.of(LivePlan.sampleItems(demoStart, unit))
            if (plan != null && now < plan.dismissAt) {
                isDemoRunning = true
                return Source(plan, saved.getLong("demoFrom", 0), demo = true, day = today)
            }
            // Finita: la prova si toglie da sola.
            val edit = saved.edit()
            clearDemo(edit)
            edit.apply()
        }
        isDemoRunning = false
        if (model.phase != Phase.signedIn) return null
        val key = Dates.dayKey(today)
        if (saved.getString("stopped", null) == key) return null
        val forced = saved.getString("forced", null) == key
        val plan = LivePlan.of(items(model, today, model.preferences.liveUpdates || forced)) ?: return null
        // Avviata a mano: subito (anche molto prima della prima lezione); da sola mezz'ora prima.
        return Source(plan, if (forced) 0 else plan.autoStart, demo = false, day = today)
    }

    /** Gli eventi di oggi per la notifica: "Mostra" sempre, "Non mostrare" mai, gli altri con `showsByDefault`. */
    internal fun items(model: AppModel, day: LocalDate, showsByDefault: Boolean): List<LiveItem> {
        val store = model.timetable
        val content = store.dayContent(day, model.events(day), splitAtBreaks = true)
        val midnight = LivePlan.dayStart(day)
        return store.entriesOn(day, includingDraft = false).filter {
            when (it.liveActivity) {
                LiveActivityChoice.show -> true
                LiveActivityChoice.hide -> false
                null -> showsByDefault
            }
        }.map {
            LiveItem(
                it.id, it.displayTitle, it.room, it.teacher, midnight + it.start * 60_000L, midnight + it.end * 60_000L,
                store.tint(it), isTest = content.badges[it.id]?.isTest == true, isBreak = it.isBreak,
            )
        }
    }

    fun refresh(context: Context) {
        val app = context.applicationContext as? BCWApplication ?: return
        val model = app.model
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(broadcast(context, ACTION_PHASE, 7))
        alarms.cancel(broadcast(context, ACTION_TICK, 9))
        alarms.cancel(broadcast(context, ACTION_WIDGETS, 11))
        val now = System.currentTimeMillis()
        // I widget si ridisegnano all'inizio e alla fine di ogni evento di oggi e a mezzanotte (il
        // giorno dell'orario, "Oggi" e "Domani" nell'agenda, il conto alla rovescia della verifica).
        val midnight = LivePlan.dayStart(LocalDate.now())
        val today = if (model.phase == Phase.signedIn) model.timetable.entriesOn(LocalDate.now(), includingDraft = false) else emptyList()
        val changes = today.flatMap { listOf(it.start, it.end) }.map { midnight + it * 60_000L }.toMutableList()
        val widgets = Widgets.installedCount(context) > 0
        if (widgets) changes += Dates.epochMillis(LocalDate.now().plusDays(1).atStartOfDay())
        val source = source(context, model, now)
        var tick: Long? = null
        when {
            source == null || !isAvailable(model) || !Notifier.canNotify(context) -> hide(context)
            now < source.showFrom -> {
                hide(context)
                status = "${if (source.demo) "Prova" else "Oggi"} · parte alle ${clock(source.showFrom)}"
                changes += source.showFrom
            }
            else -> {
                tick = post(context, model, source, now)
                changes += source.plan.phases.map { it.start } + source.plan.dismissAt
                if (tick == null) hide(context) else changes += source.plan.phase(now).timerChanges
            }
        }
        val next = changes.filter { it > now }.minOrNull()
        // Senza cambi oggi si ricontrolla domattina presto (l'orario di domani può cambiare nel frattempo).
        val at = next ?: Dates.epochMillis(LocalDate.now().plusDays(1).atTime(6, 0))
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 5_000L, broadcast(context, ACTION_PHASE, 7))
        // Barra e tempo nella barra di stato: aggiornati solo a schermo acceso (allarme che non sveglia).
        if (tick != null && (next == null || tick < next)) alarms.setWindow(AlarmManager.RTC, tick, 5_000L, broadcast(context, ACTION_TICK, 9))
        // Durante una lezione la barra del widget "Lezione in corso" avanza ogni 5 minuti (il tempo che
        // manca va avanti da solo), anche questa solo a schermo acceso.
        if (widgets && Widgets.count(context, WidgetKind.now) > 0) {
            val minute = Dates.minuteOfDay(Dates.now())
            val inLesson = DebugOverrides.widgetNowLesson || today.any { !it.isBreak && it.start <= minute && minute < it.end }
            val at = now + 5 * 60_000L
            if (inLesson && (next == null || at < next)) alarms.setWindow(AlarmManager.RTC, at, 30_000L, broadcast(context, ACTION_WIDGETS, 11))
        }
    }

    private fun hide(context: Context) {
        NotificationManagerCompat.from(context).cancel(TAG, 0)
        shownDay = null
        status = if (isDemoRunning) "Prova in attesa" else "Nessuna"
    }

    /** Gli istanti in cui il tempo nella barra di stato perde delle cifre ("1h00" → "59min", "1min" → secondi). */
    private val LivePhase.timerChanges: List<Long>
        get() = if (kind == LivePhase.Kind.finished) emptyList() else listOf(countdownEnd - 3_600_000L, countdownEnd - 60_000L)

    // MARK: Notifica

    /** Mostra la notifica della fase in corso; il prossimo aggiornamento della barra (o `null` se non c'è). */
    private fun post(context: Context, model: AppModel, source: Source, now: Long): Long? {
        val plan = source.plan
        val phase = plan.phase(now)
        val prefs = model.preferences
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val colors = bcwColors(context, ThemeSettings.from(prefs), dark)
        val texts = LiveTexts(phase, plan.lessons.size)
        val accent = accent(phase, colors)
        val remaining = phase.countdownEnd - now
        val finished = phase.kind == LivePhase.Kind.finished

        val builder = NotificationCompat.Builder(context, Notifier.LIVE)
            .setSmallIcon(com.bcw.classeviva.core.R.drawable.ic_notification)
            .setSubText(texts.eyebrow)
            .setContentTitle(texts.title)
            .setContentText(texts.text)
            .setLargeIcon(phaseBitmap(context, phase, colors, accent, 160))
            .setStyle(
                if (LiveProgress.of(prefs.string("liveActivityProgress")) == LiveProgress.lesson) phaseProgress(context, phase, now, colors)
                else progress(context, plan, phase, now, colors),
            )
            .setOngoing(!finished)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setLocalOnly(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setRequestPromotedOngoing(!finished)
            .setColor(colors.scheme.primary.toArgb())
            .setContentIntent(tapIntent(context, prefs.string("liveActivityTapAction"), phase, source))
            .setDeleteIntent(broadcast(context, ACTION_DISMISSED, 8))
        if (finished) {
            builder.setShowWhen(false).setTimeoutAfter((plan.dismissAt - now).coerceAtLeast(1_000L))
        } else {
            // Conto alla rovescia di sistema: va avanti da solo, senza aggiornamenti.
            builder.setWhen(phase.countdownEnd).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            // Nella barra di stato: compatto di serie ("1h39", "45min"), il cronometro con "Ora estesa" e nell'ultimo minuto.
            if (!prefs.bool("liveActivityExtendedTime") && remaining >= 60_000L) builder.setShortCriticalText(compactTime(remaining))
            builder.addAction(NotificationCompat.Action.Builder(null, "Ferma per oggi", broadcast(context, ACTION_STOP, 10)).build())
        }
        try {
            NotificationManagerCompat.from(context).notify(TAG, 0, builder.build())
        } catch (_: SecurityException) {
            return null
        }
        shownDay = source.day
        status = "${if (source.demo) "Prova" else "Oggi"} · ${texts.title}"
        if (finished) return null
        // Il prossimo minuto del tempo compatto (e della barra); nella prova più spesso, le fasi sono brevi.
        val minuteTick = if (remaining > 60_000L) phase.countdownEnd - (remaining / 60_000L) * 60_000L else phase.countdownEnd
        val tick = if (source.demo) minOf(minuteTick, now + 10_000L) else minuteTick
        return tick.coerceAtLeast(now + 1_000L)
    }

    /** "1h39", "45min" (minuti interi rimasti, come l'isola compatta di iOS 4.1). */
    internal fun compactTime(remaining: Long): String {
        val minutes = remaining / 60_000L
        return if (minutes >= 60) "${minutes / 60}h${String.format(Locale.ROOT, "%02d", minutes % 60)}" else "${minutes}min"
    }

    private fun clock(millis: Long): String {
        val t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime()
        return String.format(Locale.ROOT, "%02d:%02d", t.hour, t.minute)
    }

    /** Colore della fase: la materia della lezione (anche quella che aspetta), il primario nelle pause e alla fine. */
    private fun accent(phase: LivePhase, colors: BCWColors): Color = when (phase.kind) {
        LivePhase.Kind.before, LivePhase.Kind.lesson -> phase.lesson?.tint?.let { tintColor(it, colors) } ?: colors.scheme.primary
        LivePhase.Kind.pause, LivePhase.Kind.finished -> colors.scheme.primary
    }

    private fun tintColor(tint: EntryTint, colors: BCWColors): Color = when (tint) {
        is EntryTint.Subject -> colors.subject(tint.index).color
        EntryTint.Break -> colors.breakTint
        is EntryTint.Hex -> Color(0xFF000000.toInt() or tint.hex)
    }

    /**
     * La giornata nella barra: un tratto per ogni lezione nel colore della materia, pause e ore libere
     * neutre, un punto rosso sulle verifiche (al più quattro) e la forma della fase che avanza.
     */
    private fun progress(context: Context, plan: LivePlan, phase: LivePhase, now: Long, colors: BCWColors): NotificationCompat.ProgressStyle {
        val dayStart = plan.firstStart
        val stops = plan.phases.filter { it.kind == LivePhase.Kind.lesson || it.kind == LivePhase.Kind.pause }
        val style = NotificationCompat.ProgressStyle().setStyledByProgress(true)
        val neutral = colors.scheme.outlineVariant.toArgb()
        var total = 0
        // Al più 15 tratti: oltre, le pause si uniscono alla lezione dopo.
        val merge = stops.size > 15
        var carry = 0
        for (stop in stops) {
            val length = ((stop.end - stop.start) / 1000).toInt().coerceAtLeast(1)
            if (stop.kind == LivePhase.Kind.pause && merge) {
                carry += length
                continue
            }
            val color = if (stop.kind == LivePhase.Kind.lesson) stop.lesson?.tint?.let { tintColor(it, colors).toArgb() } ?: neutral else neutral
            style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(length + carry).setColor(color))
            total += length + carry
            carry = 0
        }
        if (carry > 0) {
            style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(carry).setColor(neutral))
            total += carry
        }
        if (total <= 0) return style
        plan.lessons.filter { it.isTest }.take(4).forEach { lesson ->
            val at = ((lesson.start - dayStart) / 1000).toInt().coerceIn(0, total)
            style.addProgressPoint(NotificationCompat.ProgressStyle.Point(at).setColor(colors.scheme.error.toArgb()))
        }
        style.setProgress(((now - dayStart) / 1000).toInt().coerceIn(0, total))
        val tracker = phaseBitmap(context, phase, colors, accent(phase, colors), 72, outlined = true)
        style.setProgressTrackerIcon(IconCompat.createWithBitmap(tracker))
        return style
    }

    /**
     * Solo la fase in corso nella barra (4.1.2, richiesta dell'utente): la lezione nel colore della
     * materia, l'attesa prima dell'inizio e gli intervalli neutri, a lezioni finite la barra piena. Un
     * punto rosso dove comincia una verifica: all'inizio della lezione, o alla fine dell'attesa se la
     * prossima lezione ne ha una.
     */
    private fun phaseProgress(context: Context, phase: LivePhase, now: Long, colors: BCWColors): NotificationCompat.ProgressStyle {
        val style = NotificationCompat.ProgressStyle().setStyledByProgress(true)
        val neutral = colors.scheme.outlineVariant.toArgb()
        val finished = phase.kind == LivePhase.Kind.finished
        val total = ((phase.countdownEnd - phase.start) / 1000).toInt().coerceAtLeast(1)
        val color = if (phase.kind == LivePhase.Kind.lesson) phase.lesson?.tint?.let { tintColor(it, colors).toArgb() } ?: neutral else neutral
        style.addProgressSegment(NotificationCompat.ProgressStyle.Segment(total).setColor(color))
        if (phase.lesson?.isTest == true && !finished) {
            val at = if (phase.kind == LivePhase.Kind.lesson) 0 else total
            style.addProgressPoint(NotificationCompat.ProgressStyle.Point(at).setColor(colors.scheme.error.toArgb()))
        }
        style.setProgress(if (finished) total else ((now - phase.start) / 1000).toInt().coerceIn(0, total))
        val tracker = phaseBitmap(context, phase, colors, accent(phase, colors), 72, outlined = true)
        style.setProgressTrackerIcon(IconCompat.createWithBitmap(tracker))
        return style
    }

    /** Un tocco: BCW, l'orario del giorno o il dettaglio dell'evento della fase (come iOS 4.1). */
    private fun tapIntent(context: Context, action: String, phase: LivePhase, source: Source): PendingIntent {
        val day = Dates.dayKey(source.day)
        val link = when (LiveTapAction.of(action)) {
            LiveTapAction.`open` -> null
            LiveTapAction.timetable -> "bcw://orario?giorno=$day"
            LiveTapAction.event -> phase.eventID?.let { "bcw://orario?giorno=$day&evento=$it" } ?: "bcw://orario?giorno=$day"
        }
        return Notifier.openApp(context, link, 77)
    }

    // MARK: Forme

    /**
     * La forma di Material 3 Expressive della fase (`ActivityPhaseShape` di iOS): la sigla della materia
     * nel suo colore (biscotto durante la lezione, sole prima dell'inizio), la tazza nelle pause, la
     * spunta alla fine. Con `outlined` un bordo del colore della superficie (per la barra).
     */
    private fun phaseBitmap(context: Context, phase: LivePhase, colors: BCWColors, accent: Color, size: Int, outlined: Boolean = false): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val name = when (phase.kind) {
            LivePhase.Kind.before -> "sunny"
            LivePhase.Kind.lesson -> "cookie12Sided"
            LivePhase.Kind.pause -> "cookie9Sided"
            LivePhase.Kind.finished -> "circle"
        }
        val path = ShapeNames.polygon(name).toPath(Path())
        val inset = if (outlined) size * 0.08f else 0f
        path.transform(Matrix().apply {
            setScale(size - inset * 2, size - inset * 2)
            postTranslate(inset, inset)
        })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (outlined) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = inset * 2
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = colors.scheme.surface.toArgb()
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        paint.color = accent.toArgb()
        canvas.drawPath(path, paint)
        val on = colors.scheme.surface.toArgb()
        when (phase.kind) {
            LivePhase.Kind.before, LivePhase.Kind.lesson -> if (!outlined) {
                val letters = LiveTexts.initials(phase.lesson?.title ?: "", 2)
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = on
                    textAlign = Paint.Align.CENTER
                    typeface = ResourcesCompat.getFont(context, R.font.google_sans_flex)
                    fontVariationSettings = "'wght' 700, 'ROND' 100"
                    textSize = size * 0.36f
                }
                val bounds = android.graphics.Rect()
                text.getTextBounds(letters, 0, letters.length, bounds)
                canvas.drawText(letters, size / 2f, size / 2f - bounds.exactCenterY(), text)
            }
            LivePhase.Kind.pause -> drawIcon(canvas, "coffeeFill", size * (if (outlined) 0.46f else 0.5f), size, on)
            LivePhase.Kind.finished -> drawIcon(canvas, "checkCircleFill", size * 0.56f, size, on)
        }
        return bitmap
    }

    /** Un'icona Material Symbols (tracciato 960 × 960) al centro. */
    private fun drawIcon(canvas: Canvas, name: String, side: Float, size: Int, color: Int) {
        val data = IconPaths.paths[name] ?: return
        val path = runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: return
        val scale = side / 960f
        path.transform(Matrix().apply {
            setTranslate(0f, 960f)
            postScale(scale, scale)
            postTranslate((size - side) / 2f, (size - side) / 2f)
        })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(TAG, 0)
        shownDay = null
        val alarms = context.getSystemService(AlarmManager::class.java)
        alarms.cancel(broadcast(context, ACTION_PHASE, 7))
        alarms.cancel(broadcast(context, ACTION_TICK, 9))
    }

    internal fun onReceive(context: Context, action: String?) {
        when (action) {
            ACTION_DISMISSED -> onDismissed(context)
            ACTION_STOP -> setToday(context, false)
            else -> refresh(context)
        }
    }

    internal fun isTick(action: String?) = action == ACTION_TICK

    /** L'avanzamento del widget "Lezione in corso": ridisegna solo quello. */
    internal fun isWidgetTick(action: String?) = action == ACTION_WIDGETS
}

/** I testi di una fase (`ActivityPhaseText` di iOS). */
internal class LiveTexts(private val phase: LivePhase, private val lessonCount: Int) {
    private fun time(millis: Long): String {
        val t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime()
        return String.format(Locale.ROOT, "%02d:%02d", t.hour, t.minute)
    }

    /** Sopra il titolo, nell'intestazione della notifica. */
    val eyebrow: String
        get() = when (phase.kind) {
            LivePhase.Kind.before -> "Prima lezione"
            LivePhase.Kind.lesson -> when {
                phase.next == null && lessonCount > 1 -> "Ultima lezione"
                lessonCount > 1 -> "Adesso · ${phase.position} di $lessonCount"
                else -> "Adesso"
            }
            LivePhase.Kind.pause -> "Adesso"
            LivePhase.Kind.finished -> "Oggi"
        }

    val title: String
        get() = when (phase.kind) {
            LivePhase.Kind.before, LivePhase.Kind.lesson -> phase.lesson?.title ?: ""
            LivePhase.Kind.pause -> phase.title ?: "Pausa"
            LivePhase.Kind.finished -> "Lezioni finite"
        }

    /**
     * Sotto il titolo: aula e docente della lezione (con "Verifica" davanti), dove e quando si comincia,
     * nelle pause la lezione dopo con l'aula (dove andare), a lezioni finite l'ora dell'ultima.
     */
    val text: String
        get() = when (phase.kind) {
            LivePhase.Kind.before -> phase.lesson?.let { lesson ->
                listOfNotNull("Alle ${time(lesson.start)}", place(lesson).ifEmpty { null }, "Verifica".takeIf { lesson.isTest }).joinToString(" · ")
            } ?: ""
            LivePhase.Kind.lesson -> phase.lesson?.let { lesson ->
                val parts = listOf(lesson.room, lesson.teacher).filter { it.isNotEmpty() }
                val detail = if (parts.isEmpty()) "${time(lesson.start)}–${time(lesson.end)}" else parts.joinToString(" · ")
                if (lesson.isTest) "Verifica · $detail" else detail
            } ?: ""
            LivePhase.Kind.pause -> phase.lesson?.let { lesson ->
                listOfNotNull("Poi alle ${time(lesson.start)} · ${lesson.title}", lesson.room.ifEmpty { null }).joinToString(" · ")
            } ?: "Fino alle ${time(phase.end)}"
            LivePhase.Kind.finished -> "L'ultima è finita alle ${time(phase.start)}"
        }

    companion object {
        /** Aula, o docente. */
        fun place(lesson: LiveLesson): String = lesson.room.ifEmpty { lesson.teacher }

        /** Sigla della materia nella forma: una lettera, o due ("Ma", "EF"). */
        fun initials(title: String, max: Int): String {
            val words = title.split(Regex("[^\\p{L}]+")).filter { it.length > 2 }
            if (max >= 2 && words.size >= 2) return words.take(2).map { it.first() }.joinToString("").uppercase(Locale.ITALIAN)
            val letters = (words.firstOrNull() ?: title).filter { it.isLetter() }
            val first = letters.firstOrNull() ?: return ""
            return if (max >= 2) first.uppercase(Locale.ITALIAN) + letters.drop(1).take(1).lowercase(Locale.ITALIAN) else first.uppercase(Locale.ITALIAN)
        }
    }
}

class LiveUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LiveUpdates.onReceive(context, intent.action)
        // Il minuto della barra non tocca i widget: solo i passaggi di fase e gli eventi dell'orario.
        if (LiveUpdates.isTick(intent.action)) return
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (LiveUpdates.isWidgetTick(intent.action)) Widgets.update(context, WidgetKind.now) else Widgets.updateAll(context)
            } finally {
                result.finish()
            }
        }
    }
}

/**
 * Dopo il riavvio del telefono, un cambio d'ora o di fuso o un aggiornamento dell'app gli allarmi vanno
 * rifatti: promemoria e lezione in corso, con i dati salvati (l'attesa della cache tiene vivo il
 * processo finché non sono rifatti, al massimo 8 secondi).
 */
class BootReceiver : BroadcastReceiver() {
    private val actions = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in actions) return
        val app = context.applicationContext as? BCWApplication ?: return
        val result = goAsync()
        app.model.scope.launch {
            try {
                withTimeoutOrNull(8_000) { app.model.awaitCache() }
                app.model.rescheduleAfterSystemChange()
                LiveUpdates.refresh(context)
            } finally {
                result.finish()
            }
        }
    }
}

