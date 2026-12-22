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
        ListGroup(header = "Agenda", footer = "BCW legge il testo degli eventi e li mostra per quello che sono, con una piccola icona accanto al titolo. Sul registro non cambia nulla. Per correggerne uno tienilo premuto.") {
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
        val model = LocalModel.current
        val p = model.preferences
        ListGroup(header = "Studio", footer = "Il riassunto racconta verifiche, compiti, eventi e voti del giorno. \"Cosa studiare\" raccoglie lezioni e materiale dall'ultima verifica della materia; il piano, in Tu, distribuisce lo studio nei giorni prima.") {
            item("summary") { ToggleRow("Riassunto della giornata", p.smartSummary, { p.set("smartSummary", it); model.smart.refresh() }, icon = "sparkles") }
            item("study") { ToggleRow("Cosa studiare e piano di studio", p.smartStudy, { p.set("smartStudy", it) }, icon = "target") }
            item("forecast") { ToggleRow("Previsione della media", p.smartForecast, { p.set("smartForecast", it) }, icon = "trendingUp") }
        }
    }
}
