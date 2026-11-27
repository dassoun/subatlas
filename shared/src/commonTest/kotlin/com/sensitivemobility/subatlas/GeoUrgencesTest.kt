package com.sensitivemobility.subatlas

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Une installation de l'appli et un faux site, pour les constats de géolocalisation. */
private class GeoRig(val site: FakeSite = FakeSite()) {
    private val storage = MemoryStorage()
    val state = AppState(storage, "fr")
    val store = SyncStore(storage)

    private fun engine() = SyncEngine(state, store, ApiClient(site, "https://site.test", store.deviceId(), { "tok" }, sleep = {}), french = true)

    suspend fun plan() = engine().prepare()

    suspend fun run(): Pair<SyncPlan, SyncReport> {
        val e = engine()
        val plan = e.prepare()
        return plan to e.execute(plan, SyncDecisions())
    }

    fun addSite(name: String = "Tobia Arbaa", position: PositionOrigin? = null, notes: String = ""): Long {
        val id = state.newId()
        state.saveSite(DiveSite(id = id, name = name, country = "France", notes = notes).withPosition(position))
        return id
    }

    fun addDive(siteId: Long, date: String = "2026-11-01"): Long {
        val id = state.newId()
        state.saveDive(Dive(id = id, siteId = siteId, date = date, startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0))
        return id
    }

    /** Les données de chaque site envoyé, dans l'ordre. */
    fun sentSites(): List<JsonObject> = site.pushes.flatMap { (it["mutations"] as JsonArray).map { m -> m as JsonObject } }
        .filter { it.str("entity") == "sites" }.map { it["data"] as JsonObject }

    /** Les données du premier site envoyé. */
    fun sentSite(): JsonObject = sentSites().first()
}

private fun imported(
    key: String, siteName: String = "", country: String = "", siteNotes: String = "", latitude: Double? = null, longitude: Double? = null,
) = ImportedDive(
    key = key, modified = "", date = "2026-11-01", startTime = "09:00", endTime = "09:40", durationSeconds = 2400, siteName = siteName,
    country = country, siteNotes = siteNotes, latitude = latitude, longitude = longitude, maxDepth = 20.0, avgDepth = null, waterTempC = null,
    tanks = emptyList(), weightKg = null, suitType = null, notes = "", buddy = "", visibilityMeters = null, computer = "", profile = null,
    fromDivelogs = true,
)

/** Constats du premier lot de la géolocalisation : positions, notes privées, plongées sans site. */
class GeoUrgencesTest {
    @Test
    fun importWithoutSiteNameCreatesNoSite() {
        val state = AppState(MemoryStorage(), "fr")
        state.applyImport(state.planImport(listOf(imported("divelogs:1"))))
        assertEquals(0, state.sites.size)
        assertEquals(0L, state.dives.single().siteId)
    }

    @Test
    fun privateNotesAreNeverSent() = runTest {
        val r = GeoRig()
        val id = r.state.newId()
        r.state.saveSite(DiveSite(id = id, name = "Tobia Arbaa", notes = "code du portail : 1234"))
        r.addDive(id)
        r.run()
        assertFalse("description" in r.sentSite())
        assertFalse("1234" in r.site.pushes.toString())
    }

    @Test
    fun positionReceivedInASitesFileIsNeverSent() = runTest {
        val r = GeoRig()
        r.state.importSites(listOf(ExchangedSite("Tobia Arbaa", "France", lat = 43.0, lon = 5.0)))
        r.addDive(r.state.sites.single().id)
        r.run()
        assertFalse("latitude" in r.sentSite())
        assertFalse("longitude" in r.sentSite())
    }

    @Test
    fun positionReceivedInASharedDiveIsNeverSent() = runTest {
        val r = GeoRig()
        r.state.addSharedDive(SharedDive(site = SharedSite("Tobia Arbaa", "France", lat = 43.0, lon = 5.0), date = "2026-11-01", start = "09:00"))
        r.run()
        assertFalse("latitude" in r.sentSite())
    }

    @Test
    fun uddfExportNeverPointsToAMissingSite() {
        val xml = UddfExport.encode(listOf(Dive(id = 1, siteId = 99, date = "2026-11-01")), emptyList(), "2026-11-01T00:00:00Z")
        assertFalse("site_99" in xml)
    }

    @Test
    fun siteRemovedOnTheWebIsRemovedFromTheDive() = runTest {
        val r = GeoRig()
        r.site.addSite("s1", "Tobia Arbaa")
        r.site.addDive("d1", "2026-11-02T10:00:00", 18.5, "s1", "2026-11-02T12:00:00Z")
        r.run()
        r.site.editDive("d1", "2026-11-03T08:00:00Z", "site_uuid" to JsonNull, "max_depth_m" to JsonPrimitive("18.5"))
        r.run()
        assertEquals(0L, r.state.diveByUuid("d1")!!.siteId)
    }

    @Test
    fun importGivesItsSiteToADiveWithoutOne() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveDive(Dive(id = 5, siteId = 0, date = "2026-11-01", startTime = "09:00"))
        state.applyImport(state.planImport(listOf(imported("divelogs:1", siteName = "Tobia Arbaa"))))
        assertEquals("Tobia Arbaa", state.site(state.dives.single().siteId)?.name)
    }

    // --- Envoi des positions ---

    @Test
    fun anOldPositionGoesOnlyWithTheFirstProposal() = runTest {
        val r = GeoRig()
        val id = r.addSite(position = PositionOrigin(43.0, 5.0, PositionMethod.LEGACY))
        r.addDive(id)
        r.run()
        assertEquals(43.0, r.sentSite().dbl("latitude"))

        // La position change sans devenir fiable, puis la fiche : la fiche repart, la position non.
        r.state.saveSite(r.state.site(id)!!.withPosition(PositionOrigin(44.0, 6.0, PositionMethod.LEGACY)))
        assertEquals(0, r.plan().sitesToSend.size, "une ancienne position ne rend pas le site « modifié »")
        r.state.saveSite(r.state.site(id)!!.copy(maxDepthMeters = 30))
        r.run()
        assertFalse("latitude" in r.sentSites().last())
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun typedCoordinatesAreSentOnceThenNotRepeated() = runTest {
        val r = GeoRig()
        val id = r.addSite()
        r.addDive(id)
        r.run()
        assertFalse("latitude" in r.sentSite())

        r.state.saveSite(r.state.site(id)!!.withPosition(PositionOrigin(43.5, 5.5, PositionMethod.MANUAL)))
        assertEquals(1, r.plan().sitesToSend.size)
        r.run()
        assertEquals(43.5, r.sentSites().last().dbl("latitude"))
        assertTrue(r.plan().isEmpty)
        r.state.saveSite(r.state.site(id)!!.copy(maxDepthMeters = 30))
        r.run()
        assertFalse("latitude" in r.sentSites().last(), "déjà reçue par le serveur")
    }

    @Test
    fun aGpsPositionWaitsForADiveInItsWindow() = runTest {
        val r = GeoRig()
        val id = r.addSite()
        r.addDive(id, date = "2026-11-01")
        r.run()
        // Un bon relevé pris le 8 au matin : aucune plongée de ce jour-là n'est encore dans le carnet.
        val fix = PositionOrigin(43.5, 5.5, PositionMethod.DEVICE_GPS, accuracyMeters = 8.0, capturedAt = "2026-11-08T08:30:00+01:00")
        r.state.saveSite(r.state.site(id)!!.withPosition(fix))
        assertEquals(0, r.plan().sitesToSend.size)
        // La plongée arrive après la position (import du soir) : le site part.
        r.addDive(id, date = "2026-11-08")
        r.run()
        assertEquals(43.5, r.sentSites().last().dbl("latitude"))
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun aSearchedPlaceIsNeverSent() = runTest {
        val r = GeoRig()
        val id = r.addSite(position = PositionOrigin(43.0, 5.0, PositionMethod.GEOCODER))
        r.addDive(id)
        r.run()
        assertFalse("latitude" in r.sentSite())
    }

    @Test
    fun sitesSyncedByThePreviousVersionAreNotModified() = runTest {
        val r = GeoRig()
        val id = r.addSite(position = PositionOrigin(43.0, 5.0, PositionMethod.LEGACY), notes = "mes notes")
        r.addDive(id)
        r.run()
        // L'état laissé par la version précédente : notes mémorisées comme description, aucune des nouvelles mentions.
        val uuid = r.state.site(id)!!.uuid
        r.store.update { st ->
            val entry = st.sites.getValue(uuid)
            val old = JsonObject(entry.fields + mapOf("latitude" to JsonPrimitive(43.0), "longitude" to JsonPrimitive(5.0), "description" to JsonPrimitive("mes notes")))
            st.copy(sites = st.sites + (uuid to entry.copy(fields = old, descriptionSorted = false)))
        }
        assertTrue(r.plan().isEmpty)
    }

    // --- Avertissements ---

    @Test
    fun aSiteReplacedByAFarOneIsReported() = runTest {
        val r = GeoRig()
        val id = r.addSite(position = PositionOrigin(42.5, 3.1, PositionMethod.LEGACY))
        r.addDive(id)
        r.site.addSite("far", "Tobia Arbaa", lat = 43.3, lon = 5.3)
        r.site.siteAlias[r.state.site(id)!!.uuid] = "far"
        val (_, report) = r.run()
        val far = report.farSites.single()
        assertEquals("Tobia Arbaa", far.siteName)
        assertTrue(far.meters > 150_000)
    }

    @Test
    fun theServerWarningAboutAFarPositionIsReported() = runTest {
        val r = GeoRig()
        r.site.farWarningMeters = 5230
        r.addDive(r.addSite(position = PositionOrigin(42.5, 3.1, PositionMethod.MANUAL)))
        val (_, report) = r.run()
        assertEquals(5230.0, report.farSites.single().meters)
    }

    // --- Descriptions ---

    /** Un site reçu tel que la version précédente le rangeait : la description dans les notes. */
    private suspend fun GeoRig.receivedByThePreviousVersion(mine: Boolean, notes: String): Long {
        site.addSite("s1", "Tobia Arbaa", description = "Tombant à 20 m", mine = mine)
        site.addDive("d1", "2026-11-02T10:00:00", 18.5, "s1", "2026-11-02T12:00:00Z")
        run()
        val id = state.siteByUuid("s1")!!.id
        state.saveSite(state.site(id)!!.copy(notes = notes, description = ""), touch = false)
        store.update { st -> st.copy(sites = st.sites + ("s1" to st.sites.getValue("s1").copy(descriptionSorted = false))) }
        return id
    }

    @Test
    fun aReceivedDescriptionStoredInTheNotesIsMovedOnce() = runTest {
        val r = GeoRig()
        val id = r.receivedByThePreviousVersion(mine = false, notes = "Tombant à 20 m")
        val updated = r.state.site(id)!!.updatedAt
        val plan = r.plan()
        assertEquals(1, plan.descriptionMoves.size)
        assertFalse(plan.isEmpty)
        assertEquals("Tombant à 20 m", r.state.site(id)!!.notes, "aperçu : rien n'est modifié")
        val (_, report) = r.run()
        assertEquals(1, report.descriptionsMoved)
        val site = r.state.site(id)!!
        assertEquals("" to "Tombant à 20 m", site.notes to site.description)
        assertEquals(updated, site.updatedAt)
        assertTrue(r.plan().isEmpty)
        assertTrue(r.sentSites().isEmpty())
    }

    @Test
    fun myOwnNotesStayWhereTheyAre() = runTest {
        for ((mine, notes) in listOf(true to "Tombant à 20 m", false to "à moi : courant fort")) {
            val r = GeoRig()
            val id = r.receivedByThePreviousVersion(mine, notes)
            r.run()
            assertEquals(notes to "", r.state.site(id)!!.notes to r.state.site(id)!!.description)
            val reads = r.site.log.count { it == "GET /sites/s1" }
            r.plan()
            assertEquals(reads, r.site.log.count { it == "GET /sites/s1" }, "vérifié une seule fois")
        }
    }

    // --- Plongées sans site ---

    @Test
    fun aDiveWithoutSiteGoesAndComesBack() = runTest {
        val r = GeoRig()
        val id = r.addDive(0)
        val (_, report) = r.run()
        assertEquals(1, report.sentDives)
        assertEquals(0, report.sentSites)
        assertTrue(r.plan().isEmpty)
        r.site.addDive("web", "2026-11-05T10:00:00", 12.0, null, "2026-11-05T12:00:00Z")
        r.run()
        assertEquals(0L, r.state.diveByUuid("web")!!.siteId)
        assertEquals(0, r.state.sites.size)
        assertEquals(0L, r.state.dive(id)!!.siteId)
    }

    @Test
    fun aSiteTheServerNeverKnewStaysOnTheDive() = runTest {
        val r = GeoRig()
        // Même plongée des deux côtés, sans site sur le site web : elle est rapprochée, chacun garde le sien.
        val siteId = r.addSite()
        val id = r.addDive(siteId, date = "2026-11-02")
        r.site.addDive("d1", "2026-11-02T09:00:00", 20.0, null, "2026-11-02T12:00:00Z")
        r.run()
        assertEquals(siteId, r.state.dive(id)!!.siteId)
        r.site.editDive("d1", "2026-11-03T08:00:00Z", "max_depth_m" to JsonPrimitive("25.0"))
        r.run()
        assertEquals(25.0, r.state.dive(id)!!.maxDepthMeters)
        assertEquals(siteId, r.state.dive(id)!!.siteId)
    }

    @Test
    fun anImportWithoutSiteNameKeepsWhatTheFileSaysOfThePlace() {
        val state = AppState(MemoryStorage(), "fr")
        state.applyImport(state.planImport(listOf(imported("divelogs:1", country = "Égypte", siteNotes = "Safaga", latitude = 26.73, longitude = 33.93))))
        val dive = state.dives.single()
        assertEquals(ImportedPlace("Égypte", "Safaga", 26.73, 33.93), dive.importedPlace)
        assertEquals(0, state.sites.size)
        // Elle survit à la sauvegarde, et ne part pas avec un fichier envoyé à un binôme.
        val restored = AppState(MemoryStorage(), "fr")
        restored.importData(BackupCodec.decode(state.exportJson()), replace = true)
        assertEquals(dive.importedPlace, restored.dives.single().importedPlace)
        assertNull(DiveFileCodec.decode(DiveFileCodec.encode(dive, DiveSite(1, "X")).encodeToByteArray())!!.dive.importedPlace)
    }

    @Test
    fun anImportMergedIntoADiveWithoutSiteKeepsThePlace() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveDive(Dive(id = 5, siteId = 0, date = "2026-11-01", startTime = "09:10"))
        state.applyImport(state.planImport(listOf(imported("divelogs:1", siteNotes = "Safaga"))))
        assertEquals("Safaga", state.dives.single().importedPlace?.notes)
        assertEquals(0, state.sites.size)
    }

    @Test
    fun aSiteImportedWithANameKeepsTheFilePositionAsSuch() {
        val state = AppState(MemoryStorage(), "fr")
        state.applyImport(state.planImport(listOf(imported("divelogs:1", siteName = "Tobia Arbaa", latitude = 26.7, longitude = 33.9))))
        assertEquals(PositionMethod.FILE_IMPORT, state.sites.single().positionNow()?.method)
    }

    @Test
    fun mergingTwoDivesKeepsTheOnlySite() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(7, "Tobia Arbaa"))
        state.saveDive(Dive(id = 1, siteId = 0, date = "2026-11-01", startTime = "09:00", endTime = "09:20"))
        state.saveDive(Dive(id = 2, siteId = 7, date = "2026-11-01", startTime = "09:25", endTime = "09:45"))
        state.mergeWithPrevious(2)
        assertEquals(7L, state.dives.single().siteId)
    }

    @Test
    fun mergingSitesKeepsTheProvenanceAndBothDescriptions() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Panorama", description = "Tombant"))
        state.saveSite(DiveSite(2, "Panorama reef", description = "Récif").withPosition(PositionOrigin(27.0, 34.0, PositionMethod.RECEIVED)))
        state.mergeSites(1, setOf(2))
        val site = state.sites.single()
        assertEquals(PositionMethod.RECEIVED, site.positionNow()?.method)
        assertEquals("Tombant\nRécif", site.description)
    }

    @Test
    fun aBackupFromBeforeTheProvenanceIsStillReadable() {
        val old = BackupCodec.decode("""{"format":"subatlas-backup","version":1,"sites":[{"id":1,"name":"Vieux","latitude":43.0,"longitude":5.0,"notes":"n"}],"dives":[{"id":10,"siteId":1,"date":"2026-11-01"}]}""")
        val site = old.sites.single()
        assertEquals("" to "n", site.description to site.notes)
        assertEquals(PositionMethod.LEGACY, site.positionNow()?.method)
        assertNull(old.dives!!.single().importedPlace)
    }
}
