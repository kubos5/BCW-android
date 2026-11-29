package com.bcw.classeviva.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.ReleaseInfo
import com.bcw.classeviva.data.UpdateInstaller
import com.bcw.classeviva.data.versionParts
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.util.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Le novità di una release (dopo un aggiornamento o da Impostazioni › Generale). */
@Composable
fun ReleaseSheet(release: ReleaseInfo, onDismiss: () -> Unit) {
    val ui = LocalUi.current
    ReleaseSheetLayout(release, isUpdate = false, onDismiss = onDismiss) { close ->
        Button(onClick = close, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Continua", style = Theme.type.style(15, 600)) }
        TextButton(onClick = { ui.openUrl(release.url) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon("externalLink", size = 18.dp)
            Text("Apri su GitHub", Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * Una versione più recente su GitHub: le note e l'aggiornamento dentro all'app. "Aggiorna" scarica
 * l'APK (con l'impronta, se GitHub la dà) e passa all'installer di sistema, che chiede la conferma
 * all'utente (su iOS "Scarica da GitHub"). "Più tardi" e "Non avvisarmi più" li gestisce chi mostra il
 * foglio.
 */
@Composable
fun UpdateSheet(release: ReleaseInfo, onSnooze: () -> Unit, onDisableAlerts: () -> Unit, onDismiss: () -> Unit) {
    val ui = LocalUi.current
    var progress by remember { mutableFloatStateOf(-1f) }
    ReleaseSheetLayout(release, isUpdate = true, onDismiss = onDismiss) { close ->
        if (progress >= 0f) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            Text("Scarico l'aggiornamento…", style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
            return@ReleaseSheetLayout
        }
        Button(
            onClick = {
                val asset = release.apk ?: run {
                    ui.openUrl(release.url)
                    return@Button
                }
                val installer = UpdateInstaller(ui.context)
                if (!installer.canInstall()) {
                    installer.requestInstallPermission()
                    ui.toast("Attiva l'installazione per BCW, poi riprova.")
                    return@Button
                }
                ui.scope.launch(Dispatchers.IO) {
                    val result = installer.download(asset) { p -> progress = p }
                    result.fold(
                        onSuccess = { prepared ->
                            installer.install(prepared.file) { message ->
                                if (message == null) ui.toast("Conferma l'installazione a schermo.")
                                else ui.toast(message)
                            }
                            onDismiss()
                        },
                        onFailure = {
                            progress = -1f
                            ui.toast(it.message ?: "Il download non è riuscito.")
                        },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Icon("download", size = 18.dp)
            Text("Aggiorna", Modifier.padding(start = 8.dp), style = Theme.type.style(15, 600))
        }
        Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onSnooze(); close() }) { Text("Più tardi") }
            TextButton(onClick = { onDisableAlerts(); close() }) { Text("Non avvisarmi più") }
        }
        Text(
            "Gli avvisi si riattivano in Impostazioni › Generale.", style = Theme.type.style(11), color = Theme.scheme.onSurfaceVariant,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Il foglio delle note di rilascio (come `ReleaseSheet` di iOS e `releaseSheet` del web): in alto una
 * forma espressiva con l'icona, che entra girando, il titolo e la data; sotto il testo della release in
 * un contenitore, che sale piano; i pulsanti restano fermi in fondo.
 */
@Composable
private fun ReleaseSheetLayout(
    release: ReleaseInfo, isUpdate: Boolean, onDismiss: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.ColumnScope.(close: () -> Unit) -> Unit,
) {
    val ui = LocalUi.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val reduced = Theme.reducedMotion
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) shown.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 180f)) }
    fun close() {
        ui.scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
    }
    val subtitle = buildList {
        if (isUpdate) add("Hai la ${versionParts(BuildConfig.VERSION_NAME).joinToString(".")}")
        release.publishedAt?.let { add("Pubblicata il ${Fmt.dayMonthYear(it.toLocalDate())}") }
    }.joinToString(" · ")

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Theme.scheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.weight(1f, fill = false).widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val t = shown.value
                    Shaped(
                        if (isUpdate) "cookie12Sided" else "sunny", Theme.scheme.primaryContainer, 64.dp,
                        Modifier.graphicsLayer {
                            val scale = 0.5f + 0.5f * t
                            scaleX = scale
                            scaleY = scale
                            rotationZ = -30f * (1f - t)
                        },
                    ) { Icon(if (isUpdate) "systemUpdate" else "newReleases", size = 30.dp, tint = Theme.scheme.onPrimaryContainer) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (isUpdate) "È disponibile BCW ${release.version}" else "Novità di BCW ${release.version}",
                            style = Theme.type.style(24, 550, rounded = true), color = Theme.scheme.onSurface,
                        )
                        if (subtitle.isNotEmpty()) Text(subtitle, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                    }
                }
                Box(Modifier.graphicsLayer {
                    alpha = shown.value.coerceIn(0f, 1f)
                    translationY = (1f - shown.value) * 20.dp.toPx()
                }) { ReleaseNotesText(release.notes) }
            }
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) { actions(::close) }
        }
    }
}
