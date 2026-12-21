package com.bcw.classeviva.wear.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.data.APIError
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.BCWServer
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.LoginChoice
import com.bcw.classeviva.data.companion.CompanionLink
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.Field
import com.bcw.classeviva.wear.ui.components.WearItem
import com.bcw.classeviva.wear.ui.components.WearList
import com.bcw.classeviva.wear.ui.components.WearScreen
import kotlinx.coroutines.launch

/**
 * Le credenziali si possono scrivere sull'orologio? Non nella build del Play Store, dove Google non lo permette alle
 * app per Wear OS (requisito WO-P6): lì gli account arrivano solo dal telefono, che chiede conferma.
 */
val typesCredentials: Boolean get() = !BuildVariant.isPlayStore

/** La prima apertura: accesso con il telefono o, da soli, con Classeviva o l'account BCW. */
@Composable
fun WelcomeScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    WearScreen {
        item("logo") {
            Column(
                plain(Modifier.padding(bottom = 4.dp), top = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
            ) {
                AppIcon()
                Text("BCW Companion", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        model.cloudNotice?.let { note(it, color = { MaterialTheme.colorScheme.error }) }
        phoneAccounts(model.companion, "Accedi con il telefono", prominent = true)
        if (typesCredentials) {
            section("Oppure accedi qui")
            item("classeviva") { Row("Classeviva", { nav.go(Route.login(Route.CLASSEVIVA)) }, icon = "school") }
            item("cloud") { Row("Account BCW", { nav.go(Route.login(Route.CLOUD)) }, icon = "cloud") }
        } else {
            note("Accedi in BCW sul telefono: da lì arrivano qui gli account Classeviva e l'account BCW.")
        }
        item("demo") { Row("Prova la demo", { model.startDemo() }, icon = "sparkles", colors = ButtonDefaults.outlinedButtonColors()) }
    }
}

/** L'icona dell'app, tonda come nell'elenco delle app: l'icona adattiva ritagliata alla sua parte visibile (72 su 108). */
@Composable
private fun AppIcon() = Box(
    Modifier.size(ButtonDefaults.ExtraLargeIconSize).clip(CircleShape).background(colorResource(com.bcw.classeviva.core.R.color.ic_launcher_background)),
    Alignment.Center,
) {
    Image(painterResource(com.bcw.classeviva.core.R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(ButtonDefaults.ExtraLargeIconSize * 1.5f))
}

/** La richiesta degli account al telefono: pulsante, attesa della conferma ed eventuale errore. */
fun WearList.phoneAccounts(link: CompanionLink, label: String, prominent: Boolean = false) {
    when (val request = link.accountRequest) {
        is CompanionLink.AccountRequest.Waiting -> {
            item("phone-waiting") {
                Panel {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(ButtonDefaults.LargeIconSize), strokeWidth = 3.dp)
                    Text("Conferma sul telefono", style = MaterialTheme.typography.titleSmall)
                    Text("Apri BCW sul telefono e tocca Invia per usare qui i suoi account.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item("phone-cancel") { Row("Annulla", { link.cancelAccountRequest() }) }
        }
        else -> {
            if (request is CompanionLink.AccountRequest.Failed) item("phone-error") { ErrorCard(request.message) }
            item("phone") {
                Row(
                    label, { link.requestAccounts() }, icon = "smartphone",
                    colors = if (prominent) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
                )
            }
        }
    }
}

@Composable
fun WearItem.ErrorCard(message: String) = Panel(
    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
) { Text(message, style = MaterialTheme.typography.bodySmall) }

/** Il pulsante che invia un modulo, con la rotella durante l'attesa. */
@Composable
private fun WearItem.SubmitButton(label: String, loading: Boolean, enabled: Boolean, onClick: () -> Unit) = Row(
    if (loading) "Attendi…" else label, onClick, enabled = enabled && !loading, colors = ButtonDefaults.buttonColors(),
    leading = if (loading) ({ CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 3.dp) }) else null,
)

private fun message(error: Exception): String = error.message ?: "Qualcosa è andato storto. Riprova."

/**
 * Accesso con le credenziali di Classeviva. `linkFirst`: con l'account BCW senza account abbinati, si abbina il
 * primo (è la schermata principale, non si torna indietro).
 */
@Composable
fun ClassevivaLoginScreen(linkFirst: Boolean = false) {
    val model = LocalModel.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var username by rememberSaveable { mutableStateOf("") }
    // Le password non si salvano nello stato dell'activity.
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<LoginChoice>>(emptyList()) }

    fun submit(ident: String? = null) {
        if (loading || username.isBlank() || password.isEmpty()) return
        loading = true
        error = null
        scope.launch {
            try {
                val adding = model.phase == com.bcw.classeviva.data.Phase.signedIn
                model.signIn(username, password, ident)
                password = ""
                if (adding) nav.home()
            } catch (e: APIError.NeedsProfileChoice) {
                choices = e.choices
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error = message(e)
            } finally {
                loading = false
            }
        }
    }

    WearScreen {
        title(if (linkFirst || model.isCloud) "Abbina un account" else "Classeviva")
        if (linkFirst) note("Abbina il primo account Classeviva al tuo account BCW ${model.cloudUser?.username.orEmpty()}.")
        if (choices.isEmpty()) {
            item("user") { Field("Utente o email", username, { username = it }, contentType = ContentType.Username) }
            item("password") { Field("Password", password, { password = it }, password = true, contentType = ContentType.Password, onDone = { submit() }) }
            item("submit") { SubmitButton(if (model.isCloud) "Abbina" else "Accedi", loading, username.isNotBlank() && password.isNotEmpty()) { submit() } }
        } else {
            section("Scegli il profilo")
            items(choices, { "choice-${it.ident}" }) { choice -> Row(choice.name.nameCased(), { submit(choice.ident) }, choice.school, "person", enabled = !loading) }
        }
        error?.let { text -> item("error") { ErrorCard(text) } }
        if (linkFirst) item("leave") { Row("Esci da BCW", { model.scope.launch { model.cloudSignOut() } }, icon = "logout", colors = ButtonDefaults.childButtonColors()) }
    }
}

/** Con l'account BCW senza account abbinati, dove le credenziali non si scrivono: il primo si abbina dal telefono. */
@Composable
fun LinkOnPhoneScreen() {
    val model = LocalModel.current
    var loading by remember { mutableStateOf(false) }
    WearScreen {
        title("Abbina un account")
        note("Il tuo account BCW ${model.cloudUser?.username.orEmpty()} non ha ancora account Classeviva. Abbina il primo in BCW sul telefono, poi torna qui.")
        item("refresh") {
            SubmitButton("Controlla di nuovo", loading, enabled = true) {
                loading = true
                model.scope.launch { try { model.refreshCloud(force = true) } finally { loading = false } }
            }
        }
        item("leave") { Row("Esci da BCW", { model.scope.launch { model.cloudSignOut() } }, icon = "logout", colors = ButtonDefaults.childButtonColors()) }
    }
}

/** Accesso all'account BCW, o creazione di uno nuovo. */
@Composable
fun CloudLoginScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var registering by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (loading || username.isBlank() || password.isEmpty()) return
        error = when {
            registering && password.length < 8 -> "La password deve avere almeno 8 caratteri."
            registering && password != confirm -> "Le due password non coincidono."
            else -> null
        }
        if (error != null) return
        loading = true
        scope.launch {
            try {
                model.cloudSignIn(username.trim(), password, registering)
                password = ""
                confirm = ""
                nav.home()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                error = message(e)
            } finally {
                loading = false
            }
        }
    }

    WearScreen {
        title("Account BCW")
        note("Entri in tutti gli account abbinati, con impostazioni e orario sincronizzati.")
        item("user") { Field("Nome utente", username, { username = it }, contentType = if (registering) ContentType.NewUsername else ContentType.Username) }
        item("password") {
            Field(
                "Password", password, { password = it }, password = true, contentType = if (registering) ContentType.NewPassword else ContentType.Password,
                onDone = if (registering) null else ({ submit() }),
            )
        }
        if (registering) item("confirm") { Field("Ripeti la password", confirm, { confirm = it }, password = true, contentType = ContentType.NewPassword, onDone = { submit() }) }
        item("submit") { SubmitButton(if (registering) "Crea account" else "Accedi", loading, username.isNotBlank() && password.isNotEmpty()) { submit() } }
        error?.let { text -> item("error") { ErrorCard(text) } }
        item("toggle") {
            Row(if (registering) "Ho già un account" else "Crea un account BCW", {
                registering = !registering
                error = null
            }, colors = ButtonDefaults.childButtonColors())
        }
        note(BCWServer.displayName, key = "server")
    }
}

/** L'account BCW con cui si è entrati, o `null`. */
val AppModel.shownCloudUser: String? get() = cloudUser?.username?.takeIf { !isDemo }
