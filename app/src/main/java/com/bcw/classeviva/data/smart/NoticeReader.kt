package com.bcw.classeviva.data.smart

import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.time.LocalDate
import java.time.LocalTime

/** Che cosa chiede una circolare per una data. */
enum class NoticeAction(val title: String, val icon: String) {
    pay("Da pagare", "euro"),
    handIn("Da consegnare", "signature"),
    join("Adesione", "thumbsUp"),
    due("Scadenza", "hourglass"),
    event("Appuntamento", "calendar");

    val isDeadline: Boolean get() = this != event
}

/** Una data che conta trovata in una circolare: una scadenza o un appuntamento. */
data class NoticeDate(
    val day: LocalDate,
    /** L'ultimo giorno, per ciò che ne dura più di uno. */
    val to: LocalDate? = null,
    val time: LocalTime? = null,
    val action: NoticeAction,
    /** "Da pagare", "Uscita didattica", "Sciopero"… */
    val title: String,
    /** "€ 25", com'è scritto nella circolare. */
    val amount: String? = null,
    /** La frase della circolare: chi legge deve poter controllare. */
    val quote: String,
) {
    val fullTitle: String get() = listOfNotNull(title, amount).joinToString(" · ")

    /** "Entro mercoledì 20 gennaio alle 12:00", "Venerdì 29 gennaio", "Dal 18 al 22 febbraio". */
    fun whenText(): String {
        val hour = time?.let { " alle ${Fmt.time(day.atTime(it))}" }.orEmpty()
        return when {
            action.isDeadline -> "Entro ${Fmt.longDay(day).lowercase(Dates.italian)}$hour"
            to != null -> if (to.month == day.month) "Dal ${day.dayOfMonth} al ${Fmt.dayMonth(to)}" else "Dal ${Fmt.dayMonth(day)} al ${Fmt.dayMonth(to)}"
            else -> Fmt.longDay(day).replaceFirstChar { it.uppercase() } + hour
        }
    }

    /** Nell'elenco della Bacheca: "Entro 20 gen". */
    fun shortWhen(): String = if (action.isDeadline) "Entro ${Fmt.shortDay(day)}" else Fmt.shortDay(day)
}

/** Le date sicure e le frasi con una data su cui le regole non sanno che dire. */
data class NoticeReading(val dates: List<NoticeDate>, val doubts: List<NoticeDate> = emptyList())

/**
 * Cerca nelle circolari le scadenze (moduli, pagamenti, adesioni) e gli appuntamenti. Le frasi con una data si
 * dividono per ciò che dicono: "entro", "scadenza" e simili fanno una scadenza, le parole di ciò che succede a scuola
 * un appuntamento. La data della circolare, quelle di leggi e protocolli e quelle passate non contano.
 */
object NoticeReader {
    private const val MAX_DATES = 6
    private const val MAX_QUOTE = 220
    private const val MAX_SENTENCE = 1500

    private val deadline = Regex("\\bentro\\b(?! \\d+ (?:giorn|ore|minut))|\\bnon oltre\\b|\\bscaden\\w+|\\bscad(?:e|ono|ra|ranno)\\b|(?<!\\bal )(?<!\\ba )\\btermine\\b(?! dell[ea] (?:lezion|attivit))|\\bultimo giorno\\b|\\bchiusura dell[ea] (?:iscrizion|adesion|domand)|\\bimprorogabil")
    private val deadlineAfter = Regex("^,? ?\\(?(?:(?:e|sara) (?:il |la |l')?(?:termine|scadenza|ultimo giorno)\\b|scad|termine ultimo|ultimo giorno)")
    private val until = Regex("\\bfino (?:al?\\b|all')[^,]*$|\\b(?:al\\b|all') ?(?:\\w+ )?$")
    private val from = Regex("\\b(?:dal?\\b|dall'|dalle (?:ore )?[\\d:.,]+ del\\b) ?(?:giorno )?(?:\\w+ )?$")
    private val through = Regex("^[°º^]?,? ?(?:\\w+ )?(?:fino )?(?:al?\\b|all'|alle (?:ore )?[\\d:.,]+ del\\b) ?(?:giorno )?(?:\\w+ )?$")
    /** "15-19 marzo". */
    private val dashed = Regex("(?:\\bdal )?(?<![\\d/.-])(\\d{1,2}) ?[-–] ?(\\d{1,2}) (?=(?:${SmartDates.months.joinToString("|")})\\b)")
    /** "Il corso si conclude il 30 aprile": la fine di una cosa che dura non è un appuntamento. */
    private val ending = Regex("\\b(?:conclu\\w+|terminer\\w+|finir\\w+)\\b[^,]{0,14}$")
    private val handIn = Regex("\\b(?:ri)?consegn|\\brestitu|\\bpresentare\\b|\\bpresentat[aeio]\\b|\\bfar pervenire|\\bpervenire")
    private val pay = Regex("\\bpagament|\\bpagar|\\bpagat|\\bversa(?:re|ment|t[aeio]|ndo)|\\bquot[ae]\\b|\\bpagopa|\\bbonific|\\bbollettin|\\bacconto|\\bsaldo\\b|\\bcaparra")
    private val cash = Regex("\\bquot[ae]\\b|\\bsomm[ae]\\b|\\bimport[oi]\\b|\\bsaldo\\b|\\bacconto\\b|\\bcontribut")
    private val form = Regex("\\bautorizzazion|\\btagliand|\\bmodul[oi]\\b|\\bfirmat|\\bcertificat[oi]\\b|\\bdocumentazion|\\bliberatori|\\bricevut[ae]\\b")
    private val join = Regex("\\badesion|\\baderi|\\biscri[vtz]|\\bprenota|\\bcandidatur")
    private val answer = Regex("\\bregistrar|\\bcompila|\\bdomand[ae]\\b|\\bconfermar|\\bsegnalar|\\bcomunicar|\\bpartecipazione\\b|\\bintend\\w+ partecip")
    private val held = Regex("\\bsi (?:svolg|terr|effettu|riun)|\\bavr(?:a|anno) (?:luogo|inizio)|\\b(?:e|sono|sara|saranno|resta|stat[aeio]) (?:convocat|indett|fissat|previst|programmat|organizzat|proclamat)|\\bpartecip(?:er|an)|\\bavra inizio|\\binizier|\\bin programma\\b|\\bappuntamento\\b|\\bsar(?:a|anno) (?:present[ei] )?(?:a scuola|in istituto)")

    /** Come chiamare un appuntamento, dalla parola più precisa alla più generica. */
    private val kinds = listOf(
        "\\bscioper" to "Sciopero",
        "\\bentr\\w+ (?:alle|dopo)\\b.{0,40}\\busci\\w+ (?:alle|dopo)" to "Orario diverso",
        "\\buscit\\w+ anticipat|\\b(?:uscira|usciranno) (?:alle|dopo|in anticipo)|\\blezioni terminer\\w+|\\btermine anticipat" to "Uscita anticipata",
        "\\b(?:entrat|ingress)\\w+ (?:posticipat|ritardat)|\\bentrer(?:a|anno) alle" to "Entrata posticipata",
        "\\b(?:scuola|istituto|plesso|sede|edificio|uffici)\\b.{0,30}\\bchius|\\bchiusura (?:della scuola|dell'istituto|del plesso|della sede|prefestiv|straordinari|pomeridian)" to "Scuola chiusa",
        "\\bsospension\\w+ (?:dell\\w+|di) (?:lezion|attivit)|\\blezioni.{0,20}\\bsospes" to "Niente lezioni",
        "\\b(?:lezioni|attivita didattic\\w+) riprender|\\bripresa dell[ea] lezion" to "Rientro a scuola",
        "\\bviagg\\w+ (?:d'|di )?istruzion|\\bgit[ae]\\b|\\bsoggiorn|\\bstage linguistic|\\bscambi\\w* cultural|\\bsettimana bianca" to "Viaggio d'istruzione",
        "\\buscit\\w+ (?:didattic|sul territorio|a |al|di istruzion|d'istruzion|del|prevista)|\\bvisit[ae] (?:guidat|didattic|al|d'istruzion|di istruzion|a )" to "Uscita didattica",
        "\\bassemble" to "Assemblea",
        "\\bcolloqui|\\bricevimento\\b" to "Colloqui",
        "\\bconsigl\\w+ (?:di class|di istitut|d'istitut)" to "Consiglio di classe",
        "\\belezion|\\bsi voter|\\bvotazion" to "Elezioni",
        "\\bolimpiad|\\bgiochi\\b|\\bgar[ae]\\b|\\btorne[oi]\\b|\\bcampionat|\\bcorsa campestre" to "Gara",
        "\\bsimulazion" to "Simulazione",
        "\\binvalsi\\b" to "Prove Invalsi",
        "\\besam[ei]\\b" to "Esame",
        "\\bspettacol|\\bteatr|\\bproiezion|\\bcinema\\b|\\bconcert[oi]\\b" to "Spettacolo",
        "\\bopen day\\b|\\borientament|\\bscuola aperta\\b" to "Orientamento",
        "\\bscrutin|\\bpagell" to "Pagelle",
        "(?<!\\bin )(?<!\\bnel )\\bcors[oi]\\b|\\brecuper|\\blaborator" to "Corso",
        "\\bsportell" to "Sportello",
        "\\briunion" to "Riunione",
        "\\bincontr[oi]\\b" to "Incontro",
        "\\bconferenz|\\bconvegn|\\bseminar|\\bwebinar|\\bmanifestazion|\\bcelebrazion|\\bmostra\\b|\\bfesta\\b|\\bevento\\b" to "Evento",
    ).map { (pattern, title) -> Regex(pattern) to title }

    /** "Prot. n. 1234 del", "la circolare 41 del", "D.M. 5": la data di un altro documento. */
    private val reference = Regex("\\b(?:circ\\w*|prot\\w*|not[ae]|decret\\w*|d\\. ?m|dm|d\\. ?l(?:gs)?|dl(?:gs)?|d\\. ?p\\. ?[rc](?:\\. ?m)?|dp[rc]m?|legg[ei]|l\\.|deliber\\w*|ordinanz\\w*|regolament\\w*|verbal\\w*|ccnl|c\\.c\\.n\\.l|contratt\\w*|accord\\w*|comunicazion\\w*|avvis[oi])\\b\\.?[^,;]{0,40}?\\b(?:del|dell'|in data|n\\.? ?\\d+/?\\d*)? ?$")
    /** L'intestazione: "Milano, 12 gennaio 2027", "Roma, lì 12/01/2027". */
    private val letterhead = Regex("^ ?(?:[a-z']+(?: [a-z']+){0,3}(?:,| li'?)(?: li'?)?|data:?|in data) ?$")
    private val clock = Regex("\\b(?:(?:ore|h) ?(\\d{1,2})(?:[:.,](\\d{2}))?|(?:alle|dalle) (\\d{1,2})[:.](\\d{2}))(?!\\d|/)")
    private val money = Regex("(?:€|\\beuro\\b|\\beur\\b)\\s*(\\d{1,3}(?:\\.\\d{3})+|\\d{1,5})(?:[.,](\\d{2})(?!\\d))?|(?<![\\d.,/])(\\d{1,3}(?:\\.\\d{3})+|\\d{1,5})(?:[.,](\\d{2}))?(?:,=)?\\s*(?:€|euro\\b|eur\\b)", RegexOption.IGNORE_CASE)

    /**
     * `texts`: il testo della comunicazione e quello degli allegati. `published` è il giorno della circolare: le date
     * senza anno partono da lì.
     */
    fun read(title: String, texts: List<String>, published: LocalDate): NoticeReading {
        val titleKind = kind(ruleText(title))
        val found = mutableListOf<NoticeDate>()
        val doubts = mutableListOf<NoticeDate>()
        // Una tabella senza punteggiatura può essere una "frase" lunghissima.
        val sentences = texts.flatMap(::sentences).flatMap { if (it.length > MAX_SENTENCE) it.chunked(MAX_SENTENCE) else listOf(it) } + title
        for (s in sentences) readSentence(s, titleKind, published, found, doubts)
        // Un solo importo in tutta la circolare è quello da pagare.
        val prices = sentences.flatMap(::amounts).distinct()
        val dates = found.map { if (it.action == NoticeAction.pay && it.amount == null) it.copy(amount = prices.singleOrNull()) else it }
            // La stessa data torna spesso (nel titolo, nel testo e nell'allegato): vale la prima volta.
            .distinctBy { if (it.action.isDeadline) it.day to it.action else it.day to null }
            .let { all -> all.filter { d -> d.action != NoticeAction.due || all.none { it.day == d.day && it.action.isDeadline && it.action != NoticeAction.due } } }
        val known = dates.map { it.day }.toSet()
        return NoticeReading(
            (dates.filter { it.action.isDeadline } + dates.filter { !it.action.isDeadline }).take(MAX_DATES).sortedWith(compareBy({ it.day }, { it.action })),
            doubts.filter { it.day !in known }.distinctBy { it.day }.take(MAX_DATES),
        )
    }

    private fun kind(text: String): String? = kinds.firstOrNull { it.first.containsMatchIn(text) }?.second

    private fun action(text: String): NoticeAction? = when {
        // "La quota va consegnata al rappresentante".
        handIn.containsMatchIn(text) -> if (cash.containsMatchIn(text) && !form.containsMatchIn(text)) NoticeAction.pay else NoticeAction.handIn
        pay.containsMatchIn(text) -> NoticeAction.pay
        join.containsMatchIn(text) -> NoticeAction.join
        form.containsMatchIn(text) -> NoticeAction.handIn
        answer.containsMatchIn(text) -> NoticeAction.join
        else -> null
    }

    private fun amounts(sentence: String): List<String> = money.findAll(sentence).mapNotNull { m ->
        val whole = (m.groupValues[1].ifEmpty { m.groupValues[3] }).replace(".", "").toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val cents = m.groupValues[2].ifEmpty { m.groupValues[4] }
        "€ $whole" + if (cents.isEmpty() || cents == "00") "" else ",$cents"
    }.toList()

    private fun readSentence(sentence: String, titleKind: String?, published: LocalDate, found: MutableList<NoticeDate>, doubts: MutableList<NoticeDate>) {
        val text = dashed.replace(ruleText(sentence), "dal $1 al $2 ")
        val mentions = SmartDates.find(text, published)
        if (mentions.isEmpty()) return
        val days = resolve(text, mentions, published)
        var i = 0
        while (i < mentions.size) {
            val m = mentions[i]
            val previous = if (i > 0) mentions[i - 1].range.last + 1 else 0
            val first = i
            var last = i
            val before = text.substring(previous, m.range.first)
            var day = days[i]
            var to: LocalDate? = null
            var between = ""
            // "Dal 18 al 22 febbraio": un periodo solo.
            if (from.containsMatchIn(before) && i + 1 < mentions.size) between = text.substring(m.range.last + 1, mentions[i + 1].range.first)
            if (between.isNotEmpty() && through.containsMatchIn(between)) {
                to = days[i + 1]
                last = i + 1
            }
            val after = text.substring(mentions[last].range.last + 1, mentions.getOrNull(last + 1)?.range?.first ?: text.length)
            i = last + 1
            val written = text.substring(m.range).any(Char::isDigit)
            if (day == null || (previous == 0 && letterhead.matches(before) && after.isBlank()) || reference.containsMatchIn(before) || (to == null && ending.containsMatchIn(before))) continue
            val near = before + after
            val asked = action(near) ?: action(text)
            val isPeriod = to != null || until.containsMatchIn(before)
            val isDue = deadline.containsMatchIn(before) || deadlineAfter.containsMatchIn(after) || (isPeriod && asked != null && kind(near) == null) || (isPeriod && asked == NoticeAction.join)
            // "Il sabato" o "domani" contano solo come scadenza ("entro venerdì").
            if (!written && !isDue) continue
            if (isDue && to != null) { day = to; to = null }
            if (day == null || day.isBefore(published) || (day == published && !isDue)) continue
            if (to != null && !to.isAfter(day)) to = null
            val event = kind(near) ?: if (held.containsMatchIn(near)) kind(text) ?: titleKind ?: NoticeAction.event.title else null
            val time = when {
                !isDue -> hour(after) ?: hour(before)
                last > first -> hour(between)
                else -> hour(before) ?: hour(after.take(20))
            }
            fun date(action: NoticeAction, title: String) = NoticeDate(day, to, time.takeIf { to == null }, action, title, quote = quote(sentence, m.range.first.toFloat() / text.length))
            val price = amounts(sentence).let { all -> all.singleOrNull() ?: amounts(before).singleOrNull() ?: amounts(near).singleOrNull() }
            when {
                isDue -> { val a = asked ?: NoticeAction.due; found += date(a, a.title).copy(amount = price.takeIf { a == NoticeAction.pay }) }
                event != null -> found += date(NoticeAction.event, event)
                asked == NoticeAction.pay || asked == NoticeAction.handIn -> found += date(asked, asked.title).copy(amount = price.takeIf { asked == NoticeAction.pay })
                kind(text) != null -> found += date(NoticeAction.event, kind(text)!!)
                // Una riga di una tabella non dice abbastanza nemmeno a un modello.
                m.explicit && words(sentence).count { it.length > 2 && it.none(Char::isDigit) } >= 5 -> doubts += date(NoticeAction.due, titleKind ?: NoticeAction.event.title)
            }
        }
    }

    /** I giorni delle date trovate: quelle senza mese prendono quello della data dopo, quelle senza anno vengono dopo la circolare. */
    private fun resolve(text: String, mentions: List<DateMention>, published: LocalDate): List<LocalDate?> {
        val end = Dates.schoolYear(published).end
        val out = MutableList<LocalDate?>(mentions.size) { mentions[it].from }
        for (i in mentions.indices.reversed()) {
            val m = mentions[i]
            val written = text.substring(m.range)
            var day = m.from
            val next = out.getOrNull(i + 1)
            if (!m.explicit && next != null && Regex("^[°º^]? ?(?:al?|all'|e|ed|o|,|-)(?: il| al| giorno)?(?: \\w+)? ?$").containsMatchIn(text.substring(m.range.last + 1, mentions[i + 1].range.first))) {
                // "Dal 18 al 22 febbraio", "il 18 e il 22 febbraio".
                val number = m.from.dayOfMonth
                day = runCatching { next.withDayOfMonth(number) }.getOrNull()?.takeIf { !it.isAfter(next) } ?: runCatching { next.minusMonths(1).withDayOfMonth(number) }.getOrNull() ?: day
            }
            if (day.isBefore(published.minusDays(15)) && !Regex("\\d{4}|/\\d{2}/\\d{2}\\b").containsMatchIn(written)) out[i] = day.plusYears(1).takeIf { !it.isAfter(end) } else out[i] = day
        }
        return out
    }

    private fun hour(text: String): LocalTime? {
        val m = clock.find(text) ?: return null
        val h = m.groupValues[1].ifEmpty { m.groupValues[3] }.toInt()
        val min = m.groupValues[2].ifEmpty { m.groupValues[4] }.ifEmpty { "0" }.toInt()
        return if (h in 6..23 && min in 0..59) LocalTime.of(h, min) else null
    }

    /** La frase com'è scritta; se è lunga, il pezzo attorno alla data. */
    private fun quote(sentence: String, at: Float): String {
        val s = sentence.replace(Regex("\\s+"), " ").trim().trimStart('•', '-', '·', ' ')
        if (s.length <= MAX_QUOTE) return s
        val center = (s.length * at).toInt()
        var from = (center - MAX_QUOTE * 2 / 3).coerceIn(0, s.length - MAX_QUOTE)
        var to = from + MAX_QUOTE
        if (from > 0) from = s.indexOf(' ', from).takeIf { it in 0 until center }?.plus(1) ?: from
        if (to < s.length) to = s.lastIndexOf(' ', to).takeIf { it > center } ?: to
        return (if (from > 0) "…" else "") + s.substring(from, to) + (if (to < s.length) "…" else "")
    }
}
