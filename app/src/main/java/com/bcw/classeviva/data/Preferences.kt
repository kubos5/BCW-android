package com.bcw.classeviva.data

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.bcw.classeviva.data.smart.EventCorrection
import com.bcw.classeviva.data.smart.SubjectNaming
import com.bcw.classeviva.data.smart.engine.SmartReadings
import com.bcw.classeviva.util.parseJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

enum class DashboardMode(val title: String, val icon: String) {
    list("Lista", "viewAgenda"),
    calendar("Calendario", "calendarMonth"),
}

enum class AppearanceMode(val title: String) { system("Automatico"), light("Chiaro"), dark("Scuro") }

enum class TitleAbbreviation(val title: String) { automatic("Automatica"), always("Sempre"), never("Mai") }

/** Tipi di novità che si possono notificare (Impostazioni › Notifiche › Novità). */
enum class NewsKind(val title: String, val icon: String) {
    grades("Nuovi voti", "graduationCap"),
    notices("Nuove comunicazioni", "megaphone"),
    notes("Note e annotazioni", "messageAlert"),
    absences("Assenze e ritardi", "userClock"),
    agenda("Nuovi compiti e verifiche", "checklist"),
}

/**
 * Il colore d'accento di serie. Dalla 5.0 è il viola degli screenshot della pagina di BCW (richiesta
 * dell'utente): chi aveva ancora Mattone, quello di prima, passa al viola una volta sola
 * (`accentColorDefaults42`).
 */
const val DEFAULT_ACCENT = "#6750a4"
private const val DEFAULT_ACCENT_41 = "#a23e2f"

/**
 * Impostazioni dell'app: un documento JSON con le stesse chiavi del web e dell'app iOS, così si
 * sincronizzano con l'account BCW. I valori sono stato di Compose: le viste si aggiornano da sole.
 */
class Preferences(private val store: SharedPreferences) {
    companion object {
        private const val KEY = "bcw.preferences"
        private const val MAX_CORRECTIONS = 300
        /** Aggiornamenti dei valori di serie già fatti su questo dispositivo (vedi `markDefaultsUpdate`). */
        private const val DEFAULTS_KEY = "bcw.preferences.defaultsUpdates"
        val defaults: Map<String, JsonElement> = mapOf(
            // Dalla 4.1.2 la media delle medie è il calcolo di serie (richiesta dell'utente): chi aveva
            // ancora quello vecchio di serie passa al nuovo una volta sola (`averageModeDefaults412`).
            "averageMode" to JsonPrimitive("subjectAverages"),
            "weightedAverage" to JsonPrimitive(false),
            "targetAverage" to JsonPrimitive(7),
            "useLock" to JsonPrimitive(false),
            "homeworkReminders" to JsonPrimitive(false),
            "reminderHour" to JsonPrimitive(18),
            "dashboardMode" to JsonPrimitive("list"),
            // Dalla 4.1.2 (richiesta dell'utente): la vista della Dashboard nel layout desktop (schermi
            // larghi, con la barra di navigazione laterale) si sceglie a parte; `dashboardMode` resta
            // quella del layout mobile, così le versioni precedenti continuano a leggerla.
            "dashboardModeDesktop" to JsonPrimitive("list"),
            "appearance" to JsonPrimitive("system"),
            "accentColor" to JsonPrimitive(DEFAULT_ACCENT),
            "colorStyle" to JsonPrimitive("tonalSpot"),
            "contrast" to JsonPrimitive("standard"),
            "corners" to JsonPrimitive("standard"),
            "motion" to JsonPrimitive("expressive"),
            "roundedText" to JsonPrimitive("titles"),
            "hideCompletedHomework" to JsonPrimitive(false),
            "showUpcomingDays" to JsonPrimitive(true),
            "collapsedSections" to JsonArray(emptyList()),
            "completedHomework" to JsonArray(emptyList()),
            "timetableMode" to JsonPrimitive("list"),
            "timetableShowsTests" to JsonPrimitive(true),
            "timetableShowsNowCard" to JsonPrimitive(true),
            "showsTimetableTab" to JsonPrimitive(true),
            "newsNotifications" to JsonArray(emptyList()),
            // Come su iOS 4.1: notifiche senza voti, testi e docenti (anche nei promemoria). Solo su
            // questo dispositivo, come le notifiche: non è in `SYNCED_PREFERENCES`.
            "notificationsHideDetails" to JsonPrimitive(false),
            "unsyncedCategories" to JsonArray(emptyList()),
            "titleAbbreviation" to JsonPrimitive("automatic"),
            // Solo su Android, solo su questo dispositivo.
            "dynamicColor" to JsonPrimitive(false),
            // Dalla 5.0 (richiesta dell'utente): l'icona dell'app segue il colore del tema (`AppIcons`, anche per
            // il perché fino ad Android 9 è spenta).
            "dynamicIcon" to JsonPrimitive(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q),
            "liveUpdates" to JsonPrimitive(true),
            // Dalla 5.0 (richiesta dell'utente): nei giorni di vacanza la lezione in corso non parte da sola, se non
            // lo si chiede. Solo su questo dispositivo, come le altre.
            "liveUpdatesOnHolidays" to JsonPrimitive(false),
            // Come su iOS 4.1 (Impostazioni › Orario › Lezione in corso), solo su questo dispositivo: tempo
            // compatto nella barra di stato ("Ora estesa" spento) e cosa fa un tocco sulla notifica.
            "liveActivityExtendedTime" to JsonPrimitive(false),
            "liveActivityTapAction" to JsonPrimitive("timetable"),
            // Dalla 4.1.2 (richiesta dell'utente): la barra segue solo la lezione in corso ("lesson") o
            // tutta la giornata ("day"). Solo su questo dispositivo, come le altre due.
            "liveActivityProgress" to JsonPrimitive("lesson"),
            // Come su iOS: avviso di una versione nuova su GitHub (Impostazioni › Generale). Non si sincronizza.
            "updateAlerts" to JsonPrimitive(true),
            // Come su iOS (`showsPlusBanner`): banner in cima alle Impostazioni. Non si sincronizza.
            "showsPlusBanner" to JsonPrimitive(true),
            // Solo su questo dispositivo, come su iOS: compiti del modulo Compiti già presi da Classeviva.
            "classevivaDoneHomework" to JsonArray(emptyList()),
            // Dalla 4.1.2 (richiesta dell'utente): assenze consentite scelte a mano in Tu › Calendario
            // scolastico, per account (id dell'account → giorni). Senza una scelta vale un quarto dei
            // giorni di lezione. Si sincronizza (gli account abbinati hanno lo stesso id ovunque).
            "absenceLimits" to JsonObject(emptyMap()),
            // Come su iOS 4.1: aspetto dell'immagine profilo in Tu con BCW+ (si sincronizza, come su iOS).
            "plusAvatarStyle" to JsonPrimitive("emblem"),
            // Dalla 5.0 (Impostazioni › Funzioni intelligenti): leggere le verifiche segnate come eventi, le
            // materie mancanti e gli spostamenti (`SmartAgenda`), e le correzioni fatte a mano (id dell'evento →
            // tipo, giorno o "com'è sul registro"). Si sincronizzano; web e iOS per ora le conservano e basta.
            "smartEvents" to JsonPrimitive(true),
            "eventCorrections" to JsonObject(emptyMap()),
            // Nomi scelti per le materie in Tu › Materie e docenti (nome del registro → nome). Si sincronizzano.
            "subjectNames" to JsonObject(emptyMap()),
            // Solo su questo dispositivo: la proposta dei nomi corti già vista, e come si ricava l'orario
            // (con il modello che scrive, se c'è, e con i nomi corti).
            "subjectProposalsHidden" to JsonPrimitive(false),
            "timetableUsesModel" to JsonPrimitive(true),
            "timetableShortNames" to JsonPrimitive(true),
            // Riassunto della giornata, "Cosa studiare" con il piano di studio, e previsione della media.
            "smartSummary" to JsonPrimitive(true),
            "smartStudy" to JsonPrimitive(true),
            "smartForecast" to JsonPrimitive(true),
            "smartSearch" to JsonPrimitive(true),
            // Le scadenze nelle circolari (i promemoria scelti restano su questo telefono: `NoticeDates`).
            "smartNotices" to JsonPrimitive(true),
            // Piano di studio: i giorni della settimana senza studio (1 = lunedì) e le sessioni segnate come
            // fatte (id della verifica → giorni).
            "studyDaysOff" to JsonArray(emptyList()),
            "studyLog" to JsonObject(emptyMap()),
            // Ciò che ha capito il modello di un dispositivo, per quelli che non ne hanno uno (`SmartReadings`).
            SmartReadings.KEY to JsonObject(emptyMap()),
        )
        val appearanceKeys = listOf("accentColor", "colorStyle", "contrast", "corners", "motion", "roundedText")
        /** Chiavi solo di Android che non servono più (Impostazioni › Smartwatch, tolta con l'app Wear OS). */
        private val obsoleteKeys = setOf("watchSyncAppearance", "watchAppearance", "watchAccentColor", "watchColorStyle", "watchContrast")
    }

    /**
     * Ogni impostazione è uno stato di Compose a sé: cambiandone una si ricompongono solo le viste che leggono
     * quella. Con uno stato solo per tutte, scegliere un colore ricomponeva ogni vista che legge una qualsiasi
     * impostazione, e il cerchio dei colori partiva con uno scatto.
     */
    private val states = ConcurrentHashMap<String, MutableState<JsonElement?>>()
    /** Quante impostazioni ci sono: chi ne legge una che non c'è ancora si aggiorna quando arriva. */
    private var known by mutableIntStateOf(0)

    /** Tutte le impostazioni, per salvarle e sincronizzarle. Le viste ne leggono una alla volta ([get]). */
    @Volatile
    var values: Map<String, JsonElement> = defaults
        private set(new) {
            field = new
            for ((key, value) in new) {
                val state = states[key]
                // Fuori dalla composizione in corso, se c'è: lo stato serve subito anche agli altri.
                if (state == null) states[key] = Snapshot.global { mutableStateOf<JsonElement?>(value) } else state.value = value
            }
            for ((key, state) in states) if (key !in new) state.value = null
            known = states.size
        }

    /** Avvisa la sincronizzazione (non durante `applyRemote`). */
    var onPersist: (() -> Unit)? = null
    var onChange: (() -> Unit)? = null

    init {
        val text = store.getString(KEY, null)
        val stored = (parseJson(text ?: "{}") as? JsonObject) ?: JsonObject(emptyMap())
        values = defaults + stored - obsoleteKeys
        var changed = obsoleteKeys.any { it in stored }
        // Aggiornando alla 4.1.2 la vista del layout desktop parte da quella scelta finora, così un
        // tablet resta com'era. Senza impostazioni salvate vale il valore di serie.
        if (text != null && "dashboardModeDesktop" !in stored) {
            (stored["dashboardMode"] as? JsonPrimitive)?.takeIf { it.isString && it.content in DashboardMode.entries.map(DashboardMode::name) }?.let {
                values = values + ("dashboardModeDesktop" to it)
                changed = true
            }
        }
        // Valori di serie cambiati (come `testRuleDefaults41` dell'orario): una volta sola per
        // dispositivo, chi aveva ancora il valore di serie vecchio riceve quello nuovo. Le scelte
        // fatte dopo restano. La sincronizzazione lo vede come una modifica fatta qui.
        if (markDefaultsUpdate("averageModeDefaults412") && text != null && (stored["averageMode"] as? JsonPrimitive)?.content == "allGrades") {
            values = values + ("averageMode" to JsonPrimitive("subjectAverages"))
            changed = true
        }
        // Mattone si salvava anche senza sceglierlo, quindi chi lo aveva scelto di proposito non si distingue.
        if (markDefaultsUpdate("accentColorDefaults42") && text != null && (stored["accentColor"] as? JsonPrimitive)?.content?.trim()?.lowercase() == DEFAULT_ACCENT_41) {
            values = values + ("accentColor" to JsonPrimitive(DEFAULT_ACCENT))
            changed = true
        }
        if (changed) persist()
    }

    /** `true` la prima volta per questo dispositivo; poi l'aggiornamento resta segnato in `DEFAULTS_KEY`. */
    private fun markDefaultsUpdate(name: String): Boolean {
        val done = store.getStringSet(DEFAULTS_KEY, null) ?: emptySet()
        if (name in done) return false
        store.edit().putStringSet(DEFAULTS_KEY, done + name).apply()
        return true
    }

    operator fun get(key: String): JsonElement? {
        states[key]?.let { return it.value }
        known
        return states[key]?.value
    }

    fun string(key: String): String = (this[key] as? JsonPrimitive)?.content ?: (defaults[key] as? JsonPrimitive)?.content ?: ""
    fun bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: (defaults[key] as? JsonPrimitive)?.booleanOrNull ?: false
    fun double(key: String): Double = (this[key] as? JsonPrimitive)?.doubleOrNull ?: (defaults[key] as? JsonPrimitive)?.doubleOrNull ?: 0.0
    fun int(key: String): Int = double(key).toInt()
    fun strings(key: String): List<String> = (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } ?: emptyList()
    fun longs(key: String): List<Long> = (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.longOrNull } ?: emptyList()

    fun set(key: String, value: JsonElement) {
        if (values[key] == value) return
        values = values + (key to value)
        save()
    }

    /** Più impostazioni insieme, con un salvataggio solo. */
    fun setAll(changes: Map<String, JsonElement>) {
        if (changes.all { (key, value) -> values[key] == value }) return
        values = values + changes
        save()
    }

    fun set(key: String, value: String) = set(key, JsonPrimitive(value))
    fun set(key: String, value: Boolean) = set(key, JsonPrimitive(value))
    fun set(key: String, value: Number) = set(key, JsonPrimitive(value))
    fun setStrings(key: String, list: List<String>) = set(key, JsonArray(list.map { JsonPrimitive(it) }))
    fun setLongs(key: String, list: List<Long>) = set(key, JsonArray(list.map { JsonPrimitive(it) }))

    private fun persist() {
        store.edit().putString(KEY, JsonObject(values).toString()).apply()
    }

    private fun save() {
        persist()
        onPersist?.invoke()
        onChange?.invoke()
    }

    /** Valori arrivati dall'account BCW (senza avvisare `onPersist`). */
    fun applyRemote(remote: Map<String, JsonElement>) {
        if (remote.isEmpty()) return
        values = values + remote
        persist()
        onChange?.invoke()
    }

    // MARK: Valori

    val averageMode: AverageMode get() = runCatching { AverageMode.valueOf(string("averageMode")) }.getOrDefault(AverageMode.subjectAverages)
    val weightedAverage: Boolean get() = bool("weightedAverage")
    val targetAverage: Double get() = double("targetAverage")
    /** Vista della Dashboard nel layout mobile (`dashboardMode`, quella di sempre). */
    val dashboardMode: DashboardMode get() = dashboardMode(desktop = false)

    /** La chiave della vista della Dashboard nel layout desktop o in quello mobile. */
    fun dashboardModeKey(desktop: Boolean): String = if (desktop) "dashboardModeDesktop" else "dashboardMode"

    /** Vista della Dashboard nel layout desktop (schermi larghi, barra laterale) o mobile: si scelgono a parte. */
    fun dashboardMode(desktop: Boolean): DashboardMode =
        runCatching { DashboardMode.valueOf(string(dashboardModeKey(desktop))) }.getOrDefault(DashboardMode.list)
    val appearance: AppearanceMode get() = runCatching { AppearanceMode.valueOf(string("appearance")) }.getOrDefault(AppearanceMode.system)
    val titleAbbreviation: TitleAbbreviation get() = runCatching { TitleAbbreviation.valueOf(string("titleAbbreviation")) }.getOrDefault(TitleAbbreviation.automatic)
    val hideCompletedHomework: Boolean get() = bool("hideCompletedHomework")
    val showUpcomingDays: Boolean get() = bool("showUpcomingDays")
    val timetableMode: com.bcw.classeviva.data.timetable.TimetableMode
        get() = if (string("timetableMode") == "day") com.bcw.classeviva.data.timetable.TimetableMode.day else com.bcw.classeviva.data.timetable.TimetableMode.list
    val timetableShowsTests: Boolean get() = bool("timetableShowsTests")
    val timetableShowsNowCard: Boolean get() = bool("timetableShowsNowCard")
    val showsTimetableTab: Boolean get() = bool("showsTimetableTab")
    val homeworkReminders: Boolean get() = bool("homeworkReminders")
    val reminderHour: Int get() = int("reminderHour")
    /** Il colore d'accento in uso (`null` con i colori del sistema), per "Rivedi l'introduzione". */
    val currentAccent: String?
        get() = if (dynamicColor) null else (string("accentColor").trim().lowercase().takeIf { Regex("^#[0-9a-f]{6}$").matches(it) } ?: DEFAULT_ACCENT)
    /** Notifiche che dicono solo cosa c'è di nuovo, senza voti, testi o docenti (Impostazioni › Notifiche › Privacy). */
    val notificationsHideDetails: Boolean get() = bool("notificationsHideDetails")
    val useLock: Boolean get() = bool("useLock")
    val dynamicColor: Boolean get() = bool("dynamicColor")
    val dynamicIcon: Boolean get() = bool("dynamicIcon")
    val liveUpdates: Boolean get() = bool("liveUpdates")
    val liveUpdatesOnHolidays: Boolean get() = bool("liveUpdatesOnHolidays")
    val updateAlerts: Boolean get() = bool("updateAlerts")
    val showsPlusBanner: Boolean get() = bool("showsPlusBanner")
    val plusAvatarStyle: PlusAvatarStyle get() = PlusAvatarStyle.of(string("plusAvatarStyle"))

    /** La voce si sincronizza con l'account BCW (scelta solo per questo dispositivo). */
    fun syncs(category: SyncCategory): Boolean = category.name !in strings("unsyncedCategories")

    fun setSyncs(category: SyncCategory, enabled: Boolean) {
        val list = strings("unsyncedCategories").filter { it != category.name }.toMutableList()
        if (!enabled) list += category.name
        setStrings("unsyncedCategories", list.sorted())
    }

    /** Colori, angoli, animazioni e caratteri sono quelli di BCW. */
    val isDefaultAppearance: Boolean
        get() = appearanceKeys.all { key ->
            val v = string(key)
            (if (key == "accentColor") v.lowercase() else v) == (defaults[key] as JsonPrimitive).content
        }

    fun resetAppearance() {
        values = values + appearanceKeys.associateWith { defaults.getValue(it) }
        save()
    }

    /** Le assenze consentite scelte per un account (`null`: quelle di serie). */
    fun absenceLimit(owner: String): Int? =
        ((this["absenceLimits"] as? JsonObject)?.get(owner) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.toInt()?.takeIf { it >= 0 }

    fun setAbsenceLimit(owner: String, limit: Int?) {
        val current = (values["absenceLimits"] as? JsonObject) ?: JsonObject(emptyMap())
        set("absenceLimits", JsonObject(if (limit == null) current - owner else current + (owner to JsonPrimitive(limit))))
    }

    fun newsEnabled(kind: NewsKind) = kind.name in strings("newsNotifications")

    fun setNews(kind: NewsKind, enabled: Boolean) {
        val list = strings("newsNotifications").filter { it != kind.name }.toMutableList()
        if (enabled) list += kind.name
        setStrings("newsNotifications", list)
    }

    fun isCollapsed(section: String) = section in strings("collapsedSections")

    fun toggleCollapsed(section: String) {
        val list = strings("collapsedSections").toMutableList()
        if (!list.remove(section)) list += section
        setStrings("collapsedSections", list)
    }

    fun isCompleted(event: AgendaEvent) = event.id in completedSet
    private val completedSet: Set<Long> get() = longs("completedHomework").toSet()
    val completed: Set<Long> get() = completedSet

    /**
     * Compiti del modulo Compiti segnati come fatti su Classeviva: diventano fatti anche in BCW, una
     * volta sola. Se poi si segnano da fare in BCW restano da fare (`classevivaDoneHomework`, solo su
     * questo dispositivo, ricorda quelli già presi).
     */
    fun importDoneHomework(ids: List<Long>) {
        if (ids.isEmpty()) return
        val imported = longs("classevivaDoneHomework").toMutableSet()
        val fresh = ids.filter { it !in imported }
        if (fresh.isEmpty()) return
        imported += fresh
        setLongs("classevivaDoneHomework", imported.toList())
        val completed = longs("completedHomework").toMutableList()
        val missing = fresh.filter { it !in completed }
        if (missing.isNotEmpty()) setLongs("completedHomework", completed + missing)
    }

    fun toggleCompleted(event: AgendaEvent) {
        val list = longs("completedHomework").toMutableList()
        if (!list.remove(event.id)) list += event.id
        setLongs("completedHomework", list)
    }

    fun clearCompleted() = setLongs("completedHomework", emptyList())

    // MARK: Funzioni intelligenti

    /** Le funzioni intelligenti, con le regole o con un modello, fanno parte di BCW+: senza sono spente, e la scelta resta salvata. */
    private fun smart(key: String) = PlusStore.isUnlocked && bool(key)

    val smartEvents: Boolean get() = smart("smartEvents")
    val smartSummary: Boolean get() = smart("smartSummary")
    val smartStudy: Boolean get() = smart("smartStudy")
    val smartForecast: Boolean get() = smart("smartForecast")
    /** La ricerca capisce le frasi e corregge gli errori di battitura (5.0). */
    val smartSearch: Boolean get() = smart("smartSearch")
    /** Le scadenze e gli appuntamenti nelle circolari aperte (5.0). */
    val smartNotices: Boolean get() = smart("smartNotices")

    private var namesCache: Pair<JsonElement?, SubjectNaming>? = null

    /** I nomi scelti dall'utente per le materie (nome del registro, normalizzato → nome). */
    val subjectNames: SubjectNaming
        get() {
            val raw = this["subjectNames"]
            namesCache?.takeIf { it.first === raw }?.let { return it.second }
            val names = (raw as? JsonObject)?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.let { key to it.content } }
            return SubjectNaming(names?.toMap() ?: emptyMap()).also { namesCache = raw to it }
        }

    /** La proposta dei nomi corti delle materie è già stata accettata o chiusa, o manca BCW+ (a mano si rinominano comunque). */
    val subjectProposalsHidden: Boolean get() = !PlusStore.isUnlocked || bool("subjectProposalsHidden")
    val timetableUsesModel: Boolean get() = bool("timetableUsesModel")
    val timetableShortNames: Boolean get() = bool("timetableShortNames")
    fun setSubjectNames(names: Map<String, String>) = set("subjectNames", JsonObject(names.mapValues { JsonPrimitive(it.value) }))

    /** I giorni della settimana (1 = lunedì) in cui il piano di studio non mette niente, se può. */
    val studyDaysOff: Set<Int>
        get() = (this["studyDaysOff"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }?.filter { it in 1..7 }?.toSet() ?: emptySet()

    fun toggleStudyDayOff(weekday: Int) {
        val days = studyDaysOff.let { if (weekday in it) it - weekday else it + weekday }
        // Senza nemmeno un giorno per studiare non ci sarebbe un piano.
        if (days.size < 7) set("studyDaysOff", JsonArray(days.sorted().map { JsonPrimitive(it) }))
    }

    /** Le sessioni di studio fatte: id della verifica → giorni. */
    val studyLog: Map<Long, Set<LocalDate>>
        get() = (this["studyLog"] as? JsonObject)?.entries?.mapNotNull { (key, value) ->
            val id = key.toLongOrNull() ?: return@mapNotNull null
            val days = (value as? JsonArray)?.mapNotNull { d -> runCatching { LocalDate.parse((d as JsonPrimitive).content) }.getOrNull() }.orEmpty()
            Pair(id, days.toSet())
        }?.toMap() ?: emptyMap()

    fun toggleStudySession(test: Long, day: LocalDate) {
        val log = LinkedHashMap((values["studyLog"] as? JsonObject) ?: emptyMap())
        val days = studyLog[test].orEmpty().let { if (day in it) it - day else it + day }
        log.remove(test.toString())
        if (days.isNotEmpty()) log[test.toString()] = JsonArray(days.sorted().map { JsonPrimitive(it.toString()) })
        while (log.size > MAX_CORRECTIONS) log.remove(log.keys.first())
        set("studyLog", JsonObject(log))
    }

    private var readingsCache: Pair<JsonElement?, SmartReadings>? = null

    /** Le risposte dei modelli arrivate con l'account BCW, e quelle date qui. Si usano solo passando da `SmartAssistant`. */
    val smartReadings: SmartReadings
        get() {
            val raw = this[SmartReadings.KEY]
            readingsCache?.takeIf { it.first === raw }?.let { return it.second }
            return SmartReadings((raw as? JsonObject) ?: JsonObject(emptyMap())).also { readingsCache = raw to it }
        }

    private var correctionsCache: Pair<JsonElement?, Map<Long, EventCorrection>>? = null

    /** Le correzioni dell'utente agli eventi dell'agenda, per id. */
    val eventCorrections: Map<Long, EventCorrection>
        get() {
            val raw = this["eventCorrections"]
            correctionsCache?.takeIf { it.first === raw }?.let { return it.second }
            val parsed = (raw as? JsonObject)?.entries?.mapNotNull { (key, value) ->
                val id = key.toLongOrNull() ?: return@mapNotNull null
                val o = value as? JsonObject ?: return@mapNotNull null
                fun text(name: String) = (o[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val correction = EventCorrection(
                    kind = AgendaKind.entries.firstOrNull { it.name == text("kind") },
                    day = text("day")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() },
                    asIs = (o["asIs"] as? JsonPrimitive)?.booleanOrNull == true,
                    subjectId = (o["subject"] as? JsonPrimitive)?.longOrNull,
                )
                if (correction.isEmpty) null else id to correction
            }?.toMap() ?: emptyMap()
            correctionsCache = raw to parsed
            return parsed
        }

    fun clearEventCorrections() = set("eventCorrections", JsonObject(emptyMap()))

    fun setEventCorrection(id: Long, correction: EventCorrection?) {
        val current = LinkedHashMap((values["eventCorrections"] as? JsonObject) ?: emptyMap())
        current.remove(id.toString())
        if (correction != null && !correction.isEmpty) current[id.toString()] = JsonObject(buildMap {
            correction.kind?.let { put("kind", JsonPrimitive(it.name)) }
            correction.day?.let { put("day", JsonPrimitive(it.toString())) }
            if (correction.asIs) put("asIs", JsonPrimitive(true))
            correction.subjectId?.let { put("subject", JsonPrimitive(it)) }
        })
        // Le più vecchie riguardano eventi passati da mesi.
        while (current.size > MAX_CORRECTIONS) current.remove(current.keys.first())
        set("eventCorrections", JsonObject(current))
    }
}
