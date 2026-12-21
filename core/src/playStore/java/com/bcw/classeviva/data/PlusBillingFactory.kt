package com.bcw.classeviva.data

import android.content.Context
import com.bcw.classeviva.core.BuildConfig
import java.io.File

/**
 * Nella build del Play Store BCW+ si compra con Google Play. Solo nella debug un file `plus-simulate` nei dati
 * dell'app mette al suo posto il negozio finto (`SimulatedBilling`): serve per provare l'acquisto prima che
 * BCW+ esista nella Play Console, o su un emulatore senza un account Google.
 */
fun createPlusBilling(context: Context, onOwnership: (PlusOwnership) -> Unit): PlusBilling {
    if (BuildConfig.DEBUG) {
        val file = File(context.filesDir, "plus-simulate")
        if (file.exists()) {
            val outcome = SimulatedBilling.Outcome.entries.firstOrNull { it.name == file.readText().trim() } ?: SimulatedBilling.Outcome.success
            return SimulatedBilling(onOwnership, outcome)
        }
    }
    return PlayBilling(context, onOwnership)
}
