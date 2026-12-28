package com.bcw.classeviva.ui.screens

import androidx.compose.runtime.Composable
import com.bcw.classeviva.ui.nav.Page
import com.bcw.classeviva.ui.nav.Tab
import com.bcw.classeviva.ui.screens.settings.AccountScreen
import com.bcw.classeviva.ui.screens.settings.ReminderSettingsScreen
import com.bcw.classeviva.ui.screens.settings.SettingsPaneScreen
import com.bcw.classeviva.ui.screens.settings.SettingsScreen
import com.bcw.classeviva.ui.screens.timetable.HiddenTestsScreen
import com.bcw.classeviva.ui.screens.timetable.TimetableScreen

/** La pagina per ogni destinazione della navigazione. */
@Composable
fun PageContent(page: Page) {
    when (page) {
        is Page.Root -> when (page.tab) {
            Tab.dashboard -> DashboardScreen()
            // Senza BCW+ (build del Play Store) l'invito all'acquisto; dopo l'acquisto l'orario compare subito.
            Tab.timetable -> if (com.bcw.classeviva.data.PlusStore.isUnlocked) TimetableScreen() else com.bcw.classeviva.ui.screens.plus.TimetableLocked()
            Tab.grades -> GradesScreen()
            Tab.you -> YouScreen()
        }
        is Page.Subject -> SubjectDetailScreen(page.id)
        Page.Noticeboard -> NoticeboardScreen()
        is Page.Notice -> NoticeDetailScreen(page.id)
        Page.Notes -> NotesScreen()
        Page.Reports -> ReportsScreen()
        Page.Previous -> PreviousScreen()
        Page.Absences -> AbsencesScreen()
        Page.Didactics -> DidacticsScreen()
        Page.Lessons -> LessonsScreen()
        Page.Agenda -> AgendaScreen()
        Page.Subjects -> SubjectsScreen()
        Page.Schoolbooks -> SchoolbooksScreen()
        Page.Calendar -> CalendarScreen()
        Page.Settings -> SettingsScreen()
        is Page.SettingsPane -> SettingsPaneScreen(page.pane)
        Page.Reminders -> ReminderSettingsScreen()
        Page.LiveUpdates -> com.bcw.classeviva.ui.screens.settings.LiveUpdateSettingsScreen()
        Page.SmartModel -> com.bcw.classeviva.ui.screens.settings.SmartModelScreen()
        Page.Account -> AccountScreen()
        Page.HiddenTests -> HiddenTestsScreen()
        is Page.Study -> StudyScreen(page.event)
        Page.StudyPlan -> StudyPlanScreen()
        is Page.Forecast -> ForecastScreen(page.subject, page.period)
        Page.WidgetGallery -> com.bcw.classeviva.ui.screens.settings.WidgetGalleryScreen()
        is Page.DebugModel -> com.bcw.classeviva.ui.screens.settings.DebugModelScreen(page.part)
        Page.Nightly -> com.bcw.classeviva.ui.screens.settings.NightlyScreen()
    }
}
