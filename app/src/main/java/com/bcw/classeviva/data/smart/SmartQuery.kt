package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.Period
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import java.text.Normalizer
import java.time.LocalDate

/** Le cose che si possono cercare. */
enum class SearchKind(val title: String, val icon: String) {
    tests("Verifiche", "test"), homework("Compiti", "book"), events("Eventi", "calendar"), grades("Voti", "graduationCap"),
    lessons("Lezioni", "bookText"), notices("Bacheca", "megaphone"), files("Materiale didattico", "folder"), notes("Note", "messageAlert"),
    absences("Assenze", "userX"),
}

/** I voti che si cercano: "sotto il 6" = da 0 a 6 escluso. */
data class GradeRange(val min: Double?, val max: Double?, val includesMin: Boolean, val includesMax: Boolean) {
    operator fun contains(value: Double): Boolean =
        (min == null || (if (includesMin) value >= min else value > min)) && (max == null || (if (includesMax) value <= max else value < max))
}

/** Un pezzo della frase che BCW ha capito, da mostrare e da togliere ("Matematica", "Gennaio"). */
data class QueryTerm(val label: String, val icon: String, val ranges: List<IntRange>)

/**
 * Una ricerca scritta a parole: "verifiche di matematica a gennaio", "voti sotto il 6". Le regole riconoscono
 * cosa si cerca, la materia, i giorni e i voti; quello che resta (`words`) si cerca nei testi.
 */
data class SmartQuery(
    /** Il testo letto, con gli errori di battitura corretti e uno spazio prima e dopo. */
    val text: String,
    val kinds: Set<SearchKind> = emptySet(),
    val subjects: List<Subject> = emptyList(),
    val from: LocalDate? = null, val to: LocalDate? = null,
    val grades: GradeRange? = null,
    /** Solo interrogazioni e voti orali. */
    val onlyOral: Boolean = false,
    /** Dal voto più alto (1) o dal più basso (-1). */
    val gradeOrder: Int = 0,
    val words: List<String> = emptyList(),
    val terms: List<QueryTerm> = emptyList(),
    /** Il testo da cercare tale e quale: con la ricerca a frasi spenta, o se nella frase non c'è altro. */
    val phrase: String? = null,
    /** Le parole corrette, con quelle scritte dall'utente. */
    val corrections: Map<String, String> = emptyMap(),
) {
    val corrected: Boolean get() = corrections.isNotEmpty()
    val hasFilters: Boolean get() = kinds.isNotEmpty() || subjects.isNotEmpty() || from != null || to != null || grades != null

    /** Il testo da scrivere nel campo dopo aver tolto un pezzo. */
    fun without(term: QueryTerm): String {
        val out = StringBuilder(text)
        for (r in term.ranges.sortedByDescending { it.first }) out.replace(r.first, r.last + 1, " ")
        return out.toString().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Ciò che resta della frase senza i pezzi capiti ("lezioni su come funziona il cuore"): si cerca per significato. Con le
     * parole dell'utente: un modello ne conosce molte più del registro, e una "corretta" potrebbe essere giusta.
     */
    val meaning: String get() {
        if (words.isEmpty()) return ""
        val out = StringBuilder(text)
        for (r in terms.flatMap { it.ranges }.sortedByDescending { it.first }) out.replace(r.first, r.last + 1, " ")
        return out.toString().replace(LETTERS) { corrections[it.value] ?: it.value }.replace(Regex("\\s+"), " ").trim()
    }

    /** Le stesse parole senza filtri: quando nessuna cosa risponde a tutta la frase. */
    fun loose(): SmartQuery = SmartQuery(text, words = words(text).filter { it !in filler && it !in stopWords })

    companion object {
        private val LETTERS = Regex("\\p{L}+")
        /** La ricerca di prima della 4.2: il testo così com'è. */
        fun plain(query: String) = SmartQuery(" ${query.trim()} ", phrase = query.trim())

        private const val NUMBER = "(\\d{1,2}(?:[.,]\\d{1,2})?|uno|due|tre|quattro|cinque|sei|sette|otto|nove|dieci)(½|\\+|-)?(?![\\p{L}\\d])"
        private val numberWords = listOf("uno", "due", "tre", "quattro", "cinque", "sei", "sette", "otto", "nove", "dieci")

        private val kindWords = listOf(
            SearchKind.tests to "verific(?:a|he)(?: (?:scritt[ae]|oral[ei]))?|compit[oi] in classe|test|prov[ae] (?:scritt[ae]|oral[ei])|interrogazion[ei](?: programmat[ae])?",
            SearchKind.homework to "compit[oi](?: (?:per|a) casa)?",
            SearchKind.events to "event[oi]",
            SearchKind.grades to "vot[oi]|valutazion[ei]|insufficienz[ae]|insufficient[ei]|sufficient[ei]",
            SearchKind.lessons to "lezion[ei]|argoment[oi](?: (?:svolt[oi]|spiegat[oi]|fatt[oi]))?|spiegazion[ei]",
            SearchKind.notices to "comunicazion[ei]|circolar[ei]|bacheca|avvis[oi]",
            SearchKind.files to "material[ei](?: didattic[oi])?|file|dispens[ae]|slide|pdf",
            SearchKind.notes to "not[ae](?: disciplinar[ei])?|annotazion[ei]|richiam[oi]",
            SearchKind.absences to "assenz[ae]|assente|ritard[oi]|uscit[ae](?: anticipat[ae])?",
        ).map { (k, p) -> k to Regex("\\b(?:$p)\\b") }

        private val oral = Regex("\\binterrogazion[ei]\\b|\\boral[ei]\\b")
        private val below = Regex("\\b(?:(?:sotto|inferior[ei]|minor[ei]|piu bass[oi]|meno|al di sotto)(?: a| al| all'| di| del| dell'| il| l')? ?|(?:<) ?)$NUMBER(?![\\d/])")
        private val above = Regex("(?:\\b(?:sopra|superior[ei]|maggior[ei]|piu alt[oi]|piu|oltre|al di sopra)(?: a| al| all'| di| del| dell'| il| l')? ?|(?:>) ?)$NUMBER(?![\\d/])")
        private val atLeast = Regex("\\b(?:almeno|minimo|dal|dall'|da) ?(?:il |l'|un )?$NUMBER(?: in su| in poi)?(?![\\d/])")
        private val atMost = Regex("\\b(?:al massimo|massimo|fino al|fino all'|fino a) ?(?:il |l'|un )?$NUMBER(?: in giu)?(?![\\d/])")
        private val between = Regex("\\b(?:tra|fra|dal|da) (?:il |l'|un )?$NUMBER (?:e|al|a|ed) (?:il |l'|un )?$NUMBER(?![\\d/])")
        private val exactly = Regex("\\b(?:vot[oi]|preso|un|gli|i|l'|il) ?$NUMBER(?![\\d/ª°]| ?(?:/|gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre))\\b")
        private val failing = Regex("\\b(?:insufficienz[ae]|insufficient[ei])\\b")
        private val passing = Regex("\\bsufficient[ei]\\b")
        private val best = Regex("\\b(?:miglior[ei]?|(?:piu )?alt[oi])\\b")
        private val worst = Regex("\\b(?:peggior[ei]?|(?:piu )?bass[oi])\\b")

        private const val MONTHS = "(gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre)"
        private const val LEAD = "(?:(?:a|ad|di|d'|in|del|nel|nel mese di|del mese di|per|durante|da|dal|dall'|entro|fino a|fino al|dopo|prima di|dopo il|prima del|il) ?)"
        private val monthRange = Regex("\\b(?:tra|fra|da|dal) $MONTHS (?:e|ed|a|ad|al) $MONTHS(?: (\\d{4}))?\\b")
        private val month = Regex("\\b((?:a partire da|da|dopo|prima di|entro|fino ad?) )?(?:(?:a|ad|di|in|nel mese di|del mese di|per|durante) )?$MONTHS(?: (\\d{4}))?\\b")
        private val week = Regex("\\b(?:(?:di|in|per|nella|della|durante la|la) )?(?:(quest[ao]|prossim[ao]|scors[ao]) settimana|settimana (prossima|scorsa|passata))\\b")
        private val monthly = Regex("\\b(?:(?:di|in|per|nel|del|il) )?(?:(questo|prossimo|scorso) mese|mese (prossimo|scorso|passato))\\b")
        private val lastDays = Regex("\\b(?:(?:di|in|negli|nelle|nell'|degli|delle|dell'|gli|le|l') ?)?(ultim[ioae]|prossim[ioae]) ?(\\d{1,3}|due|tre|quattro|cinque|sei|dieci)? (giorni|settimane|settimana|mesi|mese)\\b")
        private val coming = Regex("\\b(?:prossim[ioae]|futur[ioae]|in arrivo|in programma|da fare|che mancano|che ho ancora)\\b")
        private val gone = Regex("\\b(?:passat[ioae]|scors[ioae]|precedent[ei]|vecchi[eo]?|gia fatt[ioae]|ultim[ioae])\\b")
        private val term = Regex("\\b(?:(?:di|in|del|nel|nell'|dell'|per il|il) ?)?(?:(primo|secondo|terzo|ultimo|1|2|3|i|ii|iii)[°º^]? )?(trimestre|quadrimestre|pentamestre|periodo)\\b")
        private val span = Regex("\\b(?:dal|da|tra il|fra il|tra|fra)\\b.{0,3}$")

        /** Parole della domanda, non di quello che si cerca. */
        private val filler = (
            "mostra mostrami cerca cercami trova trovami dammi fammi vedere voglio vorrei quali quale quando quanto quanti quante dove cosa come perche ho hai abbiamo avuto preso presi fatto fatti fatta fatte sono " +
                "stato stata stati state era erano ci tutto tutti tutte tutta mio mia miei mie nostro nostri registro classe prof professore professoressa docente insegnante della sulla riguardo circa " +
                "quest questo questa questi queste anno scolastico mi mia c'e ce qual parla parlato spiegato spiegata spiegati studiato studiata studiati programma programmate programmati svolto svolti svolta trattato giorno giorni verso piu meno " +
                "ultimo ultimi ultima ultime prossimo prossimi prossima prossime"
            ).split(' ').toSet()

        /** Le parole che le regole conoscono: non sono errori di battitura, e gli errori si correggono con loro. */
        val vocabulary: Set<String> = (
            "verifica verifiche interrogazione interrogazioni compito compiti evento eventi voto voti valutazione valutazioni insufficienza insufficienze insufficienti insufficiente sufficienti sufficiente lezione lezioni argomento argomenti " +
                "spiegazione comunicazione comunicazioni circolare circolari bacheca avviso avvisi materiale materiali didattico dispensa dispense slide nota note disciplinare disciplinari annotazione annotazioni richiamo richiami " +
                "assenza assenze ritardo ritardi uscita uscite anticipata anticipate scritto scritta scritte orale orali prova prove gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre " +
                "lunedi martedi mercoledi giovedi venerdi sabato domenica oggi domani dopodomani ieri settimana settimane mese mesi giorni questa questo prossima prossimo prossime prossimi scorsa scorso ultimi ultime ultimo ultima " +
                "trimestre quadrimestre pentamestre primo secondo sotto sopra inferiori superiori maggiori minori almeno massimo migliori peggiori " +
                "matematica fisica italiano latino greco inglese francese tedesco spagnolo storia geografia filosofia scienze chimica biologia informatica diritto economia religione musica arte disegno tecnologia motorie ginnastica " +
                "programmate programmata casa arrivo"
            ).split(' ').toSet() + stopWords + filler

        /** Minuscole senza accenti, una lettera per lettera: le posizioni restano quelle del testo. */
        internal fun fold(text: String): String = buildString(text.length) {
            for (c in text) append(
                when (c) { '’', '‘', '`' -> '\''; else -> if (c.code < 128) c.lowercaseChar() else Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first().lowercaseChar() },
            )
        }

        /**
         * Corregge gli errori di battitura con le parole del registro (`known`): una parola che c'è già, o che è
         * l'inizio di un'altra (si sta ancora scrivendo), resta com'è.
         */
        fun correct(query: String, known: Map<String, Int>): String = Regex("[\\p{L}]{4,}").replace(query) { m ->
            val word = fold(m.value)
            if (word in vocabulary || word in known || vocabulary.any { it.startsWith(word) } || known.keys.any { it.contains(word) }) return@replace m.value
            // "Funziona" non è "funzioni" scritto male: è la stessa parola con un'altra desinenza, e si trova lo stesso.
            if (known.keys.any { it.length >= 5 && stem(it) == stem(word) }) return@replace m.value
            val allowed = allowedTypos(word.length)
            var bestWord: String? = null
            var bestScore = Double.MAX_VALUE
            fun consider(candidate: String, bonus: Double) {
                if (candidate.length < 4 || candidate.first() != word.first() && candidate.length < 6) return
                val d = editDistance(word, candidate, allowed)
                if (d > allowed) return
                val score = d - bonus
                if (score < bestScore) { bestScore = score; bestWord = candidate }
            }
            for (w in vocabulary) consider(w, 0.5)
            for ((w, count) in known) consider(w, minOf(count, 20) * 0.02)
            bestWord ?: m.value
        }

        internal fun parse(query: String, subjects: SchoolSubjects, periods: List<Period>, today: LocalDate, known: Map<String, Int> = emptyMap()): SmartQuery {
            val clean = query.trim().replace(Regex("\\s+"), " ")
            val fixed = correct(clean, known)
            // La correzione cambia parole intere, una per una.
            val corrections = if (fixed == clean) emptyMap() else LETTERS.findAll(fixed).map { it.value }.zip(LETTERS.findAll(clean).map { it.value }).filter { it.first != it.second }.toMap()
            val text = " $fixed "
            // Le parti già lette diventano spazi, così nessuna regola le legge due volte.
            val rest = StringBuilder(fold(text))
            val terms = mutableListOf<QueryTerm>()
            fun take(range: IntRange) { for (i in range) rest.setCharAt(i, ' ') }
            fun original(range: IntRange) = text.substring(range.first, range.last + 1).trim()

            // Cosa si cerca.
            val kinds = linkedSetOf<SearchKind>()
            var isOral = false
            var grades: GradeRange? = null
            val full = rest.toString()
            for ((kind, regex) in kindWords) for (m in regex.findAll(rest.toString()).toList()) {
                // "compiti in classe" è già una verifica; "nota" dentro "nota 7" non succede.
                kinds += kind
                if (oral.containsMatchIn(m.value)) isOral = true
                if (kind == SearchKind.grades) {
                    if (failing.containsMatchIn(m.value)) grades = GradeRange(null, 6.0, false, false) else if (passing.containsMatchIn(m.value)) grades = GradeRange(6.0, null, true, false)
                }
                val label = when {
                    isOral && kind == SearchKind.tests -> "Interrogazioni"
                    kind == SearchKind.absences && m.value.startsWith("ritard") -> "Ritardi"
                    kind == SearchKind.absences && m.value.startsWith("uscit") -> "Uscite"
                    failing.containsMatchIn(m.value) -> "Insufficienze"
                    else -> kind.title
                }
                if (terms.none { it.label == label }) terms += QueryTerm(label, kind.icon, listOf(m.range))
                take(m.range)
            }
            // "voti orali": l'aggettivo dopo.
            if (SearchKind.grades in kinds) oral.find(rest)?.let { m -> isOral = true; terms += QueryTerm("Orali", "person", listOf(m.range)); take(m.range) }

            // I voti: "sotto il 6". I numeri vicino a un mese sono giorni.
            val canBeGrade = kinds.isEmpty() || SearchKind.grades in kinds
            if (canBeGrade && grades == null) {
                fun value(m: MatchResult, i: Int): Double? {
                    val token = m.groupValues[i]
                    val base = token.replace(',', '.').toDoubleOrNull() ?: numberWords.indexOf(token).takeIf { it >= 0 }?.plus(1.0) ?: return null
                    return (base + when (m.groupValues.getOrNull(i + 1)) { "½" -> 0.5; "+" -> 0.25; "-" -> -0.25; else -> 0.0 }).takeIf { it in 0.0..10.0 }
                }
                fun isDate(m: MatchResult) = Regex("^ (?:di )?(?:$MONTHS|giorni|settiman|mes|ore)").containsMatchIn(rest.substring(m.range.last + 1))
                fun label(v: Double) = com.bcw.classeviva.util.GradeFormat.short(v)
                fun use(m: MatchResult?, label: (Double, Double) -> String, range: (Double, Double) -> GradeRange, groups: Int = 1): Boolean {
                    if (m == null || isDate(m)) return false
                    val a = value(m, 1) ?: return false
                    val b = if (groups == 2) value(m, 3) ?: return false else a
                    grades = range(a, b)
                    kinds += SearchKind.grades
                    terms += QueryTerm(label(a, b), "target", listOf(m.range))
                    take(m.range)
                    return true
                }
                val explicit = SearchKind.grades in kinds
                use(below.find(rest), { a, _ -> "Sotto il ${label(a)}" }, { a, _ -> GradeRange(null, a, false, false) }) ||
                    use(above.find(rest), { a, _ -> "Sopra il ${label(a)}" }, { a, _ -> GradeRange(a, null, false, false) }) ||
                    explicit && (
                        use(between.find(rest), { a, b -> "Da ${label(a)} a ${label(b)}" }, { a, b -> GradeRange(minOf(a, b), maxOf(a, b), true, true) }, 2) ||
                            use(atMost.find(rest), { a, _ -> "Fino a ${label(a)}" }, { a, _ -> GradeRange(null, a, false, true) }) ||
                            use(atLeast.find(rest), { a, _ -> "Almeno ${label(a)}" }, { a, _ -> GradeRange(a, null, true, false) }) ||
                            use(Regex("(?<= )$NUMBER(?= )").find(rest) ?: exactly.find(rest), { a, _ -> "Voto ${label(a)}" }, { a, _ -> GradeRange(a - 0.25, a + 0.75, true, false).let { r -> if (a % 1.0 == 0.0) r else GradeRange(a, a, true, true) } })
                        )
            }
            var order = 0
            if (SearchKind.grades in kinds) {
                best.find(rest)?.let { m -> order = 1; terms += QueryTerm("Dal più alto", "trendingUp", listOf(m.range)); take(m.range) }
                    ?: worst.find(rest)?.let { m -> order = -1; terms += QueryTerm("Dal più basso", "trendingDown", listOf(m.range)); take(m.range) }
            }

            // Quando.
            val looksBack = kinds.isNotEmpty() && kinds.all { it == SearchKind.grades || it == SearchKind.lessons || it == SearchKind.notes || it == SearchKind.absences || it == SearchKind.notices || it == SearchKind.files }
            val dates = readDates(rest.toString(), today, periods, looksBack)
            if (dates != null) { terms += QueryTerm(dates.label, "calendar", dates.ranges); dates.ranges.forEach(::take) }

            // La materia.
            val mentions = subjects.mentions(rest.toString()).filter { it.subjects.isNotEmpty() }
            val asked = mentions.firstOrNull()
            val askedSubjects = mentions.flatMap { it.subjects }.distinct()
            for (m in mentions) { terms += QueryTerm(if (m.subjects.size == 1) SubjectNames.short(m.subjects[0].name) else original(m.range).replaceFirstChar(Char::uppercaseChar), "bookText", listOf(m.range)); take(m.range) }

            val left = words(rest.toString()).filter { it !in filler && it !in stopWords && (it.length > 1 || it[0].isDigit()) }
            val result = SmartQuery(
                text = text, kinds = kinds, subjects = askedSubjects, from = dates?.from, to = dates?.to, grades = grades, onlyOral = isOral, gradeOrder = order,
                words = left, terms = terms.sortedBy { it.ranges[0].first }, corrections = corrections,
            )
            // Solo parole vuote ("la", "come"): si cerca il testo com'è.
            return if (!result.hasFilters && left.isEmpty()) result.copy(phrase = clean) else if (asked == null && !result.hasFilters && full.isBlank()) plain(query) else result
        }

        private class Dated(val from: LocalDate?, val to: LocalDate?, val label: String, val ranges: List<IntRange>)

        private fun readDates(text: String, today: LocalDate, periods: List<Period>, looksBack: Boolean): Dated? {
            val year = Dates.schoolYear(today)
            // Un mese senza anno è quello dell'anno scolastico in corso.
            fun first(name: String, y: Int?): LocalDate {
                val m = SmartDates.months.indexOf(name) + 1
                return LocalDate.of(y ?: if (m >= 9) year.start.year else year.start.year + 1, m, 1)
            }
            fun LocalDate.endOfMonth(): LocalDate = plusMonths(1).minusDays(1)
            fun title(name: String, y: String) = name.replaceFirstChar(Char::uppercaseChar) + if (y.isEmpty()) "" else " $y"

            monthRange.find(text)?.let { m ->
                val y = m.groupValues[3].toIntOrNull()
                val a = first(m.groupValues[1], y)
                val b = first(m.groupValues[2], y).endOfMonth()
                return Dated(minOf(a, b), maxOf(a, b), "${title(m.groupValues[1], "")} – ${m.groupValues[2]}", listOf(m.range))
            }
            term.find(text)?.let { m ->
                val dated = periods.filter { it.start != null && it.end != null }.sortedBy { it.start }
                val word = m.groupValues[2]
                val n = when (m.groupValues[1]) { "primo", "1", "i" -> 0; "secondo", "2", "ii" -> 1; "terzo", "3", "iii" -> 2; "ultimo" -> dated.size - 1; else -> null }
                val period = if (n != null) dated.getOrNull(n) else dated.firstOrNull { it.name.contains(word, ignoreCase = true) } ?: dated.firstOrNull { it.contains(today) }
                if (period != null) return Dated(period.start, period.end, period.name, listOf(m.range))
            }
            week.find(text)?.let { m ->
                val w = m.groupValues[1].ifEmpty { m.groupValues[2] }
                val start = Dates.startOfWeek(today).plusWeeks(if (w.startsWith("pross")) 1 else if (w.startsWith("quest")) 0 else -1)
                val label = if (w.startsWith("pross")) "Settimana prossima" else if (w.startsWith("quest")) "Questa settimana" else "Settimana scorsa"
                return Dated(start, start.plusDays(6), label, listOf(m.range))
            }
            monthly.find(text)?.let { m ->
                val w = m.groupValues[1].ifEmpty { m.groupValues[2] }
                val start = today.withDayOfMonth(1).plusMonths(if (w.startsWith("pross")) 1 else if (w.startsWith("quest")) 0 else -1)
                return Dated(start, start.endOfMonth(), title(SmartDates.months[start.monthValue - 1], ""), listOf(m.range))
            }
            lastDays.find(text)?.let { m ->
                val n = m.groupValues[2].let { t -> t.toIntOrNull() ?: mapOf("due" to 2, "tre" to 3, "quattro" to 4, "cinque" to 5, "sei" to 6, "dieci" to 10)[t] ?: 1 }.toLong()
                val unit = m.groupValues[3]
                val future = m.groupValues[1].startsWith("pross")
                val s = if (future) 1L else -1L
                val other = when { unit.startsWith("giorn") -> today.plusDays(s * n); unit.startsWith("sett") -> today.plusWeeks(s * n); else -> today.plusMonths(s * n) }
                return Dated(minOf(today, other), maxOf(today, other), original(m.value).replaceFirstChar(Char::uppercaseChar), listOf(m.range))
            }

            // Giorni precisi: "il 12 gennaio", "dal 3 al 10 dicembre", "lunedì".
            val days = SmartDates.find(text, today).filter { it.explicit || it.preposition != null && Regex("\\b(?:dal|al|entro|del|il|giorno)\\b").containsMatchIn(it.preposition) }
            if (days.isNotEmpty()) {
                fun day(d: DateMention): LocalDate {
                    // "lunedì" da solo, cercando qualcosa di già successo, è quello passato.
                    val isWeekday = !text.substring(d.range).any(Char::isDigit) && SmartDates.weekdays.any { text.substring(d.range).contains(it) }
                    return if (isWeekday && looksBack && d.from.isAfter(today)) d.from.minusWeeks(1) else d.from
                }
                fun wide(d: DateMention): IntRange = (Regex("$LEAD+$").find(text.substring(0, d.range.first))?.range?.first?.let { it..d.range.last } ?: d.range)
                val a = days[0]
                val start = day(a)
                val lead = a.preposition.orEmpty()
                val lower = text.substring(0, a.range.first).trimEnd()
                if (days.size > 1 && (lead.startsWith("da") || span.containsMatchIn("$lower "))) {
                    // "dal 3 al 10 dicembre": il mese è scritto una volta sola.
                    val end = day(days[1])
                    val from = if (!a.explicit) runCatching { LocalDate.of(end.year, end.monthValue, start.dayOfMonth) }.getOrNull()?.let { if (it.isAfter(end)) it.minusMonths(1) else it } ?: start else start
                    return Dated(minOf(from, end), maxOf(from, end), "${Fmt.shortDay(from)} – ${Fmt.shortDay(end)}", listOf(wide(a).first..days[1].range.last))
                }
                return when {
                    lead.startsWith("dal") || lead.startsWith("a partire") || Regex("\\bdopo(?: il)?$").containsMatchIn(lower) -> Dated(start, null, "Dal ${Fmt.dayMonth(start)}", listOf(wide(a)))
                    lead.startsWith("entro") || lead.startsWith("fino") || Regex("\\b(?:prima del?|entro|fino al?)$").containsMatchIn(lower) -> Dated(null, start, "Fino al ${Fmt.dayMonth(start)}", listOf(wide(a)))
                    else -> Dated(start, start, Fmt.relativeDayName(start), listOf(wide(a)))
                }
            }
            month.find(text)?.let { m ->
                val name = m.groupValues[2]
                val a = first(name, m.groupValues[3].toIntOrNull())
                val lead = m.groupValues[1]
                return when {
                    lead.startsWith("da") || lead.startsWith("a partire") -> Dated(a, null, "Da $name", listOf(m.range))
                    lead.startsWith("dopo") -> Dated(a.plusMonths(1), null, "Dopo $name", listOf(m.range))
                    lead.startsWith("prima") -> Dated(null, a.minusDays(1), "Prima di $name", listOf(m.range))
                    lead.startsWith("entro") || lead.startsWith("fino") -> Dated(null, a.endOfMonth(), "Fino a $name", listOf(m.range))
                    else -> Dated(a, a.endOfMonth(), title(name, m.groupValues[3]), listOf(m.range))
                }
            }
            coming.find(text)?.let { m -> return Dated(today, null, "Da oggi in poi", listOf(m.range)) }
            // "gli ultimi voti" non è un filtro: sono già in ordine dal più recente.
            gone.find(text)?.let { m -> if (!m.value.startsWith("ultim")) return Dated(null, today.minusDays(1), "Già passati", listOf(m.range)) }
            return null
        }

        private fun original(text: String) = text.trim().replace(Regex("^(?:di|in|negli|nelle|degli|delle|gli|le|nell'|dell'|l') ?"), "")
    }
}
