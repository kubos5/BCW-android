package com.bcw.classeviva.wear.platform

import android.content.Context
import com.bcw.classeviva.wear.surfaces.Complications
import com.bcw.classeviva.wear.surfaces.Tiles

/** Ciò che BCW Companion mostra fuori dall'app: riquadri e complicazioni. */
object Surfaces {
    /** Dopo ogni cambio dei dati, del tema o di BCW+. Su un dispositivo senza riquadri o quadranti non fa nulla. */
    fun updateAll(context: Context) {
        runCatching { Tiles.updateAll(context) }
        runCatching { Complications.updateAll(context) }
    }
}
