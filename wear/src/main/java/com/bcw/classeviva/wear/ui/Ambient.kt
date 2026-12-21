package com.bcw.classeviva.wear.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.ambient.AmbientLifecycleObserver

/** La modalità ambiente dell'orologio: `tick` cambia a ogni aggiornamento del sistema (circa una volta al minuto). */
@Stable
class AmbientState {
    var isAmbient by mutableStateOf(false)
    var tick by mutableIntStateOf(0)
}

/**
 * Finché la schermata che la chiama è aperta l'app resta visibile anche in modalità ambiente (sempre attivo). Solo
 * per la pagina Adesso: dalle altre, abbassando il polso, si torna al quadrante come di consueto.
 */
@Composable
fun rememberAmbientState(): AmbientState {
    val state = remember { AmbientState() }
    val activity = LocalActivity.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(activity, owner) {
        if (activity == null) return@DisposableEffect onDispose { }
        val callback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
                state.isAmbient = true
            }

            override fun onUpdateAmbient() {
                state.tick += 1
            }

            override fun onExitAmbient() {
                state.isAmbient = false
            }
        }
        // Un orologio senza la libreria di Wear OS per la modalità ambiente resta semplicemente senza.
        val observer = runCatching { AmbientLifecycleObserver(activity, callback).also(owner.lifecycle::addObserver) }.getOrNull()
        onDispose {
            if (observer != null) {
                owner.lifecycle.removeObserver(observer)
                // `removeObserver` non avvisa: senza, l'activity resterebbe sempre attiva anche nelle altre pagine.
                runCatching {
                    observer.onPause(owner)
                    observer.onStop(owner)
                    observer.onDestroy(owner)
                }
            }
            state.isAmbient = false
        }
    }
    return state
}
