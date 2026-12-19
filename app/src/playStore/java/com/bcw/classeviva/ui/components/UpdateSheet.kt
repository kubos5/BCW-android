package com.bcw.classeviva.ui.components

import androidx.compose.runtime.Composable
import com.bcw.classeviva.data.ReleaseInfo

/** Le nuove versioni le installa il Play Store: il foglio che aggiorna BCW c'è solo nella build GitHub (`src/github`). */
@Suppress("UNUSED_PARAMETER")
@Composable
fun UpdateSheet(release: ReleaseInfo, onSnooze: () -> Unit, onDisableAlerts: () -> Unit, onDismiss: () -> Unit) = Unit
