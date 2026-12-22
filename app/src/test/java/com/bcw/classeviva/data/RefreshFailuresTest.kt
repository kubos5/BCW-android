package com.bcw.classeviva.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** L'avviso delle sezioni non aggiornate: quali, perché e, a cose finite, che il resto è a posto. */
class RefreshFailuresTest {
    private val year = "Anno Scolastico non valido: 0"

    @Test fun namesTheSections() {
        assertNull(refreshFailureMessage(emptyMap(), finished = true))
        assertEquals("Classeviva non ha aggiornato le assenze: «$year».", refreshFailureMessage(mapOf(RegisterSection.absences to year), finished = false))
        assertEquals("Classeviva non ha aggiornato le assenze: «$year». Il resto è aggiornato.", refreshFailureMessage(mapOf(RegisterSection.absences to year), finished = true))
        // Sempre nello stesso ordine, qualunque risposta arrivi prima; i motivi uguali una volta sola.
        val three = linkedMapOf(RegisterSection.calendar to "$year.", RegisterSection.grades to year, RegisterSection.notes to "Errore del server (500).")
        assertEquals("Classeviva non ha aggiornato i voti, le note e il calendario: «$year», «Errore del server (500)». Il resto è aggiornato.", refreshFailureMessage(three, finished = true))
        assertEquals("Classeviva non ha aggiornato la bacheca. Il resto è aggiornato.", refreshFailureMessage(mapOf(RegisterSection.notices to ""), finished = true))
    }

    @Test fun everythingFailed() {
        val all = RegisterSection.entries.associateWith { "Errore del server (503)." }
        assertEquals("Classeviva non ha aggiornato nessun dato: «Errore del server (503)».", refreshFailureMessage(all, finished = true))
    }
}
