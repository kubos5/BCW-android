package com.bcw.classeviva.data

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.bcw.classeviva.data.companion.CompanionLink
import com.bcw.classeviva.data.companion.CompanionPayload
import com.bcw.classeviva.data.companion.CompanionSide
import com.bcw.classeviva.data.companion.CompanionStatus
import com.bcw.classeviva.data.companion.CompanionTransport
import com.bcw.classeviva.data.companion.SettingsLedger
import com.bcw.classeviva.data.timetable.EditScope
import com.bcw.classeviva.data.timetable.TimetableEntry
import com.bcw.classeviva.util.Dates
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.LocalDateTime

/**
 * Telefono e BCW Companion collegati con un trasporto in memoria al posto del Data Layer: due `AppModel` veri,
 * ognuno con i suoi dati. La rete è "assente" (menu di debug): nessuna richiesta esce dal computer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CompanionLinkTest {
    /** Un dispositivo con preferenze e file suoi. */
    private class Device(base: Context, private val name: String) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(key: String, mode: Int): SharedPreferences = super.getSharedPreferences("$name.$key", mode)
        override fun getFilesDir(): File = File(super.getFilesDir(), name).apply { mkdirs() }
    }

    /** I documenti restano finché non cambiano; i messaggi arrivano solo con `reachable`. */
    private class Wire {
        var reachable = true
        val documents = mapOf(CompanionSide.phone to linkedMapOf<String, ByteArray>(), CompanionSide.watch to linkedMapOf())
        val links = HashMap<CompanionSide, CompanionLink>()

        fun end(side: CompanionSide) = object : CompanionTransport {
            override suspend fun status() = CompanionStatus(isAvailable = true, isPaired = reachable, isInstalled = true, isReachable = reachable)
            override suspend fun publish(name: String, bytes: ByteArray) {
                if (documents.getValue(side)[name]?.contentEquals(bytes) == true) return
                documents.getValue(side)[name] = bytes
                if (reachable) links[side.other]?.receive(bytes)
            }
            override suspend fun documents() = if (reachable) documents.getValue(side.other).values.toList() else emptyList()
            override suspend fun send(bytes: ByteArray): Boolean {
                if (reachable) links[side.other]?.receive(bytes)
                return reachable
            }
        }
    }

    private val wire = Wire()
    private lateinit var phone: AppModel
    private lateinit var watch: AppModel

    private fun account(user: String, id: String = "id-$user", password: String = "password-di-prova") =
        SavedAccount(id, Credentials(user, password, null), "Studente $user", null)

    @Before
    fun setUp() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        DebugOverrides.init(base)
        DebugOverrides.network = DebugOverrides.Network.offline
        phone = AppModel(Device(base, "phone"), side = CompanionSide.phone)
        watch = AppModel(Device(base, "watch"), side = CompanionSide.watch)
        phone.bootstrap(refresh = false)
        watch.bootstrap(refresh = false)
        wire.links[CompanionSide.phone] = phone.companion
        wire.links[CompanionSide.watch] = watch.companion
    }

    @After
    fun tearDown() = DebugOverrides.reset()

    private fun connect() {
        phone.companion.start(wire.end(CompanionSide.phone))
        watch.companion.start(wire.end(CompanionSide.watch))
        settle()
    }

    /** Fa passare il tempo dell'app, comprese le attese prima di pubblicare. */
    private fun settle(ms: Long = 2_000) = repeat(4) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms / 4)); Thread.sleep(5) }

    // MARK: Impostazioni

    @Test
    fun freshWatchTakesThePhonesChoices() {
        phone.preferences.set("accentColor", "#2e5aa2")
        phone.preferences.set("targetAverage", 7.5)
        connect()
        assertEquals("#2e5aa2", watch.preferences.string("accentColor"))
        assertEquals(7.5, watch.preferences.targetAverage, 0.0)
    }

    @Test
    fun theLatestChangeWinsOnBothSides() {
        connect()
        watch.preferences.set("contrast", "high")
        settle()
        assertEquals("high", phone.preferences.string("contrast"))
        phone.preferences.set("contrast", "medium")
        settle()
        assertEquals("medium", watch.preferences.string("contrast"))
    }

    /** Senza collegamento le modifiche aspettano, chiave per chiave. */
    @Test
    fun changesMadeApartAreMergedKeyByKey() {
        connect()
        wire.reachable = false
        phone.preferences.set("accentColor", "#2e5aa2")
        watch.preferences.set("contrast", "high")
        settle()
        assertFalse(phone.preferences.string("contrast") == "high")
        wire.reachable = true
        phone.companion.debugSyncNow()
        watch.companion.debugSyncNow()
        settle()
        assertEquals("high", phone.preferences.string("contrast"))
        assertEquals("#2e5aa2", watch.preferences.string("accentColor"))
    }

    /** Con le impostazioni separate passano solo i compiti fatti. */
    @Test
    fun separateSettingsKeepOnlyHomeworkShared() {
        connect()
        phone.companion.setWatchSetting(CompanionLink.SHARES, JsonPrimitive(false))
        settle()
        assertFalse(watch.preferences.companionSharesSettings)
        val accent = watch.preferences.string("accentColor")
        phone.preferences.set("accentColor", "#2e5aa2")
        phone.preferences.setLongs("completedHomework", listOf(42))
        settle()
        assertEquals(accent, watch.preferences.string("accentColor"))
        assertEquals(setOf(42L), watch.preferences.completed)

        // Impostazioni › Companion le cambia sull'orologio, non sul telefono.
        phone.companion.setWatchSetting("contrast", JsonPrimitive("high"))
        settle()
        assertEquals("high", watch.preferences.string("contrast"))
        assertFalse(phone.preferences.string("contrast") == "high")

        // Di nuovo uguali: vince la modifica più recente di ogni chiave.
        phone.companion.setWatchSetting(CompanionLink.SHARES, JsonPrimitive(true))
        settle()
        assertEquals("#2e5aa2", watch.preferences.string("accentColor"))
    }

    /** Le notifiche dell'orologio sono solo sue, ma si cambiano anche dal telefono. */
    @Test
    fun watchNotificationsStayOnTheWatch() {
        connect()
        phone.preferences.setNews(NewsKind.grades, true)
        settle()
        assertFalse(watch.preferences.newsEnabled(NewsKind.grades))
        phone.companion.setWatchSetting("newsNotifications", JsonArray(listOf(JsonPrimitive("notes"))))
        settle()
        assertTrue(watch.preferences.newsEnabled(NewsKind.notes))
        assertFalse(phone.preferences.newsEnabled(NewsKind.notes))
    }

    @Test
    fun invalidValuesAreIgnored() {
        connect()
        val accent = watch.preferences.string("accentColor")
        val ledger = SettingsLedger(mapOf("accentColor" to JsonPrimitive("rosso"), "sconosciuta" to JsonPrimitive(1)), mapOf("accentColor" to Long.MAX_VALUE))
        watch.companion.receive(CompanionPayload(shared = ledger).toBytes())
        watch.companion.receive("non è JSON".toByteArray())
        assertEquals(accent, watch.preferences.string("accentColor"))
        assertNull(watch.preferences["sconosciuta"])
    }

    // MARK: Account e orario

    @Test
    fun accountsPassOnlyAfterTheConfirmation() {
        phone.adoptCompanionAccounts(listOf(account("uno"), account("due")), null, emptyList(), Credentials("due", "", null))
        connect()
        watch.companion.requestAccounts()
        settle()
        assertTrue(phone.companion.pendingAccountRequest)
        assertEquals(CompanionLink.AccountRequest.Waiting, watch.companion.accountRequest)
        assertEquals(Phase.signedOut, watch.phase)

        var sent = false
        phone.scope.launch { sent = phone.companion.sendAccounts() }
        settle()
        assertTrue(sent)
        assertEquals(listOf("uno", "due"), watch.accounts.map { it.credentials.username })
        assertEquals("due", watch.activeAccount?.credentials?.username)
        assertEquals(Phase.signedIn, watch.phase)
        // Le credenziali passano solo come messaggio: nei documenti, che restano, non ci sono mai.
        for (document in CompanionSide.entries.flatMap { wire.documents.getValue(it).entries }) {
            assertFalse(document.key, "password-di-prova" in document.value.toString(Charsets.UTF_8))
            assertFalse(document.key, "Studente" in document.value.toString(Charsets.UTF_8))
        }
    }

    @Test
    fun declinedRequest() {
        connect()
        watch.companion.requestAccounts()
        settle()
        phone.companion.declineAccounts()
        settle()
        assertEquals("Invio annullato sul telefono.", (watch.companion.accountRequest as CompanionLink.AccountRequest.Failed).message)
        assertEquals(Phase.signedOut, watch.phase)
    }

    @Test
    fun unreachablePhone() {
        connect()
        wire.reachable = false
        watch.companion.requestAccounts()
        settle()
        assertTrue(watch.companion.accountRequest is CompanionLink.AccountRequest.Failed)
    }

    /** Stesso profilo Classeviva, id diversi: l'orario è lo stesso, e una verifica segnata sull'orologio torna sul telefono. */
    @Test
    fun timetableFollowsTheProfile() {
        phone.adoptCompanionAccounts(listOf(account("uno")), null, emptyList(), null)
        watch.adoptCompanionAccounts(listOf(account("uno")), null, emptyList(), null)
        val entry = TimetableEntry(weekday = 1, start = 480, title = "Matematica")
        phone.timetable.add(listOf(entry))
        connect()
        assertEquals(listOf("Matematica"), watch.timetable.timetable.entries.map { it.title })

        Thread.sleep(5)
        watch.timetable.setTest(true, watch.timetable.timetable.entries.first(), EditScope.EveryWeek)
        settle()
        assertNotNull(phone.timetable.entry(entry.id))
        assertTrue(phone.timetable.entry(entry.id)!!.isWeeklyTest)
    }

    // MARK: BCW+ e notifiche

    @Test
    fun watchSkipsNewsThePhoneAlreadyChecked() {
        connect()
        assertTrue(watch.companion.delivers(NewsKind.grades))
        val checked = Dates.epochMillis(LocalDateTime.now().minusMinutes(10))
        watch.companion.receive(CompanionPayload(newsCheckedAt = checked, newsKinds = listOf("grades")).toBytes())
        assertFalse(watch.companion.delivers(NewsKind.grades))
        assertTrue(watch.companion.delivers(NewsKind.notes))
        watch.companion.receive(CompanionPayload(newsCheckedAt = checked - 60 * 60_000L, newsKinds = listOf("grades")).toBytes())
        assertTrue(watch.companion.delivers(NewsKind.grades))
        assertTrue(phone.companion.delivers(NewsKind.grades))
    }

    @Test
    fun pingAnswersOnlyWhenReachable() {
        connect()
        phone.companion.debugPing()
        settle(500)
        assertTrue(phone.companion.ping is CompanionLink.Ping.Answered)
        wire.reachable = false
        phone.companion.debugPing()
        settle(500)
        assertEquals(CompanionLink.Ping.Failed, phone.companion.ping)
    }
}
