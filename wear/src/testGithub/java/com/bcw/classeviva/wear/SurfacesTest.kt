package com.bcw.classeviva.wear

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ResourceBuilders.Resources
import androidx.wear.protolayout.expression.VersionBuilders.VersionInfo
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.tiles.renderer.TileRenderer
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.work.Configuration
import androidx.work.WorkManager
import com.bcw.classeviva.data.timetable.EntryTint
import com.bcw.classeviva.data.timetable.LiveLesson
import com.bcw.classeviva.data.timetable.LivePhase
import com.bcw.classeviva.wear.data.TimetableMoment
import com.bcw.classeviva.wear.surfaces.AverageComplication
import com.bcw.classeviva.wear.surfaces.CompanionTile
import com.bcw.classeviva.wear.surfaces.LessonComplication
import com.bcw.classeviva.wear.surfaces.NextTestComplication
import com.bcw.classeviva.wear.surfaces.YearComplication
import com.bcw.classeviva.wear.surfaces.agendaTile
import com.bcw.classeviva.wear.surfaces.averageTile
import com.bcw.classeviva.wear.surfaces.messageTile
import com.bcw.classeviva.wear.surfaces.timetableTile
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Riquadri e complicazioni con dati di esempio. I riquadri si disegnano con `TileRenderer`, lo stesso di Wear OS, in
 * `wear/build/screenshots` (`t-…`); quelli con `anteprima-` sono le immagini di res/drawable-nodpi, mostrate dal
 * sistema nell'elenco dei riquadri: dopo aver cambiato un riquadro vanno ricopiate lì.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = WearUiHarness.SMALL)
class SurfacesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val model get() = (context as CompanionApplication).model

    private val monday: LocalDate = LocalDate.of(2026, 11, 16)
    private fun at(hour: Int, minute: Int = 0, day: LocalDate = monday) =
        LocalDateTime.of(day.year, day.month, day.dayOfMonth, hour, minute).atZone(ZoneId.of("Europe/Rome")).toInstant().toEpochMilli()

    private fun lesson(title: String, start: Long, end: Long, tint: Int, room: String = "Aula 12", test: Boolean = false) =
        LiveLesson(title, room, "", start, end, EntryTint.Subject(tint), test, null)

    private val maths = lesson("Matematica", at(9), at(9, 55), 0)
    private val history = lesson("Storia", at(10, 5), at(11), 3)
    private val english = lesson("Lingua e cultura straniera (inglese)", at(8, day = monday.plusDays(1)), at(10, day = monday.plusDays(1)), 5, "Laboratorio linguistico", test = true)

    private val inLesson = TimetableMoment.Today(LivePhase(LivePhase.Kind.lesson, maths.start, maths.end, maths, history, null, 2), 5)
    private val inBreak = TimetableMoment.Today(LivePhase(LivePhase.Kind.pause, maths.end, history.start, history, null, "Intervallo", 3, "x"), 5)
    private val tomorrow = TimetableMoment.Later(monday.plusDays(1), listOf(english, history))

    @Before
    fun workManager() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
    }

    private fun tile(name: String, layout: MaterialScope.(Context) -> LayoutElement) {
        for ((prefix, dp) in listOf("t" to 192, "t-g" to 233, "anteprima" to 200)) {
            RuntimeEnvironment.setQualifiers("w${dp}dp-h${dp}dp-round-watch-xhdpi")
            val device = DeviceParameters.Builder().setScreenWidthDp(dp).setScreenHeightDp(dp).setScreenDensity(2f).setFontScale(1f)
                .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND).setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
                .setRendererSchemaVersion(VersionInfo.Builder().setMajor(1).setMinor(500).build()).build()
            val element = CompanionTile.themed(context, device, model) { layout(context) }
            Robolectric.buildActivity(Activity::class.java).use { controller ->
                val activity = controller.setup().get()
                val parent = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
                activity.setContentView(parent)
                val inflated = TileRenderer(activity, { it.run() }, { }).inflateAsync(Layout.fromLayoutElement(element), Resources.Builder().build(), parent)
                repeat(50) { if (!inflated.isDone) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) } }
                inflated.get(1, TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                save("$prefix-$name", capture(activity, dp * 2), round = prefix != "anteprima")
            }
        }
    }

    /** La finestra come la disegna la scheda grafica: `View.draw` non ritaglia gli angoli delle card. */
    private fun capture(activity: Activity, size: Int): Bitmap {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val location = IntArray(2)
        val view = activity.findViewById<View>(android.R.id.content)
        view.getLocationInWindow(location)
        var result = -1
        PixelCopy.request(activity.window, Rect(location[0], location[1], location[0] + size, location[1] + size), bitmap, { result = it }, Handler(Looper.getMainLooper()))
        repeat(50) { if (result == -1) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) } }
        assertEquals(PixelCopy.SUCCESS, result)
        return bitmap
    }

    private fun save(name: String, content: Bitmap, round: Boolean) {
        val size = content.width.toFloat()
        val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (round) canvas.drawColor(0xFF606060.toInt())
        canvas.clipPath(Path().apply { addOval(0f, 0f, size, size, Path.Direction.CW) })
        canvas.drawBitmap(content, 0f, 0f, null)
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun tiles() {
        tile("timetable") { timetableTile(it, inLesson, at(9, 20)) }
        tile("orario-pausa") { timetableTile(it, inBreak, at(10)) }
        tile("orario-domani") { timetableTile(it, tomorrow, at(15)) }
        tile("orario-vuoto") { timetableTile(it, TimetableMoment.Missing, at(9)) }
        tile("agenda") { agendaTile(it, 5, 1, "Domani") }
        tile("agenda-lunga") { agendaTile(it, 14, 2, "Mercoledì") }
        tile("agenda-senza") { agendaTile(it, 0, 0, null) }
        tile("average") { averageTile(it, 7.42, "Pentamestre" to 7.6) }
        tile("bloccato") { messageTile(it, "BCW+", "BCW Companion richiede BCW+", Route.HOME) }
    }

    @Test
    fun lessonComplication() {
        val now = LessonComplication.content(inLesson, at(9, 20))
        assertEquals("Matematica", now.long)
        assertEquals("Fino alle 09:55 · Aula 12", now.longTitle)
        assertEquals("MAT", now.shortTitle)
        assertEquals(20f / 55, now.value, 0.001f)
        assertEquals(Route.NOW, now.route)

        val pause = LessonComplication.content(inBreak, at(10))
        assertEquals("Intervallo", pause.long)
        assertEquals("Alle 10:05 Storia", pause.longTitle)

        val later = LessonComplication.content(tomorrow, at(15))
        assertEquals("Domani alle 08:00", later.longTitle)
        assertEquals("Dom", later.shortTitle)
        assertEquals("Nessun orario", LessonComplication.content(TimetableMoment.Missing, at(9)).long)
    }

    /** Il testo breve ha al massimo 7 caratteri: di più i quadranti lo tagliano. */
    @Test
    fun complicationPreviews() {
        for (service in listOf(LessonComplication::class.java, NextTestComplication::class.java, AverageComplication::class.java, YearComplication::class.java)) {
            val source = Robolectric.buildService(service).get()
            val short = source.getPreviewData(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
            assertTrue(short.text.getTextAt(context.resources, java.time.Instant.now()).length <= 7)
            assertTrue(source.getPreviewData(ComplicationType.LONG_TEXT) is LongTextComplicationData)
            val ranged = source.getPreviewData(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
            assertTrue(ranged.value in ranged.min..ranged.max)
            assertTrue(short.tapAction != null)
        }
    }
}
