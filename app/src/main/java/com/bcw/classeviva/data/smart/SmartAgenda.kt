package com.bcw.classeviva.data.smart

import com.bcw.classeviva.data.AgendaEvent
import com.bcw.classeviva.data.AgendaKind
import com.bcw.classeviva.data.Lesson
import com.bcw.classeviva.data.Subject
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.data.timetable.Weekday
import com.bcw.classeviva.data.timetable.entryOrder
import com.bcw.classeviva.data.timetable.subjectMatches
import com.bcw.classeviva.util.Dates
import com.bcw.classeviva.util.Fmt
import com.bcw.classeviva.util.normalized
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Chi ha deciso come si legge un evento. */
enum class SmartSource { rules, model, user }

/** Cosa è successo a una prova secondo un altro avviso del registro (o il suo stesso testo). */
sealed interface EventChange {
    /** L'evento è in un altro giorno: prima era in `from`. */
    data class MovedFrom(val from: LocalDate) : EventChange
    /** La prova è stata spostata a un giorno in cui il registro ha già l'evento nuovo. */
    data class MovedTo(val to: LocalDate) : EventChange
    /** Rinviata, senza un giorno nuovo. */
    data object Postponed : EventChange
    data object Cancelled : EventChange
    /** Un avviso che parla dello spostamento di una prova. */
    data class Notice(val cancelled: Boolean, val to: LocalDate?) : EventChange
}

/** Una cosa che BCW non sa da sé e chiede. */
sealed interface SmartQuestion {
    data object IsTest : SmartQuestion
    /** Il giorno giusto potrebbe essere un altro: `lesson` = quel giorno c'è lezione di quella materia, altrimenti è scritto nel testo. */
    data class IsOnDay(val day: LocalDate, val lesson: Boolean) : SmartQuestion
}

/** Come BCW ha letto un evento, quando è diverso da com'è sul registro. */
data class SmartInfo(
    val registerKind: AgendaKind,
    val registerDay: LocalDate,
    val source: SmartSource = SmartSource.rules,
    /** La materia non c'è sul registro: BCW l'ha ricavata dal testo o dal docente. */
    val subjectInferred: Boolean = false,
    /** Il docente ha più materie e non si capisce quale: si mostrano queste al posto del suo nome. */
    val subjectOptions: List<Subject> = emptyList(),
    val hours: LessonHours? = null,
    val change: EventChange? = null,
    val question: SmartQuestion? = null,
)

/** Una correzione dell'utente (`Preferences.eventCorrections`). */
data class EventCorrection(
    val kind: AgendaKind? = null,
    val day: LocalDate? = null,
    /** Com'è sul registro, senza nessuna interpretazione. */
    val asIs: Boolean = false,
    /** La materia, quando il docente ne ha più di una. */
    val subjectId: Long? = null,
) {
    val isEmpty: Boolean get() = kind == null && day == null && subjectId == null && !asIs
}

/** Tutto ciò che serve per leggere l'agenda. */
class SmartContext(
    val today: LocalDate,
    val subjects: List<Subject> = emptyList(),
    /** Gli eventi dell'orario di un giorno (senza bozza). */
    val entries: (LocalDate) -> List<TimetableEntry> = { emptyList() },
    val isHoliday: (LocalDate) -> Boolean = { false },
    val corrections: Map<Long, EventCorrection> = emptyMap(),
    /** Il parere del modello sugli eventi su cui le regole non sono sicure. */
    val guesses: Map<Long, AgendaKind> = emptyMap(),
    /** Le lezioni già lette, per capire di che materia parla un docente che ne ha più di una. */
    val lessons: () -> List<Lesson> = { emptyList() },
)

/**
 * L'agenda del registro letta da BCW: verifiche segnate come eventi e viceversa, materie mancanti, prove
 * spostate o annullate. Non cambia nulla sul registro e si rifà da capo a ogni aggiornamento, quindi se il
 * docente corregge l'evento BCW lo segue. Le correzioni dell'utente vincono su tutto.
 */
object SmartAgenda {

    fun read(events: List<AgendaEvent>, context: SmartContext): List<AgendaEvent> {
        if (events.isEmpty()) return events
        val subjects = schoolSubjects(context.subjects)
        val evidence = SubjectEvidence(events, context)
        val readings = HashMap<Long, TextReading>()
        val list = events.map { event ->
            if (context.corrections[event.id]?.asIs == true) return@map event.copy(smart = SmartInfo(event.kind, event.day, SmartSource.user))
            val reading = EventReader.read(event.notes, event.code, event.day)
            readings[event.id] = reading
            readKind(event, reading, subjects, context, evidence)
        }.toMutableList()
        applyChanges(list, readings, context)
        for (i in list.indices) list[i] = finish(list[i], readings[list[i].id], list, context)
        return list
    }

    @Volatile private var lastSubjects: SchoolSubjects? = null

    /** Le materie cambiano di rado e i loro nomi diventano molte regole: si rifanno solo quando servono. */
    internal fun schoolSubjects(list: List<Subject>): SchoolSubjects =
        lastSubjects?.takeIf { it.subjects == list } ?: SchoolSubjects(list).also { lastSubjects = it }

    /**
     * Gli eventi su cui le regole non bastano, da far leggere al modello. `true` = una prova nominata senza essere
     * sicuri che ci sia quel giorno; `false` = un avviso di un docente che non dice cos'è ("Dante, canti I-III").
     * Ciò che l'utente ha già corretto e le comunicazioni della scuola restano fuori.
     */
    fun uncertain(events: List<AgendaEvent>, context: SmartContext): List<Pair<AgendaEvent, Boolean>> {
        val subjects = schoolSubjects(context.subjects)
        val evidence = SubjectEvidence(events, context)
        return events.mapNotNull { event ->
            if (context.corrections[event.id]?.let { it.asIs || it.kind != null } == true) return@mapNotNull null
            val reading = EventReader.read(event.notes, event.code, event.day)
            val hasSubject = event.subjectName != null || subjects.byTeacher(event.authorName).ifEmpty { evidence.taughtBy(event.authorName) }.isNotEmpty()
            val verdict = EventReader.verdict(reading, event.code, event.kind, hasSubject)
            when {
                verdict.question -> event to true
                verdict.kind == AgendaKind.event && reading.finding == TestFinding.none && reading.change == null && hasSubject && !reading.isAdministrative && topicWords(event.notes).isNotEmpty() -> event to false
                else -> null
            }
        }
    }

    // MARK: Tipo e materia

    private fun readKind(event: AgendaEvent, reading: TextReading, subjects: SchoolSubjects, context: SmartContext, evidence: SubjectEvidence): AgendaEvent {
        val options = if (event.subjectName == null && event.subjectId == null) inferSubject(event, subjects, context, evidence) else emptyList()
        val inferred = context.corrections[event.id]?.subjectId?.let { id -> context.subjects.firstOrNull { it.id == id } } ?: options.singleOrNull()
        val hasSubject = event.subjectName != null || inferred != null || options.isNotEmpty()
        val verdict = EventReader.verdict(reading, event.code, event.kind, hasSubject)
        val correction = context.corrections[event.id]
        var kind = verdict.kind
        var question: SmartQuestion? = if (verdict.question) SmartQuestion.IsTest else null
        var source = SmartSource.rules
        val guess = context.guesses[event.id]
        // Una verifica deve essere scritta: dove il testo non ne parla il modello può solo riconoscere un compito.
        if (guess != null && (verdict.question || (guess == AgendaKind.homework && kind == AgendaKind.event && reading.finding == TestFinding.none && reading.change == null))) {
            kind = guess
            question = null
            source = SmartSource.model
        }
        if (correction?.kind != null) {
            kind = correction.kind
            question = null
            source = SmartSource.user
        }
        // La materia serve solo a compiti e verifiche: un'assemblea resta con il nome del docente.
        val named = kind != AgendaKind.event || reading.change != null
        val subject = inferred.takeIf { named }
        val unclear = if (named && inferred == null) options else emptyList()
        val hours = reading.hours.takeIf { kind == AgendaKind.test }
        if (kind == event.kind && subject == null && unclear.isEmpty() && hours == null && question == null && source == SmartSource.rules) return event
        return event.copy(
            kind = kind,
            subjectId = event.subjectId ?: subject?.id, subjectName = event.subjectName ?: subject?.registerName,
            smart = SmartInfo(event.kind, event.day, source, subject != null, unclear, hours, question = question),
        )
    }

    /**
     * La materia di un evento che sul registro non ce l'ha: dal testo, dal docente, dalla lezione di quell'ora o dagli
     * argomenti che la classe ha già fatto. Più di una se non si capisce quale; vuoto se non si sa nulla.
     */
    private fun inferSubject(event: AgendaEvent, subjects: SchoolSubjects, context: SmartContext, evidence: SubjectEvidence): List<Subject> {
        val mentions = clauses(event.notes).flatMap { subjects.mentions(it) }
        val all = subjects.byTeacher(event.authorName).ifEmpty { evidence.taughtBy(event.authorName) }
        fun narrowed(options: List<Subject>): List<Subject> {
            if (options.size < 2) return options
            // Un docente con più materie: quella che ha in orario quel giorno (o a quell'ora).
            val lessons = context.entries(event.day).filter { !it.isBreak }
            val there = options.filter { s -> lessons.any { matches(it, s) } }
            if (there.size == 1) return there
            val minute = event.begin.hour * 60 + event.begin.minute
            if (!event.isFullDay && minute != 0) there.filter { s -> lessons.any { it.start <= minute && minute < it.end && matches(it, s) } }.takeIf { it.size == 1 }?.let { return it }
            val left = there.ifEmpty { options }
            return evidence.closest(event, left)?.let(::listOf) ?: left
        }
        // "Verifica di storia": lo dice il testo, anche se la scrive un altro docente.
        for (mention in mentions) if (mention.direct) {
            val options = mention.subjects.filter { it in all }.ifEmpty { mention.subjects }
            narrowed(options).takeIf { it.size == 1 }?.let { return it }
        }
        if (all.isNotEmpty()) {
            mentions.flatMap { it.subjects }.filter { it in all }.distinct().singleOrNull()?.let { return listOf(it) }
            return narrowed(subjects.own(all))
        }
        mentions.flatMap { it.subjects }.distinct().singleOrNull()?.let { return listOf(it) }
        // Senza le materie del registro, il docente può essere scritto nell'orario.
        val author = normalized(event.authorName)
        if (author.isEmpty()) return emptyList()
        val lessons = context.entries(event.day).filter { !it.isBreak && normalized(it.teacher) == author }
        val entry = lessons.distinctBy { it.matchKey }.singleOrNull() ?: return emptyList()
        return listOfNotNull(context.subjects.firstOrNull { it.id == entry.subjectId } ?: subjects.named(entry.title))
    }

    /** Ciò che agenda e lezioni dicono già di docenti e materie. Si prepara solo se serve. */
    private class SubjectEvidence(private val events: List<AgendaEvent>, private val context: SmartContext) {
        private val byId by lazy { context.subjects.associateBy { it.id } }
        private val lessons by lazy { context.lessons().filter { it.subjectId in byId } }

        private val teachers by lazy {
            val seen = HashMap<Set<String>, HashMap<Long, Int>>()
            fun note(author: String, id: Long?) {
                if (id in byId && author.isNotBlank()) seen.getOrPut(words(author).toSet()) { HashMap() }.merge(id!!, 1, Int::plus)
            }
            for (e in events) note(e.authorName, e.subjectId)
            // Chi sostituisce un collega firma con la materia del collega: una volta sola non basta.
            for (l in lessons) if (!l.type.contains("supplenza", ignoreCase = true)) note(l.authorName, l.subjectId)
            seen.mapValues { (_, counts) -> counts.filterValues { it >= 2 }.keys.mapNotNull { byId[it] } }
        }
        /** Le materie con cui un docente ha già firmato, se il registro non lo elenca tra quelli delle materie. */
        fun taughtBy(author: String): List<Subject> = teachers[words(author).toSet()].orEmpty()

        private val vocabulary = HashMap<Long, Set<String>>()
        private fun words(subject: Subject): Set<String> = vocabulary.getOrPut(subject.id) {
            buildSet {
                for (e in events) if (e.subjectId == subject.id) addAll(topicStems(e.notes))
                for (l in lessons) if (l.subjectId == subject.id) addAll(topicStems(l.topic))
            }
        }
        /** La materia in cui si è già parlato di ciò che dice l'evento, se è una sola ("subordinate temporali": italiano, non latino). */
        fun closest(event: AgendaEvent, options: List<Subject>): Subject? {
            val stems = topicStems(event.notes)
            if (stems.isEmpty()) return null
            val scores = options.map { s -> s to stems.count { it in words(s) } }.sortedByDescending { it.second }
            return scores[0].first.takeIf { scores[0].second > 0 && scores[0].second >= 2 * scores[1].second }
        }
    }

    /** Le radici delle parole che dicono di cosa si parla: "pagina", "esercizi" e "studiare" ci sono in tutte le materie. */
    private fun topicStems(text: String): Set<String> = topicWords(text).map(::stem).filterTo(HashSet()) { it.length >= 4 && it !in commonStems }

    private val commonStems: Set<String> = (
        "pagina pagine esercizio esercizi numero numeri capitolo paragrafo paragrafi scheda schede libro testo quaderno appunti fotocopia compito compiti casa classe studiare studio leggere lettura " +
            "svolgere svolto fare fatto finire completare terminare ripassare ripasso rivedere imparare tradurre scrivere rispondere domande domanda preparare preparazione portare consegnare consegna verifica verifiche interrogazione " +
            "interrogazioni prova prove test scritta scritto orale recupero simulazione correzione spiegazione introduzione lezione lezioni teoria esempio esempi unita modulo argomento argomenti programma prima seconda terza primo secondo " +
            "terzo ultimo ultima nuovo nuova parte generale oggi domani settimana prossima prossimo lunedi martedi mercoledi giovedi venerdi sabato domenica gennaio febbraio marzo aprile maggio giugno settembre ottobre novembre dicembre " +
            "attivita laboratorio esercitazione analisi conclusione continuazione inizio approfondimento gruppo gruppi alunni studenti assenti video materiale classroom solo tutti anche dopo durante quanto fino questo questa sono"
        ).split(' ').map(::stem).toSet()

    private fun matches(entry: TimetableEntry, subject: Subject): Boolean =
        if (entry.subjectId != null) entry.subjectId == subject.id
        else listOf(subject.registerName, subject.name).any { name -> normalized(name).let { it == entry.matchKey || (entry.matchKey.length >= 4 && it.contains(entry.matchKey)) } }

    // MARK: Spostamenti

    private fun sameSubject(a: AgendaEvent, b: AgendaEvent): Boolean = when {
        a.subjectId != null && b.subjectId != null -> a.subjectId == b.subjectId
        a.subjectName != null && b.subjectName != null -> normalized(a.subjectName) == normalized(b.subjectName)
        else -> a.authorName.isNotEmpty() && normalized(a.authorName) == normalized(b.authorName)
    }

    private fun AgendaEvent.info() = smart ?: SmartInfo(kind, day)

    private fun AgendaEvent.movedTo(day: LocalDate): AgendaEvent {
        val days = ChronoUnit.DAYS.between(this.day, day)
        return copy(begin = begin.plusDays(days), end = end.plusDays(days))
    }

    /**
     * Applica gli avvisi "la verifica del 12 è spostata al 19": sposta la prova a cui si riferiscono o, se
     * quel giorno il registro ha già quella nuova, segna la vecchia come spostata. Solo quando la prova è
     * una sola: con due possibili non tocca nulla.
     */
    private fun applyChanges(list: MutableList<AgendaEvent>, readings: Map<Long, TextReading>, context: SmartContext) {
        for (i in list.indices) {
            val notice = list[i]
            val change = readings[notice.id]?.change ?: continue
            // L'utente ha già detto che cos'è questo evento.
            if (context.corrections[notice.id]?.kind != null) continue
            val target = change.to
            val tests = list.indices.filter { j ->
                j != i && list[j].kind == AgendaKind.test && list[j].smart?.change == null && sameSubject(list[j], notice) &&
                    context.corrections[list[j].id]?.day == null
            }
            val onTarget = if (target == null) null else tests.firstOrNull { list[it].day == target }
            val old = when {
                change.from != null -> tests.filter { list[it].day == change.from }.singleOrNull()
                // Senza il giorno di prima: la prova più vicina, se è una sola nelle tre settimane dopo l'avviso.
                else -> tests.filter { it != onTarget && list[it].day != target && ChronoUnit.DAYS.between(notice.day, list[it].day) in 0..21 }.singleOrNull()
            }?.takeIf { it != onTarget }
            val isSelf = target != null && target == notice.day
            when {
                old != null && (onTarget != null || isSelf) -> {
                    // Il registro ha già la prova nuova: la vecchia non c'è più.
                    list[old] = list[old].let { it.copy(kind = AgendaKind.event, smart = it.info().copy(change = EventChange.MovedTo(target!!), question = null)) }
                    list[i] = if (isSelf && onTarget == null) asTest(notice, list[old].day) else noticed(notice, change)
                    if (onTarget != null) list[onTarget] = list[onTarget].let { it.copy(smart = it.info().copy(change = EventChange.MovedFrom(list[old].day))) }
                }
                old != null && target != null -> {
                    val from = list[old].day
                    list[old] = list[old].let { it.movedTo(target).copy(smart = it.info().copy(change = EventChange.MovedFrom(from), question = null)) }
                    list[i] = noticed(notice, change)
                }
                old != null -> {
                    list[old] = list[old].let {
                        it.copy(kind = AgendaKind.event, smart = it.info().copy(change = if (change.cancelled) EventChange.Cancelled else EventChange.Postponed, question = null))
                    }
                    list[i] = noticed(notice, change)
                }
                // Nessuna prova a cui riferirsi: l'evento è la prova stessa, con il testo aggiornato dal docente.
                onTarget != null -> list[i] = noticed(notice, change)
                isSelf -> list[i] = asTest(notice, change.from)
                target != null && tests.none { list[it].day == (change.from ?: notice.day) } -> list[i] = asTest(notice.movedTo(target), change.from ?: notice.day)
                target == null -> list[i] = notice.copy(
                    smart = notice.info().copy(change = if (change.cancelled) EventChange.Cancelled else EventChange.Postponed, question = null),
                )
                else -> list[i] = noticed(notice, change)
            }
        }
    }

    private fun noticed(event: AgendaEvent, change: TextChange) =
        event.copy(kind = AgendaKind.event, smart = event.info().copy(change = EventChange.Notice(change.cancelled, change.to), question = null))

    private fun asTest(event: AgendaEvent, from: LocalDate?) = event.copy(
        kind = AgendaKind.test,
        smart = event.info().copy(change = from?.takeIf { it != event.day }?.let { EventChange.MovedFrom(it) }, question = null, registerDay = event.smart?.registerDay ?: event.day),
    )

    // MARK: Giorno

    /** Il giorno scelto dall'utente e le domande sul giorno (scritto nel testo, o senza lezione in orario). */
    private fun finish(event: AgendaEvent, reading: TextReading?, all: List<AgendaEvent>, context: SmartContext): AgendaEvent {
        if (reading == null) return event
        val correction = context.corrections[event.id]
        val chosen = correction?.day
        if (chosen != null) {
            val info = event.info()
            val moved = if (chosen == event.day) event else event.movedTo(chosen)
            return moved.copy(smart = info.copy(
                source = SmartSource.user, question = info.question.takeIf { it == SmartQuestion.IsTest },
                change = if (chosen == info.registerDay) null else EventChange.MovedFrom(info.registerDay),
            ))
        }
        if (event.kind != AgendaKind.test || event.smart?.question != null || event.smart?.change != null || event.day.isBefore(context.today)) return event
        val announced = reading.announcedDay
        if (announced != null) {
            val twin = all.any { it.id != event.id && it.kind == AgendaKind.test && it.day == announced && sameSubject(it, event) }
            // La prova di quel giorno c'è già: questo è solo un avviso.
            return if (twin && correction?.kind == null) noticed(event, TextChange(false, null, announced)).copy(kind = AgendaKind.event)
            else event.copy(smart = event.info().copy(question = SmartQuestion.IsOnDay(announced, lesson = false)))
        }
        val lesson = lessonDay(event, all, context) ?: return event
        return event.copy(smart = event.info().copy(question = SmartQuestion.IsOnDay(lesson, lesson = true)))
    }

    /** Il giorno più vicino con una lezione della materia, se nel giorno della verifica non c'è. */
    private fun lessonDay(test: AgendaEvent, all: List<AgendaEvent>, context: SmartContext): LocalDate? {
        if (test.subjectId == null && test.subjectName == null) return null
        if (context.entries(test.day).any { !it.isBreak && subjectMatches(it, test) }) return null
        // Con l'orario ancora da finire la proposta sarebbe a caso.
        val week = (0L..6L).map { Dates.startOfWeek(test.day).plusDays(it) }
        if (week.count { d -> context.entries(d).any { !it.isBreak } } < 3) return null
        fun fits(day: LocalDate) = !day.isBefore(context.today) && !context.isHoliday(day) &&
            context.entries(day).any { !it.isBreak && subjectMatches(it, test) } &&
            all.none { it.id != test.id && it.kind == AgendaKind.test && it.day == day && sameSubject(it, test) }
        for (distance in 1L..6L) {
            test.day.plusDays(distance).takeIf(::fits)?.let { return it }
            test.day.minusDays(distance).takeIf(::fits)?.let { return it }
        }
        return null
    }

}

/** Le lezioni di una giornata contate a ore: un evento di due ore vale due. */
private fun lessonHours(lessons: List<TimetableEntry>): List<TimetableEntry> =
    lessons.sortedWith(entryOrder).distinctBy { it.start }.flatMap { e -> List(maxOf(1, Math.round(e.duration / 60.0).toInt())) { e } }

/** Le lezioni a cui si riferisce "alla terza ora", "ultime due ore" o "ore 10". */
fun LessonHours.lessons(entries: List<TimetableEntry>): List<TimetableEntry> {
    val lessons = entries.filter { !it.isBreak }.sortedWith(entryOrder)
    val hours = lessonHours(lessons)
    val picked = (fromStart.mapNotNull { hours.getOrNull(it - 1) } + hours.takeLast(fromEnd)).distinct()
    if (picked.isNotEmpty()) {
        // Gli eventi contemporanei (gruppi, alternativa) cominciano alla stessa ora.
        val starts = picked.map { it.start }.toSet()
        return lessons.filter { it.start in starts }
    }
    val m = minute ?: return emptyList()
    return lessons.filter { it.start <= m && m < it.end }
}

/** L'etichetta breve da mostrare sotto un evento che BCW legge in modo diverso dal registro. */
fun SmartInfo.caption(event: AgendaEvent): String? {
    when (val c = change) {
        is EventChange.MovedFrom -> return if (source == SmartSource.user) "Spostata da te · sul registro è ${Fmt.dayMonth(c.from).withArticle()}" else "Spostata dal ${Fmt.dayMonth(c.from)}".elided()
        is EventChange.MovedTo -> return "Spostata al ${Fmt.dayMonth(c.to)}".elided()
        EventChange.Postponed -> return "Rinviata, il nuovo giorno non c'è ancora"
        EventChange.Cancelled -> return "Annullata"
        is EventChange.Notice -> return if (c.cancelled) "Avviso: verifica annullata" else c.to?.let { "Avviso: verifica spostata al ${Fmt.dayMonth(it)}".elided() } ?: "Avviso: verifica rinviata"
        null -> Unit
    }
    if (event.kind == registerKind) return if (source == SmartSource.user) "Com'è sul registro" else null
    val register = when (registerKind) {
        AgendaKind.test -> "una verifica"
        AgendaKind.homework -> "un compito"
        AgendaKind.event -> "un evento"
    }
    val who = when (source) { SmartSource.user -> "Corretto da te"; SmartSource.model -> "Riconosciuto dal modello"; SmartSource.rules -> "Riconosciuto da BCW" }
    return "$who · sul registro è $register"
}

/** "dal 8 gennaio" → "dall'8 gennaio", "al 11" → "all'11". */
internal fun String.elided(): String = replace(Regex("\\b([Dd]al|[Aa]l|[Dd]el) (8|11)\\b")) { "${it.groupValues[1]}l'${it.groupValues[2]}" }

private fun String.withArticle(): String = if (startsWith("8 ") || startsWith("11 ")) "l'$this" else "il $this"
