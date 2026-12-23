package com.bcw.classeviva.data.smart.engine

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.parseJson
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Impostazioni › Debug › Modello (richiesta dell'utente, 4.2): le domande al modello, i parametri e ciò che vede si
 * cambiano da qui e restano salvati, come le altre prove, finché non si tolgono. Le ultime domande con la loro risposta
 * restano solo in memoria e solo se il menu di debug si vede: dentro ci sono i testi del registro.
 */
object SmartDebug {
    class Question(val id: Int, val time: LocalDateTime, val task: SmartTask?, val engine: String, val prompt: String, val answer: String?, val error: String?, val millis: Long)

    private const val TUNING = "debug.smartTuning"
    private const val MAX_QUESTIONS = 40

    private var store: SharedPreferences? = null
    private var state by mutableStateOf(SmartTuning())
    private val questions = mutableStateListOf<Question>()
    private var asked = 0

    /** Le ultime domande, dalla più recente. */
    val log: List<Question> get() = questions

    fun init(prefs: SharedPreferences) {
        store = prefs
        state = prefs.getString(TUNING, null)?.let { runCatching { decode(parseJson(it) as JsonObject) }.getOrNull() } ?: SmartTuning()
        questions.clear()
    }

    var tuning: SmartTuning
        get() = state
        set(value) {
            state = value
            store?.edit()?.apply { if (value.isDefault) remove(TUNING) else putString(TUNING, encode(value).toString()) }?.apply()
        }

    // Tornando al valore di serie la voce sparisce: `isDefault` dice se c'è ancora qualcosa di cambiato.
    private fun <K, V> Map<K, V>.changed(key: K, value: V, default: V) = if (value == default) this - key else this + (key to value)

    fun set(task: SmartTask, prompt: String) { tuning = tuning.copy(prompts = tuning.prompts.changed(task, prompt, task.prompt)) }
    fun setTokens(task: SmartTask, tokens: Int) { tuning = tuning.copy(tokens = tuning.tokens.changed(task, tokens, task.maxTokens)) }
    operator fun set(value: SmartValue, number: Int) { tuning = tuning.copy(values = tuning.values.changed(value, number.coerceIn(value.range), value.default)) }
    operator fun set(detail: SmartDetail, on: Boolean) { tuning = tuning.copy(details = tuning.details.changed(detail, on, detail.isDefault)) }
    operator fun set(task: SmartTask, on: Boolean) { tuning = tuning.copy(off = if (on) tuning.off - task else tuning.off + task) }

    /** Una domanda torna com'era: testo, risposta, dati e limiti. */
    fun restore(task: SmartTask) {
        tuning = SmartTuning(
            tuning.prompts - task, tuning.tokens - task, tuning.values.filterKeys { task !in it.tasks }, tuning.details.filterKeys { it.task != task }, tuning.off - task,
        )
    }

    fun isChanged(task: SmartTask) = with(tuning) { task in prompts || task in tokens || task in off || values.keys.any { task in it.tasks } || details.keys.any { it.task == task } }

    fun reset() { tuning = SmartTuning() }

    fun record(task: SmartTask?, engine: String, prompt: String, answer: String?, error: String?, millis: Long) {
        if (!DebugOverrides.menuVisible) return
        questions.add(0, Question(asked++, Dates.now(), task, engine, prompt, answer, error, millis))
        if (questions.size > MAX_QUESTIONS) questions.removeRange(MAX_QUESTIONS, questions.size)
    }

    fun clearLog() = questions.clear()

    // MARK: Salvataggio

    private fun <K : Enum<K>, V> Map<K, V>.json(value: (V) -> JsonPrimitive) = JsonObject(entries.associate { it.key.name to value(it.value) })

    internal fun encode(t: SmartTuning) = JsonObject(mapOf(
        "prompts" to t.prompts.json(::JsonPrimitive), "tokens" to t.tokens.json(::JsonPrimitive), "values" to t.values.json(::JsonPrimitive),
        "details" to t.details.json(::JsonPrimitive), "off" to JsonArray(t.off.map { JsonPrimitive(it.name) }),
    ))

    /** Ciò che una versione nuova di BCW non conosce più si salta. */
    internal fun decode(o: JsonObject): SmartTuning {
        fun <K : Enum<K>, V : Any> map(name: String, keys: List<K>, read: (JsonPrimitive) -> V?): Map<K, V> =
            (o[name] as? JsonObject).orEmpty().mapNotNull { (k, v) -> keys.firstOrNull { it.name == k }?.let { key -> (v as? JsonPrimitive)?.let(read)?.let { key to it } } }.toMap()
        return SmartTuning(
            map("prompts", SmartTask.entries) { it.content }, map("tokens", SmartTask.entries) { it.intOrNull }, map("values", SmartValue.entries) { it.intOrNull },
            map("details", SmartDetail.entries) { it.booleanOrNull }, (o["off"] as? JsonArray).orEmpty().mapNotNull { v -> SmartTask.entries.firstOrNull { it.name == (v as? JsonPrimitive)?.content } }.toSet(),
        )
    }
}
