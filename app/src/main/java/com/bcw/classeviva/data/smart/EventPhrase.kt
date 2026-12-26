package com.bcw.classeviva.data.smart

import com.bcw.classeviva.util.normalized

/** Come si racconta un evento dentro a una frase: "un'assemblea di istituto" (dopo "c'è"), "gli scrutini" (dopo "ci sono"). */
data class EventPhrase(val text: String) {
    val isPlural: Boolean get() = plural.containsMatchIn(text)

    /** "La correzione della verifica" senza la materia non dice quale. */
    fun of(subject: String?): EventPhrase = if (text == CORRECTION && subject != null) EventPhrase("$text di ${SubjectNames.inSentence(subject)}") else this

    companion object {
        private const val CORRECTION = "la correzione della verifica"
        private val plural = Regex("^(?:i|gli|le|dei|degli|delle|due|tre) ", RegexOption.IGNORE_CASE)

        /** Gli eventi di una scuola: come cominciano (dopo `normalized`), come si dicono e se il resto del testo serve. */
        private class Kind(pattern: String, val text: String, val hasTail: Boolean = false) {
            val regex = Regex("^(?:- |• )?(?:$pattern)(?![\\p{L}\\p{N}])")
        }

        private val kinds: List<Kind> = listOf(
            Kind("assemblea (?:di |d'|dell'|d’)?istituto", "un'assemblea di istituto"), Kind("assemblea (?:di |della )?classe", "un'assemblea di classe"),
            Kind("assemblea sindacale", "un'assemblea sindacale"), Kind("assemblea", "un'assemblea", true),
            Kind("consiglio (?:di |della )?classe", "il consiglio di classe"), Kind("consiglio (?:di |d')?istituto", "il consiglio di istituto"),
            Kind("collegio (?:dei )?docenti", "il collegio dei docenti"), Kind("scrutin[io]", "gli scrutini", true),
            Kind("uscita (?:didattica|scolastica|sul territorio)", "un'uscita didattica", true), Kind("(?:uscita anticipata|si esce prima)", "un'uscita anticipata", true),
            Kind("(?:entrata|ingresso) posticipat[ao]", "un'entrata posticipata", true), Kind("uscita", "un'uscita", true),
            Kind("viaggio (?:di |d')istruzione", "il viaggio di istruzione", true), Kind("viaggio", "un viaggio", true), Kind("gita", "la gita", true),
            Kind("visita guidata", "una visita guidata", true), Kind("visita", "una visita", true), Kind("sciopero", "uno sciopero", true),
            Kind("incontro", "un incontro", true), Kind("conferenza", "una conferenza", true), Kind("seminario", "un seminario", true), Kind("riunione", "una riunione", true),
            Kind("colloqui[o]? orale", ""), Kind("colloqui", "i colloqui", true), Kind("ricevimento", "il ricevimento", true),
            Kind("spettacolo teatrale", "uno spettacolo teatrale", true), Kind("spettacolo", "uno spettacolo", true), Kind("(?:a )?teatro", "uno spettacolo a teatro"),
            Kind("(?:al )?cinema", "un film al cinema"), Kind("(?:proiezione|visione) (?:del |di un )?film", "la visione di un film"), Kind("concerto", "un concerto", true), Kind("mostra", "una mostra", true),
            Kind("open day", "l'open day"), Kind("(?:attivita di |incontro di |giornata di )?orientamento", "l'orientamento", true), Kind("(?:attivita di |attivita )?pcto", "un'attività di PCTO"),
            Kind("corso (?:di |sulla |sul )?(?:sicurezza)", "il corso sulla sicurezza"), Kind("corso", "un corso", true), Kind("sportello", "lo sportello", true), Kind("progetto", "un progetto", true),
            Kind("(?:prova|prove|simulazione) (?:di |d')?evacuazione", "una prova di evacuazione"), Kind("(?:prov[ae] )?invalsi|prov[ae] invalsi", "le prove INVALSI"),
            Kind("olimpiadi", "le olimpiadi", true), Kind("torneo", "un torneo", true), Kind("gara", "una gara", true), Kind("gare", "le gare", true), Kind("festa", "una festa", true),
            Kind("elezioni", "le elezioni", true), Kind("fot[oa] di classe", "la foto di classe"), Kind("premiazione", "una premiazione", true), Kind("laboratorio", "un laboratorio", true),
            Kind("(?:correzione|riconsegna|consegna|restituzione) (?:della |delle |dei |del |in classe )*(?:verific[ah]e?|compit[oi] in classe)(?: corrett[ei])?", CORRECTION),
            Kind("esame", "un esame", true), Kind("lezione", "una lezione", true), Kind("supplenza", ""), Kind("commemorazione", "una commemorazione", true), Kind("giornata", "la giornata", true),
        )
        /** Il resto del testo entra nella frase solo se si lega da sé: "al museo egizio", "con la polizia postale". */
        private val tail = Regex("^ (?:a|ad|al|alla|allo|ai|agli|alle|con|coi|col|di|del|della|dello|dei|degli|delle|in|nel|nella|sul|sulla|sui|sugli|sulle|su|per|presso|da|dal|dalla) \\S|^ (?:all'|dell'|d'|sull'|nell'|dall')\\S")
        /** Orari e giorni stanno già nell'evento. */
        private val time = Regex("(?:\\s*[(,–-]?\\s*)\\b(?:(?:dalle|alle|dall'|all'|dal|dalla|alla|dell[ae]|nella|fino alle)? ?(?:ore|h\\.?) ?\\d.*|(?:dalle|alle|fino alle) \\d.*|(?:alla|dalla|nella|durante la|in) (?:prim|second|terz|quart|quint|sest|ultim|\\d)\\S* or[ae].*|(?:di |del |il |per )?(?:oggi|domani|(?:luned|marted|mercoled|gioved|venerd)[iì]|sabato|domenica)\\b.*|(?:il|del|dal) \\d{1,2}.*)$", RegexOption.IGNORE_CASE)
        private const val MAX = 60

        /** Come si dice un evento secondo le regole; `null` se il testo non è di quelli che si conoscono. */
        fun of(notes: String): EventPhrase? {
            // I due punti e le parentesi aprono i dettagli.
            val sentence = sentences(notes).firstOrNull()?.trim(' ', '-', '•', '*')?.replace(Regex("\\s+"), " ") ?: return null
            // Tutto maiuscolo sarebbe un urlo in mezzo alla frase.
            val text = if (sentence.none { it.isLowerCase() }) sentence.lowercase() else sentence
            val plain = normalized(text).replace('’', '\'')
            for (kind in kinds) {
                val m = kind.regex.find(plain) ?: continue
                if (kind.text.isEmpty()) return null
                if (!kind.hasTail || plain.length != text.length) return EventPhrase(kind.text)
                val rest = text.substring(m.range.last + 1).split(':', '(', ';', '–', ',', '!').first().replace(time, "").trimEnd()
                val plainRest = " " + normalized(rest).trim().replace('’', '\'')
                return EventPhrase(if (tail.containsMatchIn(plainRest) && kind.text.length + rest.length <= MAX) kind.text + rest else kind.text)
            }
            return null
        }

        /** "Domani c'è un incontro": il modello a volte ripete l'inizio della frase. */
        private val opening = Regex("^(?:domani )?(?:c'è|ci sono) ", RegexOption.IGNORE_CASE)
        private val article = Regex("^(?:un|uno|una|il|lo|la|i|gli|le|dei|degli|delle|due|tre) \\S|^(?:un'|l')\\S")

        /**
         * La frase di un modello, se dice solo cose che ci sono nell'evento: ogni parola che conta deve venire dal testo
         * e i numeri devono essere gli stessi.
         */
        fun checked(answer: String, notes: String): EventPhrase? {
            val text = answer.trim().trim('"', '«', '»', '.', ' ').replace('’', '\'').replace(opening, "").replace(time, "").replaceFirstChar(Char::lowercaseChar)
            if (text.length !in 6..MAX + 10 || !article.containsMatchIn(normalized(text)) || text.any { it in ".:;!?\n" }) return null
            val source = words(notes)
            val known = source.map(::stem)
            fun isKnown(word: String): Boolean {
                val root = stem(word)
                return known.any { it == root || (root.length >= 4 && it.length >= 4 && (it.startsWith(root) || root.startsWith(it))) }
            }
            // Si guarda la risposta intera: chi inventa un'ora può avere inventato anche il resto.
            if (words(answer).filter { w -> w.all(Char::isDigit) }.any { it !in source }) return null
            val meaningful = topicWords(text)
            if (meaningful.isEmpty() || !meaningful.all(::isKnown)) return null
            return EventPhrase(text)
        }
    }
}
