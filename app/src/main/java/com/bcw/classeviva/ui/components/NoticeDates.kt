package com.bcw.classeviva.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.Notice
import com.bcw.classeviva.data.smart.NoticeDate
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.settings.rememberNotificationPermission
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme

/**
 * "Da ricordare" in una circolare aperta: le date trovate da BCW, ognuna con la frase da cui viene e la campanella
 * che la mette nella Dashboard e nel promemoria della sera prima. `onReadAttachments`: gli allegati non sono stati
 * letti da soli (rete a consumo) e si possono leggere toccando.
 */
@Composable
fun NoticeDatesGroup(notice: Notice, dates: List<NoticeDate>, isReading: Boolean, onReadAttachments: (() -> Unit)?) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val haptics = LocalHapticFeedback.current
    val withPermission = rememberNotificationPermission()
    fun toggle(date: NoticeDate) {
        val on = !model.noticeDates.isReminded(notice, date)
        haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        if (!on) return model.noticeDates.forget(notice, date)
        // Nella Dashboard compare comunque; il permesso serve solo alla notifica.
        model.noticeDates.remind(notice, date)
        withPermission { ui.toast("Te lo ricordo nella Dashboard e la sera prima.") }
    }
    ListGroup(
        header = "Da ricordare",
        footer = if (dates.isEmpty()) null else "Date trovate da BCW: controlla sempre il testo della scuola. La campanella le mette nella Dashboard e nel promemoria della sera prima.",
    ) {
        for (d in dates) item("${d.day}${d.action}") {
            val reminded = model.noticeDates.isReminded(notice, d)
            Cell(onClick = { toggle(d) }) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconBadge(d.action.icon, if (d.action.isDeadline) Theme.scheme.tertiary else Theme.scheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(d.fullTitle, style = Theme.type.style(16, 600), color = Theme.scheme.onSurface)
                        Text(d.whenText(), style = Theme.type.style(14, 550), color = if (d.action.isDeadline) Theme.scheme.tertiary else Theme.scheme.primary)
                        Text("“${d.quote}”", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    FilledTonalIconToggleButton(
                        checked = reminded, onCheckedChange = { toggle(d) }, modifier = Modifier.align(Alignment.CenterVertically), shapes = IconButtonDefaults.toggleableShapes(),
                    ) { Icon(if (reminded) "bellActive" else "bell", size = 22.dp, contentDescription = if (reminded) "Togli il promemoria" else "Ricordamelo") }
                }
            }
        }
        if (isReading) item("reading") {
            ListRow("Leggo gli allegati…", leading = { LoadingIndicator(Modifier.size(28.dp)) })
        } else if (onReadAttachments != null) item("read") {
            ButtonRow("Cerca le scadenze negli allegati", "fileSearch", onReadAttachments)
        }
    }
}
