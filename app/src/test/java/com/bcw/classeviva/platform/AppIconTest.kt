package com.bcw.classeviva.platform

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import com.bcw.classeviva.R
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.MemoryPreferences
import com.bcw.classeviva.data.Preferences
import com.bcw.classeviva.ui.theme.AccentPresets
import com.bcw.classeviva.ui.theme.ColorEngine
import com.bcw.classeviva.ui.theme.ColorStyle
import com.bcw.classeviva.ui.theme.ContrastLevel
import com.bcw.classeviva.ui.theme.hexFromArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** L'icona dell'app nei colori del tema (4.2): colori, scelta e cambio nel launcher. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class AppIconTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Le voci di BCW che il launcher mostra adesso. */
    private fun shown(): List<String> = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName), 0)
        .map { it.activityInfo.name.substringAfterLast('.') }

    private fun preferences(vararg values: Pair<String, Any>) = Preferences(MemoryPreferences()).apply { for ((key, value) in values) if (value is Boolean) set(key, value) else set(key, value as String) }

    /** Un'icona per ogni colore proposto, con i ruoli del suo tema: quella di serie è viola. */
    @Test fun colorsMatchTheme() {
        assertEquals(AccentPresets.map { it.first }, AppIcon.entries.map { it.accent })
        assertEquals(DEFAULT_ACCENT, AppIcon.default.accent)
        val names = R.color::class.java
        for (icon in AppIcon.entries) {
            val roles = ColorEngine.build(icon.accent, ColorStyle.tonalSpot, ContrastLevel.standard).light
            fun color(part: String) = hexFromArgb(context.getColor(names.getField("ic_launcher_${icon.name}_$part").getInt(null)))
            assertEquals(icon.name, listOf("primary-container", "on-surface", "brand").map { hexFromArgb(roles[it]) }, listOf("background", "ink", "brand").map(::color))
            assertEquals(icon.background, names.getField("ic_launcher_${icon.name}_background").getInt(null))
        }
    }

    /** Ogni alias ha l'icona del suo colore e apre l'app vera; l'icona dell'app (recenti, impostazioni di Android) è viola. */
    @Test fun aliasesShowTheirColor() {
        val manager = context.packageManager
        for (icon in AppIcon.entries) {
            val info = manager.getActivityInfo(icon.component(context), PackageManager.MATCH_DISABLED_COMPONENTS)
            assertEquals("com.bcw.classeviva.BCWActivity", info.targetActivity)
            val drawable = context.getDrawable(info.iconResource) as AdaptiveIconDrawable
            val bitmap = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 432, 432)
            drawable.draw(Canvas(bitmap))
            assertEquals(icon.name, hexFromArgb(context.getColor(icon.background)), hexFromArgb(bitmap.getPixel(216, 60)))
            assertTrue("${icon.name}: senza versione a tema", drawable.monochrome != null)
            val dir = File("build/screenshots").apply { mkdirs() }
            FileOutputStream(File(dir, "icona-${icon.name}.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals(manager.getActivityInfo(AppIcon.default.component(context), 0).iconResource, context.applicationInfo.icon)
    }

    @Test fun nearestColor() {
        for (icon in AppIcon.entries) assertEquals(icon, AppIcon.nearest(icon.accent.uppercase()))
        assertEquals(AppIcon.viola, AppIcon.nearest("#8a4fb0"))
        assertEquals(AppIcon.verde, AppIcon.nearest("#00ff66"))
        assertEquals(AppIcon.mattone, AppIcon.nearest("#ff2200"))
        assertEquals(AppIcon.ardesia, AppIcon.nearest("#777777"))
        assertEquals(AppIcon.default, AppIcon.nearest("boh"))
    }

    @Test fun followsTheTheme() {
        assertEquals(AppIcon.viola, AppIcons.wanted(context, preferences()))
        assertEquals(AppIcon.verde, AppIcons.wanted(context, preferences("accentColor" to "#2f7d55")))
        assertEquals(AppIcon.viola, AppIcons.wanted(context, preferences("accentColor" to "#2f7d55", "dynamicIcon" to false)))
        // Con i colori del sistema conta lo sfondo del telefono, non il colore scelto.
        val system = AppIcon.nearest(hexFromArgb(context.getColor(android.R.color.system_accent1_500)))
        assertEquals(system, AppIcons.wanted(context, preferences("accentColor" to "#2f7d55", "dynamicColor" to true)))
    }

    /** Nel launcher BCW c'è sempre, una volta sola, anche se il cambio di prima si era fermato a metà. */
    @Test fun oneIconAtATime() {
        assertEquals(listOf("MainActivity"), shown())
        for (icon in AppIcon.entries + AppIcon.default) {
            AppIcons.apply(context, icon)
            assertEquals(listOf(icon.alias), shown())
        }
        for (icon in AppIcon.entries) assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, context.packageManager.getComponentEnabledSetting(icon.component(context)))
        for (state in listOf(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.COMPONENT_ENABLED_STATE_DISABLED)) {
            for (icon in AppIcon.entries) context.packageManager.setComponentEnabledSetting(icon.component(context), state, PackageManager.DONT_KILL_APP)
            AppIcons.apply(context, AppIcon.rosa)
            assertEquals(listOf("AppIconRosa"), shown())
        }
    }
}
