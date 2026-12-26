package com.bcw.classeviva.data.smart.engine

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DiskCache
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.News
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SecureStore
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.SyncCategory
import com.bcw.classeviva.data.smart.EventPhrase
import com.bcw.classeviva.data.smart.NoticeAction
import com.bcw.classeviva.data.smart.NoticeDate
import com.bcw.classeviva.data.smart.SearchDoc
import com.bcw.classeviva.data.smart.SearchIndex
import com.bcw.classeviva.data.smart.SmartAgenda
import com.bcw.classeviva.data.smart.SmartContext
import com.bcw.classeviva.data.smart.SmartQuery
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.TestTopic
import com.bcw.classeviva.data.smart.isActiveTest
import com.bcw.classeviva.data.smart.words
import com.bcw.classeviva.data.timetable.TimetableEvidence
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Come si cerca per significato con il motore scelto. */
enum class MeaningSearch {
    off,
    /** Mentre si scrive: tutto resta sul telefono. */
    automatic,
    /** Solo toccando un pulsante: le parole cercate vanno a un servizio. */
    onRequest,
}

/**
 * Il motore scelto dall'utente, al lavoro sui dati di BCW. Aggiunge soltanto: le regole funzionano sempre, e se
 * il modello non c'è, sbaglia formato o non risponde resta ciò che dicono loro. Ciò che il modello ha già letto si
 * salva nella cache dell'account e non si chiede due volte; con l'account BCW arriva anche ai dispositivi senza modello
 * (`SmartReadings`). Senza BCW+ vale "Solo regole".
 */
class SmartAssistant(context: Context, private val model: AppModel, private val defaults: SharedPreferences, private val secure: SecureStore) {
    private val context = context.applicationContext

    val nano by lazy { GeminiNano(this.context, model.scope, onReady = ::refresh) }
    val gemma by lazy { GemmaModel(this.context, onReady = ::refresh) }

    /** La scelta nelle Impostazioni; quella che vale davvero è `effective`. */
    var chosen by mutableStateOf(EngineKind.of(defaults.getString(KIND, null)))
        private set
    val effective: EngineKind get() = if (PlusStore.isUnlocked) chosen else EngineKind.rules

    /** Quale motore non ha risposto l'ultima volta e perché. */
    private var failure by mutableStateOf<Pair<String, String>?>(null)
    /** L'errore di un motore, per le Impostazioni: mentre Gemma si scarica può essere quello di Gemini Nano. */
    fun errorOf(engine: TextGenerator): String? = failure?.takeIf { it.first == engine.id }?.second
    /** Il motore dell'ultima domanda: mentre rispondeva la scelta può essere cambiata. */
    private var asked: String? = null
    /** Il risparmio energetico non è un errore: la pagina lo dice da sé. */
    private fun failed(e: EngineException) { if (e !is EnginePaused) failure = asked?.let { it to e.message.orEmpty() } }

    /** Voti su argomenti simili a quelli di una prova (id della prova → id dei voti), secondo il modello. */
    var similarGrades by mutableStateOf<Map<Long, Set<Long>>>(emptyMap())
        private set

    /** Come il modello racconta gli eventi che le regole non conoscono (id → frase), per il riassunto della giornata. */
    var phrases by mutableStateOf<Map<Long, EventPhrase>>(emptyMap())
        private set

    /** Un motore finto per le prove. */
    internal var testGenerator: TextGenerator? by mutableStateOf(null)

    /** Il modello scelto dove il telefono ne ha più di uno. */
    private var preferredModel by mutableStateOf(DeviceModel.of(defaults.getString(DEVICE_MODEL, null)))
    /** I modelli che questo telefono può usare. */
    val deviceModels: List<DeviceModel>
        get() = listOfNotNull(DeviceModel.nano.takeIf { nano.isSupported }, DeviceModel.gemma.takeIf { gemma.isSupported })
            // Uno in prova si può scegliere, ma non viene prima di Gemma.
            .let { if (nano.isPreview) it.reversed() else it }
    /** Quello da consigliare a chi sceglie (richiesta dell'utente): Gemini Nano dove c'è, altrimenti Gemma; `null` = il telefono non ne regge nessuno. */
    val recommended: DeviceModel? get() = deviceModels.firstOrNull()
    val deviceModel: DeviceModel? get() = preferredModel.takeIf { it in deviceModels } ?: deviceModels.firstOrNull()

    fun choose(model: DeviceModel) {
        preferredModel = model
        defaults.edit().putString(DEVICE_MODEL, model.name).apply()
        choose(EngineKind.device)
    }

    fun choose(kind: EngineKind) {
        if (kind == EngineKind.device) gemma.forgetFailures()
        chosen = kind
        defaults.edit().putString(KIND, kind.name).apply()
        failure = null
        refresh()
    }

    // MARK: Servizio dell'utente

    private val cloudState by lazy {
        mutableStateOf(CloudSettings(defaults.getString(ADDRESS, null).orEmpty(), defaults.getString(MODEL, null).orEmpty(), secure.get(KEY).orEmpty()))
    }
    val cloud: CloudSettings get() = cloudState.value

    /** L'utente ha accettato di mandare i testi a questo servizio; si chiede di nuovo cambiando indirizzo o se BCW comincia a mandare altro (`SENT`). */
    val hasConsent: Boolean get() = cloud.isComplete && consent == consentKey
    private val consentKey get() = "${cloud.host} $SENT"
    private var consent by mutableStateOf(defaults.getString(CONSENT, null))

    fun saveCloud(settings: CloudSettings) {
        val clean = CloudSettings(settings.address.trim(), settings.model.trim(), settings.key.trim())
        secure.put(KEY, clean.key.ifEmpty { null })
        defaults.edit().putString(ADDRESS, clean.address).putString(MODEL, clean.model).apply()
        cloudState.value = clean
        failure = null
    }

    fun acceptCloud() {
        consent = consentKey
        defaults.edit().putString(CONSENT, consent).apply()
        choose(EngineKind.cloud)
    }

    fun deleteCloud() {
        secure.put(KEY, null)
        defaults.edit().remove(ADDRESS).remove(MODEL).remove(CONSENT).apply()
        cloudState.value = CloudSettings("", "", "")
        consent = null
        if (chosen == EngineKind.cloud) choose(EngineKind.rules)
    }

    /** Una domanda di prova, per sapere se indirizzo, modello e chiave vanno bene. */
    suspend fun testCloud() {
        val answer = CloudModel(cloud).generate(SmartPrompts.classify(listOf("Verifica di storia sul Risorgimento")), 200)
        if (SmartPrompts.readClasses(answer, 1).isEmpty()) throw EngineException("Il servizio risponde, ma questo modello non segue le istruzioni: provane un altro.")
        failure = null
    }

    // MARK: Motore al lavoro

    /** Il motore scelto e pronto, anche se in pausa: ciò che ha già letto vale sempre. Per fargli domande c'è `generator()`. */
    private fun engine(): TextGenerator? = testGenerator ?: when (effective) {
        EngineKind.rules -> null
        // Finché quello scelto non è pronto può lavorare l'altro: anche lui è sul telefono.
        EngineKind.device -> deviceModels.sortedBy { it != deviceModel }.firstNotNullOfOrNull {
            when (it) {
                DeviceModel.nano -> nano.takeIf { n -> n.state == GeminiNano.State.ready }
                DeviceModel.gemma -> gemma.takeIf { g -> g.state == GemmaModel.State.Ready }
            }
        }
        EngineKind.cloud -> cloud.takeIf { hasConsent }?.let(::CloudModel)
    }

    /** Il motore a cui si possono fare domande adesso. */
    internal fun generator(): TextGenerator? = engine()?.takeUnless(::isPaused)

    private val tuning get() = SmartDebug.tuning
    /** Gli stessi due per una domanda, se non è spenta nel menu di debug. */
    private fun engine(task: SmartTask) = engine()?.takeIf { task !in tuning.off }
    private fun generator(task: SmartTask) = engine(task)?.takeUnless(::isPaused)

    // MARK: Risparmio energetico

    private val power = this.context.getSystemService(PowerManager::class.java)
    private var savesPower by mutableStateOf(power.isPowerSaveMode)
    private fun isPaused(engine: TextGenerator) = savesPower && !engine.isRemote

    /**
     * Con il risparmio energetico i modelli del telefono non lavorano (richiesta dell'utente): restano le regole e ciò che
     * è già stato letto. Le regole e il servizio online non c'entrano.
     */
    val isPaused: Boolean get() = engine()?.let(::isPaused) == true

    init {
        ContextCompat.registerReceiver(this.context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = powerChanged()
        }, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun powerChanged() {
        if (savesPower == power.isPowerSaveMode) return
        savesPower = !savesPower
        if (engine()?.isRemote != false) return
        if (savesPower && gemma.isLoaded) gemma.unloadSoon()
        // Finito il risparmio, il modello legge ciò che nel frattempo era rimasto indietro.
        refresh()
    }

    /** Una domanda al motore che lavora adesso (menu di debug). */
    suspend fun ask(task: SmartTask?, prompt: String, maxTokens: Int): String =
        ask(engine() ?: throw EngineException("Nessun modello al lavoro: sceglilo e aspetta che sia pronto."), task, prompt, maxTokens)

    private suspend fun ask(generator: TextGenerator, task: SmartTask, prompt: String) = ask(generator, task, prompt, tuning.maxTokens(task))

    /** Il menu di debug tiene le ultime domande con la risposta. */
    private suspend fun ask(generator: TextGenerator, task: SmartTask?, prompt: String, maxTokens: Int): String {
        val start = SystemClock.elapsedRealtime()
        fun record(answer: String?, error: String?) = SmartDebug.record(task, generator.id, prompt, answer, error, SystemClock.elapsedRealtime() - start)
        return try {
            answer(generator, prompt, maxTokens).also { record(it, null) }
        } catch (e: EngineException) {
            record(null, e.message)
            throw e
        }
    }

    /** Se il risparmio energetico comincia a metà, un modello del telefono si ferma subito. */
    private suspend fun answer(generator: TextGenerator, prompt: String, maxTokens: Int): String {
        asked = generator.id
        if (generator.isRemote) return generator.generate(prompt, maxTokens)
        if (isPaused(generator)) throw EnginePaused()
        return coroutineScope {
            val watch = launch { snapshotFlow { isPaused(generator) }.first { it }; throw EnginePaused() }
            generator.generate(prompt, maxTokens).also { watch.cancel() }
        }
    }

    /** Dimentica ciò che il motore di adesso ha già letto e gli chiede tutto di nuovo (menu di debug). */
    suspend fun askAgain() {
        val cache = model.client?.cache ?: return
        generator()?.let { g -> for (task in SmartTask.entries) cache.store("{}", answersPath(task, g.id)) }
        related.clear()
        refresh()
    }

    /** C'è un modello che scrive: può proporre i nomi delle materie e ricavare l'orario. */
    val canWrite: Boolean get() = generator() != null
    /** C'è un modello, anche in pausa: ciò che ha già risposto si può usare. */
    val hasAnswers: Boolean get() = engine() != null

    val meaningSearch: MeaningSearch
        get() = when {
            !model.preferences.smartSearch -> MeaningSearch.off
            generator(SmartTask.search)?.isRemote == true -> MeaningSearch.onRequest
            generator(SmartTask.search) != null -> MeaningSearch.automatic
            else -> MeaningSearch.off
        }

    private var job: Job? = null

    /** Rilegge con il modello ciò su cui le regole non bastano. Si chiama quando cambiano i dati o il motore. */
    fun refresh() {
        job?.cancel()
        job = model.scope.launch {
            try {
                if (effective == EngineKind.device && testGenerator == null) nano.check()
                readAgenda()
                describeEvents()
                findSimilarGrades()
                failure = null
            } catch (e: EngineException) {
                failed(e)
            }
        }
    }

    /** Altro account: i risultati di prima non valgono più. */
    fun reset() {
        job?.cancel()
        model.smartGuesses = emptyMap()
        similarGrades = emptyMap()
        phrases = emptyMap()
        related.clear()
    }

    /** Android non lascia lavorare Gemini Nano in secondo piano, e Gemma consumerebbe batteria e memoria senza che nessuno guardi. */
    private fun canWork(): Boolean {
        if (isPaused) return false
        if (testGenerator != null) return true
        val state = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }

    // MARK: Agenda

    private fun answersPath(task: SmartTask, engine: String) = "smart/${task.cache}/$engine${tuning.mark(task)}"

    private suspend fun answers(cache: DiskCache, path: String): MutableMap<String, String> {
        val saved = cache.load(path)?.let { runCatching { parseJson(it) as? JsonObject }.getOrNull() } ?: return LinkedHashMap()
        return saved.keys.associateWithTo(LinkedHashMap()) { saved.str(it).orEmpty() }
    }

    private suspend fun save(cache: DiskCache, path: String, answers: Map<String, String>) =
        // Solo le più recenti: quelle degli eventi passati non servono più.
        cache.store(JsonObject(answers.entries.toList().takeLast(400).associate { it.key to JsonPrimitive(it.value) }).toString(), path)

    /** Le risposte di un account abbinato viaggiano tra i dispositivi, se la voce di "Da sincronizzare" è accesa. */
    val shares: Boolean get() = model.isActiveLinked && !model.isDemo && model.preferences.syncs(SyncCategory.smart)
    /** Le risposte degli altri dispositivi: valgono dove il modello di questo non c'è o non ha ancora risposto. */
    private fun shared(kind: ReadingKind): Map<Long, SmartReading> = if (shares) model.preferences.smartReadings.of(kind) else emptyMap()

    /**
     * Manda agli altri dispositivi le risposte appena avute (`fresh`) e quelle che non hanno. Una diversa già
     * condivisa resta: due dispositivi con due modelli si correggerebbero a vicenda per sempre.
     */
    private fun share(task: SmartTask, kind: ReadingKind, own: Map<Long, SmartReading>, fresh: Set<Long>) {
        // Le prove del menu di debug restano qui.
        if (!shares || tuning.mark(task).isNotEmpty()) return
        val readings = model.preferences.smartReadings
        val news = own.filter { (id, r) -> id in fresh || readings.of(kind)[id]?.text != r.text }
        if (news.isNotEmpty()) model.preferences.set(SmartReadings.KEY, readings.plus(kind, news, Dates.today()))
    }

    private fun guess(kinds: Map<Long, AgendaKind>) {
        if (model.smartGuesses == kinds) return
        model.smartGuesses = kinds
        // Una verifica riconosciuta adesso vuole il suo promemoria.
        model.remindersChanged()
    }

    private suspend fun readAgenda() {
        val session = model.client ?: return
        val generator = engine(SmartTask.events)
        val shared = shared(ReadingKind.events)
        if (!model.preferences.smartEvents || (generator == null && shared.isEmpty())) return guess(emptyMap())
        val today = Dates.today()
        val events = model.registerAgenda.filter { !it.day.isBefore(today.minusDays(tuning[SmartValue.pastDays].toLong())) }
        val context = SmartContext(today, model.subjects, corrections = model.preferences.eventCorrections, lessons = { model.lessonsByDay.values.flatten() })
        val uncertain = withContext(Dispatchers.Default) { SmartAgenda.uncertain(events, context) }.sortedBy { it.first.day }
        fun key(e: AgendaEvent) = "${e.id}:${fingerprint(e.notes)}"
        val path = generator?.let { answersPath(SmartTask.events, it.id) }
        val answers = if (path == null) HashMap() else answers(session.cache, path)
        fun own(e: AgendaEvent) = AgendaKind.entries.firstOrNull { it.name == answers[key(e)] }
        fun apply() {
            if (model.client !== session) return
            guess(uncertain.mapNotNull { (e, doubtful) ->
                val kind = own(e) ?: shared[e.id]?.takeIf { it.text == fingerprint(e.notes) }?.let { SmartReadings.kind(it.answer) } ?: return@mapNotNull null
                // Un avviso che non nomina una prova può essere solo un compito: una verifica deve essere scritta.
                if (doubtful || kind == AgendaKind.homework) e.id to kind else null
            }.toMap())
        }
        apply()
        if (generator == null || path == null) return News.markFirstGuesses(model, defaults)
        val asked = uncertain.map { it.first }.take(tuning[SmartValue.maxEvents])
        val missing = asked.filter { key(it) !in answers }
        if (canWork()) for (batch in missing.chunked(tuning[SmartValue.batch])) {
            val kinds = SmartPrompts.readClasses(ask(generator, SmartTask.events, SmartPrompts.classify(batch.map { SmartPrompts.event(it, generator.isRemote) })), batch.size)
            // Anche "non lo so" si ricorda, altrimenti si chiederebbe a ogni aggiornamento.
            for ((i, e) in batch.withIndex()) answers[key(e)] = kinds[i]?.name ?: UNKNOWN
            save(session.cache, path, answers)
            apply()
        }
        if (model.client !== session) return
        News.markFirstGuesses(model, defaults)
        share(SmartTask.events, ReadingKind.events, asked.mapNotNull { e -> own(e)?.let { e.id to SmartReading(fingerprint(e.notes), e.day, SmartReadings.letter(it)) } }.toMap(), missing.mapTo(HashSet()) { it.id })
    }

    /** Gli eventi dei prossimi giorni che le regole non sanno raccontare ("Autore in biblioteca, Aula Magna"). */
    private suspend fun describeEvents() {
        val session = model.client ?: return
        val generator = engine(SmartTask.phrases).takeIf { model.preferences.smartSummary } ?: run { phrases = emptyMap(); return }
        val today = Dates.today()
        val events = model.agenda.filter {
            it.kind == AgendaKind.event && it.notice == null && it.smart?.change == null && !it.day.isBefore(today) && !it.day.isAfter(today.plusDays(tuning[SmartValue.phraseDays].toLong())) &&
                it.notes.isNotBlank() && EventPhrase.of(it.notes) == null
        }.sortedBy { it.day }.take(tuning[SmartValue.maxPhrases])
        fun key(e: AgendaEvent) = "${e.id}:${fingerprint(e.notes)}"
        val path = answersPath(SmartTask.phrases, generator.id)
        val answers = answers(session.cache, path)
        fun apply() {
            if (model.client === session) phrases = events.mapNotNull { e -> answers[key(e)]?.let { EventPhrase.checked(it, e.notes) }?.let { e.id to it } }.toMap()
        }
        apply()
        val missing = events.filter { key(it) !in answers }
        if (missing.isEmpty() || !canWork()) return
        for (batch in missing.chunked(tuning[SmartValue.batch])) {
            val said = SmartPrompts.readPhrases(ask(generator, SmartTask.phrases, SmartPrompts.phrases(batch.map { it.notes })), batch.map { it.notes })
            for ((i, e) in batch.withIndex()) answers[key(e)] = said[i].orEmpty()
            save(session.cache, path, answers)
            apply()
        }
    }

    // MARK: Materie e orario

    /**
     * Nomi più corti per le materie che le regole non sanno accorciare (id → nome). Li decide l'utente: qui si
     * propongono soltanto.
     */
    suspend fun subjectNames(subjects: List<Subject>): Map<Long, String> {
        val session = model.client ?: return emptyMap()
        val generator = engine(SmartTask.subjects) ?: return emptyMap()
        val long = subjects.filter { SubjectNames.short(it.registerName) == it.registerName && it.registerName.length >= LONG_NAME }.take(20)
        if (long.isEmpty()) return emptyMap()
        val names = long.map { it.registerName }
        val path = answersPath(SmartTask.subjects, generator.id)
        val key = fingerprint(names.joinToString("\n"))
        return try {
            val answers = answers(session.cache, path)
            val answer = answers[key] ?: ask(generator, SmartTask.subjects, SmartPrompts.subjectNames(names)).also { answers[key] = it.take(1500); save(session.cache, path, answers) }
            SmartPrompts.readSubjectNames(answer, names).mapKeys { long[it.key].id }
        } catch (e: EngineException) {
            failed(e)
            emptyMap()
        }
    }

    /** L'orario ricavato dal modello, un giorno per volta: giorno e ora → materie. Dove non risponde decide l'algoritmo. */
    suspend fun timetable(lessons: List<Lesson>): Map<Pair<Int, Int>, List<String>> {
        val generator = generator(SmartTask.timetable) ?: return emptyMap()
        val evidence = withContext(Dispatchers.Default) { TimetableEvidence(lessons) }
        return try {
            evidence.weekdays.flatMap { evidence.choices(it, ask(generator, SmartTask.timetable, evidence.prompt(it))).entries }.associate { it.key to it.value }
        } catch (e: EngineException) {
            failed(e)
            emptyMap()
        }
    }

    // MARK: Circolari

    /**
     * Le frasi di una circolare con una data su cui le regole non sanno che dire, per posizione. Al modello vanno
     * solo quelle frasi e il titolo; giorno, importo e testo restano quelli della circolare.
     */
    suspend fun readNoticeDates(notice: Notice, doubts: List<NoticeDate>): Map<Int, NoticeAction> {
        val session = model.client ?: return emptyMap()
        val text = fingerprint(doubts.joinToString("\n") { it.quote })
        val shared = shared(ReadingKind.notices)[notice.id]?.takeIf { it.text == text }?.let { SmartReadings.actions(it.answer, doubts.size) }.orEmpty()
        val generator = engine(SmartTask.notices) ?: return shared
        val path = answersPath(SmartTask.notices, generator.id)
        val key = "${notice.id}:$text"
        return try {
            val answers = answers(session.cache, path)
            val saved = answers[key]
            val answer = saved ?: ask(generator, SmartTask.notices, SmartPrompts.noticeDates(notice.title, doubts.map { it.quote })).also { answers[key] = it.take(200); save(session.cache, path, answers) }
            SmartPrompts.readNoticeDates(answer, doubts.size).also { actions ->
                val reading = SmartReading(text, doubts.maxOf { it.to ?: it.day }, SmartReadings.letters(actions, doubts.size))
                if (model.client === session) share(SmartTask.notices, ReadingKind.notices, mapOf(notice.id to reading), if (saved == null) setOf(notice.id) else emptySet())
            }
        } catch (e: EngineException) {
            failed(e)
            shared
        }
    }

    // MARK: Voti su argomenti simili

    /**
     * Quali voti già presi riguardano argomenti vicini alle prossime prove. Al modello vanno gli argomenti, mai i voti.
     */
    private suspend fun findSimilarGrades() {
        val session = model.client ?: return
        val generator = engine(SmartTask.similar)
        val shared = shared(ReadingKind.similar)
        if (generator == null && shared.isEmpty()) { similarGrades = emptyMap(); return }
        val today = Dates.today()
        val tests = model.agenda.filter { it.isActiveTest && !it.day.isBefore(today) && !it.day.isAfter(today.plusDays(tuning[SmartValue.testDays].toLong())) && it.subjectId != null }.sortedBy { it.day }.take(tuning[SmartValue.maxTests])
        val found = HashMap<Long, Set<Long>>()
        for (test in tests) shared[test.id]?.takeIf { it.text == fingerprint(test.notes) }?.let { found[test.id] = it.ids }
        similarGrades = found.toMap()
        if (generator == null) return
        val path = answersPath(SmartTask.similar, generator.id)
        val answers = answers(session.cache, path)
        val own = HashMap<Long, SmartReading>()
        val fresh = HashSet<Long>()
        for (test in tests) {
            val topic = TestTopic.of(test.notes) ?: continue
            val past = pastTopics(test)
            if (past.size < 2) continue
            val key = "${test.id}:${fingerprint(topic + past.joinToString { "${it.first} ${it.second}" })}"
            val answer = answers[key] ?: run {
                if (!canWork()) return@run null
                val numbers = SmartPrompts.readNumbers(ask(generator, SmartTask.similar, SmartPrompts.similar(topic, test.subjectName.orEmpty(), past.map { it.second })), past.size)
                numbers.joinToString(" ") { past[it].first.toString() }.also { answers[key] = it; save(session.cache, path, answers); fresh += test.id }
            } ?: continue
            if (model.client !== session) return
            val reading = SmartReading(fingerprint(test.notes), test.day, answer)
            own[test.id] = reading
            found[test.id] = reading.ids
            similarGrades = found.toMap()
        }
        share(SmartTask.similar, ReadingKind.similar, own, fresh)
    }

    /** Gli argomenti delle prove già fatte nella materia di una verifica, con l'id del voto. */
    internal fun pastTopics(test: AgendaEvent): List<Pair<Long, String>> =
        model.grades.filter { it.subjectId == test.subjectId && !it.canceled && it.value != null && it.date.isBefore(test.day) }
            .mapNotNull { g -> (g.notes ?: g.skillDescription)?.takeIf { TestTopic.isSearchable(it) }?.let { g.id to it } }.take(tuning[SmartValue.maxTopics])

    // MARK: Ricerca

    /** Le parole suggerite per le ultime ricerche. */
    private val related = HashMap<String, List<String>>()

    /**
     * Le cose che parlano di ciò che si cerca, anche con altre parole: le suggerisce il modello. Va insieme alla ricerca
     * per parole, non al suo posto.
     */
    fun related(query: SmartQuery, index: SearchIndex): Flow<List<SearchDoc>> = flow {
        val text = query.meaning
        if (text.isEmpty() || query.phrase != null) return@flow emit(emptyList())
        val generator = generator(SmartTask.search) ?: return@flow emit(emptyList())
        val key = text + tuning.mark(SmartTask.search)
        val words = related[key] ?: SmartPrompts.readRelated(ask(generator, SmartTask.search, SmartPrompts.related(text)), text).also { related[key] = it }
        emit(withContext(Dispatchers.Default) { distinct(index.byAnyWord(query, words, MAX_RESULTS * 4)) })
    }

    /** Lo stesso argomento scritto in dieci lezioni vale un risultato: il primo. */
    private fun distinct(docs: List<SearchDoc>) = docs.distinctBy { it.kind to words(it.content) }.take(MAX_RESULTS)

    private companion object {
        const val KIND = "smartEngine"
        const val DEVICE_MODEL = "smartDeviceModel"
        const val ADDRESS = "smartCloudAddress"
        const val MODEL = "smartCloudModel"
        const val CONSENT = "smartCloudConsent"
        /** Cresce quando cambia l'elenco di ciò che esce dal telefono (`CloudSetup`). 2: materie e orario. */
        const val SENT = 2
        /** Nel `SecureStore`: non finisce nelle preferenze, nella sincronizzazione né nella diagnostica. */
        const val KEY = "smart.cloudKey"
        const val UNKNOWN = "unknown"
        /** Da quante lettere il nome di una materia è troppo lungo. */
        const val LONG_NAME = 16
        const val MAX_RESULTS = 6
    }
}
