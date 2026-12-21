package com.bcw.classeviva.wear.platform

import android.content.Context
import android.os.Build
import com.bcw.classeviva.data.AppModel
import com.bcw.classeviva.data.BuildVariant
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.News
import com.bcw.classeviva.data.NewsKind
import com.bcw.classeviva.data.PlusStore
import com.bcw.classeviva.platform.Notifier
import com.bcw.classeviva.wear.BuildConfig
import com.bcw.classeviva.wear.ui.screens.phoneStatus

/** I dati dell'orologio per il menu di debug, qui e sul telefono: mai nomi, credenziali o dati di Classeviva. */
object Diagnostics {
    val version: String get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val system: String get() = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val model: String get() = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun screen(context: Context): String = context.resources.configuration.let {
        "${it.screenWidthDp} × ${it.screenHeightDp} dp${if (it.isScreenRound) ", rotondo" else ""}"
    }

    fun account(model: AppModel): String = when {
        model.isDemo -> "Demo"
        model.isCloud -> "Account BCW · ${model.accounts.size} Classeviva"
        model.accounts.isEmpty() -> "Nessuno"
        else -> "Classeviva · ${model.accounts.size}"
    }

    fun report(context: Context, model: AppModel): String = listOf(
        "BCW Companion $version, build ${BuildVariant.compiled.title}" + if (DebugOverrides.simulatesPlayStore) " (simulata del Play Store)" else "",
        "$system, ${this.model}, ${screen(context)}",
        "Accesso: ${account(model)}, BCW+ ${if (PlusStore.isUnlocked) "sbloccata" else "bloccata"}",
        "Telefono: ${phoneStatus(model)}",
        "Notifiche: permesso ${if (Notifier.canNotify(context)) "concesso" else "negato"}, novità ${NewsKind.entries.count { model.preferences.newsEnabled(it) }} tipi",
        "Orario: ${model.timetable.timetable.entries.size} eventi",
    ).joinToString("\n")

    /** Una notifica di prova (`null`: un promemoria). */
    fun testNotification(context: Context, model: AppModel, kind: NewsKind?) = News.sendTest(context, kind, model.preferences.notificationsHideDetails)
}
