package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.smart.NoticeAction
import java.time.LocalDate
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Le risposte che si condividono. I nomi e il formato valgono anche per iOS e web (`AGENTS.md`, 3.4). */
enum class ReadingKind(internal val limit: Int) {
    /** Che cos'è un avviso dell'agenda (id dell'evento): una lettera, V verifica, C compito, E altro. */
    events(300),
    /** I voti su argomenti vicini a quelli di una prova (id dell'evento): gli id dei voti, separati da spazi. */
    similar(100),
    /** Che cosa chiedono le frasi in dubbio di una comunicazione (`pubId`): una lettera per frase, P C I E o "-". */
    notices(100),
}

/** Una risposta: l'impronta (`fingerprint`) del testo letto, il giorno di cui parla e che cosa ha risposto il modello. */
data class SmartReading(val text: String, val day: LocalDate, val answer: String) {
    /** I voti indicati (`ReadingKind.similar`). */
    val ids: Set<Long> get() = answer.split(' ').mapNotNull { it.toLongOrNull() }.toSet()
}

/**
 * Ciò che un modello ha capito, per i dispositivi che un modello non ce l'hanno: viaggia con l'account BCW nella chiave
 * `smartReadings` (richiesta dell'utente). Ci sono solo lettere e id, mai i testi del registro: per questo le frasi del
 * riassunto, scritte con le parole degli avvisi, restano dove sono nate. Se il docente cambia il testo l'impronta non
 * torna più e la risposta non vale. Ciò che non si riconosce (una versione più nuova) si conserva com'è.
 */
class SmartReadings(private val json: JsonObject = JsonObject(emptyMap())) {
    private val parsed = HashMap<ReadingKind, Map<Long, SmartReading>>()

    fun of(kind: ReadingKind): Map<Long, SmartReading> = parsed.getOrPut(kind) {
        (json[kind.name] as? JsonObject).orEmpty().entries.mapNotNull { (id, value) -> (id.toLongOrNull() ?: return@mapNotNull null) to (parse(value) ?: return@mapNotNull null) }.toMap()
    }

    /** Con altre risposte e senza quelle vecchie: il documento delle impostazioni sul server ha un limite. */
    fun plus(kind: ReadingKind, readings: Map<Long, SmartReading>, today: LocalDate): JsonObject {
        val lists = ReadingKind.entries.associateWith { if (it == kind) of(it) + readings else of(it) }.mapValues { (k, list) ->
            list.entries.filter { !it.value.day.isBefore(today.minusDays(KEPT_DAYS)) }.sortedBy { it.value.day }.takeLast(k.limit)
        }
        return JsonObject(json + lists.filterValues { it.isNotEmpty() }.entries.associate { (k, list) ->
            k.name to JsonObject(list.associate { (id, r) -> id.toString() to JsonPrimitive("${r.text}|${r.day}|${r.answer}") })
        })
    }

    companion object {
        const val KEY = "smartReadings"
        /** Quanti giorni dopo il suo una risposta serve ancora. */
        private const val KEPT_DAYS = 30L

        private fun parse(value: JsonElement): SmartReading? {
            val parts = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.split('|', limit = 3)?.takeIf { it.size == 3 } ?: return null
            return SmartReading(parts[0], runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: return null, parts[2])
        }

        fun isValid(value: JsonElement): Boolean = value is JsonObject && value.values.all { it is JsonObject } && value.toString().length <= 64_000

        /**
         * Due dispositivi possono aver risposto nello stesso momento: l'unione è risposta per risposta, non sull'intera
         * chiave. Vale ciò che è cambiato qui dall'ultima sincronizzazione (`base`), il resto è quello del server.
         */
        fun merge(base: JsonElement?, local: JsonElement?, remote: JsonElement?): JsonObject {
            fun list(from: JsonElement?, kind: String) = ((from as? JsonObject)?.get(kind) as? JsonObject).orEmpty()
            val kinds = (remote as? JsonObject)?.keys.orEmpty() + (local as? JsonObject)?.keys.orEmpty()
            return JsonObject(kinds.associateWith { kind ->
                val before = list(base, kind)
                val here = list(local, kind)
                val there = list(remote, kind)
                JsonObject(there.filter { (id, value) -> id in here || before[id] != value } + here.filter { (id, value) -> before[id] != value })
            })
        }

        // MARK: Lettere

        fun letter(kind: AgendaKind): String = SmartPrompts.eventLetters.entries.first { it.value == kind }.key
        fun kind(letter: String): AgendaKind? = SmartPrompts.eventLetters[letter]

        fun letters(actions: Map<Int, NoticeAction>, count: Int): String =
            (0 until count).joinToString("") { i -> SmartPrompts.noticeLetters.entries.firstOrNull { it.value == actions[i] }?.key ?: "-" }

        /** Per posizione; niente se le frasi non sono tante quante quelle lette dal modello. */
        fun actions(letters: String, count: Int): Map<Int, NoticeAction> =
            if (letters.length != count) emptyMap() else letters.withIndex().mapNotNull { (i, l) -> SmartPrompts.noticeLetters[l.toString()]?.let { i to it } }.toMap()
    }
}
