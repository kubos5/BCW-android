package com.bcw.classeviva.wear

import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.wear.ui.screens.typesCredentials
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** BCW Companion nella build del Play Store: senza BCW+ c'è solo la schermata dell'acquisto. */
class PlayStoreWearTest : WearUiHarness() {
    @Test
    fun locked() {
        assertTrue(BuildVariant.isPlayStore)
        assertFalse(PlusStore.isUnlocked)
        settle()
        shot("play-bcwplus")
        assertTrue(exists("BCW Companion richiede BCW+"))
        // Il telefono con BCW+ sblocca anche l'orologio (`CompanionLink`).
        act { PlusStore.updateCompanionUnlocked(true) }
        assertTrue(PlusStore.isUnlocked)
        assertTrue(exists("Accedi con il telefono"))
        // Google non permette di scrivere nome utente e password sull'orologio.
        assertFalse(typesCredentials)
        assertFalse(exists("Oppure accedi qui"))
        shot("play-accesso")
        scroll()
        shot("play-accesso-2")
        assertTrue(exists("Prova la demo"))
        act { PlusStore.updateCompanionUnlocked(false) }
    }
}
