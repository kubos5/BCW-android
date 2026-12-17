package com.bcw.classeviva.data

import android.content.SharedPreferences
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Le novità della 4.1.2 che non hanno un'interfaccia da guardare: la media delle medie di serie (con
 * il passaggio una volta sola di chi aveva il valore vecchio), la vista della Dashboard del layout
 * desktop (anche con un server o un'app che non la conoscono), il grafico dell'andamento con la media
 * delle medie e il conto delle assenze.
 */
class Release412Test {
    /** SharedPreferences in memoria, per `Preferences` senza Android. */
    private class MemoryPreferences : SharedPreferences {
        val map = HashMap<String, Any?>()
        override fun getAll(): MutableMap<String, *> = map
        override fun getString(key: String, defValue: String?) = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String, defValue: Int) = map[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long) = map[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float) = map[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = map[key] as? Boolean ?: defValue
        override fun contains(key: String) = key in map
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val changes = HashMap<String, Any?>()
            var clear = false
            override fun putString(key: String, value: String?) = apply { changes[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { changes[key] = values?.toSet() }
            override fun putInt(key: String, value: Int) = apply { changes[key] = value }
            override fun putLong(key: String, value: Long) = apply { changes[key] = value }
            override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
            override fun remove(key: String) = apply { changes[key] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clear) map.clear()
                for ((k, v) in changes) if (v == null) map.remove(k) else map[k] = v
            }
        }
    }

    // MARK: Media delle medie di serie

    @Test fun newInstallUsesSubjectAverages() {
        val prefs = Preferences(MemoryPreferences())
        assertEquals(AverageMode.subjectAverages, prefs.averageMode)
    }

    @Test fun oldDefaultMovesToSubjectAveragesOnce() {
        val store = MemoryPreferences()
        store.map["bcw.preferences"] = """{"averageMode":"allGrades","targetAverage":8}"""
        val prefs = Preferences(store)
        assertEquals(AverageMode.subjectAverages, prefs.averageMode)
        assertEquals(8, prefs.int("targetAverage"))
        assertTrue(store.map["bcw.preferences"].toString().contains("\"subjectAverages\""))

        // Chi poi torna alla media dei voti la tiene: il passaggio non si ripete.
        prefs.set("averageMode", JsonPrimitive("allGrades"))
        assertEquals(AverageMode.allGrades, Preferences(store).averageMode)
    }

    @Test fun storedSettingsWithoutAverageModeGetTheNewDefault() {
        val store = MemoryPreferences()
        store.map["bcw.preferences"] = """{"targetAverage":6}"""
        assertEquals(AverageMode.subjectAverages, Preferences(store).averageMode)
    }

    // MARK: Vista della Dashboard per layout

    @Test fun desktopDashboardStartsFromTheCurrentChoice() {
        val store = MemoryPreferences()
        store.map["bcw.preferences"] = """{"dashboardMode":"calendar"}"""
        val prefs = Preferences(store)
        assertEquals(DashboardMode.calendar, prefs.dashboardMode(desktop = false))
        assertEquals(DashboardMode.calendar, prefs.dashboardMode(desktop = true))

        // Le due viste poi sono indipendenti; `dashboardMode` resta quella del layout mobile.
        prefs.set(prefs.dashboardModeKey(desktop = true), JsonPrimitive("list"))
        assertEquals(DashboardMode.list, prefs.dashboardMode(desktop = true))
        assertEquals(DashboardMode.calendar, prefs.dashboardMode(desktop = false))
        assertEquals("dashboardMode", prefs.dashboardModeKey(desktop = false))
        assertEquals(DashboardMode.list, Preferences(store).dashboardMode(desktop = true))
    }

    @Test fun desktopDashboardIsSynced() {
        assertTrue("dashboardModeDesktop" in SYNCED_PREFERENCES)
        assertTrue("dashboardMode" in SYNCED_PREFERENCES)
        assertTrue("absenceLimits" in SYNCED_PREFERENCES)
        assertFalse("liveActivityProgress" in SYNCED_PREFERENCES)
    }

    @Test fun settingsFromOlderAppsGetTheDesktopDashboard() {
        // Un documento scritto da un'app che non conosce la vista desktop (o da un server vecchio).
        val old = JsonObject(mapOf("dashboardMode" to JsonPrimitive("calendar"), "accentColor" to JsonPrimitive("#a23e2f")))
        val upgraded = upgradedSettings(old)!!
        assertEquals(JsonPrimitive("calendar"), upgraded["dashboardModeDesktop"])
        assertEquals(JsonPrimitive("#a23e2f"), upgraded["accentColor"])

        // Se c'è già, resta com'è; senza documento o senza vista niente da fare.
        val current = JsonObject(mapOf("dashboardMode" to JsonPrimitive("calendar"), "dashboardModeDesktop" to JsonPrimitive("list")))
        assertSame(current, upgradedSettings(current))
        assertNull(upgradedSettings(null))
        val empty = JsonObject(emptyMap())
        assertSame(empty, upgradedSettings(empty))
    }

    // MARK: Andamento con la media delle medie

    private fun grade(id: Long, subject: Long, day: Int, value: Double) = Grade(
        id = id, subjectId = subject, subjectName = "Materia $subject", code = "GRV0", date = LocalDate.of(2026, 10, day),
        value = value, displayValue = value.toString(), notes = null, color = "green", canceled = false, underlined = false,
        periodPosition = 1, periodName = "Trimestre", componentName = null, weight = null, noAverage = false,
        teacherName = null, skillDescription = null,
    )

    @Test fun trendFollowsTheAverageMode() {
        val grades = listOf(grade(1, 1, 1, 10.0), grade(2, 1, 2, 8.0), grade(3, 2, 3, 4.0))
        val bySubject = GradeBook(grades, emptyList(), AverageMode.subjectAverages)
        val all = GradeBook(grades, emptyList(), AverageMode.allGrades)
        // Media delle medie: (9 + 4) / 2 = 6,5; media dei voti: 22 / 3.
        assertEquals(listOf(10.0, 9.0, 6.5), bySubject.runningAverage().map { it.value })
        assertEquals(listOf(10.0, 9.0, 22.0 / 3), all.runningAverage().map { it.value })
        // L'ultimo punto è il numero grande dei Voti, qualunque sia il calcolo.
        assertEquals(bySubject.average()!!, bySubject.runningAverage().last().value, 1e-9)
        assertEquals(all.average()!!, all.runningAverage().last().value, 1e-9)
        // Una materia sola: sempre la media dei suoi voti.
        assertEquals(listOf(10.0, 9.0), bySubject.runningAverage(subjectId = 1).map { it.value })
    }

    // MARK: Assenze

    private fun absence(day: Int, code: String = "ABA0") = Absence(
        id = day.toLong(), code = code, date = LocalDate.of(2026, 10, day), hour = null, value = null,
        isJustified = false, justificationReason = null,
    )

    @Test fun countsAbsencesUntilToday() {
        val days = (1..31).map { CalendarDay(LocalDate.of(2026, 10, it), if (it % 7 == 0) "HD" else "SD") }
        val absences = listOf(absence(2), absence(2), absence(5, "ABR0"), absence(9), absence(20))
        val today = LocalDate.of(2026, 10, 10)
        val a = Attendance.of(days, absences, today)!!
        // Due giorni di assenza (il 2 contato una volta, il ritardo e il 20 no) su 9 giorni di lezione.
        assertEquals(2, a.absences)
        assertEquals(9, a.elapsed)
        assertEquals(27, a.schoolDays)
        assertEquals(6, a.limit)
        assertFalse(a.isCustomLimit)
        assertEquals(4, a.remaining)
        assertEquals(2.0 / 9, a.absentShare!!, 1e-9)
        assertEquals(7.0 / 9, a.presentShare!!, 1e-9)

        val custom = Attendance.of(days, absences, today, customLimit = 1)!!
        assertTrue(custom.isCustomLimit)
        assertEquals(-1, custom.remaining)

        assertNull(Attendance.of(emptyList(), absences, today))
        assertNull(Attendance.of(days, absences, LocalDate.of(2026, 9, 1))!!.absentShare)
    }

    @Test fun absenceLimitsArePerAccount() {
        val prefs = Preferences(MemoryPreferences())
        assertNull(prefs.absenceLimit("S1234567X"))
        prefs.setAbsenceLimit("S1234567X", 50)
        prefs.setAbsenceLimit("G7654321Y", 40)
        assertEquals(50, prefs.absenceLimit("S1234567X"))
        assertEquals(40, prefs.absenceLimit("G7654321Y"))
        prefs.setAbsenceLimit("S1234567X", null)
        assertNull(prefs.absenceLimit("S1234567X"))
        assertEquals(40, prefs.absenceLimit("G7654321Y"))
    }
}
