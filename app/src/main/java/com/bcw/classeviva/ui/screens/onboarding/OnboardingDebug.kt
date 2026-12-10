package com.bcw.classeviva.ui.screens.onboarding

import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.data.Credentials
import com.bcw.classeviva.data.SavedAccount
import com.bcw.classeviva.ui.components.SupportTopic

/**
 * Prove dell'introduzione e dell'accesso senza account né rete, solo l'aspetto e solo nelle build di
 * prova (come `OnboardingDebug` di iOS 4.1 con `-BCWOnboardingAccounts`, `-BCWOnboardingBCWUser` e
 * `-BCWLoginError`). Le imposta `AppUiTest`; nella release valgono sempre `null`.
 */
object OnboardingDebug {
    /** Account finti in "Sei già dentro": "Esci" li toglie da questo elenco. */
    var accounts: List<SavedAccount>? = null
        get() = if (BuildConfig.DEBUG) field else null

    /** Account BCW finto in "Sei già dentro". */
    var bcwUser: String? = null
        get() = if (BuildConfig.DEBUG) field else null

    /** Errore dell'accesso con la sua domanda del sito di supporto. */
    var loginError: Pair<String, SupportTopic>? = null
        get() = if (BuildConfig.DEBUG) field else null

    /** Da uno a tre account finti, con i nomi e le scuole di iOS. */
    fun sampleAccounts(count: Int): List<SavedAccount> {
        val people = listOf(
            "Giulia Bianchi" to "Liceo Scientifico Galileo Galilei",
            "Marco Bianchi" to "Istituto Comprensivo Dante",
            "Sara Bianchi" to "Liceo Classico Manzoni",
        )
        return people.take(count.coerceIn(0, people.size)).mapIndexed { index, (name, school) ->
            SavedAccount("debug-$index", Credentials("S000000${index}X", "", null), name, school)
        }
    }

    fun reset() {
        accounts = null
        bcwUser = null
        loginError = null
    }
}
