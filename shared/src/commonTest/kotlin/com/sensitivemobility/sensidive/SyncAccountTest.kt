package com.sensitivemobility.sensidive

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** L'appli telle qu'on l'utilise : connexion par un code, synchronisation, déconnexion. */
@OptIn(ExperimentalCoroutinesApi::class)
private class AccountRig(private val scope: TestScope, val site: FakeSite = FakeSite(), val storage: MemoryStorage = MemoryStorage()) {
    val state = AppState(storage, "fr")
    var sync = SyncController(state, site, storage, scope) { true }
        private set

    val saved get() = SyncStore(storage).state

    fun addDive(date: String, withSite: Boolean = true): Dive {
        val siteId = if (!withSite) 0L else (state.sites.firstOrNull() ?: DiveSite(id = state.newId(), name = "Tobia Arbaa", latitude = 43.0, longitude = 5.0).also { state.saveSite(it) }).id
        val d = Dive(id = state.newId(), siteId = siteId, date = date, startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0)
        state.saveDive(d)
        return state.dive(d.id)!!
    }

    fun connect() {
        sync.serverDraft = "https://site.test"
        sync.codeDraft = "ABCD-EFGH-JK"
        sync.connect()
        scope.advanceUntilIdle()
        assertNull(sync.connectError)
        assertTrue(sync.connected)
    }

    fun reconnect() {
        sync.disconnect()
        scope.advanceUntilIdle()
        connect()
    }

    fun synchronize(): SyncPlan {
        sync.start()
        scope.advanceUntilIdle()
        val plan = assertIs<SyncUi.Preview>(sync.ui).plan
        sync.confirm(plan, SyncDecisions(publish = true))
        scope.advanceUntilIdle()
        assertIs<SyncUi.Done>(sync.ui)
        return plan
    }

    /** L'état tel qu'une version précédente l'écrivait : sans l'identifiant du compte. L'appli est relancée dessus. */
    fun forgetAccountUuid() {
        SyncStore(storage).update { it.copy(accountUuid = "") }
        sync = SyncController(state, site, storage, scope) { true }
    }
}

class SyncAccountTest {
    @Test
    fun anAccountRecreatedUnderTheSameNameGetsEveryDiveAgain() = runTest {
        val r = AccountRig(this)
        r.addDive("2026-11-01")
        r.connect()
        r.synchronize()
        r.site.recreateAccount()
        r.reconnect()
        assertEquals("", r.saved.cursor)
        assertTrue(r.saved.dives.isEmpty())
        assertEquals(1, r.synchronize().newDives.size)
        assertEquals(1, r.site.dives.size)
        assertEquals(1, r.site.liveSites().size)
    }

    @Test
    fun theSameAccountKeepsItsStateEvenRenamed() = runTest {
        val r = AccountRig(this)
        r.addDive("2026-11-01")
        r.connect()
        r.synchronize()
        r.site.username = "autre-nom"
        r.reconnect()
        assertEquals(1, r.saved.dives.size)
        assertTrue(r.synchronize().isEmpty)
        assertEquals(1, r.site.dives.size)
    }

    @Test
    fun anOldStateOfTheSameAccountIsKeptAndNothingIsSentTwice() = runTest {
        val r = AccountRig(this)
        val kept = r.addDive("2026-11-01")
        val removedOnSite = r.addDive("2026-11-02")
        r.state.addPhotos(kept.id, listOf(PreparedPhoto(byteArrayOf(1, 2), byteArrayOf(3), 800, 600)))
        r.connect()
        r.synchronize()
        r.site.removeDive(removedOnSite.uuid, "2099-01-01T00:00:00Z")
        r.forgetAccountUuid()
        r.reconnect()
        assertEquals("", r.saved.accountUuid, "à vérifier à la prochaine synchro")
        val plan = r.synchronize()
        assertTrue(plan.newDives.isEmpty())
        assertEquals(listOf(removedOnSite.uuid), plan.remoteDeleted.map { it.first.uuid }, "supprimée sur le site : proposée, pas renvoyée")
        assertEquals(r.site.accountUuid, r.saved.accountUuid)
        assertEquals(2, r.site.dives.size)
        assertEquals(1, r.site.photos.getValue(kept.uuid).size)
        assertEquals(1, r.state.dive(kept.id)!!.photos.size)
    }

    @Test
    fun anOldStateLeftOverARecreatedAccountIsRepairedAtTheNextSync() = runTest {
        val r = AccountRig(this)
        val old = r.addDive("2026-11-01")
        r.connect()
        r.synchronize()
        // Le défaut : compte recréé, état gardé ; une plongée saisie ensuite est la seule que le nouveau compte reçoit.
        r.site.recreateAccount()
        val recent = r.addDive("2026-11-05", withSite = false)
        r.synchronize()
        assertEquals(setOf(recent.uuid), r.site.dives.keys.toSet())
        r.forgetAccountUuid()
        // Sans même se reconnecter.
        val plan = r.synchronize()
        assertEquals(listOf(old.uuid), plan.newDives.map { it.uuid })
        assertEquals(setOf(old.uuid, recent.uuid), r.site.dives.keys.toSet())
        assertEquals(1, r.site.liveSites().size, "le site repart aussi")
        assertEquals(r.site.accountUuid, r.saved.accountUuid)
        assertTrue(r.synchronize().isEmpty)
    }
    @Test
    fun thePrefsBelongToTheDeviceAndSurviveAnotherAccount() = runTest {
        val r = AccountRig(this)
        r.addDive("2026-11-01")
        r.connect()
        r.sync.updatePrefs { it.copy(sendPhotos = false, diveDeletedHere = SyncRule.ASK) }
        r.synchronize()
        r.site.recreateAccount()
        r.reconnect()
        assertEquals("", r.saved.cursor, "autre compte : l'état repart de zéro")
        assertEquals(false, r.saved.prefs.sendPhotos)
        assertEquals(SyncRule.ASK, r.saved.prefs.diveDeletedHere)
        assertEquals(false, r.sync.sync.prefs.sendPhotos)
    }
}
