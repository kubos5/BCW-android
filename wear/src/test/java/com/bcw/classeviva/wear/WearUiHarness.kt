package com.bcw.classeviva.wear

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * BCW Companion vera (`MainActivity`) sulla JVM con Robolectric, su uno schermo rotondo da 192 dp, con gli aiuti
 * comuni alle prove dell'interfaccia: tocchi, attese e screenshot in `wear/build/screenshots`, ritagliati in tondo
 * come li mostra l'orologio. Come nelle prove dell'app per il telefono il tempo avanza a mano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = WearUiHarness.SMALL)
abstract class WearUiHarness {
    companion object {
        /** Schermo rotondo piccolo (Pixel Watch 41 mm) e grande (45 mm). */
        const val SMALL = "it-w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav"
        const val LARGE = "it-w233dp-h233dp-small-notlong-round-watch-xhdpi-keyshidden-nonav"
    }

    /** La dimensione del testo scelta nelle impostazioni dell'orologio. */
    protected open val fontScale = 1f

    @get:Rule(order = 0)
    val textSize = object : ExternalResource() {
        override fun before() = RuntimeEnvironment.setFontScale(fontScale)
    }

    /** Nell'app WorkManager parte con androidx.startup, che Robolectric non avvia. */
    @get:Rule(order = 0)
    val workManager = object : ExternalResource() {
        override fun before() {
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext(), Configuration.Builder().build())
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    protected val model get() = (rule.activity.application as CompanionApplication).model

    protected fun settle(ms: Long = 1000) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** Cambia uno stato dell'app dal thread principale e aspetta che lo schermo lo segua. */
    protected fun act(change: () -> Unit) {
        rule.runOnUiThread { change(); Snapshot.sendApplyNotifications() }
        settle()
    }

    protected fun waitFor(what: String, seconds: Int = 20, condition: () -> Boolean) {
        repeat(seconds * 10) {
            if (condition()) return
            Thread.sleep(50)
            settle(100)
        }
        error("Non è successo: $what")
    }

    protected fun exists(value: String, substring: Boolean = false): Boolean =
        rule.onAllNodesWithText(value, substring = substring).fetchSemanticsNodes().isNotEmpty()

    protected fun text(value: String): SemanticsNodeInteraction = rule.onAllNodesWithText(value).onFirst()

    /** La lista in vista: quella della pagina davanti, nel dialogo aperto se c'è. */
    private fun list(): SemanticsNodeInteraction {
        val lists = rule.onAllNodes(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val index = lists.fetchSemanticsNodes().indexOfLast { it.boundsInRoot.left >= 0 && it.boundsInRoot.width > 0 }
        return lists[index]
    }

    /** Porta in vista una voce della lista: `performScrollToNode` non trova gli elementi di una `TransformingLazyColumn`. */
    protected fun reveal(value: String) {
        for (index in 0 until 120) {
            if (runCatching { list().performScrollToIndex(index) }.isFailure) break
            settle(100)
            if (!exists(value)) continue
            settle(300)
            // Al centro dello schermo, dove il tocco arriva di sicuro: vicino ai bordi la voce è rimpicciolita o fuori.
            repeat(8) {
                val height = rule.activity.window.decorView.height
                val center = text(value).fetchSemanticsNode().boundsInRoot.center.y
                if (center in height * 0.25f..height * 0.75f) return
                list().performTouchInput {
                    val move = (center - height / 2f).coerceIn(-height * 0.3f, height * 0.3f)
                    swipe(this.center + Offset(0f, move / 2), this.center - Offset(0f, move / 2), 500)
                }
                settle(700)
            }
            return
        }
        error("Non trovo \"$value\" nella lista")
    }

    /** Porta in vista una voce della lista e la tocca. */
    protected fun tap(value: String, wait: Long = 1000) {
        reveal(value)
        text(value).performClick()
        settle(wait)
    }

    /** Scorre la lista in vista verso l'alto di mezza schermata circa. */
    protected fun scroll(times: Int = 1) = repeat(times) {
        list().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f, durationMillis = 400) }
        settle(700)
    }

    protected fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle(800)
    }

    /** Un collegamento da una notifica, un riquadro o una complicazione ad app aperta. */
    protected fun open(route: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Route.link(route)))
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent) }
        settle()
    }

    /** Disegna tutte le finestre in un'immagine rotonda, su uno sfondo grigio per vedere il bordo dello schermo. */
    protected fun shot(name: String, wait: Long = 600) {
        if (wait > 0) settle(wait)
        val decor = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF606060.toInt())
        canvas.clipPath(android.graphics.Path().apply { addOval(0f, 0f, decor.width.toFloat(), decor.height.toFloat(), android.graphics.Path.Direction.CW) })
        rule.runOnUiThread {
            for (view in rootViews()) {
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                canvas.save()
                canvas.translate(location[0].toFloat(), location[1].toFloat())
                view.draw(canvas)
                canvas.restore()
            }
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun rootViews(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        val names = global.javaClass.getMethod("getViewRootNames").invoke(global) as Array<String>
        return names.mapNotNull { global.javaClass.getMethod("getRootView", String::class.java).invoke(global, it) as? View }
    }
}
