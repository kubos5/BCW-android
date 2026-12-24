package com.bcw.classeviva.data

import android.content.SharedPreferences
import com.bcw.classeviva.data.smart.EventChange
import com.bcw.classeviva.data.smart.SubjectNames
import com.bcw.classeviva.data.smart.elided
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.parseJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDateTime

/**
 * Notifiche delle novità: dopo ogni aggiornamento si confrontano voti, comunicazioni, note,
 * assenze e compiti/verifiche futuri con quelli già visti (per account) e si notificano solo i
 * tipi attivi in Impostazioni › Notifiche. La prima volta si ricorda senza notificare; più di 4
 * novità di un tipo diventano una notifica riassuntiva. Mai nella demo.
 *
 * Ogni tipo parte appena i suoi dati sono arrivati (`process` con `kinds`, da `AppModel.refreshAll`),
 * senza aspettare il resto dell'aggiornamento (come iOS 4.1: una fonte lenta non fa più arrivare in
 * ritardo le altre). Con "Nascondi i dettagli" (`Preferences.notificationsHideDetails`) le notifiche
 * dicono solo cosa c'è di nuovo: niente voti, testi, titoli o docenti.
 */
object News {
    private const val MAX_SEEN = 3000
    private fun key(owner: String, kind: NewsKind) = "bcw.seenNews.$owner.${kind.name}"

    /**
     * Una novità: `privateTitle` è il titolo senza dettagli (es. "Nuovo voto di matematica") e
     * `privateSummary` quello che può comparire nel riepilogo senza dettagli (es. la materia).
     */
    data class Item(val id: String, val title: String, val body: String, val privateTitle: String, val privateSummary: String? = null)

    /** Testo delle notifiche senza dettagli. */
    fun privateBody(kind: NewsKind): String = when (kind) {
        NewsKind.grades -> "Apri BCW per vederlo"
        NewsKind.notices, NewsKind.notes -> "Apri BCW per leggerla"
        NewsKind.absences, NewsKind.agenda -> "Apri BCW per i dettagli"
    }

    /** Esempio di notifica per le anteprime (Impostazioni e introduzione), con o senza dettagli. */
    fun sample(kind: NewsKind, hidingDetails: Boolean): Pair<String, String> = when (kind) {
        NewsKind.grades -> if (hidingDetails) "Nuovo voto di matematica" to privateBody(kind) else "Matematica: 8½" to "Scritto · Equazioni di secondo grado"
        NewsKind.notices -> if (hidingDetails) "Nuova comunicazione" to privateBody(kind) else "Uscita didattica al museo" to "Circolari"
        NewsKind.notes -> if (hidingDetails) "Nuova annotazione" to privateBody(kind) else "Annotazione · Rossi Maria" to "Ha dimenticato il materiale"
        NewsKind.absences -> if (hidingDetails) "Nuovo ritardo" to privateBody(kind) else "Ritardo del 2 dic" to "Da giustificare"
        NewsKind.agenda -> if (hidingDetails) "Nuova verifica" to privateBody(kind) else "Verifica di fisica · 4 dic" to "Capitolo 5: la dinamica"
    }

    fun items(model: AppModel, kind: NewsKind): List<Item> = when (kind) {
        NewsKind.grades -> model.grades.filter { !it.canceled }.map { g ->
            val subject = g.subjectName
            Item(
                g.id.toString(), "$subject: ${g.displayValue}", listOfNotNull(g.componentName, g.notes).filter { it.isNotBlank() }.joinToString(" · "),
                privateTitle = "Nuovo voto di ${SubjectNames.inSentence(subject)}", privateSummary = subject,
            )
        }
        NewsKind.notices -> model.notices.map { Item(it.id.toString(), it.title, it.category, privateTitle = "Nuova comunicazione") }
        NewsKind.notes -> model.notes.map { n ->
            val fresh = if (n.category == NoteCategory.NTWN) "Nuovo" else "Nuova"
            Item(
                "${n.category.code}-${n.id}", "${n.category.singular} · ${n.authorName}", n.text,
                privateTitle = "$fresh ${n.category.singular.lowercase(Dates.italian)}",
            )
        }
        NewsKind.absences -> model.absences.map { a ->
            Item(
                a.id.toString(), "${a.kind.title} del ${Fmt.shortDay(a.date)}", if (a.isJustified) "Giustificata" else "Da giustificare",
                privateTitle = if (a.kind == AbsenceKind.absence) "Nuova assenza" else "Nuovo evento in Assenze e ritardi",
            )
        }
        NewsKind.agenda -> {
            // Solo compiti e verifiche futuri: quelli passati aggiunti in ritardo non servono.
            val today = Dates.today().atStartOfDay()
            model.agenda.filter { (it.kind != AgendaKind.event || it.smart?.change is EventChange.Notice) && !it.begin.isBefore(today) }.map { e ->
                val isTest = e.kind == AgendaKind.test
                // L'avviso di una verifica spostata o annullata (dalla 4.2 non conta più come una verifica).
                (e.smart?.change as? EventChange.Notice)?.let { c ->
                    val what = if (c.cancelled) "annullata" else c.to?.let { "spostata al ${Fmt.shortDay(it)}".elided() } ?: "rinviata"
                    return@map Item(
                        e.id.toString(), "Verifica di ${SubjectNames.inSentence(e.title)} $what", e.notes,
                        privateTitle = if (c.cancelled) "Verifica annullata" else "Verifica spostata", privateSummary = Fmt.shortDay(e.day),
                    )
                }
                Item(
                    e.id.toString(), "${if (isTest) "Verifica" else "Compiti"} di ${SubjectNames.inSentence(e.title)} · ${Fmt.shortDay(e.day)}", e.notes,
                    privateTitle = if (isTest) "Nuova verifica" else "Nuovi compiti", privateSummary = Fmt.shortDay(e.day),
                )
            }
        }
    }

    /**
     * Controlla le novità dei tipi indicati (di serie tutti). Senza `establishingBaseline` un tipo mai
     * visto per l'account resta com'è: non si ricorda nulla (serve all'agenda, che arriva in due parti).
     */
    fun process(model: AppModel, store: SharedPreferences, kinds: Set<NewsKind> = NewsKind.entries.toSet(), establishingBaseline: Boolean = true) {
        val owner = model.activeAccountID ?: return
        if (model.isDemo) return
        val prefs = model.preferences
        val toNotify = mutableListOf<Pair<NewsKind, List<Item>>>()
        for (kind in NewsKind.entries) {
            if (kind !in kinds) continue
            val current = items(model, kind)
            if (kind == NewsKind.agenda) markFirstReading(model, store, owner)
            val stored = store.getString(key(owner, kind), null)?.let { parseJson(it) as? JsonArray }?.mapNotNull { (it as? JsonPrimitive)?.content }
            if (stored == null) {
                // Prima volta: si ricorda tutto senza notificare (solo se i dati sono arrivati).
                if (establishingBaseline && current.isNotEmpty()) write(store, owner, kind, current.map { it.id }.takeLast(MAX_SEEN))
                continue
            }
            val seen = stored.toHashSet()
            val fresh = current.filter { it.id !in seen }
            if (fresh.isEmpty()) continue
            write(store, owner, kind, (stored + fresh.map { it.id }).takeLast(MAX_SEEN))
            if (prefs.newsEnabled(kind)) toNotify += kind to fresh
        }
        if (toNotify.isEmpty()) return
        val hiding = prefs.notificationsHideDetails
        val account = if (model.accounts.size > 1) model.activeAccount?.name else null
        fun withAccount(body: String) = listOfNotNull(account, body.ifEmpty { null }).joinToString("\n")
        for ((kind, fresh) in toNotify) {
            if (fresh.size > 4) {
                val lines = if (hiding) {
                    // Senza valori né testi: al più le materie dei voti, senza ripetizioni.
                    val subjects = if (kind == NewsKind.grades) fresh.mapNotNull { it.privateSummary }.distinct() else emptyList()
                    if (subjects.isEmpty()) privateBody(kind) else subjects.take(5).joinToString(", ") + if (subjects.size > 5) "…" else ""
                } else fresh.take(5).joinToString("\n") { it.title } + if (fresh.size > 5) "\n…" else ""
                model.hooks?.notify("${kind.title}: ${fresh.size}", withAccount(lines), "bcw.news.${kind.name}.${System.currentTimeMillis()}", "news")
            } else {
                for (item in fresh) {
                    val title = if (hiding) item.privateTitle else item.title
                    val body = if (hiding) privateBody(kind) else item.body.ifEmpty { kind.title }
                    model.hooks?.notify(title, withAccount(body), "bcw.news.${kind.name}.${item.id}", "news")
                }
            }
        }
    }

    /**
     * Menu di debug: una notifica d'esempio di quel tipo (`null`: un promemoria della sera prima), con o
     * senza dettagli, come `sendTest` di iOS 4.1.
     */
    fun sendTest(context: android.content.Context, kind: NewsKind?, hidingDetails: Boolean) {
        if (kind == null) {
            val title = if (hidingDetails) "Domani: 1 verifica" else "Domani: verifica di fisica"
            val body = if (hidingDetails) "Apri BCW per i dettagli" else "Fisica: capitolo 5, la dinamica"
            com.bcw.classeviva.platform.Notifier.show(context, title, body, "bcw.debug.${System.currentTimeMillis()}", com.bcw.classeviva.platform.Notifier.REMINDERS, "bcw://dashboard")
            return
        }
        val (title, body) = sample(kind, hidingDetails)
        val link = when (kind) {
            NewsKind.grades -> "bcw://voti"
            NewsKind.agenda -> "bcw://dashboard"
            else -> "bcw://tu"
        }
        com.bcw.classeviva.platform.Notifier.show(context, title, body, "bcw.debug.${System.currentTimeMillis()}", com.bcw.classeviva.platform.Notifier.NEWS, link)
    }

    /**
     * Menu di debug: dimentica l'ultimo elemento visto di ogni tipo per l'account attivo, così al prossimo
     * aggiornamento arriva di nuovo come novità (solo con un account vero). Quanti tipi.
     */
    fun forgetLatest(model: AppModel, store: SharedPreferences): Int {
        if (model.isDemo) return 0
        val owner = model.activeAccountID ?: return 0
        var count = 0
        for (kind in NewsKind.entries) {
            val stored = store.getString(key(owner, kind), null)?.let { parseJson(it) as? JsonArray }?.mapNotNull { (it as? JsonPrimitive)?.content }
            if (stored.isNullOrEmpty()) continue
            write(store, owner, kind, stored.dropLast(1))
            count += 1
        }
        return count
    }

    /**
     * Passando alla 4.2 BCW riconosce come verifiche eventi che c'erano già: la prima volta si ricordano
     * senza notificarli (una volta per account).
     */
    private fun markFirstReading(model: AppModel, store: SharedPreferences, owner: String) {
        val flag = "bcw.smartNewsBaseline.$owner"
        if (store.getBoolean(flag, false)) return
        store.edit().putBoolean(flag, true).apply()
        markRecognizedSeen(model, store)
    }

    /** Le verifiche che BCW riconosce negli eventi del registro c'erano già: non sono novità (anche quando arriva BCW+). */
    fun markRecognizedSeen(model: AppModel, store: SharedPreferences) {
        val owner = model.activeAccountID ?: return
        val stored = store.getString(key(owner, NewsKind.agenda), null)?.let { parseJson(it) as? JsonArray }?.mapNotNull { (it as? JsonPrimitive)?.content } ?: return
        val read = model.agenda.filter { it.smart?.registerKind == AgendaKind.event }.mapTo(HashSet()) { it.id.toString() }
        // Un avviso ancora in dubbio resta fuori: se poi si capisce che è una verifica, è una novità.
        val recognized = items(model, NewsKind.agenda).map { it.id }.filter { it in read && it !in stored }
        if (recognized.isNotEmpty()) write(store, owner, NewsKind.agenda, (stored + recognized).takeLast(MAX_SEEN))
    }

    /**
     * Le prime risposte di un modello, di questo dispositivo o arrivate con l'account BCW, parlano di eventi che c'erano
     * già (una volta per account). Quelle dopo valgono come novità: il docente ha appena scritto quell'avviso.
     */
    fun markFirstGuesses(model: AppModel, store: SharedPreferences) {
        val owner = model.activeAccountID ?: return
        val flag = "bcw.smartGuessBaseline.$owner"
        if (model.isDemo || model.smartGuesses.isEmpty() || store.getBoolean(flag, false) || store.getString(key(owner, NewsKind.agenda), null) == null) return
        store.edit().putBoolean(flag, true).apply()
        markRecognizedSeen(model, store)
    }

    /**
     * Dopo una correzione dell'utente (`AppModel.correct`): un evento diventato verifica a mano non è una
     * novità. Vale solo se le novità dell'agenda sono già state viste una volta.
     */
    fun markAgendaSeen(model: AppModel, store: SharedPreferences) {
        val owner = model.activeAccountID ?: return
        val stored = store.getString(key(owner, NewsKind.agenda), null)?.let { parseJson(it) as? JsonArray }?.mapNotNull { (it as? JsonPrimitive)?.content } ?: return
        val seen = stored.toHashSet()
        val fresh = items(model, NewsKind.agenda).map { it.id }.filter { it !in seen }
        if (fresh.isNotEmpty()) write(store, owner, NewsKind.agenda, (stored + fresh).takeLast(MAX_SEEN))
    }

    private fun write(store: SharedPreferences, owner: String, kind: NewsKind, ids: List<String>) {
        store.edit().putString(key(owner, kind), JsonArray(ids.map { JsonPrimitive(it) }).toString()).apply()
    }
}

/** Promemoria: la sera prima di ogni compito o verifica, all'ora scelta. */
object Reminders {
    /** Esempio per l'anteprima delle Impostazioni e dell'introduzione, con o senza dettagli. */
    fun sample(hidingDetails: Boolean): Pair<String, String> =
        if (hidingDetails) "Domani: 1 verifica e 1 compito" to "Apri BCW per i dettagli"
        else "Domani: verifica di fisica" to "Fisica: capitolo 5, la dinamica\nMatematica: esercizi a pagina 112"

    /**
     * Titolo e testo del promemoria per i compiti e le verifiche di un giorno. Senza dettagli
     * (`hidingDetails`, come iOS 4.1) solo quanti sono, senza materie né testi.
     */
    fun content(items: List<AgendaEvent>, hidingDetails: Boolean): Pair<String, String> {
        val tests = items.filter { it.kind == AgendaKind.test }
        val homework = items.filter { it.kind == AgendaKind.homework }
        val notices = items.mapNotNull { it.notice }
        if (hidingDetails) {
            val parts = mutableListOf<String>()
            if (tests.isNotEmpty()) parts += if (tests.size == 1) "1 verifica" else "${tests.size} verifiche"
            if (homework.isNotEmpty()) parts += if (homework.size == 1) "1 compito" else "${homework.size} compiti"
            if (notices.isNotEmpty()) parts += if (notices.size == 1) "1 promemoria della Bacheca" else "${notices.size} promemoria della Bacheca"
            val list = if (parts.size < 3) parts.joinToString(" e ") else "${parts.dropLast(1).joinToString(", ")} e ${parts.last()}"
            return "Domani: $list" to "Apri BCW per i dettagli"
        }
        val title = if (tests.isEmpty() && homework.isEmpty() && notices.isNotEmpty()) {
            val date = notices[0].date
            val what = date.fullTitle.replaceFirstChar(Char::lowercase)
            if (notices.size > 1) "Domani: ${notices.size} promemoria della Bacheca" else if (date.action.isDeadline) "Entro domani: $what" else "Domani: $what"
        } else if (tests.isNotEmpty()) {
            if (tests.size == 1) "Domani: verifica di ${tests[0].title.lowercase(Dates.italian)}" else "Domani: ${tests.size} verifiche"
        } else {
            if (homework.size == 1) "Compiti per domani" else "${homework.size} compiti per domani"
        }
        return title to items.joinToString("\n") { e -> e.notice?.let { if (items.size == 1) it.noticeTitle else "${it.date.fullTitle}: ${it.noticeTitle}" } ?: "${e.title}: ${e.notes}" }
    }

    fun plan(events: List<AgendaEvent>, hour: Int, completed: Set<Long>, now: LocalDateTime = LocalDateTime.now(), hidingDetails: Boolean = false): List<ReminderPlanItem> {
        val horizon = now.plusDays(14)
        val relevant = events.filter { (it.kind != AgendaKind.event || it.notice != null) && it.begin.isAfter(now) && it.begin.isBefore(horizon) && it.id !in completed }
            .sortedBy { it.begin }
        val plan = mutableListOf<ReminderPlanItem>()
        for ((day, items) in relevant.groupBy { it.day }.toSortedMap().entries.take(40)) {
            val fire = day.minusDays(1).atTime(hour.coerceIn(0, 23), 0)
            if (!fire.isAfter(now)) continue
            val (title, body) = content(items, hidingDetails)
            plan += ReminderPlanItem("bcw.agenda.${Dates.dayKey(day)}", fire, title, body)
        }
        return plan
    }
}
