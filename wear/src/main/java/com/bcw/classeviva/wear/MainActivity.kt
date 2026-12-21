package com.bcw.classeviva.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.wear.ui.CompanionApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model get() = (application as CompanionApplication).model

    /** La schermata chiesta da una notifica, un riquadro o una complicazione. */
    private var link by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Ricreata dal sistema la navigazione torna da sé: il collegamento vale solo la prima volta.
        if (savedInstanceState == null) handle(intent)
        setContent { CompanionApp(model, link) { link = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        link = intent?.data?.let(Route::of) ?: intent?.getStringExtra(EXTRA_ROUTE)?.let(Route::linkable)
    }

    override fun onStart() {
        super.onStart()
        model.refreshIfStale()
        model.scope.launch {
            PlusStore.refresh()
            model.companion.refresh()
        }
    }

    override fun onStop() {
        super.onStop()
        model.companion.publishNow()
        // Le modifiche in attesa partono subito verso l'account BCW.
        model.scope.launch { runCatching { model.sync.flush() } }
    }

    companion object {
        /** La schermata chiesta da un riquadro, che non può passare un indirizzo. */
        const val EXTRA_ROUTE = "route"
    }
}
