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
    engineBlocks()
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
    block("search") {
        val p = LocalModel.current.preferences
        ListGroup(header = "Ricerca", footer = "Con le frasi puoi scrivere \"verifiche di matematica a gennaio\" o \"voti sotto il 6\", anche con qualche errore di battitura. Spenta, cerca il testo così com'è.") {
            item("search") { ToggleRow("Capisci le frasi", p.smartSearch, { p.set("smartSearch", it) }, icon = "search") }
        }
    }
    block("notices") {
        val model = LocalModel.current
        val p = model.preferences
        ListGroup(header = "Bacheca", footer = "Quando apri una comunicazione BCW cerca nel testo e negli allegati moduli, pagamenti, adesioni e appuntamenti, e ti propone di ricordarli. Quelle da leggere non vengono aperte da sole.") {
            item("notices") { ToggleRow("Trova le scadenze", p.smartNotices, { p.set("smartNotices", it); model.remindersChanged() }, icon = "hourglass") }
        }
    }
    block("day") {
        val p = LocalModel.current.preferences
        ListGroup(header = "Studio", footer = "Il riassunto è composto dai dati del registro, non da un modello. \"Cosa studiare\" raccoglie lezioni, compiti e materiale dall'ultima verifica della materia; il piano distribuisce lo studio nei giorni prima. La previsione è un calcolo sui voti recenti.") {
            item("summary") { ToggleRow("Riassunto della giornata", p.smartSummary, { p.set("smartSummary", it) }, icon = "sparkles") }
            item("study") { ToggleRow("Cosa studiare e piano di studio", p.smartStudy, { p.set("smartStudy", it) }, icon = "target") }
            item("forecast") { ToggleRow("Previsione della media", p.smartForecast, { p.set("smartForecast", it) }, icon = "trendingUp") }
        }
    }
}
