package com.sensitivemobility.sensidive

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class MediaRig(val site: FakeSite = FakeSite(), val storage: MemoryStorage = MemoryStorage()) {
    val state = AppState(storage, "fr")
    val store = SyncStore(storage)

    fun engine() = SyncEngine(state, store, ApiClient(site, "https://site.test", store.deviceId(), { "tok" }, sleep = {}), french = true)

    suspend fun plan() = engine().prepare()

    suspend fun run(publish: Boolean = false, removePhotos: Set<String> = emptySet(), beforeSending: () -> Unit = {}): Pair<SyncPlan, SyncReport> {
        val e = engine()
        val plan = e.prepare()
        beforeSending()
        return plan to e.execute(plan, SyncDecisions(publish = publish, removePhotosFromSite = removePhotos))
    }

    fun addDive(date: String = "2026-11-01", photo: Boolean = false): Dive {
        val d = Dive(id = state.newId(), siteId = 0L, date = date, startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0)
        state.saveDive(d)
        if (photo) addPhoto(d.id)
        return state.dive(d.id)!!
    }

    fun addPhoto(diveId: Long) { state.addPhotos(diveId, listOf(PreparedPhoto(byteArrayOf(1, 2), byteArrayOf(3), 800, 600))) }

    fun seen(d: Dive) = store.state.visibility[d.uuid]
}

class SyncMediaTest {
    @Test
    fun withConsentThePhotosGoAndTheDiveIsShownPublicAndLocked() = runTest {
        val r = MediaRig()
        val d = r.addDive(photo = true)
        r.addDive("2026-11-02")
        val (plan, report) = r.run(publish = true)
        assertEquals(setOf(d.uuid), plan.publication)
        assertEquals(1, report.photosSent)
        assertEquals(listOf(d.uuid to true), r.site.photoUploads)
        assertEquals(ServerVisibility("public", "media"), r.seen(d))
        assertTrue(r.plan().isEmpty)
    }

    @Test
    fun withoutConsentThePhotosStayAndTheRestIsSentThenAskedAgain() = runTest {
        val r = MediaRig()
        val d = r.addDive(photo = true)
        val (_, report) = r.run(publish = false)
        assertEquals(1, report.sentDives)
        assertEquals(0, report.photosSent)
        assertEquals(1, report.photosKeptPrivate)
        assertTrue(report.rejected.isEmpty())
        assertTrue(r.site.photoUploads.isEmpty(), "rien n'est envoyé sans accord")
        assertEquals("private", r.site.visibility(d.uuid))
        assertEquals(1, r.state.dive(d.id)!!.photos.size)
        assertEquals(setOf(d.uuid), r.plan().publication, "reproposé")
    }

    @Test
    fun aPublicDiveGetsItsPhotosWithoutAQuestion() = runTest {
        val r = MediaRig()
        r.site.defaultVisibility = "public"
        val d = r.addDive(photo = true)
        val (plan, report) = r.run()
        assertTrue(plan.publication.isEmpty())
        assertEquals(1, report.photosSent)
        assertEquals(listOf(d.uuid to false), r.site.photoUploads)
    }

    @Test
    fun aDiveHeldByAPhotoIsNotAskedAboutAgain() = runTest {
        val r = MediaRig()
        val d = r.addDive(photo = true)
        r.run(publish = true)
        r.addPhoto(d.id)
        val (plan, report) = r.run()
        assertTrue(plan.publication.isEmpty())
        assertEquals(1, report.photosSent)
    }

    @Test
    fun aDiveRemovedByModerationGetsItsPhotosAndStaysPrivate() = runTest {
        val r = MediaRig()
        val d = r.addDive()
        r.run()
        r.site.moderate(d.uuid)
        r.addPhoto(d.id)
        val (plan, report) = r.run()
        assertTrue(plan.publication.isEmpty())
        assertEquals(1, report.photosSent)
        assertEquals(listOf(d.uuid to false), r.site.photoUploads)
        assertEquals(ServerVisibility("private", "moderation"), r.seen(d))
    }

    @Test
    fun aVisibilityChangedWithoutANewDateIsTakenAndNothingElseMoves() = runTest {
        val r = MediaRig()
        val d = r.addDive()
        r.run()
        r.site.setVisibility(d.uuid, "friends")
        val plan = r.plan()
        assertTrue(plan.isEmpty)
        assertEquals(ServerVisibility("friends"), r.seen(d), "reprise dès la lecture")
        assertTrue(r.site.patches.isEmpty())
    }

    @Test
    fun aVisibilityChangeBesideAnEditHereIsNoConflict() = runTest {
        val r = MediaRig()
        val d = r.addDive()
        r.run()
        r.site.setVisibility(d.uuid, "friends")
        r.state.saveDive(r.state.dive(d.id)!!.copy(notes = "côté appli"))
        val (plan, report) = r.run()
        assertTrue(plan.conflicts.isEmpty())
        assertEquals(1, report.sentDives)
        assertEquals("friends", r.site.visibility(d.uuid))
        assertEquals("friends", r.seen(d)?.value)
    }

    @Test
    fun removingTheLastPhotoBringsTheFormerVisibilityBack() = runTest {
        val r = MediaRig()
        val d = r.addDive(photo = true)
        r.run(publish = true)
        val photoId = r.state.dive(d.id)!!.photos.single().id
        r.state.removePhoto(d.id, photoId)
        val (_, report) = r.run(removePhotos = setOf(photoId))
        assertEquals(1, report.photosRemoved)
        assertEquals(ServerVisibility("private"), r.seen(d))
    }

    @Test
    fun aDiveMadePrivateAfterThePreviewKeepsItsPhotosUntilAskedFor() = runTest {
        val r = MediaRig()
        r.site.defaultVisibility = "public"
        val d = r.addDive()
        r.run()
        r.addPhoto(d.id)
        // Même un « oui » ne vaut que pour les plongées comptées dans la question.
        val (plan, report) = r.run(publish = true) { r.site.setVisibility(d.uuid, "private") }
        assertTrue(plan.publication.isEmpty())
        assertEquals(1, report.photosToAsk)
        assertEquals(0, report.photosSent)
        assertEquals(listOf(d.uuid to false), r.site.photoUploads)
        assertEquals("private", r.seen(d)?.value)
        assertEquals(setOf(d.uuid), r.plan().publication)
    }

    @Test
    fun aMatchedDiveIsCountedUnderTheSiteIdentifier() = runTest {
        val r = MediaRig()
        r.site.addDive("d1", "2026-11-01T09:10:00", 20.0, null, "2026-11-01T12:00:00Z")
        r.addDive(photo = true)
        val (plan, report) = r.run(publish = true)
        assertEquals(setOf("d1"), plan.publication)
        assertEquals(1, report.photosSent)
        assertEquals(listOf("d1" to true), r.site.photoUploads)
    }

    @Test
    fun theVisibilityOfDivesSyncedBeforeIsReadOnce() = runTest {
        val r = MediaRig()
        val d = r.addDive()
        r.run()
        // L'état tel qu'une version précédente le laissait.
        r.store.update { it.copy(visibility = emptyMap(), visibilityRead = false) }
        val plan = r.plan()
        assertTrue(plan.isEmpty)
        assertTrue(!plan.fullResync)
        assertEquals("private", r.seen(d)?.value)
        assertTrue(r.store.state.visibilityRead)
    }

    @Test
    fun aPhotoAddedOnTheWebsiteWithoutANewDateIsReceived() = runTest {
        val r = MediaRig()
        val d = r.addDive()
        r.run()
        r.site.publishPhoto(d.uuid)
        val plan = r.plan()
        assertEquals(1, plan.photosToReceive)
        assertTrue(plan.conflicts.isEmpty())
        val (_, report) = r.run()
        assertEquals(1, report.photosReceived)
        assertEquals(1, r.state.dive(d.id)!!.photos.size)
        assertEquals(ServerVisibility("public", "media"), r.seen(d))
        assertTrue(r.plan().isEmpty)
        assertTrue(r.site.photoUploads.isEmpty(), "une photo reçue ne repart pas")
    }
    @Test
    fun aPhotoWhoseImageIsMissingIsNeitherCountedNorAskedAbout() = runTest {
        // Références de photos arrivées par une sauvegarde importée : l'image n'est pas dans ce téléphone.
        val r = MediaRig()
        val d = r.addDive()
        r.state.saveDive(d.copy(photos = listOf(DivePhoto("ghost-1", 800, 600), DivePhoto("ghost-2", 800, 600))))
        val (plan, report) = r.run(publish = true)
        assertEquals(0, plan.photosToSend, "rien à envoyer : il n'y a pas d'image")
        assertTrue(plan.publication.isEmpty(), "et pas de question sur la publication")
        assertEquals(1, report.sentDives)
        assertEquals(0, report.photosSent + report.photosKeptPrivate + report.photosToAsk)
        assertTrue(r.site.photoUploads.isEmpty())
        assertTrue(r.plan().isEmpty)

        // Une vraie photo, elle, est comptée à côté des références sans image.
        r.addPhoto(d.id)
        assertEquals(1, r.plan().photosToSend)
    }

    @Test
    fun withSendingOffThePhotosStayHereAndNothingIsAsked() = runTest {
        val r = MediaRig()
        r.store.update { it.copy(prefs = it.prefs.copy(sendPhotos = false)) }
        val d = r.addDive(photo = true)
        val (plan, report) = r.run(publish = true)
        assertTrue(plan.publication.isEmpty(), "aucune question : rien ne part")
        assertEquals(0, plan.photosToSend)
        assertEquals(1, plan.photosHeldBack)
        assertEquals(1, report.sentDives, "la plongée part, sans ses photos")
        assertEquals(0, report.photosSent)
        assertEquals(0, report.photosKeptPrivate + report.photosToAsk)
        assertTrue(r.site.photoUploads.isEmpty())
        assertEquals(1, r.state.dive(d.id)!!.photos.size)
        assertTrue(r.plan().isEmpty, "rien n'est proposé : les photos restent ici")

        // Réglage remis : la question habituelle revient.
        r.store.update { it.copy(prefs = it.prefs.copy(sendPhotos = true)) }
        assertEquals(setOf(d.uuid), r.plan().publication)
    }
}
