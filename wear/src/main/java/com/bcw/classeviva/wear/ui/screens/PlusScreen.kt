package com.bcw.classeviva.wear.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.ButtonDefaults
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.wear.removePlusTest
import com.bcw.classeviva.wear.ui.LocalModel
import com.bcw.classeviva.wear.ui.components.WearScreen
import kotlinx.coroutines.launch

/** Build del Play Store senza BCW+: BCW Companion si sblocca con lo stesso acquisto dell'app per il telefono. */
@Composable
fun PlusScreen() {
    val model = LocalModel.current
    val activity = LocalActivity.current
    var message by remember { mutableStateOf<String?>(null) }
    WearScreen {
        empty("workspacePremium", "BCW Companion richiede BCW+", "Un acquisto solo per l'orario, i widget e l'orologio. Fatto sul telefono vale anche qui.")
        item("buy") {
            Row(if (PlusStore.isPurchasing) "Attendi…" else "Sblocca", {
                if (activity != null) model.scope.launch {
                    message = when (val result = PlusStore.purchase(activity)) {
                        is PlusStore.PurchaseResult.Purchased, is PlusStore.PurchaseResult.Cancelled -> null
                        is PlusStore.PurchaseResult.Pending -> "Il pagamento è in attesa di conferma."
                        is PlusStore.PurchaseResult.Failed -> result.message
                    }
                }
            }, PlusStore.price, enabled = !PlusStore.isPurchasing, colors = ButtonDefaults.buttonColors())
        }
        item("restore") {
            Row("Ripristina acquisti", {
                model.scope.launch {
                    message = when (PlusStore.restore()) {
                        PlusStore.RestoreResult.found -> null
                        PlusStore.RestoreResult.notFound -> "Nessun acquisto trovato."
                        PlusStore.RestoreResult.unavailable -> "Google Play non risponde. Riprova più tardi."
                    }
                }
            }, enabled = !PlusStore.isRestoring)
        }
        message?.let { note(it, key = "message") }
        if (DebugOverrides.simulatesPlayStore) item("debug") { Row("Togli la prova", { removePlusTest() }, "Menu di debug", colors = ButtonDefaults.outlinedButtonColors()) }
    }
}
