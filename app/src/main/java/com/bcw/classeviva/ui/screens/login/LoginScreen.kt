package com.bcw.classeviva.ui.screens.login

import com.bcw.classeviva.ui.components.BCWModalSheet
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bcw.classeviva.data.APIError
import com.bcw.classeviva.data.BCWServer
import com.bcw.classeviva.data.CloudError
import com.bcw.classeviva.data.Credentials
import com.bcw.classeviva.data.LoginChoice
import com.bcw.classeviva.data.Phase
import com.bcw.classeviva.data.Register
import com.bcw.classeviva.data.RegisterFeature
import com.bcw.classeviva.ui.components.BCWLogo
import com.bcw.classeviva.ui.components.ConnectedGroup
import com.bcw.classeviva.ui.components.ErrorBox
import com.bcw.classeviva.ui.components.Pill
import com.bcw.classeviva.ui.components.SupportTopic
import com.bcw.classeviva.ui.components.Shaped
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.launch

/** Schermata di accesso: registro elettronico o account BCW (gruppo di pulsanti), "Prova la demo". */
@Composable
fun LoginScreen() {
    Box(Modifier.fillMaxSize().background(Theme.scheme.surface).statusBarsPadding().navigationBarsPadding().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LoginContent(adding = false, onDone = {})
        }
    }
}

/** Il modulo di accesso, a tutta pagina o nel foglio "Aggiungi account". */
@Composable
fun LoginContent(adding: Boolean, onDone: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val linkingFirst = !adding && model.isCloud && model.phase == Phase.signedOut
    var mode by rememberSaveable { mutableStateOf("register") }
    var register by rememberSaveable { mutableStateOf(false) }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val compact = keyboardOpen && !adding
    val subtitle = when {
        adding -> if (model.isCloud) "Abbina un account Classeviva" else "Aggiungi un account"
        linkingFirst -> "Ciao, ${model.cloudUser?.username ?: ""}"
        else -> "Better ClasseViVa"
    }
    Column(Modifier.fillMaxWidth().animateContentSize(Theme.motion.defaultSpatialSpec()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (compact) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BCWLogo(height = 30.dp)
                Text(subtitle, style = Theme.type.style(18, 550, rounded = true), color = Theme.scheme.onSurfaceVariant, maxLines = 2)
            }
        } else {
            if (!adding) LoginArt()
            BCWLogo(height = if (adding) 40.dp else 56.dp, stacked = true)
            Text(subtitle, style = Theme.type.style(17, 500), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        model.cloudNotice?.let { notice ->
            ErrorBox(notice)
        }
        if (!adding && !linkingFirst) {
            ConnectedGroup(listOf("register", "bcw"), mode, { mode = it }) { v, _ -> Text(if (v == "register") "Registro" else "Account BCW") }
        }
        if (mode == "register" || adding || linkingFirst) {
            RegisterForm(adding || linkingFirst, onDone)
            if (linkingFirst) {
                Text("Abbina il tuo primo account Classeviva: con il tuo account BCW entrerai in tutti gli account abbinati, su ogni dispositivo.",
                    style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onClick = { ui.scope.launch { model.cloudSignOut() } }) { Text("Esci da BCW") }
            }
        } else {
            CloudForm(register, onToggleRegister = { register = !register }, compact = compact, onDone = onDone)
        }
        if (!compact && !adding && !linkingFirst) {
            LoginFooter()
        }
    }
}

/**
 * Note in basso nella schermata di accesso: l'affiliazione e "Rivedi l'introduzione" (come la versione
 * web 3.3.1). I due testi stanno affiancati se ci stanno, uno sotto l'altro se no.
 */
@Composable
private fun LoginFooter() {
    val model = LocalModel.current
    val ui = LocalUi.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "BCW non è affiliata a Gruppo Spaggiari Parma, Argo Software, Madisoft o Axios Italia.",
            style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        TextButton(onClick = { ui.presentOnboarding(model.preferences.currentAccent) }) {
            Icon("sparkles", size = 16.dp)
            Text("Rivedi l'introduzione", style = Theme.type.style(12), modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun LoginArt() {
    Shaped("cookie12Sided", Theme.scheme.primaryContainer, 96.dp) {
        Icon("graduationCap", size = 44.dp, tint = Theme.scheme.onPrimaryContainer)
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, icon: String, password: Boolean = false, last: Boolean = false, keyboard: KeyboardType = KeyboardType.Email, onDone: () -> Unit = {}) {
    var visible by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) }, leadingIcon = { Icon(icon) },
        trailingIcon = if (password) ({ IconButton(onClick = { visible = !visible }) { Icon(if (visible) "eyeOff" else "eye", contentDescription = if (visible) "Nascondi" else "Mostra") } }) else null,
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); onDone() }),
        shape = RoundedCornerShape(Theme.radii.l),
    )
}

/**
 * L'accesso a un registro elettronico: quale (con l'account BCW solo Classeviva), le sue credenziali o SPID e
 * CIE. I registri aggiunti nella 4.2 sono in beta.
 */
@Composable
internal fun RegisterForm(adding: Boolean, onDone: () -> Unit, onDemo: () -> Unit = {}) {
    val model = LocalModel.current
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf(Register.classeviva) }
    val register = if (model.isCloud) Register.classeviva else chosen
    var school by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Nelle prove (solo build di prova) l'errore di `OnboardingDebug`, come `-BCWLoginError` di iOS.
    var error by remember { mutableStateOf(com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.loginError?.first) }
    // La domanda del sito di supporto per l'errore mostrato ("Hai bisogno di aiuto?", come iOS 4.1).
    var help by remember { mutableStateOf(com.bcw.classeviva.ui.screens.onboarding.OnboardingDebug.loginError?.second) }
    var busy by remember { mutableStateOf(false) }
    var choices by remember { mutableStateOf<List<LoginChoice>>(emptyList()) }
    // Le credenziali tra cui si sceglie il profilo: possono avere già la sessione aperta.
    var asked by remember { mutableStateOf<Credentials?>(null) }
    val complete = username.isNotBlank() && password.isNotEmpty() && (register.schoolLabel == null || school.isNotBlank())
    fun submit(credentials: Credentials) {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                model.signIn(credentials)
                password = ""
                onDone()
            } catch (e: APIError.NeedsProfileChoice) {
                asked = e.credentials ?: credentials
                choices = e.choices
            } catch (e: CloudError) {
                if (e.code == "needs_profile_choice" && e.choices.isNotEmpty()) {
                    asked = credentials
                    choices = e.choices
                } else {
                    error = e.message
                    help = SupportTopic.forCloud(e)
                }
            } catch (e: Exception) {
                error = e.message ?: "Accesso non riuscito."
                help = SupportTopic.forLogin(e, register)
            } finally {
                busy = false
            }
        }
    }
    fun submit() {
        if (complete) submit(Credentials(username.trim(), password, null, register = register, school = school.trim().takeIf { register.schoolLabel != null }))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!model.isCloud) RegisterField(register, enabled = !busy) {
            chosen = it
            error = null
        }
        register.schoolLabel?.let { Field(school, { school = it }, it, "school", keyboard = KeyboardType.Ascii) }
        Field(username, { username = it }, register.usernameLabel, "person")
        Field(password, { password = it }, "Password", "key", password = true, last = true) { submit() }
        error?.let { ErrorBox(it, help) }
        Button(onClick = { submit() }, enabled = complete && !busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            if (busy) LoadingIndicator(Modifier.size(28.dp), color = LocalContentColor.current) else Text("Accedi", style = Theme.type.style(16, 600))
        }
        // Con un account BCW serve la password: il server verifica le credenziali e le dà agli altri dispositivi.
        if (!model.isCloud) IdentityLoginButton(register, school, enabled = !busy, onDone = onDone)
        if (!adding && !model.isCloud) {
            FilledTonalButton(onClick = { model.startDemo(); onDemo() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon("sparkles", size = 18.dp)
                Text("Prova la demo", modifier = Modifier.padding(start = 8.dp))
            }
        }
        Text(
            if (model.isCloud) "Usa le credenziali di Classeviva. Il server di BCW le verifica e le salva cifrate nel tuo account BCW; l'app le invia anche ai server di Classeviva per accedere. Gli account con SPID o CIE e quelli di altri registri non si possono ancora abbinare."
            else "Usa le stesse credenziali di ${register.title}. Restano cifrate su questo dispositivo e vengono inviate esclusivamente ai server di ${register.title}." +
                if (register.isBeta) " BCW per ${register.title} è in beta: alcuni dati potrebbero mancare." else "",
            style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
    if (choices.isNotEmpty()) ProfileChoiceDialog(choices, onChoose = { ident ->
        choices = emptyList()
        asked?.let { submit(it.copy(ident = ident)) }
    }, onDismiss = { choices = emptyList() })
}

/** Il registro della scuola, da un menu: quelli in beta lo dicono. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RegisterField(register: Register, enabled: Boolean, onChoose: (Register) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = choosing, onExpandedChange = { choosing = it && enabled }) {
        OutlinedTextField(
            value = register.title, onValueChange = {}, readOnly = true, singleLine = true, enabled = enabled,
            label = { Text("Registro elettronico") }, leadingIcon = { Icon("book") },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(end = 12.dp)) {
                    if (register.isBeta) Pill("beta", small = true)
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = choosing)
                }
            },
            shape = RoundedCornerShape(Theme.radii.l),
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }, shape = RoundedCornerShape(Theme.radii.l)) {
            for (r in Register.entries) DropdownMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(r.title, style = Theme.type.style(16, if (r == register) 650 else 500))
                        Text(r.owner, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                    }
                },
                leadingIcon = { if (r == register) Icon("check", size = 20.dp) },
                trailingIcon = { if (r.isBeta) Pill("beta", small = true) },
                onClick = { onChoose(r); choosing = false },
            )
        }
    }
}

/** Più studenti nello stesso account: si entra in uno alla volta. */
@Composable
internal fun ProfileChoiceDialog(choices: List<LoginChoice>, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scegli il profilo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in choices) {
                    TextButton(onClick = { onChoose(c.ident) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(c.name.ifEmpty { c.ident }, style = Theme.type.style(16, 550))
                            if (c.school.isNotEmpty()) Text(c.school, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}

/**
 * "Entra con SPID o CIE" (4.2, in beta): spiega com'è fatto l'accesso, poi apre la pagina del registro
 * (`IdentityLoginActivity`). `onDone` arriva quando l'account è entrato, anche tornando qui più tardi.
 */
@Composable
private fun IdentityLoginButton(register: Register, school: String, enabled: Boolean, onDone: () -> Unit) {
    val model = LocalModel.current
    val context = LocalContext.current
    var asks by rememberSaveable { mutableStateOf(false) }
    val before = remember { model.identitySignIns }
    LaunchedEffect(model.identitySignIns) { if (model.identitySignIns != before) onDone() }
    OutlinedButton(onClick = { asks = true }, enabled = enabled, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text("Entra con SPID o CIE", modifier = Modifier.padding(end = 8.dp))
        Pill("beta", small = true)
    }
    if (asks) AlertDialog(
        onDismissRequest = { asks = false },
        title = { Text("Entra con SPID o CIE") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Questa funzione è in beta: potrebbe non riuscire con tutti i gestori SPID.", style = Theme.type.style(14))
                for ((icon, text) in listOf(
                    "globe" to "Si apre il sito di ${register.title}, che ti manda da SPID o CIE. BCW non vede e non salva i loro codici.",
                    "users" to "Se hai più figli, ripeti l'accesso per ognuno: scegli un profilo alla volta.",
                    "refresh" to when (register) {
                        Register.classeviva -> "Circa ogni 30 giorni Classeviva può chiederti di rifarlo."
                        Register.didup -> "Ogni tanto didUP può chiederti di rifarlo."
                        Register.nuvola -> "Quando Nuvola chiude la sessione, bisogna rifarlo."
                        Register.axios -> "Axios chiude presto la sessione: può servire rifarlo spesso, e le notifiche possono non arrivare."
                    },
                    "cloud" to "L'account resta su questo telefono: per ora non si abbina a un account BCW.",
                )) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(icon, size = 20.dp, tint = Theme.scheme.primary)
                    Text(text, style = Theme.type.style(14))
                }
            }
        },
        confirmButton = { TextButton(onClick = { asks = false; IdentityLoginActivity.open(context, register, school) }) { Text("Continua") } },
        dismissButton = { TextButton(onClick = { asks = false }) { Text("Annulla") } },
    )
}

@Composable
internal fun CloudForm(register: Boolean, onToggleRegister: () -> Unit, compact: Boolean, onDone: () -> Unit) {
    val model = LocalModel.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var username by rememberSaveable { mutableStateOf(model.lastCloudUsername ?: "") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf<SupportTopic?>(null) }
    var busy by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(false) }
    fun submit() {
        if (busy) return
        if (register && password.length < 8) { error = "La password deve avere almeno 8 caratteri."; help = SupportTopic.bcwLocked; return }
        if (register && password != confirm) { error = "Le due password non coincidono."; help = SupportTopic.bcwLocked; return }
        scope.launch {
            busy = true
            error = null
            try {
                val candidates = model.cloudSignIn(username, password, register)
                password = ""
                confirm = ""
                ui.linkCandidates = candidates
                onDone()
            } catch (e: Exception) {
                error = e.message
                help = SupportTopic.forCloud(e)
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(username, { username = it.lowercase().trim() }, "Nome utente BCW", "person")
        Field(password, { password = it }, "Password", "key", password = true, last = !register) { submit() }
        AnimatedVisibility(register) { Field(confirm, { confirm = it }, "Ripeti la password", "key", password = true, last = true) { submit() } }
        error?.let { ErrorBox(it, help) }
        Button(onClick = { submit() }, enabled = username.isNotBlank() && password.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            if (busy) LoadingIndicator(Modifier.size(28.dp), color = LocalContentColor.current) else Text(if (register) "Crea l'account" else "Accedi", style = Theme.type.style(16, 600))
        }
        if (!compact) {
            FilledTonalButton(onClick = onToggleRegister, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                if (!register) Icon("userPlus", size = 18.dp)
                Text(if (register) "Hai già un account? Accedi" else "Crea un account BCW", modifier = Modifier.padding(start = if (register) 0.dp else 8.dp))
            }
            if (!model.isCloud && model.accounts.any { it.credentials.usesIdentity || !it.credentials.register.has(RegisterFeature.cloud) }) {
                Text("Gli account in cui entri con SPID o CIE e quelli di altri registri non si possono ancora abbinare: li ritrovi su questo telefono uscendo dall'account BCW.",
                    style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Text("Con un account BCW entri in tutti i tuoi account Classeviva abbinati e ritrovi impostazioni e orario su ogni dispositivo. Le credenziali di Classeviva sono salvate cifrate sul server di BCW.",
                style = Theme.type.style(12), color = Theme.scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { server = true }, modifier = Modifier.fillMaxWidth()) { Text("Usa un altro server BCW") }
        }
    }
    if (server) {
        var text by remember { mutableStateOf(BCWServer.editableAddress) }
        AlertDialog(
            onDismissRequest = { server = false }, title = { Text("Server BCW") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Lascia vuoto per usare il server ufficiale di BCW, oppure inserisci l'indirizzo di un altro server.", style = Theme.type.style(14))
                    OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("https://bcw-api.esempio.workers.dev") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                }
            },
            confirmButton = { Button(onClick = { if (BCWServer.set(text)) { ui.toast("Server BCW aggiornato."); server = false } else ui.toast("Non è un indirizzo valido.") }) { Text("Salva") } },
            dismissButton = { TextButton(onClick = { server = false }) { Text("Annulla") } },
        )
    }
}

/** Accesso all'account BCW dalle Impostazioni, in un foglio. */
@Composable
fun CloudLoginDialog(register: Boolean, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var reg by remember { mutableStateOf(register) }
    BCWModalSheet(onDismissRequest = onDismiss, state = state) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BCWLogo(height = 36.dp, stacked = true)
            Text(if (reg) "Crea un account BCW" else "Accedi con un account BCW", style = Theme.type.style(20, 500, rounded = true), color = Theme.scheme.onSurface)
            CloudForm(reg, { reg = !reg }, compact = false, onDone = onDismiss)
        }
    }
}

/** Aggiungi (o abbina) un account Classeviva, in un foglio. */
@Composable
fun AddAccountSheet(onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    BCWModalSheet(onDismissRequest = onDismiss, state = state) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            LoginContent(adding = true, onDone = onDismiss)
        }
    }
}
