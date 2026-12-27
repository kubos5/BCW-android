package com.bcw.classeviva.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.R
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.platform.LiveUpdates
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.widget.WidgetKind
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Le schermate del telefono (vedi `StoreShots`). */
class PhoneShots : StoreShots() {
    @Test
    fun screens() {
        openDemo()
        shot("store-dashboard")
        openTab("Voti")
        shot("store-grades")
        openTab("Orario")
        clickDescription("Vista Giorno")
        shot("store-day")
    }

    @Test
    fun plan() {
        openDemo()
        openTab("Tu")
        scrollTo("Piano di studio")
        click("Piano di studio")
        waitForText("Domani")
        // Il primo avviso esce in alto: sotto la barra restano quello della settimana dopo e i giorni.
        listFor(hasText("Oggi")).performScrollToIndex(1)
        shot("store-plan")
    }

    /** "E se prendessi…" con un 9 di matematica nel pentamestre: solo la card, su uno schermo alto perché ci stia tutta. */
    @Test
    @Config(qualifiers = "w384dp-h1500dp-night-xxxhdpi")
    fun simulator() {
        openDemo()
        openTab("Voti")
        click("Pentamestre")
        scrollTo("E se prendessi…")
        click("E se prendessi…")
        settle(800)
        click("Arte")
        settle(800)
        rule.onAllNodesWithText("Matematica").onLast().performClick()
        settle(500)
        repeat(8) {
            plus().performClick()
            settle(200)
        }
        click("Aggiungi questo voto")
        part("store-whatif", "E se prendessi…", "Azzera", side = 16, above = 19, below = 26)
    }

    /** Il "+" del voto: l'ultimo pulsante alla destra del valore. */
    private fun plus(): SemanticsNodeInteraction {
        val label = rule.onAllNodesWithText("Voto").fetchSemanticsNodes().last().boundsInRoot
        val node = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.center.y > label.top - 20 && it.boundsInRoot.center.y < label.bottom + 20 }.maxBy { it.boundsInRoot.right }
        return rule.onAllNodes(SemanticsMatcher("più") { it.id == node.id }).onFirst()
    }

    @Test
    fun widgets() {
        openDemo()
        widget("store-widget-timetable", WidgetKind.timetable, DpSize(344.dp, 184.dp))
        widget("store-widget-timetable-tall", WidgetKind.timetable, DpSize(344.dp, 330.dp))
        widget("store-widget-average-wide", WidgetKind.average, DpSize(344.dp, 166.dp))
        widget("store-widget-now", WidgetKind.now, DpSize(166.dp, 166.dp))
        widget("store-widget-average", WidgetKind.average, DpSize(166.dp, 166.dp))
        widget("store-widget-test", WidgetKind.nextTest, DpSize(166.dp, 166.dp))
        widget("store-widget-agenda", WidgetKind.agenda, DpSize(344.dp, 166.dp))
    }

    @Test
    fun themes() {
        openDemo()
        openTab("Orario")
        for ((hex, name) in AccentPresets) {
            accent(hex)
            shot("store-theme-${name.substringBefore(' ').lowercase()}", wait = 300)
        }
    }

    /** L'aggiornamento in tempo reale della lezione, come lo disegna Android 16 (il sistema, non l'app). */
    @Test
    @Config(sdk = [36], qualifiers = "w384dp-h832dp-night-xxxhdpi")
    fun lesson() {
        openDemo()
        val context = rule.activity
        shadowOf(context.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val millis = Dates.epochMillis(now)
        android.os.SystemClock.setCurrentTimeMillis(millis)
        rule.runOnUiThread {
            val plan = LivePlan.of(LiveUpdates.items(model, monday, showsByDefault = true))!!
            val source = Class.forName("com.bcw.classeviva.platform.LiveUpdates\$Source").declaredConstructors.maxBy { it.parameterCount }
                .apply { isAccessible = true }.newInstance(plan, 0L, false, monday)
            LiveUpdates::class.java.declaredMethods.first { it.name == "post" }.apply { isAccessible = true }.invoke(LiveUpdates, context, model, source, millis)
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            val notification = shadowOf(manager).allNotifications.last()
            val builder = android.app.Notification.Builder.recoverBuilder(context, notification)
            val frame = FrameLayout(context)
            frame.addView(builder.createBigContentView().apply(context, frame))
            pixelLook(frame)
            val width = (360 * context.resources.displayMetrics.density).toInt()
            frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            frame.layout(0, 0, width, frame.measuredHeight)
            val bitmap = Bitmap.createBitmap(width, frame.measuredHeight, Bitmap.Config.ARGB_8888)
            frame.draw(Canvas(bitmap))
            save(bitmap, "store-live")
        }
    }

    /** Robolectric ha l'aspetto di Android senza marca: sui Pixel i testi sono in Google Sans Flex e i pulsanti non tutti in maiuscolo. */
    private fun pixelLook(view: View) {
        if (view is ViewGroup) for (i in 0 until view.childCount) pixelLook(view.getChildAt(i))
        if (view !is TextView) return
        view.isAllCaps = false
        val font = androidx.core.content.res.ResourcesCompat.getFont(view.context, R.font.google_sans_flex) ?: return
        view.typeface = Typeface.create(font, if (view.id == android.R.id.title) 650 else 450, false)
    }
}
