package com.bcw.classeviva.data.smart

import com.bcw.classeviva.util.normalized
import java.time.LocalDate

/**
 * Testo pronto per le regole: minuscole, senza accenti e con un solo spazio tra le parole. Ha uno spazio
 * all'inizio e uno alla fine, così le regole trovano sempre il confine di una parola.
 */
internal fun ruleText(text: String): String =
    " " + normalized(text).replace('’', '\'').replace('‘', '\'').replace('`', '\'').replace(Regex("\\s+"), " ") + " "

/** Le abbreviazioni con il punto dopo cui la frase continua ("pag. 12", "verif. di storia"). */
private val abbreviations = Regex("\\b(?:pag|pagg|pg|pgg|p|pp|es|ess|ex|exx|eser|eserc|n|nn|num|cap|capp|par|parr|verif|ver|interr|prof|prof\\.ssa|ssa|sig|dott|ecc|ed|sc|st|lab|mat|ita|ing|fil|fis|art|max|min|ca|a|c|s|rec|circ|prot|ss|v|lgs|d)$")

/** Le frasi di un testo com'è scritto: divise dagli a capo, dai punti e dai punti e virgola. */
internal fun sentences(text: String): List<String> {
    val out = mutableListOf<String>()
    for (line in text.split('\n', '\r')) {
        val lower = line.lowercase()
        val t = if (lower.length == line.length) lower else line
        var start = 0
        var i = 0
        while (i < t.length) {
            val c = t[i]
            val ends = when (c) {
                ';', '!', '?' -> true
                // Un punto finisce la frase solo se dopo c'è uno spazio e prima non c'è un'abbreviazione o un numero ("2. ").
                '.' -> (i + 1 >= t.length || t[i + 1].isWhitespace()) && !abbreviations.containsMatchIn(t.substring(start, i)) &&
                    !Regex("(?:^|\\s)\\d{1,2}$").containsMatchIn(t.substring(start, i))
                else -> false
            }
            if (ends) {
                out += line.substring(start, i)
                start = i + 1
            }
            i += 1
        }
        out += line.substring(start)
    }
    return out.map { it.trim() }.filter { it.isNotEmpty() }
}

/** Le frasi di un testo, già pronte per le regole. */
internal fun clauses(text: String): List<String> = sentences(text).map(::ruleText)

/** Le parole di un testo, senza accenti, maiuscole e punteggiatura. */
internal fun words(text: String): List<String> = normalized(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/** Parole che non dicono nulla dell'argomento, da saltare nei confronti. */
internal val stopWords: Set<String> = (
    "a ad ai al alla alle allo anche c che chi ci col come con cui d da dai dal dalla dalle dallo de degli dei del della delle dello " +
        "di e ed fra gli ha hanno i il in io l la le lo ma mi ne nei nel nella nelle nello no non o per piu poi pro qui se si sia " +
        "su sua sue sui sul sulla sulle sullo suo suoi tra tutta tutte tutti tutto un una uno vi the of and to for an"
    ).split(' ').toSet()

/** Le parole che contano per l'argomento: niente articoli, preposizioni, numeri da soli. */
internal fun topicWords(text: String): List<String> = words(text).filter { it.length > 2 && it !in stopWords && !it.all(Char::isDigit) }

/**
 * La radice di una parola italiana quanto basta per i confronti: toglie l'ultima vocale e le desinenze del
 * plurale, così "equazioni" ed "equazione" o "logaritmi" e "logaritmo" sono la stessa parola.
 */
internal fun stem(word: String): String {
    if (word.length <= 4) return word
    for (ending in listOf("zioni", "zione", "sioni", "sione")) if (word.endsWith(ending)) return word.dropLast(ending.length) + ending.take(4)
    var w = word
    while (w.length > 3 && w.last() in "aeiou") w = w.dropLast(1)
    // "logiche"/"logica", "alberghi"/"albergo".
    if (w.length > 3 && w.endsWith("ch")) w = w.dropLast(1)
    if (w.length > 3 && w.endsWith("gh")) w = w.dropLast(1)
    return w
}

/** Errori di battitura tra due parole (scambi compresi), fermandosi appena superano `max`. */
internal fun editDistance(a: String, b: String, max: Int): Int {
    if (a == b) return 0
    if (kotlin.math.abs(a.length - b.length) > max) return max + 1
    var beforePrevious = IntArray(b.length + 1)
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var best = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, beforePrevious[j - 2] + 1)
            current[j] = v
            best = minOf(best, v)
        }
        if (best > max) return max + 1
        val swap = beforePrevious
        beforePrevious = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}

/** Quanti errori di battitura si perdonano in una parola di questa lunghezza. */
internal fun allowedTypos(length: Int): Int = when { length < 4 -> 0; length < 8 -> 1; else -> 2 }

internal fun almostEqual(a: String, b: String): Boolean {
    val allowed = allowedTypos(minOf(a.length, b.length))
    if (allowed == 0) return a == b
    return editDistance(a, b, allowed) <= allowed
}

/** Una data trovata in un testo: uno o più giorni, e come era scritta. */
data class DateMention(
    val range: IntRange, val from: LocalDate, val to: LocalDate,
    /** La preposizione subito prima ("dal", "al", "entro"…), senza accenti. */
    val preposition: String?,
    /** C'era anche il mese (o una data relativa come "domani"): non è solo "il 12". */
    val explicit: Boolean,
) {
    val isSingleDay: Boolean get() = from == to
}

/**
 * Le date scritte in un testo italiano: "12/01", "lunedì 12 gennaio", "il 12", "giovedì prossimo", "domani".
 * Senza mese o anno vale il giorno più vicino a quello di partenza. Il testo dev'essere passato da `ruleText`.
 */
internal object SmartDates {
    val months: List<String> = listOf("gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno", "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre")
    private val shortMonths = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic")
    val weekdays: List<String> = listOf("lunedi", "martedi", "mercoledi", "giovedi", "venerdi", "sabato", "domenica")
    private val shortWeekdays = listOf("lun", "mar", "mer", "gio", "ven", "sab", "dom")

    private const val WEEKDAY = "(lunedi|martedi|mercoledi|giovedi|venerdi|sabato|domenica|lun|mar|mer|gio|ven|sab|dom)\\.?'?"
    private const val MONTH = "(gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre|gen|feb|mar|apr|mag|giu|lug|ago|sett|set|ott|nov|dic)\\b\\.?"
    private const val PREPOSITION = "(entro e non oltre|entro|previst[aeio] (?:per )?|fissat[aeio] (?:per )?|a partire dal|dall'|dal|dalla|dall|da|del|dell'|della|di|all'|al|alla|a|fino al|per|il giorno|giorno|il|la|l'|nel)"

    private val numeric = Regex("(?<![\\d/.,-])(\\d{1,2})([/.-])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?(?![\\d/]|[.,-]\\d)")
    private val named = Regex("(?<![\\d/.,-])(\\d{1,2}|primo)[°º^]? ?(?:di )?$MONTH(?: ?'?(\\d{4}))?")
    private val weekdayAndDay = Regex("\\b$WEEKDAY,? (\\d{1,2})(?![\\d/:.,-]\\d|\\d|[ªa°^]? ?ora\\b)")
    private val bareDay = Regex("\\b(il giorno|giorno|entro il|entro l'|entro|dal|al|del|il|per il|fino al|dall'|all'|dell'|l') ?(\\d{1,2})(?![\\d/:%€-]|[.,]\\d|[ªa°^]\\b| ?(?:ora|ore|euro|min|alunn|student|pagin|eserciz|domand|punt|ann[io]|giorni))")
    private val weekdayAlone = Regex("\\b(?:(prossim[ao]|scors[ao]) )?$WEEKDAY\\b(?: (prossim[ao]|scors[ao]))?")
    private val relative = Regex("\\b(dopodomani|domani|oggi|ieri)\\b")

    fun month(name: String): Int? {
        val n = name.trimEnd('.')
        val i = months.indexOf(n)
        if (i >= 0) return i + 1
        val s = shortMonths.indexOf(n.take(3))
        return if (s >= 0) s + 1 else null
    }

    fun weekday(name: String): Int? {
        val n = name.trimEnd('.', '\'')
        val i = weekdays.indexOf(n)
        if (i >= 0) return i + 1
        val s = shortWeekdays.indexOf(n)
        return if (s >= 0) s + 1 else null
    }

    private fun date(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    /** Quanto un giorno è lontano da `base`: nei testi della scuola si parla più spesso di giorni che devono venire. */
    private fun distance(day: LocalDate, base: LocalDate): Long = (day.toEpochDay() - base.toEpochDay()).let { if (it < 0) -2 * it else it }

    /** Il giorno e il mese più vicini a `base`, tra l'anno prima e quello dopo. */
    fun nearest(day: Int, month: Int, base: LocalDate): LocalDate? =
        listOfNotNull(date(base.year - 1, month, day), date(base.year, month, day), date(base.year + 1, month, day))
            .minByOrNull { kotlin.math.abs(it.toEpochDay() - base.toEpochDay()) }

    /** Il giorno del mese più vicino a `base` (meglio se dopo), se serve del giorno della settimana indicato. */
    private fun nearestDay(day: Int, weekday: Int?, base: LocalDate): LocalDate? {
        val start = base.withDayOfMonth(1)
        val options = (-2L..2L).mapNotNull { m -> start.plusMonths(m).let { date(it.year, it.monthValue, day) } }
        val matching = if (weekday == null) options else options.filter { it.dayOfWeek.value == weekday }.ifEmpty { return null }
        return matching.minByOrNull { distance(it, base) }
    }

    fun find(text: String, base: LocalDate): List<DateMention> {
        val found = mutableListOf<DateMention>()
        fun free(range: IntRange) = found.none { it.range.first <= range.last && range.first <= it.range.last }
        fun preposition(start: Int): String? {
            // Prima della data può esserci anche il giorno della settimana: "entro lunedì 12 gennaio".
            var before = text.substring(0, start).trimEnd()
            Regex(" ?\\b$WEEKDAY,?$").find(before)?.let { before = before.substring(0, it.range.first).trimEnd() }
            return Regex("\\b$PREPOSITION$").find(before)?.groupValues?.get(1)?.trim() ?: Regex("(?:^|[\\s(])(l'|all'|dell'|dall')$").find(before)?.groupValues?.get(1)
        }
        fun add(range: IntRange, day: LocalDate?, explicit: Boolean, prep: String? = preposition(range.first)) {
            if (day != null && free(range)) found += DateMention(range, day, day, prep, explicit)
        }
        for (m in named.findAll(text)) {
            val d = if (m.groupValues[1] == "primo") 1 else m.groupValues[1].toInt()
            val month = month(m.groupValues[2]) ?: continue
            val year = m.groupValues[3].toIntOrNull()
            add(m.range, if (year != null) date(year, month, d) else nearest(d, month, base), true)
        }
        for (m in numeric.findAll(text)) {
            val d = m.groupValues[1].toInt()
            val month = m.groupValues[3].toInt()
            val y = m.groupValues[4].toIntOrNull()
            // "8.30" e "2-3" sono orari o intervalli: con il punto o il trattino serve anche l'anno.
            if (m.groupValues[2] != "/" && y == null) continue
            // "es. 3/4" e "pag. 12/13" non sono date.
            if (y == null && Regex("(?:es|ess|eserciz\\w*|pag|pagg|pagin\\w*|n|nn|num|cap|frazion\\w*|vot\\w*|e|,)\\.? ?$").containsMatchIn(text.substring(0, m.range.first)) &&
                Regex("\\b(?:es|ess|eserciz\\w*|pag|pagg|pagin\\w*|cap|frazion\\w*|vot\\w*)\\b").containsMatchIn(text.substring(0, m.range.first))) continue
            val year = y?.let { if (it < 100) 2000 + it else it }
            add(m.range, if (year != null) date(year, month, d) else nearest(d, month, base), true)
        }
        for (m in weekdayAndDay.findAll(text)) add(m.range, nearestDay(m.groupValues[2].toInt(), weekday(m.groupValues[1]), base), true, preposition(m.range.first))
        for (m in bareDay.findAll(text)) {
            val d = m.groupValues[2].toInt()
            if (d !in 1..31) continue
            val range = m.groups[2]!!.range
            add(range, nearestDay(d, null, base), false, m.groupValues[1])
        }
        for (m in relative.findAll(text)) {
            val offset = when (m.groupValues[1]) { "oggi" -> 0L; "domani" -> 1L; "ieri" -> -1L; else -> 2L }
            add(m.range, base.plusDays(offset), true)
        }
        for (m in weekdayAlone.findAll(text)) {
            val name = m.groupValues[2]
            // "mar" e "sab" da soli sono troppo corti per essere sicuri; "sabato" e "domenica" bastano.
            if (name.length < 4) continue
            val w = weekday(name) ?: continue
            // "martedì 19 gennaio" è già la data che segue.
            if (found.any { it.range.first > m.range.last && it.range.first - m.range.last <= 3 && text.substring(m.range.last + 1, it.range.first).isBlank() }) continue
            val past = m.groupValues[1].startsWith("scors") || m.groupValues[3].startsWith("scors")
            var day = base
            do day = day.plusDays(if (past) -1 else 1) while (day.dayOfWeek.value != w)
            add(m.range, day, true)
        }
        return found.sortedBy { it.range.first }
    }
}

/** Le ore della giornata scritte in un testo ("alla terza ora", "2ª e 3ª ora", "ultime due ore"). */
data class LessonHours(
    /** Ore contate dall'inizio (1 = prima). */
    val fromStart: Set<Int> = emptySet(),
    /** Quante ore contate dalla fine (1 = l'ultima). */
    val fromEnd: Int = 0,
    /** Minuti dalla mezzanotte, da "ore 10" o "alle 10:15". */
    val minute: Int? = null,
) {
    val isEmpty: Boolean get() = fromStart.isEmpty() && fromEnd == 0 && minute == null
}

internal object SmartHours {
    private val ordinals = listOf("prima", "seconda", "terza", "quarta", "quinta", "sesta", "settima", "ottava")
    private val roman = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii")
    private val numbers = mapOf("due" to 2, "tre" to 3, "2" to 2, "3" to 3, "quattro" to 4, "4" to 4)
    private const val ORDINAL = "(?:prima|seconda|terza|quarta|quinta|sesta|settima|ottava|[1-8] ?[a°^ª]|viii|vii|vi|iv|v|iii|ii|i)"
    private val single = Regex("\\b($ORDINAL)((?: ?(?:,|e|-|/) ?$ORDINAL)*) ?ora\\b")
    private val firstHours = Regex("\\bprime (due|tre|quattro|2|3|4) ore\\b")
    private val lastHours = Regex("\\bultime (due|tre|quattro|2|3|4) ore\\b")
    private val last = Regex("\\bultima ora\\b")
    private val clock = Regex("\\b(?:ore|h|alle|dalle|dalle ore|alle ore) ?(\\d{1,2})(?:[:.,](\\d{2}))?(?!\\d|/)")

    private fun number(token: String): Int? {
        val t = token.trim()
        ordinals.indexOf(t).takeIf { it >= 0 }?.let { return it + 1 }
        t.firstOrNull()?.takeIf { it.isDigit() }?.let { return it.digitToInt() }
        return roman.indexOf(t).takeIf { it >= 0 }?.plus(1)
    }

    fun find(text: String): LessonHours? {
        val hours = sortedSetOf<Int>()
        for (m in single.findAll(text)) {
            number(m.groupValues[1])?.let { hours += it }
            Regex(ORDINAL).findAll(m.groupValues[2]).mapNotNull { number(it.value) }.forEach { hours += it }
        }
        firstHours.find(text)?.let { m -> hours += 1..(numbers[m.groupValues[1]] ?: 1) }
        val end = lastHours.find(text)?.let { numbers[it.groupValues[1]] } ?: if (last.containsMatchIn(text)) 1 else 0
        var minute: Int? = null
        if (hours.isEmpty() && end == 0) clock.find(text)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 7..18 && min < 60) minute = h * 60 + min
        }
        return LessonHours(hours, end, minute).takeIf { !it.isEmpty }
    }
}
