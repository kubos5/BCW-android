package com.bcw.classeviva.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate as drawRotate
import androidx.compose.ui.graphics.drawscope.scale as drawScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.bcw.classeviva.ui.theme.Theme
import androidx.graphics.shapes.toPath

/** Forme di Material 3 Expressive per nome (le stesse di `js/shapes.js` e `MaterialShape` dell'app). */
object ShapeNames {
    fun polygon(name: String): RoundedPolygon = when (name) {
        "circle" -> MaterialShapes.Circle
        "square" -> MaterialShapes.Square
        "slanted" -> MaterialShapes.Slanted
        "arch" -> MaterialShapes.Arch
        "fan" -> MaterialShapes.Fan
        "arrow" -> MaterialShapes.Arrow
        "semiCircle" -> MaterialShapes.SemiCircle
        "oval" -> MaterialShapes.Oval
        "pill" -> MaterialShapes.Pill
        "triangle" -> MaterialShapes.Triangle
        "diamond" -> MaterialShapes.Diamond
        "clamShell" -> MaterialShapes.ClamShell
        "pentagon" -> MaterialShapes.Pentagon
        "gem" -> MaterialShapes.Gem
        "verySunny" -> MaterialShapes.VerySunny
        "sunny" -> MaterialShapes.Sunny
        "cookie4Sided" -> MaterialShapes.Cookie4Sided
        "cookie6Sided" -> MaterialShapes.Cookie6Sided
        "cookie7Sided" -> MaterialShapes.Cookie7Sided
        "cookie9Sided" -> MaterialShapes.Cookie9Sided
        "cookie12Sided" -> MaterialShapes.Cookie12Sided
        "ghostish" -> MaterialShapes.Ghostish
        "clover4Leaf" -> MaterialShapes.Clover4Leaf
        "clover8Leaf" -> MaterialShapes.Clover8Leaf
        "burst" -> MaterialShapes.Burst
        "softBurst" -> MaterialShapes.SoftBurst
        "boom" -> MaterialShapes.Boom
        "softBoom" -> MaterialShapes.SoftBoom
        "flower" -> MaterialShapes.Flower
        "puffy" -> MaterialShapes.Puffy
        "puffyDiamond" -> MaterialShapes.PuffyDiamond
        "pixelCircle" -> MaterialShapes.PixelCircle
        "pixelTriangle" -> MaterialShapes.PixelTriangle
        "bun" -> MaterialShapes.Bun
        "heart" -> MaterialShapes.Heart
        else -> MaterialShapes.Circle
    }

    @Composable
    fun shape(name: String): Shape = polygon(name).toShape()

    val all = listOf("cookie12Sided", "clover4Leaf", "softBurst", "sunny", "cookie7Sided", "flower", "puffy", "gem")
}

/** Contenuto al centro di una forma espressiva piena (es. icone di stato, avatar, voti). */
@Composable
fun Shaped(
    shape: String,
    fill: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().rotate(rotation).clip(ShapeNames.shape(shape)).background(fill))
        content()
    }
}

/**
 * Il contorno di una forma di Material a distanza fissa, che ne segue la sagoma anche nelle rientranze
 * (petali, biscotti): la forma è gonfiata di `distance`, non ingrandita (come `MaterialShapeOutline` di
 * iOS 4.1: la stessa forma più grande si allontanava dove la forma rientra). Si disegna attorno alla forma
 * grande quanto l'area di disegno: un tratto largo `2 × distance + width` meno uno largo
 * `2 × distance − width` e la forma stessa, in un livello a parte (lo sfondo sotto non cambia).
 */
fun DrawScope.drawShapeOutline(name: String, color: androidx.compose.ui.graphics.Color, distance: Float, width: Float) {
    val path = ShapeNames.polygon(name).toPath().asComposePath()
    path.transform(Matrix().apply { scale(size.width, size.height) })
    val margin = distance + width
    drawIntoCanvas { canvas ->
        canvas.saveLayer(androidx.compose.ui.geometry.Rect(-margin, -margin, size.width + margin, size.height + margin), Paint())
        drawPath(path, color, style = Stroke(width = 2 * distance + width, join = StrokeJoin.Round))
        drawPath(path, color, style = Stroke(width = (2 * distance - width).coerceAtLeast(0f), join = StrokeJoin.Round), blendMode = BlendMode.Clear)
        drawPath(path, color, blendMode = BlendMode.Clear)
        canvas.restore()
    }
}

/**
 * Una forma che si trasforma nella successiva con la molla lenta del tema (`Morph` delle forme di
 * Material): l'introduzione e il grazie di BCW+ (la forma che diventa un cuore). [rotation] (in gradi) si legge
 * nel disegno: la forma gira senza ricomporre niente.
 */
@Composable
fun MorphShape(name: String, color: Color, modifier: Modifier, rotation: () -> Float = { 0f }) {
    val target = ShapeNames.polygon(name)
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    val reduced = Theme.reducedMotion
    val spec = Theme.motion.slowSpatialSpec<Float>()
    LaunchedEffect(name) {
        if (to === target) return@LaunchedEffect
        from = to
        to = target
        if (reduced) progress.snapTo(1f)
        else {
            progress.snapTo(0f)
            progress.animateTo(1f, spec)
        }
    }
    val morph = remember(from, to) { Morph(from, to) }
    // Il tracciato cambia solo mentre la forma si trasforma; durante i cerchi si disegna più volte a fotogramma.
    val path = remember(morph) { derivedStateOf { morph.toPath(progress.value.coerceIn(0f, 1f)).asComposePath() } }
    Canvas(modifier) {
        drawRotate(rotation()) {
            drawScale(size.width, size.height, pivot = Offset.Zero) { drawPath(path.value, color) }
        }
    }
}
