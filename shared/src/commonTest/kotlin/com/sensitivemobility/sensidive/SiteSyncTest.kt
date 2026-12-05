package com.sensitivemobility.sensidive

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Une installation de l'appli face au faux site : la synchronisation des sites (docs/plan-sites-appli.md § 7). */
private class SiteRig(val site: FakeSite = FakeSite(), val storage: MemoryStorage = MemoryStorage()) {
    val state = AppState(storage, "fr")
    val store = SyncStore(storage)

    private fun engine() = SyncEngine(state, store, ApiClient(site, "https://site.test", store.deviceId(), { "tok" }, sleep = {}), french = true)

    suspend fun plan() = engine().prepare()

    suspend fun run(beforeSending: () -> Unit = {}): SyncReport {
        val e = engine()
        val plan = e.prepare()
        beforeSending()
        val report = e.execute(plan, SyncDecisions())
        assertTrue(report.finished, "synchro terminée : ${report.failure}")
        return report
    }

    fun addSite(name: String, configure: DiveSite.() -> DiveSite = { this }): DiveSite {
        val id = state.newId()
        state.saveSite(DiveSite(id = id, name = name, country = "France", latitude = 43.0, longitude = 5.0, positionSource = PositionSource.GPS).configure())
        return state.site(id)!!
    }

    fun addDive(site: DiveSite, date: String = "2026-11-01"): Dive {
        val id = state.newId()
        state.saveDive(Dive(id = id, siteId = site.id, date = date, startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0))
        return state.dive(id)!!
    }

    fun byUuid(uuid: String) = state.siteByUuid(uuid)

    fun remoteDiveSite(dive: Dive) = JsonObject(site.dives.getValue(dive.uuid)).str("site_uuid")

    /** Les mutations de sites envoyées, dans l'ordre. */
    fun siteMutations(): List<JsonObject> = site.pushes.flatMap { (it["mutations"] as JsonArray).map { m -> m as JsonObject } }
        .filter { it.str("entity") == "sites" }

    /** Rien à faire, et une synchro de plus n'écrit rien. */
    suspend fun assertSettled() {
        val plan = plan()
        assertTrue(
            plan.isEmpty,
            "à jour : envoi ${plan.sitesToSend.map { it.name }} reçus ${plan.incomingSites.map { it.name }} suppressions ${plan.siteDeletions.map { it.name }} déplacements ${plan.siteMoves.size} plongées ${plan.toSendDives}/${plan.toReceive}",
        )
        val before = site.pushes.size to site.patches.size
        run()
        assertEquals(before, site.pushes.size to site.patches.size)
    }
}

private const val LATER = "2027-01-01T00:00:00Z"
private const val MUCH_LATER = "2099-01-01T00:00:00Z"

class SiteSyncTest {
    // --- Montée ---

    @Test
    fun theFirstSyncCreatesTheSameSitesAndDivesAndASecondSendsNothing() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif") { copy(notes = "mes notes", region = "Var", maxDepthMeters = 30, type = SiteType.SEA, access = SiteAccess.BOAT) }
        val unused = r.addSite("Jamais plongé") { copy(latitude = null, longitude = null, positionSource = null, isShared = false) }
        val dive = r.addDive(a)
        val plan = r.plan()
        assertEquals(setOf("Récif", "Jamais plongé"), plan.sitesToSend.map { it.name }.toSet())
        val report = r.run()
        assertEquals(2 to 1, report.sentSites to report.sentDives)
        assertEquals(2, r.site.liveSites().size)
        val remote = r.site.site(a.uuid)
        assertEquals("mes notes", remote.str("notes"))
        assertEquals("gps", remote.str("position_source"))
        assertEquals("Var", remote.str("region"))
        assertEquals("false", r.site.site(unused.uuid).str("is_shared"))
        assertEquals(a.uuid, r.remoteDiveSite(dive))
        r.assertSettled()
        assertEquals(2, r.state.sites.size)
    }

    @Test
    fun aClearedFieldIsSentAsNull() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif") { copy(notes = "à effacer", maxDepthMeters = 30) }
        r.run()
        r.state.saveSite(a.copy(notes = "", maxDepthMeters = null, latitude = null, longitude = null))
        r.run()
        val data = r.siteMutations().last()["data"] as JsonObject
        assertTrue(data["notes"] is JsonNull && data["max_depth_m"] is JsonNull && data["latitude"] is JsonNull && data["position_source"] is JsonNull)
        assertEquals("Récif", data.str("name"))
        assertEquals("true", data.str("is_shared"))
        assertNull(r.site.site(a.uuid).str("notes"))
        r.assertSettled()
    }

    @Test
    fun anotherMembersUuidIsReplacedByTheServersOne() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        val dive = r.addDive(a)
        r.site.foreignSites += a.uuid
        r.run()
        val mine = "mine-${a.uuid}"
        assertEquals(mine, r.state.site(a.id)!!.uuid)
        assertEquals(mine, r.remoteDiveSite(dive))
        r.assertSettled()
    }

    @Test
    fun aCutDuringTheSendMakesNoDuplicate() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.addDive(a)
        var pushes = 0
        r.site.failWhen = { it == "POST /sync/push" && ++pushes == 2 }
        val e = SyncEngine(r.state, r.store, ApiClient(r.site, "https://site.test", r.store.deviceId(), { "tok" }, sleep = {}), french = true)
        assertEquals(SyncFailure.Network, e.execute(e.prepare(), SyncDecisions()).failure)
        r.site.failWhen = null
        r.run()
        assertEquals(1, r.site.liveSites().size)
        assertEquals(1, r.state.sites.size)
        assertEquals(1, r.site.dives.size)
        r.assertSettled()
    }

    @Test
    fun aMatchedDiveKeepsItsSiteWhenTheServerSendsItAgain() = runTest {
        val r = SiteRig()
        val mine = r.addSite("Ici")
        val dive = r.addDive(mine)
        r.site.addSite("web", "Là-bas")
        r.site.addDive("d1", "2026-11-01T09:00:00", 20.0, "web", "2026-11-02T12:00:00Z")
        r.run()
        assertEquals(mine.id, r.state.dive(dive.id)!!.siteId)
        // Une photo ajoutée sur le web renvoie la plongée, sans nouvelle date ni changement de site.
        r.site.addPhoto("d1")
        r.store.update { it.copy(cursor = "") }
        assertTrue(r.plan().siteMoves.isEmpty())
        r.run()
        assertEquals(mine.id, r.state.dive(dive.id)!!.siteId)
    }

    // --- Descente ---

    @Test
    fun aSiteCreatedChangedOrDeletedOnTheWebFollows() = runTest {
        val r = SiteRig()
        r.site.addSite("web", "Créé sur le web", notes = "copie", source = "gps")
        r.run()
        val site = assertNotNull(r.byUuid("web"))
        assertEquals("Créé sur le web", site.name)
        assertEquals(PositionSource.GPS, site.positionSource)
        r.assertSettled()

        r.site.editSite("web", LATER, "name" to JsonPrimitive("Renommé"), "notes" to JsonNull, "is_shared" to JsonPrimitive(false))
        val plan = r.plan()
        assertEquals(SiteChangeKind.UPDATE, plan.incomingSites.single().kind)
        assertEquals("Créé sur le web", r.byUuid("web")!!.name, "aperçu : rien n'est modifié")
        r.run()
        val renamed = r.byUuid("web")!!
        assertEquals(Triple("Renommé", "", false), Triple(renamed.name, renamed.notes, renamed.isShared))
        r.assertSettled()

        r.site.deleteSiteOnWeb("web", MUCH_LATER)
        assertEquals(SiteChangeKind.DELETE, r.plan().incomingSites.single().kind)
        val report = r.run()
        assertEquals(1, report.removedSites)
        assertNull(r.byUuid("web"))
        assertTrue(r.state.siteDeletions.isEmpty())
        r.assertSettled()
    }

    @Test
    fun divesFollowASiteDeletedOrReplacedOnTheWeb() = runTest {
        val r = SiteRig()
        val old = r.addSite("Doublon")
        val kept = r.addSite("Gardé")
        val gone = r.addSite("Supprimé")
        val replaced = r.addDive(old)
        val orphan = r.addDive(gone, date = "2026-11-02")
        r.run()
        r.site.deleteSiteOnWeb(old.uuid, MUCH_LATER, replacedBy = kept.uuid)
        r.site.deleteSiteOnWeb(gone.uuid, MUCH_LATER)
        assertEquals(2, r.plan().siteMoves.size)
        r.run()
        assertEquals(listOf("Gardé"), r.state.sites.map { it.name })
        assertEquals(kept.id, r.state.dive(replaced.id)!!.siteId)
        assertEquals(0L, r.state.dive(orphan.id)!!.siteId)
        assertTrue(r.site.patches.isEmpty(), "rien ne repart")
        r.assertSettled()
    }

    @Test
    fun aDiveEditedHereStillFollowsItsSiteMovedOnTheWeb() = runTest {
        val r = SiteRig()
        val old = r.addSite("Doublon")
        val kept = r.addSite("Gardé")
        val dive = r.addDive(old)
        r.run()
        r.state.saveDive(r.state.dive(dive.id)!!.copy(notes = "relu"))
        r.site.deleteSiteOnWeb(old.uuid, MUCH_LATER, replacedBy = kept.uuid)
        val report = r.run()
        assertTrue(report.rejected.isEmpty())
        assertEquals(kept.id, r.state.dive(dive.id)!!.siteId)
        assertEquals("relu", JsonObject(r.site.dives.getValue(dive.uuid)).str("private_notes"))
        assertEquals(kept.uuid, r.remoteDiveSite(dive))
        r.assertSettled()
    }

    @Test
    fun theLastModificationWins() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.run()
        // Modifié des deux côtés, le web en dernier.
        r.state.saveSite(r.state.site(a.id)!!.copy(name = "Ici"))
        r.site.editSite(a.uuid, MUCH_LATER, "name" to JsonPrimitive("Web"))
        r.run()
        assertEquals("Web", r.state.site(a.id)!!.name)
        r.assertSettled()
        // Puis l'appli en dernier.
        r.site.editSite(a.uuid, "2020-01-01T00:00:00Z", "name" to JsonPrimitive("Vieux web"))
        r.state.saveSite(r.state.site(a.id)!!.copy(name = "Ici encore"))
        r.run()
        assertEquals("Ici encore", r.site.site(a.uuid).str("name"))
        assertEquals("Ici encore", r.state.site(a.id)!!.name)
        r.assertSettled()
    }

    // --- Suppressions et remplacements faits dans l'appli ---

    @Test
    fun aReplacedDuplicateLeavesTheSearchAndItsNotesAreOnTheKeptSite() = runTest {
        val r = SiteRig()
        val old = r.addSite("Doublon") { copy(notes = "courant") }
        val kept = r.addSite("Gardé") { copy(notes = "parking") }
        val dive = r.addDive(old)
        r.run()
        r.state.replaceSite(old.id, kept.id)
        assertEquals(listOf("Doublon"), r.plan().siteDeletions.map { it.name })
        val report = r.run()
        assertEquals(1, report.deletedSites)
        assertEquals("parking\ncourant", r.site.site(kept.uuid).str("notes"))
        assertEquals(kept.uuid, r.remoteDiveSite(dive))
        assertTrue(r.site.leftInSearch.isEmpty())
        val deletion = r.siteMutations().last()
        assertEquals("delete", deletion.str("op"))
        assertEquals(kept.uuid, (deletion["data"] as JsonObject).str("replaced_by"))
        assertTrue(r.state.siteDeletions.isEmpty())
        r.assertSettled()
    }

    @Test
    fun severalReplacementsNameTheSiteFinallyKept() = runTest {
        val r = SiteRig()
        val a = r.addSite("A")
        val b = r.addSite("B")
        val c = r.addSite("C")
        r.run()
        r.state.replaceSite(a.id, b.id)
        r.state.replaceSite(b.id, c.id)
        r.run()
        val sent = r.siteMutations().filter { it.str("op") == "delete" }.associate { it.str("uuid") to (it["data"] as JsonObject).str("replaced_by") }
        assertEquals(mapOf(a.uuid to c.uuid, b.uuid to c.uuid), sent.mapKeys { it.key!! })
        assertTrue(r.site.leftInSearch.isEmpty())
        r.assertSettled()
    }

    @Test
    fun aDuplicateWhoseKeeperIsDeletedDoesNotStayInTheSearch() = runTest {
        val r = SiteRig()
        val a = r.addSite("A")
        val b = r.addSite("B")
        r.run()
        r.state.replaceSite(a.id, b.id)
        r.state.deleteSite(b.id)
        r.run()
        assertEquals(listOf("B"), r.site.leftInSearch, "seul le site supprimé sans remplaçant y reste")
        r.assertSettled()
    }

    @Test
    fun aSiteNoLongerSharedThenDeletedDoesNotStayInTheSearch() = runTest {
        val r = SiteRig()
        val a = r.addSite("Secret")
        val dive = r.addDive(a)
        r.run()
        r.state.saveSite(r.state.site(a.id)!!.copy(isShared = false))
        r.state.deleteSite(a.id)
        r.run()
        assertTrue(r.site.leftInSearch.isEmpty())
        assertEquals("false", (r.siteMutations().last()["data"] as JsonObject).str("is_shared"))
        assertNull(r.remoteDiveSite(dive))
        r.assertSettled()
    }

    @Test
    fun aReplacementUnknownOnTheWebIsDroppedAndReported() = runTest {
        val r = SiteRig()
        val a = r.addSite("A")
        val b = r.addSite("B")
        r.run()
        r.state.replaceSite(a.id, b.id)
        // Le site gardé est supprimé sur le web entre l'aperçu et l'envoi.
        val report = r.run { r.site.deleteSiteOnWeb(b.uuid, MUCH_LATER) }
        assertEquals("replacement_gone", report.rejected.single().code)
        assertTrue(r.site.leftInSearch.single() == "B", "le doublon ne reste pas dans la recherche")
        assertTrue(r.state.siteDeletions.isEmpty())
    }

    @Test
    fun aDeletionWaitsWhenTheKeptSiteWasNotSent() = runTest {
        val r = SiteRig()
        val a = r.addSite("A")
        r.run()
        // Un site sans nom ne part pas : le remplacement attend qu'il en ait un.
        val b = r.addSite(" ")
        r.state.replaceSite(a.id, b.id)
        r.run()
        assertEquals(1, r.state.siteDeletions.size)
        assertEquals(1, r.site.liveSites().size)
        r.state.saveSite(r.state.site(b.id)!!.copy(name = "B"))
        r.run()
        assertEquals(listOf("B"), r.site.liveSites().map { it.str("name") })
        r.assertSettled()
    }

    @Test
    fun aSiteChangedOnTheWebAfterItsDeletionHereComesBack() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.run()
        r.state.deleteSite(a.id)
        r.site.editSite(a.uuid, MUCH_LATER, "name" to JsonPrimitive("Toujours là"))
        assertEquals(SiteChangeKind.NEW, r.plan().incomingSites.single().kind)
        r.run()
        assertEquals("Toujours là", r.byUuid(a.uuid)?.name)
        assertTrue(r.state.siteDeletions.isEmpty())
        r.assertSettled()
    }

    @Test
    fun aDeletionOfASiteTheServerNeverKnewIsSilent() = runTest {
        val r = SiteRig()
        val a = r.addSite("Brouillon")
        r.state.deleteSite(a.id)
        assertTrue(r.plan().siteDeletions.isEmpty())
        val report = r.run()
        assertEquals(0, report.deletedSites)
        assertTrue(r.state.siteDeletions.isEmpty())
    }

    @Test
    fun restoringABackupForgetsTheDeletion() {
        val r = SiteRig()
        val a = r.addSite("Récif")
        val backup = r.state.exportJson()
        r.state.deleteSite(a.id)
        r.state.importData(BackupCodec.decode(backup), replace = false)
        assertTrue(r.state.siteDeletions.isEmpty())
    }

    @Test
    fun deletionsSurviveARestartUntilTheyAreSent() {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.state.deleteSite(a.id)
        assertEquals(listOf(a.uuid), AppState(r.storage, "fr").siteDeletions.map { it.uuid })
    }

    // --- Premier échange avec le nouveau serveur ---

    @Test
    fun theStateOfTheOldModelIsForgottenAndTheAppDisconnected() {
        val storage = MemoryStorage()
        storage.write(
            SyncStore.FILE,
            """{"server":"https://subatlas.com","deviceId":"d","account":"julien","lastAccount":"julien","cursor":"42",
              "dives":{"u":{"serverClientUpdatedAt":"x"}},"sites":{"s":{"locked":true}},"observations":{"o":"x"}}""",
        )
        val store = SyncStore(storage)
        assertTrue(store.wasReset)
        assertEquals("" to "", store.state.cursor to store.state.account)
        assertTrue(store.state.sites.isEmpty() && store.state.reconnectNeeded)
        assertEquals(setOf("u"), store.state.dives.keys, "les plongées restent connues")
        assertEquals("julien", store.state.lastAccount)
        val again = SyncStore(storage)
        assertFalse(again.wasReset)
        assertFalse(SyncStore(MemoryStorage()).wasReset)
    }

    @Test
    fun aSiteTheServerKeptFromBeforeIsJoinedWithoutLosingNotes() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif") { copy(notes = "mes notes privées") }
        val dive = r.addDive(a)
        // Le serveur l'avait reçu de l'ancienne appli, sans les notes, et daté après la dernière modification d'ici.
        r.site.addSite(a.uuid, "Récif", notes = "ancienne description", shared = true, cua = MUCH_LATER)
        r.run()
        val expected = "mes notes privées\nancienne description"
        assertEquals(expected, r.state.site(a.id)!!.notes)
        assertEquals(expected, r.site.site(a.uuid).str("notes"))
        assertEquals(1, r.state.sites.size)
        assertEquals(a.uuid, r.remoteDiveSite(dive))
        r.assertSettled()
    }

    @Test
    fun anIdenticalSiteAlreadyOnTheServerIsNotSentAgain() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.run()
        r.store.update { it.copy(sites = emptyMap(), cursor = "") }
        val plan = r.plan()
        assertTrue(plan.sitesToSend.isEmpty() && plan.incomingSites.isEmpty())
        r.assertSettled()
    }

    @Test
    fun anOwnDeletionEchoedByTheServerStaysQuiet() = runTest {
        val r = SiteRig()
        val a = r.addSite("Récif")
        r.run()
        r.state.deleteSite(a.id)
        r.run()
        assertTrue(r.plan().incomingSites.isEmpty())
        r.assertSettled()
    }
}
