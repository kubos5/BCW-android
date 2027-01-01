package com.bcw.classeviva.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.R
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.util.Dates
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Le anteprime nella scelta dei widget del launcher, come la galleria dei widget di iOS. Sono due:
 * - `android:previewImage` (`res/drawable-xxhdpi` e `-night-xxhdpi`, `widget_preview_<tipo>`): immagini
 *   dell'esempio nel tema di serie, che ci sono sempre, anche prima di aprire BCW e prima di Android 15.
 *   Le rifà `WidgetPreviewsTest`;
 * - da Android 15 quelle pubblicate dall'app (`publish`), nel tema scelto in BCW, che le sostituiscono.
 */
object WidgetPreviews {
    /** Spento nelle prove dell'interfaccia: lì le anteprime non servono e occupano il compositore. */
    @Volatile var enabled = true

    /** Cambia quando cambia il modo di fare le anteprime: chi aggiorna l'app le rifà. */
    private const val FORMAT = 2
    private const val RETRY_MS = 30 * 60_000L
    private var job: Job? = null

    /** L'esempio fermo a lunedì alle 9:20: la seconda lezione è in corso, con il tempo che manca scritto. */
    fun sample(monday: java.time.LocalDate = Dates.startOfWeek(Dates.today())): WidgetPreview =
        WidgetPreview(WidgetSnapshot.sample(monday.atTime(9, 20)), frozen = true)

    /** Le pubblica poco dopo l'apertura dell'app, se servono. */
    fun publishLater(context: Context) {
        // Una sola attesa alla volta: tornando spesso nell'app non se ne accumulano altre.
        if (Build.VERSION.SDK_INT < 35 || job?.isActive == true) return
        val app = context.applicationContext
        job = Widgets.model(app).scope.launch {
            delay(5_000)
            if (enabled) runCatching { publish(app) }
        }
    }

    /**
     * Pubblica le anteprime se sono cambiate versione o tema, o se Android non le ha: `setWidgetPreview`
     * risponde subito, ma le salva dopo e, se non ci riesce o i dati vanno persi, non lo dice. Ne accetta
     * circa due all'ora per widget: se ne rifiuta una si riprova alla prossima apertura. `force` le rifà
     * comunque (prove).
     */
    suspend fun publish(context: Context, force: Boolean = false) {
        if (Build.VERSION.SDK_INT < 35) return
        val manager = AppWidgetManager.getInstance(context) ?: return
        val settings = withContext(Dispatchers.Main) { ThemeSettings.from(Widgets.model(context).preferences) }
        val key = "$FORMAT|${BuildConfig.VERSION_CODE}|$settings"
        val store = context.getSharedPreferences("widget-previews", Context.MODE_PRIVATE)
        val changed = force || store.getString("key", null) != key
        val kinds = if (changed) WidgetKind.entries else missing(context, manager)
        if (kinds.isEmpty()) return
        // Con lo stesso tema ma senza anteprime (Android non le ha salvate) non si riprova a ogni apertura.
        val now = System.currentTimeMillis()
        if (!changed && now - store.getLong("at", 0) in 0 until RETRY_MS) return
        store.edit().putLong("at", now).apply()
        val sample = sample()
        var published = true
        for (kind in kinds) {
            val ok = manager.setWidgetPreview(ComponentName(context, kind.receiver), AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN, views(context, kind, sample))
            published = published && ok
        }
        if (published) store.edit().putString("key", key).apply()
    }

    /** I widget per cui Android non ha un'anteprima pubblicata. */
    @RequiresApi(35)
    private fun missing(context: Context, manager: AppWidgetManager): List<WidgetKind> {
        val saved = manager.getInstalledProvidersForPackage(context.packageName, null)
            .filter { it.generatedPreviewCategories and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }.map { it.provider.className }
        return WidgetKind.entries.filter { it.receiver.name !in saved }
    }

    /**
     * L'anteprima da dare ad Android: il widget disegnato in due immagini, chiara e scura, sullo sfondo
     * del widget (`layout/widget_preview`). Non le `RemoteViews` di Glance: da Android 16 le anteprime si
     * salvano su disco con i nomi delle risorse, e quelle di Glance hanno viste con un id creato al
     * momento, senza nome. Il salvataggio falliva in silenzio e nella scelta dei widget c'era solo
     * l'icona (segnalato dall'utente).
     */
    @RequiresApi(Build.VERSION_CODES.S)
    suspend fun views(context: Context, kind: WidgetKind, preview: WidgetPreview): RemoteViews {
        val light = picture(context, kind, preview, dark = false)
        val dark = picture(context, kind, preview, dark = true)
        // Angoli dei widget anche nelle immagini: restano giusti se il launcher non ritaglia lo sfondo.
        val radius = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) * light.width / (kind.previewSize.width.value * context.resources.displayMetrics.density)
        return RemoteViews(context.packageName, R.layout.widget_preview).apply {
            setImageViewBitmap(R.id.widget_preview_light, rounded(light, radius))
            setImageViewBitmap(R.id.widget_preview_dark, rounded(dark, radius))
            setColorStateList(
                android.R.id.background, "setBackgroundTintList",
                ColorStateList.valueOf(background(light)), ColorStateList.valueOf(background(dark)),
            )
        }
    }

    /** Il widget disegnato in un'immagine, con gli angoli vivi: al massimo 3 pixel per dp. */
    suspend fun picture(context: Context, kind: WidgetKind, preview: WidgetPreview, dark: Boolean): Bitmap {
        val themed = themedContext(context, dark)
        val size = kind.previewSize
        val views = Widgets.render(themed, kind, preview, size)
        // Le viste si creano e si disegnano sul thread principale, un widget alla volta.
        return withContext(Dispatchers.Main) {
            val density = themed.resources.displayMetrics.density
            val scale = minOf(1f, 3f / density)
            val width = (size.width.value * density).roundToInt()
            val height = (size.height.value * density).roundToInt()
            val frame = FrameLayout(themed)
            frame.addView(views.apply(themed, frame), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            frame.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            frame.layout(0, 0, width, height)
            Bitmap.createBitmap((width * scale).roundToInt(), (height * scale).roundToInt(), Bitmap.Config.ARGB_8888).also {
                val canvas = Canvas(it)
                canvas.scale(scale, scale)
                frame.draw(canvas)
            }
        }
    }

    /** L'immagine con gli angoli arrotondati ([radius] in pixel). */
    fun rounded(picture: Bitmap, radius: Float): Bitmap = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888).also {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(it).drawRoundRect(0f, 0f, picture.width.toFloat(), picture.height.toFloat(), radius, radius, paint)
    }

    /** Il colore dello sfondo del widget, letto in cima all'immagine (il contenuto sta nel margine). */
    fun background(picture: Bitmap): Int = picture.getPixel(picture.width / 2, 2)
}
