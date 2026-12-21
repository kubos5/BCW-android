package com.bcw.classeviva.data.companion

import com.bcw.classeviva.data.BCWSession
import com.bcw.classeviva.data.Credentials
import com.bcw.classeviva.data.SavedAccount
import com.bcw.classeviva.data.obj
import com.bcw.classeviva.data.parseSession
import com.bcw.classeviva.data.savedAccountFrom
import com.bcw.classeviva.data.toJson
import com.bcw.classeviva.util.arr
import com.bcw.classeviva.util.bool
import com.bcw.classeviva.util.child
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.list
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest

/** I due lati del collegamento: BCW sul telefono e BCW Companion sull'orologio. */
enum class CompanionSide {
    phone, watch;

    val other: CompanionSide get() = if (this == phone) watch else phone
}

/** L'orario di un account salvato sul dispositivo. */
class CompanionTimetable(val profile: String, val stamp: Long, val data: JsonElement) {
    fun toJson(): JsonObject = obj("profile" to profile, "stamp" to stamp, "data" to data)

    companion object {
        fun from(o: JsonObject): CompanionTimetable? {
            val data = o["data"] as? JsonObject ?: return null
            return CompanionTimetable(o.str("profile") ?: return null, o.int("stamp") ?: 0, data)
        }

        /**
         * Il profilo Classeviva, uguale sui due dispositivi (gli id degli account non lo sono): nome utente e
         * codice. Passa come impronta, perché il nome dei documenti condivisi non deve dire di chi sono.
         */
        fun profileKey(credentials: Credentials): String {
            val text = credentials.username.trim().lowercase() + "|" + (credentials.ident ?: "").uppercase()
            return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
        }
    }
}

/** Gli account inviati all'orologio ("Accedi con il telefono"). Passano solo come messaggio, mai come documento. */
class CompanionAccounts(val local: List<SavedAccount>, val cloud: BCWSession?, val cloudAccounts: List<SavedAccount>, val active: Credentials?) {
    val isEmpty: Boolean get() = local.isEmpty() && cloud == null

    fun toJson(): JsonObject = obj(
        "local" to JsonArray(local.map { it.toJson() }), "cloud" to cloud?.toJson(),
        "cloudAccounts" to JsonArray(cloudAccounts.map { it.toJson() }),
        "active" to active?.let { obj("username" to it.username, "ident" to it.ident) },
    )

    companion object {
        fun from(o: JsonObject): CompanionAccounts = CompanionAccounts(
            o.list("local", ::savedAccountFrom), parseSession(o.child("cloud")), o.list("cloudAccounts", ::savedAccountFrom),
            o.child("active")?.let { a -> a.str("username")?.let { Credentials(it, "", a.str("ident")) } },
        )
    }
}

/** Un messaggio tra telefono e orologio, in JSON (`CompanionPayload` di iOS 4.2). */
class CompanionPayload(
    /** Impostazioni condivise. */
    val shared: SettingsLedger? = null,
    /** Impostazioni di BCW Companion. */
    val watch: SettingsLedger? = null,
    /** Dal telefono: BCW+ è sbloccata. */
    val plusUnlocked: Boolean? = null,
    /** Dal telefono: quando ha controllato le novità e di che tipo. */
    val newsCheckedAt: Long? = null,
    val newsKinds: List<String>? = null,
    val timetables: List<CompanionTimetable>? = null,
    val accounts: CompanionAccounts? = null,
    /** Dall'orologio: `accounts` = chiede gli account. */
    val request: String? = null,
    val declined: Boolean = false,
    /** Menu di debug (build GitHub). */
    val debug: CompanionDebugMessage? = null,
) {
    fun toBytes(): ByteArray = obj(
        "shared" to shared?.toJson(), "watch" to watch?.toJson(), "plusUnlocked" to plusUnlocked,
        "newsCheckedAt" to newsCheckedAt, "newsKinds" to newsKinds?.let { kinds -> JsonArray(kinds.map { JsonPrimitive(it) }) },
        "timetables" to timetables?.let { list -> JsonArray(list.map { it.toJson() }) },
        "accounts" to accounts?.toJson(), "request" to request, "declined" to declined.takeIf { it }, "debug" to debug?.toJson(),
    ).toString().toByteArray()

    companion object {
        const val REQUEST_ACCOUNTS = "accounts"

        fun from(bytes: ByteArray): CompanionPayload? {
            val o = parseJson(bytes.toString(Charsets.UTF_8)) as? JsonObject ?: return null
            return CompanionPayload(
                shared = SettingsLedger.from(o.child("shared")), watch = SettingsLedger.from(o.child("watch")),
                plusUnlocked = if (o["plusUnlocked"] is JsonPrimitive && o.str("plusUnlocked") != null) o.bool("plusUnlocked") else null,
                newsCheckedAt = o.int("newsCheckedAt"),
                newsKinds = o["newsKinds"].arr?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                timetables = o["timetables"].arr?.mapNotNull { item -> (item as? JsonObject)?.let(CompanionTimetable::from) },
                accounts = o.child("accounts")?.let(CompanionAccounts::from),
                request = o.str("request"), declined = o.bool("declined"), debug = o.child("debug")?.let(CompanionDebugMessage::from),
            )
        }
    }
}
