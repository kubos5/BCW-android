package com.bcw.classeviva.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.Absence
import com.bcw.classeviva.data.AbsenceKind
import com.bcw.classeviva.data.JustificationConfig
import com.bcw.classeviva.data.JustificationRequest
import com.bcw.classeviva.data.justificationType
import com.bcw.classeviva.data.timetable.TimeOfDay
import com.bcw.classeviva.ui.components.AbsenceRow
import com.bcw.classeviva.ui.components.DatePickerSheet
import com.bcw.classeviva.ui.components.ErrorBox
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.SegCell
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.screens.timetable.BCWSheet
import com.bcw.classeviva.ui.screens.timetable.SheetCloseButton
import com.bcw.classeviva.ui.screens.timetable.SheetDoneButton
import com.bcw.classeviva.ui.screens.timetable.TimeField
import com.bcw.classeviva.ui.screens.timetable.rememberSheetHandle
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.launch

/** "08:40" → minuti dalla mezzanotte. */
private fun minutesOf(time: String?): Int? {
    val parts = time?.split(":") ?: return null
    if (parts.size < 2) return null
    val h = parts[0].trim().toIntOrNull() ?: return null
    val m = parts[1].trim().take(2).toIntOrNull() ?: return null
    return h * 60 + m
}

/**
 * Giustificazione online di un'assenza, un ritardo o un'uscita, da un account genitore (come
 * `JustificationSheet` di iOS 4.1, richiesta dell'utente): motivo tra quelli della scuola, motivazione,
 * per le assenze fino a quando, per ritardi e uscite l'orario (e chi accompagna, per le uscite) e le altre
 * informazioni che la scuola chiede. Dopo l'invio l'evento resta "in approvazione" finché la scuola non
 * lo approva.
 */
@Composable
fun JustificationSheet(event: Absence, config: JustificationConfig, onDismiss: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val handle = rememberSheetHandle()
    var causal by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf(event.date) }
    var minutes by remember { mutableStateOf(minutesOf(event.time) ?: if (event.kind == AbsenceKind.earlyExit) 12 * 60 else 8 * 60 + 30) }
    var pickup by remember { mutableStateOf("") }
    var otherInfo by remember { mutableStateOf(setOf<Int>()) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickingEnd by remember { mutableStateOf(false) }
    var choosingCausal by remember { mutableStateOf(false) }
    val canSend = causal.isNotEmpty() && reason.isNotBlank() && !sending
    // Per le assenze, fino a quando: dal giorno dell'evento, al massimo per i giorni che la scuola
    // consente e non oltre oggi.
    val lastEnd = maxOf(event.date, minOf(Dates.today(), event.date.plusDays((config.maxPeriodDays - 1).toLong())))

    fun send() {
        if (!canSend) return
        sending = true
        error = null
        val type = event.justificationType
        val day = Dates.dayKey(event.date)
        val request = JustificationRequest(
            evtType = type,
            causalCode = causal,
            dateStart = day,
            dateEnd = if (type == 0) Dates.dayKey(endDate) else day,
            time = if (type == 0) null else TimeOfDay.string(minutes),
            reason = reason.trim(),
            pickup = if (type == 2) pickup.trim().ifEmpty { null } else null,
            hPos = event.hour?.takeIf { it > 0 },
            otherInfo = otherInfo.sorted(),
        )
        scope.launch {
            try {
                model.justify(request)
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                ui.toast("Giustificazione inviata: ora la scuola deve approvarla")
                handle.close()
            } catch (e: Exception) {
                error = e.message ?: "Invio non riuscito."
            } finally {
                sending = false
            }
        }
    }

    BCWSheet(
        "Giustifica", onDismiss, handle,
        leading = { SheetCloseButton { handle.close() } },
        trailing = { SheetDoneButton(if (sending) "Invio…" else "Invia", icon = "send", enabled = canSend) { send() } },
    ) {
        ListGroup { item { SegCell { AbsenceRow(event) } } }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val fieldShape = RoundedCornerShape(Theme.radii.l)
            ExposedDropdownMenuBox(expanded = choosingCausal, onExpandedChange = { choosingCausal = it }) {
                OutlinedTextField(
                    value = config.causals.firstOrNull { it.code == causal }?.title ?: "",
                    onValueChange = {}, readOnly = true, label = { Text("Motivo") }, placeholder = { Text("Scegli un motivo") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosingCausal) },
                    shape = fieldShape,
                    modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = choosingCausal, onDismissRequest = { choosingCausal = false }) {
                    for (c in config.causals) {
                        DropdownMenuItem(text = { Text(c.title) }, onClick = { causal = c.code; choosingCausal = false })
                    }
                }
            }
            if (event.kind == AbsenceKind.absence) {
                ListGroup {
                    item { ListRow("Dal", trailing = { Text(Fmt.dayMonthYear(event.date), style = Theme.type.style(15, 550), color = Theme.scheme.onSurfaceVariant) }) }
                    item {
                        ListRow("Al", onClick = { pickingEnd = true }, trailing = {
                            Text(Fmt.dayMonthYear(endDate), style = Theme.type.style(15, 600), color = Theme.scheme.primary)
                        })
                    }
                }
            } else {
                ListGroup {
                    item {
                        ListRow(if (event.kind == AbsenceKind.earlyExit) "Orario di uscita" else "Orario di entrata", trailing = {
                            TimeField(minutes, { minutes = it }, title = if (event.kind == AbsenceKind.earlyExit) "Orario di uscita" else "Orario di entrata")
                        })
                    }
                }
            }
            if (event.kind == AbsenceKind.earlyExit) {
                OutlinedTextField(
                    pickup, { pickup = it }, singleLine = true, label = { Text("Chi accompagna (facoltativo)") }, placeholder = { Text("Nome e cognome") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), shape = fieldShape, modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                reason, { reason = it }, label = { Text("Motivazione") }, placeholder = { Text("Per esempio: visita medica") },
                minLines = 3, maxLines = 6, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                shape = fieldShape, modifier = Modifier.fillMaxWidth(),
            )
        }

        if (config.otherInfo.isNotEmpty()) {
            ListGroup(header = "Altre informazioni") {
                for (info in config.otherInfo) item(info.id) {
                    ToggleRow(info.title, info.id in otherInfo, { on -> otherInfo = if (on) otherInfo + info.id else otherInfo - info.id })
                }
            }
        }

        error?.let { ErrorBox(it) }

        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
            Text(
                "La giustificazione va alla scuola, anche su Classeviva: finché non la approva l'evento resta «in approvazione».",
                style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant,
            )
        }
    }
    if (pickingEnd) DatePickerSheet(endDate, onDismiss = { pickingEnd = false }, onPick = { endDate = it.coerceIn(event.date, lastEnd) }, min = event.date, max = lastEnd)
}
