package com.bcw.classeviva.data.smart.engine

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.DiskCache
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SecureStore
import com.bcw.classeviva.data.Subject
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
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
 * salva nella cache dell'account e non si chiede due volte. Senza BCW+ vale "Solo regole".
 */
class SmartAssistant(context: Context, private val model: AppModel, private val defaults: SharedPreferences, private val secure: SecureStore) {
    private val context = context.applicationContext

    val nano by lazy { GeminiNano(this.context) }
    val embedding by lazy { EmbeddingModel(this.context, onReady = ::refresh) }

    /** La scelta nelle Impostazioni; quella che vale davvero è `effective`. */
    var chosen by mutableStateOf(EngineKind.of(defaults.getString(KIND, null)))
        private set
    val effective: EngineKind get() = if (PlusStore.isUnlocked) chosen else EngineKind.rules

    /** Perché il motore non ha risposto l'ultima volta, per le Impostazioni. */
    var lastError by mutableStateOf<String?>(null)
        private set
    /** Voti su argomenti simili a quelli di una prova (id della prova → id dei voti), secondo il modello. */
    var similarGrades by mutableStateOf<Map<Long, Set<Long>>>(emptyMap())
        private set

    /** Come il modello racconta gli eventi che le regole non conoscono (id → frase), per il riassunto della giornata. */
    var phrases by mutableStateOf<Map<Long, EventPhrase>>(emptyMap())
        private set

    /** Motori finti per le prove. */
    internal var testGenerator: TextGenerator? by mutableStateOf(null)
    internal var testEmbedder: TextEmbedder? by mutableStateOf(null)

    fun choose(kind: EngineKind) {
        chosen = kind
        defaults.edit().putString(KIND, kind.name).apply()
        lastError = null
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
        lastError = null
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
        lastError = null
    }

    // MARK: Motore al lavoro

    private fun generator(): TextGenerator? = testGenerator ?: when (effective) {
        EngineKind.rules -> null
        EngineKind.device -> nano.takeIf { it.state == GeminiNano.State.ready }
        EngineKind.cloud -> cloud.takeIf { hasConsent }?.let(::CloudModel)
    }

    private fun embedder(): TextEmbedder? = testEmbedder ?: embedding.takeIf { effective == EngineKind.device && nano.state != GeminiNano.State.ready && it.state == EmbeddingModel.State.Ready }

    /** C'è un modello che scrive: può proporre i nomi delle materie e ricavare l'orario. */
    val canWrite: Boolean get() = generator() != null

    val meaningSearch: MeaningSearch
        get() = when {
            !model.preferences.smartSearch -> MeaningSearch.off
            generator()?.isRemote == true -> MeaningSearch.onRequest
            generator() != null || embedder() != null -> MeaningSearch.automatic
            else -> MeaningSearch.off
        }

    private var job: Job? = null

    /** Rilegge con il modello ciò su cui le regole non bastano. Si chiama quando cambiano i dati o il motore. */
    fun refresh() {
        job?.cancel()
        job = model.scope.launch {
            try {
                if (effective == EngineKind.device && testGenerator == null && testEmbedder == null) nano.check()
                readAgenda()
                describeEvents()
                findSimilarGrades()
                lastError = null
            } catch (e: EngineException) {
                lastError = e.message
            }
        }
    }

    /** Altro account: i risultati di prima non valgono più. */
    fun reset() {
        job?.cancel()
        model.smartGuesses = emptyMap()
        similarGrades = emptyMap()
        phrases = emptyMap()
        vectors = null
        related.clear()
    }

    /** Android non lascia lavorare Gemini Nano in secondo piano, e il modello scaricato consumerebbe batteria senza che nessuno guardi. */
    private fun canWork(): Boolean {
        if (testGenerator != null || testEmbedder != null) return true
        val state = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
    }

    // MARK: Agenda

    private fun answersPath(kind: String, engine: String) = "smart/$kind/$engine"

    private suspend fun answers(cache: DiskCache, path: String): MutableMap<String, String> {
        val saved = cache.load(path)?.let { runCatching { parseJson(it) as? JsonObject }.getOrNull() } ?: return LinkedHashMap()
        return saved.keys.associateWithTo(LinkedHashMap()) { saved.str(it).orEmpty() }
    }

    private suspend fun save(cache: DiskCache, path: String, answers: Map<String, String>) =
        // Solo le più recenti: quelle degli eventi passati non servono più.
        cache.store(JsonObject(answers.entries.toList().takeLast(400).associate { it.key to JsonPrimitive(it.value) }).toString(), path)

    private suspend fun readAgenda() {
        val session = model.client ?: return
        val generator = generator()
        val embedder = if (generator == null) embedder() else null
        val engine = generator?.id ?: embedder?.id
        if (engine == null || !model.preferences.smartEvents) {
            model.smartGuesses = emptyMap()
            return
        }
        val today = Dates.today()
        val events = model.registerAgenda.filter { !it.day.isBefore(today.minusDays(14)) }
        val context = SmartContext(today, model.subjects, corrections = model.preferences.eventCorrections, lessons = { model.lessonsByDay.values.flatten() })
        val uncertain = withContext(Dispatchers.Default) { SmartAgenda.uncertain(events, context) }
            // Il modello di significato distingue bene una verifica nominata a metà, non un avviso qualsiasi.
            .filter { (_, doubtful) -> doubtful || generator != null }.sortedBy { it.first.day }.take(MAX_EVENTS)
        fun key(e: AgendaEvent) = "${e.id}:${Vectors.key(e.notes)}"
        val path = answersPath("events.2", engine)
        val answers = answers(session.cache, path)
        fun apply() {
            if (model.client !== session) return
            model.smartGuesses = uncertain.mapNotNull { (e, doubtful) ->
                val kind = AgendaKind.entries.firstOrNull { it.name == answers[key(e)] } ?: return@mapNotNull null
                // Un avviso che non nomina una prova può essere solo un compito: una verifica deve essere scritta.
                if (doubtful || kind == AgendaKind.homework) e.id to kind else null
            }.toMap()
        }
        apply()
        val missing = uncertain.map { it.first }.filter { key(it) !in answers }
        if (missing.isEmpty() || !canWork()) return
        for (batch in missing.chunked(SmartPrompts.BATCH)) {
            val kinds = generator?.let { SmartPrompts.readClasses(it.generate(SmartPrompts.classify(batch.map(AgendaEvent::notes)), 400), batch.size) } ?: classify(embedder!!, batch)
            // Anche "non lo so" si ricorda, altrimenti si chiederebbe a ogni aggiornamento.
            for ((i, e) in batch.withIndex()) answers[key(e)] = kinds[i]?.name ?: UNKNOWN
            save(session.cache, path, answers)
            apply()
        }
    }

    /** Gli eventi dei prossimi giorni che le regole non sanno raccontare ("Autore in biblioteca, Aula Magna"). */
    private suspend fun describeEvents() {
        val session = model.client ?: return
        val generator = generator().takeIf { model.preferences.smartSummary } ?: run { phrases = emptyMap(); return }
        val today = Dates.today()
        val events = model.agenda.filter {
            it.kind == AgendaKind.event && it.notice == null && it.smart?.change == null && !it.day.isBefore(today) && !it.day.isAfter(today.plusDays(14)) &&
                it.notes.isNotBlank() && EventPhrase.of(it.notes) == null
        }.sortedBy { it.day }.take(MAX_PHRASES)
        fun key(e: AgendaEvent) = "${e.id}:${Vectors.key(e.notes)}"
        val path = answersPath("phrases", generator.id)
        val answers = answers(session.cache, path)
        fun apply() {
            if (model.client === session) phrases = events.mapNotNull { e -> answers[key(e)]?.let { EventPhrase.checked(it, e.notes) }?.let { e.id to it } }.toMap()
        }
        apply()
        val missing = events.filter { key(it) !in answers }
        if (missing.isEmpty() || !canWork()) return
        for (batch in missing.chunked(SmartPrompts.BATCH)) {
            val said = SmartPrompts.readPhrases(generator.generate(SmartPrompts.phrases(batch.map { it.notes }), 400), batch.map { it.notes })
            for ((i, e) in batch.withIndex()) answers[key(e)] = said[i].orEmpty()
            save(session.cache, path, answers)
            apply()
        }
    }

    private var examples: Pair<String, List<Pair<AgendaKind, FloatArray>>>? = null

    private suspend fun classify(embedder: TextEmbedder, events: List<AgendaEvent>): Map<Int, AgendaKind> {
        val reference = examples?.takeIf { it.first == embedder.id }?.second
            ?: Vectors.examples.map { it.first }.zip(embedder.embed(Vectors.examples.map { EmbeddingTask.classification(it.second) })).also { examples = embedder.id to it }
        return embedder.embed(events.map { EmbeddingTask.classification(it.notes) }).map { Vectors.classify(it, reference) }.withIndex().filter { it.value.second >= Vectors.SURE }.associate { it.index to it.value.first }
    }

    // MARK: Materie e orario

    /**
     * Nomi più corti per le materie che le regole non sanno accorciare (id → nome). Li decide l'utente: qui si
     * propongono soltanto.
     */
    suspend fun subjectNames(subjects: List<Subject>): Map<Long, String> {
        val session = model.client ?: return emptyMap()
        val generator = generator() ?: return emptyMap()
        val long = subjects.filter { SubjectNames.short(it.registerName) == it.registerName && it.registerName.length >= LONG_NAME }.take(20)
        if (long.isEmpty()) return emptyMap()
        val names = long.map { it.registerName }
        val path = answersPath("subjects", generator.id)
        val key = Vectors.key(names.joinToString("\n"))
        return try {
            val answers = answers(session.cache, path)
            val answer = answers[key] ?: generator.generate(SmartPrompts.subjectNames(names), 250).also { answers[key] = it.take(1500); save(session.cache, path, answers) }
            SmartPrompts.readSubjectNames(answer, names).mapKeys { long[it.key].id }
        } catch (e: EngineException) {
            lastError = e.message
            emptyMap()
        }
    }

    /** L'orario ricavato dal modello, un giorno per volta: giorno e ora → materie. Dove non risponde decide l'algoritmo. */
    suspend fun timetable(lessons: List<Lesson>): Map<Pair<Int, Int>, List<String>> {
        val generator = generator() ?: return emptyMap()
        val evidence = withContext(Dispatchers.Default) { TimetableEvidence(lessons) }
        return try {
            evidence.weekdays.flatMap { evidence.choices(it, generator.generate(evidence.prompt(it), 120)).entries }.associate { it.key to it.value }
        } catch (e: EngineException) {
            lastError = e.message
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
        val generator = generator() ?: return emptyMap()
        val path = answersPath("notices", generator.id)
        val key = "${notice.id}:${Vectors.key(doubts.joinToString("\n") { it.quote })}"
        return try {
            val answers = answers(session.cache, path)
            val answer = answers[key] ?: generator.generate(SmartPrompts.noticeDates(notice.title, doubts.map { it.quote }), 200).also { answers[key] = it.take(200); save(session.cache, path, answers) }
            SmartPrompts.readNoticeDates(answer, doubts.size)
        } catch (e: EngineException) {
            lastError = e.message
            emptyMap()
        }
    }

    // MARK: Voti su argomenti simili

    /**
     * Quali voti già presi riguardano argomenti vicini alle prossime prove. Solo con un modello che scrive: quello di
     * significato su argomenti di due parole sbaglia una volta su tre. Al modello vanno gli argomenti, mai i voti.
     */
    private suspend fun findSimilarGrades() {
        val session = model.client ?: return
        val generator = generator() ?: run { similarGrades = emptyMap(); return }
        val today = Dates.today()
        val tests = model.agenda.filter { it.isActiveTest && !it.day.isBefore(today) && !it.day.isAfter(today.plusDays(21)) && it.subjectId != null }.sortedBy { it.day }.take(MAX_TESTS)
        val path = answersPath("similar", generator.id)
        val answers = answers(session.cache, path)
        val found = HashMap<Long, Set<Long>>()
        for (test in tests) {
            val topic = TestTopic.of(test.notes) ?: continue
            val past = model.grades.filter { it.subjectId == test.subjectId && !it.canceled && it.value != null && it.date.isBefore(test.day) }
                .mapNotNull { g -> (g.notes ?: g.skillDescription)?.takeIf { TestTopic.isSearchable(it) }?.let { g.id to it } }.take(20)
            if (past.size < 2) continue
            val key = "${test.id}:${Vectors.key(topic + past.joinToString { "${it.first} ${it.second}" })}"
            val saved = answers[key]
            val ids = if (saved != null) saved.split(' ').mapNotNull { it.toLongOrNull() }.toSet() else {
                if (!canWork()) continue
                SmartPrompts.readNumbers(generator.generate(SmartPrompts.similar(topic, test.subjectName.orEmpty(), past.map { it.second }), 60), past.size).map { past[it].first }.toSet()
                    .also { answers[key] = it.joinToString(" "); save(session.cache, path, answers) }
            }
            found[test.id] = ids
            if (model.client === session) similarGrades = found.toMap()
        }
        if (model.client === session) similarGrades = found
    }

    // MARK: Ricerca

    /** Quanto manca alla preparazione del registro per la ricerca per significato (da 0 a 1), solo la prima volta. */
    var indexing by mutableStateOf<Float?>(null)
        private set

    /** I vettori già calcolati per l'account aperto (nome del testo → vettore). */
    private var vectors: Pair<DiskCache, HashMap<String, FloatArray>>? = null
    /** Le parole suggerite per le ultime ricerche. */
    private val related = HashMap<String, List<String>>()

    /**
     * Le cose che parlano di ciò che si cerca, anche con altre parole. Va insieme alla ricerca per parole, non al suo
     * posto. Con il modello scaricato la prima volta l'anno si legge a pezzi e i risultati migliorano man mano.
     */
    fun related(query: SmartQuery, index: SearchIndex): Flow<List<SearchDoc>> = flow {
        val text = query.meaning
        if (text.isEmpty() || query.phrase != null) return@flow emit(emptyList())
        generator()?.let { generator ->
            val words = related[text] ?: SmartPrompts.readRelated(generator.generate(SmartPrompts.related(text), 120), text).also { related[text] = it }
            return@flow emit(withContext(Dispatchers.Default) { distinct(index.byAnyWord(query, words, MAX_RESULTS * 4)) })
        }
        val embedder = embedder() ?: return@flow emit(emptyList())
        val session = model.client ?: return@flow
        val docs = index.meaningful(query).sortedByDescending { it.day }
        val known = vectors(session.cache, embedder.id)
        val question = embedder.embed(listOf(EmbeddingTask.query(text)))[0]
        suspend fun ranked(): List<SearchDoc> = withContext(Dispatchers.Default) {
            val ready = docs.mapNotNull { d -> known[d.vectorKey]?.let { d to it } }
            distinct(Vectors.relevant(FloatArray(ready.size) { Vectors.dot(question, ready[it].second) }, MAX_RESULTS * 4).map { ready[it].first })
        }
        val missing = docs.distinctBy { it.vectorKey }.filter { it.vectorKey !in known }
        if (missing.size < docs.size) emit(ranked())
        if (missing.isEmpty()) return@flow
        try {
            var done = 0
            for (batch in missing.chunked(16)) {
                indexing = done.toFloat() / missing.size
                currentCoroutineContext().ensureActive()
                for ((d, v) in batch.zip(embedder.embed(batch.map { EmbeddingTask.document(it.content) }))) known[d.vectorKey] = v
                done += batch.size
                if (done % 160 == 0) emit(ranked())
            }
        } finally {
            indexing = null
            // Anche a metà: se si cambia ricerca il lavoro fatto resta.
            model.scope.launch { saveVectors(session.cache, embedder.id, HashMap(known)) }
        }
        emit(ranked())
    }

    /** Lo stesso argomento scritto in dieci lezioni vale un risultato: il primo. */
    private fun distinct(docs: List<SearchDoc>) = docs.distinctBy { it.kind to words(it.content) }.take(MAX_RESULTS)

    private val SearchDoc.vectorKey: String get() = Vectors.key(content)

    private suspend fun vectors(cache: DiskCache, engine: String): HashMap<String, FloatArray> {
        vectors?.takeIf { it.first.namespace == cache.namespace }?.let { return it.second }
        val saved = cache.load("smart/vectors/$engine")
        val map = withContext(Dispatchers.Default) {
            HashMap<String, FloatArray>().apply {
                saved?.lineSequence()?.forEach { line ->
                    val at = line.indexOf(' ')
                    if (at > 0) runCatching { put(line.substring(0, at), Vectors.unpacked(Base64.decode(line.substring(at + 1), Base64.NO_WRAP))) }
                }
            }
        }
        vectors = cache to map
        return map
    }

    private suspend fun saveVectors(cache: DiskCache, engine: String, map: Map<String, FloatArray>) {
        val text = withContext(Dispatchers.Default) { map.entries.joinToString("\n") { "${it.key} ${Base64.encodeToString(Vectors.packed(it.value), Base64.NO_WRAP)}" } }
        cache.store(text, "smart/vectors/$engine")
    }

    private companion object {
        const val KIND = "smartEngine"
        const val ADDRESS = "smartCloudAddress"
        const val MODEL = "smartCloudModel"
        const val CONSENT = "smartCloudConsent"
        /** Cresce quando cambia l'elenco di ciò che esce dal telefono (`CloudSetup`). 2: materie e orario. */
        const val SENT = 2
        /** Nel `SecureStore`: non finisce nelle preferenze, nella sincronizzazione né nella diagnostica. */
        const val KEY = "smart.cloudKey"
        const val UNKNOWN = "unknown"
        const val MAX_EVENTS = 40
        const val MAX_TESTS = 6
        const val MAX_PHRASES = 24
        /** Da quante lettere il nome di una materia è troppo lungo. */
        const val LONG_NAME = 16
        const val MAX_RESULTS = 6
    }
}
