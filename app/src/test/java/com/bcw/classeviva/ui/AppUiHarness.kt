package com.bcw.classeviva.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.MainActivity
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * L'app vera (MainActivity) sulla JVM con Robolectric, con gli aiuti comuni alle prove dell'interfaccia
 * delle due build (`AppUiTest` per quella GitHub, `PlayStoreUiTest` per quella del Play Store): tocchi,
 * attese, scorrimento e screenshot in `app/build/screenshots`. Le animazioni infinite (forme che ruotano,
 * indicatori) non lasciano mai la UI "ferma": il tempo avanza a mano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
abstract class AppUiHarness {
    /** Nell'app WorkManager parte con androidx.startup, che Robolectric non avvia. */
    @get:Rule(order = 0)
    val workManager = object : ExternalResource() {
        override fun before() {
            // Resta inizializzato tra una prova e l'altra (stessa JVM).
            if (!WorkManager.isInitialized()) WorkManager.initialize(ApplicationProvider.getApplicationContext(), Configuration.Builder().build())
        }
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    protected val model get() = (rule.activity.application as BCWApplication).model

    /**
     * Niente avviso delle versioni nuove: il controllo vero di GitHub aprirebbe il suo foglio sopra le
     * schermate delle prove (parte quando si entra in un account, dopo questo).
     */
    @org.junit.Before
    fun noUpdateAlerts() {
        rule.runOnUiThread { model.preferences.set("updateAlerts", false) }
        com.bcw.classeviva.widget.Widgets.publishesPreviews = false
    }

    protected fun settle(ms: Long = 1500) {
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /**
     * Disegna tutte le finestre (l'attività, i fogli, i menu) in un'immagine, nella loro posizione.
     * La cattura di Compose aspetterebbe un nuovo fotogramma, che con il tempo fermo non arriva.
     */
    protected fun shot(name: String, wait: Long = 800) {
        if (wait > 0) settle(wait)
        save(capture(), name)
    }

    protected fun save(bitmap: Bitmap, name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Suppress("UNCHECKED_CAST")
    protected fun rootViews(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        val names = global.javaClass.getMethod("getViewRootNames").invoke(global) as Array<String>
        return names.mapNotNull { global.javaClass.getMethod("getRootView", String::class.java).invoke(global, it) as? View }
    }

    /**
     * Barre di sistema finte (in Robolectric sono alte 0): servono per vedere come si comportano
     * fogli e pagine con la barra di stato e quella di navigazione di un telefono vero.
     */
    protected fun fakeSystemBars(topDp: Int = 40, bottomDp: Int = 24) {
        rule.runOnUiThread {
            val d = rule.activity.resources.displayMetrics.density
            val insets = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, (topDp * d).toInt(), 0, 0))
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, (bottomDp * d).toInt()))
                .build().toWindowInsets()!!
            for (view in rootViews()) view.dispatchApplyWindowInsets(insets)
        }
    }

    protected fun capture(): Bitmap {
        val decor = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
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
        return bitmap
    }

    protected fun text(value: String): SemanticsNodeInteraction = rule.onAllNodesWithText(value).onFirst()

    protected fun shows(value: String, substring: Boolean = false) =
        rule.onAllNodesWithText(value, substring = substring).fetchSemanticsNodes().isNotEmpty()

    /** Aspetta una condizione (dati caricati in background). */
    protected fun waitFor(what: String, seconds: Int = 20, condition: () -> Boolean) {
        repeat(seconds * 10) {
            if (condition()) return
            Thread.sleep(50)
            settle(100)
        }
        error("Non è successo: $what")
    }

    /** Aspetta che compaia un testo (la generazione dell'orario, un foglio che si apre). */
    protected fun waitForText(value: String, seconds: Int = 20) {
        repeat(seconds * 10) {
            if (rule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(50)
            settle(100)
        }
        error("«$value» non è comparso")
    }

    /** Tocca un pulsante con questa descrizione, aspettando che ci sia. */
    protected fun clickDescription(value: String) {
        waitFor("pulsante «$value»") { rule.onAllNodesWithContentDescription(value).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithContentDescription(value).onFirst().performClick()
        settle()
    }

    protected fun click(value: String) {
        waitForText(value)
        text(value).performClick()
        settle()
    }

    /** Il pulsante della schermata di BCW+: il prezzo ha uno spazio unificatore prima di "€". */
    protected val unlockLabel get() = "Sblocca per ${com.bcw.classeviva.data.PlusStore.price}"

    protected fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /**
     * La lista da scorrere per arrivare a una voce: quella che la contiene, se la voce è già composta
     * (le pagine sotto e le schede nascoste hanno altre liste), altrimenti la più grande sullo schermo.
     */
    protected fun listFor(target: SemanticsMatcher): SemanticsNodeInteraction {
        fun interaction(node: androidx.compose.ui.semantics.SemanticsNode): SemanticsNodeInteraction {
            val bounds = node.boundsInRoot
            return rule.onAllNodes(SemanticsMatcher("lista ${node.id}") { it.id == node.id && it.boundsInRoot == bounds } and hasScrollToIndexAction()).onFirst()
        }
        var parent = rule.onAllNodes(target).fetchSemanticsNodes().firstOrNull()?.parent
        while (parent != null) {
            if (androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex in parent.config) return interaction(parent)
            parent = parent.parent
        }
        val lists = rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
        val biggest = lists.lastOrNull { node -> lists.none { it.boundsInRoot.width * it.boundsInRoot.height > node.boundsInRoot.width * node.boundsInRoot.height } }
            ?: return rule.onAllNodes(hasScrollToIndexAction()).onLast()
        return interaction(biggest)
    }

    /**
     * Scorre la lista fino alla voce con quel testo (gli indici cambiano quando si aggiungono gruppi).
     * Solo a scatti (`performScrollToIndex`, come `scrollToItem`): `performScrollToNode` e `performScrollTo`
     * scorrono con un'animazione che, con l'orologio fermo, non finisce mai e blocca la prova. Si va avanti
     * una voce alla volta finché quella cercata è sopra la barra di navigazione; se è finita sopra lo
     * schermo si torna indietro di uno.
     */
    protected fun scrollTo(text: String) = scrollTo(hasText(text), "«$text»")

    protected fun scrollTo(matcher: SemanticsMatcher, label: String) {
        val list = listFor(matcher)
        val area = list.fetchSemanticsNode().boundsInRoot
        val bottom = area.bottom - with(rule.density) { 140.dp.toPx() }
        fun target() = rule.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()
        // Le voci composte ma fuori dallo schermo (precaricate dalla lista) hanno limiti vuoti.
        fun visible() = target()?.boundsInRoot?.takeIf { it.height > 0f && it.top >= area.top }
        var index = 0
        list.performScrollToIndex(0)
        settle(300)
        while (true) {
            val before = visible()
            if (before != null && before.bottom <= bottom) break
            check(index < 80) { "$label non c'è nella lista" }
            if (runCatching { list.performScrollToIndex(index + 1) }.isFailure) break
            settle(300)
            if (before != null && visible() == null) {
                list.performScrollToIndex(index)
                settle(300)
                break
            }
            index += 1
        }
        check(target() != null) { "$label non c'è nella lista" }
        settle()
    }

    /** "Salta introduzione" e la conferma del dialogo (4.1). */
    protected fun skipIntro() {
        click("Salta introduzione")
        waitForText("Saltare l'introduzione?")
        click("Salta")
        settle(1000)
    }

    /** Salta l'introduzione e apre la demo. */
    protected fun startDemo() {
        settle(3000)
        skipIntro()
        click("Prova la demo")
        // I compiti del modulo Compiti arrivano da homeworks/index e compaiono nell'agenda comune.
        waitFor("dati della demo") {
            model.grades.isNotEmpty() && model.agenda.isNotEmpty() && model.notices.isNotEmpty() &&
                model.agenda.any { it.isFromHomeworkModule }
        }
        settle(1000)
    }

    /** I widget si compongono su un altro thread: qualche giro per lasciarli disegnare. */
    protected fun widgetsSettle() {
        repeat(4) {
            settle(600)
            Thread.sleep(250)
        }
    }

    /**
     * I widget veri (Glance) composti come li riceverebbe il launcher e disegnati in un foglio per tipo,
     * alle misure della galleria, sullo sfondo della schermata Home chiara o scura (come la galleria dei
     * widget di iOS). Stampa anche quanta memoria occupano le immagini di ogni widget.
     */
    protected fun widgetSheet(name: String, kind: com.bcw.classeviva.widget.WidgetKind, preview: com.bcw.classeviva.widget.WidgetPreview, dark: Boolean) {
        val context = rule.activity
        val sizes = kind.sizes
        val views = sizes.map { size ->
            kotlinx.coroutines.runBlocking { com.bcw.classeviva.widget.Widgets.render(context, kind, preview, size) }
        }
        rule.runOnUiThread {
            val config = android.content.res.Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    (if (dark) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO)
            }
            val themed = context.createConfigurationContext(config)
            val density = context.resources.displayMetrics.density
            val gap = (16 * density).toInt()
            val widths = sizes.map { (it.width.value * density).toInt() }
            val heights = sizes.map { (it.height.value * density).toInt() }
            val bitmap = Bitmap.createBitmap(widths.sum() + gap * (sizes.size + 1), heights.max() + gap * 2, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(if (dark) 0xFF1C2430.toInt() else 0xFFC9D6E6.toInt())
            var x = gap
            sizes.forEachIndexed { index, _ ->
                val remote = views[index]
                val memory = runCatching { android.widget.RemoteViews::class.java.getMethod("estimateMemoryUsage").invoke(remote) as Int }.getOrNull()
                println("Widget $name ${sizes[index]}: immagini ${memory?.let { it / 1024 }} KB")
                val frame = android.widget.FrameLayout(themed)
                val view = remote.apply(themed, frame)
                frame.addView(view, android.widget.FrameLayout.LayoutParams(widths[index], heights[index]))
                frame.measure(View.MeasureSpec.makeMeasureSpec(widths[index], View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(heights[index], View.MeasureSpec.EXACTLY))
                frame.layout(0, 0, widths[index], heights[index])
                canvas.save()
                canvas.translate(x.toFloat(), gap.toFloat())
                frame.draw(canvas)
                canvas.restore()
                x += widths[index] + gap
            }
            save(bitmap, name)
        }
    }

    /** Lunedì 9 novembre 2026 alle 9:20: la seconda lezione dell'esempio è in corso. */
    protected val widgetMorning = java.time.LocalDateTime.of(2026, 11, 9, 9, 20)
}
