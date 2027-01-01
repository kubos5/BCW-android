package com.bcw.classeviva.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.data.APIError
import com.bcw.classeviva.data.CloudError
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import java.io.IOException

/**
 * Le domande del sito di supporto di BCW (https://bcw.kubos5.com/support, repository BCW-lp), aperte in
 * una scheda del browser (come `SupportTopic` di iOS 4.1, che le apre in Safari). Ogni valore è l'`id`
 * di una domanda: il sito la apre da solo quando l'indirizzo finisce con `#id`.
 */
enum class SupportTopic(val anchor: String) {
    /** «Nome utente o password non validi». */
    credentials("credenziali"),
    /** Genitore con più figli: «Scegli il profilo a cui accedere». */
    profile("profilo"),
    /** «Sessione scaduta. Accedi di nuovo.» */
    session("sessione"),
    /** Classeviva non risponde o dà un errore del server. */
    classevivaErrors("classeviva-errori"),
    /** Tutta la sezione dell'accesso. */
    access("accesso"),
    /** Tutta la sezione dell'account BCW. */
    bcwAccount("account-bcw"),
    bcwForgotPassword("password-dimenticata"),
    /** Accesso bloccato, sessione scaduta, regole di nome utente e password. */
    bcwLocked("account-bloccato"),
    bcwServer("server-bcw"),
    /** Le notifiche arrivano in ritardo, o non arrivano. */
    lateNotifications("notifiche-ritardo"),
    /** Gemini Nano sui Galaxy S24, con l'anteprima di AICore (dalla 5.0). */
    geminiNano("gemini-nano-s24");

    val url: String get() = "https://bcw.kubos5.com/support/#$anchor"

    companion object {
        /** La domanda giusta per un errore dell'accesso a Classeviva. */
        fun forClassevivaLogin(error: Throwable): SupportTopic = when (error) {
            is CloudError -> forCloud(error)
            is APIError.WrongCredentials -> credentials
            is APIError.NeedsProfileChoice -> profile
            is APIError.NotAuthenticated, is APIError.IdentityExpired -> session
            is APIError.Server, is APIError.Unavailable, is APIError.Decoding, is APIError.Offline -> classevivaErrors
            is IOException -> classevivaErrors
            else -> access
        }

        /** La domanda giusta per un errore dell'account BCW (codici di BCW-api). */
        fun forCloud(error: Throwable): SupportTopic {
            if (error !is CloudError) return if (error is IOException) bcwServer else bcwAccount
            return when (error.code) {
                "invalid_credentials" -> bcwForgotPassword
                "too_many_attempts", "unauthorized", "invalid_request", "username_taken" -> bcwLocked
                "offline" -> bcwServer
                "classeviva_wrong_credentials" -> credentials
                "classeviva_unauthorized" -> session
                "classeviva_unavailable" -> classevivaErrors
                "needs_profile_choice" -> profile
                else -> bcwAccount
            }
        }
    }
}

/** "Hai bisogno di aiuto?" sotto un errore: apre la domanda del sito di supporto in una scheda del browser. */
@Composable
fun SupportHelpButton(topic: SupportTopic, modifier: Modifier = Modifier, title: String = "Hai bisogno di aiuto?", color: Color = Theme.scheme.primary) {
    val ui = LocalUi.current
    TextButton(
        onClick = { ui.openUrl(topic.url) },
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = modifier.heightIn(min = 36.dp),
    ) {
        Icon("help", size = 18.dp)
        Text(title, style = Theme.type.style(14, 600), modifier = Modifier.padding(start = 6.dp))
    }
}

/** Collegamento a una domanda del sito di supporto sotto una lista, piccolo come la sua nota (`ListFooter`), con la freccia verso l'esterno. */
@Composable
fun SupportFooterLink(topic: SupportTopic, title: String, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    TextButton(
        onClick = { ui.openUrl(topic.url) },
        // 4 + 12 punti: il testo comincia dove comincia quello della nota.
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = modifier.padding(horizontal = 4.dp).heightIn(min = 32.dp),
    ) {
        ArrowText(title, Theme.type.style(12, 500, tracking = 0.1), iconSize = 16.sp, external = true)
    }
}

/**
 * Il testo di un collegamento con la freccia in fondo: verso destra se porta a un'altra schermata di BCW,
 * verso l'esterno (in alto a destra) se apre un sito ([external]). La freccia sta nel testo: se va a capo
 * resta attaccata all'ultima parola.
 */
@Composable
fun ArrowText(title: String, style: TextStyle, iconSize: TextUnit, external: Boolean, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(
        buildAnnotatedString { append("$title\u00A0"); appendInlineContent("arrow") },
        inlineContent = mapOf("arrow" to InlineTextContent(Placeholder(iconSize, iconSize, PlaceholderVerticalAlign.TextCenter)) {
            val tint = color.takeOrElse { LocalContentColor.current }
            if (external) Icon("arrowOutward", Modifier.fillMaxSize(), tint = tint) else Icon("arrowBack", Modifier.fillMaxSize().rotate(180f), tint = tint)
        }),
        style = style, color = color,
        modifier = modifier.clearAndSetSemantics { text = AnnotatedString(title) },
    )
}

/**
 * Riquadro di un errore (accesso, introduzione, giustificazioni), con "Hai bisogno di aiuto?" che apre
 * la domanda giusta del sito di supporto (come `LoginErrorBox` di iOS 4.1).
 */
@Composable
fun ErrorBox(text: String, help: SupportTopic? = null, modifier: Modifier = Modifier) {
    val ink = Theme.colors.poor.onContainer
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.l)).background(Theme.colors.poor.container)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (help == null) 12.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon("alertCircleFill", size = 20.dp, tint = ink)
            Text(text, style = Theme.type.style(14), color = ink)
        }
        if (help != null) SupportHelpButton(help, Modifier.padding(start = 6.dp, bottom = 4.dp), color = ink)
    }
}
