package com.bcw.classeviva.wear.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.CircularProgressIndicatorDefaults
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.LinearProgressIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.Grade
import com.bcw.classeviva.wear.ui.theme.gradeTone

/** Un voto in un cerchio nel suo tono. */
@Composable
fun GradeBadge(grade: Grade, size: Dp = ButtonDefaults.LargeIconSize + 4.dp) {
    val tone = gradeTone(grade.value, !grade.canceled && grade.countsTowardAverage)
    Box(Modifier.sizeIn(minWidth = size, minHeight = size).clip(CircleShape).background(tone.container), Alignment.Center) {
        Text(
            grade.displayValue, Modifier.padding(horizontal = 5.dp), color = tone.onContainer, maxLines = 1,
            style = if (grade.displayValue.length > 3) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
        )
    }
}

/** Un'etichetta breve con icona ("In corso", "Verifica"). */
@Composable
fun Tag(text: String, icon: String? = null, container: Color = MaterialTheme.colorScheme.tertiaryContainer, ink: Color = MaterialTheme.colorScheme.onTertiaryContainer) {
    Row(
        Modifier.clip(CircleShape).background(container).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Symbol(icon, 14.dp, ink)
        Text(text, color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** L'anello con un dato al centro (media generale, avanzamento dell'anno). */
@Composable
fun RingStat(progress: Float, color: Color, track: Color, modifier: Modifier = Modifier, size: Dp = 108.dp, content: @Composable () -> Unit) {
    Box(modifier, Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress }, modifier = Modifier.size(size),
            colors = ProgressIndicatorDefaults.colors(indicatorColor = color, trackColor = track),
            strokeWidth = CircularProgressIndicatorDefaults.smallStrokeWidth,
        )
        content()
    }
}

/** Una barra di avanzamento sottile. */
@Composable
fun Bar(progress: Float, color: Color, track: Color, modifier: Modifier = Modifier) = LinearProgressIndicator(
    progress = { progress }, modifier = modifier,
    colors = ProgressIndicatorDefaults.colors(indicatorColor = color, trackColor = track),
    strokeWidth = LinearProgressIndicatorDefaults.StrokeWidthSmall,
)
