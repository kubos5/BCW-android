package com.bcw.classeviva.ui.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.Register
import com.bcw.classeviva.data.RegisterFeature
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Le quattro destinazioni principali (Dashboard, Orario, Voti, Tu). */
enum class Tab(val title: String, val icon: String, val iconSelected: String) {
    dashboard("Dashboard", "dashboard", "dashboardFill"),
    timetable("Orario", "timetable", "timetableFill"),
    grades("Voti", "grades", "gradesFill"),
    you("Tu", "you", "youFill"),
}

/** Pagine aperte sopra la pagina principale di una scheda. */
sealed interface Page {
    data class Root(val tab: Tab) : Page
    data class Subject(val id: Long) : Page
    data object Noticeboard : Page
    data class Notice(val id: Long) : Page
    data object Notes : Page
    data object Reports : Page
    data object Previous : Page
    data object Absences : Page
    data object Didactics : Page
    data object Lessons : Page
    data object Agenda : Page
    data object Subjects : Page
    data object Schoolbooks : Page
    data object Calendar : Page
    data object Settings : Page
    data class SettingsPane(val pane: String) : Page
    /** Impostazioni › Notifiche › Promemoria (iOS 4.1). */
    data object Reminders : Page
    /** Impostazioni › Orario › Lezione in corso (come "Attività in diretta" di iOS 4.1). */
    data object LiveUpdates : Page
    data object Account : Page
    data object HiddenTests : Page
    /** Impostazioni › Debug › Galleria dei widget (come la galleria di prova di iOS). */
    data object WidgetGallery : Page
}

/** Sezioni di Tu: titolo, icona e colore (come `sections-meta.js`). */
enum class Section(val title: String, val icon: String, val page: Page, private val feature: RegisterFeature? = null) {
    noticeboard("Bacheca", "megaphone", Page.Noticeboard, RegisterFeature.notices),
    notes("Note e annotazioni", "messageAlert", Page.Notes, RegisterFeature.notes),
    reports("Scrutini e pagelle", "fileSearch", Page.Reports, RegisterFeature.documents),
    previous("Anni precedenti", "history", Page.Previous, RegisterFeature.archives),
    absences("Assenze e ritardi", "userClock", Page.Absences),
    didactics("Materiale didattico", "folder", Page.Didactics, RegisterFeature.didactics),
    lessons("Registro delle lezioni", "bookText", Page.Lessons),
    agenda("Agenda completa", "checklist", Page.Agenda),
    subjects("Materie e docenti", "users", Page.Subjects),
    schoolbooks("Libri di testo", "library", Page.Schoolbooks, RegisterFeature.schoolbooks),
    calendar("Calendario scolastico", "calendarClock", Page.Calendar, RegisterFeature.calendar);

    /** Il registro ha questa sezione. */
    fun isIn(register: Register) = feature == null || register.has(feature)
}

/** Le sezioni che il registro dell'account ha, nei loro gruppi. */
fun sectionGroups(register: Register): List<Pair<String, List<Section>>> =
    allSectionGroups.map { (title, sections) -> title to sections.filter { it.isIn(register) } }.filter { it.second.isNotEmpty() }

private val allSectionGroups: List<Pair<String, List<Section>>> = listOf(
    "Comunicazioni" to listOf(Section.noticeboard, Section.notes),
    "Valutazioni" to listOf(Section.reports, Section.previous),
    "Frequenza" to listOf(Section.absences),
    "Didattica" to listOf(Section.didactics, Section.lessons, Section.agenda, Section.subjects, Section.schoolbooks, Section.calendar),
)

/**
 * Navigazione: una pila di pagine per scheda, come le schede di un'app Material. Il passaggio tra
 * le pagine lo sceglie la pila della scheda (`TabStack`) dalla posizione della pagina nuova.
 */
@Stable
class Navigator {
    var tab by mutableStateOf(Tab.dashboard)
        private set
    private val stacks = mutableStateMapOf<Tab, List<Page>>()
    /** +1 avanti, -1 indietro, 0 cambio di scheda. */
    var direction by mutableIntStateOf(0)
        private set
    /**
     * Nuovo tocco sulla scheda aperta: un evento che riceve solo la pagina in vista in quel momento.
     * Prima era un contatore, e ogni pagina aperta dopo lo rileggeva e tornava alla pagina principale.
     */
    private val reselectEvents = MutableSharedFlow<Tab>(extraBufferCapacity = 1)
    val reselections: SharedFlow<Tab> = reselectEvents
    /** Ricerca aperta dalla barra in cima alla Dashboard. */
    var searching by mutableStateOf(false)

    fun stack(t: Tab = tab): List<Page> = stacks[t] ?: listOf(Page.Root(t))
    val current: Page get() = stack().last()
    val canPop: Boolean get() = stack().size > 1

    fun select(t: Tab) {
        if (t == tab) {
            reselectEvents.tryEmit(t)
            return
        }
        direction = 0
        searching = false
        tab = t
    }

    fun push(page: Page) {
        direction = 1
        stacks[tab] = stack() + page
    }

    fun pop(): Boolean {
        val s = stack()
        if (s.size <= 1) return false
        direction = -1
        stacks[tab] = s.dropLast(1)
        return true
    }

    fun popToRoot() {
        if (stack().size <= 1) return
        direction = -1
        stacks[tab] = listOf(Page.Root(tab))
    }

    /**
     * Collegamenti (widget, notifiche, "Mostra in Orario"): la scheda [t] sulla sua pagina principale.
     * Senza l'effetto del nuovo tocco di [select]: con la scheda già aperta la Dashboard tornava a
     * domani subito dopo aver preso il giorno del collegamento.
     */
    fun show(t: Tab) {
        searching = false
        if (t != tab) {
            direction = 0
            tab = t
        }
        if (stack(t).size > 1) {
            direction = -1
            stacks[t] = listOf(Page.Root(t))
        }
    }

    /** Apre una pagina dentro Tu (le sezioni stanno lì sui telefoni). */
    fun openInYou(page: Page) {
        if (tab != Tab.you) {
            direction = 0
            tab = Tab.you
            stacks[Tab.you] = listOf(Page.Root(Tab.you), page)
        } else push(page)
    }

    fun reset() {
        stacks.clear()
        tab = Tab.dashboard
        direction = 0
        searching = false
    }
}
