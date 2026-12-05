package com.sensitivemobility.sensidive

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Les sites tels que la version précédente les enregistrait : provenance détaillée, description, autres noms, secteur. */
private const val OLD_SITES = """[
  {"id":1,"name":"Nord","country":"Égypte","latitude":27.8,"longitude":33.9,"notes":"mes notes","uuid":"u1","updatedAt":"2026-01-01T00:00:00Z",
   "description":"Tombant à 20 m","positionOrigin":{"latitude":27.8,"longitude":33.9,"method":"DEVICE_GPS","accuracyMeters":8.0},
   "otherNames":["North","Nord"],"parentUuid":"p","parentName":"Panorama","confidence":"probable"},
  {"id":2,"name":"Panorama Sud","parentName":"panorama","latitude":27.0,"longitude":34.0,"uuid":"u2","updatedAt":"2026-01-01T00:00:00Z",
   "positionOrigin":{"latitude":27.0,"longitude":34.0,"method":"COMPUTER_GPS"},"notes":"déjà là : courant","description":"courant"},
  {"id":3,"name":"Réseau","latitude":1.0,"longitude":2.0,"uuid":"u3","updatedAt":"2026-01-01T00:00:00Z",
   "positionOrigin":{"latitude":1.0,"longitude":2.0,"method":"DEVICE_GPS","network":true}},
  {"id":4,"name":"Déplacé","latitude":5.0,"longitude":2.0,"uuid":"u4","updatedAt":"2026-01-01T00:00:00Z",
   "positionOrigin":{"latitude":1.0,"longitude":2.0,"method":"DEVICE_GPS"}},
  {"id":5,"name":"Ancien","latitude":3.0,"longitude":4.0,"uuid":"u5","updatedAt":"2026-01-01T00:00:00Z"},
  {"id":6,"name":"Sans position","uuid":"u6","updatedAt":"2026-01-01T00:00:00Z","description":"à préciser"}
]"""

private const val OLD_DIVES = """[{"id":10,"siteId":1,"date":"2026-11-01","notes":"n","uuid":"d1","updatedAt":"2026-01-01T00:00:00Z"}]"""

private fun imported(
    key: String, siteName: String = "", country: String = "", siteNotes: String = "", latitude: Double? = null, longitude: Double? = null,
    date: String = "2026-11-01",
) = ImportedDive(
    key = key, modified = "", date = date, startTime = "09:00", endTime = "09:40", durationSeconds = 2400, siteName = siteName,
    country = country, siteNotes = siteNotes, latitude = latitude, longitude = longitude, maxDepth = 20.0, avgDepth = null, waterTempC = null,
    tanks = emptyList(), weightKg = null, suitType = null, notes = "", buddy = "", visibilityMeters = null, computer = "", profile = null,
    fromDivelogs = true,
)

private fun AppState.import(vararg dives: ImportedDive) = applyImport(planImport(dives.toList()))

/** Aucune plongée ne désigne un site disparu. */
private fun AppState.assertNoDanglingDive() = assertTrue(dives.all { it.siteId == 0L || site(it.siteId) != null })

class MemberSitesTest {
    // --- Reprise des données d'avant ---

    private fun checkMigrated(sites: List<DiveSite>) {
        assertEquals(6, sites.size)
        val byId = sites.associateBy { it.id }
        val north = byId.getValue(1)
        assertEquals("Panorama Nord", north.name, "le secteur prend le nom de son site")
        assertEquals("mes notes\nTombant à 20 m\nAutre nom : North\nAutre nom : Nord", north.notes)
        assertEquals(PositionSource.GPS, north.positionSource)
        assertEquals("Panorama Sud", byId.getValue(2).name, "le nom contient déjà celui du site")
        assertEquals("déjà là : courant", byId.getValue(2).notes, "texte déjà présent : pas répété")
        assertEquals(PositionSource.GPS, byId.getValue(2).positionSource)
        assertEquals(PositionSource.MANUAL, byId.getValue(3).positionSource, "réseau mobile")
        assertEquals(PositionSource.MANUAL, byId.getValue(4).positionSource, "provenance d'autres coordonnées")
        assertEquals(PositionSource.MANUAL, byId.getValue(5).positionSource, "sans provenance")
        assertNull(byId.getValue(6).positionSource)
        assertEquals("à préciser", byId.getValue(6).notes)
        assertTrue(sites.all { it.isShared && it.region == "" })
        assertEquals((1..6).map { "u$it" }, sites.sortedBy { it.id }.map { it.uuid })
    }

    @Test
    fun thePhonesSitesAreMigratedOnceAndTheOldListIsKept() {
        val storage = MemoryStorage().apply {
            write("sites.json", OLD_SITES)
            write("dives.json", OLD_DIVES)
            write("positions.json", "[]")
        }
        val state = AppState(storage, "fr")
        checkMigrated(state.sites.toList())
        assertEquals(1L, state.dives.single().siteId)
        assertNull(storage.read("positions.json"))
        assertEquals(OLD_SITES, storage.read("sites-avant-reprise.json"))
        // Au lancement suivant, plus rien ne change : ni les sites, ni la copie d'avant.
        val saved = storage.read("sites.json")!!
        assertFalse("positionOrigin" in saved || "description" in saved)
        checkMigrated(AppState(storage, "fr").sites.toList())
        assertEquals(saved, storage.read("sites.json"))
        assertEquals(OLD_SITES, storage.read("sites-avant-reprise.json"))
    }

    @Test
    fun anUnreadableSiteIsNeverOverwritten() {
        val broken = """[{"id":1,"name":"Bon","description":"d"},{"name":"sans identifiant"}]"""
        val storage = MemoryStorage().apply { write("sites.json", broken); write("positions.json", "[]") }
        val state = AppState(storage, "fr")
        assertEquals(listOf("Bon"), state.sites.map { it.name })
        assertEquals(broken, storage.read("sites-avant-reprise.json"))
        assertNotNull(storage.read("positions.json"), "la reprise n'a pas réussi")
    }

    @Test
    fun anOldBackupStillImportsWithoutLosingText() {
        val backup = """{"format":"subatlas-backup","version":1,"sites":$OLD_SITES,"dives":$OLD_DIVES,"observations":[{"uuid":"o","siteId":1}]}"""
        val data = BackupCodec.decode(backup)
        assertEquals(0, data.skipped)
        checkMigrated(data.sites)
        val state = AppState(MemoryStorage(), "fr")
        state.importData(data, replace = true)
        checkMigrated(state.sites.toList())
        assertEquals(1, state.dives.size)
        val exported = state.exportJson()
        assertTrue("\"version\": 2" in exported)
        assertFalse("observations" in exported)
        checkMigrated(BackupCodec.decode(exported).sites)
    }

    // --- Imports de fichiers : « identique » ---

    @Test
    fun importingTheSameFileTwiceCreatesNoSecondSite() {
        val state = AppState(MemoryStorage(), "fr")
        val dive = imported("a", "Tobia Arbaa", "Égypte", latitude = 26.7, longitude = 33.9)
        state.import(dive)
        state.import(dive, imported("b", "  tobia   ARBAA ", "Egypt", latitude = 26.7000001, longitude = 33.9, date = "2026-11-02"))
        assertEquals(1, state.sites.size)
        val site = state.sites.single()
        assertEquals(PositionSource.MANUAL, site.positionSource, "position lue dans un fichier")
        assertTrue(site.isShared)
        assertEquals(2, state.dives.count { it.siteId == site.id })
    }

    @Test
    fun anyDifferenceMakesAnotherSite() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Épave", country = "France", latitude = 43.0, longitude = 5.0))
        val before = state.site(1)!!
        state.import(
            imported("accent", "Epave", "France", latitude = 43.0, longitude = 5.0, date = "2026-01-01"),
            imported("pays", "Épave", "Italie", latitude = 43.0, longitude = 5.0, date = "2026-01-02"),
            imported("sans pays", "Épave", latitude = 43.0, longitude = 5.0, date = "2026-01-03"),
            imported("position", "Épave", "France", latitude = 43.00001, longitude = 5.0, date = "2026-01-04"),
            imported("sans position", "Épave", "France", date = "2026-01-05"),
        )
        assertEquals(6, state.sites.size)
        assertEquals(before, state.site(1), "un import ne modifie jamais un site existant")
    }

    @Test
    fun anImportNeverLocatesAnExistingSiteAndPicksTheOldestOfIdenticalOnes() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(20, "Tobia", notes = "récent"))
        state.saveSite(DiveSite(10, "Tobia", notes = "ancien"))
        state.import(imported("a", "Tobia"))
        assertEquals(10L, state.dives.single().siteId)
        state.import(imported("b", "Tobia", latitude = 1.0, longitude = 2.0, date = "2026-11-02"))
        assertEquals(3, state.sites.size)
        assertNull(state.site(10)!!.latitude)
    }

    @Test
    fun anImportWithoutSiteNameKeepsWhatTheFileSaysOfThePlace() {
        val state = AppState(MemoryStorage(), "fr")
        state.import(imported("a", country = "Égypte", siteNotes = "Safaga", latitude = 26.73, longitude = 33.93))
        assertEquals(0, state.sites.size)
        assertEquals(ImportedPlace("Égypte", "Safaga", 26.73, 33.93), state.dives.single().importedPlace)
        val restored = AppState(MemoryStorage(), "fr")
        restored.importData(BackupCodec.decode(state.exportJson()), replace = true)
        assertEquals(state.dives.single().importedPlace, restored.dives.single().importedPlace)
    }

    @Test
    fun importGivesItsSiteToADiveWithoutOne() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveDive(Dive(id = 5, siteId = 0, date = "2026-11-01", startTime = "09:00"))
        state.import(imported("a", siteName = "Tobia Arbaa"))
        assertEquals("Tobia Arbaa", state.site(state.dives.single().siteId)?.name)
    }

    // --- Fichiers de sites ---

    @Test
    fun aSitesFileHasNoNotes() {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Tobia", notes = "code du portail : 1234", region = "Mer Rouge"))
        val text = SitesExchange.encode(state.sites.toList(), "2026-11-27")
        assertFalse("1234" in text || "notes" in text)
    }

    // --- Remplacer et supprimer ---

    private fun twoSites(): AppState {
        val state = AppState(MemoryStorage(), "fr")
        state.saveSite(DiveSite(1, "Panorama", notes = "gardé", isShared = false))
        state.saveSite(
            DiveSite(2, "Panorama reef", country = "Égypte", latitude = 27.0, longitude = 34.0, maxDepthMeters = 30, type = SiteType.SEA, notes = "ancien"),
        )
        state.saveDive(Dive(id = 100, siteId = 2, date = "2026-11-01", updatedAt = "2026-01-01T00:00:00Z", uuid = "d"), touch = false)
        return state
    }

    @Test
    fun replacingMovesDivesAndNotesAndNothingElse() {
        val state = twoSites()
        val kept = state.site(1)!!
        assertEquals(1, state.replaceSite(oldId = 2, keptId = 1))
        val site = state.sites.single()
        assertEquals("gardé\nancien", site.notes)
        assertEquals(kept.copy(notes = site.notes, updatedAt = site.updatedAt), site)
        assertEquals(1L, state.dives.single().siteId)
        assertTrue(state.dives.single().updatedAt != "2026-01-01T00:00:00Z")
        state.assertNoDanglingDive()
    }

    @Test
    fun replacingByItselfOrByAMissingSiteChangesNothing() {
        val state = twoSites()
        assertEquals(0, state.replaceSite(2, 2))
        assertEquals(0, state.replaceSite(2, 99))
        assertEquals(2, state.sites.size)
        state.assertNoDanglingDive()
    }

    @Test
    fun deletingASiteLeavesItsDivesWithoutOne() {
        val state = twoSites()
        state.deleteSite(2)
        assertEquals(0L, state.dives.single().siteId)
        state.assertNoDanglingDive()
    }

    @Test
    fun deletingSitesWithoutGpsLeavesNoDanglingDive() {
        val state = twoSites()
        state.saveDive(Dive(id = 101, siteId = 1, date = "2026-11-02"))
        assertEquals(1, state.deleteSitesWithoutGps())
        assertEquals(0L, state.dive(101)!!.siteId)
        state.assertNoDanglingDive()
    }

    // --- Choisir un site ---

    @Test
    fun searchIgnoresCaseAndAccentsInAnyScript() {
        val wreck = DiveSite(1, "Épave du Dalton", country = "France")
        assertTrue(wreck.matchesSearch("epave DU dal"))
        assertTrue(wreck.matchesSearch("franc"))
        assertTrue(DiveSite(2, "Μαύρη Σπηλιά").matchesSearch("μαυρη"))
        assertFalse(wreck.matchesSearch("rubis"))
        assertTrue(wreck.matchesSearch(""))
    }

    @Test
    fun nearestSitesComeFirstAndUnlocatedOnesLast() {
        val sites = listOf(
            DiveSite(1, "Zulu", latitude = 43.0, longitude = 5.0), DiveSite(2, "Alpha"),
            DiveSite(3, "Echo", latitude = 43.5, longitude = 5.0), DiveSite(4, "Bravo"),
        )
        assertEquals(listOf(1L, 3L, 2L, 4L), sitesByDistance(sites, 43.01 to 5.0).map { it.id })
        assertEquals(listOf(2L, 4L, 3L, 1L), sitesByDistance(sites, null).map { it.id })
    }

    // --- Plongées sans site ---

    @Test
    fun uddfExportNeverPointsToAMissingSite() {
        val xml = UddfExport.encode(listOf(Dive(id = 1, siteId = 99, date = "2026-11-01")), emptyList(), "2026-11-01T00:00:00Z")
        assertFalse("site_99" in xml)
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

    private class Rig(val site: FakeSite = FakeSite()) {
        val state = AppState(MemoryStorage(), "fr")
        val store = SyncStore(MemoryStorage())

        private fun engine() = SyncEngine(state, store, ApiClient(site, "https://site.test", store.deviceId(), { "tok" }, sleep = {}), french = true)

        suspend fun plan() = engine().prepare()

        suspend fun run(): SyncReport {
            val e = engine()
            return e.execute(e.prepare(), SyncDecisions())
        }
    }

    @Test
    fun aDiveWithoutSiteGoesAndComesBack() = runTest {
        val r = Rig()
        r.state.saveDive(Dive(id = 1, siteId = 0, date = "2026-11-01", startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0))
        val report = r.run()
        assertEquals(1 to 0, report.sentDives to report.sentSites)
        assertTrue(r.plan().isEmpty)
        r.site.addDive("web", "2026-11-05T10:00:00", 12.0, null, "2026-11-05T12:00:00Z")
        r.run()
        assertEquals(0L, r.state.diveByUuid("web")!!.siteId)
        assertEquals(0, r.state.sites.size)
    }

    @Test
    fun siteRemovedOnTheWebIsRemovedFromTheDive() = runTest {
        val r = Rig()
        r.site.addSite("s1", "Tobia Arbaa")
        r.site.addDive("d1", "2026-11-02T10:00:00", 18.5, "s1", "2026-11-02T12:00:00Z")
        r.run()
        r.site.editDive("d1", "2026-11-03T08:00:00Z", "site_uuid" to JsonNull, "max_depth_m" to JsonPrimitive("18.5"))
        r.run()
        assertEquals(0L, r.state.diveByUuid("d1")!!.siteId)
    }

    @Test
    fun aSiteTheServerNeverKnewStaysOnTheDive() = runTest {
        val r = Rig()
        // Même plongée des deux côtés, sans site sur le site web : elle est rapprochée, chacun garde le sien.
        r.state.saveSite(DiveSite(7, "Tobia Arbaa"))
        r.state.saveDive(Dive(id = 1, siteId = 7, date = "2026-11-02", startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0))
        r.site.addDive("d1", "2026-11-02T09:00:00", 20.0, null, "2026-11-02T12:00:00Z")
        r.run()
        assertEquals(7L, r.state.dive(1)!!.siteId)
        r.site.editDive("d1", "2026-11-03T08:00:00Z", "max_depth_m" to JsonPrimitive("25.0"))
        r.run()
        assertEquals(25.0, r.state.dive(1)!!.maxDepthMeters)
        assertEquals(7L, r.state.dive(1)!!.siteId)
    }
}
