package com.bcw.classeviva.wear

import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.timetable.BreakRule
import com.bcw.classeviva.data.timetable.GenerationSettings
import com.bcw.classeviva.data.timetable.generateEntries
import com.bcw.classeviva.data.timetable.generationRange
import com.bcw.classeviva.util.newUUID

/**
 * L'orario della demo, ricavato dalle sue lezioni come fa il telefono con "Genera": sull'orologio l'orario non si
 * crea, quindi senza la demo resterebbe vuota. `false` se c'è già un orario o la demo non ha lezioni.
 */
suspend fun createDemoTimetable(model: AppModel): Boolean {
    if (!model.isDemo || !model.timetable.isEmpty) return false
    val settings = GenerationSettings(breaks = listOf(BreakRule(newUUID(), 10 * 60 + 50, 10)))
    val (from, to) = generationRange(settings)
    val entries = generateEntries(model.fetchLessons(from, to), settings).entries
    if (entries.isEmpty()) return false
    model.timetable.importEntries(entries, replacing = true)
    return true
}
