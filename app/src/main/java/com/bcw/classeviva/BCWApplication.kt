package com.bcw.classeviva

import android.app.Application
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.PlatformHooks
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.ReminderPlanItem
import com.bcw.classeviva.data.companion.CompanionSide
import com.bcw.classeviva.platform.BackgroundRefresh
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.platform.ReminderScheduler
import com.bcw.classeviva.platform.WearableTransport
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.generatedTheme
import com.bcw.classeviva.widget.Widgets
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** L'applicazione: un solo `AppModel` per processo, con i ganci verso Android. */
class BCWApplication : Application() {
    lateinit var model: AppModel
        private set

    private var dataJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        // Prima di tutto il resto: BCW+ e le prove del menu di debug valgono anche in background (widget).
        DebugOverrides.init(this)
        PlusStore.init(this)
        Notifier.activity = MainActivity::class.java
        Notifier.createChannels(this)
        model = AppModel(this)
        // I colori del tema (ColorEngine, oltre 100 ms in debug) si generano in background mentre
        // si crea l'activity: il primo disegno li trova pronti invece di aspettarli.
        val theme = ThemeSettings.from(model.preferences)
        if (!theme.dynamicColor) Thread({ generatedTheme(theme.accent, theme.style, theme.contrast) }, "bcw-tema").start()
        model.hooks = object : PlatformHooks {
            override fun notify(title: String, body: String, tag: String, channel: String) {
                val link = when {
                    tag.startsWith("bcw.news.grades") -> "bcw://voti"
                    tag.startsWith("bcw.news.agenda") -> "bcw://dashboard"
                    else -> "bcw://tu"
                }
                Notifier.show(this@BCWApplication, title, body, tag, channel, link)
            }

            override fun rescheduleReminders(plan: List<ReminderPlanItem>) = ReminderScheduler.reschedule(this@BCWApplication, plan)

            override fun dataChanged() {
                // I cambi ravvicinati si uniscono (come `WidgetExporter` dell'app iOS, 700 ms).
                dataJob?.cancel()
                dataJob = model.scope.launch {
                    delay(700)
                    Widgets.updateAll(this@BCWApplication)
                    LiveUpdates.refresh(this@BCWApplication)
                    BackgroundRefresh.schedule(this@BCWApplication, model)
                }
            }

            override fun companionAskedAccounts() {
                // Con BCW aperta basta il dialogo; altrimenti una notifica porta qui.
                if (MainActivity.isVisible) return
                Notifier.show(
                    this@BCWApplication, "BCW Companion", "L'orologio chiede di accedere con gli account di questo telefono. Tocca per confermare.",
                    "bcw.companion.accounts", Notifier.NEWS, "bcw://app",
                )
            }
        }
        // Dopo un acquisto o un rimborso di BCW+ widget, lezione in corso e BCW Companion si aggiornano subito.
        PlusStore.onChange = { model.dataChanged() }
        // All'avvio in background (widget, notifiche) solo la cache: l'aggiornamento parte aprendo l'app.
        model.bootstrap(refresh = false)
        // BCW Companion su Wear OS (4.2): impostazioni, orario e "Accedi con il telefono".
        WearableTransport.link = model.companion
        model.companion.start(WearableTransport(this, CompanionSide.phone))
    }
}
