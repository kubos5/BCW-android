package com.bcw.classeviva.platform

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.bcw.classeviva.R
import com.bcw.classeviva.data.DEFAULT_ACCENT
import com.bcw.classeviva.data.Preferences
import com.bcw.classeviva.ui.theme.ColorEngine
import com.bcw.classeviva.ui.theme.hexFromArgb
import com.bcw.classeviva.ui.theme.normalizeHex
import kotlin.math.abs
import kotlin.math.min

/**
 * L'icona dell'app in ognuno dei colori d'accento proposti (`AccentPresets`), come `AppIconColor` dell'app iOS.
 * Ognuna è un `activity-alias` del manifest (`alias`): quello acceso è l'icona che si vede nel launcher.
 */
enum class AppIcon(val accent: String, val alias: String, @param:ColorRes val background: Int, @param:DrawableRes val logo: Int) {
    mattone("#a23e2f", "AppIconMattone", R.color.ic_launcher_mattone_background, R.drawable.ic_launcher_mattone),
    arancio("#c0661b", "AppIconArancio", R.color.ic_launcher_arancio_background, R.drawable.ic_launcher_arancio),
    oro("#9a7b12", "AppIconOro", R.color.ic_launcher_oro_background, R.drawable.ic_launcher_oro),
    verde("#2f7d55", "AppIconVerde", R.color.ic_launcher_verde_background, R.drawable.ic_launcher_verde),
    petrolio("#1f7a80", "AppIconPetrolio", R.color.ic_launcher_petrolio_background, R.drawable.ic_launcher_petrolio),
    blu("#2f6db5", "AppIconBlu", R.color.ic_launcher_blu_background, R.drawable.ic_launcher_blu),
    indaco("#5b5bb0", "AppIconIndaco", R.color.ic_launcher_indaco_background, R.drawable.ic_launcher_indaco),

    /** Quella di serie. Ha il nome dell'attività di prima della 5.0, per non perdere l'icona già sulla Home. */
    viola(DEFAULT_ACCENT, "MainActivity", R.color.ic_launcher_viola_background, R.drawable.ic_launcher_viola),
    rosa("#b8456f", "AppIconRosa", R.color.ic_launcher_rosa_background, R.drawable.ic_launcher_rosa),
    ardesia("#5f6b7a", "AppIconArdesia", R.color.ic_launcher_ardesia_background, R.drawable.ic_launcher_ardesia);

    /** Nel pacchetto del codice, non in quello dell'app: la debug ha il suffisso `.debug`. */
    fun component(context: Context) = ComponentName(context.packageName, "com.bcw.classeviva.$alias")

    companion object {
        val default = viola

        /** Sotto questo croma un colore è quasi grigio: la tonalità non dice niente. */
        private const val GRAY_CHROMA = 16.0

        /**
         * L'icona di un colore d'accento, con la regola dell'app iOS (`AppIconColor.nearest`): quella del suo colore se
         * è tra i proposti; per uno scelto a mano Ardesia se è quasi grigio, altrimenti quella con la tonalità più vicina.
         */
        fun nearest(accent: String): AppIcon {
            val hex = normalizeHex(accent) ?: return default
            entries.firstOrNull { it.accent == hex }?.let { return it }
            val color = ColorEngine.hct(hex)
            if (color.chroma < GRAY_CHROMA) return ardesia
            return entries.filter { it != ardesia }.minBy { icon ->
                val difference = abs(ColorEngine.hct(icon.accent).hue - color.hue) % 360
                min(difference, 360 - difference)
            }
        }
    }
}

/**
 * Icona dinamica (Impostazioni › Aspetto, richiesta dell'utente, come sull'app iOS): l'icona segue il colore del tema.
 * Android non sa cambiare l'icona di un'app: si accende un alias e si spegne l'altro. Si fa quando BCW va in secondo
 * piano, perché il launcher si aggiorna e su alcuni telefoni l'app si chiuderebbe mentre la si usa.
 */
object AppIcons {
    /**
     * Fino ad Android 9 il launcher toglie dalla Home l'icona di un alias spento, invece di passarla a quello acceso
     * (`PackageUpdatedTask` di Launcher3, da Android 10): lì l'icona dinamica è spenta di serie.
     */
    val keepsHomeIcon: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** L'icona che va con le preferenze di adesso. */
    fun wanted(context: Context, preferences: Preferences): AppIcon = when {
        !preferences.dynamicIcon -> AppIcon.default
        preferences.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            AppIcon.nearest(hexFromArgb(context.getColor(android.R.color.system_accent1_500)))
        else -> AppIcon.nearest(preferences.string("accentColor"))
    }

    fun isOn(context: Context, icon: AppIcon): Boolean = when (context.packageManager.getComponentEnabledSetting(icon.component(context))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.default
        else -> false
    }

    /** Accende solo `icon`. Non lascia mai BCW senza un'icona: prima si accende quella nuova, poi si spegne l'altra. */
    fun apply(context: Context, icon: AppIcon) {
        val changes = AppIcon.entries.filter { isOn(context, it) != (it == icon) }.sortedBy { it != icon }
        if (changes.isEmpty()) return
        val manager = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Tutte insieme: il launcher riceve un avviso solo e l'icona sulla Home resta al suo posto.
            manager.setComponentEnabledSettings(changes.map {
                PackageManager.ComponentEnabledSetting(it.component(context), state(it, it == icon), PackageManager.DONT_KILL_APP)
            })
        } else {
            for (change in changes) manager.setComponentEnabledSetting(change.component(context), state(change, change == icon), PackageManager.DONT_KILL_APP)
        }
    }

    /** Lo stato del manifest quando basta: con l'icona di serie non resta niente di cambiato. */
    private fun state(icon: AppIcon, on: Boolean): Int = when {
        on == (icon == AppIcon.default) -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        on -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    /** Chiama `onLeave` quando nessuna schermata di BCW si vede più (non quando una lascia il posto a un'altra). */
    fun whenLeaving(app: Application, onLeave: () -> Unit) = app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        private var visible = 0
        override fun onActivityStarted(activity: Activity) { visible++ }
        override fun onActivityStopped(activity: Activity) {
            visible--
            if (visible == 0 && !activity.isChangingConfigurations) onLeave()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    })
}
