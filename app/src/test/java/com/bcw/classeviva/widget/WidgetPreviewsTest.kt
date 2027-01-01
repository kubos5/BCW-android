package com.bcw.classeviva.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Le anteprime nella scelta dei widget (`WidgetPreviews`), con il codice di Android 16 che le salva su
 * disco: `setWidgetPreview` risponde di sì anche quando poi il salvataggio fallisce.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetPreviewsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sample = WidgetPreviews.sample(LocalDate.of(2026, 11, 9))

    /** Aspetta un lavoro che passa anche dal thread principale (qui è quello della prova). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> await(block: suspend () -> T): T {
        val work = CoroutineScope(Dispatchers.IO).async { block() }
        val end = System.currentTimeMillis() + 60_000
        while (!work.isCompleted && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        check(work.isCompleted) { "Il widget non si compone" }
        return work.getCompleted()
    }

    private fun themed(dark: Boolean): Context = themedContext(context, dark)

    private fun draw(views: RemoteViews, dark: Boolean, width: Int, height: Int): Bitmap {
        val frame = FrameLayout(themed(dark))
        frame.addView(views.apply(themed(dark), frame), FrameLayout.LayoutParams(width, height))
        frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, width, height)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { frame.draw(Canvas(it)) }
    }

    /** Scrive e rilegge l'anteprima come `AppWidgetService` di Android 16 (metodi nascosti di `RemoteViews`). */
    private fun saveAndLoad(views: RemoteViews): RemoteViews {
        val output = Class.forName("android.util.proto.ProtoOutputStream")
        val input = Class.forName("android.util.proto.ProtoInputStream")
        val out = output.getConstructor().newInstance()
        RemoteViews::class.java.getMethod("writePreviewToProto", Context::class.java, output).invoke(views, context, out)
        val bytes = output.getMethod("getBytes").invoke(out) as ByteArray
        return RemoteViews::class.java.getMethod("createPreviewFromProto", Context::class.java, input)
            .invoke(null, context, input.getConstructor(ByteArray::class.java).newInstance(bytes)) as RemoteViews
    }

    @Test
    fun androidSavesThePublishedPreviews() {
        for (kind in WidgetKind.entries) {
            val loaded = saveAndLoad(await { WidgetPreviews.views(context, kind, sample) })
            for (dark in listOf(false, true)) {
                val widget = await { WidgetPreviews.picture(context, kind, sample, dark) }
                // Nello spazio della sua misura l'anteprima riletta è il widget, nel tema giusto.
                val shown = draw(loaded, dark, widget.width, widget.height)
                File("build/screenshots").mkdirs()
                File("build/screenshots/widget-picker-${kind.name}-${if (dark) "dark" else "light"}.png").outputStream().use {
                    // Più alta del widget, come nelle celle di certi launcher: sopra e sotto c'è il suo colore.
                    draw(loaded, dark, widget.width, widget.height * 9 / 8).compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                var different = 0
                for (y in 60 until widget.height - 60 step 3) for (x in 60 until widget.width - 60 step 3) if (shown.getPixel(x, y) != widget.getPixel(x, y)) different++
                assertEquals(0, different, "$kind ${if (dark) "scuro" else "chiaro"}: l'anteprima non è il widget")
            }
        }
    }

    /** Le immagini di `android:previewImage`: ci sono per ogni widget, chiare e scure, e sono aggiornate. */
    @Test
    fun previewImagesMatchTheWidgets() {
        val write = System.getenv("BCW_WIDGET_PREVIEWS") == "1"
        for (kind in WidgetKind.entries) for (dark in listOf(false, true)) {
            // Angoli di 24 dp: prima di Android 12 il launcher non li arrotonda da sé.
            val widget = WidgetPreviews.rounded(await { WidgetPreviews.picture(context, kind, sample, dark) }, 24 * context.resources.displayMetrics.density)
            val file = File("src/main/res/drawable-${if (dark) "night-" else ""}xxhdpi/widget_preview_${if (kind == WidgetKind.nextTest) "next_test" else kind.name}.webp")
            if (write) {
                file.outputStream().use { widget.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, it) }
                continue
            }
            val saved = BitmapFactory.decodeFile(file.path)
            assertTrue(saved != null && saved.width == widget.width && saved.height == widget.height, "$file: misura sbagliata, da rifare con BCW_WIDGET_PREVIEWS=1")
            var different = 0
            var count = 0
            for (y in 0 until widget.height step 3) for (x in 0 until widget.width step 3) {
                count++
                val a = widget.getPixel(x, y)
                val b = saved.getPixel(x, y)
                if (listOf(0, 8, 16, 24).any { abs((a shr it and 255) - (b shr it and 255)) > 24 }) different++
            }
            assertTrue(different < count / 200, "$file: il widget è cambiato, da rifare con BCW_WIDGET_PREVIEWS=1")
        }
        assumeTrue("Immagini riscritte", !write)
    }
}
