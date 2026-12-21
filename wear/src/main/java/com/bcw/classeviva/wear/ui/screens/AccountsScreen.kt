package com.bcw.classeviva.wear.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.bcw.classeviva.util.nameCased
import com.bcw.classeviva.wear.Route
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.LocalNav
import com.bcw.classeviva.wear.ui.components.WearScreen
import kotlinx.coroutines.launch

/** Gli account salvati sull'orologio: si cambia toccandoli, si aggiungono da qui o dal telefono, si esce. */
@Composable
fun AccountsScreen() {
    val model = LocalModel.current
    val nav = LocalNav.current
    var confirming by rememberSaveable { mutableStateOf(false) }
    WearScreen {
        title("Account")
        model.shownCloudUser?.let { user ->
            section("Account BCW")
            item("cloud-user") { Info("Nome utente", user) }
        }
        if (model.accounts.isNotEmpty()) {
            if (model.shownCloudUser != null) section("Account abbinati")
            items(model.accounts, { "account-${it.id}" }) { account ->
                val active = !model.isDemo && account.id == model.activeAccountID
                Choice(account.name.nameCased(), active, { if (!active) model.switchAccount(account.id) }, account.school?.takeIf { it.isNotEmpty() })
            }
        }
        if (model.isDemo) item("demo-active") { Choice("Demo", true, {}) }
        section("Aggiungi")
        if (typesCredentials) item("add") {
            Row(if (model.isCloud) "Abbina un account" else "Aggiungi account", { nav.go(Route.login(Route.CLASSEVIVA)) }, icon = "userPlus")
        }
        phoneAccounts(model.companion, "Account del telefono")
        if (typesCredentials && !model.isCloud) item("cloud-login") { Row("Account BCW", { nav.go(Route.login(Route.CLOUD)) }, "Accedi", "cloud") }
        if (!model.isDemo) item("demo") { Row("Prova la demo", { model.startDemo() }, icon = "sparkles") }
        item("leave") {
            val scheme = MaterialTheme.colorScheme
            Row(
                when {
                    model.isDemo -> "Esci dalla demo"
                    model.isCloud -> "Esci da BCW"
                    else -> "Esci da questo account"
                },
                { if (model.isDemo) model.signOut() else confirming = true }, icon = "logout",
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.errorContainer, contentColor = scheme.onErrorContainer, iconColor = scheme.onErrorContainer,
                ),
            )
        }
    }
    AlertDialog(
        visible = confirming, onDismissRequest = { confirming = false },
        title = { Text(if (model.isCloud) "Uscire da BCW?" else "Uscire da questo account?", textAlign = TextAlign.Center) },
        text = {
            Text(
                if (model.isCloud) "Gli account abbinati restano sul tuo account BCW. Su questo orologio tornano gli account salvati qui."
                else "L'account viene tolto solo da questo orologio.",
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirming = false
                if (model.isCloud) model.scope.launch { model.cloudSignOut() } else model.signOut()
            })
        },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { confirming = false }) },
    )
}
