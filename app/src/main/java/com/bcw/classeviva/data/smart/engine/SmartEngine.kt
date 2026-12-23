package com.bcw.classeviva.data.smart.engine

import java.security.MessageDigest

/** Chi aiuta le regole di BCW (Impostazioni › Funzioni intelligenti › Motore). Vale solo per questo telefono. */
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
class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Il nome breve di un testo, per ritrovare ciò che un modello ne ha già detto. */
internal fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(9).joinToString("") { "%02x".format(it) }
