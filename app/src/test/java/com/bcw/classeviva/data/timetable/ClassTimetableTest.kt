package com.bcw.classeviva.data.timetable

import com.bcw.classeviva.util.Dates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDateTime
import java.util.Base64

/**
 * Orari di Class Timetable (iOS 4.1, le stesse verifiche dell'autotest dell'orario di iOS): il file
 * d'esempio dell'utente (ZIP con `Events.xml`), una property list senza ZIP (XML e binaria), un file che
 * non è un orario e l'importazione (con l'allineamento libero se serve).
 */
class ClassTimetableTest {
    @Before fun setUp() { Dates.clock = { LocalDateTime.of(2026, 11, 8, 10, 0) } }
    @After fun tearDown() { Dates.clock = { LocalDateTime.now() } }

    /** `Timetable.timetable` esportato da Class Timetable (dall'utente): 30 lezioni dal lunedì al venerdì. */
    private val sample = "UEsDBBQAAAgIAIcNfV2yE3K3zAMAAD4mAAAKAAAARXZlbnRzLnhtbOVa23LaMBB9Tr6C+j3IF/lCxyFDgXSYSROmkOn00QWFeGJsRlaS0q+vzM0SEcZqK5tJeQJ7rT1nz2p3beNf/ZxHjReE0zCJLzWjqWsNFE+SaRjPLrX78fWFp121z/0Pvbvu+Puw31hEYUoaw/tPN4NuQ7sAoLNYRAiA3rjXGN4MRuMGXQOA/q3W0B4JWXwE4PX1tRlkVs1JMs8MUzDEyQJhsryhi13QC5pTMtWom/XqHBx6dBpOSPv8zH9Cy3aHkGDyOEcxSX2QHaDHA4yDJdhajBAhFH1+enP5+mw3iRK8b5LbbJxggnbnNuuvvp75GAVRW2/qpgttveXpVss0bMdzTB+sTnFWlqO7HrQMyzVt2NKNlsjIza7OV2MX8kHuegWsvwgnQTEyx9VtzzMt22xBw3AdIS4Gd+bZExl5GWCGQBGu6zA9Cszk4+VCkVO4jlPuVoiMoQcpXacI2mcczOcBOQrP5WNiCNFxShm2ILhGEZZB/JDgMmBYcTJnwlgxebWOl8jI3INcKOMgnkUoPZL6EPIZdiCpeSuhjnv5wOfhG3BfAoLKxA5y6Q8dMb4Sant7obMK0SUkwWEhNLETnf8Ileb2IRW8sEYME5QWA8kKAFuVHCEy2+YLkxBZaw9ZYYy+oiic0cJ+JMH2/BpCx39t9AbdaBKi+NdRbAeFyCXla76wAvMFjCZsMTIcEvKMT7PAjv4s8V2+u0Bx4h/epgwOH3At/vZ5/gPhu4dvCD0xLT6MCZohnKHZft1ekVmieNoLlmkHo86EhC95HvgPQZSi1XgB2ElkHKRPXVqTZpQ+OjSMZEb9l4JpJXMtMlh55qeSabCk1JhAb2lYHKO1MaUzDudsNq8iZ9GY62wUs9NEZEjtBIYkYi1TgukYle+cze+d/SslJ4as8yLkApakrNdMeTvwVMfYLM/Y1mE5xtDxSjNez8TV8ZVJarFwAkNTGBgh311Dr44ylKAsZvLW0PTKSzyqnLGEyEqSuvptLKOxirTejfgnSRlaZknK4qJ+Ku1JgrKS9lQDZYn+pERl9vbwJFm/k5ItMXkdqMSlE0LImH2eUx1rozxrJRu6nuyWYK1E6+2jjOoYSxRuJQMJ84ikOtIyMqso3TXMJBJ1W0lmV303JcFXydhZfZ+S2MlKFK6nYkvcUCmZR2q4a5aoXkoocy91qqMtofR/WLTf0RCmS7BWkd813EtKbGklUxjzwqU60jIbWkXDqn7YlslsFUNJ9U//JBgrKdqb/49UR1hiJyuRuKbmLKGzkgL2TzvV7k3r9ogPVv/Tap//BlBLAQIVAxQAAAgIAIcNfV2yE3K3zAMAAD4mAAAKAAAAAAAAAAAAAACkgQAAAABFdmVudHMueG1sUEsFBgAAAAABAAEAOAAAAPQDAAAAAA=="

    /** Una property list binaria (`bplist00`) con due settimane, scritta da `plistlib` di Python. */
    private val binary = "YnBsaXN0MDDSAQIDFFhTZXR0aW5nc1pXZWVrRXZlbnRz1AQFBgcIERITXUNvbG9yU2V0dGluZ3NdTnVtYmVyT2ZXZWVrc1xTZWxlY3RlZFdlZWtfEBZTZWxlY3RlZFdlZWtVcGRhdGVEYXRl0gkKCw9aTWF0ZW1hdGljYVZTdG9yaWGjDA0OIwAAAAAAAAAAIz/QAAAAAAAAIz/wAAAAAAAAow4QDCM/4AAAAAAAABACEAAzQchHpwgAAACjFSEk1hYXGBkaGxwdHh8KIFZkYXlOdW1XZW5kVGltZVRpbmZvVHRpbWVVdGl0bGVXd2Vla051bRAFEX6QV0F1bGEgMTIRctgQAdYWFxgZGhsSHSIjCRJvEBQAUAByAG8AZgAuACAAUgBvAHMAcwBpACAgFAAgAGEAdQBsAGEAIAAzEXCA1BYZGhsSHSUSWkdpbm5hc3RpY2EACAANABYAIQAqADgARgBTAGwAcQB8AIMAhwCQAJkAogCmAK8AsQCzALwAwADNANQA3ADhAOYA7AD0APYA+QEBAQQBBgETAT4BQQFKAAAAAAAAAgEAAAAAAAAAJgAAAAAAAAAAAAAAAAAAAVU="

    private val plainXml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Settings</key>
  <dict>
    <key>NumberOfWeeks</key><integer>2</integer>
    <key>ColorSettings</key>
    <dict><key>Storia</key><array><real>1</real><real>0.5</real><real>0</real></array></dict>
  </dict>
  <key>WeekEvents</key>
  <array>
    <dict>
      <key>dayNum</key><integer>5</integer>
      <key>weekNum</key><integer>1</integer>
      <key>time</key><integer>29400</integer>
      <key>endTime</key><integer>32400</integer>
      <key>title</key><string>Storia</string>
      <key>info</key><string>Aula 12</string>
    </dict>
  </array>
</dict>
</plist>"""

    @Test fun readsTheSample() {
        val file = ClassTimetableFile.read(Base64.getDecoder().decode(sample))
        assertEquals(30, file.events.size)
        assertEquals(1, file.weeks)
        assertEquals(13, file.colors.size)
        assertEquals(0xEB5049, file.color("Informatica"))
        val monday = file.entries(0, includingColors = true).filter { it.weekday == 1 }
        assertEquals(listOf("Scienze", "Fisica", "Fisica", "Epica", "Grammatica", "Matematica"), monday.map { it.title })
        assertEquals(listOf(480, 540, 600, 660, 720, 780), monday.map { it.start })
        assertTrue(monday.all { it.duration == 60 })
        val friday = file.entries(0, includingColors = false).filter { it.weekday == 5 }
        assertEquals("Religione", friday.last().title)
        assertEquals(13 * 60, friday.last().start)
        assertTrue("Colori non ignorati", friday.all { it.color == null })
        assertTrue("Colori non importati", file.entries(0, includingColors = true).all { it.color is EntryColor.Custom })
    }

    @Test fun readsPlainPropertyListAndImports() {
        val old = ClassTimetableFile.read(plainXml.toByteArray())
        val entries = old.entries(1, includingColors = true)
        assertEquals(2, old.weeks)
        assertEquals(1, entries.size)
        assertEquals(6, entries[0].weekday)
        assertEquals(8 * 60 + 10, entries[0].start)
        assertEquals("Aula 12", entries[0].note)
        assertEquals(EntryColor.Custom(0xFF8000), entries[0].color)

        val dir = Files.createTempDirectory("ct").toFile()
        val store = TimetableStore(dir)
        store.load("selftest-ct")
        val file = ClassTimetableFile.read(Base64.getDecoder().decode(sample))
        store.importEntries(file.entries(0, includingColors = true), replacing = true)
        assertEquals(30, store.timetable.entries.size)
        assertEquals(Alignment.automatic, store.alignment)
        // Un evento sovrapposto non entra e non cambia l'allineamento; uno libero (sabato, alle 8:10) sì.
        store.importEntries(listOf(entries[0].copy(weekday = 1)), replacing = false)
        assertEquals(30, store.timetable.entries.size)
        assertEquals(Alignment.automatic, store.alignment)
        store.importEntries(entries, replacing = false)
        assertEquals(31, store.timetable.entries.size)
        assertEquals(Alignment.free, store.alignment)
        dir.deleteRecursively()
    }

    @Test fun readsBinaryPropertyList() {
        val file = ClassTimetableFile.read(Base64.getDecoder().decode(binary))
        assertEquals(2, file.weeks)
        assertEquals(3, file.events.size)
        // Settimana scelta il 26/10 (la 1ª): l'8/11 è passata una settimana, quindi è in corso la 2ª.
        assertEquals(1, file.currentWeek)
        val monday = file.entries(0, includingColors = true)
        assertEquals(listOf("Matematica", "Ginnastica"), monday.map { it.title })
        assertEquals("Prof. Rossi — aula 3", monday[0].note)
        assertEquals(EntryColor.Custom(0x0040FF), monday[0].color)
        // Senza fine dura un'ora, come in Class Timetable; senza colore resta automatico.
        assertEquals(10 * 60, monday[1].end)
        assertNull(monday[1].color)
    }

    @Test fun refusesOtherFiles() {
        val error = runCatching { ClassTimetableFile.read("non è un orario".toByteArray()) }.exceptionOrNull()
        assertEquals(ClassTimetableFile.NOT_A_TIMETABLE, error?.message)
        val empty = runCatching { ClassTimetableFile.read(plainXml.replace(Regex("<array>\\s*<dict>[\\s\\S]*</dict>\\s*</array>"), "<array/>").toByteArray()) }.exceptionOrNull()
        assertEquals(ClassTimetableFile.EMPTY, empty?.message)
    }

    @Test fun breaksOnlyOnLessonDays() {
        val lessons = listOf(
            TimetableEntry(weekday = 1, start = 480, end = 540, title = "A"),
            TimetableEntry(weekday = 2, start = 720, end = 780, title = "B"),
        )
        val breaks = generationBreaks(listOf(BreakRule("B1", 530, 10)), lessons)
        assertEquals(listOf(1), breaks.map { it.weekday })
        assertTrue(breaks.all { it.isBreak && it.start == 530 && it.end == 540 })
    }
}
