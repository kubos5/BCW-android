package com.bcw.classeviva.wear.platform

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.wear.CompanionApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Aggiornamento in background dell'orologio, che controlla le novità da sé: circa ogni ora con almeno una notifica
 * accesa, altrimenti ogni sei ore per riquadri e complicazioni. I tipi controllati da poco dal telefono non
 * vengono notificati di nuovo (`CompanionLink.delivers`).
 */
object BackgroundRefresh {
    private const val NAME = "bcw.refresh"

    /** Ore tra un aggiornamento e l'altro già programmate (0: nessun aggiornamento). */
    private var scheduled: Long? = null

    fun schedule(context: Context, model: AppModel) {
        val hours = when {
            model.phase != Phase.signedIn || model.isDemo || !PlusStore.isUnlocked -> 0L
            NewsKind.entries.any { model.preferences.newsEnabled(it) } -> 1L
            else -> 6L
        }
        if (scheduled == hours) return
        scheduled = hours
        val work = WorkManager.getInstance(context)
        if (hours == 0L) {
            work.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(hours, TimeUnit.HOURS, 15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Un aggiornamento (anche dal menu di debug): dati, novità, impostazioni del telefono, riquadri e complicazioni. */
    suspend fun run(context: Context) = withContext(Dispatchers.Main) {
        val model = (context.applicationContext as CompanionApplication).model
        model.awaitCache()
        if (model.phase == Phase.signedIn && !model.isDemo) model.refreshAll()
        PlusStore.refresh()
        model.companion.refresh()
        Surfaces.updateAll(context)
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        BackgroundRefresh.run(applicationContext)
        return Result.success()
    }
}
