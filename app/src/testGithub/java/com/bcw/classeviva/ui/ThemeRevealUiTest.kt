package com.bcw.classeviva.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.ui.theme.BCWColors
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.themeColors
import org.junit.Test
import kotlin.math.abs

/**
 * I cerchi dei colori (`ThemeReveal`): più di uno insieme, e la schermata che resta viva da tutte e due le
 * parti. Con il tempo a mano si guarda un fotogramma preciso dell'animazione.
 */
class ThemeRevealUiTest : AppUiHarness() {
    private val mono get() = themeColors(rule.activity, ThemeSettings(monochrome = true), dark = false)
    private fun theme(accent: String) = themeColors(rule.activity, ThemeSettings(accent = accent), dark = false)

    private fun bounds(text: String): Rect = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot

    /** Quanti pixel (uno ogni quattro, in orizzontale e in verticale) hanno esattamente quel colore. */
    private fun Bitmap.count(argb: Int, top: Int = 0, bottom: Int = height): Int {
        var n = 0
        for (y in top until bottom step 4) for (x in 0 until width step 4) if (getPixel(x, y) == argb) n++
        return n
    }

    private fun Bitmap.surface(colors: BCWColors) = count(colors.scheme.surface.toArgb())

    /** Quota di pixel diversi (oltre [tolerance] livelli su un canale) tra due immagini, in una fascia. */
    private fun difference(a: Bitmap, b: Bitmap, top: Int, bottom: Int, tolerance: Int): Double {
        var n = 0
        var total = 0
        for (y in top until bottom step 2) for (x in 0 until a.width step 2) {
            val p = a.getPixel(x, y)
            val q = b.getPixel(x, y)
            if ((0..16 step 8).any { abs((p shr it and 0xFF) - (q shr it and 0xFF)) > tolerance }) n++
            total++
        }
        return n.toDouble() / total
    }

    private fun openColors() {
        settle(3000)
        click("Inizia")
        waitForText("Verde")
        settle(1500)
    }

    /** Un secondo colore scelto mentre il primo cerchio si allarga: si vedono tutti e tre i temi insieme. */
    @Test
    fun circlesInParallel() {
        openColors()
        val before = capture()
        val title = bounds("Scegli i tuoi colori")
        val hero = title.top.toInt() - 60

        text("Verde").performClick()
        settle(48)
        val start = capture()
        save(start, "reveal-01-start")
        // Appena toccato, fuori dal cerchio niente è cambiato: i colori di prima sono proprio quelli.
        val changed = difference(before, start, title.top.toInt(), title.bottom.toInt() + 200, tolerance = 2)
        check(changed < 0.001) { "All'inizio del cerchio i colori di prima cambiano (${changed * 100}% dei pixel)" }

        settle(300)
        text("Viola").performClick()
        settle(250)
        val both = capture()
        save(both, "reveal-02-two")
        val counts = listOf(mono, theme("#2f7d55"), theme(DEFAULT_ACCENT)).map { both.surface(it) }
        check(counts.all { it > 500 }) { "Non si vedono i tre temi insieme: $counts" }

        // Fuori dall'ultimo cerchio la forma in cima continua a girare, con i colori di prima (qui il verde).
        settle(64)
        val moved = capture()
        save(moved, "reveal-03-later")
        val shape = theme("#2f7d55").scheme.primaryContainer.toArgb()
        check(both.count(shape, bottom = hero) > 1000 && moved.count(shape, bottom = hero) > 1000) { "La forma in cima non ha più i colori di prima" }
        check(difference(both, moved, 0, hero, tolerance = 2) > 0.001) { "La forma in cima è ferma" }

        settle(1500)
        val end = capture()
        save(end, "reveal-04-end")
        check(end.surface(theme(DEFAULT_ACCENT)) > 10_000 && end.surface(mono) == 0 && end.surface(theme("#2f7d55")) == 0) { "Alla fine resta un tema di prima" }
        check(model.preferences.string("accentColor") == DEFAULT_ACCENT)
    }

    /**
     * Durante il cerchio i colori nuovi li mette chi disegna, e la schermata si ricompone con il tema nuovo solo
     * alla fine: il passaggio non si deve vedere, né quando il cerchio finisce né subito dopo.
     */
    @Test
    fun sameColorsWhenComposed() {
        openColors()
        val title = bounds("Scegli i tuoi colori").top.toInt()
        for (name in listOf("Verde", "Viola")) {
            text(name).performClick()
            settle(1140)
            compareWithComposed(title, "reveal-11-$name")
        }
        click("Continua")
        waitForText("Com'è la tua app?")
        settle(1500)
        val tone = bounds("Com'è la tua app?").top.toInt()
        for (name in listOf("Scuro", "Chiaro")) {
            text(name).performClick()
            settle(1140)
            compareWithComposed(tone, "reveal-12-$name")
        }
    }

    /** La schermata sotto a [top] (senza la forma, che gira) poco prima della fine del cerchio, subito dopo e a cose fatte. */
    private fun compareWithComposed(top: Int, name: String) {
        val drawn = capture()
        save(drawn, "$name-drawn")
        settle(80)
        val just = capture()
        save(just, "$name-just")
        settle(1500)
        val composed = capture()
        save(composed, "$name-composed")
        for ((image, moment) in listOf(drawn to "dentro al cerchio", just to "appena ricomposta")) {
            val changed = difference(image, composed, top, composed.height, tolerance = 3)
            println("$name, $moment: ${changed * 100}% dei pixel diversi")
            check(changed < 0.002) { "$name: $moment la schermata ha altri colori (${changed * 100}% dei pixel)" }
        }
    }

    /**
     * Al tocco non si ricompone la schermata: sul Pixel 9 Pro la fermava per circa 80 ms prima di ogni cerchio
     * (segnalato dall'utente). Si conta quante funzioni di Compose girano in ogni fotogramma.
     */
    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun tapDoesNotRecomposeEverything() {
        openColors()
        text("Verde").performClick()
        settle(2500)
        var count = 0
        fun frame(): Int {
            count = 0
            rule.mainClock.advanceTimeByFrame()
            return count
        }
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { count++ }
            override fun traceEventEnd() {}
        })
        try {
            val still = List(5) { frame() }.max()
            text("Viola").performClick()
            val tap = frame()
            val moving = List(60) { frame() }.max()
            val end = List(40) { frame() }.max()
            println("Funzioni di Compose per fotogramma: a riposo $still, al tocco $tap, durante il cerchio $moving, alla fine $end")
            check(still == 0) { "A riposo la schermata si ricompone a ogni fotogramma ($still)" }
            check(tap < end / 3) { "Al tocco si ricompone troppo: $tap, contro le $end di tutta la schermata" }
            check(moving < 30) { "Durante il cerchio la schermata si ricompone ($moving)" }
        } finally {
            Composer.setTracer(null)
        }
    }

    /** Tanti colori uno dopo l'altro, più in fretta di quanto un cerchio impieghi: resta l'ultimo. */
    @Test
    fun manyCircles() {
        openColors()
        for (name in listOf("Verde", "Viola", "Blu", "Oro", "Rosa", "Petrolio")) {
            text(name).performClick()
            settle(160)
        }
        save(capture(), "reveal-05-many")
        settle(1500)
        val end = capture()
        check(end.surface(theme("#1f7a80")) > 10_000) { "Alla fine non c'è l'ultimo colore scelto" }
    }

    /** Dal chiaro allo scuro e ritorno prima della fine: i ruoli tornano quelli giusti anche invertendo i toni. */
    @Test
    fun darkAndBack() {
        openColors()
        text("Blu").performClick()
        settle(1800)
        click("Continua")
        waitForText("Com'è la tua app?")
        settle(1500)
        val before = capture()
        val title = bounds("Com'è la tua app?")
        text("Scuro").performClick()
        settle(48)
        val start = capture()
        save(start, "reveal-06-dark-start")
        val changed = difference(before, start, title.top.toInt(), title.bottom.toInt() + 150, tolerance = 2)
        check(changed < 0.001) { "Passando allo scuro i colori di prima cambiano (${changed * 100}% dei pixel)" }
        settle(350)
        save(capture(), "reveal-07-dark")
        text("Chiaro").performClick()
        settle(350)
        save(capture(), "reveal-08-light-again")
        settle(1500)
        check(capture().surface(theme("#2f6db5")) > 10_000) { "Alla fine il tema non è quello chiaro" }
    }

    /** Chiudendo l'introduzione l'app dentro al cerchio si usa subito, e l'introduzione fuori si vede ancora. */
    @Test
    fun appInsideTheCircle() {
        openColors()
        text("Rosa").performClick()
        settle(1800)
        click("Salta")
        waitForText("Saltare l'introduzione?")
        rule.onAllNodesWithText("Salta").fetchSemanticsNodes().size
        // L'ultimo "Salta" è quello del dialogo.
        rule.onAllNodesWithText("Salta").let { it[it.fetchSemanticsNodes().lastIndex] }.performClick()
        settle(450)
        save(capture(), "reveal-09-closing")
        check(!shows("Scegli i tuoi colori")) { "L'introduzione chiusa è ancora nell'albero dell'accessibilità" }
        check(shows("Rivedi l'introduzione")) { "L'accesso non c'è ancora dentro al cerchio" }
        text("Prova la demo").performClick()
        settle(300)
        waitFor("la demo aperta durante il cerchio") { model.phase == Phase.signedIn }
        settle(1500)
        save(capture(), "reveal-10-app")
    }
}
