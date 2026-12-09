package com.sensitivemobility.sensidive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** « Pas d'image, pas de référence » : une sauvegarde porte la liste des photos, pas leurs images. */
class PhotoRefsTest {
    /** Une plongée avec une vraie photo (image présente) et [ghosts] références sans image. */
    private fun stateWithPhotos(storage: Storage, ghosts: Int = 1): Pair<AppState, Dive> {
        val state = AppState(storage, "fr")
        val d = Dive(id = state.newId(), siteId = 0L, date = "2026-11-01", startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0)
        state.saveDive(d)
        state.addPhotos(d.id, listOf(PreparedPhoto(byteArrayOf(1, 2), byteArrayOf(3), 800, 600)))
        val withRefs = state.dive(d.id)!!
        state.saveDive(withRefs.copy(photos = withRefs.photos + (1..ghosts).map { DivePhoto("ghost-$it", 800, 600) }))
        return state to state.dive(d.id)!!
    }

    @Test
    fun anImportIntoAnotherInstallationDropsEveryPhotoWhoseImageIsNotThere() {
        val (source, dive) = stateWithPhotos(MemoryStorage(), ghosts = 1)
        assertEquals(2, dive.photos.size)
        val other = AppState(MemoryStorage(), "fr")
        val dropped = other.importData(BackupCodec.decode(source.exportJson()), replace = true)
        assertEquals(2, dropped)
        assertTrue(other.dive(dive.id)!!.photos.isEmpty())
        assertEquals(1, other.dives.size, "la plongée, elle, est bien importée")
    }

    @Test
    fun anImportKeepsThePhotosWhoseImageIsHere() {
        val storage = MemoryStorage()
        val (state, dive) = stateWithPhotos(storage, ghosts = 2)
        val real = dive.photos.first().id
        val dropped = state.importData(BackupCodec.decode(state.exportJson()), replace = true)
        assertEquals(2, dropped, "seules les références sans image partent")
        assertEquals(listOf(real), state.dive(dive.id)!!.photos.map { it.id })
    }

    @Test
    fun theCleanupRunsOnceAndSavesItsResult() {
        val storage = MemoryStorage()
        val (state, dive) = stateWithPhotos(storage, ghosts = 3)
        assertEquals(3, state.dropPhotosWithoutImageOnce())
        assertEquals(1, state.dive(dive.id)!!.photos.size)
        assertEquals(1, AppState(storage, "fr").dive(dive.id)!!.photos.size, "enregistré")
        // Une seconde fois : rien, même si une référence sans image reparaît (le nettoyage n'est fait qu'une fois).
        val d = state.dive(dive.id)!!
        state.saveDive(d.copy(photos = d.photos + DivePhoto("ghost-later", 1, 1)))
        assertEquals(0, state.dropPhotosWithoutImageOnce())
        assertEquals(2, state.dive(dive.id)!!.photos.size)
    }

    @Test
    fun aPlatformThatKeepsNoFilesKeepsAllTheReferences() {
        val noFiles = object : Storage {
            val texts = HashMap<String, String>()
            override fun read(name: String) = texts[name]
            override fun write(name: String, text: String) { texts[name] = text }
        }
        val state = AppState(noFiles, "fr")
        val d = Dive(id = state.newId(), siteId = 0L, date = "2026-11-01", startTime = "09:00", endTime = "09:40", maxDepthMeters = 20.0)
        state.saveDive(d.copy(photos = listOf(DivePhoto("x", 1, 1))))
        assertEquals(0, state.dropPhotosWithoutImageOnce())
        assertEquals(0, state.importData(BackupCodec.decode(state.exportJson()), replace = true))
        assertEquals(1, state.dive(d.id)!!.photos.size)
    }
}
