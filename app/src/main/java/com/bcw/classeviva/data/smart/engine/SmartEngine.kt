package com.bcw.classeviva.data.smart.engine

/** Chi aiuta le regole di BCW (Impostazioni › Funzioni intelligenti › Motore). Vale solo per questo telefono. */
enum class EngineKind(val title: String) {
    rules("Solo regole"), device("Sul telefono"), cloud("Servizio con la tua chiave");

    companion object {
        fun of(name: String?): EngineKind = entries.firstOrNull { it.name == name } ?: rules
    }
}

/** Un modello che scrive: Gemini Nano o il servizio dell'utente. */
interface TextGenerator {
    /** Distingue le risposte salvate di un modello da quelle di un altro. */
    val id: String
    /** Il testo esce dal telefono: serve il consenso, e una ricerca si manda solo toccando il suo pulsante. */
    val isRemote: Boolean
    suspend fun generate(prompt: String, maxTokens: Int): String
}

/** Un modello che trasforma i testi in numeri: due testi che parlano della stessa cosa hanno numeri vicini. */
interface TextEmbedder {
    val id: String
    /** Un vettore di lunghezza 1 per ogni testo, già preparato con `EmbeddingTask`. */
    suspend fun embed(texts: List<String>): List<FloatArray>
}

/** Il modello non ha risposto; il messaggio è per l'utente. */
class EngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Come EmbeddingGemma vuole i testi, secondo a cosa servono. */
object EmbeddingTask {
    fun query(text: String) = "task: search result | query: $text"
    fun document(text: String) = "title: none | text: $text"
    fun classification(text: String) = "task: classification | query: $text"
}
