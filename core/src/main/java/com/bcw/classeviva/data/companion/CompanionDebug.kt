package com.bcw.classeviva.data.companion

import com.bcw.classeviva.data.obj
import com.bcw.classeviva.util.bool
import com.bcw.classeviva.util.child
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.str
import kotlinx.serialization.json.JsonObject

/** Cosa mostra la pagina Adesso dell'orologio: l'evento vero o uno finto, per provarla a qualsiasi ora. */
enum class NowScene(val title: String) {
    automatic("Orario vero"),
    lesson("Lezione"),
    longName("Nome lungo e verifica"),
    long("Più di un'ora"),
    ending("Ultimo minuto"),
    pause("Intervallo"),
    empty("Nessun evento");

    companion object {
        fun of(value: String?): NowScene = entries.firstOrNull { it.name == value } ?: automatic
    }
}

/**
 * Le prove attive su BCW Companion (`DebugOverrides` dell'orologio) come le vede e le cambia il telefono.
 * `plus` e `network` sono i nomi degli stati di `DebugOverrides`, che c'è solo nella build GitHub.
 */
data class CompanionDebugState(
    /** `null`: il telefono non sa ancora com'è, quindi l'orologio la lascia com'è. */
    val menuVisible: Boolean? = null,
    val plus: String = "automatic",
    val scene: NowScene = NowScene.automatic,
    val network: String = "normal",
    val widgetNowLesson: Boolean = false,
    /** Ora simulata (minuto del giorno), `null` con l'ora vera. */
    val clockMinute: Int? = null,
) {
    fun toJson(): JsonObject = obj(
        "menuVisible" to menuVisible, "plus" to plus, "scene" to scene.name, "network" to network,
        "widgetNowLesson" to widgetNowLesson, "clockMinute" to clockMinute,
    )

    companion object {
        fun from(o: JsonObject) = CompanionDebugState(
            menuVisible = o.str("menuVisible")?.let { o.bool("menuVisible") }, plus = o.str("plus") ?: "automatic",
            scene = NowScene.of(o.str("scene")), network = o.str("network") ?: "normal",
            widgetNowLesson = o.bool("widgetNowLesson"), clockMinute = o.int("clockMinute")?.toInt(),
        )
    }
}

/** Un messaggio di debug tra telefono e orologio (`CompanionPayload.debug`). */
data class CompanionDebugMessage(
    val action: Action,
    val sentAt: Long? = null,
    val state: CompanionDebugState? = null,
    val report: String? = null,
    /** Tipo della notifica di prova (`NewsKind`; `null`: promemoria). */
    val news: String? = null,
) {
    enum class Action {
        /** Prova del collegamento: l'altro dispositivo risponde con `pong` e la stessa `sentAt`. */
        ping, pong,

        /** L'orologio risponde con `status`: prove attive e diagnostica. */
        requestStatus, status,

        /** L'orologio prende le prove di `state`. */
        apply,
        refresh, reloadWidgets, testNotification, startDemo,
    }

    fun toJson(): JsonObject = obj("action" to action.name, "sentAt" to sentAt, "state" to state?.toJson(), "report" to report, "news" to news)

    companion object {
        fun from(o: JsonObject): CompanionDebugMessage? {
            val action = Action.entries.firstOrNull { it.name == o.str("action") } ?: return null
            return CompanionDebugMessage(action, o.int("sentAt"), o.child("state")?.let(CompanionDebugState::from), o.str("report"), o.str("news"))
        }
    }
}
