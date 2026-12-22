package com.bcw.classeviva.data

/**
 * Le parti del registro che si aggiornano insieme, con il nome per dirle in una frase. Sono richieste
 * separate: se una non riesce le altre arrivano lo stesso.
 */
enum class RegisterSection(val label: String) {
    card("la tessera"), grades("i voti"), periods("i periodi"), subjects("le materie"), agenda("l'agenda"),
    absences("le assenze"), notices("la bacheca"), notes("le note"), calendar("il calendario"),
}

/**
 * L'avviso per le sezioni non aggiornate (4.2): dice quali sono e perché. Prima si vedeva solo la risposta
 * del server (es. "Anno Scolastico non valido: 0") e sembrava che non funzionasse niente. Con `finished`
 * l'aggiornamento è finito e si può dire che il resto è a posto.
 */
fun refreshFailureMessage(failures: Map<RegisterSection, String>, finished: Boolean, register: Register = Register.classeviva): String? {
    if (failures.isEmpty()) return null
    val names = RegisterSection.entries.filter { it in failures }.map { it.label }
    val all = names.size == RegisterSection.entries.size
    val what = when {
        all -> "nessun dato"
        names.size == 1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " e " + names.last()
    }
    val reasons = RegisterSection.entries.mapNotNull { failures[it] }.map { it.trim().trimEnd('.') }.filter { it.isNotEmpty() }.distinct()
    val reason = if (reasons.isEmpty()) "." else ": " + reasons.joinToString(", ") { "«$it»" } + "."
    return "${register.title} non ha aggiornato $what$reason" + if (finished && !all) " Il resto è aggiornato." else ""
}
