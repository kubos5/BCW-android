package com.bcw.classeviva.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il viola di serie della 4.2: chi aveva ancora Mattone ci passa una volta sola, le altre scelte restano. */
class Release42Test {
    private fun stored(accent: String) = MemoryPreferences().apply {
        map["bcw.preferences"] = """{"accentColor":"$accent","colorStyle":"vibrant"}"""
    }

    @Test fun oldDefaultAccentMovesToVioletOnce() {
        val store = stored("#a23e2f")
        val prefs = Preferences(store)
        assertEquals("#6750a4", prefs.string("accentColor"))
        assertEquals("vibrant", prefs.string("colorStyle"))
        assertTrue("Il passaggio si salva", "#6750a4" in store.map["bcw.preferences"].toString())

        // Chi poi torna a Mattone lo tiene.
        prefs.set("accentColor", "#a23e2f")
        assertEquals("#a23e2f", Preferences(store).string("accentColor"))
    }

    @Test fun uppercaseOldDefaultMovesToo() {
        assertEquals("#6750a4", Preferences(stored("#A23E2F")).string("accentColor"))
    }

    @Test fun otherAccentsStay() {
        for (accent in listOf("#2f7d55", "#8a4fb0", "#123456")) assertEquals(accent, Preferences(stored(accent)).string("accentColor"))
    }

    /** Su un'installazione nuova il passaggio è già fatto: Mattone scelto nell'introduzione resta. */
    @Test fun newInstallKeepsAChosenBrick() {
        val store = MemoryPreferences()
        val prefs = Preferences(store)
        assertEquals("#6750a4", prefs.string("accentColor"))
        prefs.set("accentColor", "#a23e2f")
        assertEquals("#a23e2f", Preferences(store).string("accentColor"))
    }
}
