package com.bcw.classeviva.data

import android.content.Context

/**
 * Nella build del Play Store non c'è il menu di debug (come `#if !APPSTORE` su iOS): nessuna prova può essere
 * attiva. Quello vero è in `src/github`.
 */
object DebugOverrides {
    /** Il menu di debug c'è in questa build? */
    const val isAvailable = false

    const val simulatesPlayStore = false
    const val widgetNowLesson = false

    val purchased: Boolean? get() = null
    val nowMinute: Int? get() = null

    @Suppress("UNUSED_PARAMETER")
    var menuVisible: Boolean
        get() = false
        set(value) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun init(context: Context) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun setPurchased(value: Boolean): Boolean = false

    suspend fun simulateNetwork() = Unit
}
