package com.bcw.classeviva.platform

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.R
import com.bcw.classeviva.data.smart.engine.GemmaModel.State
import com.bcw.classeviva.data.smart.engine.ModelDownload
import com.bcw.classeviva.data.smart.engine.ModelFile
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.util.isMetered

/**
 * Il download di Gemma in una notifica che si aggiorna da sola, come "Lezione in corso" (`LiveUpdates`): da Android 16
 * QPR1 è un Live Update, con la percentuale nella barra di stato. Si può sospendere, riprendere e fermare da lì. Quando il
 * download aspetta la rete, finisce o non riesce, una notifica normale lo dice.
 */
object ModelNotification {
    /** Quella del lavoro in corso. */
    const val LIVE = 960
    /** L'ultima, quando quella del lavoro la toglie Android. */
    private const val LAST = 961

    internal const val PAUSE = "com.bcw.classeviva.MODEL_PAUSE"
    internal const val RESUME = "com.bcw.classeviva.MODEL_RESUME"
    internal const val STOP = "com.bcw.classeviva.MODEL_STOP"
    internal const val HIDE = "com.bcw.classeviva.MODEL_HIDE"

    private const val LINK = "bcw://modello"

    // MARK: Mostrare

    private var updated = 0L

    /**
     * A che punto è, al massimo ogni tre secondi: Android ricomincia a preparare la notifica a ogni aggiornamento, quindi
     * con uno al secondo su un telefono lento non compariva mai (visto sull'emulatore). Niente se nel frattempo il lavoro
     * si è fermato (`isRunning`): tornerebbe quella in diretta, senza nessuno che la aggiorni.
     */
    @Synchronized
    internal fun update(context: Context, state: State, isRunning: () -> Boolean = { true }) {
        val now = SystemClock.elapsedRealtime()
        if (now - updated < 3_000 && state is State.Downloading || ModelDownload.of(context).isHidden || !isRunning()) return
        updated = now
        show(context, LIVE, live(context, state))
    }

    /** L'ultima, al posto di quella del lavoro. */
    @Synchronized
    internal fun leave(context: Context, notification: Notification?) {
        NotificationManagerCompat.from(context).cancel(LIVE)
        if (notification != null) show(context, LAST, notification)
    }

    internal fun clear(context: Context) = NotificationManagerCompat.from(context).run { cancel(LIVE); cancel(LAST) }

    private fun show(context: Context, id: Int, notification: Notification) {
        if (!Notifier.canNotify(context)) return
        try { NotificationManagerCompat.from(context).notify(id, notification) } catch (_: SecurityException) {}
    }

    // MARK: Notifiche

    /** Il download in corso. */
    internal fun live(context: Context, state: State): Notification {
        val look = look(context)
        val progress = (state as? State.Downloading)?.progress ?: (state as? State.Waiting)?.progress ?: 1f
        val checking = state == State.Checking
        val percent = "${(progress * 100).toInt()}%"
        val style = NotificationCompat.ProgressStyle()
            .addProgressSegment(NotificationCompat.ProgressStyle.Segment(SCALE).setColor(look.primary))
            .setProgress((progress * SCALE).toInt().coerceIn(0, SCALE))
            .setProgressIndeterminate(checking)
        if (!checking) style.setProgressTrackerIcon(IconCompat.createWithBitmap(look.tracker))
        return builder(context, look, if (checking) "Controllo Gemma 4" else "Scarico Gemma 4", if (checking) "Quasi pronto: ci vuole meno di un minuto." else amount(progress))
            .setStyle(style)
            .setOngoing(true)
            .setRequestPromotedOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            // Compare subito: Android 12 e 13 aspetterebbero dieci secondi.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setDeleteIntent(broadcast(context, HIDE))
            .apply {
                if (!checking) {
                    setShortCriticalText(percent).setSubText(percent)
                    addAction(action(context, "Sospendi", PAUSE)).addAction(action(context, "Ferma", STOP))
                }
            }
            .build()
    }

    /**
     * Com'è finita una corsa del download: `null` se non c'è niente da dire, o se si vede già in BCW. `networkLost`: l'ha
     * fermata la rete (appena cade il Wi-Fi Android può darlo ancora per attivo).
     */
    internal fun ending(context: Context, outcome: ModelDownload.Outcome, networkLost: Boolean = false): Notification? {
        val download = ModelDownload.of(context)
        val state = download.state
        val look by lazy { look(context) }
        return when (outcome) {
            ModelDownload.Outcome.stopped -> null
            ModelDownload.Outcome.paused -> if (!download.pausedFromNotification) null else
                builder(context, look, "Download di Gemma 4 sospeso", "${amount((state as? State.Paused)?.progress ?: 0f)}: riprendi quando vuoi, da qui o da BCW.")
                    .addAction(action(context, "Riprendi", RESUME)).addAction(action(context, "Ferma", STOP)).build()
            ModelDownload.Outcome.interrupted -> if (download.isHidden) null else download.waiting.let { waiting ->
                val title = if (waiting.needsWifi && (networkLost || isMetered(context))) "Gemma 4 aspetta il Wi-Fi" else "Il download di Gemma 4 è in attesa"
                builder(context, look, title, "${amount(waiting.progress)}: riparte da solo appena può.")
                    .setDeleteIntent(broadcast(context, HIDE))
                    .addAction(action(context, "Sospendi", PAUSE)).addAction(action(context, "Ferma", STOP)).build()
            }
            ModelDownload.Outcome.failed -> if (ModelDownload.isInView) null else
                builder(context, look, "Gemma 4 non si è scaricato", (state as? State.Failed)?.message.orEmpty())
                    .addAction(action(context, "Riprova", RESUME)).build()
            ModelDownload.Outcome.done -> if (ModelDownload.isInView) null else
                builder(context, look, "Gemma 4 è pronto", "È sul telefono e funziona anche senza connessione.").build()
        }
    }

    private fun builder(context: Context, look: Look, title: String, text: String) = NotificationCompat.Builder(context, Notifier.MODELS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setLargeIcon(look.icon)
        .setColor(look.primary)
        .setShowWhen(false)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setLocalOnly(true)
        .setAutoCancel(true)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setContentIntent(Notifier.openApp(context, LINK, LIVE))

    private fun amount(progress: Float) = "${(progress * ModelFile.BYTES / 1_000_000).toInt()} MB di ${ModelFile.BYTES / 1_000_000} MB"

    private fun action(context: Context, title: String, action: String) = NotificationCompat.Action.Builder(null, title, broadcast(context, action)).build()

    private fun broadcast(context: Context, action: String) = PendingIntent.getBroadcast(
        context, LIVE, Intent(context, ModelNotificationReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // MARK: Aspetto

    /** Colori e forme del tema: a ogni aggiornamento sono gli stessi, quindi non si ridisegnano. */
    private class Look(val theme: Any, val primary: Int, val icon: Bitmap, val tracker: Bitmap)

    private var look: Look? = null

    @Synchronized
    private fun look(context: Context): Look {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val settings = ThemeSettings.from((context.applicationContext as BCWApplication).model.preferences)
        val theme = settings to dark
        look?.takeIf { it.theme == theme }?.let { return it }
        val colors = bcwColors(context, settings, dark)
        val primary = colors.scheme.primary
        return Look(
            theme, primary.toArgb(),
            icon = NotificationArt.shape("cookie12Sided", colors, primary, 160) { canvas, on -> NotificationArt.icon(canvas, "memory", 84f, 160, on) },
            tracker = NotificationArt.shape("cookie9Sided", colors, primary, 72, outlined = true) { _, _ -> },
        ).also { look = it }
    }

    /** I passi della barra. */
    private const val SCALE = 1_000
}

/** I pulsanti della notifica del download. */
class ModelNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val download = ModelDownload.of(context)
        when (intent.action) {
            ModelNotification.PAUSE -> download.pause(fromNotification = true)
            ModelNotification.RESUME -> download.start()
            ModelNotification.STOP -> download.stop()
            ModelNotification.HIDE -> download.isHidden = true
        }
    }
}
