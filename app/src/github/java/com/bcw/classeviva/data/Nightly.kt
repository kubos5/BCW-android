package com.bcw.classeviva.data

import com.bcw.classeviva.BuildConfig
import com.bcw.classeviva.util.int
import com.bcw.classeviva.util.obj
import com.bcw.classeviva.util.parseJson
import com.bcw.classeviva.util.str

/**
 * Una nightly: la pre-release di una funzione in lavorazione, pubblicata da `.github/workflows/nightly.yml`
 * (docs/nightly.md). Categoria e numero stanno nel tag (`nightly-ai-12`), il resto in un commento nascosto delle note,
 * così titolo e testo della release si possono cambiare su GitHub:
 * `<!-- bcw-nightly: {"name": "Funzioni AI", "branch": "v5.1-ai", "commit": "…", "base": "5.0", "versionCode": 50000} -->`
 */
data class Nightly(
    val category: String,
    /** Cresce a ogni nightly, di qualsiasi categoria. */
    val number: Int,
    val name: String,
    val branch: String?,
    val commit: String?,
    /** L'ultima stabile uscita quando è stata compilata. */
    val base: String?,
    val versionCode: Int?,
    val release: ReleaseInfo,
) {
    /** Android la installa sopra la versione con questo `versionCode`? Rifiuta solo i numeri più bassi. */
    fun installsOver(installed: Int): Boolean = versionCode == null || versionCode >= installed
}

private val nightlyTag = Regex("^nightly-([a-z0-9]+(?:-[a-z0-9]+)*)-(\\d+)$")
private val nightlyData = Regex("<!--\\s*bcw-nightly:\\s*(\\{.*\\})\\s*-->")

/** La release come nightly, o `null` se è un'altra cosa. Senza il commento nascosto bastano tag e APK. */
fun ReleaseInfo.asNightly(): Nightly? {
    if (draft || !prerelease) return null
    val (category, number) = nightlyTag.matchEntire(tag)?.destructured ?: return null
    val data = nightlyData.find(notes)?.let { parseJson(it.groupValues[1]).obj }
    return Nightly(
        category = category,
        number = number.toIntOrNull() ?: return null,
        name = data.str("name")?.ifBlank { null } ?: category,
        branch = data.str("branch"),
        commit = data.str("commit"),
        base = data.str("base"),
        versionCode = data.int("versionCode")?.toInt(),
        release = this,
    )
}

/** Le nightly che si possono installare, dalla più recente. */
fun List<ReleaseInfo>.nightlies(): List<Nightly> =
    mapNotNull { it.asNightly() }.filter { it.release.apk != null }.sortedByDescending { it.number }

/** Le prove tra cui scegliere: la build più recente di ogni categoria, se si installa sopra quella di adesso. */
fun List<ReleaseInfo>.nightlyTrials(versionCode: Int): List<Nightly> =
    nightlies().distinctBy { it.category }.filter { it.installsOver(versionCode) }

/** Il `versionCode` di una stabile ("5.0.1" → 50001), la stessa regola di `app/build.gradle.kts` e AGENTS.md. */
fun stableVersionCode(version: String): Int = versionParts(version).let { v ->
    v.getOrElse(0) { 0 } * 10_000 + v.getOrElse(1) { 0 } * 100 + v.getOrElse(2) { 0 }
}

/** La stabile a cui si può tornare: l'ultima con l'APK, se si installa sopra quella di adesso. */
fun List<ReleaseInfo>.stableOver(versionCode: Int): ReleaseInfo? =
    published().firstOrNull { it.apk != null }?.takeIf { stableVersionCode(it.version) >= versionCode }

/** La nightly installata, scritta nella build. */
data class InstalledNightly(val category: String, val number: Int, val name: String, val base: String)

/**
 * L'aggiornamento di una nightly: la build più recente della stessa categoria o, se nel frattempo è uscita una
 * stabile e la categoria non è ancora ripartita da lì, la stabile (scelta dell'utente: chi prova una funzione già
 * uscita non resta indietro).
 */
fun List<ReleaseInfo>.nightlyUpdate(installed: InstalledNightly, versionCode: Int): ReleaseInfo? {
    val build = nightlies().firstOrNull { it.category == installed.category }
        ?.takeIf { it.number > installed.number && it.installsOver(versionCode) }
    val stable = stableOver(versionCode)?.takeIf { compareVersions(it.version, installed.base) > 0 }
    val includesStable = stable == null || build?.base?.let { compareVersions(it, stable.version) >= 0 } == true
    return if (includesStable) build?.release else stable
}

/**
 * Il canale nightly. Non c'è un'impostazione: chi installa una nightly riceve gli aggiornamenti della sua categoria,
 * chi installa una stabile torna a quelli di sempre. Così un'installazione annullata non lascia BCW a metà.
 */
object NightlyChannel {
    /** La nightly installata, `null` con la stabile. Le prove la cambiano. */
    var installed: InstalledNightly? = BuildConfig.NIGHTLY_CATEGORY.ifEmpty { null }?.let {
        InstalledNightly(it, BuildConfig.NIGHTLY_NUMBER, BuildConfig.NIGHTLY_NAME, BuildConfig.NIGHTLY_BASE)
    }
        internal set

    val isInstalled: Boolean get() = installed != null

    fun update(releases: List<ReleaseInfo>): ReleaseInfo? = installed?.let { releases.nightlyUpdate(it, BuildConfig.VERSION_CODE) }

    /** La release della nightly installata (quelle vecchie si cancellano da GitHub). */
    fun installedRelease(releases: List<ReleaseInfo>): ReleaseInfo? = installed?.let { nightly ->
        releases.firstOrNull { it.tag == "nightly-${nightly.category}-${nightly.number}" }
    }

    /** Il titolo delle note di una nightly, `null` per le stabili. */
    fun notesTitle(release: ReleaseInfo): String? = release.asNightly()?.let { "Novità di ${it.name}" }
}
