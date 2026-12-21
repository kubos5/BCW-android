package com.bcw.classeviva.wear.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.wear.DebugScreen
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.platform.rememberNotificationPermission
import com.bcw.classeviva.wear.ui.screens.AbsencesScreen
import com.bcw.classeviva.wear.ui.screens.AccentScreen
import com.bcw.classeviva.wear.ui.screens.AccountsScreen
import com.bcw.classeviva.wear.ui.screens.AgendaScreen
import com.bcw.classeviva.wear.ui.screens.CalendarScreen
import com.bcw.classeviva.wear.ui.screens.ChoiceScreen
import com.bcw.classeviva.wear.ui.screens.ClassevivaLoginScreen
import com.bcw.classeviva.wear.ui.screens.LinkOnPhoneScreen
import com.bcw.classeviva.wear.ui.screens.typesCredentials
import com.bcw.classeviva.wear.ui.screens.CloudLoginScreen
import com.bcw.classeviva.wear.ui.screens.DayPickerScreen
import com.bcw.classeviva.wear.ui.screens.EventScreen
import com.bcw.classeviva.wear.ui.screens.GradeScreen
import com.bcw.classeviva.wear.ui.screens.GradesScreen
import com.bcw.classeviva.wear.ui.screens.HomeScreen
import com.bcw.classeviva.wear.ui.screens.LessonScreen
import com.bcw.classeviva.wear.ui.screens.LocalTimetableDay
import com.bcw.classeviva.wear.ui.screens.NoteScreen
import com.bcw.classeviva.wear.ui.screens.NotesScreen
import com.bcw.classeviva.wear.ui.screens.NowScreen
import com.bcw.classeviva.wear.ui.screens.PeriodScreen
import com.bcw.classeviva.wear.ui.screens.PlusScreen
import com.bcw.classeviva.wear.ui.screens.SettingsScreen
import com.bcw.classeviva.wear.ui.screens.SubjectScreen
import com.bcw.classeviva.wear.ui.screens.SubjectsScreen
import com.bcw.classeviva.wear.ui.screens.TimetableDay
import com.bcw.classeviva.wear.ui.screens.TimetableScreen
import com.bcw.classeviva.wear.ui.screens.WelcomeScreen
import com.bcw.classeviva.wear.ui.theme.WearTheme
import java.time.LocalDate

/**
 * BCW Companion: `AppScaffold` (l'ora in alto) e le schermate, una sopra l'altra, da chiudere scorrendo verso
 * destra. Prima dell'accesso, o senza BCW+ nella build del Play Store, ci sono solo le schermate che servono.
 */
@Composable
fun CompanionApp(model: AppModel, link: String?, linkOpened: () -> Unit) {
    CompositionLocalProvider(LocalModel provides model, LocalTimetableDay provides remember { TimetableDay() }) {
        WearTheme(model.preferences) {
            // Cambiando account i dati cambiano mentre lo schermo è sfumato (`AppModel.changeSession`).
            val alpha by animateFloatAsState(if (model.isChangingSession) 0f else 1f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "sessione")
            AppScaffold(Modifier.alpha(alpha)) {
                when {
                    !PlusStore.isUnlocked -> PlusScreen()
                    model.phase == Phase.launching -> LoadingScreen()
                    model.phase == Phase.signedOut -> SignedOutNavigation(model.isCloud)
                    else -> SignedInNavigation(model, link, linkOpened)
                }
            }
        }
    }
}

@Composable
private fun LoadingScreen() = ScreenScaffold {
    Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
}

/** Prima dell'accesso. Con l'account BCW senza account abbinati si comincia abbinando il primo. */
@Composable
private fun SignedOutNavigation(linkFirst: Boolean) {
    val controller = rememberSwipeDismissableNavController()
    CompositionLocalProvider(LocalNav provides remember(controller) { Navigator(controller) }) {
        SwipeDismissableNavHost(controller, startDestination = Route.HOME) {
            composable(Route.HOME) {
                when {
                    !linkFirst -> WelcomeScreen()
                    typesCredentials -> ClassevivaLoginScreen(linkFirst = true)
                    else -> LinkOnPhoneScreen()
                }
            }
            login()
        }
    }
}

@Composable
private fun SignedInNavigation(model: AppModel, link: String?, linkOpened: () -> Unit) {
    val controller = rememberSwipeDismissableNavController()
    val nav = remember(controller) { Navigator(controller) }
    CompositionLocalProvider(LocalNav provides nav) {
        SwipeDismissableNavHost(controller, startDestination = Route.HOME) {
            composable(Route.HOME) { HomeScreen() }
            composable(Route.NOW) { NowScreen() }
            composable(Route.TIMETABLE) { TimetableScreen() }
            composable(Route.DATE) { DayPickerScreen() }
            composable("lesson/{id}/{day}") { entry ->
                LessonScreen(entry.text("id"), runCatching { LocalDate.parse(entry.text("day")) }.getOrDefault(Dates.today()))
            }
            composable(Route.AGENDA) { AgendaScreen() }
            composable("event/{id}") { EventScreen(it.number("id")) }
            composable(Route.GRADES) { GradesScreen() }
            composable("subjects/{period}") { SubjectsScreen(it.period()) }
            composable("period/{period}") { PeriodScreen(it.period() ?: 0) }
            composable("subject/{id}/{period}") { SubjectScreen(it.number("id"), it.period()) }
            composable("grade/{id}") { GradeScreen(it.number("id")) }
            composable(Route.NOTES) { NotesScreen() }
            composable("note/{id}") { NoteScreen(it.number("id")) }
            composable(Route.ABSENCES) { AbsencesScreen() }
            composable(Route.CALENDAR) { CalendarScreen() }
            composable(Route.ACCOUNTS) { AccountsScreen() }
            composable(Route.SETTINGS) { SettingsScreen() }
            composable(Route.ACCENT) { AccentScreen() }
            composable("choice/{key}") { ChoiceScreen(it.text("key")) }
            composable(Route.DEBUG) { DebugScreen() }
            login()
        }
        LaunchedEffect(link) {
            if (link != null) {
                nav.open(link)
                linkOpened()
            }
        }
        // Un altro account ha altri voti, note e lezioni: le pagine aperte sopra la Home si chiudono.
        val session = if (model.isDemo) "demo" else model.activeAccountID
        var shown by rememberSaveable { mutableStateOf(session) }
        LaunchedEffect(session) {
            if (shown != session) nav.home()
            shown = session
        }
        NotificationRequest(model)
    }
}

private fun NavGraphBuilder.login() = composable("login/{kind}") {
    if (it.text("kind") == Route.CLOUD) CloudLoginScreen() else ClassevivaLoginScreen()
}

/** Con le notifiche accese dal telefono il permesso si chiede alla prima apertura (una volta sola). */
@Composable
private fun NotificationRequest(model: AppModel) {
    val permission = rememberNotificationPermission()
    var asked by rememberSaveable { mutableStateOf(false) }
    val wanted = !model.isDemo && NewsKind.entries.any { model.preferences.newsEnabled(it) }
    LaunchedEffect(wanted) {
        if (wanted && !asked && !permission.isGranted) {
            asked = true
            permission.ask()
        }
    }
}

private fun NavBackStackEntry.text(key: String): String = arguments?.getString(key).orEmpty()
private fun NavBackStackEntry.number(key: String): Long = text(key).toLongOrNull() ?: 0

/** Il periodo di un percorso (0: tutto l'anno). */
private fun NavBackStackEntry.period(): Int? = text("period").toIntOrNull()?.takeIf { it > 0 }
