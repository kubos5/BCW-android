package com.bcw.classeviva.data.smart.engine

/**
 * Le domande che BCW fa a un modello. Il testo è quello provato con Gemma 4 e Gemini Nano (AGENTS.md, sezione 3.7): se
 * lo cambi, riprovalo e cambia anche `cache`, così le risposte alla domanda di prima non valgono più. Tra graffe, il
 * posto dei dati.
 */
enum class SmartTask(val title: String, val detail: String, internal val cache: String, val maxTokens: Int, val prompt: String) {
    events(
        "Avvisi dell'agenda", "Verifica, compito o altro, per quelli che le regole lasciano in dubbio", "events.3", 400,
        "Leggi gli avvisi di un registro scolastico italiano. Per ognuno scegli che cosa succede quel giorno e scrivi una lettera:\n" +
            "V = quel giorno gli studenti vengono valutati: verifica, compito in classe, interrogazione (anche \"volontari\" o \"sentirò chi manca\"), prova scritta o orale, recupero, simulazione;\n" +
            "C = per quel giorno c'è un lavoro da fare a casa: esercizi, pagine da leggere o studiare, video da guardare, file o schede da completare, relazioni da finire, anche se serve a preparare una verifica;\n" +
            "E = tutto il resto: uscite, incontri, riunioni, verifiche già fatte che vengono corrette o riconsegnate, prove rinviate, moduli da riportare, cose da portare.\n" +
            "Rispondi solo con una riga per avviso, numero e lettera, per esempio \"1 V\". Non spiegare.\n\n{avvisi}",
    ),
    phrases(
        "Frasi del riassunto", "Come si raccontano gli eventi che le regole non conoscono", "phrases.2", 400,
        "Questi sono avvisi del registro di una scuola italiana. Riscrivi ognuno come una cosa che succede, con l'articolo davanti, con le maiuscole solo per nomi propri e sigle, al massimo 8 parole.\n" +
            "Usa solo le parole dell'avviso, senza aggiungere niente. Scrivi 0 se non si capisce che cosa succede.\n" +
            "Esempi: \"INCONTRO ESPERTO DROGHE\" diventa \"un incontro con un esperto sulle droghe\"; \"Foto annuario palestra\" diventa \"le foto per l'annuario in palestra\".\n" +
            "Rispondi con una riga per avviso, numero e testo. Non spiegare.\n\n{avvisi}",
    ),
    timetable(
        "Orario dalle lezioni", "Quale materia c'è a ogni ora, un giorno per domanda", "timetable", 120,
        "Queste sono le materie che una classe italiana ha avuto di {giorno}. Ogni lettera è una materia:\n{materie}" +
            "\n\nQuante volte c'è stata ogni materia, ora per ora:\n{ore}" +
            "\n\nScrivi l'orario di {giorno} che vale adesso: per ogni ora la materia più frequente, o quella nuova se nelle ultime 3 settimane c'è sempre lei. Una materia che c'è una volta sola è una supplenza e non conta. " +
            "Se la più frequente è un'attività che si fa nelle ore di altre materie (educazione civica, orientamento, sostegno, assemblee, progetti), scrivi la seconda più frequente.\n" +
            "Rispondi con una riga per ora: numero, spazio e lettera (\"A+B\" se sono due insieme, \"-\" se di solito non c'è lezione), per esempio \"1 A\". Non spiegare.",
    ),
    subjects(
        "Nomi delle materie", "Il nome breve di quelle che le regole non sanno accorciare", "subjects.2", 250,
        "Queste sono le materie di una scuola superiore italiana, con i nomi lunghi del registro. Scrivi per ognuna il nome breve che userebbe uno studente: una o due parole, o la sigla se tutti la chiamano così.\n" +
            "Esempi: \"Lingua e letteratura italiana\" diventa \"Italiano\", \"Disegno e storia dell'arte\" diventa \"Arte\", \"Lingua e cultura straniera (Francese)\" diventa \"Francese\".\n" +
            "Rispondi con una riga per materia: il numero e solo il nome breve, senza ripetere quello lungo. Per esempio \"1 Italiano\".\n\n{materie}",
    ),
    notices(
        "Date delle comunicazioni", "Che cosa succede nei giorni nominati da una circolare", "notices.2", 200,
        "Queste frasi vengono dalla circolare di una scuola italiana intitolata \"{titolo}\". Ognuna contiene una data. Scrivi per ognuna che cosa bisogna fare o che cosa succede quel giorno, con una lettera:\n" +
            "P = scadenza per pagare;\n" +
            "C = scadenza per consegnare o firmare qualcosa;\n" +
            "I = scadenza per iscriversi, aderire o rispondere;\n" +
            "E = quel giorno c'è un evento: uno spettacolo, un'uscita, un ritrovo, una riunione, un cambio d'orario;\n" +
            "N = la data è solo un riferimento a un altro documento o a qualcosa di già successo (una delibera, una circolare precedente).\n" +
            "Rispondi solo con una riga per frase, numero e lettera, per esempio \"1 E\". Non spiegare.\n\n{frasi}",
    ),
    similar(
        "Argomenti vicini", "Quali prove già fatte servono a ripassare per la prossima", "similar.2", 60,
        "La prossima verifica di {materia} è su: {argomento}.\nQuesti sono gli argomenti delle prove già fatte:\n{prove}" +
            "\nSe uno studente è andato male in una di queste prove, quali argomenti deve ripassare per la prossima, perché ne sono la base o ne fanno parte? " +
            "Scegli al massimo i tre più vicini. Rispondi solo con i numeri separati da virgole, oppure 0 se nessuno.",
    ),
    search(
        "Ricerca per significato", "Le parole vicine a quelle cercate", "search", 120,
        "Uno studente cerca \"{ricerca}\" nel suo registro scolastico, dove i professori scrivono gli argomenti delle lezioni, le verifiche e i compiti.\n" +
            "Scrivi 10 parole o nomi propri che un professore scriverebbe parlando proprio di questo: argomenti vicini, persone, luoghi, termini tecnici, sinonimi. Niente parole generiche come \"lezione\" o \"analisi\".\n" +
            "Rispondi solo con le parole, in italiano, separate da virgole.",
    );

    /** I posti dei dati nella domanda di serie: senza, il modello non li vedrebbe. */
    val slots: List<String> by lazy { SLOT.findAll(prompt).map { it.value }.distinct().toList() }

    companion object {
        internal val SLOT = Regex("\\{[a-z]+\\}")
    }
}

/** Una cosa che il modello può vedere o no insieme ai testi. `local`: solo con un modello sul telefono, perché il consenso per il servizio online non ne parla. */
enum class SmartDetail(val title: String, val task: SmartTask, val isDefault: Boolean, val local: Boolean = false) {
    eventSubject("Materia dell'avviso", SmartTask.events, false, local = true),
    eventTeacher("Docente dell'avviso", SmartTask.events, false, local = true),
    eventTime("Giorno e ora dell'avviso", SmartTask.events, false, local = true),
    timetableTeacher("Docenti, come numeri", SmartTask.timetable, true),
    timetableShared("Attività che non sono la materia dell'ora", SmartTask.timetable, true),
    noticeTitle("Titolo della comunicazione", SmartTask.notices, true),
    similarSubject("Materia della prova", SmartTask.similar, true),
}

/** Un numero che cambia le risposte: quanto si chiede e quanto si manda. `tasks` vuoto = vale per il modello. */
enum class SmartValue(val title: String, val default: Int, val range: IntRange, val step: Int, vararg val tasks: SmartTask) {
    /** In decimi. A zero, e con una scelta sola, la stessa domanda ha sempre la stessa risposta. */
    temperature("Temperatura", 0, 0..20, 1),
    topK("Top-K", 1, 1..64, 1),
    /** In decimi. */
    topP("Top-P", 10, 1..10, 1),
    /** Domanda e risposta insieme. Le domande di BCW stanno in circa 2.000. */
    contextSize("Contesto di Gemma", 3072, 1024..8192, 512),
    /** 0 = decide la libreria. */
    threads("Processori per Gemma", 0, 0..8, 1),
    /** Gemma occupa circa un gigabyte: dopo questi secondi senza domande si libera. */
    idle("Gemma resta in memoria", 60, 10..600, 10),

    batch("Testi per domanda", 12, 1..30, 1, SmartTask.events, SmartTask.phrases),
    textLength("Lettere per testo", 300, 50..1000, 50, SmartTask.events, SmartTask.phrases, SmartTask.notices, SmartTask.similar),
    pastDays("Giorni passati", 14, 0..60, 1, SmartTask.events),
    maxEvents("Avvisi al massimo", 40, 5..200, 5, SmartTask.events),
    phraseDays("Giorni futuri", 14, 1..60, 1, SmartTask.phrases),
    maxPhrases("Eventi al massimo", 24, 4..100, 4, SmartTask.phrases),
    testDays("Giorni futuri", 21, 1..90, 1, SmartTask.similar),
    maxTests("Verifiche al massimo", 6, 1..20, 1, SmartTask.similar),
    maxTopics("Prove già fatte al massimo", 20, 2..60, 2, SmartTask.similar);

    /** Con la stessa domanda il modello può rispondere in un altro modo. */
    val changesAnswers: Boolean get() = this == temperature || this == topK || this == topP
}

/**
 * Come BCW interroga un modello. Qui dentro c'è solo ciò che è diverso dai valori di serie: lo cambia il menu di debug
 * della build GitHub (`SmartDebug`), nell'altra è sempre vuoto.
 */
data class SmartTuning(
    val prompts: Map<SmartTask, String> = emptyMap(),
    val tokens: Map<SmartTask, Int> = emptyMap(),
    val values: Map<SmartValue, Int> = emptyMap(),
    val details: Map<SmartDetail, Boolean> = emptyMap(),
    val off: Set<SmartTask> = emptySet(),
) {
    val isDefault: Boolean get() = this == SmartTuning()
    fun prompt(task: SmartTask) = prompts[task] ?: task.prompt
    fun maxTokens(task: SmartTask) = tokens[task] ?: task.maxTokens
    operator fun get(value: SmartValue) = values[value] ?: value.default
    fun shows(detail: SmartDetail) = details[detail] ?: detail.isDefault

    /** Tiene a parte le risposte avute con un'altra domanda: tornando ai valori di serie quelle di prima valgono ancora. */
    internal fun mark(task: SmartTask): String {
        val changed = listOfNotNull(prompts[task], tokens[task]) + values.filterKeys { task in it.tasks || it.changesAnswers }.toSortedMap().entries + details.filterKeys { it.task == task }.toSortedMap().entries
        return if (changed.isEmpty()) "" else "~" + fingerprint(changed.toString())
    }
}
