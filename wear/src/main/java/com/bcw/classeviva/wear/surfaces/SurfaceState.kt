package com.bcw.classeviva.wear.surfaces

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.wear.CompanionApplication
import com.bcw.classeviva.wear.MainActivity
import com.bcw.classeviva.wear.Route

/** Cosa possono mostrare riquadri e complicazioni: i dati, o perché mancano. */
enum class SurfaceState(val title: String, val message: String) {
    ready("", ""),
    signedOut("Nessun accesso", "Apri BCW Companion per accedere"),
    locked("BCW+", "BCW Companion richiede BCW+");

    companion object {
        /** Aspetta la cache dell'app, che il sistema può aver appena avviato in background. */
        suspend fun of(context: Context): Pair<AppModel, SurfaceState> {
            val model = (context.applicationContext as CompanionApplication).model
            model.awaitCache()
            return model to when {
                !PlusStore.isUnlocked -> locked
                model.phase != Phase.signedIn -> signedOut
                else -> ready
            }
        }
    }
}

/** Apre una schermata di BCW Companion. */
fun openIntent(context: Context, route: String): PendingIntent = PendingIntent.getActivity(
    context, route.hashCode(),
    Intent(Intent.ACTION_VIEW, Uri.parse(Route.link(route)), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)
