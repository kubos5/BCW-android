package com.bcw.classeviva.ui.screens.settings

import androidx.compose.foundation.lazy.LazyListScope
import com.bcw.classeviva.ui.components.ButtonRow
import com.bcw.classeviva.ui.components.ListGroup
import com.bcw.classeviva.ui.components.ToggleRow
import com.bcw.classeviva.ui.shell.LocalModel
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.block

/** Impostazioni › Funzioni intelligenti: ciò che BCW ricava dai testi del registro. */
internal fun LazyListScope.smartPane() {
    block("events") {
        val model = LocalModel.current
        val ui = LocalUi.current
        val p = model.preferences
        ListGroup(header = "Agenda", footer = "BCW legge il testo degli eventi e li mostra per quello che sono, con una piccola etichetta: verifiche segnate come eventi, correzioni segnate come verifiche, prove spostate o annullate. Sul registro non cambia nulla. Per correggere un evento tienilo premuto.") {
            item("events") { ToggleRow("Riconosci verifiche e compiti", p.smartEvents, { p.set("smartEvents", it); model.rescheduleReminders() }, icon = "test") }
            val count = p.eventCorrections.size
            if (count > 0) item("corrections") {
                ButtonRow("Togli le tue correzioni", "arrowUturn", {
                    p.clearEventCorrections()
                    model.rescheduleReminders()
                    ui.toast("Correzioni tolte.")
                }, subtitle = if (count == 1) "1 evento corretto da te" else "$count eventi corretti da te")
            }
        }
    }
}
