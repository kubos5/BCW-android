package com.bcw.classeviva.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import com.bcw.classeviva.data.smart.EventCorrection
import com.bcw.classeviva.data.smart.NoticeDates
import com.bcw.classeviva.data.smart.SmartAgenda
import com.bcw.classeviva.data.smart.SmartContext
import com.bcw.classeviva.data.smart.StudyPlan
import com.bcw.classeviva.data.smart.StudyPlanner
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.engine.SmartAssistant
import com.bcw.classeviva.data.smart.engine.SmartReadings
import com.bcw.classeviva.data.timetable.TimetableStore
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.StableID
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.util.newUUID
import com.bcw.classeviva.util.normalized
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

enum class Phase { launching, signedOut, signedIn }

/**
 * Collegamenti dai widget, dalle notifiche e da "Mostra in Orario" / "Mostra in Dashboard"
 * (`bcw://orario?giorno=…`, `bcw://orario?giorno=…&evento=…`, `bcw://dashboard?giorno=…`, `bcw://voti`).
 * La shell sceglie la scheda; il giorno (e il dettaglio dell'evento) li apre la scheda, che poi lo
 * cancella (`AppModel.openedLink = null`), come `DeepLink` di iOS.
 */
data class OpenedLink(val tab: String, val day: LocalDate?, val event: String? = null, val id: Long = System.nanoTime()) {
    companion object {
        /** Non una scheda, ma la pagina del modello delle funzioni intelligenti. */
        const val MODEL = "model"
    }
}

/** Ganci verso Android (notifiche, promemoria, widget), impostati dall'applicazione. */
interface PlatformHooks {
    fun notify(title: String, body: String, tag: String, channel: String)
    fun rescheduleReminders(plan: List<ReminderPlanItem>)
    fun dataChanged()
}

data class ReminderPlanItem(val id: String, val fireAt: LocalDateTime, val title: String, val body: String)

private const val OFFLINE_MESSAGE = "Sei offline: stai vedendo gli ultimi dati salvati."
private val gradePaths = listOf("grades", "grades2324", "grades2")

fun accountInitials(account: SavedAccount): String {
    val letters = account.name.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }
    return letters.uppercase().ifEmpty { "?" }
}

fun accountColorID(account: SavedAccount): Long = StableID.make(account.id)

/** Stato globale dell'app: sessione, account salvati, dati del registro e operazioni (`js/store.js`). */
class AppModel(context: Context, var hooks: PlatformHooks? = null) {
    private val appContext = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val defaults: SharedPreferences = appContext.getSharedPreferences("bcw.state", Context.MODE_PRIVATE)
    private val secure = SecureStore(appContext)
    /** Le richieste a Classeviva (nelle prove un server finto). */
    internal var transport: () -> Transport = { HttpTransport(HttpTransport.OFFICIAL) }

    val preferences = Preferences(appContext.getSharedPreferences("bcw.prefs", Context.MODE_PRIVATE))
    val timetable = TimetableStore(appContext.filesDir)

    var phase by mutableStateOf(Phase.launching)
        private set
    var isDemo by mutableStateOf(false)
        private set
    var client: ClassevivaClient? = null
        private set
    var accounts by mutableStateOf<List<SavedAccount>>(emptyList())
        private set
    var activeAccountID by mutableStateOf<String?>(null)
        private set
    var isChangingSession by mutableStateOf(false)
        private set
    private var pendingSessionChange: (() -> Unit)? = null
    private var archives = HashMap<Int, ArchiveModel>()

    /** Sessione dell'account BCW, `null` con gli account del dispositivo. */
    var cloud by mutableStateOf<BCWSession?>(null)
        private set
    /** Messaggio per la schermata di accesso (es. sessione BCW scaduta). */
    var cloudNotice by mutableStateOf<String?>(null)
    var lastCloudUsername by mutableStateOf<String?>(null)
        private set
    private var cloudRefreshedAt = 0L
    private var cloudRefreshing = false
    val sync = CloudSync(this, defaults, scope)

    // Dati del registro
    var loginName by mutableStateOf<String?>(null)
        private set
    var card by mutableStateOf<Card?>(null)
        private set
    /** I voti come sono sul registro: `grades`, `subjects`, `lessonsByDay` e `agenda` hanno i nomi delle materie scelti dall'utente. */
    private var registerGrades by mutableStateOf<List<Grade>>(emptyList())
    val grades: List<Grade> by derivedStateOf(structuralEqualityPolicy()) { preferences.subjectNames.grades(registerGrades) }
    var periods by mutableStateOf<List<Period>>(emptyList())
        private set
    private var registerSubjects by mutableStateOf<List<Subject>>(emptyList())
    val subjects: List<Subject> by derivedStateOf(structuralEqualityPolicy()) { preferences.subjectNames.subjects(registerSubjects) }
    /** L'agenda com'è sul registro: `agenda` la legge con le regole di BCW. */
    var registerAgenda by mutableStateOf<List<AgendaEvent>>(emptyList())
        private set
    /**
     * L'agenda come la mostra BCW (`SmartAgenda`, dalla 5.0): verifiche segnate come eventi e viceversa,
     * materie ricavate, prove spostate, correzioni dell'utente. Si ricalcola da sé quando cambia qualcosa di
     * ciò che legge; con "Riconosci verifiche e compiti" spento è quella del registro.
     */
    val agenda: List<AgendaEvent> by derivedStateOf(structuralEqualityPolicy()) {
        val list = registerAgenda
        // Anche a dati uguali un aggiornamento la rifà: "oggi" può essere cambiato.
        lastUpdated
        val events = preferences.subjectNames.agenda(if (!preferences.smartEvents) list else SmartAgenda.read(list, SmartContext(
            today = Dates.today(), subjects = subjects, entries = { timetable.entriesOn(it, includingDraft = false) },
            isHoliday = { calendarStatus(it)?.isHoliday == true }, corrections = preferences.eventCorrections, guesses = smartGuesses,
            lessons = { lessonsByDay.values.flatten() },
        )))
        // Le scadenze delle circolari che l'utente vuole ricordare, insieme al resto.
        if (preferences.smartNotices && noticeDates.reminders.isNotEmpty()) (events + noticeDates.reminders.map { it.event() }).sortedBy { it.begin } else events
    }
    /** Il piano di studio per le prove delle prossime settimane, da oggi in avanti (`StudyPlanner`). */
    val studyPlan: StudyPlan by derivedStateOf {
        lastUpdated
        val today = Dates.today()
        StudyPlanner.plan(
            agenda, today, done = preferences.studyLog, daysOff = preferences.studyDaysOff,
            homework = { day -> events(day).count { it.kind == AgendaKind.homework && !preferences.isCompleted(it) } },
            // La sera tardi non si comincia a studiare: il piano parte da domani.
            startsTomorrow = Dates.now().hour >= 21,
        )
    }
    /** Il parere del modello scelto nelle Impostazioni sugli eventi incerti (per id). */
    var smartGuesses by mutableStateOf<Map<Long, AgendaKind>>(emptyMap())
        internal set
    /** Il motore delle funzioni intelligenti: solo regole, un modello sul telefono o il servizio dell'utente. */
    val smart = SmartAssistant(appContext, this, defaults, secure)
    /** Le date trovate nelle circolari e quelle da ricordare. */
    val noticeDates = NoticeDates(appContext, this, defaults)
    /** Le due fonti di `registerAgenda`: `agenda/all` e `homeworks/index`, che arrivano a parte. */
    private var agendaEvents: List<AgendaEvent> = emptyList()
    private var agendaHomework: List<AgendaEvent> = emptyList()
    var absences by mutableStateOf<List<Absence>>(emptyList())
        private set
    var notices by mutableStateOf<List<Notice>>(emptyList())
        private set
    var notes by mutableStateOf<List<Note>>(emptyList())
        private set
    var didactics by mutableStateOf<List<DidacticTeacher>>(emptyList())
        private set
    var documents by mutableStateOf<Documents?>(null)
        private set
    var calendarDays by mutableStateOf<List<CalendarDay>>(emptyList())
        internal set
    var schoolbooks by mutableStateOf<List<SchoolbookCourse>>(emptyList())
        private set
    private var registerLessons by mutableStateOf<Map<LocalDate, List<Lesson>>>(emptyMap())
    val lessonsByDay: Map<LocalDate, List<Lesson>> by derivedStateOf(structuralEqualityPolicy()) {
        val naming = preferences.subjectNames
        if (naming.names.isEmpty()) registerLessons else registerLessons.mapValues { naming.lessons(it.value) }
    }
    var loadedLessonDays by mutableStateOf<Set<LocalDate>>(emptySet())
        private set
    var isRefreshing by mutableStateOf(false)
        private set
    var isOffline by mutableStateOf(false)
        private set
    var lastUpdated by mutableStateOf<LocalDateTime?>(null)
        private set
    /** Un problema di tutto l'aggiornamento (rete, accesso). */
    var lastError by mutableStateOf<String?>(null)
    /** Le sezioni che l'ultima volta non si sono aggiornate, con la risposta di Classeviva. */
    var failures by mutableStateOf<Map<RegisterSection, String>>(emptyMap())
        private set
    /** L'avviso in cima a Dashboard e Voti. */
    val refreshMessage: String? get() = lastError ?: refreshFailureMessage(failures, finished = !isRefreshing)
    /** Cresce a ogni accesso riuscito con SPID o CIE, che avviene in un'altra schermata: i moduli aperti si chiudono. */
    var identitySignIns by mutableIntStateOf(0)
        private set
    /** L'accesso con SPID o CIE non si rinnova più: il banner propone di rifarlo. */
    var identityExpired by mutableStateOf(false)
        private set
    private var refreshingClient: ClassevivaClient? = null
    /** La cache della sessione è stata letta (o sono arrivati i dati di rete): i promemoria si possono rifare. */
    private var cacheReady = false

    /** Collegamento da aprire (widget, notifiche). */
    var openedLink by mutableStateOf<OpenedLink?>(null)
    /** File aperto da un'altra app ("Apri con BCW": un orario di Class Timetable, iOS 4.1). */
    var openedFile by mutableStateOf<android.net.Uri?>(null)

    init {
        DiskCache.init(appContext)
        BCWServer.prefs = defaults
        // Solo nelle build di prova: un file `demo-parent` nei dati dell'app fa della demo un account
        // genitore, per provare le giustificazioni (come `-BCWDemoParent YES` di iOS).
        if (com.bcw.classeviva.BuildConfig.DEBUG && File(appContext.filesDir, "demo-parent").exists()) DemoTransport.parentDemo = true
        preferences.onPersist = { sync.settingsChanged() }
        // Un cambio d'impostazioni (es. il tema o la media) ridisegna anche i widget.
        preferences.onChange = {
            gradeBookCache = null
            hooks?.dataChanged()
        }
        timetable.onSaved = { owner -> sync.timetableChanged(owner) }
        // Widget e notifica "Lezione in corso" seguono ogni cambio dell'orario mostrato, anche quello
        // arrivato dall'account BCW (prima si ridisegnavano solo dopo un salvataggio su questo telefono).
        timetable.onChanged = { hooks?.dataChanged() }
        timetable.remoteFile = { owner, name -> sync.fetchFile(owner, name) }
    }

    private fun resetFields() {
        loginName = null
        card = null
        registerGrades = emptyList()
        periods = emptyList()
        registerSubjects = emptyList()
        updateAgenda(emptyList(), emptyList())
        absences = emptyList()
        notices = emptyList()
        notes = emptyList()
        didactics = emptyList()
        documents = null
        calendarDays = emptyList()
        schoolbooks = emptyList()
        registerLessons = emptyMap()
        loadedLessonDays = emptySet()
        isRefreshing = false
        isOffline = false
        lastUpdated = null
        lastError = null
        failures = emptyMap()
        identityExpired = false
        refreshingClient = null
        cacheReady = false
        gradeBookCache = null
        smart.reset()
        noticeDates.reset()
    }

    // MARK: Archivio degli account

    private fun readAccounts(key: String): List<SavedAccount> {
        val text = secure.get(key) ?: return emptyList()
        return (parseJson(text) as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(::savedAccountFrom) } ?: emptyList()
    }

    private fun writeAccounts(key: String, list: List<SavedAccount>) =
        secure.put(key, if (list.isEmpty()) null else JsonArray(list.map { it.toJson() }).toString())

    private val localAccountsKey = "classeviva.accounts"
    private val cloudAccountsKey = "bcw.accounts"
    private val sessionKey = "bcw.session"
    private val activeKey = "activeAccount"
    private val cloudActiveKey = "activeCloudAccount"
    private val demoKey = "demoMode"

    private val onboardingKey = "onboardingCompleted"

    /**
     * Prima apertura: nessuna introduzione finita e nessun segno che BCW fosse già in uso
     * (account salvati, account BCW, demo). Chi aggiorna l'app non la vede.
     */
    fun isFirstRun(): Boolean {
        if (defaults.getBoolean(onboardingKey, false)) return false
        val first = secure.get(localAccountsKey) == null && secure.get(sessionKey) == null && !defaults.getBoolean(demoKey, false)
        if (!first) markOnboardingCompleted()
        return first
    }

    fun markOnboardingCompleted() = defaults.edit().putBoolean(onboardingKey, true).apply()

    private fun readSession(): BCWSession? {
        val text = secure.get(sessionKey) ?: return null
        return parseSession(parseJson(text) as? JsonObject)
    }

    val activeAccount: SavedAccount? get() = accounts.firstOrNull { it.id == activeAccountID }

    /**
     * Account genitore (il codice comincia con "G", come `isParentAccount` di iOS 4.1): l'introduzione
     * non saluta per nome, perché il nome sulla tessera è quello dello studente, e nelle Assenze ci sono
     * le giustificazioni online.
     */
    val isParentAccount: Boolean
        get() = card?.let { it.usrType == "G" } ?: (activeAccount?.credentials?.ident?.uppercase()?.startsWith("G") == true)

    /** Con `refresh = false` (avvio in background per un widget o una notifica) mostra solo la cache. */
    fun bootstrap(refresh: Boolean = true) {
        if (phase != Phase.launching) return
        cloud = readSession()
        accounts = if (cloud != null) readAccounts(cloudAccountsKey) + onDeviceAccounts() else readAccounts(localAccountsKey)
        val storedID = storedActiveID()
        if (cloud != null) scope.launch { refreshCloud(force = true) }
        if (defaults.getBoolean(demoKey, false)) {
            // Uscendo dalla demo si torna all'account che era attivo, anche dopo un riavvio.
            if (accounts.any { it.id == storedID }) activeAccountID = storedID
            beginDemo(refresh)
            return
        }
        val account = accounts.firstOrNull { it.id == storedID } ?: accounts.firstOrNull()
        if (account == null) {
            phase = Phase.signedOut
            return
        }
        activate(account, refresh)
    }

    /** Aggiorna se i dati non sono recenti (tornando nell'app). */
    fun refreshIfStale(minutes: Long = 5) {
        if (phase != Phase.signedIn) return
        val last = lastUpdated
        if (last == null || last.isBefore(LocalDateTime.now().minusMinutes(minutes))) scope.launch { refreshAll() }
        if (cloud != null) scope.launch { refreshCloud() }
    }

    /**
     * Con l'account BCW gli account abbinati hanno il loro archivio; quelli con SPID o CIE restano tra gli
     * account del dispositivo, insieme a quelli con la password, che sono da parte finché non si esce da BCW.
     */
    private fun saveAccounts() {
        if (cloud == null) {
            writeAccounts(localAccountsKey, accounts)
            return
        }
        val (onDevice, linked) = accounts.partition { it.staysOnDevice }
        writeAccounts(cloudAccountsKey, linked)
        val stored = readAccounts(localAccountsKey)
        val next = stored.map { s -> onDevice.firstOrNull { it.id == s.id } ?: s } + onDevice.filter { a -> stored.none { it.id == a.id } }
        if (next != stored) writeAccounts(localAccountsKey, next)
    }

    /** Gli account con SPID o CIE, che si vedono con e senza l'account BCW. */
    private fun onDeviceAccounts(): List<SavedAccount> = readAccounts(localAccountsKey).filter { it.staysOnDevice }

    private fun storedActiveID(): String? = defaults.getString(if (cloud != null) cloudActiveKey else activeKey, null)

    private fun saveActiveID(id: String?) {
        defaults.edit().apply { if (id == null) remove(if (cloud != null) cloudActiveKey else activeKey) else putString(if (cloud != null) cloudActiveKey else activeKey, id) }.apply()
    }

    private fun matches(account: SavedAccount, c: Credentials) =
        account.credentials.username.equals(c.username, ignoreCase = true) && (account.credentials.ident ?: "") == (c.ident ?: "")

    private fun sameProfile(a: Credentials, b: Credentials): Boolean {
        val ia = (a.ident ?: "").uppercase()
        return ia.isNotEmpty() && ia == (b.ident ?: "").uppercase()
    }

    /**
     * Accede e aggiunge (o aggiorna) l'account tra quelli salvati, rendendolo attivo. Lancia
     * `NeedsProfileChoice` per i genitori con più figli: in quel caso si richiama con `ident`.
     */
    suspend fun signIn(username: String, password: String, ident: String? = null) {
        val credentials = Credentials(username.trim(), password, ident)
        val probe = ClassevivaClient(transport(), "login", credentials)
        val response = probe.login()
        val stored = credentials.copy(ident = ident ?: response.ident)
        // Con un account BCW l'account viene abbinato sul server, che verifica le credenziali.
        val account = if (cloud != null) upsertCloudAccount(linkOnServer(stored)) else upsertLocalAccount(stored, response)
        saveAccounts()
        enter(account, probe)
    }

    /**
     * Accede con SPID o CIE: `pa` è il token che la pagina di Classeviva dà alla fine dell'accesso
     * (`IdentityLoginActivity`). Entra in un solo profilo, quello scelto sul sito. L'account resta solo su
     * questo dispositivo, anche con l'account BCW ([SavedAccount.staysOnDevice]).
     */
    suspend fun signInWithIdentity(pa: String) {
        val probe = ClassevivaClient(transport(), "login", null)
        val response = probe.loginWithIdentity(pa)
        val stored = probe.credentials ?: throw APIError.NotAuthenticated
        val account = upsertLocalAccount(stored, response)
        saveAccounts()
        // La pagina dell'accesso si chiude subito: i dati arrivano mentre si torna a BCW.
        scope.launch { enter(account, probe) }
        identitySignIns += 1
    }

    /**
     * Aggiunge o aggiorna un account del dispositivo. Passando da password a SPID o CIE (o viceversa) lo
     * stesso profilo resta lo stesso account, con il suo orario. Con l'account BCW si cerca tra gli account
     * del dispositivo, non tra quelli abbinati: un profilo abbinato con la password resta com'è.
     */
    private fun upsertLocalAccount(stored: Credentials, response: LoginResponse): SavedAccount {
        val name = listOfNotNull(response.firstName, response.lastName).joinToString(" ").nameCased()
        val local = if (cloud != null) readAccounts(localAccountsKey) else accounts
        val existing = local.firstOrNull { matches(it, stored) }
            ?: local.firstOrNull { (it.credentials.identity != null || stored.identity != null) && sameProfile(it.credentials, stored) }
        if (existing == null) {
            val created = SavedAccount(newUUID(), stored, name.ifEmpty { stored.username }, null)
            accounts = accounts + created
            return created
        }
        val updated = existing.copy(credentials = stored, name = name.ifEmpty { existing.name })
        accounts = if (accounts.any { it.id == existing.id }) accounts.map { if (it.id == existing.id) updated else it } else accounts + updated
        return updated
    }

    /** Classeviva ha rinnovato un accesso con SPID o CIE: quello vecchio può non valere più, quindi si salva subito. */
    private fun identityRenewed(id: String, identity: DigitalIdentity, from: ClassevivaClient) {
        val account = accounts.firstOrNull { it.id == id } ?: return
        // Nel frattempo l'utente può aver rifatto l'accesso: vale quello.
        if (account.credentials.identity?.pa != identity.pa) return
        val updated = account.copy(credentials = account.credentials.copy(identity = identity))
        accounts = accounts.map { if (it.id == id) updated else it }
        saveAccounts()
        if (client !== from && activeAccountID == id && !isDemo) client?.credentials = updated.credentials
    }

    /** Passa all'account appena aggiunto (o aggiornato) con la sessione usata per verificarlo. */
    private suspend fun enter(account: SavedAccount, probe: ClassevivaClient) {
        if (phase == Phase.signedIn) {
            // Account aggiunto ad app aperta: i dati cambiano mentre l'interfaccia è sfumata.
            changeSession {
                activate(account, refresh = false)
                client?.adoptSession(probe)
                scope.launch { refreshAll() }
            }
            return
        }
        activate(account, refresh = false)
        client?.adoptSession(probe)
        refreshAll()
    }

    // MARK: Cambio di sessione con dissolvenza

    /**
     * Cambia sessione sfumando l'interfaccia: i dati cambiano mentre non si vedono e l'interfaccia
     * riappare quando ci sono (subito con la cache, al massimo dopo 3 s).
     */
    fun changeSession(change: () -> Unit) {
        if (phase != Phase.signedIn) {
            change()
            return
        }
        pendingSessionChange = change
        if (isChangingSession) return
        isChangingSession = true
        scope.launch {
            delay(200)
            val next = pendingSessionChange
            pendingSessionChange = null
            next?.invoke()
            waitForSessionContent()
            delay(60)
            val again = pendingSessionChange
            if (again != null) {
                isChangingSession = false
                pendingSessionChange = null
                changeSession(again)
                return@launch
            }
            isChangingSession = false
        }
    }

    private suspend fun waitForSessionContent() {
        withTimeoutOrNull(3000) {
            while (true) {
                if (card != null || registerAgenda.isNotEmpty() || grades.isNotEmpty() || lastUpdated != null || refreshMessage != null || phase != Phase.signedIn) return@withTimeoutOrNull
                delay(40)
            }
        }
    }

    /** Passa a un altro account salvato. */
    fun switchAccount(id: String) {
        val account = accounts.firstOrNull { it.id == id } ?: return
        if (!isDemo && account.id == activeAccountID) return
        changeSession {
            if (isDemo) leaveDemo()
            activate(account)
        }
    }

    /** Rende attivo un account: azzera i dati, mostra subito la cache e aggiorna. */
    private fun activate(account: SavedAccount, refresh: Boolean = true) {
        resetData()
        isDemo = false
        defaults.edit().remove(demoKey).apply()
        activeAccountID = account.id
        saveActiveID(account.id)
        loginName = account.name
        val c = ClassevivaClient(transport(), "live-${account.id}", account.credentials)
        c.onIdentityRenewed = { identity -> scope.launch { identityRenewed(account.id, identity, c) } }
        client = c
        timetable.load(account.id)
        noticeDates.load(account.id)
        sync.pullTimetable(account.id)
        phase = Phase.signedIn
        scope.launch {
            loadFromCache(c)
            if (refresh) refreshAll()
        }
        hooks?.dataChanged()
    }

    /** Apre la demo, anche con un account collegato (uscendo si torna a quello). */
    fun startDemo() {
        if (isDemo) return
        changeSession { beginDemo() }
    }

    private fun beginDemo(refresh: Boolean = true) {
        resetData()
        isDemo = true
        defaults.edit().putBoolean(demoKey, true).apply()
        client = ClassevivaClient(DemoTransport(smartExamples = true), "demo", Credentials("demo", "demo", null))
        timetable.load("demo")
        noticeDates.load("demo")
        phase = Phase.signedIn
        if (refresh) scope.launch { refreshAll() }
        hooks?.dataChanged()
    }

    /**
     * Riapre la demo da capo (menu di debug, demo come account genitore): i dati salvati della demo si
     * cancellano, così la tessera e le assenze arrivano di nuovo dal server finto. L'orario resta.
     */
    fun restartDemo() {
        if (!isDemo) return
        changeSession {
            resetData()
            DiskCache.remove("demo")
            beginDemo()
        }
    }

    /** Chiude la demo e cancella i suoi dati (cache e orario). */
    private fun leaveDemo() {
        resetData()
        DiskCache.remove("demo")
        timetable.removeData("demo")
        noticeDates.removeData("demo")
        timetable.load(null)
        noticeDates.load(null)
        defaults.edit().remove(demoKey).apply()
        isDemo = false
    }

    /** L'account a cui si torna uscendo dalla demo. */
    val accountAfterDemo: SavedAccount? get() = activeAccount ?: accounts.firstOrNull()

    val demoExitMessage: String
        get() = accountAfterDemo?.let { "Stai usando la modalità demo. Uscendo tornerai a ${it.name}." } ?: "Stai usando la modalità demo."

    /** Esce dall'account attivo (o dalla demo): passa al successivo o torna all'accesso. */
    fun signOut() {
        if (cloud != null && !isDemo) {
            scope.launch { cloudSignOut() }
            return
        }
        if (isDemo) {
            val next = accountAfterDemo
            if (next != null) {
                changeSession {
                    leaveDemo()
                    activate(next)
                }
            } else {
                leaveDemo()
                endSession()
            }
            return
        }
        val id = activeAccountID
        if (id != null) removeAccount(id) else endSession()
    }

    /** Rimuove un account salvato e la sua cache. */
    fun removeAccount(id: String) {
        val account = accounts.firstOrNull { it.id == id } ?: return
        val wasActive = id == activeAccountID && !isDemo
        removeCaches(account.id)
        if (cloud != null) {
            // L'orario di un account abbinato è sul server: su questo dispositivo se ne va con l'account.
            timetable.removeData(account.id)
            if (account.staysOnDevice) writeAccounts(localAccountsKey, readAccounts(localAccountsKey).filter { it.id != id })
            else sync.forgetTimetable(account.id)
        }
        accounts = accounts.filter { it.id != id }
        saveAccounts()
        if (!wasActive) return
        val next = accounts.firstOrNull()
        if (next != null) changeSession { activate(next) } else endSession()
    }

    /**
     * Esce da tutti gli account salvati sul dispositivo ("Esci da tutti" dell'introduzione, come iOS
     * 4.1), senza passare dall'uno all'altro. Non con l'account BCW (lì si scollega) né nella demo.
     */
    fun removeAllAccounts() {
        if (cloud != null || isDemo) return
        val active = activeAccountID
        for (account in accounts.filter { it.id != active }) removeAccount(account.id)
        if (active != null && accounts.any { it.id == active }) removeAccount(active) else endSession()
    }

    private fun endSession() {
        resetData()
        timetable.load(null)
        noticeDates.load(null)
        activeAccountID = null
        saveActiveID(null)
        hooks?.rescheduleReminders(emptyList())
        phase = Phase.signedOut
        hooks?.dataChanged()
    }

    private fun resetData() {
        client?.signOut()
        client = null
        archives = HashMap()
        resetFields()
    }

    /** Aggiorna nome e scuola dell'account salvato con i dati della scheda. */
    private fun updateActiveAccount(card: Card) {
        if (isDemo) return
        val account = activeAccount ?: return
        val name = card.fullName.trim()
        val school = card.schoolDescription
        if (!((name.isNotEmpty() && account.name != name) || account.school != school)) return
        val updated = account.copy(name = name.ifEmpty { account.name }, school = school)
        accounts = accounts.map { if (it.id == account.id) updated else it }
        saveAccounts()
        val session = cloud?.takeIf { isLinked(account) } ?: return
        scope.launch {
            runCatching { CloudAPI.json("PATCH", "/accounts/${account.id}", session.token, obj("name" to updated.name, "school" to school)) }
        }
    }

    val credentialsForArchive: Credentials? get() = client?.credentials

    /** Proprietario della cache della sessione attuale. */
    val cacheOwner: String get() = if (isDemo) "demo" else (activeAccountID ?: "live")

    /** Archivio di un anno passato per la sessione attuale (azzerato cambiando sessione). */
    fun archive(startYear: Int): ArchiveModel = archives.getOrPut(startYear) { ArchiveModel(startYear, cacheOwner) }

    fun reloadArchive(startYear: Int): ArchiveModel {
        archives.remove(startYear)
        DiskCache.remove(ArchiveModel.cacheNamespace(cacheOwner, startYear))
        return archive(startYear)
    }

    private fun removeCaches(owner: String) {
        DiskCache.remove(if (owner == "demo") "demo" else "live-$owner")
        noticeDates.removeData(owner)
        for (year in ArchiveModel.availableStartYears) DiskCache.remove(ArchiveModel.cacheNamespace(owner, year))
    }

    // MARK: Account BCW

    val isCloud: Boolean get() = cloud != null
    val cloudUser: BCWUser? get() = cloud?.user

    /** L'account è abbinato all'account BCW, che ne sincronizza l'orario (quelli con SPID o CIE non lo sono mai). */
    fun isLinked(account: SavedAccount?): Boolean = cloud != null && account != null && !account.staysOnDevice
    val isActiveLinked: Boolean get() = isLinked(activeAccount)

    /** Accede (o crea l'account) e passa agli account Classeviva abbinati. Restituisce quelli locali da abbinare. */
    suspend fun cloudSignIn(username: String, password: String, register: Boolean = false): List<SavedAccount> {
        val response = CloudAPI.json("POST", if (register) "/auth/register" else "/auth/login",
            body = obj("username" to username.trim(), "password" to password, "client" to CloudAPI.CLIENT_NAME))
        val session = parseSession(response) ?: throw CloudError("decoding", "Risposta inattesa dal server BCW.")
        return enterCloud(session)
    }

    private suspend fun enterCloud(session: BCWSession): List<SavedAccount> {
        val remote = CloudAPI.json("GET", "/accounts", session.token)
        val list = (remote["accounts"] as? JsonArray)?.mapNotNull { accountFromServer(it as? JsonObject) } ?: emptyList()
        val local = if (cloud != null) emptyList() else readAccounts(localAccountsKey)
        val candidates = local.filter { l -> !l.staysOnDevice && list.none { sameProfile(it.credentials, l.credentials) } }
        cloudNotice = null
        cloudRefreshedAt = System.currentTimeMillis()
        changeSession {
            if (isDemo) leaveDemo()
            sync.reset()
            cloud = session
            secure.put(sessionKey, session.toJson().toString())
            // Gli account con SPID o CIE non si abbinano, ma restano qui insieme a quelli abbinati.
            val onDevice = onDeviceAccounts()
            accounts = list + onDevice
            saveAccounts()
            val first = list.firstOrNull() ?: onDevice.firstOrNull { it.id == activeAccountID } ?: onDevice.firstOrNull()
            if (first != null) activate(first) else endSession()
            sync.pullSettings()
        }
        return candidates
    }

    private suspend fun linkOnServer(credentials: Credentials): SavedAccount {
        val session = cloud ?: throw CloudError("unauthorized", "Accedi all'account BCW.")
        try {
            val response = CloudAPI.json("POST", "/accounts", session.token,
                obj("username" to credentials.username, "password" to credentials.password, "ident" to credentials.ident))
            return accountFromServer(response["account"] as? JsonObject) ?: throw CloudError("decoding", "Risposta inattesa dal server BCW.")
        } catch (e: CloudError) {
            if (e.isUnauthorized) cloudSessionExpired()
            throw e
        }
    }

    /** Aggiunge o aggiorna un account abbinato (stesso id del server). */
    private fun upsertCloudAccount(remote: SavedAccount): SavedAccount {
        val existing = accounts.firstOrNull { it.id == remote.id }
        if (existing == null) {
            accounts = accounts + remote
            return remote
        }
        val updated = existing.copy(credentials = remote.credentials, name = remote.name.ifEmpty { existing.name }, school = remote.school ?: existing.school)
        accounts = accounts.map { if (it.id == remote.id) updated else it }
        return updated
    }

    /** Abbina all'account BCW gli account del dispositivo, copiandone l'orario. Restituisce gli errori. */
    suspend fun linkLocalAccounts(locals: List<SavedAccount>): List<Pair<SavedAccount, String>> {
        val failures = mutableListOf<Pair<SavedAccount, String>>()
        for (local in locals) {
            if (cloud == null) break
            try {
                val account = upsertCloudAccount(linkOnServer(local.credentials))
                saveAccounts()
                timetable.copyData(local.id, account.id)
                sync.pullTimetable(account.id)
            } catch (e: Exception) {
                if (cloud == null) break
                failures += local to (e.message ?: "Errore sconosciuto.")
            }
        }
        val first = accounts.firstOrNull()
        if (cloud != null && phase == Phase.signedOut && first != null) activate(first)
        return failures
    }

    /** Aggiorna gli account abbinati e sincronizza impostazioni e orario dell'account attivo (al massimo ogni 30 s). */
    suspend fun refreshCloud(force: Boolean = false) {
        val session = cloud ?: return
        if (cloudRefreshing) return
        if (!force && System.currentTimeMillis() - cloudRefreshedAt < 30_000) return
        cloudRefreshing = true
        try {
            val remote = CloudAPI.json("GET", "/accounts", session.token)
            if (cloud != session) return
            cloudRefreshedAt = System.currentTimeMillis()
            applyRemoteAccounts((remote["accounts"] as? JsonArray)?.mapNotNull { accountFromServer(it as? JsonObject) } ?: emptyList())
        } catch (e: CloudError) {
            if (cloud != session) return
            if (e.isUnauthorized) cloudSessionExpired()
            return
        } catch (e: Exception) {
            return
        } finally {
            cloudRefreshing = false
        }
        sync.pullSettings()
        val active = activeAccount
        if (active != null && !isDemo) sync.pullTimetable(active.id)
    }

    /** Allinea gli account abbinati a quelli del server (aggiunti o tolti da un altro dispositivo). */
    private fun applyRemoteAccounts(list: List<SavedAccount>) {
        val active = if (isDemo) null else activeAccount
        val (onDevice, linked) = accounts.partition { it.staysOnDevice }
        val removed = linked.filter { a -> list.none { it.id == a.id } }
        val next = list.map { r ->
            val existing = accounts.firstOrNull { it.id == r.id } ?: return@map r
            existing.copy(credentials = r.credentials, name = r.name.ifEmpty { existing.name }, school = r.school ?: existing.school)
        } + onDevice
        accounts = next
        saveAccounts()
        for (account in removed) {
            removeCaches(account.id)
            timetable.removeData(account.id)
            sync.forgetTimetable(account.id)
        }
        // Password cambiata da un altro dispositivo: il prossimo accesso usa quella nuova.
        val fresh = active?.let { a -> next.firstOrNull { it.id == a.id } }
        if (fresh != null && !fresh.staysOnDevice && client?.credentials != null) client?.credentials = fresh.credentials
        if (isDemo) return
        if (active != null && fresh == null) {
            val first = next.firstOrNull()
            if (first != null) changeSession { activate(first) } else endSession()
        } else if (phase == Phase.signedOut && next.isNotEmpty()) {
            activate(next[0])
        }
    }

    /** Scollega un account Classeviva dall'account BCW (con il suo orario sul server); uno non abbinato si toglie e basta. */
    suspend fun unlinkAccount(id: String) {
        val session = cloud
        if (session == null || accounts.any { it.id == id && it.staysOnDevice }) {
            removeAccount(id)
            return
        }
        try {
            CloudAPI.request("DELETE", "/accounts/$id", session.token)
        } catch (e: CloudError) {
            if (e.isUnauthorized) {
                cloudSessionExpired()
                return
            }
            if (e.code != "not_found") throw e
        }
        removeAccount(id)
    }

    /** Esce dall'account BCW: account abbinati, cache e orari spariscono da questo dispositivo (non quelli con SPID o CIE). */
    suspend fun cloudSignOut() {
        val session = cloud ?: return
        // Le ultime modifiche in attesa partono prima di uscire (al massimo 3 secondi).
        withTimeoutOrNull(3000) { sync.flush() }
        scope.launch { runCatching { CloudAPI.request("POST", "/auth/logout", session.token) } }
        leaveCloud()
    }

    fun cloudSessionExpired() {
        if (cloud == null) return
        leaveCloud("La sessione dell'account BCW è scaduta o è stata chiusa: accedi di nuovo.")
    }

    private fun leaveCloud(notice: String? = null) {
        if (cloud == null) return
        val cloudAccounts = accounts.filter { !it.staysOnDevice }
        cloudNotice = notice
        lastCloudUsername = cloud?.user?.username
        changeSession {
            if (cloud == null) return@changeSession
            val current = activeAccountID
            if (isDemo) leaveDemo() else resetData()
            for (account in cloudAccounts) {
                removeCaches(account.id)
                timetable.removeData(account.id)
            }
            secure.put(sessionKey, null)
            secure.put(cloudAccountsKey, null)
            defaults.edit().remove(cloudActiveKey).apply()
            sync.reset()
            cloud = null
            preferences.applyRemote(mapOf(SmartReadings.KEY to JsonObject(emptyMap())))
            accounts = readAccounts(localAccountsKey)
            val storedID = defaults.getString(activeKey, null)
            // Da un account con SPID o CIE, che c'era già, si resta lì.
            val next = accounts.firstOrNull { it.id == current } ?: accounts.firstOrNull { it.id == storedID } ?: accounts.firstOrNull()
            if (next != null) activate(next) else endSession()
        }
    }

    suspend fun changeCloudPassword(current: String, new: String) {
        val session = cloud ?: return
        val response = CloudAPI.json("PUT", "/me/password", session.token,
            obj("currentPassword" to current, "newPassword" to new, "client" to CloudAPI.CLIENT_NAME))
        val token = response.str("token") ?: return
        val updated = session.copy(token = token)
        cloud = updated
        secure.put(sessionKey, updated.toJson().toString())
    }

    suspend fun deleteCloudAccount(password: String) {
        val session = cloud ?: return
        CloudAPI.request("DELETE", "/me", session.token, obj("password" to password))
        leaveCloud()
    }

    /** Le impostazioni sono cambiate da un altro dispositivo. */
    fun settingsApplied() {
        gradeBookCache = null
        if (phase == Phase.signedIn) rescheduleReminders()
        hooks?.dataChanged()
    }

    // MARK: Lato Classeviva

    private suspend fun classevivaHeaders(): Map<String, String> {
        val c = client
        if (c == null || isDemo) throw CloudError("demo", "Non disponibile nella demo.")
        c.ensureToken()
        return mapOf("X-Classeviva-Ident" to (c.ident ?: ""), "X-Classeviva-Token" to (c.token ?: ""))
    }

    /** Gli account BCW a cui è abbinato il profilo Classeviva attivo. */
    suspend fun classevivaLinks(): List<BCWLink> {
        val response = CloudAPI.json("GET", "/classeviva/links", headers = classevivaHeaders())
        return (response["links"] as? JsonArray)?.mapNotNull { l ->
            val o = l as? JsonObject ?: return@mapNotNull null
            BCWLink(o.str("id") ?: return@mapNotNull null, o.str("username") ?: "", (o["linkedAt"] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0)
        } ?: emptyList()
    }

    /** Scollega il profilo attivo da un account BCW (`null` = da tutti). */
    suspend fun removeClassevivaLink(id: String?) {
        val headers = classevivaHeaders()
        CloudAPI.request("DELETE", if (id != null) "/classeviva/links/$id" else "/classeviva/links", headers = headers)
        if (cloud != null) refreshCloud(force = true)
    }

    // MARK: Caricamento

    private val agendaPath: String
        get() {
            val year = Dates.schoolYear()
            return "agenda/all/${Dates.apiString(year.start)}/${Dates.apiString(year.end)}"
        }

    private fun sortedNotices(items: List<Notice>) = items.filter { !it.isDeleted }.sortedByDescending { it.publishedAt ?: LocalDateTime.MIN }

    /** Mostra subito gli ultimi dati salvati, prima che arrivi la risposta di rete. */
    private suspend fun loadFromCache(c: ClassevivaClient) {
        val cardC = c.cached(::parseCardResponse, "card")
        val periodsC = c.cached(::parsePeriodsResponse, "periods")
        val subjectsC = c.cached(::parseSubjectsResponse, "subjects")
        val agendaC = c.cached(::parseAgendaResponse, agendaPath)
        val homeworkC = c.cached(::parseHomeworksResponse, ClassevivaClient.homeworkPath)
        val absencesC = c.cached(::parseAbsencesResponse, "absences/details")
        val noticesC = c.cached(::parseNoticeboardResponse, "noticeboard")
        val notesC = c.cached(::parseNotesResponse, "notes/all")
        val calendarC = c.cached(::parseCalendarResponse, "calendar/all")
        var gradesC: List<Grade>? = null
        for (path in gradePaths) {
            gradesC = c.cached(::parseGradesResponse, path)
            if (gradesC != null) break
        }
        if (c !== client) return
        // I dati di rete arrivati nel frattempo hanno la precedenza.
        if (lastUpdated == null) {
            if (card == null) card = cardC
            if (grades.isEmpty() && gradesC != null) registerGrades = gradesC.sortedByDescending { it.date }
            if (periods.isEmpty() && periodsC != null) periods = periodsC
            if (subjects.isEmpty() && subjectsC != null) registerSubjects = subjectsC
            if (registerAgenda.isEmpty() && (agendaC != null || homeworkC != null)) {
                updateAgenda(agendaC ?: emptyList(), homeworkC?.map(::homeworkEvent) ?: emptyList())
            }
            if (absences.isEmpty() && absencesC != null) absences = absencesC.sortedByDescending { it.date }
            if (notices.isEmpty() && noticesC != null) notices = sortedNotices(noticesC)
            if (notes.isEmpty() && notesC != null) notes = notesC
            if (calendarDays.isEmpty() && calendarC != null) calendarDays = calendarC
            gradeBookCache = null
        }
        // Avviata in background (riavvio, aggiornamento dell'app, widget) i promemoria si rifanno con
        // l'agenda salvata: prima di averla letta li avrebbe solo cancellati.
        cacheReady = true
        if (phase == Phase.signedIn) rescheduleReminders()
        hooks?.dataChanged()
        if (c === client) smart.refresh()
    }

    private var refreshJob: Job? = null

    /** Aggiorna tutti i dati principali (un aggiornamento alla volta per client). */
    suspend fun refreshAll() {
        val c = client ?: return
        if (refreshingClient === c) {
            refreshJob?.join()
            return
        }
        if (cloud != null) scope.launch { refreshCloud() }
        refreshingClient = c
        isRefreshing = true
        lastError = null
        identityExpired = false
        val job = scope.launch {
            try {
                try {
                    c.ensureToken()
                } catch (e: APIError) {
                    if (c !== client) return@launch
                    if (e.isOffline) {
                        isOffline = true
                        lastError = OFFLINE_MESSAGE
                    } else if (!accessLost(e)) lastError = e.message
                    return@launch
                } catch (e: Exception) {
                    if (c !== client) return@launch
                    lastError = e.message
                    return@launch
                }
                // Le notifiche delle novità di ogni tipo partono appena arrivano i suoi dati
                // (`loadThenNotify`, come iOS 4.1), senza aspettare le altre richieste.
                listOf(
                    async { loadCard() }, async { loadThenNotify(NewsKind.grades, c) }, async { loadThenNotify(NewsKind.agenda, c) },
                    async { loadThenNotify(NewsKind.absences, c) }, async { loadThenNotify(NewsKind.notices, c) },
                    async { loadThenNotify(NewsKind.notes, c) }, async { loadCalendar() },
                ).awaitAll()
                if (c !== client) return@launch
                registerLessons = emptyMap()
                loadedLessonDays = emptySet()
                lastUpdated = LocalDateTime.now()
                smart.refresh()
            } finally {
                if (refreshingClient === c) {
                    refreshingClient = null
                    isRefreshing = false
                }
                gradeBookCache = null
                hooks?.dataChanged()
            }
        }
        refreshJob = job
        job.join()
    }

    /** Classeviva non fa più entrare con questo accesso: l'avviso dice come rifarlo. `false` per gli altri errori. */
    private fun accessLost(e: Throwable): Boolean {
        lastError = when (e) {
            is APIError.IdentityExpired -> "L'accesso con SPID o CIE di $displayName è scaduto."
            is APIError.WrongCredentials -> "Le credenziali di $displayName non sono più valide. Accedi di nuovo da Tu › Gestisci account › Aggiungi account."
            else -> return false
        }
        identityExpired = e is APIError.IdentityExpired
        return true
    }

    private fun sectionFailed(section: RegisterSection, e: Exception) {
        if (accessLost(e)) return
        // Senza rete non è un problema della sezione.
        if (e.isOffline) lastError = lastError ?: e.message
        else failures = failures + (section to (e.message ?: ""))
    }

    /**
     * Scarica un endpoint e applica il risultato. Gli errori delle sezioni principali finiscono
     * nell'avviso in cima; quelli delle altre (senza `section`) vengono solo restituiti.
     */
    private suspend fun <T> run(parse: (JsonElement) -> T, path: String, section: RegisterSection? = null, method: String = "GET", apply: (T) -> Unit): String? {
        val c = client ?: return null
        return try {
            val result = c.fetch(parse, path, method = method)
            if (c !== client) return null
            apply(result.value)
            if (section != null) {
                failures = failures - section
                if (result.fromCache) {
                    isOffline = true
                    lastError = OFFLINE_MESSAGE
                } else isOffline = false
            }
            gradeBookCache = null
            null
        } catch (e: Exception) {
            if (c !== client) return null
            if (section != null) sectionFailed(section, e)
            e.message
        }
    }

    suspend fun loadCard() = run(::parseCardResponse, "card", RegisterSection.card) { r ->
        card = r
        if (r != null) updateActiveAccount(r)
    }

    suspend fun loadGrades() {
        scope.async {
            listOf(
                async { run(::parsePeriodsResponse, "periods", RegisterSection.periods) { periods = it } },
                async { run(::parseSubjectsResponse, "subjects", RegisterSection.subjects) { registerSubjects = it } },
                async { loadGradeList() },
            ).awaitAll()
        }.await()
    }

    private suspend fun loadGradeList() {
        val c = client ?: return
        try {
            val result = c.fetchFirst(::parseGradesResponse, gradePaths) { it.isNotEmpty() }
            if (c !== client) return
            registerGrades = result.value.sortedByDescending { it.date }
            failures = failures - RegisterSection.grades
            if (result.fromCache) isOffline = true
        } catch (e: Exception) {
            if (c !== client) return
            sectionFailed(RegisterSection.grades, e)
        }
        gradeBookCache = null
    }

    /** Scarica i dati di un tipo di novità e, se l'account è ancora quello, manda le sue notifiche. */
    private suspend fun loadThenNotify(kind: NewsKind, c: ClassevivaClient) {
        when (kind) {
            NewsKind.grades -> loadGrades()
            NewsKind.agenda -> loadAgenda(notifyingFor = c)
            NewsKind.absences -> loadAbsences()
            NewsKind.notices -> loadNotices()
            NewsKind.notes -> loadNotes()
        }
        if (c !== client || isDemo) return
        News.process(this, defaults, setOf(kind))
    }

    suspend fun loadAgenda() = loadAgenda(notifyingFor = null)

    /**
     * Agenda e compiti del modulo Compiti. Con `notifyingFor` le notifiche dei compiti e delle verifiche
     * dell'agenda partono appena arriva l'agenda: i compiti del modulo Compiti possono metterci di più
     * (fino a tre strade, con l'accesso al sito) e le loro partono dopo (`loadThenNotify`).
     */
    private suspend fun loadAgenda(notifyingFor: ClassevivaClient?) {
        scope.async {
            val homework = async { loadHomework() }
            run(::parseAgendaResponse, agendaPath, RegisterSection.agenda) { list -> updateAgenda(events = list) }
            if (notifyingFor != null && notifyingFor === client && !isDemo) {
                // Solo se le novità dell'agenda sono già state viste almeno una volta: la prima volta si
                // ricordano tutte insieme, compiti compresi (altrimenti questi sembrerebbero nuovi).
                News.process(this@AppModel, defaults, setOf(NewsKind.agenda), establishingBaseline = false)
            }
            homework.await()
        }.await()
        rescheduleReminders()
    }

    /**
     * I compiti del modulo Compiti di Classeviva (issue 16), che `agenda/all` non contiene. Se non
     * arrivano restano quelli di prima, senza errori nel banner: è una fonte in più.
     */
    private suspend fun loadHomework() {
        val c = client ?: return
        val result = try {
            c.homework()
        } catch (e: Exception) {
            return
        }
        if (c !== client) return
        val items = result.value
        preferences.importDoneHomework(items.filter { it.isDone }.map { -Math.abs(it.id) })
        updateAgenda(homework = items.map(::homeworkEvent))
    }

    /** Unisce le due fonti dell'agenda (`null` = quella fonte non cambia). */
    private fun updateAgenda(events: List<AgendaEvent>? = null, homework: List<AgendaEvent>? = null) {
        if (events != null) agendaEvents = events
        if (homework != null) agendaHomework = homework
        registerAgenda = mergeAgenda(agendaEvents, agendaHomework)
        gradeBookCache = null
    }

    /** Cambiati i promemoria delle circolari: si rifanno notifiche e widget. */
    internal fun remindersChanged() {
        rescheduleReminders()
        hooks?.dataChanged()
    }

    /** Accende o spegne una funzione intelligente: cambiano l'agenda, i suoi promemoria e ciò che il modello legge. */
    fun setSmartFeature(key: String, on: Boolean) {
        preferences.set(key, on)
        remindersChanged()
        smart.refresh()
    }

    /** BCW+ è arrivata o non c'è più: le funzioni intelligenti si accendono o si spengono, con i loro promemoria. */
    fun plusChanged() {
        if (!isDemo) News.markRecognizedSeen(this, defaults)
        remindersChanged()
        smart.refresh()
    }

    /**
     * L'utente dice com'è davvero un evento (tipo, giorno, o com'è sul registro); `null` toglie la correzione
     * e torna a decidere BCW. La correzione non è una novità: non parte nessuna notifica.
     */
    fun correct(event: AgendaEvent, correction: EventCorrection?) {
        preferences.setEventCorrection(event.id, correction)
        if (!isDemo) News.markAgendaSeen(this, defaults)
        rescheduleReminders()
        hooks?.dataChanged()
    }

    suspend fun loadAbsences() = run(::parseAbsencesResponse, "absences/details", RegisterSection.absences) { list -> absences = list.sortedByDescending { it.date } }

    // MARK: Giustificazioni (account genitore)

    /** Configurazione delle giustificazioni online della scuola (`null` senza account o se non risponde). */
    suspend fun justificationConfig(): JustificationConfig? {
        val c = client ?: return null
        return try {
            c.justificationConfig().takeIf { c === client }
        } catch (e: Exception) {
            null
        }
    }

    /** Invia una giustificazione e ricarica le assenze (lo stato diventa "in approvazione"). */
    suspend fun justify(request: JustificationRequest) {
        val c = client ?: throw APIError.NotAuthenticated
        c.justify(request)
        loadAbsences()
    }
    suspend fun loadNotices() = run(::parseNoticeboardResponse, "noticeboard", RegisterSection.notices) { notices = sortedNotices(it) }
    suspend fun loadNotes() = run(::parseNotesResponse, "notes/all", RegisterSection.notes) { notes = it }
    suspend fun loadDidactics() = run(::parseDidacticsResponse, "didactics") { didactics = it }
    suspend fun loadDocuments() = run(::parseDocumentsResponse, "documents", method = "POST") { documents = it }
    suspend fun loadCalendar() = run(::parseCalendarResponse, "calendar/all", RegisterSection.calendar) { calendarDays = it }
    suspend fun loadSchoolbooks() = run(::parseSchoolbooksResponse, "schoolbooks") { schoolbooks = it }

    /** Menu di debug: le ultime novità di ogni tipo tornano nuove al prossimo aggiornamento (`News.forgetLatest`). */
    fun forgetLatestNews(): Int = News.forgetLatest(this, defaults)

    /**
     * Dopo un riavvio, un cambio d'ora o di fuso o un aggiornamento dell'app (`BootReceiver`): i
     * promemoria si rifanno solo con l'agenda già letta. Se la cache non è ancora pronta li rifà
     * `loadFromCache` appena l'ha letta (prima l'agenda vuota li cancellava tutti fino al primo
     * aggiornamento).
     */
    fun rescheduleAfterSystemChange() {
        if (phase == Phase.signedIn && (cacheReady || lastUpdated != null)) rescheduleReminders()
    }

    /** Aspetta che la cache della sessione sia letta (subito senza account o con la demo, che non ne ha). */
    suspend fun awaitCache() {
        while (phase == Phase.signedIn && !isDemo && !cacheReady && lastUpdated == null) delay(50)
    }

    fun rescheduleReminders() {
        val p = preferences
        // Una circolare da ricordare l'ha scelta l'utente: il suo promemoria arriva anche con quelli dei compiti spenti.
        val events = if (p.homeworkReminders) agenda else agenda.filter { it.notice != null }
        hooks?.rescheduleReminders(Reminders.plan(events, p.reminderHour, p.completed, hidingDetails = p.notificationsHideDetails))
    }

    // MARK: Lezioni

    fun lessons(day: LocalDate): List<Lesson> = lessonsByDay[day] ?: emptyList()
    fun hasLoadedLessons(day: LocalDate) = day in loadedLessonDays

    /** Scarica le lezioni dei giorni non ancora caricati nell'intervallo (solo giorni passati e oggi). */
    suspend fun ensureLessons(from: LocalDate, to: LocalDate) {
        val c = client ?: return
        val today = Dates.today()
        val end = if (to < today) to else today
        var start = from
        while (!start.isAfter(end) && start in loadedLessonDays) start = start.plusDays(1)
        if (start.isAfter(end)) return
        val path = "lessons/${Dates.apiString(start)}/${Dates.apiString(end)}"
        try {
            val result = c.fetch(::parseLessonsResponse, path)
            if (c !== client) return
            val map = HashMap(registerLessons)
            val loaded = HashSet(loadedLessonDays)
            var day = start
            while (!day.isAfter(end)) {
                loaded += day
                map[day] = emptyList()
                day = day.plusDays(1)
            }
            for ((d, list) in result.value.groupBy { it.date }) map[d] = (map[d].orEmpty() + list).sortedBy { it.hour }
            registerLessons = map
            loadedLessonDays = loaded
        } catch (e: Exception) {
            // Le lezioni non sono essenziali: in caso di errore restano vuote.
        }
    }

    /** Lezioni di un intervallo, senza salvarle (registro per materia, generatore dell'orario). */
    suspend fun fetchLessons(from: LocalDate, to: LocalDate): List<Lesson> {
        val c = client ?: return emptyList()
        return preferences.subjectNames.lessons(c.fetch(::parseLessonsResponse, "lessons/${Dates.apiString(from)}/${Dates.apiString(to)}").value)
    }

    // MARK: Bacheca

    /** Apre una comunicazione (segnandola come letta) ed eventualmente aderisce, firma o risponde. */
    suspend fun openNotice(notice: Notice, join: Boolean? = null, sign: Boolean? = null, text: String? = null): NoticeDetail {
        val c = client ?: throw APIError.NotAuthenticated
        // Per la sola lettura si invia un corpo vuoto: `{}` viene rifiutato dal server.
        val pairs = buildList {
            if (join != null) add("join" to join)
            if (sign != null) add("sign" to sign)
            if (text != null) add("text" to text)
        }
        val body = if (pairs.isEmpty()) null else jsonBody(*pairs.toTypedArray())
        val detail = c.fetch(::parseNoticeDetail, "noticeboard/read/${notice.eventCode}/${notice.pubId}/101", method = "POST", body = body, useCache = false).value
        if (notices.any { it.id == notice.id && !it.isRead }) notices = notices.map { if (it.id == notice.id) it.copy(isRead = true) else it }
        return detail
    }

    suspend fun downloadAttachment(attachment: NoticeAttachment, notice: Notice): DownloadedFile {
        val c = client ?: throw APIError.NotAuthenticated
        // Classeviva risponde "item must first be read" se la comunicazione non è stata aperta.
        if (notices.firstOrNull { it.id == notice.id }?.isRead != true) openNotice(notice)
        return c.download("noticeboard/attach/${notice.eventCode}/${notice.pubId}/${attachment.number}", suggestedName = attachment.fileName)
    }

    val unreadNoticesCount: Int get() = notices.count { !it.isRead }

    /**
     * "Leggi tutto" della Bacheca: segna come lette tutte le comunicazioni da leggere, aprendole su
     * Classeviva come la lettura normale (che è l'unico modo per segnarle), quattro alla volta.
     * Adesioni e firme non vengono toccate. Restituisce quante non è riuscita a segnare.
     */
    suspend fun markAllNoticesRead(): Int {
        var pending = notices.filter { !it.isRead }
        var failed = 0
        while (pending.isNotEmpty()) {
            val batch = pending.take(4)
            pending = pending.drop(4)
            val results = coroutineScope {
                batch.map { notice -> async { runCatching { openNotice(notice) }.isSuccess } }
            }.map { it.await() }
            failed += results.count { !it }
        }
        return failed
    }

    // MARK: Note

    private val readingNotes = HashSet<String>()

    suspend fun readNote(note: Note) {
        val c = client ?: return
        val key = "${note.category.code}-${note.id}"
        if (note.isRead || !readingNotes.add(key)) return
        try {
            val text = c.fetch(::parseNoteReadText, "notes/${note.category.code}/read/${note.id}", method = "POST", useCache = false).value
            notes = notes.map { if (it.id == note.id && it.category == note.category) it.copy(isRead = true, text = text ?: it.text) else it }
        } catch (_: Exception) {
            // Riprova alla prossima apertura.
        } finally {
            readingNotes.remove(key)
        }
    }

    val unreadNotesCount: Int get() = notes.count { !it.isRead }

    // MARK: Didattica

    sealed class DidacticItem {
        data class Link(val url: String) : DidacticItem()
        data class Text(val text: String) : DidacticItem()
        data class File(val file: DownloadedFile) : DidacticItem()
    }

    suspend fun openDidacticContent(content: DidacticContent): DidacticItem {
        val c = client ?: throw APIError.NotAuthenticated
        val result = c.raw("GET", "didactics/item/${content.id}")
        if (result.isJson) {
            val json = parseJson(result.text) as? JsonObject
            if (json != null) {
                val item = json["item"] as? JsonObject ?: json
                item.str("link")?.let { return DidacticItem.Link(if (it.startsWith("http")) it else "https://$it") }
                item.str("text")?.let { return DidacticItem.Text(it) }
            }
        }
        return DidacticItem.File(makeFile(result, content.name))
    }

    // MARK: Documenti

    suspend fun downloadDocument(document: SchoolDocument): DownloadedFile {
        val c = client ?: throw APIError.NotAuthenticated
        val available = c.fetch(::parseDocumentAvailable, "documents/check/${document.documentHash}", method = "POST", useCache = false).value
        if (!available) throw APIError.Unavailable("Il documento non è ancora disponibile.")
        return c.download("documents/read/${document.documentHash}", method = "POST", suggestedName = "${document.title}.pdf")
    }

    // MARK: Dati derivati

    private var gradeBookCache: GradeBook? = null

    val gradeBook: GradeBook
        get() {
            // Legge lo stato osservato, così chi lo usa si aggiorna.
            val g = grades
            val p = periods
            val mode = preferences.averageMode
            val weighted = preferences.weightedAverage
            val cached = gradeBookCache
            if (cached != null && cached.grades === g && cached.periods === p && cached.mode == mode && cached.weighted == weighted) return cached
            return GradeBook(g, p, mode, weighted).also { gradeBookCache = it }
        }

    val displayName: String get() = card?.fullName ?: loginName ?: if (isDemo) "Giulia Esposito" else "Studente"

    val initials: String get() = card?.initials?.ifEmpty { null } ?: displayName.take(1).uppercase()

    /** Classe dello studente, ricavata da agenda e lezioni (la scheda non la include). */
    val classDescription: String?
        get() = agenda.firstNotNullOfOrNull { it.classDescription } ?: lessonsByDay.values.flatten().firstNotNullOfOrNull { it.classDescription }

    private var eventsIndex: Pair<List<AgendaEvent>, Map<LocalDate, List<AgendaEvent>>>? = null
    private var absencesIndex: Pair<List<Absence>, Map<LocalDate, List<Absence>>>? = null
    private var calendarIndex: Pair<List<CalendarDay>, Map<LocalDate, CalendarDay>>? = null

    fun events(day: LocalDate): List<AgendaEvent> {
        val list = agenda
        val index = eventsIndex?.takeIf { it.first === list } ?: (list to list.groupBy { it.day }).also { eventsIndex = it }
        return index.second[day] ?: emptyList()
    }

    fun absencesOn(day: LocalDate): List<Absence> {
        val list = absences
        val index = absencesIndex?.takeIf { it.first === list } ?: (list to list.groupBy { it.date }).also { absencesIndex = it }
        return index.second[day] ?: emptyList()
    }

    fun calendarStatus(day: LocalDate): CalendarDay? {
        val list = calendarDays
        val index = calendarIndex?.takeIf { it.first === list } ?: (list to list.associateBy { it.date }).also { calendarIndex = it }
        return index.second[day]
    }

    /** Da giustificare: non quelle già giustificate online, in attesa che la scuola approvi. */
    val unjustifiedAbsences: List<Absence> get() = absences.filter { !it.isJustified && !it.isAwaitingApproval }

    /** Tutte le materie dell'anno, più quelle che compaiono solo nei voti. */
    fun allSubjectNames(): List<Pair<Long, String>> {
        val names = LinkedHashMap<Long, String>()
        for (s in subjects) if (s.id != 0L && s.name.isNotEmpty()) names[s.id] = s.name
        for (g in grades) if (!names.containsKey(g.subjectId)) names[g.subjectId] = g.subjectName
        return names.entries.map { it.key to it.value }.sortedWith { a, b -> com.bcw.classeviva.util.byName(a.second, b.second) }
    }

    /**
     * Nomi più corti per le materie che hanno ancora quello del registro: con le regole e, dove non bastano, con il
     * modello. `lessons`: anche le materie di queste lezioni (nell'introduzione l'elenco può non essere ancora arrivato).
     */
    suspend fun shortSubjectNames(lessons: List<Lesson> = emptyList()): Map<Long, String> {
        val known = subjects
        val ids = known.mapTo(HashSet()) { it.id }
        val list = known + lessons.mapNotNull { l -> l.subjectId?.takeIf(ids::add)?.let { Subject(it, l.subjectName, 0, emptyList()) } }
        return SubjectNames.proposals(list, smart.subjectNames(list.filter { it.name == it.registerName }))
    }

    /**
     * Cambia il nome di alcune materie (id → nome; vuoto = quello del registro), anche negli eventi dell'orario che lo
     * usavano.
     */
    fun renameSubjects(names: Map<Long, String>) {
        preferences.set("subjectProposalsHidden", true)
        val chosen = LinkedHashMap(preferences.subjectNames.names)
        val titles = HashMap<Long, Pair<Set<String>, String>>()
        for (s in subjects) {
            val name = names[s.id]?.trim()?.replace(Regex("\\s+"), " ")?.take(SubjectNames.MAX_LENGTH)?.ifEmpty { null } ?: if (s.id in names) s.registerName else continue
            if (name == s.name) continue
            if (name == s.registerName) chosen.remove(normalized(s.registerName)) else chosen[normalized(s.registerName)] = name
            titles[s.id] = setOf(normalized(s.name), normalized(s.registerName)) to name
        }
        if (titles.isEmpty()) return
        preferences.setSubjectNames(chosen)
        timetable.renameSubjects(titles)
    }

    // MARK: Collegamenti

    /**
     * `bcw://orario?giorno=AAAA-MM-GG` (con `&evento=<id>` il dettaglio dell'evento, solo con il giorno),
     * `bcw://dashboard?giorno=…`, `bcw://voti`, `bcw://tu`. `bcw://app` (tocco sulla notifica "Orario di
     * oggi" con "Apri BCW") apre BCW e basta, senza cambiare scheda. `bcw://modello` (notifica del download di
     * Gemma) apre Impostazioni › Funzioni intelligenti › Modello; dall'introduzione, che ha già la sua, solo BCW.
     */
    fun open(uri: android.net.Uri) {
        if (uri.scheme?.lowercase() != "bcw") return
        // `bcw://plus` (widget bloccati): la schermata di BCW+, anche senza account. Solo nella build del
        // Play Store: in quella GitHub non fa nulla.
        if (uri.host?.lowercase() == "plus") {
            PlusStore.presentPaywall()
            return
        }
        val day = uri.getQueryParameter("giorno")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val tab = when (uri.host?.lowercase()) {
            "orario" -> "timetable"
            "dashboard" -> "dashboard"
            "voti" -> "grades"
            "tu" -> "you"
            "modello" -> if (phase == Phase.signedOut) return else OpenedLink.MODEL
            else -> return
        }
        val event = if (tab == "timetable" && day != null) uri.getQueryParameter("evento")?.takeIf { it.isNotBlank() } else null
        openedLink = OpenedLink(tab, day, event)
    }

    /** File temporaneo per l'anteprima o la condivisione. */
    fun temporaryFile(name: String): File {
        val dir = File(appContext.cacheDir, "shared").apply { mkdirs() }
        return File(dir, name.replace('/', '-'))
    }
}

/**
 * Pagelle e documenti di un anno scolastico passato. Classeviva archivia gli anni passati su
 * `webYY.spaggiari.eu`: lì funzionano solo i documenti; il resto si consulta sul sito.
 */
class ArchiveModel(val startYear: Int, val owner: String) {
    enum class State { idle, loading, loaded, failed }

    var state by mutableStateOf(State.idle)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var documents by mutableStateOf<List<SchoolDocument>>(emptyList())
        private set
    var documentsError by mutableStateOf<String?>(null)
        private set
    private var client: ClassevivaClient? = null

    companion object {
        val previousStartYear: Int get() = Dates.schoolYear().startYear - 1
        val availableStartYears: List<Int> get() = (0..4).map { previousStartYear - it }
        fun title(startYear: Int) = "$startYear/${(startYear + 1).toString().takeLast(2)}"
        fun cacheNamespace(owner: String, startYear: Int) = "archive-$owner-$startYear"
        const val WEB_URL = "https://web.spaggiari.eu/home/app/default/login.php"
    }

    val title: String get() = title(startYear)

    suspend fun load(credentials: Credentials?, demo: Boolean) {
        if (state == State.loaded || state == State.loading) return
        if (credentials?.identity != null) {
            // Il sito degli anni passati vuole la password; un rinnovo mandato lì brucerebbe quello buono.
            fail("Per gli anni passati Classeviva chiede la password, che con SPID o CIE non c'è: le pagelle si aprono dal sito.")
            return
        }
        state = State.loading
        documentsError = null
        val transport: Transport = if (demo) DemoTransport(startYear - Dates.schoolYear().startYear) else HttpTransport(HttpTransport.archive(startYear))
        // Per l'archivio non si riusa subito l'ident: lo studente potrebbe avere un codice diverso.
        val c = ClassevivaClient(transport, cacheNamespace(owner, startYear), credentials?.copy(ident = null))
        client = c
        try {
            login(c, credentials?.ident)
        } catch (e: APIError) {
            fail(when {
                e is APIError.WrongCredentials -> "Classeviva non ha accettato le credenziali per l'archivio $title. Se hai cambiato password dopo la fine dell'anno, nell'archivio potrebbe valere ancora quella vecchia."
                e is APIError.Decoding -> "Per l'anno $title Classeviva non permette di scaricare le pagelle dall'app."
                e.isOffline -> "L'archivio $title non è raggiungibile."
                else -> e.message ?: "Errore sconosciuto."
            })
            return
        } catch (e: Exception) {
            fail(e.message ?: "Errore sconosciuto.")
            return
        }
        try {
            documents = c.fetch(::parseDocumentsResponse, "documents", method = "POST").value.documents
        } catch (e: Exception) {
            documentsError = e.message
        }
        state = State.loaded
    }

    private fun fail(message: String) {
        state = State.failed
        failure = message
    }

    /** Per gli account con più profili sceglie quello dell'account attivo; se l'accesso senza profilo fallisce, riprova con quello. */
    private suspend fun login(c: ClassevivaClient, mainIdent: String?) {
        try {
            c.login()
        } catch (e: APIError.NeedsProfileChoice) {
            val digits = mainIdent?.filter { it.isDigit() }
            val choice = e.choices.firstOrNull { it.ident == mainIdent }
                ?: e.choices.firstOrNull { !digits.isNullOrEmpty() && it.ident.filter { ch -> ch.isDigit() } == digits }
                ?: e.choices.firstOrNull() ?: throw APIError.NotAuthenticated
            c.credentials = c.credentials?.copy(ident = choice.ident)
            c.login()
        } catch (e: APIError.WrongCredentials) {
            if (mainIdent == null) throw e
            c.credentials = c.credentials?.copy(ident = mainIdent)
            c.login()
        }
    }

    suspend fun downloadDocument(document: SchoolDocument): DownloadedFile {
        val c = client ?: throw APIError.NotAuthenticated
        return c.download("documents/read/${document.documentHash}", method = "POST", suggestedName = "${document.title}.pdf")
    }
}
