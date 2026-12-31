package com.bcw.classeviva.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.PathParser
import androidx.graphics.shapes.toPath
import com.bcw.classeviva.R
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.icons.IconPaths
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ciò che i widget disegnano come immagine. Android non carica i caratteri dell'app nei widget (il
 * contesto in cui il launcher li gonfia è ristretto e `TextView` ignora `@font`), quindi i testi in
 * Google Sans Flex sono disegnati qui, come le forme di Material 3 Expressive, l'anello della media e
 * la barra della lezione. Tutto esce come maschera `ALPHA_8` (un byte per pixel) che il widget colora
 * con `ColorFilter.tint`: lo stesso disegno vale per il tema chiaro e per lo scuro, e pesa un quarto di
 * un'immagine a colori. Le misure sono in dp, senza la scala del testo del sistema (come i widget di
 * iOS: lo spazio del widget è fisso).
 */
object WidgetArt {
    /** Un testo disegnato, con le sue misure in dp e se è entrato senza puntini. */
    class Drawn(val bitmap: Bitmap, val widthDp: Float, val heightDp: Float, val fits: Boolean)

    /** Il disegno del carattere: peso, arrotondamento, larghezza in percentuale e dimensione ottica (`null` = quella del testo). */
    data class Face(val weight: Int, val rond: Int, val stretch: Int = 100, val opsz: Int? = null)

    @Volatile private var typeface: Typeface? = null

    private fun typeface(context: Context): Typeface =
        typeface ?: (ResourcesCompat.getFont(context, R.font.google_sans_flex) ?: Typeface.DEFAULT).also { typeface = it }

    private fun density(context: Context) = context.resources.displayMetrics.density

    private fun paint(context: Context, sizeDp: Float, face: Face, tabular: Boolean = false, tracking: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = typeface(context)
            textSize = sizeDp * density(context)
            fontVariationSettings = "'wght' ${face.weight}, 'ROND' ${face.rond}, 'wdth' ${face.stretch}, 'opsz' ${face.opsz?.toFloat() ?: sizeDp.coerceIn(6f, 144f)}"
            if (tabular) fontFeatureSettings = "tnum"
            if (tracking != 0f) letterSpacing = tracking / sizeDp
            color = android.graphics.Color.WHITE
        }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, maxLines: Int, center: Boolean): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
            .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false).setLineSpacing(0f, 1f).build()

    private fun StaticLayout.fits(maxLines: Int): Boolean =
        lineCount <= maxLines && (0 until lineCount).none { getEllipsisCount(it) > 0 }

    /**
     * Testo in Google Sans Flex con gli assi dell'app (`wght`, `ROND`, `wdth`, `opsz`), a capo entro
     * `maxWidthDp` e con i puntini dopo `maxLines` righe. Se non entra si rimpicciolisce fino a
     * `minScale` (come `minimumScaleFactor` di iOS) prima di troncarlo.
     */
    fun text(
        context: Context, text: String, sizeDp: Float, face: Face, maxWidthDp: Float,
        maxLines: Int = 1, center: Boolean = false, tabular: Boolean = false, tracking: Float = 0f,
        strike: Boolean = false, minScale: Float = 1f, tight: Boolean = false,
    ): Drawn {
        val density = density(context)
        val maxWidth = max(1, (maxWidthDp * density).toInt())
        var scale = 1f
        var paint = paint(context, sizeDp, face, tabular, tracking)
        var layout = layout(text, paint, maxWidth, maxLines, center)
        while (!layout.fits(maxLines) && scale - 0.05f >= minScale - 0.001f) {
            scale -= 0.05f
            paint = paint(context, sizeDp * scale, face, tabular, tracking)
            layout = layout(text, paint, maxWidth, maxLines, center)
        }
        paint.isStrikeThruText = strike
        val fits = layout.fits(maxLines)
        val lineWidth = (0 until layout.lineCount).maxOfOrNull { ceil(layout.getLineWidth(it)).toInt() } ?: 1
        val w = min(maxWidth, max(1, lineWidth + 2))
        // Stretto (numeri dentro una forma): solo l'altezza dei segni, senza lo spazio sopra e sotto.
        var top = 0
        var h = max(1, layout.height)
        if (tight && layout.lineCount == 1) {
            val bounds = android.graphics.Rect()
            paint.getTextBounds(text, 0, text.length, bounds)
            val baseline = layout.getLineBaseline(0)
            top = (baseline + bounds.top).coerceIn(0, h - 1)
            h = max(1, (baseline + bounds.bottom).coerceAtMost(h) - top)
        }
        // Centrato: si ridisegna largo quanto il testo, così l'immagine si centra da sola.
        val drawn = if (center && w < maxWidth) layout(text, paint, w, maxLines, true) else layout
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bitmap)
        canvas.translate(0f, -top.toFloat())
        drawn.draw(canvas)
        return Drawn(bitmap, w / density, h / density, fits)
    }

    /** Larghezza naturale di un testo su una riga, in dp. */
    fun width(context: Context, text: String, sizeDp: Float, face: Face, tabular: Boolean = false, tracking: Float = 0f): Float =
        (Layout.getDesiredWidth(text, paint(context, sizeDp, face, tabular, tracking)) + 2) / density(context)

    /** Quanto scende il testo sotto la linea di base, in dp (per allineare testi di misure diverse). */
    fun descent(context: Context, sizeDp: Float, face: Face): Float =
        paint(context, sizeDp, face).fontMetrics.descent / density(context)

    /** Altezza di una riga di testo, in dp (come la disegna `text`). */
    fun lineHeight(context: Context, sizeDp: Float, face: Face): Float {
        val metrics = paint(context, sizeDp, face).fontMetrics
        return (metrics.descent - metrics.ascent) / density(context)
    }

    /** Altezza di una riga nel carattere di sistema in grassetto (il tempo che manca, un `Chronometer`), in dp. */
    fun systemLineHeight(context: Context, sizeDp: Float): Float {
        val metrics = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = sizeDp * density(context)
        }.fontMetrics
        return (metrics.descent - metrics.ascent) / density(context)
    }

    /** Un'icona Material Symbols dagli stessi tracciati dell'app (riquadro 0 -960 960 960). */
    fun icon(context: Context, name: String, sizeDp: Float): Bitmap {
        val px = max(1, (sizeDp * density(context)).roundToInt())
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ALPHA_8)
        val data = IconPaths.paths[name] ?: return bitmap
        val path = runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: return bitmap
        val box = IconPaths.viewBoxes[name]
        val matrix = Matrix()
        if (box != null) {
            matrix.setTranslate(-box[0], -box[1])
            matrix.postScale(px / box[2], px / box[3])
        } else {
            matrix.setTranslate(0f, 960f)
            matrix.postScale(px / 960f, px / 960f)
        }
        path.transform(matrix)
        Canvas(bitmap).drawPath(path, fill())
        return bitmap
    }

    /** Una forma di Material 3 Expressive ("cookie9Sided", "sunny"…), piena, grande `sizeDp`. */
    fun shape(context: Context, name: String, sizeDp: Float): Bitmap {
        val px = max(1, (sizeDp * density(context)).roundToInt())
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ALPHA_8)
        val path = ShapeNames.polygon(name).toPath(Path())
        path.transform(Matrix().apply { setScale(px.toFloat(), px.toFloat()) })
        Canvas(bitmap).drawPath(path, fill())
        return bitmap
    }

    /** Un rettangolo con gli angoli `radiusDp` (per una pillola, metà dell'altezza). */
    fun roundRect(context: Context, widthDp: Float, heightDp: Float, radiusDp: Float): Bitmap {
        val density = density(context)
        val w = max(1, (widthDp * density).roundToInt())
        val h = max(1, (heightDp * density).roundToInt())
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val r = min(radiusDp * density, min(w, h) / 2f)
        Canvas(bitmap).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, fill())
        return bitmap
    }

    /**
     * L'anello della media come `RingShape` di iOS (indicatore circolare di M3 Expressive): con
     * `track` la traccia dopo lo spazio, altrimenti l'arco dell'avanzamento (0..1) dall'alto in senso
     * orario, ondulato se abbastanza lungo e liscio agli estremi.
     */
    fun ring(context: Context, sizeDp: Float, lineDp: Float, progress: Float, track: Boolean, wavy: Boolean = true): Bitmap {
        val density = density(context)
        val px = max(1, (sizeDp * density).roundToInt())
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ALPHA_8)
        val size = sizeDp.toDouble()
        val line = lineDp.toDouble()
        val r = (size - line) / 2 - if (size >= 60) 3 else 0
        val start = -PI / 2
        val gap = (line * 1.1 + 4) / r
        val end = start + progress.coerceIn(0f, 1f) * 2 * PI
        val path = Path()
        fun point(angle: Double, radius: Double) = Pair(((size / 2 + radius * cos(angle)) * density).toFloat(), ((size / 2 + radius * sin(angle)) * density).toFloat())
        fun arc(from: Double, to: Double) {
            val steps = max(8, ((to - from) * r / 1.5).toInt())
            for (i in 0..steps) {
                val (x, y) = point(from + (to - from) * i / steps, r)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }
        if (track) {
            if (progress >= 0.999f) return bitmap
            val from = if (progress > 0) end + gap else start
            val to = start + 2 * PI - if (progress > 0) gap else 0.0
            if (to <= from) return bitmap
            arc(from, to)
        } else {
            if (progress <= 0f) return bitmap
            val to = if (progress >= 0.999f) start + 2 * PI else end
            val wavelength = max(16.0, size / 4)
            val length = (to - start) * r
            val ramp = if (wavy) waveRamp(length, wavelength) else 0.0
            if (ramp <= 0) {
                arc(start, to)
            } else {
                val amplitude = min(3.0, size / 40) * ramp
                val steps = max(8, ceil(length / 1.5).toInt())
                for (i in 0..steps) {
                    val t = start + (to - start) * i / steps
                    val s = (t - start) * r
                    val fade = minOf(1.0, s / wavelength, (length - s) / wavelength)
                    val (x, y) = point(t, r + amplitude * fade * sin(s / wavelength * 2 * PI))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
            }
        }
        Canvas(bitmap).drawPath(path, stroke(lineDp * density))
        return bitmap
    }

    /**
     * La barra di avanzamento lineare di M3 Expressive, larga `widthDp`: con `track` la traccia
     * dopo lo spazio, altrimenti l'indicatore ondulato fino a `progress` (0..1).
     */
    fun bar(context: Context, widthDp: Float, lineDp: Float, progress: Float, track: Boolean): Bitmap {
        val density = density(context)
        val amplitude = 1.6
        val heightDp = lineDp + amplitude * 2 + 1
        val w = max(1, (widthDp * density).roundToInt())
        val h = max(1, (heightDp * density).roundToInt())
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val p = progress.coerceIn(0f, 1f).toDouble()
        val inset = lineDp / 2.0
        val length = widthDp - lineDp.toDouble()
        val end = inset + length * p
        val center = heightDp / 2
        val path = Path()
        if (track) {
            val from = if (p > 0) end + lineDp + 3 else inset
            if (from >= inset + length) return bitmap
            path.moveTo((from * density).toFloat(), (center * density).toFloat())
            path.lineTo(((inset + length) * density).toFloat(), (center * density).toFloat())
        } else {
            if (p <= 0) return bitmap
            val wavelength = 14.0
            val span = end - inset
            val ramp = waveRamp(span, wavelength)
            val steps = max(4, ceil(span / 1.0).toInt())
            for (i in 0..steps) {
                val s = span * i / steps
                val fade = minOf(1.0, s / wavelength, (span - s) / wavelength)
                val y = center + amplitude * ramp * fade * sin(s / wavelength * 2 * PI)
                val x = ((inset + s) * density).toFloat()
                if (i == 0) path.moveTo(x, (y * density).toFloat()) else path.lineTo(x, (y * density).toFloat())
            }
        }
        Canvas(bitmap).drawPath(path, stroke(lineDp * density))
        return bitmap
    }

    /** L'onda cresce tra 1 e 1,5 lunghezze d'onda (`WaveRamp` di iOS): un tratto corto resta liscio. */
    private fun waveRamp(length: Double, wavelength: Double): Double = ((length / wavelength - 1) / 0.5).coerceIn(0.0, 1.0)

    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = android.graphics.Color.WHITE }

    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = android.graphics.Color.WHITE
    }
}
