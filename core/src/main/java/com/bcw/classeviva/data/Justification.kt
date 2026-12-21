package com.bcw.classeviva.data

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.bool
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.list
import com.bcw.classeviva.util.sentenceCased
import com.bcw.classeviva.util.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// MARK: - Giustificazioni online ("libretto web")
//
// Un genitore può giustificare assenze, ritardi e uscite anche online, se la scuola l'ha attivato
// (come `Justification.swift` di iOS 4.1, richiesta dell'utente). Percorsi e campi sono quelli del sito
// di Classeviva (documentati da open-viva/endpoints e da BetterViva): la configurazione in
// `absences/librettowebconf`, l'invio con una POST JSON su `absences/librettoweb`. Lo stato arriva con le
// assenze: `webJustifStatus` 1 = in attesa che la scuola approvi, -1 = respinta. Non provato con un
// account genitore vero: solo con la demo.

/** Un motivo tra quelli della scuola. */
data class JustificationCausal(val code: String, val title: String)

/** Una voce di "Altre informazioni" (caselle da spuntare). */
data class JustificationInfo(val id: Int, val title: String)

/** Configurazione della scuola per le giustificazioni online. */
data class JustificationConfig(
    val absences: Boolean,
    val lates: Boolean,
    val exits: Boolean,
    /** Giorni dopo i quali un evento non si giustifica più (99 = nessun limite). */
    val absenceDays: Int?,
    val lateDays: Int?,
    val exitDays: Int?,
    /** Durata massima di un'assenza da giustificare in una volta. */
    val maxPeriodDays: Int,
    val causals: List<JustificationCausal>,
    val otherInfo: List<JustificationInfo>,
) {
    /** L'evento si può giustificare online: il suo tipo è attivo e non è passato troppo tempo. */
    fun allows(event: Absence, today: LocalDate = Dates.today()): Boolean {
        if (event.isJustified || event.isAwaitingApproval || causals.isEmpty()) return false
        val (enabled, limit) = when (event.kind) {
            AbsenceKind.absence -> absences to absenceDays
            AbsenceKind.late, AbsenceKind.shortLate -> lates to lateDays
            AbsenceKind.earlyExit -> exits to exitDays
        }
        if (!enabled) return false
        if (limit == null || limit >= 99) return true
        return ChronoUnit.DAYS.between(event.date, today) <= limit
    }
}

fun parseJustificationConfig(json: JsonElement?): JustificationConfig? {
    val c = json as? JsonObject ?: return null
    return JustificationConfig(
        absences = c.bool("enableJustA"),
        lates = c.bool("enableJustR"),
        exits = c.bool("enableJustU"),
        absenceDays = c.int("numDaysStopA")?.toInt(),
        lateDays = c.int("numDaysStopR")?.toInt(),
        exitDays = c.int("numDaysStopU")?.toInt(),
        maxPeriodDays = maxOf(1, (c.int("maxPeriodDays") ?: 15L).toInt()),
        causals = c.list("causals") { o ->
            val code = o.str("code") ?: o.str("usercode") ?: ""
            val title = o.str("longdesc") ?: o.str("desc") ?: o.str("shortdesc") ?: o.str("description") ?: code
            JustificationCausal(code, title.sentenceCased())
        }.filter { it.code.isNotEmpty() },
        otherInfo = c.list("otherInfo") { o ->
            JustificationInfo((o.int("id") ?: -1L).toInt(), o.str("desc") ?: o.str("description") ?: o.str("label") ?: "")
        }.filter { it.id >= 0 && it.title.isNotEmpty() },
    )
}

/** Giustificazione da inviare (`absences/librettoweb`). I campi vuoti non si mandano. */
data class JustificationRequest(
    /** 0 = assenza, 1 = ritardo, 2 = uscita. */
    val evtType: Int,
    val causalCode: String,
    /** "AAAA-MM-GG"; per ritardi e uscite inizio e fine sono lo stesso giorno. */
    val dateStart: String,
    val dateEnd: String,
    /** "HH:MM", solo per ritardi e uscite. */
    val time: String?,
    val reason: String,
    /** Chi accompagna, solo per le uscite. */
    val pickup: String?,
    /** Ora di lezione dell'evento, se c'è. */
    val hPos: Int?,
    val otherInfo: List<Int>,
) {
    fun toJson(): JsonObject = JsonObject(buildMap {
        put("evtType", JsonPrimitive(evtType))
        put("causalCode", JsonPrimitive(causalCode))
        put("dateStart", JsonPrimitive(dateStart))
        put("dateEnd", JsonPrimitive(dateEnd))
        time?.let { put("time", JsonPrimitive(it)) }
        put("reason", JsonPrimitive(reason))
        pickup?.let { put("pickup", JsonPrimitive(it)) }
        hPos?.let { put("hPos", JsonPrimitive(it)) }
        put("otherInfo", JsonArray(otherInfo.map { JsonObject(mapOf("id" to JsonPrimitive(it))) }))
    })
}

/** Giustificata online, in attesa che la scuola approvi. */
val Absence.isAwaitingApproval: Boolean get() = !isJustified && webStatus == 1

/** Giustificazione respinta dalla scuola (si può rimandare). */
val Absence.isRejected: Boolean get() = !isJustified && webStatus == -1

/** Tipo per le giustificazioni online: 0 = assenza, 1 = ritardo, 2 = uscita. */
val Absence.justificationType: Int
    get() = when (kind) {
        AbsenceKind.absence -> 0
        AbsenceKind.late, AbsenceKind.shortLate -> 1
        AbsenceKind.earlyExit -> 2
    }
