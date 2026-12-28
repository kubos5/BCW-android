package com.bcw.classeviva.data

/** Le nightly ci sono solo nella build GitHub (`src/github`): il Play Store non ammette app che si aggiornano da sole. */
@Suppress("UNUSED_PARAMETER")
object NightlyChannel {
    const val isInstalled = false
    fun update(releases: List<ReleaseInfo>): ReleaseInfo? = null
    fun installedRelease(releases: List<ReleaseInfo>): ReleaseInfo? = null
    fun notesTitle(release: ReleaseInfo): String? = null
}
