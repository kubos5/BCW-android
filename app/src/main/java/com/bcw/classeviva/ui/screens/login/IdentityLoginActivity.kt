package com.bcw.classeviva.ui.screens.login

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.bcw.classeviva.BCWApplication
import com.bcw.classeviva.MainActivity
import com.bcw.classeviva.data.APIError
import com.bcw.classeviva.data.IdentityLogin
import com.bcw.classeviva.data.Register
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.theme.BCWTheme
import com.bcw.classeviva.ui.theme.Theme
import com.bcw.classeviva.ui.theme.ThemeSettings
import com.bcw.classeviva.ui.theme.isDarkTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * La pagina ufficiale di un registro per entrare con SPID o CIE (4.2, in beta). Sta in un'attività con la
 * sua scheda nelle app recenti: per confermare l'accesso si passa spesso a un'altra app (CieID, quella
 * del gestore SPID) e, tornando in BCW dalla sua icona, Android chiuderebbe una pagina aperta sopra
 * `MainActivity` (`singleTask`). Così invece l'accesso resta dov'era e il pulsante lo riporta davanti.
 *
 * Sulle pagine di SPID, CIE e del Ministero BCW non esegue nulla e non legge nulla: guarda solo quelle del
 * registro, per ciò che chiude l'accesso (`IdentityLogin`). Cookie e dati si cancellano prima e dopo.
 */
class IdentityLoginActivity : ComponentActivity() {
    private val model get() = (application as BCWApplication).model
    private var web by mutableStateOf<WebView?>(null)
    private var login by mutableStateOf(IdentityLogin(Register.classeviva))
    private var host by mutableStateOf("")
    private var loaded by mutableFloatStateOf(0f)
    /** L'accesso sul sito è finito: il registro apre l'account. */
    private var entering by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var cieIDMissing by mutableStateOf(false)
    /** I figli tra cui scegliere, con l'accesso già fatto. */
    private var choice by mutableStateOf<APIError.NeedsProfileChoice?>(null)
    private var tokenWatch: Job? = null

    private val cieID = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        IdentityLogin.cieResult(result.data?.getStringExtra("URL"))?.let { web?.loadUrl(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        restart()
        setContent {
            val settings = ThemeSettings.from(model.preferences)
            BCWTheme(settings) {
                val dark = isDarkTheme(settings)
                LaunchedEffect(dark) {
                    val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                IdentityLoginScreen(
                    register = login.register, web = web, host = host, progress = loaded, entering = entering, error = error,
                    onRestart = ::restart, onClose = ::close,
                )
                if (cieIDMissing) CieIDMissingDialog(
                    onInstall = { cieIDMissing = false; openExternal("https://play.google.com/store/apps/details?id=${IdentityLogin.CIEID_PACKAGE}") },
                    onDismiss = { cieIDMissing = false },
                )
                choice?.let { asked ->
                    ProfileChoiceDialog(asked.choices, onChoose = { ident ->
                        choice = null
                        asked.credentials?.let { signIn { model.signInWithIdentity(it.copy(ident = ident)) } }
                    }, onDismiss = { choice = null; close() })
                }
            }
        }
    }

    /** Un altro registro o un altro account: l'accesso di prima non serve più. Lo stesso torna davanti com'era. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val same = EXTRAS.all { intent.getStringExtra(it) == this.intent.getStringExtra(it) }
        setIntent(intent)
        if (!same && (!entering || choice != null)) restart()
    }

    override fun onDestroy() {
        tokenWatch?.cancel()
        web?.destroy()
        web = null
        if (isFinishing) clearWebData()
        super.onDestroy()
    }

    /** Da capo, con una pagina nuova e senza l'accesso di prima. */
    private fun restart() {
        tokenWatch?.cancel()
        entering = false
        error = null
        choice = null
        loaded = 0f
        login = IdentityLogin(Register.of(intent.getStringExtra(REGISTER)) ?: Register.classeviva, intent.getStringExtra(SCHOOL))
        host = login.startHost
        web?.destroy()
        web = null
        val view = createWebView()
        if (view == null) {
            error = "Su questo telefono manca Android System WebView, che serve ad aprire la pagina di ${login.register.title}."
            return
        }
        clearWebData()
        web = view
        view.loadUrl(login.startURL)
    }

    private fun clearWebData() {
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
            WebStorage.getInstance().deleteAllData()
        }
    }

    /** Chiude la pagina e torna a BCW, anche se nel frattempo si è passati da un'altra app. */
    private fun close() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finishAndRemoveTask()
    }

    private fun finish(finished: IdentityLogin.Step.Finished) {
        if (entering) return
        tokenWatch?.cancel()
        web?.stopLoading()
        val register = login.register
        val ident = intent.getStringExtra(IDENT)
        signIn { model.signInWithIdentity(register, finished, ident) }
    }

    /** Ciò che chiude l'accesso vale circa un minuto, quindi si usa subito e non ci si ferma con questa schermata. */
    private fun signIn(enter: suspend () -> Unit) {
        entering = true
        model.scope.launch {
            try {
                enter()
                if (!isFinishing && !isDestroyed) close()
            } catch (e: APIError.NeedsProfileChoice) {
                choice = e
            } catch (e: Exception) {
                entering = false
                error = e.message ?: "Accesso non riuscito."
            }
        }
    }

    // MARK: Pagina

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView? = runCatching {
        WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.apply {
                // Le pagine di SPID e CIE lo richiedono; BCW non aggiunge nessun oggetto suo alla pagina.
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            // L'accesso passa da più siti (Classeviva, Ministero, gestore), che si riconoscono con i cookie.
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = client
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) { loaded = newProgress / 100f }
                override fun onPermissionRequest(request: PermissionRequest) = request.deny()
            }
        }
    }.getOrNull()

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val step = login.step(request.url.toString(), view.url)
            if (step == IdentityLogin.Step.Follow) return false
            // Nei riquadri interni alla pagina si va solo su altre pagine, mai in un'app.
            if (request.isForMainFrame) take(step, view)
            return true
        }

        private fun take(step: IdentityLogin.Step, view: WebView) = when (step) {
            IdentityLogin.Step.Follow, IdentityLogin.Step.Block -> Unit
            is IdentityLogin.Step.Load -> view.loadUrl(step.url)
            is IdentityLogin.Step.CieID -> openCieID(step.url)
            is IdentityLogin.Step.External -> openExternal(step.url)
            is IdentityLogin.Step.Finished -> finish(step)
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            tokenWatch?.cancel()
            IdentityLogin.host(url)?.let { host = it }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            IdentityLogin.host(url)?.let { host = it }
            login.preparation(url)?.let { view.evaluateJavascript(it, null) }
            login.finishedAt(url) { CookieManager.getInstance().getCookie(it) }?.let(::finish)
            if (login.isResultPage(url)) watchToken(view)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
            if (!request.isForMainFrame || entering) return
            // Un modulo inviato che finisce in un'app può non passare da `shouldOverrideUrlLoading`.
            if (failure.errorCode == ERROR_UNSUPPORTED_SCHEME) {
                take(login.step(request.url.toString(), view.url), view)
                return
            }
            error = when (failure.errorCode) {
                ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_TIMEOUT, ERROR_IO -> "La pagina non risponde. Controlla la connessione e riprova."
                else -> "${request.url.host ?: "La pagina"} non si è aperta (errore ${failure.errorCode})."
            }
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            tokenWatch?.cancel()
            web = null
            view.destroy()
            if (!entering) error = "Android ha chiuso la pagina dell'accesso. Riprova."
            return true
        }
    }

    /** Sulla pagina finale prima si sceglie il profilo, poi compare il token: si guarda finché la pagina resta aperta. */
    private fun watchToken(view: WebView) {
        tokenWatch?.cancel()
        tokenWatch = lifecycleScope.launch {
            while (!entering && web === view && login.isResultPage(view.url)) {
                view.evaluateJavascript(IdentityLogin.READ_TOKEN) { result -> login.tokenFromPage(result)?.let(::finish) }
                delay(400)
            }
        }
    }

    // MARK: Altre app

    /** CieID legge la carta e restituisce la pagina da cui continuare (manuale tecnico della CIE, cap. 7). */
    private fun openCieID(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).setClassName(IdentityLogin.CIEID_PACKAGE, IdentityLogin.CIEID_ACTIVITY)
        try {
            cieID.launch(intent)
        } catch (e: ActivityNotFoundException) {
            cieIDMissing = true
        } catch (e: SecurityException) {
            cieIDMissing = true
        }
    }

    /** L'app del gestore SPID. L'indirizzo lo decide una pagina, quindi non può scegliere né l'attività né i permessi. */
    private fun openExternal(url: String) {
        val intent = runCatching {
            if (url.startsWith("intent:", ignoreCase = true)) Intent.parseUri(url, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(url))
        }.getOrNull() ?: return
        if (intent.`package` == packageName) return
        val fallback = intent.getStringExtra("browser_fallback_url")
        intent.component = null
        intent.selector = null
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            val page = IdentityLogin.cieResult(fallback)
            if (page != null) web?.loadUrl(page) else Toast.makeText(this, "Per continuare serve l'app del tuo gestore SPID.", Toast.LENGTH_LONG).show()
        } catch (e: SecurityException) {
            Toast.makeText(this, "Non è stato possibile aprire l'app del tuo gestore SPID.", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private const val REGISTER = "register"
        private const val SCHOOL = "school"
        private const val IDENT = "ident"
        private val EXTRAS = listOf(REGISTER, SCHOOL, IDENT)

        /**
         * Apre l'accesso, o riporta davanti quello già aperto. `ident` è il profilo di cui si rifà l'accesso,
         * `school` il codice della scuola se è già stato scritto.
         */
        fun open(context: Context, register: Register, school: String? = null, ident: String? = null) =
            context.startActivity(Intent(context, IdentityLoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(REGISTER, register.name).putExtra(SCHOOL, school?.trim()?.ifEmpty { null }).putExtra(IDENT, ident))
    }
}

@Composable
private fun IdentityLoginScreen(
    register: Register, web: WebView?, host: String, progress: Float, entering: Boolean, error: String?, onRestart: () -> Unit, onClose: () -> Unit,
) {
    BackHandler { if (!entering && error == null && web?.canGoBack() == true) web.goBack() else onClose() }
    Column(Modifier.fillMaxSize().background(Theme.scheme.surfaceContainer).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon("x", contentDescription = "Chiudi") }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text("SPID o CIE", style = Theme.type.style(18, 550, rounded = true), color = Theme.scheme.onSurface, maxLines = 1)
                // Il sito su cui si sta scrivendo, come nella barra di un browser.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon("lock", size = 13.dp, tint = Theme.scheme.onSurfaceVariant)
                    Text(host, style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                }
            }
            if (!entering) IconButton(onClick = onRestart) { Icon("refresh", contentDescription = "Ricomincia") }
        }
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            if (progress < 1f && error == null && !entering) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Theme.scheme.surface), contentAlignment = Alignment.Center) {
            when {
                entering -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    LoadingIndicator(Modifier.size(56.dp))
                    Text("Accesso a ${register.title}…", style = Theme.type.style(16, 500), color = Theme.scheme.onSurfaceVariant)
                }
                error != null -> EmptyState("Accesso non riuscito", "alertTriangle", error, actions = { Button(onClick = onRestart) { Text("Ricomincia") } })
                web != null -> key(web) {
                    AndroidView(factory = { web.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun CieIDMissingDialog(onInstall: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Serve l'app CieID") },
        text = { Text("Per leggere la Carta d'identità elettronica con il telefono serve CieID, l'app del Ministero dell'Interno. Installala, attiva la tua carta e torna qui.") },
        confirmButton = { TextButton(onClick = onInstall) { Text("Installa") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}
