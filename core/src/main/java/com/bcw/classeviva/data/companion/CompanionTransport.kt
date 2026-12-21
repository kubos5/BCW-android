package com.bcw.classeviva.data.companion

/** Cosa si sa dell'altro dispositivo. */
data class CompanionStatus(
    /** Il collegamento c'è (Google Play Services, sul telefono e sull'orologio). */
    val isAvailable: Boolean = false,
    /** L'altro dispositivo è collegato adesso (con o senza BCW). */
    val isPaired: Boolean = false,
    /** BCW è installata sull'altro dispositivo. */
    val isInstalled: Boolean = false,
    /** L'altro dispositivo riceve subito i messaggi. */
    val isReachable: Boolean = false,
)

/**
 * Come passano i dati tra telefono e orologio. Quello vero è il Data Layer di Wear OS (`WearableTransport`);
 * nelle prove ce n'è uno finto in memoria.
 *
 * - I **documenti** (`publish`) restano finché non cambiano e arrivano anche più tardi, quando l'altro
 *   dispositivo si collega: stato (impostazioni) e orari.
 * - I **messaggi** (`send`) arrivano solo se l'altro dispositivo è raggiungibile adesso, e non restano da
 *   nessuna parte: richiesta degli account, credenziali, menu di debug.
 */
interface CompanionTransport {
    suspend fun status(): CompanionStatus

    /** Sostituisce il documento `name` di questo lato. */
    suspend fun publish(name: String, bytes: ByteArray)

    /** I documenti dell'altro lato arrivati finora (anche ad app chiusa). */
    suspend fun documents(): List<ByteArray>

    /** Manda un messaggio; `false` se l'altro dispositivo non è raggiungibile. */
    suspend fun send(bytes: ByteArray): Boolean
}
