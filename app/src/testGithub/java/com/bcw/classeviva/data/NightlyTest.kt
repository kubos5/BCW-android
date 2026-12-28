package com.bcw.classeviva.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le nightly (docs/nightly.md): lettura delle pre-release, scelta della prova, aggiornamento, ritorno alla stabile. */
class NightlyTest {
    private fun release(tag: String, notes: String = "", prerelease: Boolean = true, apk: Boolean = true) = ReleaseInfo(
        tag = tag, notes = notes, url = "", publishedAt = null, draft = false, prerelease = prerelease,
        assets = if (apk) listOf(ReleaseAsset("BCW_$tag.apk", "https://example.com/$tag.apk", 0, null)) else emptyList(),
    )

    private fun nightly(category: String, number: Int, base: String = "5.0", versionCode: Int = 50000, name: String = category) = release(
        "nightly-$category-$number",
        """<!-- bcw-nightly: {"name":"$name","branch":"v5.1-$category","commit":"abc","base":"$base","versionCode":$versionCode} -->\n\nProva.\n""",
    )

    private fun stable(version: String, apk: Boolean = true) = release("v$version", prerelease = false, apk = apk)

    private val installed = InstalledNightly("ai", 12, "Funzioni AI", "5.0")

    @Test fun readsTagAndHiddenLine() {
        // Come le scrive il workflow: i ">" del testo sono codificati, per non chiudere il commento.
        val notes = """<!-- bcw-nightly: {"name":"Funzioni \"AI\" --\u003e {beta}","branch":"v5.1-ai","commit":"74a6f31","base":"5.0","versionCode":50000} -->""" + "\n\nCosa provare --> qui\n"
        val nightly = release("nightly-spid-cie-12", notes).asNightly()!!
        assertEquals("spid-cie", nightly.category)
        assertEquals(12, nightly.number)
        assertEquals("Funzioni \"AI\" --> {beta}", nightly.name)
        assertEquals("5.0", nightly.base)
        assertEquals(50000, nightly.versionCode)
    }

    @Test fun tagAloneIsEnough() {
        val nightly = release("nightly-ai-3", "Note riscritte a mano").asNightly()!!
        assertEquals("ai", nightly.name)
        assertNull(nightly.versionCode)
        assertTrue(nightly.installsOver(50000))
    }

    @Test fun otherReleasesAreNotNightlies() {
        assertNull(release("v5.1-beta").asNightly())
        assertNull(release("nightly-ai").asNightly())
        assertNull(release("nightly-ai-3", prerelease = false).asNightly())
        assertNull(release("nightly-ai-3").copy(draft = true).asNightly())
    }

    @Test fun oneTrialPerCategory() {
        val releases = listOf(
            nightly("ai", 11), nightly("spid", 9), nightly("ai", 12), stable("5.0"),
            // Ancora senza APK, e compilata prima di una stabile più vecchia di quella installata: non si installano.
            release("nightly-orologio-13", apk = false), nightly("registri", 5, base = "4.1.1", versionCode = 49000),
        )
        assertEquals(listOf("nightly-ai-12", "nightly-spid-9"), releases.nightlyTrials(50000).map { it.release.tag })
    }

    @Test fun updatesStayInTheCategory() {
        assertNull(listOf(stable("5.0"), nightly("ai", 12), nightly("spid", 14)).nightlyUpdate(installed, 50000))
        assertEquals("nightly-ai-15", listOf(stable("5.0"), nightly("ai", 15), nightly("ai", 13), nightly("spid", 14)).nightlyUpdate(installed, 50000)?.tag)
    }

    @Test fun newerStableIsOffered() {
        // Uscita la 5.1, vale più di una nightly partita ancora dalla 5.0…
        assertEquals("v5.1", listOf(stable("5.1"), nightly("ai", 13), stable("5.0")).nightlyUpdate(installed, 50000)?.tag)
        // …ma non di una ripartita dalla 5.1.
        assertEquals("nightly-ai-14", listOf(stable("5.1"), nightly("ai", 14, "5.1", 50100)).nightlyUpdate(installed, 50000)?.tag)
        // Finché il suo APK non c'è si resta alle nightly.
        assertEquals("nightly-ai-13", listOf(stable("5.1", apk = false), stable("5.0"), nightly("ai", 13)).nightlyUpdate(installed, 50000)?.tag)
    }

    /** Prima della 5.0 le nightly partono dalla 4.1.1 ma hanno già il numero della 5.0: la 5.0 va proposta lo stesso. */
    @Test fun firstStableAfterEarlyNightlies() {
        val early = installed.copy(base = "4.1.1")
        assertNull(listOf(stable("4.1.1")).nightlyUpdate(early, 50000))
        assertEquals("v5.0", listOf(stable("5.0"), stable("4.1.1")).nightlyUpdate(early, 50000)?.tag)
    }

    @Test fun backToStable() {
        assertEquals("v5.0.1", listOf(stable("5.1", apk = false), stable("5.0.1"), stable("5.0")).stableOver(50000)?.tag)
        // Android non la installerebbe sopra: il numero è più basso.
        assertNull(listOf(stable("4.1.1")).stableOver(50000))
        assertEquals(50001, stableVersionCode("5.0.1"))
        assertEquals(40101, stableVersionCode("4.1.1"))
    }

    @Test fun notesAfterUpdates() {
        assertTrue(UpdateCenter.isUpdate(null, "5.0"))
        assertTrue(UpdateCenter.isUpdate("4.1.1", "5.0"))
        assertFalse(UpdateCenter.isUpdate("5.0", "5.0"))
        assertFalse(UpdateCenter.isUpdate("5.0", "4.1.1"))
        assertTrue(UpdateCenter.isUpdate("5.0", "5.0-nightly.ai.12"))
        assertTrue(UpdateCenter.isUpdate("5.0-nightly.ai.12", "5.0-nightly.ai.13"))
        assertTrue(UpdateCenter.isUpdate("5.1-nightly.ai.12", "5.1"))
        // Da una nightly della 5.1 si torna alla 5.0: non è una novità.
        assertFalse(UpdateCenter.isUpdate("5.1-nightly.ai.12", "5.0"))
    }
}
