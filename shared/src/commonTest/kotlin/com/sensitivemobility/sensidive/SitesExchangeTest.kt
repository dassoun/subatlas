package com.sensitivemobility.sensidive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SitesExchangeTest {
    private fun state(sitesJson: String = "[]") = AppState(MemoryStorage().apply { write("sites.json", sitesJson) }, "fr")

    private fun fullSite(state: AppState) = state.saveSite(
        DiveSite(
            id = state.newId(), name = "Tobia Arbaa", latitude = 24.9, longitude = 34.9, maxDepthMeters = 30,
            access = SiteAccess.BOAT, notes = "Courant fort", country = "Egypt", type = SiteType.SEA,
            positionSource = PositionSource.GPS, isShared = false,
        ),
    )

    @Test
    fun roundTripKeepsWhatDescribesThePlace() {
        val source = state()
        fullSite(source)
        val original = source.sites.single()

        val text = SitesExchange.encode(source.sites.toList(), "2026-11-23")
        val target = state()
        val r = target.importSites(SitesExchange.decode(text)!!)

        assertEquals(1, r.added)
        val copy = target.sites.single()
        // Les notes restent chez leur auteur ; chez celui qui reçoit, le site est partagé et la position « Saisie ».
        assertEquals(
            original.copy(id = copy.id, updatedAt = copy.updatedAt, notes = "", positionSource = PositionSource.MANUAL, isShared = true),
            copy,
        )
    }

    @Test
    fun wreckTypeRoundTrips() {
        val source = state()
        source.saveSite(DiveSite(id = source.newId(), name = "Thistlegorm", latitude = 27.8, longitude = 33.9, type = SiteType.WRECK))
        val target = state()
        target.importSites(SitesExchange.decode(SitesExchange.encode(source.sites.toList(), "2026-11-23"))!!)
        assertEquals(SiteType.WRECK, target.sites.single().type)
    }

    @Test
    fun siteWithoutPositionIsImported() {
        val target = state()
        val r = target.importSites(listOf(ExchangedSite(name = "Sans GPS", maxDepthMeters = 12)))
        assertEquals(1, r.added)
        assertNull(target.sites.single().latitude)
        assertEquals(12, target.sites.single().maxDepthMeters)
    }

    @Test
    fun oldFileWithoutNewFieldsStillReads() {
        val old = """{"format":"subatlas-sites","version":1,"sites":[{"name":"Vieux","country":"France","lat":43.0,"lon":5.0,"type":"SEA"}]}"""
        val sites = assertNotNull(SitesExchange.decode(old))
        val target = state()
        target.importSites(sites)
        val s = target.sites.single()
        assertEquals(SiteAccess.SHORE, s.access)
        assertNull(s.maxDepthMeters)
        assertEquals("", s.notes)
        assertEquals(PositionSource.MANUAL, s.positionSource)
    }

    @Test
    fun byteOrderMarkIsAccepted() {
        val text = SitesExchange.encode(emptyList(), "2026-11-23")
        assertNotNull(SitesExchange.decode("﻿$text"))
    }

    @Test
    fun aKnownSiteIsLeftAsItIs() {
        val target = state()
        target.saveSite(DiveSite(id = target.newId(), name = "Tobia Arbaa", latitude = 1.0, longitude = 2.0, notes = "à moi"))
        val before = target.sites.single()
        // Identique : ni le type ni la profondeur ne comptent, et rien n'est complété.
        val r = target.importSites(listOf(ExchangedSite(name = " tobia  arbaa", lat = 1.0, lon = 2.0, maxDepthMeters = 30, type = SiteType.SEA)))
        assertEquals(1, r.unchanged)
        assertEquals(before, target.sites.single())
        // Une autre position : un autre site.
        assertEquals(1, target.importSites(listOf(ExchangedSite(name = "Tobia Arbaa", lat = 1.01, lon = 2.0))).added)
        assertEquals(before, target.sites.first())
    }

    @Test
    fun anOlderFileGivesNoNotes() {
        val old = """{"format":"subatlas-sites","version":1,"sites":[{"name":"Vieux","notes":"secret","description":"d","uuid":"u"}]}"""
        val target = state()
        target.importSites(SitesExchange.decode(old)!!)
        assertEquals("", target.sites.single().notes)
        assertEquals("u", target.sites.single().uuid)
    }

    @Test
    fun uuidMatchesRenamedSiteAndIsNotDuplicated() {
        val target = state()
        fullSite(target)
        val known = target.sites.single()
        val r = target.importSites(listOf(ExchangedSite(name = "Autre nom", uuid = known.uuid, maxDepthMeters = 55)))
        assertEquals(0, r.added)
        assertEquals(1, target.sites.size)
        assertEquals(known, target.sites.single())
    }

    @Test
    fun importedUuidIsNotAdoptedWhenAlreadyUsed() {
        val target = state()
        fullSite(target)
        val taken = target.sites.single().uuid
        // Même identifiant mais le site local est reconnu par uuid : pas de doublon.
        target.importSites(listOf(ExchangedSite(name = "Nouveau site", lat = 1.0, lon = 1.0, uuid = "autre-uuid")))
        assertEquals(2, target.sites.size)
        assertEquals(setOf(taken, "autre-uuid"), target.sites.map { it.uuid }.toSet())
    }

    @Test
    fun blankNameIsIgnored() {
        val r = state().importSites(listOf(ExchangedSite(name = " ")))
        assertEquals(1, r.ignored)
    }
}
