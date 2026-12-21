package com.bcw.classeviva.data.companion

import com.bcw.classeviva.data.obj
import com.bcw.classeviva.util.child
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Impostazioni con la data dell'ultima modifica di ogni chiave (millisecondi, 0 = mai cambiata): unendo i due
 * lati vince la più recente. Come `SettingsLedger` di iOS 4.2.
 */
data class SettingsLedger(val values: Map<String, JsonElement> = emptyMap(), val stamps: Map<String, Long> = emptyMap()) {
    /** Segna con `at` le chiavi diverse da quelle salvate (lo stesso oggetto se non è cambiato nulla). */
    fun refreshed(current: Map<String, JsonElement>, at: Long): SettingsLedger {
        val changed = current.filter { (key, value) -> values[key] != value }
        if (changed.isEmpty()) return this
        return SettingsLedger(values + changed, stamps + changed.mapValues { at })
    }

    /** L'unione con l'altro lato e i valori presi da lì. */
    data class Merge(val ledger: SettingsLedger, val taken: Map<String, JsonElement>)

    /** Prende dall'altro lato le chiavi modificate più di recente (a parità, con `remoteWinsTies`). */
    fun merged(remote: SettingsLedger, remoteWinsTies: Boolean): Merge {
        val nextValues = values.toMutableMap()
        val nextStamps = stamps.toMutableMap()
        val taken = LinkedHashMap<String, JsonElement>()
        for ((key, value) in remote.values) {
            val theirs = remote.stamps[key] ?: 0L
            val ours = stamps[key] ?: 0L
            if (!(key !in values || theirs > ours || (remoteWinsTies && theirs == ours))) continue
            if (values[key] != value) taken[key] = value
            nextValues[key] = value
            nextStamps[key] = theirs
        }
        return Merge(SettingsLedger(nextValues, nextStamps), taken)
    }

    fun filtered(include: (String) -> Boolean) = SettingsLedger(values.filterKeys(include), stamps.filterKeys(include))

    fun set(key: String, value: JsonElement, at: Long) = SettingsLedger(values + (key to value), stamps + (key to at))

    fun toJson(): JsonObject = obj("values" to JsonObject(values), "stamps" to JsonObject(stamps.mapValues { JsonPrimitive(it.value) }))

    companion object {
        fun from(o: JsonObject?): SettingsLedger? {
            val values = o.child("values") ?: return null
            val stamps = o.child("stamps")?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.longOrNull?.let { key to it } }?.toMap()
            return SettingsLedger(values.toMap(), stamps ?: emptyMap())
        }
    }
}
