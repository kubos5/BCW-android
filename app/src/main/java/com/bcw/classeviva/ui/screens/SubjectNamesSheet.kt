package com.bcw.classeviva.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.smart.DaySummary
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.ui.components.ListFooter
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.timetable.BCWSheet
import com.bcw.classeviva.ui.screens.timetable.SheetCloseButton
import com.bcw.classeviva.ui.screens.timetable.rememberSheetHandle
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.normalized
import kotlinx.coroutines.launch

/** In cima a Materie: i nomi più corti che BCW propone, da guardare prima di usarli. */
@Composable
fun SubjectNamesCard(proposals: List<Pair<Subject, String>>, onHide: () -> Unit, onOpen: () -> Unit) {
    val c = Theme.scheme.onSecondaryContainer
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.secondaryContainer).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Shaped("cookie9Sided", Theme.scheme.secondary, 44.dp) { Icon("sparkles", size = 22.dp, tint = Theme.scheme.onSecondary) }
            Column(Modifier.weight(1f)) {
                Text("Nomi più corti", style = Theme.type.style(17, 600, rounded = true), color = c)
                val names = proposals.take(3).map { it.second }
                val more = proposals.size - names.size
                val list = if (more > 0) "${names.joinToString(", ")} e ${if (more == 1) "un'altra" else "altre $more"}" else DaySummary.joined(names)
                Text("$list al posto dei nomi lunghi del registro.", style = Theme.type.style(14), color = c.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
            }
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onHide) { Text("Non ora") }
            PrimaryButton(onClick = onOpen) { Text("Vedi i nomi") }
        }
    }
}

/**
 * I nomi delle materie, uno per campo: si scrivono a mano o si parte da quelli proposti (`proposals`). Un campo vuoto
 * vale il nome del registro. Valgono ovunque in BCW, anche per le lezioni nell'orario; sul registro non cambia nulla.
 */
@Composable
fun SubjectNamesSheet(subjects: List<Subject>, proposals: Map<Long, String> = emptyMap(), onDismiss: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val handle = rememberSheetHandle()
    val names = remember { mutableStateMapOf<Long, String>().apply { for (s in subjects) put(s.id, proposals[s.id] ?: s.name) } }
    var searching by remember { mutableStateOf(false) }
    fun nameOf(s: Subject) = names[s.id]?.trim()?.ifEmpty { null } ?: s.registerName
    // Due materie con lo stesso nome non si distinguerebbero più.
    val used = model.subjects.associate { s -> s.id to normalized(if (s.id in names) nameOf(s) else s.name) }
    fun isDuplicate(s: Subject) = nameOf(s) != s.registerName && used.any { (id, name) -> id != s.id && name == normalized(nameOf(s)) }
    val isSingle = subjects.size == 1
    BCWSheet(
        if (isSingle) "Rinomina la materia" else "Nomi delle materie", onDismiss, handle, leading = { SheetCloseButton { handle.close() } },
        trailing = {
            PrimaryButton(
                onClick = {
                    val changed = subjects.any { nameOf(it) != it.name }
                    model.renameSubjects(subjects.associate { it.id to nameOf(it) })
                    if (changed) ui.toast(if (isSingle) "Materia rinominata." else "Nomi delle materie aggiornati.")
                    handle.close()
                },
                enabled = subjects.none(::isDuplicate),
            ) { Text("Salva") }
        },
    ) {
        if (!isSingle) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Proporli è una funzione intelligente, di BCW+; scriverli a mano no.
            if (PlusStore.isUnlocked) FilledTonalButton(
                onClick = {
                    scope.launch {
                        searching = true
                        val found = SubjectNames.proposals(subjects.map { it.copy(name = nameOf(it)) }, model.smart.subjectNames(subjects.filter { nameOf(it) == it.registerName }))
                        searching = false
                        names.putAll(found)
                        if (found.isEmpty()) ui.toast("Non ci sono altri nomi da accorciare.")
                    }
                },
                enabled = !searching, modifier = Modifier.weight(1f).height(48.dp),
            ) {
                if (searching) LoadingIndicator(Modifier.size(24.dp), color = LocalContentColor.current) else Icon("sparkles", size = 20.dp)
                Text("Proponi", Modifier.padding(start = 8.dp))
            }
            FilledTonalButton(
                onClick = { for (s in subjects) names[s.id] = s.registerName }, enabled = subjects.any { nameOf(it) != it.registerName }, modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Icon("arrowUturn", size = 20.dp)
                Text("Ripristina", Modifier.padding(start = 8.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            subjects.forEachIndexed { i, s ->
                val isRenamed = nameOf(s) != s.registerName
                val error = isDuplicate(s)
                OutlinedTextField(
                    names[s.id].orEmpty(), { names[s.id] = it.take(SubjectNames.MAX_LENGTH) }, Modifier.fillMaxWidth(), singleLine = true, isError = error,
                    placeholder = { Text(s.registerName, maxLines = 1) },
                    supportingText = if (error) { { Text("Un'altra materia si chiama già così.") } } else if (isRenamed) { { Text("Sul registro: ${s.registerName}") } } else null,
                    trailingIcon = if (isRenamed) { { IconButton(onClick = { names[s.id] = s.registerName }) { Icon("arrowUturn", size = 20.dp, contentDescription = "Torna al nome del registro") } } } else null,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (i == subjects.lastIndex) ImeAction.Done else ImeAction.Next),
                )
            }
        }
        ListFooter("I nomi valgono in tutta BCW, anche per le lezioni già nell'orario. Sul registro non cambia nulla.")
    }
}
