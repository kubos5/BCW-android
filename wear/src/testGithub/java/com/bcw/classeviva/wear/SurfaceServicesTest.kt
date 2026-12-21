package com.bcw.classeviva.wear

import android.os.Looper
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.testing.TestTileClient
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.wear.surfaces.AgendaTile
import com.bcw.classeviva.wear.surfaces.AverageComplication
import com.bcw.classeviva.wear.surfaces.AverageTile
import com.bcw.classeviva.wear.surfaces.CompanionComplication
import com.bcw.classeviva.wear.surfaces.CompanionTile
import com.bcw.classeviva.wear.surfaces.LessonComplication
import com.bcw.classeviva.wear.surfaces.NextTestComplication
import com.bcw.classeviva.wear.surfaces.TimetableTile
import com.bcw.classeviva.wear.surfaces.YearComplication
import kotlinx.coroutines.launch
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Riquadri e complicazioni chiesti dal sistema con i dati della demo. */
class SurfaceServicesTest : DemoUiHarness() {
    private fun <T> run(work: suspend () -> T): T {
        var result: Result<T>? = null
        rule.runOnUiThread { model.scope.launch { result = runCatching { work() } } }
        waitFor("la risposta del servizio") { result != null }
        return result!!.getOrThrow()
    }

    private fun complication(service: Class<out CompanionComplication>, type: ComplicationType) = run {
        Robolectric.buildService(service).create().get().onComplicationRequest(ComplicationRequest(1, type, false))
    }!!

    private fun tile(service: CompanionTile): Tile {
        val device = DeviceParameters.Builder().setScreenWidthDp(192).setScreenHeightDp(192).setScreenDensity(2f).setFontScale(1f).build()
        val future = TestTileClient(service, { it.run() }).requestTile(TileRequest.Builder().setDeviceConfiguration(device).build())
        waitFor("il riquadro") { shadowOf(Looper.getMainLooper()).idle(); future.isDone }
        return future.get()
    }

    @Test
    fun surfaces() {
        waitFor("la schermata di accesso") { model.phase == Phase.signedOut }
        val out = complication(LessonComplication::class.java, ComplicationType.LONG_TEXT)
        assertEquals("Apri BCW Companion per accedere", (out.defaultComplicationData as LongTextComplicationData).text.getTextAt(rule.activity.resources, Instant.now()))

        openDemo()
        // La prima lezione cominciata da 20 minuti: la linea temporale ha un tratto ogni 5 minuti per l'anello.
        act { DebugOverrides.widgetNowLesson = true }
        val lesson = complication(LessonComplication::class.java, ComplicationType.RANGED_VALUE)
        assertTrue(lesson.timelineEntries.size > 10)
        val first = lesson.timelineEntries.first().complicationData as RangedValueComplicationData
        // 20 minuti su una lezione di un'ora o due.
        assertTrue(first.value in 0.1f..0.4f, "${first.value}")
        lesson.timelineEntries.zipWithNext().forEach { (a, b) -> assertEquals(a.validity.end, b.validity.start) }

        val average = complication(AverageComplication::class.java, ComplicationType.RANGED_VALUE).defaultComplicationData as RangedValueComplicationData
        assertEquals(model.gradeBook.average()!!.toFloat(), average.value)
        for (service in listOf(NextTestComplication::class.java, YearComplication::class.java)) {
            for (type in listOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE)) complication(service, type)
        }

        val timetable = tile(TimetableTile())
        assertTrue(timetable.tileTimeline!!.timelineEntries.size > 2)
        // L'ultimo tratto non ha scadenza: resta in vista se nessuno aggiorna il riquadro.
        assertTrue(timetable.tileTimeline!!.timelineEntries.last().validity == null)
        assertEquals(2, tile(AgendaTile()).tileTimeline!!.timelineEntries.size)
        assertEquals(2, tile(AverageTile()).tileTimeline!!.timelineEntries.size)

        act { DebugOverrides.plus = DebugOverrides.PlusState.playStoreLocked }
        val locked = complication(AverageComplication::class.java, ComplicationType.SHORT_TEXT).defaultComplicationData as ShortTextComplicationData
        assertEquals("BCW+", locked.text.getTextAt(rule.activity.resources, Instant.now()))
        assertEquals(1, tile(AverageTile()).tileTimeline!!.timelineEntries.size)
        rule.runOnUiThread { DebugOverrides.reset() }
    }
}
