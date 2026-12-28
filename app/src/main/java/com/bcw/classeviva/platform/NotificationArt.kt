package com.bcw.classeviva.platform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.PathParser
import androidx.graphics.shapes.toPath
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.icons.IconPaths
import com.bcw.classeviva.ui.theme.BCWColors

/** Le forme di Material 3 Expressive delle notifiche in diretta ("Lezione in corso", download di Gemma). */
internal object NotificationArt {
    /**
     * Una forma di lato `size` nel colore `accent`, con dentro ciò che disegna `content` (nel colore che gli viene
     * dato). Con `outlined` ha un bordo del colore della superficie, per stare sulla barra.
     */
    fun shape(name: String, colors: BCWColors, accent: Color, size: Int, outlined: Boolean = false, content: (Canvas, Int) -> Unit): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val path = ShapeNames.polygon(name).toPath(Path())
        val inset = if (outlined) size * 0.08f else 0f
        path.transform(Matrix().apply {
            setScale(size - inset * 2, size - inset * 2)
            postTranslate(inset, inset)
        })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (outlined) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = inset * 2
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = colors.scheme.surface.toArgb()
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.FILL
        }
        paint.color = accent.toArgb()
        canvas.drawPath(path, paint)
        content(canvas, colors.scheme.surface.toArgb())
        return bitmap
    }

    /** Un'icona Material Symbols (tracciato 960 × 960) di lato `side` al centro di un'immagine di lato `size`. */
    fun icon(canvas: Canvas, name: String, side: Float, size: Int, color: Int) {
        val data = IconPaths.paths[name] ?: return
        val path = runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: return
        val scale = side / 960f
        path.transform(Matrix().apply {
            setTranslate(0f, 960f)
            postScale(scale, scale)
            postTranslate((size - side) / 2f, (size - side) / 2f)
        })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }
}
