package com.bcw.classeviva.platform

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Aggiornamento in background (come `BGAppRefreshTask` dell'app iOS): circa ogni ora, con la rete,
 * scarica i dati per le notifiche delle novità, riallinea promemoria, widget e lezione in corso.
 */
object BackgroundRefresh {
    private const val NAME = "bcw.refresh"

    fun schedule(context: Context, model: AppModel) {
        val wanted = model.phase == Phase.signedIn && !model.isDemo && NewsKind.entries.any { model.preferences.newsEnabled(it) }
        val work = WorkManager.getInstance(context)
        if (!wanted) {
            work.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS, 15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Quello che fa l'aggiornamento in background (anche dal menu di debug, come `BackgroundRefresh.run`
     * di iOS): i dati per le novità, poi widget e lezione in corso.
     */
    suspend fun run(context: Context) {
        val app = context.applicationContext as BCWApplication
        withContext(Dispatchers.Main) {
            val model = app.model
            if (model.phase == Phase.signedIn && !model.isDemo) model.refreshAll()
            // Un acquisto di BCW+ completato con l'app chiusa va confermato a Google entro tre giorni.
            PlusStore.refresh()
            // BCW Companion sa che le novità sono già state controllate da qui.
            model.companion.publish()
        }
        LiveUpdates.refresh(context)
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        BackgroundRefresh.run(applicationContext)
        return Result.success()
    }
}
