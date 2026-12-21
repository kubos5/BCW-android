package com.bcw.classeviva.wear.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.wear.Route

/** Lo stato dell'app e la navigazione, per tutte le schermate. */
val LocalModel = staticCompositionLocalOf<AppModel> { error("Manca AppModel") }
val LocalNav = staticCompositionLocalOf<Navigator> { error("Manca la navigazione") }

class Navigator(private val controller: NavHostController) {
    /** Apre una schermata sopra quella in vista (una volta sola anche toccando due volte). */
    fun go(route: String) = controller.navigate(route) { launchSingleTop = true }

    fun back() {
        controller.popBackStack()
    }

    /** Torna alla Home e da lì apre `route` (collegamenti di notifiche, riquadri e complicazioni). */
    fun open(route: String) {
        controller.popBackStack(Route.HOME, inclusive = false)
        if (route != Route.HOME) controller.navigate(route) { launchSingleTop = true }
    }

    fun home() = open(Route.HOME)
}
