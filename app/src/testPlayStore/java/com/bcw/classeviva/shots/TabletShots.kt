package com.bcw.classeviva.shots

import org.junit.Test
import org.robolectric.annotation.Config

/** Le schermate del tablet, in orizzontale (vedi `StoreShots`). */
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-night-xxhdpi")
class TabletShots : StoreShots() {
    override val statusBar = 28

    @Test
    fun screens() {
        openDemo()
        shot("store-tablet-dashboard")
        openTab("Orario")
        clickDescription("Vista Settimana")
        shot("store-tablet-week")
        openTab("Voti")
        shot("store-tablet-grades")
        openTab("Tu")
        scrollTo("Bacheca")
        click("Bacheca")
        settle(1500)
        shot("store-tablet-notices")
    }
}
