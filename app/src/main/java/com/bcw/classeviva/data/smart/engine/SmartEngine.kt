package com.bcw.classeviva.data.smart.engine

/** Chi aiuta le regole di BCW (Impostazioni › Funzioni intelligenti › Modello). Vale solo per questo telefono. */
enum class EngineKind(val title: String) {
    rules("Solo regole"), device("Sul telefono"), cloud("Servizio con la tua chiave");

    companion object {
        fun of(name: String?): EngineKind = entries.firstOrNull { it.name == name } ?: rules
    }
}

/** I modelli che lavorano sul telefono. Dove ci sono tutti e due sceglie l'utente (richiesta sua). */
enum class DeviceModel(val title: String) {
    nano("Gemini Nano"), gemma("Gemma 4");

    companion object {
        fun of(name: String?): DeviceModel = entries.firstOrNull { it.name == name } ?: nano
    }
}

/** Un modello che scrive: Gemini Nano, Gemma o il servizio dell'utente. */
interface TextGenerator {
    /** Distingue le risposte salvate di un modello da quelle di un altro. */
    val id: String
    /** Il testo esce dal telefono: serve il consenso, e una ricerca si manda solo toccando il suo pulsante. */
    val isRemote: Boolean
    suspend fun generate(prompt: String, maxTokens: Int): String
}

/** Il modello non ha risposto; il messaggio è per l'utente. */
open class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Il telefono è in risparmio energetico: il suo modello non lavora finché non finisce. */
class EnginePaused : EngineException("Il telefono è in risparmio energetico: il modello è in pausa.")

/**
 * Il nome breve di un testo, per ritrovare ciò che un modello ne ha già detto: FNV-1a a 64 bit del testo in UTF-8, in
 * esadecimale senza zeri davanti. Viaggia in `smartReadings`, quindi iOS e web devono calcolarlo allo stesso modo.
 */
internal fun fingerprint(text: String): String {
    var hash = -0x340d631b7bdddcdbL
    for (byte in text.toByteArray()) hash = (hash xor (byte.toLong() and 0xff)) * 0x100000001b3L
    return java.lang.Long.toHexString(hash)
}
