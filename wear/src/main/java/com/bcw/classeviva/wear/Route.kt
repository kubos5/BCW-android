package com.bcw.classeviva.wear

import android.net.Uri
import com.bcw.classeviva.util.Dates
import java.time.LocalDate

/** Le schermate di BCW Companion, come percorsi della navigazione di Wear OS (si torna indietro scorrendo). */
object Route {
    const val HOME = "home"
    const val NOW = "now"
    const val TIMETABLE = "timetable"
    const val DATE = "date"
    const val AGENDA = "agenda"
    const val GRADES = "grades"
    const val NOTES = "notes"
    const val ABSENCES = "absences"
    const val CALENDAR = "calendar"
    const val ACCOUNTS = "accounts"
    const val SETTINGS = "settings"
    const val ACCENT = "accent"
    const val DEBUG = "debug"

    fun lesson(id: String, day: LocalDate) = "lesson/${Uri.encode(id)}/${Dates.dayKey(day)}"
    fun event(id: Long) = "event/$id"
    fun subjects(period: Int?) = "subjects/${period ?: 0}"
    fun period(position: Int) = "period/$position"
    fun subject(id: Long, period: Int?) = "subject/$id/${period ?: 0}"
    fun grade(id: Long) = "grade/$id"
    fun note(id: Long) = "note/$id"
    fun choice(key: String) = "choice/$key"
    fun login(kind: String) = "login/$kind"

    const val CLASSEVIVA = "classeviva"
    const val CLOUD = "bcw"

    private const val HOST = "companion"

    /** Collegamento a una schermata, per notifiche, riquadri e complicazioni. */
    fun link(route: String): String = "bcw://$HOST/$route"

    /** Le schermate a cui può portare un collegamento: le pagine principali, che si aprono sempre sopra la Home. */
    private val main = setOf(NOW, TIMETABLE, AGENDA, GRADES, NOTES, ABSENCES, CALENDAR, ACCOUNTS, SETTINGS)

    /** `null` se un collegamento non può portare a questa schermata (chiunque può mandarne uno all'app). */
    fun linkable(route: String): String? = route.takeIf { it in main }

    /**
     * La schermata di un collegamento: quelli dell'orologio (`bcw://companion/…`) e quelli dell'app per il
     * telefono (`bcw://orario`, `bcw://dashboard`, `bcw://voti`, `bcw://tu`). `null`: si apre solo l'app.
     */
    fun of(uri: Uri): String? {
        if (uri.scheme != "bcw") return null
        return when (uri.host) {
            HOST -> uri.path?.trim('/')?.let(::linkable)
            "orario" -> {
                val day = uri.getQueryParameter("giorno")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                val event = uri.getQueryParameter("evento")
                if (day != null && event != null) lesson(event, day) else TIMETABLE
            }
            "dashboard" -> AGENDA
            "voti" -> GRADES
            else -> null
        }
    }
}
