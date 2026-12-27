package com.bcw.classeviva.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.SimulatedBilling
import com.bcw.classeviva.data.timetable.EntryKind
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.ui.AppUiHarness
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.bcwColors
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.normalized
import com.bcw.classeviva.widget.WidgetKind
import com.bcw.classeviva.widget.WidgetPreview
import com.bcw.classeviva.widget.WidgetSnapshot
import com.bcw.classeviva.widget.Widgets
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.robolectric.annotation.Config

/**
 * Le schermate per la pagina del Play Store: l'app vera (la build del Play Store, con BCW+) nella demo, in
 * scuro e in viola, ferma a lunedì 25 gennaio 2027 alle 10:40. Girano solo con `BCW_STORE_SHOTS=1`, e
 * salvano i PNG in `app/build/screenshots`; a comporle è `tools/grafica` (vedi il suo LEGGIMI).
 */
@Config(sdk = [35], qualifiers = "w384dp-h832dp-night-xxxhdpi")
abstract class StoreShots : AppUiHarness() {
    protected val monday: LocalDate = LocalDate.of(2027, 1, 25)
    protected val now: LocalDateTime = monday.atTime(10, 40)

    /** Altezza in dp della barra di stato: lo spazio resta vuoto, a disegnarla è chi compone. */
    protected open val statusBar = 40

    /** L'orologio va fermato prima che l'app parta (l'attività si apre con la regola di `AppUiHarness`). */
    @get:Rule(order = -1)
    val clock = object : ExternalResource() {
        override fun before() {
            assumeTrue("Solo per rifare le schermate: BCW_STORE_SHOTS=1", System.getenv("BCW_STORE_SHOTS") == "1")
            Dates.clock = { now }
        }

        override fun after() {
            Dates.clock = { LocalDateTime.now() }
        }
    }

    @Before
    fun unlockPlus() {
        rule.runOnUiThread {
            PlusStore.init(rule.activity) { onOwnership -> SimulatedBilling(onOwnership).also { it.arrive() } }
            model.preferences.set("appearance", "dark")
            model.preferences.set("subjectNames", JsonObject(NAMES.map { (from, to) -> normalized(from) to JsonPrimitive(to) }.toMap()))
        }
        settle(500)
        rule.runOnUiThread { PlusStore.isPaywallPresented = false }
        fakeSystemBars(statusBar, 24)
    }

    /** La demo con l'orario già pronto: le lezioni della demo, con aule e intervallo. */
    protected fun openDemo() {
        startDemo()
        rule.runOnUiThread { model.timetable.importEntries(timetable(), replacing = true) }
        waitFor("materie") { model.subjects.isNotEmpty() }
        settle(1500)
        check(PlusStore.isUnlocked)
    }

    protected fun tab(name: String): SemanticsNodeInteraction = rule.onAllNodes(hasText(name) and hasClickAction()).onLast()

    protected fun openTab(name: String) {
        tab(name).performClick()
        settle(1500)
    }

    protected fun accent(hex: String) {
        rule.runOnUiThread { model.preferences.set("accentColor", hex) }
        settle(1500)
        Thread.sleep(300)
        settle(800)
    }

    /** Una parte della schermata, tra due testi (compresi), con il margine attorno in dp. */
    protected fun part(name: String, first: String, last: String, side: Int, above: Int, below: Int) {
        settle(800)
        val density = rule.activity.resources.displayMetrics.density
        val top = rule.onAllNodesWithText(first).onFirst().fetchSemanticsNode().boundsInRoot.top - above * density
        val bottom = rule.onAllNodesWithText(last).onFirst().fetchSemanticsNode().boundsInRoot.bottom + below * density
        val image = capture()
        val x = (side * density).toInt()
        save(Bitmap.createBitmap(image, x, top.toInt(), image.width - 2 * x, (bottom - top).toInt()), name)
    }

    /** Un widget vero alla misura data, con i dati dell'app, senza sfondo attorno. */
    protected fun widget(name: String, kind: WidgetKind, size: DpSize) {
        val context = rule.activity
        val settings = ThemeSettings.from(model.preferences)
        lateinit var snapshot: WidgetSnapshot
        rule.runOnUiThread { snapshot = WidgetSnapshot.from(model, bcwColors(context, settings, false), bcwColors(context, settings, true)) }
        val remote = kotlinx.coroutines.runBlocking { Widgets.render(context, kind, WidgetPreview(snapshot, frozen = true), size) }
        rule.runOnUiThread {
            val density = context.resources.displayMetrics.density
            val w = (size.width.value * density).toInt()
            val h = (size.height.value * density).toInt()
            val frame = FrameLayout(context)
            frame.addView(remote.apply(context, frame), FrameLayout.LayoutParams(w, h))
            frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            frame.layout(0, 0, w, h)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            frame.draw(Canvas(bitmap))
            save(bitmap, name)
        }
    }

    protected companion object {
        /** I nomi scelti in Tu › Materie e docenti (5.0): quelli del registro sono lunghi e tutti in maiuscolo. */
        val NAMES = listOf(
            "ITALIANO" to "Italiano", "LINGUA E CULTURA LATINA" to "Latino", "MATEMATICA" to "Matematica", "FISICA" to "Fisica",
            "LINGUA E CULTURA STRANIERA (INGLESE)" to "Inglese", "STORIA" to "Storia", "FILOSOFIA" to "Filosofia",
            "SCIENZE NATURALI" to "Scienze", "DISEGNO E STORIA DELL'ARTE" to "Arte", "SCIENZE MOTORIE E SPORTIVE" to "Motoria",
            "RELIGIONE CATTOLICA" to "Religione",
        )
        private val TEACHERS = listOf(
            "Bianchi Laura", "Bianchi Laura", "Rossi Giorgio", "Rossi Giorgio", "Smith Jane", "Verdi Andrea", "Verdi Andrea",
            "Galli Francesca", "Moretti Paolo", "Conti Marco", "De Luca Anna",
        )
        private val ROOMS = mapOf(3 to "Lab. Fisica", 7 to "Lab. Scienze", 8 to "Aula disegno", 9 to "Palestra")
        /** Le ore della demo (`DemoTransport.timetable`), indici in `NAMES`; il martedì segue gli orari delle sue verifiche. */
        private val WEEK = listOf(
            listOf(2, 2, 0, 4, 5, 9), listOf(4, 1, 7, 3, 6, 8), listOf(2, 4, 0, 0, 7, 10), listOf(3, 2, 5, 6, 1, 8), listOf(4, 0, 2, 7, 9, 6),
        )
        private val STARTS = listOf(8 * 60, 9 * 60, 10 * 60, 11 * 60 + 15, 12 * 60 + 15, 13 * 60 + 15)

        fun timetable(): List<TimetableEntry> = WEEK.flatMapIndexed { day, row ->
            row.mapIndexed { hour, subject ->
                TimetableEntry(
                    weekday = day + 1, start = STARTS[hour], end = STARTS[hour] + 60, title = NAMES[subject].second,
                    subjectId = 101L + subject, teacher = TEACHERS[subject], room = ROOMS[subject] ?: "A12",
                )
            } + TimetableEntry(weekday = day + 1, start = 11 * 60, end = 11 * 60 + 15, kind = EntryKind.breakTime, title = "Intervallo")
        }
    }
}
