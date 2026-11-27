package com.sensitivemobility.subatlas

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Un cas de `tests/fixtures/geolocalisation/moment.json` (contrat de géolocalisation, version 1.5) : à reporter ici s'il change. */
private class MomentCase(
    val id: String, val date: String, val start: String?, val end: String?, val profileSeconds: Int?, val capturedAt: String,
    val timing: DiveTiming, val gap: Int?,
)

private val MOMENT_CASES = listOf(
    MomentCase("avant-20", "2026-07-14", "09:00", "09:50", null, "2026-07-14T08:40:00+03:00", DiveTiming.BEFORE, 20),
    MomentCase("avant-30", "2026-07-14", "09:00", "09:50", null, "2026-07-14T08:30:00+03:00", DiveTiming.BEFORE, 30),
    MomentCase("avant-31", "2026-07-14", "09:00", "09:50", null, "2026-07-14T08:29:00+03:00", DiveTiming.BEFORE, 31),
    MomentCase("avant-90-hors-fenetre", "2026-07-14", "09:00", "09:50", null, "2026-07-14T07:30:00+03:00", DiveTiming.BEFORE, 90),
    MomentCase("avant-secondes-tronquees", "2026-07-14", "09:00", "09:50", null, "2026-07-14T08:59:59+03:00", DiveTiming.BEFORE, 1),
    MomentCase("au-debut", "2026-07-14", "09:00", "09:50", null, "2026-07-14T09:00:45+03:00", DiveTiming.BEFORE, 0),
    MomentCase("pendant", "2026-07-14", "09:00", "09:50", null, "2026-07-14T09:25:00+03:00", DiveTiming.DURING, 0),
    MomentCase("a-la-fin", "2026-07-14", "09:00", "09:50", null, "2026-07-14T09:50:30+03:00", DiveTiming.AFTER, 0),
    MomentCase("apres-45", "2026-07-14", "09:00", "09:50", null, "2026-07-14T10:35:00+03:00", DiveTiming.AFTER, 45),
    MomentCase("fin-de-la-courbe", "2026-07-14", "09:00", null, 2999, "2026-07-14T09:59:00+03:00", DiveTiming.AFTER, 10),
    MomentCase("heure-de-fin-prioritaire", "2026-07-14", "09:00", "09:30", 3600, "2026-07-14T09:40:00+03:00", DiveTiming.AFTER, 10),
    MomentCase("sans-fin-ni-courbe", "2026-07-14", "09:00", null, null, "2026-07-14T09:25:00+03:00", DiveTiming.AFTER, 25),
    MomentCase("sans-fin-ni-courbe-a-l-heure", "2026-07-14", "09:00", null, null, "2026-07-14T09:00:00+03:00", DiveTiming.BEFORE, 0),
    MomentCase("courbe-vide-ignoree", "2026-07-14", "09:00", null, 0, "2026-07-14T09:05:00+03:00", DiveTiming.AFTER, 5),
    MomentCase("minuit-fin-le-lendemain", "2026-07-14", "23:40", "00:20", null, "2026-07-15T00:30:00+02:00", DiveTiming.AFTER, 10),
    MomentCase("minuit-pendant", "2026-07-14", "23:40", "00:20", null, "2026-07-15T00:05:00+02:00", DiveTiming.DURING, 0),
    MomentCase("minuit-capture-la-veille", "2026-07-14", "00:10", "00:55", null, "2026-07-13T23:50:00+02:00", DiveTiming.BEFORE, 20),
    MomentCase("minuit-par-la-courbe", "2026-07-14", "23:50", null, 1800, "2026-07-15T00:40:00+02:00", DiveTiming.AFTER, 20),
    MomentCase("autre-decalage-heure-locale-du-telephone", "2026-07-14", "09:00", "09:50", null, "2026-07-14T07:40:00+02:00", DiveTiming.BEFORE, 80),
    MomentCase("decalage-negatif", "2026-01-05", "14:00", "14:45", null, "2026-01-05T13:50:00-05:00", DiveTiming.BEFORE, 10),
    MomentCase("12-heures-borne", "2026-07-14", "20:00", "20:40", null, "2026-07-14T08:00:00+03:00", DiveTiming.BEFORE, 720),
    MomentCase("plus-de-12-heures", "2026-07-14", "20:00", "20:40", null, "2026-07-14T07:59:00+03:00", DiveTiming.NONE, null),
    MomentCase("autre-jour", "2026-07-14", "09:00", "09:50", null, "2026-07-16T09:10:00+03:00", DiveTiming.NONE, null),
    MomentCase("sans-heure-de-debut", "2026-07-14", null, null, 2400, "2026-07-14T09:00:00+03:00", DiveTiming.NONE, null),
)

/** Un bon relevé, 20 minutes avant la plongée de [dive]. */
private fun fix(
    accuracy: Double? = 12.0, speed: Double? = 0.4, mock: Boolean = false, at: String = "2026-07-14T08:40:00+03:00",
    method: PositionMethod = PositionMethod.DEVICE_GPS,
) = PositionOrigin(27.8, 33.9, method, accuracy, speed, mock, capturedAt = at)

private val dive = Dive(id = 1, siteId = 7, date = "2026-07-14", startTime = "09:00", endTime = "09:50")

private fun site(position: PositionOrigin?) = DiveSite(id = 7, name = "Panorama").withPosition(position)

class PositionTest {
    @Test
    fun momentFollowsTheSharedContractCases() {
        for (c in MOMENT_CASES) {
            assertEquals(DiveMoment(c.timing, c.gap), diveMoment(c.date, c.start, c.end, c.profileSeconds, c.capturedAt), c.id)
        }
    }

    @Test
    fun anUnreadableCaptureTimeLinksToNoDive() {
        assertEquals(DiveTiming.NONE, diveMoment("2026-07-14", "09:00", null, null, "").timing)
    }

    @Test
    fun windowIsSixtyMinutesOnEachSideAndExcludesTheDiveItself() {
        fun inWindow(at: String) = diveMoment("2026-07-14", "09:00", "09:50", null, at).inWindow
        assertTrue(inWindow("2026-07-14T08:00:00+03:00"))
        assertFalse(inWindow("2026-07-14T07:59:00+03:00"))
        assertTrue(inWindow("2026-07-14T10:50:00+03:00"))
        assertFalse(inWindow("2026-07-14T10:51:00+03:00"))
        assertFalse(inWindow("2026-07-14T09:25:00+03:00"), "pendant la plongée")
    }

    @Test
    fun onlyAGoodFixTakenAtDiveTimeIsReliable() {
        assertTrue(fix().isReliableFor(dive))
        assertTrue(fix(accuracy = 100.0, speed = 2.5).isReliableFor(dive), "bornes comprises")
        assertTrue(fix(speed = null).isReliableFor(dive), "vitesse inconnue admise")
        assertFalse(fix(accuracy = 101.0).isReliableFor(dive))
        assertFalse(fix(accuracy = null).isReliableFor(dive), "précision inconnue refusée")
        assertFalse(fix(speed = 2.6).isReliableFor(dive))
        assertFalse(fix(mock = true).isReliableFor(dive))
        assertFalse(fix(method = PositionMethod.NETWORK).isReliableFor(dive))
        assertFalse(fix(at = "2026-07-14T12:00:00+03:00").isReliableFor(dive), "à l'hôtel, deux heures après")
        assertFalse(fix().isReliableFor(dive.copy(startTime = null)))
        assertFalse(fix(method = PositionMethod.MANUAL).isReliableFor(dive))
    }

    @Test
    fun firstProposalCarriesOldImportedAndTypedPositions() {
        for (method in listOf(PositionMethod.LEGACY, PositionMethod.FILE_IMPORT, PositionMethod.MANUAL)) {
            val position = fix(method = method, accuracy = null)
            assertEquals(position, sendablePosition(site(position), emptyList(), firstProposal = true), method.name)
        }
        for (method in listOf(PositionMethod.RECEIVED, PositionMethod.GEOCODER)) {
            assertNull(sendablePosition(site(fix(method = method)), listOf(dive), firstProposal = true), method.name)
        }
        assertNull(sendablePosition(site(fix(mock = true)), listOf(dive), firstProposal = true), "une position simulée ne part jamais")
        // Une position d'avant la provenance est ancienne.
        val old = DiveSite(id = 7, name = "Panorama", latitude = 1.0, longitude = 2.0)
        assertEquals(PositionMethod.LEGACY, sendablePosition(old, emptyList(), firstProposal = true)?.method)
        assertNull(sendablePosition(old, listOf(dive), firstProposal = false))
    }

    @Test
    fun afterwardsOnlyTypedCoordinatesOrAReliableFixAreSent() {
        val typed = fix(method = PositionMethod.MANUAL, accuracy = null, at = "")
        assertEquals(typed, sendablePosition(site(typed), emptyList(), firstProposal = false))
        assertEquals(fix(), sendablePosition(site(fix()), listOf(dive), firstProposal = false))
        assertNull(sendablePosition(site(fix()), emptyList(), firstProposal = false), "aucune plongée sur ce site")
        assertNull(sendablePosition(site(fix()), listOf(dive.copy(siteId = 8)), firstProposal = false), "plongée d'un autre site")
        for (method in listOf(PositionMethod.LEGACY, PositionMethod.FILE_IMPORT, PositionMethod.RECEIVED, PositionMethod.GEOCODER)) {
            assertNull(sendablePosition(site(fix(method = method)), listOf(dive), firstProposal = false), method.name)
        }
    }

    @Test
    fun aGpsFixIsCheckedFromTheFirstProposal() {
        val atHotel = fix(at = "2026-07-14T19:00:00+03:00")
        assertNull(sendablePosition(site(atHotel), listOf(dive), firstProposal = true))
        assertNull(sendablePosition(site(fix()), emptyList(), firstProposal = true))
        assertNull(sendablePosition(site(fix(accuracy = 300.0)), listOf(dive), firstProposal = true))
        assertEquals(fix(), sendablePosition(site(fix()), listOf(dive), firstProposal = true))
    }

    @Test
    fun aNetworkPositionGoesOnlyWithTheFirstProposalAtDiveTime() {
        val network = fix(method = PositionMethod.NETWORK, accuracy = 800.0)
        assertEquals(network, sendablePosition(site(network), listOf(dive), firstProposal = true))
        assertNull(sendablePosition(site(network), listOf(dive), firstProposal = false))
        assertNull(sendablePosition(site(fix(method = PositionMethod.NETWORK, at = "2026-07-14T19:00:00+03:00")), listOf(dive), firstProposal = true))
        // Enregistrée par la version précédente comme un relevé GPS « tiré du réseau ».
        val before = fix().copy(network = true)
        assertEquals(PositionMethod.NETWORK, site(before).positionNow()?.method)
    }

    @Test
    fun provenanceNeverOutlivesItsCoordinates() {
        val moved = site(fix()).copy(latitude = 10.0)
        assertEquals(PositionMethod.LEGACY, moved.positionNow()?.method)
    }

    @Test
    fun editingASiteKeepsOrChangesTheProvenance() {
        val existing = site(fix(method = PositionMethod.RECEIVED))
        assertEquals(PositionMethod.RECEIVED, editedPosition(existing, null, 27.8, 33.9).method, "coordonnées inchangées")
        assertEquals(PositionMethod.MANUAL, editedPosition(existing, null, 27.81, 33.9).method)
        val searched = PositionOrigin(28.0, 34.0, PositionMethod.GEOCODER)
        assertEquals(PositionMethod.GEOCODER, editedPosition(existing, searched, 28.0, 34.0).method)
        assertEquals(PositionMethod.MANUAL, editedPosition(existing, searched, 28.001, 34.0).method, "résultat retouché à la main")
        assertEquals(PositionMethod.DEVICE_GPS, editedPosition(null, fix(), 27.8, 33.9).method)
    }

    @Test
    fun capturedPositionCarriesTheLocalTimeAndOffset() {
        val instant = Instant.parse("2026-07-14T05:41:12Z")
        assertEquals("2026-07-14T08:41:12+03:00", isoWithOffset(instant, TimeZone.of("UTC+03:00")))
        assertEquals("2026-07-14T00:11:12-05:30", isoWithOffset(instant, TimeZone.of("UTC-05:30")))
        assertEquals("2026-07-14T05:41:12+00:00", isoWithOffset(instant, TimeZone.UTC))
        val result = LocationResult.Success(27.8, 33.9, accuracyMeters = 8.0, speedMps = 0.0, timeMillis = instant.toEpochMilliseconds(), network = true)
        val origin = result.toOrigin(TimeZone.of("UTC+03:00"))
        assertEquals(PositionOrigin(27.8, 33.9, PositionMethod.NETWORK, 8.0, 0.0, capturedAt = "2026-07-14T08:41:12+03:00"), origin)
    }
}
