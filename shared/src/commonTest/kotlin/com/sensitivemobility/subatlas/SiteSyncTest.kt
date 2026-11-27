package com.sensitivemobility.subatlas

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class SiteRig(val site: FakeSite = FakeSite()) {
    val storage = MemoryStorage()
    val state = AppState(storage, "fr")
    val store = SyncStore(storage)

    private fun engine() = SyncEngine(state, store, ApiClient(site, "https://site.test", store.deviceId(), { "tok" }, sleep = {}), french = true)

    suspend fun plan() = engine().prepare()

    suspend fun run(decisions: SyncDecisions = SyncDecisions()): Pair<SyncPlan, SyncReport> {
        val e = engine()
        val plan = e.prepare()
        return plan to e.execute(plan, decisions)
    }

    fun addSite(name: String = "Tobia Arba", position: PositionOrigin? = typed(), notes: String = "", description: String = ""): Long {
        val id = state.newId()
        state.saveSite(DiveSite(id = id, name = name, country = "France", notes = notes, description = description).withPosition(position))
        return id
    }

    fun addDive(siteId: Long, date: String = "2026-11-01"): Long {
        val id = state.newId()
        state.saveDive(Dive(id = id, siteId = siteId, date = date, startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0))
        return id
    }

    fun mutations(entity: String): List<JsonObject> = site.pushes.flatMap { (it["mutations"] as JsonArray).map { m -> m as JsonObject } }
        .filter { it.str("entity") == entity }

    /** Un site et sa plongée, déjà connus du serveur. */
    suspend fun synced(name: String = "Tobia Arba"): Pair<Long, Long> {
        val siteId = addSite(name, notes = "mes notes")
        val diveId = addDive(siteId)
        run()
        return siteId to diveId
    }
}

private fun typed(lat: Double = 43.0, lon: Double = 5.0) = PositionOrigin(lat, lon, PositionMethod.MANUAL)

/** Une réponse de `/sites/refresh`. */
private fun row(uuid: String, name: String, confidence: String, lat: Double = 43.001, lon: Double = 5.0, revision: Int = 2, parent: String? = null) =
    buildJsonObject {
        put("uuid", uuid); put("revision", revision); put("status", "approved"); put("name", name); put("confidence", confidence)
        put("center", buildJsonObject { put("latitude", lat); put("longitude", lon) })
        parent?.let { put("parent_uuid", it) }
    }

private fun merged(uuid: String, into: String, name: String) = buildJsonObject {
    put("uuid", uuid); put("revision", 5); put("status", "merged"); put("merged_into_uuid", into); put("name", "ancien")
    put("merged_into", JsonObject(row(into, name, "confirmed", revision = 7) + ("country_code" to JsonPrimitive("FR"))))
}

/** Les positions envoyées au serveur et ce qui en redescend. */
class SiteSyncTest {
    // --- Historique ---

    @Test
    fun eachPositionIGiveIsRememberedAndCorrectsTheOnesBefore() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Panorama").withPosition(typed()))
        val first = state.observations.single()
        state.saveSite(state.site(1)!!.copy(maxDepthMeters = 20))
        assertEquals(1, state.observations.size, "la fiche change, pas la position")
        state.saveSite(state.site(1)!!.withPosition(typed(43.1)))
        assertEquals(listOf(first.uuid), state.observations.last().replaces)
        state.saveSite(state.site(1)!!.withPosition(null))
        assertTrue(state.observations.all { it.retracted })
    }

    @Test
    fun aReceivedOrOldPositionIsNotMine() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Reçu").withPosition(PositionOrigin(1.0, 2.0, PositionMethod.RECEIVED)))
        state.saveSite(DiveSite(2, "Ancien", latitude = 1.0, longitude = 2.0))
        assertTrue(state.observations.isEmpty())
    }

    @Test
    fun restoringABackupThenSyncingSendsNothingNew() = runTest {
        val r = SiteRig()
        r.synced()
        val backup = r.state.exportJson()
        val uuids = r.state.observations.map { it.uuid }
        r.state.importData(BackupCodec.decode(backup), replace = true)
        assertEquals(uuids, r.state.observations.map { it.uuid })
        assertTrue(r.plan().isEmpty)
    }

    // --- Montée ---

    @Test
    fun aNewSiteTakesItsPositionsWithItAndItsPublicDescription() = runTest {
        val r = SiteRig()
        val fix = PositionOrigin(43.0, 5.0, PositionMethod.DEVICE_GPS, accuracyMeters = 8.0, capturedAt = "2026-11-01T08:40:00+01:00")
        r.addDive(r.addSite(position = fix, notes = "secret", description = "Tombant"))
        r.run()
        val data = r.mutations("sites").single()["data"] as JsonObject
        assertEquals("Tombant", data.str("description"))
        assertFalse("latitude" in data)
        assertFalse("secret" in r.site.pushes.toString())
        val sent = (data["observations"] as JsonArray).single() as JsonObject
        assertEquals("device_gps", sent.str("method"))
        assertEquals("before", sent.str("dive_timing"))
        assertEquals(20.0, sent.dbl("dive_gap_min"))
        assertEquals("Tobia Arba", sent.str("site_name"))
        assertTrue(r.mutations("observations").isEmpty(), "déjà partie avec le site")
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aLaterPositionGoesAloneAsACorrectionEvenForALockedSite() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced()
        val uuid = r.state.site(siteId)!!.uuid
        r.store.update { st -> st.copy(sites = st.sites + (uuid to st.sites.getValue(uuid).copy(locked = true))) }
        r.state.saveSite(r.state.site(siteId)!!.withPosition(typed(43.2)))
        val (plan, report) = r.run()
        assertEquals(1, plan.positionsToSend)
        assertEquals(1, report.sentPositions)
        val data = r.mutations("observations").single()["data"] as JsonObject
        assertEquals(uuid, data.str("site_uuid"))
        assertEquals("true", data.str("correction"))
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aDiveThatArrivesLaterSendsTheMomentAgain() = runTest {
        val r = SiteRig()
        val fix = PositionOrigin(43.0, 5.0, PositionMethod.DEVICE_GPS, accuracyMeters = 8.0, capturedAt = "2026-11-08T08:30:00+01:00")
        val siteId = r.addSite(position = fix)
        r.addDive(siteId, date = "2026-11-01")
        r.run()
        r.addDive(siteId, date = "2026-11-08")
        r.run()
        val data = r.mutations("observations").single()["data"] as JsonObject
        assertEquals("before", data.str("dive_timing"))
        assertFalse("correction" in data, "la correction ne se dit qu'une fois")
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aRemovedPositionIsWithdrawn() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced()
        r.state.saveSite(r.state.site(siteId)!!.withPosition(null))
        r.run()
        assertEquals("delete", r.mutations("observations").single().str("op"))
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun anErasedPositionDoesNotComeBackFromTheServer() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced()
        val uuid = r.state.site(siteId)!!.uuid
        r.state.saveSite(r.state.site(siteId)!!.withPosition(null))
        // Le serveur n'a pas encore le retrait : il annonce toujours ma position, encore « à confirmer ».
        r.site.refreshRows[uuid] = row(uuid, "Tobia Arba", "to_confirm", lat = 43.0)
        r.run()
        assertNull(r.state.site(siteId)!!.latitude)
        assertEquals("delete", r.mutations("observations").single().str("op"))
    }

    @Test
    fun anOlderWebsiteKeepsThePositionsWaiting() = runTest {
        val r = SiteRig()
        r.site.oldServer = true
        r.addDive(r.addSite())
        val (_, report) = r.run()
        assertTrue(report.finished && report.positionsRefused)
        assertEquals(1, report.sentDives)
        r.site.oldServer = false
        r.run()
        assertEquals(1, r.site.observations.size)
        assertTrue(r.plan().isEmpty)
    }

    // --- Descente ---

    @Test
    fun aConfirmedNameAndPositionAreOfferedThenApplied() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced()
        val uuid = r.state.site(siteId)!!.uuid
        r.site.refreshRows[uuid] = row(uuid, "Tobia Arbaa", "confirmed")
        val plan = r.plan()
        assertEquals(setOf(SiteChangeKind.RENAME, SiteChangeKind.POSITION), plan.siteChanges.map { it.kind }.toSet())
        assertEquals("Tobia Arba", r.state.site(siteId)!!.name, "aperçu : rien n'est modifié")
        r.run()
        val site = r.state.site(siteId)!!
        assertEquals("Tobia Arbaa", site.name)
        assertEquals(listOf("Tobia Arba"), site.otherNames)
        assertEquals("mes notes", site.notes)
        assertEquals(43.001, site.latitude)
        assertEquals(PositionMethod.RECEIVED, site.positionNow()?.method)
        assertEquals(43.0, r.state.observations.single().latitude, "ma position reste dans l'historique")
        assertTrue(r.plan().isEmpty, "reçu : rien ne repart")
        assertEquals(site.id, r.state.similarSiteFor("Tobia Arba", "France", null, null)?.id)
    }

    @Test
    fun anUnconfirmedNameIsNotImposedAndARefusalIsRemembered() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced()
        val uuid = r.state.site(siteId)!!.uuid
        r.site.refreshRows[uuid] = row(uuid, "Autre nom", "probable")
        val plan = r.plan()
        assertEquals(listOf(SiteChangeKind.POSITION), plan.siteChanges.map { it.kind })
        r.run(SyncDecisions(declinedChanges = setOf(plan.siteChanges.single().id)))
        val site = r.state.site(siteId)!!
        assertEquals("Tobia Arba", site.name)
        assertEquals(43.0, site.latitude)
        assertEquals(listOf("Autre nom"), site.otherNames)
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aSectorIsNamedAfterItsParent() = runTest {
        val r = SiteRig()
        val (siteId, _) = r.synced("Panorama Nord")
        val uuid = r.state.site(siteId)!!.uuid
        r.site.addSite("parent", "Panorama")
        r.site.refreshRows[uuid] = row(uuid, "Panorama Nord", "to_confirm", lat = 43.0, parent = "parent")
        r.run()
        assertEquals("Panorama", r.state.site(siteId)!!.parentName)
    }

    @Test
    fun twoSitesMergedOnTheServerBecomeOneAndTheDiveFollows() = runTest {
        val r = SiteRig()
        val (siteId, diveId) = r.synced("Panorama reef")
        val old = r.state.site(siteId)!!.uuid
        r.site.addSite("b", "Panorama")
        r.site.refreshRows[old] = merged(old, "b", "Panorama")
        r.site.moveDive(r.state.dive(diveId)!!.uuid, "b")
        val plan = r.plan()
        assertEquals(SiteChangeKind.MERGE, plan.siteChanges.single().kind)
        assertEquals(1, plan.incomingUpdate.size, "la plongée change de site sans nouvelle date")
        r.run()
        val site = r.state.sites.single()
        assertEquals("b" to "Panorama", site.uuid to site.name)
        assertEquals("mes notes", site.notes)
        assertTrue("Panorama reef" in site.otherNames)
        assertEquals(site.id, r.state.dive(diveId)!!.siteId)
        assertTrue(r.site.patches.isEmpty())
        assertTrue(r.plan().siteChanges.isEmpty())
    }

    @Test
    fun aMergeWithASiteAlreadyHereKeepsOneSite() = runTest {
        val r = SiteRig()
        val a = r.addSite("Panorama")
        val b = r.addSite("Panorama reef", position = typed(43.001), notes = "courant")
        r.addDive(a)
        val diveB = r.addDive(b, date = "2026-11-02")
        r.run()
        val keptUuid = r.state.site(a)!!.uuid
        val gone = r.state.site(b)!!.uuid
        r.site.refreshRows[gone] = merged(gone, keptUuid, "Panorama")
        r.site.moveDive(r.state.dive(diveB)!!.uuid, keptUuid)
        r.run()
        assertEquals(a, r.state.sites.single().id)
        assertEquals("courant", r.state.sites.single().notes)
        assertEquals(a, r.state.dive(diveB)!!.siteId)
        assertEquals(2, r.state.observations.count { it.siteId == a })
        r.run()
        assertTrue(r.site.patches.isEmpty())
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aRefusedMergeKeepsBothSidesAndIsNotAskedAgain() = runTest {
        val r = SiteRig()
        val (siteId, diveId) = r.synced("Panorama reef")
        val old = r.state.site(siteId)!!.uuid
        r.site.addSite("b", "Panorama")
        r.site.refreshRows[old] = merged(old, "b", "Panorama")
        r.site.moveDive(r.state.dive(diveId)!!.uuid, "b")
        val plan = r.plan()
        r.run(SyncDecisions(declinedChanges = setOf(plan.siteChanges.single().id)))
        assertEquals("Panorama reef", r.state.site(r.state.dive(diveId)!!.siteId)?.name)
        // Même redemandé par le serveur, le regroupement n'est plus proposé.
        r.site.refreshRows[old] = JsonObject(merged(old, "b", "Panorama") + ("revision" to JsonPrimitive(9)))
        val again = r.plan()
        assertTrue(again.siteChanges.isEmpty())
        assertTrue(again.incomingUpdate.isEmpty())
        assertEquals(old, r.state.site(siteId)!!.uuid)
        assertNull(r.state.siteByUuid("b"))
    }
}
