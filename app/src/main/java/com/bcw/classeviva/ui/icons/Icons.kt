package com.bcw.classeviva.ui.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Icon(name: String, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current, contentDescription: String? = null) {
    androidx.compose.material3.Icon(
        imageVector = Symbols.vector(name), contentDescription = contentDescription, tint = tint, modifier = modifier.size(size),
    )
}
