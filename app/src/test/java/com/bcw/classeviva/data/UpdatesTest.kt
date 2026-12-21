package com.bcw.classeviva.data

import com.bcw.classeviva.ui.components.InlineSpan
import com.bcw.classeviva.ui.components.ReleaseBlock
import com.bcw.classeviva.ui.components.inlineSpans
import com.bcw.classeviva.ui.components.releaseBlocks
import com.bcw.classeviva.util.parseJson
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun versionsCompareByParts() {
        assertTrue(compareVersions("3.3.1", "3.3") > 0)
        assertTrue(compareVersions("3.3", "4.0") < 0)
        assertEquals(0, compareVersions("v3.3.1", "3.3.1"))
        assertEquals(0, compareVersions("3.3.1-debug", "3.3.1"))
        assertTrue(compareVersions("3.10", "3.9") > 0)
    }

    @Test fun releaseFromGitHub() {
        val json = parseJson(
            """{"tag_name":"v4.0","body":"Novità","html_url":"https://github.com/kubos5/BCW-android/releases/tag/v4.0",
            "published_at":"2026-11-16T00:55:36Z","draft":false,"prerelease":false,
            "assets":[{"name":"BCW-4.0.apk","browser_download_url":"https://example.com/BCW-4.0.apk","size":6000000,
            "digest":"sha256:abc123"}]}""",
        )!!.jsonObject
        val release = parseRelease(json)!!
        assertEquals("4.0", release.version)
        assertEquals("Novità", release.notes)
        assertEquals("BCW-4.0.apk", release.apk?.name)
        assertEquals("abc123", release.apk?.sha256)
    }

    @Test fun apkSkipsPlayStoreBuild() {
        val release = ReleaseInfo(tag = "v4.1.1", notes = "", url = "", publishedAt = null, draft = false, prerelease = false,
            assets = listOf("BCW_v4.1.1_PLAYSTORE.apk", "BCW_v4.1.1_WEAR.apk", "BCW_v4.1.1_WEAR.zip", "BCW_v4.1.1.apk").map { ReleaseAsset(it, "https://example.com/$it", 0, null) })
        assertEquals("BCW_v4.1.1.apk", release.apk?.name)
        assertNull(release.copy(assets = release.assets.take(3)).apk)
    }

    @Test fun publishedSkipsDraftsAndPrereleases() {
        val releases = listOf("3.3", "3.3.1", "4.0").mapIndexed { i, tag ->
            ReleaseInfo(tag = "v$tag", notes = "", url = "", publishedAt = null,
                draft = i == 2, prerelease = false, assets = emptyList())
        }
        assertEquals(listOf("v3.3.1", "v3.3"), releases.published().map { it.tag })
    }

    @Test fun checkIntervalAndSnooze() {
        val now = 1_000_000_000L
        assertTrue(UpdateCenter.checkDue(0L, UpdateCenter.CHECK_INTERVAL_MS, now))
        assertFalse(UpdateCenter.checkDue(now - UpdateCenter.CHECK_INTERVAL_MS + 1, UpdateCenter.CHECK_INTERVAL_MS, now))
        assertTrue(UpdateCenter.checkDue(now - UpdateCenter.CHECK_INTERVAL_MS, UpdateCenter.CHECK_INTERVAL_MS, now))
        assertTrue(UpdateCenter.isSnoozed("v4.0", "v4.0", now + UpdateCenter.SNOOZE_MS, now))
        assertFalse(UpdateCenter.isSnoozed("v4.0", null, now + UpdateCenter.SNOOZE_MS, now))
        assertFalse(UpdateCenter.isSnoozed("v4.0", "v4.0", now, now))
    }

    @Test fun markdownBlocks() {
        val blocks = releaseBlocks(
            """
            # BCW v3.3.1
            Aggiornamento alla **3.3.1**.
            Seconda riga.

            <p align="center">html</p>
            ![immagine](https://x.y/a.png)
            - Una voce
              - Rientrata
            1. Primo
            > Una citazione
            # Un altro titolo
            ---

            """.trimIndent(),
        )
        // Come iOS e il web: il primo titolo si salta (c'è in cima al foglio), una riga per blocco,
        // le righe vuote diventano spazi, HTML e immagini si saltano.
        assertEquals(
            listOf(
                ReleaseBlock.Paragraph("Aggiornamento alla **3.3.1**."),
                ReleaseBlock.Paragraph("Seconda riga."),
                ReleaseBlock.Gap,
                ReleaseBlock.Bullet("Una voce", 0),
                ReleaseBlock.Bullet("Rientrata", 1),
                ReleaseBlock.Numbered("1", "Primo"),
                ReleaseBlock.Quote("Una citazione"),
                ReleaseBlock.Heading(1, "Un altro titolo"),
            ),
            blocks,
        )
    }

    @Test fun inlineStyles() {
        val spans = inlineSpans("Testo **forte** e `codice` con [link](https://x.y).")
        assertEquals("forte", spans[1].text)
        assertTrue(spans[1].bold)
        assertEquals("codice", spans[3].text)
        assertTrue(spans[3].code)
        assertEquals("link", spans[5].text)
        assertEquals("https://x.y", spans[5].url)
        assertFalse(spans[5].bold)
        assertNull(spans.firstOrNull { it.italic })
        // Grassetto con un collegamento dentro, corsivo, indirizzo lasciato così senza il punto finale.
        val mixed = inlineSpans("**[BCW](https://github.com/kubos5/BCW) v4.1** e *nuovo*, vedi https://bcw.kubos5.com/support.")
        assertEquals(InlineSpan("BCW", bold = true, url = "https://github.com/kubos5/BCW"), mixed[0])
        assertEquals(InlineSpan(" v4.1", bold = true), mixed[1])
        assertEquals(InlineSpan("nuovo", italic = true), mixed[3])
        assertEquals(InlineSpan("bcw.kubos5.com/support", url = "https://bcw.kubos5.com/support"), mixed[5])
        assertEquals(InlineSpan("."), mixed[6])
        // Un trattino basso dentro una parola non è corsivo.
        assertNull(inlineSpans("nome_file_lungo").firstOrNull { it.italic })
    }
}
