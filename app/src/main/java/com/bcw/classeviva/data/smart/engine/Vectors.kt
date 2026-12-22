package com.bcw.classeviva.data.smart.engine

import com.bcw.classeviva.data.AgendaKind
import java.security.MessageDigest
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** I conti sui vettori del modello di significato, senza niente che dipenda dal modello. */
object Vectors {
    /** EmbeddingGemma funziona anche con i soli primi numeri: 256 bastano e occupano un terzo. */
    const val SIZE = 256

    /** I primi `SIZE` numeri, riportati a lunghezza 1. */
    fun shortened(vector: FloatArray): FloatArray {
        val v = if (vector.size > SIZE) vector.copyOf(SIZE) else vector
        val length = sqrt(v.fold(0f) { sum, x -> sum + x * x })
        return if (length == 0f) v else FloatArray(v.size) { v[it] / length }
    }

    fun dot(a: FloatArray, b: FloatArray): Float {
        var sum = 0f
        for (i in 0 until minOf(a.size, b.size)) sum += a[i] * b[i]
        return sum
    }

    /** Un byte per numero: quanto basta per confrontare, e i testi di un anno stanno in meno di un megabyte. */
    fun packed(vector: FloatArray): ByteArray {
        val top = vector.maxOfOrNull { kotlin.math.abs(it) }?.takeIf { it > 0f } ?: 1f
        return ByteArray(vector.size) { (vector[it] / top * 127).roundToInt().coerceIn(-127, 127).toByte() }
    }

    fun unpacked(bytes: ByteArray): FloatArray = shortened(FloatArray(bytes.size) { bytes[it].toFloat() })

    /** Il nome di un testo nella memoria dei vettori. */
    fun key(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).take(9).joinToString("") { "%02x".format(it) }

    /**
     * Quali testi parlano davvero di ciò che si cerca. I punteggi di questo modello sono tutti alti (anche tra testi
     * che non c'entrano), quindi conta quanto uno si stacca dagli altri: misurato su 26 ricerche, sotto `GAP`
     * finiscono quelle senza risposta ("ornitorinco") e sopra quasi tutte le altre.
     */
    fun relevant(scores: FloatArray, max: Int): List<Int> {
        if (scores.size < 8) return emptyList()
        val sorted = scores.sortedArray()
        val median = sorted[sorted.size / 2]
        val best = sorted.last()
        if (best - median < GAP) return emptyList()
        return scores.indices.filter { scores[it] - median >= GAP && best - scores[it] <= NEAR }.sortedByDescending { scores[it] }.take(max)
    }

    private const val GAP = 0.095f
    private const val NEAR = 0.035f

    /** Esempi di ogni tipo di avviso: un testo nuovo è del tipo a cui somiglia di più. */
    val examples: List<Pair<AgendaKind, String>> =
        listOf(
            "Verifica scritta di matematica", "Interrogazione di storia", "Compito in classe di italiano", "Test a crocette sul capitolo", "Prova pratica di laboratorio",
            "Interrogazioni programmate, secondo gruppo", "Recupero della verifica per gli assenti", "Versione di latino in classe con voto",
        ).map { AgendaKind.test to it } + listOf(
            "Esercizi per casa da pagina 40 a 45", "Studiare il capitolo 3", "Leggere il libro e fare il riassunto", "Ripassare gli appunti", "Completare la scheda e consegnarla",
            "Portare la relazione finita", "Guardare il video e prendere appunti", "Finire il disegno iniziato in classe",
        ).map { AgendaKind.homework to it } + listOf(
            "Uscita didattica al museo", "Assemblea di istituto", "Consiglio di classe con i rappresentanti", "Entrata posticipata alle 9", "Incontro con un esperto in aula magna",
            "Correzione della verifica in classe", "La verifica è rinviata", "Consegna delle verifiche corrette", "Riunione con i genitori", "Prova di evacuazione",
            "Sciopero, le lezioni potrebbero non essere regolari", "Portare l'autorizzazione firmata e la quota",
        ).map { AgendaKind.event to it }

    /** Il tipo più simile e di quanto stacca il secondo: sotto `SURE` il modello non è sicuro. */
    fun classify(text: FloatArray, reference: List<Pair<AgendaKind, FloatArray>>): Pair<AgendaKind, Float> {
        val scores = reference.groupBy({ it.first }, { dot(text, it.second) }).mapValues { (_, s) -> s.sortedDescending().take(3).average().toFloat() }
        val order = scores.entries.sortedByDescending { it.value }
        return order[0].key to order[0].value - (order.getOrNull(1)?.value ?: 0f)
    }

    const val SURE = 0.03f
}
