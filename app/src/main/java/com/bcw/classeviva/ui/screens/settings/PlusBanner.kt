package com.bcw.classeviva.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.PlusAvatarStyle
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ChevronRight
import com.bcw.classeviva.ui.components.FormIcon
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ListRow
import com.bcw.classeviva.ui.components.SelectButton
import com.bcw.classeviva.ui.components.ShapeNames
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.screens.plus.drawSpinningShape
import com.bcw.classeviva.ui.screens.plus.rememberSpin
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.launch

/** Gli stati del banner in cima alle Impostazioni. */
private enum class BannerKind { buy, thanks, android }

/**
 * Banner in cima a Tu › Impostazioni (`PlusBanner` di iOS), in uno di tre stati:
 * - "Acquista BCW+" con il prezzo (build del Play Store senza acquisto): apre la schermata dell'acquisto e
 *   non si può nascondere;
 * - "Grazie per il supporto" con un cuore (una forma di Material nel colore del testo), dopo l'acquisto;
 * - "BCW per Android" (la build GitHub, tutto sbloccato: richiesta dell'utente).
 * Gli ultimi due si nascondono con la X e si rimostrano da Impostazioni › Generale. Oggi la build del Play
 * Store si vede solo con il menu di debug.
 */
@Composable
fun PlusBanner() {
    val model = LocalModel.current
    val kind = plusBannerKind(model.preferences.showsPlusBanner) ?: return
    val fadeIn = Theme.motion.defaultEffectsSpec<Float>()
    val fadeOut = Theme.motion.fastEffectsSpec<Float>()
    val scale = Theme.motion.defaultSpatialSpec<Float>()
    AnimatedContent(
        kind,
        transitionSpec = {
            (fadeIn(fadeIn) + scaleIn(scale, initialScale = 0.96f)) togetherWith
                (fadeOut(fadeOut) + scaleOut(scale, targetScale = 0.96f)) using
                SizeTransform(clip = false)
        },
        label = "banner",
    ) { state ->
        when (state) {
            BannerKind.buy -> BuyBanner()
            BannerKind.thanks -> ThanksBanner()
            BannerKind.android -> AndroidBanner()
        }
    }
}

/** Lo stato del banner, o `null` se è nascosto (quello per acquistare BCW+ non si nasconde). */
private fun plusBannerKind(shows: Boolean): BannerKind? = when {
    BuildVariant.isPlayStore && !PlusStore.isPurchased -> BannerKind.buy
    !shows -> null
    BuildVariant.isPlayStore -> BannerKind.thanks
    else -> BannerKind.android
}

/** Il banner c'è (per decidere se dargli posto nelle Impostazioni). */
fun showsPlusBanner(shows: Boolean): Boolean = plusBannerKind(shows) != null

@Composable
private fun BuyBanner() {
    val s = Theme.scheme
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    BannerCard(
        container = s.primaryContainer, decoration = "cookie12Sided", decorationTint = s.primary,
        pressed = pressed,
        modifier = Modifier
            .clickable(interaction, ripple(), role = Role.Button, onClickLabel = "Apre la schermata di BCW+") {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                PlusStore.presentPaywall()
            }
            .semantics { contentDescription = "Acquista BCW+, ${PlusStore.price}" },
    ) {
        Shaped("cookie9Sided", s.primary, 52.dp) { Icon("plus", size = 32.dp, tint = s.onPrimary) }
        BannerText("Acquista BCW+", "Orario, lezione in corso e widget con un pagamento unico", s.onPrimaryContainer)
        Box(Modifier.height(36.dp).clip(CircleShape).background(s.primary).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(PlusStore.price, style = Theme.type.numeral(15, 700), color = s.onPrimary, maxLines = 1)
        }
    }
}

@Composable
private fun ThanksBanner() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val s = Theme.scheme
    val ink = s.onTertiaryContainer
    BannerCard(container = s.tertiaryContainer, decoration = "heart", decorationTint = s.tertiary) {
        Shaped("sunny", s.tertiary, 52.dp) { Icon("volunteer", size = 28.dp, tint = s.onTertiary) }
        // Il cuore è una forma di Material 3 dello stesso colore del testo, dentro il testo: va a capo con
        // l'ultima parola invece di restare sulla prima riga.
        val heart = ShapeNames.shape("heart")
        val title = buildAnnotatedString {
            append("Grazie per il supporto ")
            appendInlineContent("heart", "♥")
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = Theme.type.style(20, 650, rounded = true, lineHeight = 24.sp), color = ink,
                inlineContent = mapOf("heart" to InlineTextContent(Placeholder(0.9.em, 0.9.em, PlaceholderVerticalAlign.TextCenter)) {
                    Box(Modifier.fillMaxSize().clip(heart).background(ink))
                }),
                modifier = Modifier.semantics { contentDescription = "Grazie per il supporto" },
            )
            Text("BCW+ è attiva: orario, lezione in corso e widget sono sbloccati", style = Theme.type.style(13, lineHeight = 17.sp), color = ink.copy(alpha = 0.82f))
        }
        HideButton(ink) { hide(model.preferences, ui) }
    }
}

@Composable
private fun AndroidBanner() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val s = Theme.scheme
    val ink = s.onSecondaryContainer
    BannerCard(container = s.secondaryContainer, decoration = "clover8Leaf", decorationTint = s.secondary) {
        Shaped("cookie12Sided", s.secondary, 52.dp) { Icon("android", size = 28.dp, tint = s.onSecondary) }
        BannerText("BCW per Android", "Le funzioni BCW+ sono automaticamente sbloccate su Android", ink)
        HideButton(ink) { hide(model.preferences, ui) }
    }
}

private fun hide(prefs: com.bcw.classeviva.data.Preferences, ui: com.bcw.classeviva.ui.shell.UiController) {
    prefs.set("showsPlusBanner", false)
    ui.toast("Banner nascosto: lo ritrovi in Impostazioni › Generale")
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
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(ink.copy(alpha = 0.1f))
            .clickable(role = Role.Button, onClickLabel = "Nascondi il banner") {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) { Icon("x", size = 20.dp, tint = ink, contentDescription = "Nascondi il banner") }
}

/**
 * La card del banner (`BannerCard` di iOS): contenitore con angoli ampi, una forma grande che sporge
 * dall'angolo in basso a destra e ruota piano, una piccola più in alto, poi icona, testi e un elemento a
 * destra. Le forme si disegnano dietro al contenuto e non contano nella misura: l'altezza è quella del
 * contenuto con 18 dp sopra e sotto (almeno 96 dp), come su iOS. Premuta (quella per acquistare) gli
 * angoli si stringono, come le voci delle liste.
 */
@Composable
private fun BannerCard(
    container: Color,
    decoration: String,
    decorationTint: Color,
    modifier: Modifier = Modifier,
    pressed: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    // Letta solo nel disegno: la rotazione ridisegna la card senza ricomporla (ferma con le animazioni ridotte).
    val angle = rememberSpin(60)
    val big = ShapeNames.shape(decoration)
    val small = ShapeNames.shape("clover4Leaf")
    val radius by androidx.compose.animation.core.animateDpAsState(if (pressed) Theme.radii.l else Theme.radii.xl, Theme.motion.fastSpatialSpec(), label = "bannerRadius")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(radius)).background(container)
            .drawBehind {
                // Le forme sono ancorate all'angolo in basso a destra (come lo ZStack di iOS).
                val bigOffsetX = size.width / 2 - 75.dp.toPx() + 46.dp.toPx()
                val bigOffsetY = size.height / 2 - 75.dp.toPx() + 58.dp.toPx()
                drawSpinningShape(big, 150.dp, bigOffsetX.toDp(), bigOffsetY.toDp(), angle.value, decorationTint.copy(alpha = 0.1f))
                val smallOffsetX = size.width / 2 - 22.dp.toPx() - 96.dp.toPx()
                val smallOffsetY = size.height / 2 - 22.dp.toPx() - 60.dp.toPx()
                drawSpinningShape(small, 44.dp, smallOffsetX.toDp(), smallOffsetY.toDp(), 0f, decorationTint.copy(alpha = 0.08f))
            }
            .then(modifier)
            .padding(start = 16.dp, end = 14.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

// MARK: - Impostazioni › Generale

/**
 * BCW+ o la build GitHub in Impostazioni › Generale (`PlusSettingsSection` di iOS): il banner da
 * rimostrare e, nella build del Play Store, l'aspetto dell'immagine profilo, il ripristino degli acquisti e
 * i codici; nella build GitHub gli avvisi delle nuove versioni e il menu di debug.
 */
@Composable
fun PlusSettingsSection() {
    if (BuildVariant.isPlayStore) PlayStoreSection() else GithubBuildSection()
}

@Composable
private fun PlayStoreSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    val scope = rememberCoroutineScope()
    val purchased = PlusStore.isPurchased
    ListGroup(
        header = "BCW+",
        footer = if (purchased) "Grazie per aver sostenuto BCW! BCW+ resta tua su tutti i dispositivi con lo stesso account Google."
        else "Orario, lezione in corso e widget con un pagamento unico di ${PlusStore.price}, senza abbonamento.",
    ) {
        if (purchased) {
            item { ToggleRow("Mostra il banner nelle Impostazioni", prefs.showsPlusBanner, { prefs.set("showsPlusBanner", it) }, icon = "favorite") }
            // L'avatar in cima a Tu (richiesta dell'utente, iOS 4.1).
            item {
                ListRow("Immagine profilo", subtitle = "In Tu", leading = { FormIcon("person") }, trailing = {
                    SelectButton(PlusAvatarStyle.entries.map { it to it.title }, prefs.plusAvatarStyle, { prefs.set("plusAvatarStyle", it.name) })
                })
            }
        } else {
            item {
                ListRow(
                    "Scopri BCW+", subtitle = PlusStore.price, titleColor = Theme.scheme.primary,
                    leading = { FormIcon("workspacePremium", Theme.scheme.primary) }, onClick = { PlusStore.presentPaywall() },
                    trailing = { ChevronRight() },
                )
            }
        }
        item {
            ButtonRow("Ripristina acquisti", "refresh", {
                scope.launch {
                    val found = PlusStore.restore()
                    ui.toast(if (found) "BCW+ è attiva" else "Nessun acquisto di BCW+ trovato su questo account Google")
                }
            }, enabled = !PlusStore.isRestoring)
        }
        // I codici si usano di rado (richiesta dell'utente, iOS 4.1), quindi in fondo.
        if (!purchased) item {
            ButtonRow("Riscatta un codice", "key", {
                scope.launch { if (!PlusStore.redeemCode()) ui.toast("Per ora i codici di BCW+ si riscattano solo nella versione del Play Store") }
            })
        }
    }
}

@Composable
private fun GithubBuildSection() {
    val model = LocalModel.current
    val ui = LocalUi.current
    val prefs = model.preferences
    val scope = rememberCoroutineScope()
    var checking by remember { androidx.compose.runtime.mutableStateOf(false) }
    ListGroup(
        header = "Build GitHub",
        footer = "In questa build tutto è sbloccato, comprese le funzioni di BCW+. All'apertura BCW controlla su GitHub se c'è una versione più recente, che si installa dentro all'app.",
    ) {
        item { ToggleRow("Mostra il banner nelle Impostazioni", prefs.showsPlusBanner, { prefs.set("showsPlusBanner", it) }, icon = "android") }
        item { ToggleRow("Avvisa delle nuove versioni", prefs.updateAlerts, { prefs.set("updateAlerts", it) }, icon = "systemUpdate") }
        // Il menu di debug, di serie nascosto (richiesta dell'utente, iOS 4.1): la voce va in fondo alle Impostazioni.
        item { ToggleRow("Mostra il menu di debug", DebugOverrides.menuVisible, { DebugOverrides.menuVisible = it }, icon = "tune", subtitle = "In fondo alle Impostazioni") }
        item {
            ButtonRow("Cerca aggiornamenti", "update", {
                if (checking) return@ButtonRow
                checking = true
                scope.launch {
                    val result = ui.updates.latestUpdate()
                    checking = false
                    result.fold(
                        onSuccess = { release -> if (release == null) ui.toast("Hai già l'ultima versione di BCW") else ui.updateRelease = release },
                        onFailure = { ui.toast("Non riesco a contattare GitHub: riprova più tardi") },
                    )
                }
            }, enabled = !checking)
        }
    }
}
