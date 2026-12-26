package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.HOMEWORK_MODULE_CODE
import java.time.LocalDate

/** Cosa dice il testo di un evento sulle prove. */
enum class TestFinding {
    /** Non ne parla. */
    none,
    /** È una verifica o un'interrogazione. */
    sure,
    /** Potrebbe esserlo ("orale", "recupero", "con voto"): lo decide l'utente, o il modello. */
    unsure,
    /** Ne parla, ma l'evento è altro: "correzione della verifica", "studiare per la verifica", "prova di evacuazione". */
    other,
}

/** Uno spostamento o un annullamento letto nel testo. */
data class TextChange(
    val cancelled: Boolean,
    /** Il giorno di prima, se è scritto. */
    val from: LocalDate?,
    /** Il giorno nuovo; `null` se è annullata o se non si sa ancora. */
    val to: LocalDate?,
)

/** Tutto ciò che BCW ricava dal solo testo di un evento, senza guardare gli altri. */
data class TextReading(
    val finding: TestFinding,
    /** Comincia come un compito ("Studiare…", "Esercizi…"). */
    val isHomework: Boolean,
    /** Dice quali pagine o esercizi ("Geometria pag. 155", "es. 37 p. 645"), senza essere il racconto di una lezione. */
    val hasPages: Boolean,
    /** Tra questi, degli esercizi o qualcosa "per casa": è un compito anche se non si sa di che materia. */
    val hasExercises: Boolean,
    /** Racconta solo ciò che si fa o si è fatto in classe. */
    val isClassWork: Boolean,
    /** Riguarda moduli, quote o autorizzazioni. */
    val isAdministrative: Boolean,
    /** La prova è la prima cosa di cui si parla (serve per i compiti: "Studiare… e verifica" resta un compito). */
    val startsWithTest: Boolean,
    val change: TextChange?,
    /** Un giorno scritto accanto alla prova, diverso da quello dell'evento. */
    val announcedDay: LocalDate?,
    val hours: LessonHours?,
)

/**
 * Legge il testo di un evento dell'agenda con regole scritte a mano, senza modelli: funziona su tutti i
 * telefoni, senza rete, e dà sempre la stessa risposta. Quando non è sicuro lo dice (`unsure`).
 */
object EventReader {
    private const val ADJECTIVES = "(?:scritt\\w+|oral\\w+|pratic\\w+|struttur\\w+|semi ?-?struttur\\w+|grafic\\w+|comun[ei]|parallel\\w+|espert\\w+|d'ascolto|di ascolto|di comprensione|di laboratorio|di recupero|di competenz\\w+|d'ingresso|di ingresso|in classe|a crocette|a risposta \\w+|valutat\\w+|sommativ\\w+|finale)"

    private const val SUBJECTS = "matematica|italiano|latino|greco|inglese|francese|tedesco|spagnolo|storia|filosofia|fisica|scienze|chimica|biologia|informatica|diritto|economia|arte|disegno|musica|geografia"
    private const val ABOUT = "(?:sul?|sull[ae']|su[ig]|sugli)"

    /** Verifiche, interrogazioni e compiti in classe, nei modi in cui li scrivono i docenti. */
    private val testNoun = Regex(
        "\\b(?:" +
            "verific(?:a|he)\\b" +
            "|verif\\.?(?= )" +
            "|compit[oi] in classe" +
            "|compito (?:scritto )?(?:di |d'|in )(?!(?:realta|casa|gruppo|oggi|domani|ieri|vista|preparazion))" +
            "|compito (?=(?:$SUBJECTS|$ABOUT(?! (?:libro|quaderno|foglio|classroom|drive|registro)\\b))\\b)|(?<=^ )compito (?=$)" +
            "|(?:tema|versione|dettato|problema|relazione) in classe" +
            "|(?<=^ )tema (?=$|(?:di |d')(?:$SUBJECTS|attualita)\\b|argomentativ|scritt|storico|$ABOUT\\b)(?!.*\\b(?:per casa|a casa|da (?:consegnare|fare|finire|svolgere|scrivere))\\b)" +
            "|interrogazion[ei]|interroghe?r\\w+|interrogh?[oi]\\b|interrogat[ieoa]\\b|interroga\\b" +
            "|test\\b|prov[ae] $ADJECTIVES|prov[ae] (?:di |d')(?=(?:$SUBJECTS)\\b)|prov[ae] (?=$ABOUT\\b)" +
            "|simulazion[ei] (?:della |delle |dell'|di |d'|del )?(?:(?:prima|seconda|terza|1|2|i|ii)[°ªa^]? )?(?:prov[ae]\\b|esame|maturita|colloquio|orale)" +
            "|(?:written|oral|reading|listening|speaking|grammar|vocabulary|unit|progress|final|mid-?term|english|class) (?:test|exam|assessment)s?" +
            "|schularbeit|klassenarbeit|klausur|examen (?:escrito|oral)|controle (?:ecrit|oral)" +
            "|quiz (?:valutat\\w+|con voto)|(?:oral[ei]|scritt[oi]) (?:di |d')(?!recuper)" +
            "|esame (?:scritto|orale|di recupero)|colloquio orale" +
            ")",
    )

    /** Parole che da sole non bastano. */
    private val doubtfulNoun = Regex(
        "\\b(?:oral[ei]|scritt[oi]|parziale|quiz|listening|speaking|use of english|esposizion[ei]|recuper[oi]|con voto|valutazion[ei]|valutat[oiae]|a voto|dettato|" +
            "esame|esami|simulazion[ei]|prova|accertament[oi]|controllo (?:quadern\\w+|appunt\\w+|compit\\w+)|colloqui[oi]?|presentazion[ei] (?:oral[ei]|in classe|dei lavori|dei progetti)|compito di realta)\\b",
    )

    /** Prove che non sono di una materia: evacuazione, certificazioni, orientamento, esame di Stato. */
    private val notSchoolTest = Regex(
        "\\b(?:simulazion[ei]|prov[ae]|esercitazion[ei]) (?:pratic\\w+ )?(?:di |d'|dell'|della |del )?(?:evacuazion|terremot|sismic|incendi|antincendio|emergenz|sgomber|volo|impresa|coro|general|costum|teatral|microfon|audio)\\w*" +
            "|\\b(?:esam[ei]|test|prov[ae]|simulazion[ei]|certificazion[ei]) (?:di |del |della |per |per il |per la |d'|dell'|scritt\\w+ |oral\\w+ |esame )*(?:certificazion|cambridge|pet\\b|ket\\b|first\\b|fce\\b|cae\\b|ielts|toefl|delf|dalf|dele\\b|goethe|fit in|trinity|ecdl|icdl|eipass|hsk|patent|abilitazion|ammission|idoneita|integrativ|privatist|universit|orientament|orientativ|attitudinal|tolc|sierologic|antigen|covid|rapid|tampon|alcol|invalsi)\\w*" +
            "|\\bverific(?:a|he) (?:dei |delle |di |del |degli |della |dell')?(?:presen|document|pagament|autorizz|iscriz|green|versament|dat[io]\\b|contatt|password|credenzial|attestat|funzionament|impiant|apprendiment)\\w*" +
            "|\\besam[ei] di stato\\b|\\bcommission[ei] d'esame\\b|\\bcalendario (?:degli |delle )?(?:esam|prov|scrutin|verific)\\w+|\\bprov[ae] invalsi\\b|\\binvalsi\\b" +
            "|\\b(?:cors[oi]|sportell[oi]|attivita|lezion[ei]|ore) di recuper[oi]\\b|\\bcolloqui[oi]? (?:con |dei |coi |per |individual|scuola|genitor|docent|famigl|settimanal|generali)\\w*|\\brecuper[oi] (?:ore|orari\\w*|lezion\\w+|delle ore|del \\w+)\\b",
    )

    /** La prova è lo scopo, non l'evento: "studiare per la verifica", "in vista del compito in classe". */
    private val purposeBefore = Regex(
        "(?:\\bper|\\bx|\\bin vista|\\bprima (?=d)|\\bdopo|\\bpre|preparazion\\w+|preparar\\w+|\\bripass\\w+(?: general\\w+)?|esercitazion\\w+|allenament\\w+|esercizi\\w*|\\bcirca|\\bdurante|\\bmaterial[ei]|\\bspiegazion\\w+|\\binformazion\\w+)" +
            "(?: ?(?:l'|la|le|il|i|lo|gli|alla|alle|al|ai|all'|della|delle|dell'|del|dei|di|a|una|un|prossim[aeoi]|eventual[ei]|tipo|futur\\w+))* ?$",
    )

    /** Parla di una prova già fatta. */
    private val doneBefore = Regex(
        "(?:\\bcorrezion\\w+|\\bcorregg\\w+|\\briconsegna\\w*|\\brestituzion\\w+|\\brestituit\\w+|\\bconsegna\\w*|\\bvision\\w+|\\brisultat\\w+|\\besit[oi]|\\bvot[oi]|\\bfirm\\w+|\\brevision\\w+|\\briportare|\\brifare|\\bsvolgimento|\\bsoluzion\\w+|\\bcommento|\\banalisi|\\brivedere|\\bportare)" +
            "(?: (?:l'|la|le|il|i|gli|alla|alle|al|ai|all'|della|delle|dell'|del|dei|di|a casa|voti|error[ei]|firmat\\w+|in classe|e|consegna|ultim[aei]|scors[aei]|collettiva|prima|seconda|terza))* ?$",
    )
    private val doneAfter = Regex(
        "^(?:[^,:]{0,40}? )?(?:corrett[aeio]|gia (?:fatt|svolt)\\w+|da (?:firmare|far firmare|correggere|riportare|riconsegnare)|firmat[aeio]|consegnat[aeio] (?:e|ai|agli|corrett)|svolt[aeio] (?:ieri|oggi|il|la scorsa))\\b",
    )

    /** Gli argomenti di una prova: di solito sta nel giorno della prova, ma non è detto. */
    private val topicsBefore = Regex("(?:\\bargoment\\w+|\\bprogramma|\\bscaletta|\\bcontenut\\w+|\\bdomande)(?: (?:l'|la|le|il|della|delle|dell'|del|dei|di|per))* ?$")
    private val negatedBefore = Regex("(?:\\bnon (?:ci sara|c'e|ci saranno|ci sono|si (?:fa|fara|svolge|svolgera|terra|tiene)|faremo|facciamo)|\\bniente|\\bnessuna?)(?: piu)?(?: (?:l'|la|le|il|una?|nessuna?|alcuna))* ?$")

    /** Eventi della classe o della scuola: quello che segue nella stessa frase non è una prova. */
    private val eventHead = Regex(
        "^ (?:- |• )?(?:assemblea|consigli[oi] di|collegio|riunion[ei]|uscita|gita|visita|viaggio|incontro|conferenza|sciopero|vacanz[ae]|festa|open day|orientamento|spettacolo|teatro|cinema|colloqui con|ricevimento|scrutin[io]|entrata|ingresso|lezione sospesa|sospensione|pcto|corso|sportello|progetto)\\b",
    )

    private val changeVerb = Regex(
        "\\b(?:spostat[aeio]|sposto|spostiamo|si spostano?|spostamento|posticipat[aeio]|posticip[oa]|rinviat[aeio]|rinvio|rinvia|rimandat[aeio]|anticipat[aeio]|anticip[oa]|slittat[aeio]|slitta(?:no)?|differit[aeio]|riprogrammat[aeio]|fissata nuovamente)\\b",
    )
    private val cancelVerb = Regex(
        "\\b(?:annullat[aeio]|annullo|annullamento|cancellat[aeio]|sospes[aeio]|salta(?:no|ta|te)?|revocat[aeio]|non (?:si )?(?:svolgera|fara|terra|svolge|fa|tiene)(?:nno)?|non (?:ci )?sara(?:nno)?|non c'e piu|non e piu)\\b",
    )
    private val heldOn = Regex("\\bprevist[aei] .*\\bsi (?:terra|svolgera|fara)(?:nno)?\\b")

    private val undecided = Regex("\\bdestinar|\\bdefinir|\\bdecider|\\bstabilir|\\bconcordar")

    private val homeworkHead = Regex(
        "^ (?:[-•*>] ?|\\d+[.)] )?(?:(?:per|x|entro) [^:,]{2,28}[:,] ?)?(?:compiti?(?: (?:di|per|a|x) [^:]{2,30})?:|compiti (?:per|di|a casa|assegnati|del)|compiti\\b" +
            "|(?:da )?(?:studiare|leggere|svolgere|fare|completare|finire|terminare|ripassare|rivedere|imparare|tradurre|scrivere|ricopiare|copiare|rispondere|risolvere|preparare|portare|memorizzare|riassumere|guardare|disegnare|consegnare|stampare)\\b" +
            "|studia(?:te)?\\b|leggete\\b|leggi\\b|completa(?:te)?\\b|eserciz\\w+|ess?\\. ?(?:da |n|pag|\\d)|pagg?\\.? ?\\d|pagin[ae] \\d|studio (?:di|del|dei|delle|della|individuale)|capitol[oi] \\d|cap\\.? ?\\d|corregg\\w+|riassunto\\b|consegna (?:di |della |del |delle |dei )?(?:relazion|tem[ai]|elaborat|ricerc|compit|progett|scheda|schede|tavol|lavor|esercizi))",
    )

    /** Pagine, capitoli ed esercizi, comunque li abbrevi il docente: "pag 155", "pp. 651-653", "ess. 42, 43", "ex 15,16". */
    private val pages = Regex("\\b(?:pagg?|pgg?|pagin[ae]|pp|capp?|capitol[oi]|parr?|paragraf[oi]|sched[ae]|version[ei])\\.? ?(?:n\\w*[.°]? ?)?\\d|\\bp\\. ?\\d|\\bp ?\\d{2,3}\\b|§ ?\\d")
    private val exercises = Regex("\\b(?:ess?|eserc?|eserciz\\w+)\\.?:? ?(?:(?:da|dal|dall'|pagg?\\.?|n\\w*[.°]?) ?)*\\d|\\bexx?\\.?:? ?(?:n\\w*[.°]? ?)?\\d++(?![a-z])|\\b(?:compiti|esercizi) a casa\\b|\\bper casa\\b")
    /** Il racconto di una lezione, o qualcosa che si fa in classe: le pagine lì dicono cosa si è fatto. */
    private val classWork = Regex("^ (?:[-•*>] ?)?(?:oggi |in classe |in aula )?(?:correzion|corrett|spiegazion|spiegat|lezion|svolt|fatt[oi]\\b|letto|letta|lettura in classe|esercitazion|in classe|supplenz|argoment\\w+ (?:svolt|trattat|spiegat|della lezion))")
    private val administrative = Regex(
        "autorizzazion|\\bmodul[oi]\\b|\\bquot[ae]\\b|€|\\beuro\\b|pagament|versament|\\bdocument[oi]\\b|carta d'identita|tagliand|ricevut|\\bsoldi\\b|contribut|liberatori|certificat[oi] medic|\\badesion[ei]\\b|\\bcircolar[ei]\\b|\\blibretto\\b|\\bfirm(?:a|are) (?:dei|di un|del) genitor",
    )
    private val verb = Regex("\\bverific(?:are|ato|ati|ata|ando|hi|hera|heremo|hino|hiamo)\\b")

    private data class Key(val code: String, val day: LocalDate, val notes: String)
    private val cache = object : LinkedHashMap<Key, TextReading>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, TextReading>?) = size > 3000
    }

    /** `true` se il testo parla di una prova senza dire altro (per le comunicazioni e la ricerca). */
    fun mentionsTest(text: String): Boolean = clauses(text).any { testNoun.containsMatchIn(it) && !notSchoolTest.containsMatchIn(it) }

    fun read(notes: String, code: String, day: LocalDate): TextReading {
        val key = Key(code, day, notes)
        synchronized(cache) { cache[key] }?.let { return it }
        val reading = analyze(notes, code, day)
        synchronized(cache) { cache[key] = reading }
        return reading
    }

    private fun analyze(notes: String, code: String, day: LocalDate): TextReading {
        val clauses = clauses(notes)
        var sure = false
        var doubtful = false
        var other = false
        var startsWithTest = false
        var change: TextChange? = null
        var announced: LocalDate? = null
        var previousHadTest = false

        for ((index, clause) in clauses.withIndex()) {
            val excluded = notSchoolTest.findAll(clause).map { it.range }.toList()
            fun isExcluded(range: IntRange) = excluded.any { it.first <= range.last && range.first <= it.last }
            val nouns = testNoun.findAll(clause).toList()
            val valid = nouns.filter { !isExcluded(it.range) }
            if (nouns.size > valid.size) other = true
            if (verb.containsMatchIn(clause)) other = true

            // Spostamenti e annullamenti: nella frase della prova o all'inizio di quella dopo ("Rinviata al 19").
            val noun = valid.firstOrNull()
            if (change == null && !doneBeforeAny(clause, valid) && (noun != null || previousHadTest)) {
                change = readChange(clause, noun?.range, day, requiresStart = noun == null)
            }
            if (change != null && noun != null) {
                other = true
                previousHadTest = true
                continue
            }
            val isEvent = eventHead.containsMatchIn(clause)
            for (m in valid) {
                val before = clause.substring(0, m.range.first)
                val after = clause.substring(m.range.last + 1).trimStart()
                when {
                    isEvent || purposeBefore.containsMatchIn(before) || doneBefore.containsMatchIn(before) || doneAfter.containsMatchIn(after) -> other = true
                    negatedBefore.containsMatchIn(before) -> {
                        other = true
                        if (change == null) change = TextChange(cancelled = true, from = SmartDates.find(clause, day).firstOrNull { it.isSingleDay }?.from, to = null)
                    }
                    topicsBefore.containsMatchIn(before) -> if (homeworkHead.containsMatchIn(clause)) other = true else doubtful = true
                    else -> {
                        if (!sure) {
                            startsWithTest = index == 0 && words(before).size <= 2
                            announced = announcedDay(clause, m.range, day)
                        }
                        sure = true
                    }
                }
            }
            if (valid.isEmpty() && nouns.isEmpty() && !isEvent) {
                if (doubtfulNoun.findAll(clause).any { !isExcluded(it.range) }) doubtful = true
            }
            if (excluded.isNotEmpty()) other = true
            previousHadTest = previousHadTest || valid.isNotEmpty()
        }

        val finding = when {
            sure -> TestFinding.sure
            // "Recupero" accanto a una prova già esclusa resta escluso.
            other -> TestFinding.other
            doubtful -> TestFinding.unsure
            else -> TestFinding.none
        }
        val text = ruleText(notes)
        val assigned = clauses.filter { !classWork.containsMatchIn(it) && !eventHead.containsMatchIn(it) }
        return TextReading(
            finding = finding,
            isHomework = clauses.firstOrNull()?.let { homeworkHead.containsMatchIn(it) } == true || (clauses.size > 1 && clauses.any { homeworkHead.containsMatchIn(it) } && !clauses.any { eventHead.containsMatchIn(it) }),
            isClassWork = clauses.isNotEmpty() && assigned.isEmpty(),
            hasPages = assigned.any { pages.containsMatchIn(it) },
            hasExercises = assigned.any { exercises.containsMatchIn(it) },
            isAdministrative = administrative.containsMatchIn(text),
            startsWithTest = startsWithTest,
            change = change?.takeIf { code != HOMEWORK_MODULE_CODE },
            announcedDay = announced,
            hours = SmartHours.find(text),
        )
    }

    private fun doneBeforeAny(clause: String, nouns: List<MatchResult>) = nouns.any { doneBefore.containsMatchIn(clause.substring(0, it.range.first)) }

    /** Lo spostamento o l'annullamento di una prova, con i giorni scritti nella frase. */
    private fun readChange(clause: String, noun: IntRange?, day: LocalDate, requiresStart: Boolean): TextChange? {
        // "Uscita anticipata alle 12" non sposta la verifica che la segue.
        val cleaned = clause.replace(Regex("\\b(uscit|entrat|usciamo|esc)\\w* (?:e )?(?:anticipat|posticipat)\\w*")) { " ".repeat(it.value.length) }
        val held = heldOn.find(cleaned)
        val move = changeVerb.find(cleaned)
        val cancel = cancelVerb.find(cleaned)
        val verb = listOfNotNull(move, cancel).minByOrNull { it.range.first } ?: held ?: return null
        if (requiresStart && words(cleaned.substring(0, verb.range.first)).size > 2) return null
        if (noun != null) {
            val gap = if (verb.range.first > noun.last) cleaned.substring(noun.last + 1, verb.range.first) else cleaned.substring(minOf(verb.range.last + 1, noun.first), noun.first)
            if (words(gap).size > 14) return null
        }
        val dates = SmartDates.find(cleaned, day).filter { it.isSingleDay }
        // Una prova annullata e rifatta un altro giorno è spostata ("non si farà il 12 ma il 19").
        val split = if (held != null && move == null && cancel == null) held.range.last - 4 else verb.range.last
        val before = dates.filter { it.range.last < split }
        val after = dates.filter { it.range.first > verb.range.first && it !in before }
        fun isOrigin(d: DateMention) = d.preposition in setOf("dal", "dall'", "del", "dell'", "di", "dalla", "dell")
        val origin = before.lastOrNull() ?: after.firstOrNull { isOrigin(it) }
        val rest = after.filter { it !== origin }
        val cancelled = verb === cancel
        if (cancelled) {
            val replacement = Regex("\\b(?:ma|bensi|si (?:fara|svolgera|terra)|sara|recuper\\w+|spostat\\w+|rinviat\\w+)\\b").find(cleaned, verb.range.last)
            val target = replacement?.let { r -> dates.firstOrNull { it.range.first > r.range.first } }
            if (target != null) return TextChange(false, dates.firstOrNull { it.range.last < target.range.first }?.from, target.from)
            return TextChange(true, origin?.from ?: rest.firstOrNull()?.from, null)
        }
        val target = rest.lastOrNull { !isOrigin(it) }
        // "Spostata dal 13", senza altro, è scritto nel giorno nuovo ("La verifica del 13 è rinviata" no).
        val isNewDay = target == null && origin != null && origin !in before && origin.from != day && !undecided.containsMatchIn(cleaned)
        return TextChange(false, origin?.from, if (isNewDay) day else target?.from)
    }

    /** Il giorno scritto accanto alla prova ("Verifica di storia il 15 gennaio"), se non è quello dell'evento. */
    private fun announcedDay(clause: String, noun: IntRange, day: LocalDate): LocalDate? {
        val dates = SmartDates.find(clause, day).filter { it.isSingleDay }
        if (dates.any { it.from == day }) return null
        val date = dates.firstOrNull { d ->
            val distance = d.from.toEpochDay() - day.toEpochDay()
            distance in 1..45 && d.preposition !in setOf("dal", "del", "dall'", "dell'", "di", "della", "dalla", "nel") &&
                // Subito prima o poco dopo la prova, non in fondo a un elenco di argomenti.
                (if (d.range.first > noun.last) words(clause.substring(noun.last + 1, d.range.first)).size <= 8 else words(clause.substring(minOf(d.range.last + 1, noun.first), noun.first)).size <= 4)
        } ?: return null
        return date.from
    }

    /**
     * Il tipo dell'evento secondo il solo testo, con quello che direbbe il registro (`base`).
     * `hasSubject`: si sa di che materia è. `question`: BCW non è sicuro che sia una verifica.
     */
    internal data class Verdict(val kind: AgendaKind, val question: Boolean)

    internal fun verdict(reading: TextReading, code: String, base: AgendaKind, hasSubject: Boolean): Verdict {
        val isHomeworkCode = code == "AGHW" || code == HOMEWORK_MODULE_CODE
        val starts = reading.isHomework && !reading.isAdministrative && hasSubject
        // "Geometria pag. 155 es. 15, 16": pagine ed esercizi senza una prova sono un compito anche se il testo non comincia come tale.
        val homework = starts || (!reading.isAdministrative && (reading.hasExercises || (reading.hasPages && hasSubject)))
        return when {
            isHomeworkCode -> when {
                reading.finding != TestFinding.sure || reading.change != null -> Verdict(AgendaKind.homework, false)
                reading.startsWithTest && !reading.isHomework -> Verdict(AgendaKind.test, false)
                else -> Verdict(AgendaKind.homework, true)
            }
            reading.change != null -> Verdict(AgendaKind.event, false)
            reading.finding == TestFinding.sure -> Verdict(AgendaKind.test, false)
            reading.finding == TestFinding.other -> Verdict(if (homework) AgendaKind.homework else AgendaKind.event, false)
            reading.finding == TestFinding.unsure -> when {
                base == AgendaKind.test -> Verdict(base, true)
                // "Orale pag. 20-30" può essere una prova o la pagina da studiare: solo "studiare…" lo dice da sé.
                starts -> Verdict(AgendaKind.homework, false)
                else -> Verdict(base, hasSubject)
            }
            homework -> Verdict(AgendaKind.homework, false)
            // Una verifica solo se è scritto: il testo non ne parla.
            base == AgendaKind.test || (base == AgendaKind.homework && reading.isClassWork) -> Verdict(AgendaKind.event, false)
            else -> Verdict(base, false)
        }
    }
}
