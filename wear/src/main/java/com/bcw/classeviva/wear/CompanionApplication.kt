package com.bcw.classeviva.wear

import android.app.Application
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.CloudAPI
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlatformHooks
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.ReminderPlanItem
import com.bcw.classeviva.data.companion.CompanionSide
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.platform.ReminderScheduler
import com.bcw.classeviva.platform.WearableTransport
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.wear.platform.BackgroundRefresh
import com.bcw.classeviva.wear.platform.Diagnostics
import com.bcw.classeviva.wear.platform.Surfaces
import com.bcw.classeviva.wear.ui.theme.wearColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * BCW Companion per Wear OS: un solo `AppModel` per processo (lo stesso dell'app per il telefono), con i ganci
 * verso l'orologio. L'app è indipendente dal telefono; quando lo raggiunge si allinea con lui (`CompanionLink`).
 */
class CompanionApplication : Application() {
    lateinit var model: AppModel
        private set

    private var dataJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        DebugOverrides.init(this)
        PlusStore.init(this)
        CloudAPI.clientName = "BCW Companion"
        Notifier.activity = MainActivity::class.java
        Notifier.createChannels(this, live = false)
        model = AppModel(this, side = CompanionSide.watch)
        // I colori del tema si generano intanto che si crea l'activity (come sul telefono).
        val theme = ThemeSettings.from(model.preferences)
        Thread({ wearColors(theme) }, "bcw-tema").start()
        model.hooks = object : PlatformHooks {
            override fun notify(title: String, body: String, tag: String, channel: String) {
                val route = when {
                    tag.startsWith("bcw.news.grades") -> Route.GRADES
                    tag.startsWith("bcw.news.agenda") -> Route.AGENDA
                    tag.startsWith("bcw.news.notes") -> Route.NOTES
                    tag.startsWith("bcw.news.absences") -> Route.ABSENCES
                    else -> Route.HOME
                }
                Notifier.show(this@CompanionApplication, title, body, tag, channel, Route.link(route))
            }

            // Vuoto con BCW sul telefono: i suoi promemoria compaiono già anche sull'orologio.
            override fun rescheduleReminders(plan: List<ReminderPlanItem>) = ReminderScheduler.reschedule(this@CompanionApplication, plan)

            override fun dataChanged() {
                // I cambi ravvicinati si uniscono, come sul telefono.
                dataJob?.cancel()
                dataJob = model.scope.launch {
                    delay(700)
                    Surfaces.updateAll(this@CompanionApplication)
                    BackgroundRefresh.schedule(this@CompanionApplication, model)
                }
            }

            override fun companionDiagnostics(): String = Diagnostics.report(this@CompanionApplication, model)

            override fun companionReloadWidgets() = Surfaces.updateAll(this@CompanionApplication)

            override fun companionTestNotification(kind: NewsKind?) = Diagnostics.testNotification(this@CompanionApplication, model, kind)
        }
        PlusStore.onChange = { model.dataChanged() }
        // In background (riquadri, complicazioni, messaggi del telefono) solo la cache.
        model.bootstrap(refresh = false)
        WearableTransport.link = model.companion
        model.companion.start(WearableTransport(this, CompanionSide.watch))
    }
}
