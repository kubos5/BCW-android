package com.bcw.classeviva.ui

import com.bcw.classeviva.ui.shell.PredictiveBack
import org.junit.Assert.assertEquals
import org.junit.Test

/** Le misure del gesto indietro, con i conti di `DefaultCrossActivityBackAnimation` di Android 17 su un Pixel 9 Pro (1280 × 2856 px a 3x). */
class PredictiveBackTest {
    private val width = 1280f
    private val height = 2856f
    private val dp = 3f

    @Test fun closingCardFollowsTheEdge() {
        val margin = 8 * dp
        assertEquals(0f, PredictiveBack.shiftX(width, 1f, fromRight = true, margin), 0f)
        assertEquals(0f, PredictiveBack.shiftX(width, 0f, fromRight = false, margin), 0f)
        // A gesto pieno il lato destro della scheda è a 8 dp dal bordo.
        val x = PredictiveBack.shiftX(width, 1f, fromRight = false, margin)
        val right = width / 2 + x + width * PredictiveBack.scale(1f) / 2
        assertEquals(width - margin, right, 0.01f)
    }

    @Test fun pageBelow() {
        // Con gli angoli del Pixel la pagina sotto parte dal 90%, come misurato sulla registrazione.
        assertEquals(0.9f, PredictiveBack.belowScale(height, 142f), 0.002f)
        assertEquals(0.95f, PredictiveBack.belowScale(height, 0f), 0f)
        assertEquals(96 * dp, PredictiveBack.belowShift(width, 0.9f, 96 * dp), 0f)
        // Su un tablet lo spostamento segue la larghezza.
        assertEquals(2560 * 0.95f * 0.15f, PredictiveBack.belowShift(2560f, 0.95f, 96 * 2f), 0.01f)
    }

    @Test fun flingBounce() {
        assertEquals(-120f, PredictiveBack.flingVelocity(0f, 0f), 0f)
        assertEquals(0f, PredictiveBack.flingVelocity(0f, 1f), 0f)
        assertEquals(-90f, PredictiveBack.flingVelocity(3f, 1f), 0.01f)
        assertEquals(-1000f, PredictiveBack.flingVelocity(100f, 1f), 0f)
        assertEquals(0f, PredictiveBack.flingVelocity(-3f, 1f), 0f)
    }
}
