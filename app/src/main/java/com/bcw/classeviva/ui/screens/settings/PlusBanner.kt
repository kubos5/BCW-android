package com.bcw.classeviva.ui.screens.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme

/**
 * Banner in cima a Tu › Impostazioni, come il banner "Build GitHub" di iOS (`PlusBanner`, build
 * normale). Su Android BCW+ non si compra: tutte le funzioni sono sempre sbloccate (richiesta
 * dell'utente). Si nasconde con la X e si rimostra da Impostazioni › Generale.
 */
@Composable
fun PlusBanner() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val s = Theme.scheme
    val ink = s.onSecondaryContainer
    BannerCard(container = s.secondaryContainer, decoration = "clover8Leaf", decorationTint = s.secondary) {
        Shaped("cookie12Sided", s.secondary, 52.dp) { Icon("android", size = 28.dp, tint = s.onSecondary) }
        BannerText("BCW per Android", "Le funzioni BCW+ sono automaticamente sbloccate su Android", ink)
        HideButton(ink) {
            model.preferences.set("showsPlusBanner", false)
            ui.toast("Banner nascosto: lo ritrovi in Impostazioni › Generale")
        }
    }
}

@Composable
private fun RowScope.BannerText(title: String, subtitle: String, ink: Color) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = Theme.type.style(20, 650, rounded = true, lineHeight = 24.sp), color = ink)
        Text(subtitle, style = Theme.type.style(13, lineHeight = 17.sp), color = ink.copy(alpha = 0.82f))
    }
}

@Composable
private fun HideButton(ink: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(ink.copy(alpha = 0.1f))
            .clickable(role = Role.Button, onClickLabel = "Nascondi il banner", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon("x", size = 20.dp, tint = ink, contentDescription = "Nascondi il banner") }
}

/**
 * La card del banner (`BannerCard` di iOS): contenitore con angoli ampi, una forma grande che sporge
 * dall'angolo in basso a destra e ruota piano, una piccola più in alto, poi icona, testi e un elemento a
 * destra. Le forme si disegnano dietro al contenuto e non contano nella misura: l'altezza è quella del
 * contenuto con 18 dp sopra e sotto (almeno 96 dp), come su iOS.
 */
@Composable
private fun BannerCard(container: Color, decoration: String, decorationTint: Color, content: @Composable RowScope.() -> Unit) {
    val reduced = Theme.reducedMotion
    val turn = rememberInfiniteTransition(label = "banner")
    // Letta solo nel disegno: la rotazione ridisegna la card senza ricomporla.
    val angle = turn.animateFloat(0f, if (reduced) 0f else 360f, infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val big = ShapeNames.shape(decoration)
    val small = ShapeNames.shape("clover4Leaf")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(Theme.radii.xl)).background(container)
            .drawBehind {
                val bigSide = 150.dp.toPx()
                val bigAt = Offset(size.width - bigSide + 46.dp.toPx(), size.height - bigSide + 58.dp.toPx())
                rotate(angle.value, pivot = bigAt + Offset(bigSide / 2, bigSide / 2)) {
                    translate(bigAt.x, bigAt.y) {
                        drawOutline(big.createOutline(Size(bigSide, bigSide), layoutDirection, this), decorationTint.copy(alpha = 0.1f))
                    }
                }
                val smallSide = 44.dp.toPx()
                translate(size.width - smallSide - 96.dp.toPx(), size.height - smallSide - 60.dp.toPx()) {
                    drawOutline(small.createOutline(Size(smallSide, smallSide), layoutDirection, this), decorationTint.copy(alpha = 0.08f))
                }
            }
            .padding(start = 16.dp, end = 14.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}
