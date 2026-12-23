package com.bcw.classeviva.data.smart.engine

/** Nella build del Play Store non c'è il menu di debug: domande e parametri sono quelli di serie. Quello vero è in `src/github`. */
object SmartDebug {
    val tuning = SmartTuning()

    @Suppress("UNUSED_PARAMETER")
    fun record(task: SmartTask?, engine: String, prompt: String, answer: String?, error: String?, millis: Long) = Unit
}
