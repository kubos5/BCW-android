package com.bcw.classeviva.ui.shell

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DrawFilter
import android.graphics.Matrix
import android.graphics.Matrix44
import android.graphics.NinePatch
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.fonts.Font
import android.graphics.text.MeasuredText
import android.os.Build
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import com.bcw.classeviva.ui.theme.ColorSwap

/**
 * Un canvas che disegna su un altro cambiando i colori del tema ([swap]): la stessa interfaccia, con lo
 * stesso stato e nello stesso istante, con i colori di prima (vedi [ThemeReveal]).
 *
 * Dice di non essere accelerato, anche se [target] lo è: così i livelli di Compose, invece di passare il
 * loro `RenderNode` già registrato (con i colori dentro), ripetono i comandi uno per uno e passano di qui.
 * Il disegno finisce comunque alla GPU. In cambio qui non arrivano le ombre dei livelli, l'effetto
 * elastico dello scorrimento e l'onda del tocco di Android.
 *
 * I gradienti restano con i loro colori (uno `Shader` non si può rileggere), e fino ad Android 9 anche le
 * icone, perché il colore di un filtro si legge solo da Android 10.
 */
@Suppress("DEPRECATION")
internal class RecolorCanvas : Canvas() {
    private var output: Canvas? = null
    private var swap: ColorSwap? = null
    private val target: Canvas get() = checkNotNull(output) { "RecolorCanvas senza un canvas su cui disegnare" }
    private val filters = HashMap<Pair<Int, BlendMode>, ColorFilter>()
    private var fixed = 0
    private var floor = 0

    /** Disegna su [canvas] con i colori cambiati da [colors]. */
    inline fun with(canvas: Canvas, colors: ColorSwap, draw: () -> Unit) {
        output = canvas
        floor = canvas.saveCount
        if (swap !== colors) filters.clear()
        swap = colors
        try {
            draw()
        } finally {
            output = null
        }
    }

    /** Ciò che si disegna in [draw] ha colori suoi, che non dipendono dal tema (i campioni dei colori). */
    inline fun keepingColors(draw: () -> Unit) {
        fixed++
        try {
            draw()
        } finally {
            fixed--
        }
    }

    private fun color(argb: Int): Int = if (fixed > 0) argb else swap?.map(argb) ?: argb

    private fun filter(filter: ColorFilter?): ColorFilter? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || filter !is BlendModeColorFilter) return filter
        val mapped = color(filter.color)
        return if (mapped == filter.color) filter else filters.getOrPut(mapped to filter.mode) { BlendModeColorFilter(mapped, filter.mode) }
    }

    /** Esegue [draw] con i colori di [paint] cambiati, e poi li rimette: il `Paint` è di chi disegna. */
    private inline fun painted(paint: Paint?, draw: () -> Unit) {
        if (paint == null) return draw()
        val color = paint.color
        val filter = paint.colorFilter
        val newColor = color(color)
        val newFilter = filter(filter)
        if (newColor != color) paint.color = newColor
        if (newFilter !== filter) paint.colorFilter = newFilter
        try {
            draw()
        } finally {
            if (newColor != color) paint.color = color
            if (newFilter !== filter) paint.colorFilter = filter
        }
    }

    override fun isHardwareAccelerated() = false

    // MARK: - Disegno, con i colori cambiati

    override fun drawColor(color: Int) { target.drawColor(color(color)) }
    override fun drawColor(color: Int, mode: PorterDuff.Mode) { target.drawColor(color(color), mode) }
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawColor(color: Int, mode: BlendMode) { target.drawColor(color(color), mode) }
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawColor(color: Long) = drawColor(android.graphics.Color.toArgb(color))
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawColor(color: Long, mode: BlendMode) = drawColor(android.graphics.Color.toArgb(color), mode)
    override fun drawRGB(r: Int, g: Int, b: Int) = drawColor(android.graphics.Color.rgb(r, g, b))
    override fun drawARGB(a: Int, r: Int, g: Int, b: Int) = drawColor(android.graphics.Color.argb(a, r, g, b))
    override fun drawArc(oval: RectF, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) = painted(paint) { target.drawArc(oval, startAngle, sweepAngle, useCenter, paint) }
    override fun drawArc(left: Float, top: Float, right: Float, bottom: Float, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) = painted(paint) { target.drawArc(left, top, right, bottom, startAngle, sweepAngle, useCenter, paint) }
    override fun drawBitmap(bitmap: Bitmap, left: Float, top: Float, paint: Paint?) = painted(paint) { target.drawBitmap(bitmap, left, top, paint) }
    override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) = painted(paint) { target.drawBitmap(bitmap, src, dst, paint) }
    override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: Rect, paint: Paint?) = painted(paint) { target.drawBitmap(bitmap, src, dst, paint) }
    override fun drawBitmap(bitmap: Bitmap, matrix: Matrix, paint: Paint?) = painted(paint) { target.drawBitmap(bitmap, matrix, paint) }
    override fun drawBitmapMesh(bitmap: Bitmap, meshWidth: Int, meshHeight: Int, verts: FloatArray, vertOffset: Int, colors: IntArray?, colorOffset: Int, paint: Paint?) = painted(paint) { target.drawBitmapMesh(bitmap, meshWidth, meshHeight, verts, vertOffset, colors, colorOffset, paint) }
    override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) = painted(paint) { target.drawCircle(cx, cy, radius, paint) }
    override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = painted(paint) { target.drawLine(startX, startY, stopX, stopY, paint) }
    override fun drawLines(pts: FloatArray, offset: Int, count: Int, paint: Paint) = painted(paint) { target.drawLines(pts, offset, count, paint) }
    override fun drawLines(pts: FloatArray, paint: Paint) = painted(paint) { target.drawLines(pts, paint) }
    override fun drawOval(oval: RectF, paint: Paint) = painted(paint) { target.drawOval(oval, paint) }
    override fun drawOval(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = painted(paint) { target.drawOval(left, top, right, bottom, paint) }
    override fun drawPaint(paint: Paint) = painted(paint) { target.drawPaint(paint) }
    @RequiresApi(Build.VERSION_CODES.S)
    override fun drawPatch(patch: NinePatch, dst: Rect, paint: Paint?) = painted(paint) { target.drawPatch(patch, dst, paint) }
    @RequiresApi(Build.VERSION_CODES.S)
    override fun drawPatch(patch: NinePatch, dst: RectF, paint: Paint?) = painted(paint) { target.drawPatch(patch, dst, paint) }
    override fun drawPath(path: Path, paint: Paint) = painted(paint) { target.drawPath(path, paint) }
    override fun drawPoint(x: Float, y: Float, paint: Paint) = painted(paint) { target.drawPoint(x, y, paint) }
    override fun drawPoints(pts: FloatArray?, offset: Int, count: Int, paint: Paint) = painted(paint) { target.drawPoints(pts, offset, count, paint) }
    override fun drawPoints(pts: FloatArray, paint: Paint) = painted(paint) { target.drawPoints(pts, paint) }
    override fun drawRect(rect: RectF, paint: Paint) = painted(paint) { target.drawRect(rect, paint) }
    override fun drawRect(r: Rect, paint: Paint) = painted(paint) { target.drawRect(r, paint) }
    override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = painted(paint) { target.drawRect(left, top, right, bottom, paint) }
    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) = painted(paint) { target.drawRoundRect(rect, rx, ry, paint) }
    override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) = painted(paint) { target.drawRoundRect(left, top, right, bottom, rx, ry, paint) }
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawDoubleRoundRect(outer: RectF, outerRx: Float, outerRy: Float, inner: RectF, innerRx: Float, innerRy: Float, paint: Paint) = painted(paint) { target.drawDoubleRoundRect(outer, outerRx, outerRy, inner, innerRx, innerRy, paint) }
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawDoubleRoundRect(outer: RectF, outerRadii: FloatArray, inner: RectF, innerRadii: FloatArray, paint: Paint) = painted(paint) { target.drawDoubleRoundRect(outer, outerRadii, inner, innerRadii, paint) }
    @RequiresApi(Build.VERSION_CODES.S)
    override fun drawGlyphs(glyphIds: IntArray, glyphIdOffset: Int, positions: FloatArray, positionOffset: Int, glyphCount: Int, font: Font, paint: Paint) = painted(paint) { target.drawGlyphs(glyphIds, glyphIdOffset, positions, positionOffset, glyphCount, font, paint) }
    override fun drawText(text: CharArray, index: Int, count: Int, x: Float, y: Float, paint: Paint) = painted(paint) { target.drawText(text, index, count, x, y, paint) }
    override fun drawText(text: String, x: Float, y: Float, paint: Paint) = painted(paint) { target.drawText(text, x, y, paint) }
    override fun drawText(text: String, start: Int, end: Int, x: Float, y: Float, paint: Paint) = painted(paint) { target.drawText(text, start, end, x, y, paint) }
    override fun drawText(text: CharSequence, start: Int, end: Int, x: Float, y: Float, paint: Paint) = painted(paint) { target.drawText(text, start, end, x, y, paint) }
    override fun drawTextOnPath(text: CharArray, index: Int, count: Int, path: Path, hOffset: Float, vOffset: Float, paint: Paint) = painted(paint) { target.drawTextOnPath(text, index, count, path, hOffset, vOffset, paint) }
    override fun drawTextOnPath(text: String, path: Path, hOffset: Float, vOffset: Float, paint: Paint) = painted(paint) { target.drawTextOnPath(text, path, hOffset, vOffset, paint) }
    override fun drawTextRun(text: CharArray, index: Int, count: Int, contextIndex: Int, contextCount: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) = painted(paint) { target.drawTextRun(text, index, count, contextIndex, contextCount, x, y, isRtl, paint) }
    override fun drawTextRun(text: CharSequence, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) = painted(paint) { target.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint) }
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawTextRun(text: MeasuredText, start: Int, end: Int, contextStart: Int, contextEnd: Int, x: Float, y: Float, isRtl: Boolean, paint: Paint) = painted(paint) { target.drawTextRun(text, start, end, contextStart, contextEnd, x, y, isRtl, paint) }
    override fun drawVertices(mode: VertexMode, vertexCount: Int, verts: FloatArray, vertOffset: Int, texs: FloatArray?, texOffset: Int, colors: IntArray?, colorOffset: Int, indices: ShortArray?, indexOffset: Int, indexCount: Int, paint: Paint) = painted(paint) { target.drawVertices(mode, vertexCount, verts, vertOffset, texs, texOffset, colors, colorOffset, indices, indexOffset, indexCount, paint) }

    // MARK: - Stato, posizione e ritaglio: del canvas vero

    override fun save(): Int = target.save()
    /** Non è più nell'SDK, ma nel sistema c'è e l'onda del tocco (`RippleDrawable`) salva così: R8 non deve toglierlo. */
    @Keep
    @Suppress("unused", "UNUSED_PARAMETER")
    fun save(saveFlags: Int): Int = target.save()
    override fun saveLayer(bounds: RectF?, paint: Paint?): Int = target.saveLayer(bounds, paint)
    override fun saveLayer(left: Float, top: Float, right: Float, bottom: Float, paint: Paint?): Int = target.saveLayer(left, top, right, bottom, paint)
    override fun saveLayerAlpha(bounds: RectF?, alpha: Int): Int = target.saveLayerAlpha(bounds, alpha)
    override fun saveLayerAlpha(left: Float, top: Float, right: Float, bottom: Float, alpha: Int): Int = target.saveLayerAlpha(left, top, right, bottom, alpha)
    // Con i flag e con `Region.Op` sono deprecati, ma è di questi che si serve il canvas di Compose.
    @Deprecated("Deprecated in Java")
    override fun saveLayer(bounds: RectF?, paint: Paint?, saveFlags: Int): Int = target.saveLayer(bounds, paint, saveFlags)
    @Deprecated("Deprecated in Java")
    override fun saveLayer(left: Float, top: Float, right: Float, bottom: Float, paint: Paint?, saveFlags: Int): Int = target.saveLayer(left, top, right, bottom, paint, saveFlags)
    @Deprecated("Deprecated in Java")
    override fun saveLayerAlpha(bounds: RectF?, alpha: Int, saveFlags: Int): Int = target.saveLayerAlpha(bounds, alpha, saveFlags)
    @Deprecated("Deprecated in Java")
    override fun saveLayerAlpha(left: Float, top: Float, right: Float, bottom: Float, alpha: Int, saveFlags: Int): Int = target.saveLayerAlpha(left, top, right, bottom, alpha, saveFlags)
    override fun restore() { target.restore() }
    override fun getSaveCount(): Int = target.saveCount
    /** Mai sotto il livello di partenza: lì ci sono i ritagli di chi ha chiamato [with]. */
    override fun restoreToCount(saveCount: Int) { if (saveCount >= floor) target.restoreToCount(saveCount) }
    override fun translate(dx: Float, dy: Float) { target.translate(dx, dy) }
    override fun scale(sx: Float, sy: Float) { target.scale(sx, sy) }
    override fun rotate(degrees: Float) { target.rotate(degrees) }
    override fun skew(sx: Float, sy: Float) { target.skew(sx, sy) }
    override fun concat(matrix: Matrix?) { target.concat(matrix) }
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun concat(m: Matrix44?) { target.concat(m) }
    override fun setMatrix(matrix: Matrix?) { target.setMatrix(matrix) }
    @Deprecated("Deprecated in Java")
    override fun getMatrix(ctm: Matrix) { target.getMatrix(ctm) }
    override fun clipRect(rect: RectF): Boolean = target.clipRect(rect)
    override fun clipRect(rect: Rect): Boolean = target.clipRect(rect)
    override fun clipRect(left: Float, top: Float, right: Float, bottom: Float): Boolean = target.clipRect(left, top, right, bottom)
    override fun clipRect(left: Int, top: Int, right: Int, bottom: Int): Boolean = target.clipRect(left, top, right, bottom)
    @Deprecated("Deprecated in Java")
    override fun clipRect(rect: RectF, op: Region.Op): Boolean = target.clipRect(rect, op)
    @Deprecated("Deprecated in Java")
    override fun clipRect(rect: Rect, op: Region.Op): Boolean = target.clipRect(rect, op)
    @Deprecated("Deprecated in Java")
    override fun clipRect(left: Float, top: Float, right: Float, bottom: Float, op: Region.Op): Boolean = target.clipRect(left, top, right, bottom, op)
    override fun clipOutRect(rect: RectF): Boolean = target.clipOutRect(rect)
    override fun clipOutRect(rect: Rect): Boolean = target.clipOutRect(rect)
    override fun clipOutRect(left: Float, top: Float, right: Float, bottom: Float): Boolean = target.clipOutRect(left, top, right, bottom)
    override fun clipOutRect(left: Int, top: Int, right: Int, bottom: Int): Boolean = target.clipOutRect(left, top, right, bottom)
    override fun clipPath(path: Path): Boolean = target.clipPath(path)
    @Deprecated("Deprecated in Java")
    override fun clipPath(path: Path, op: Region.Op): Boolean = target.clipPath(path, op)
    override fun clipOutPath(path: Path): Boolean = target.clipOutPath(path)
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun clipShader(shader: Shader) { target.clipShader(shader) }
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun clipOutShader(shader: Shader) { target.clipOutShader(shader) }
    override fun getClipBounds(bounds: Rect): Boolean = target.getClipBounds(bounds)
    @Deprecated("Deprecated in Java")
    override fun quickReject(rect: RectF, type: EdgeType): Boolean = target.quickReject(rect, type)
    @Deprecated("Deprecated in Java")
    override fun quickReject(path: Path, type: EdgeType): Boolean = target.quickReject(path, type)
    @Deprecated("Deprecated in Java")
    override fun quickReject(left: Float, top: Float, right: Float, bottom: Float, type: EdgeType): Boolean = target.quickReject(left, top, right, bottom, type)
    @RequiresApi(Build.VERSION_CODES.R)
    override fun quickReject(rect: RectF): Boolean = target.quickReject(rect)
    @RequiresApi(Build.VERSION_CODES.R)
    override fun quickReject(path: Path): Boolean = target.quickReject(path)
    @RequiresApi(Build.VERSION_CODES.R)
    override fun quickReject(left: Float, top: Float, right: Float, bottom: Float): Boolean = target.quickReject(left, top, right, bottom)
    override fun getWidth(): Int = target.width
    override fun getHeight(): Int = target.height
    override fun getDensity(): Int = target.density
    override fun setDensity(density: Int) { target.density = density }
    override fun getMaximumBitmapWidth(): Int = target.maximumBitmapWidth
    override fun getMaximumBitmapHeight(): Int = target.maximumBitmapHeight
    override fun isOpaque(): Boolean = target.isOpaque
    override fun getDrawFilter(): DrawFilter? = target.drawFilter
    override fun setDrawFilter(filter: DrawFilter?) { target.drawFilter = filter }
    /** Un livello già registrato, con i colori dentro: si disegna com'è (i livelli di Compose non passano di qui). */
    @RequiresApi(Build.VERSION_CODES.Q)
    override fun drawRenderNode(renderNode: RenderNode) { target.drawRenderNode(renderNode) }
    override fun drawPicture(picture: Picture) { target.drawPicture(picture) }
    override fun drawPicture(picture: Picture, dst: RectF) { target.drawPicture(picture, dst) }
    override fun drawPicture(picture: Picture, dst: Rect) { target.drawPicture(picture, dst) }
}
