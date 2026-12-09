package com.bcw.classeviva.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.ui.theme.Theme

/**
 * Foglio modale dell'app: il `ModalBottomSheet` di Material 3 con due correzioni al trascinamento.
 *
 * - Il foglio si ferma 8 dp sotto la barra di stato. Quello di serie arriva fin sotto la barra di
 *   stato e toglie il rientro man mano che scende: il contenuto restava fermo per tutta l'altezza
 *   della barra mentre il dito già trascinava e, con un contenuto alto quasi quanto lo schermo
 *   (il dettaglio di un evento), l'altezza del foglio dipendeva dalla sua posizione e il foglio
 *   continuava a oscillare di un pixel anche da fermo.
 * - Lo scurimento dietro segue la posizione del foglio, come su iOS. Quello di serie si spegne e si
 *   riaccende di colpo quando il foglio passa la metà della corsa.
 *
 * Il rientro della barra di navigazione resta quello di Material 3 (fuori dal contenuto che scorre).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BCWModalSheet(
    onDismissRequest: () -> Unit,
    state: SheetState,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrim = BottomSheetDefaults.ScrimColor
    val bounds = remember { SheetBounds() }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier
            .layout { measurable, constraints ->
                // Lo spazio di tutto il foglio (lo schermo, sopra la tastiera): serve allo scurimento.
                bounds.areaWidth = constraints.maxWidth
                bounds.areaHeight = constraints.maxHeight
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .drawBehind {
                val alpha = bounds.shown(state)
                if (alpha > 0f) {
                    // Questo nodo è in alto al centro dello spazio del foglio: lo scurimento lo copre tutto.
                    val left = -(bounds.areaWidth - size.width) / 2f
                    drawRect(scrim, Offset(left, 0f), Size(bounds.areaWidth.toFloat(), bounds.areaHeight.toFloat()), alpha = alpha)
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(top = 8.dp)
            .layout { measurable, constraints ->
                // La corsa del foglio: da `travel` (nascosto) a `travel - sheet` (aperto), come le
                // ancore di Material 3, che misurano con questi stessi vincoli.
                val placeable = measurable.measure(constraints)
                bounds.travel = constraints.maxHeight
                bounds.sheet = placeable.height
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
        sheetState = state,
        containerColor = Theme.scheme.surfaceContainerLow,
        scrimColor = Color.Transparent,
        dragHandle = dragHandle,
        content = content,
    )
}

@Stable
private class SheetBounds {
    var areaWidth by mutableIntStateOf(0)
    var areaHeight by mutableIntStateOf(0)
    var travel by mutableIntStateOf(0)
    var sheet by mutableIntStateOf(0)

    /** Quanto il foglio è aperto, da 0 (nascosto) a 1 (aperto, o aperto a metà se ha quella posizione). */
    @OptIn(ExperimentalMaterial3Api::class)
    fun shown(state: SheetState): Float {
        val full = travel.toFloat()
        if (full <= 0f || sheet <= 0) return 0f
        val offset = runCatching { state.requireOffset() }.getOrNull() ?: return 0f
        if (offset.isNaN()) return 0f
        val open = if (state.hasPartiallyExpandedState) full / 2f else maxOf(0f, full - sheet)
        if (open >= full) return 0f
        return ((full - offset) / (full - open)).coerceIn(0f, 1f)
    }
}
