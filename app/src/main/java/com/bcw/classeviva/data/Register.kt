package com.bcw.classeviva.data

import java.time.LocalDate

/** I registri elettronici che BCW sa leggere. Il nome (`name`) finisce negli account salvati: non va cambiato. */
enum class Register(
    val title: String,
    /** Chi lo fa, per riconoscerlo nell'elenco. */
    val owner: String,
    val website: String,
    /** Ciò che il registro ha oltre a voti, agenda, assenze e lezioni: il resto non si mostra. */
    val features: Set<RegisterFeature>,
    /** Con cosa si entra: il testo del campo. */
    val usernameLabel: String = "Nome utente",
    /** Il codice della scuola, nei registri che lo chiedono per entrare con la password. */
    val schoolLabel: String? = null,
) {
    classeviva("Classeviva", "Gruppo Spaggiari", "https://web.spaggiari.eu", RegisterFeature.entries.toSet(), "Codice utente o email"),
    didup("didUP", "Argo Software", "https://www.portaleargo.it", setOf(RegisterFeature.notices, RegisterFeature.notes), schoolLabel = "Codice della scuola"),
    nuvola("Nuvola", "Madisoft", "https://nuvola.madisoft.it", setOf(RegisterFeature.notices, RegisterFeature.notes)),
    axios("Axios", "Axios Italia", "https://registrofamiglie.axioscloud.it", setOf(RegisterFeature.notices, RegisterFeature.notes), "Codice utente o email", "Codice fiscale della scuola");

    fun has(feature: RegisterFeature) = feature in features

    /** Ancora da provare con molti account veri: accanto al nome c'è "beta". */
    val isBeta: Boolean get() = this != classeviva

    companion object {
        /** `null` con un registro che questa versione di BCW non conosce. */
        fun of(name: String?): Register? = if (name == null) classeviva else entries.firstOrNull { it.name == name }
    }
}

enum class RegisterFeature {
    notices, notes, calendar, didactics, documents, schoolbooks,
    /** Le pagelle degli anni passati. */
    archives,
    /** Le giustificazioni online degli account genitore. */
    justifications,
    /** Gli account si abbinano a un account BCW (BCW-api verifica e conserva solo quelli di Classeviva). */
    cloud,
}

data class FetchResult<T>(val value: T, val fromCache: Boolean)

/** Dati che si leggono dal registro (senza rete, l'ultima copia) o dall'ultima copia salvata, per l'avvio. */
class Reading<T>(val load: suspend () -> FetchResult<T>, val cached: suspend () -> T?)

/** Un materiale dei docenti aperto: un file, un collegamento o un testo. */
sealed class DidacticItem {
    data class Link(val url: String) : DidacticItem()
    data class Text(val text: String) : DidacticItem()
    data class File(val file: DownloadedFile) : DidacticItem()
}

/**
 * Un account su un registro elettronico. `AppModel` conosce solo questo: come si entra, i percorsi e i
 * formati stanno nel client di ogni registro, che dà i modelli di `Models.kt`. Le letture che un registro
 * non ha sono `null` (vedi [Register.features]). Gli errori sono sempre [APIError].
 */
interface RegisterClient {
    val register: Register
    val cache: DiskCache
    var credentials: Credentials?
    /** Il registro ha dato una sessione nuova: le credenziali vanno salvate, le vecchie possono non valere più. */
    var onCredentialsRenewed: ((Credentials) -> Unit)?

    /** Accede. Con più profili (genitori) lancia `NeedsProfileChoice`: si riprova con l'`ident` scelto. */
    suspend fun login(): LoginResponse
    /** Accede solo se la sessione manca o sta per scadere. */
    suspend fun ensureSession()
    /** Riusa la sessione di un altro client dello stesso registro (quello che ha verificato le credenziali). */
    fun adoptSession(other: RegisterClient)
    fun signOut()

    val card: Reading<Card?>
    val periods: Reading<List<Period>>
    val subjects: Reading<List<Subject>>
    val grades: Reading<List<Grade>>
    val absences: Reading<List<Absence>>
    /** Compiti, verifiche ed eventi dell'anno scolastico. */
    val agenda: Reading<List<AgendaEvent>>
    fun lessons(from: LocalDate, to: LocalDate): Reading<List<Lesson>>
    /** Compiti che il registro tiene separati dall'agenda: una fonte in più, senza errori se manca. */
    val homework: Reading<List<Homework>>? get() = null
    val notices: Reading<List<Notice>>? get() = null
    val notes: Reading<List<Note>>? get() = null
    val calendar: Reading<List<CalendarDay>>? get() = null
    val didactics: Reading<List<DidacticTeacher>>? get() = null
    val documents: Reading<Documents>? get() = null
    val schoolbooks: Reading<List<SchoolbookCourse>>? get() = null

    /** Apre una comunicazione, segnandola come letta sul registro; con gli altri parametri aderisce, firma o risponde. */
    suspend fun openNotice(notice: Notice, join: Boolean? = null, sign: Boolean? = null, text: String? = null): NoticeDetail = throw unsupported()
    suspend fun downloadAttachment(notice: Notice, attachment: NoticeAttachment): DownloadedFile = throw unsupported()
    /** Segna una nota come letta e ne dà il testo completo, se c'è. */
    suspend fun readNote(note: Note): String? = throw unsupported()
    suspend fun openDidacticContent(content: DidacticContent): DidacticItem = throw unsupported()
    suspend fun downloadDocument(document: SchoolDocument): DownloadedFile = throw unsupported()
    suspend fun justificationConfig(): JustificationConfig = throw unsupported()
    suspend fun justify(request: JustificationRequest) { throw unsupported() }

    private fun unsupported() = APIError.Unavailable("${register.title} non lo permette.")
}
