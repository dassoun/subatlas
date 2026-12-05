package com.sensitivemobility.sensidive

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Scénarios de vérification contre un VRAI Sensidive.com local, joués par le vrai moteur de synchro avec une vraie connexion HTTP
 * (HttpURLConnection, comme sur Android).
 *
 * Ignorés sans code de connexion. Pour les lancer, générer un code sur le site (Réglages > Appareils et API > Connecter un appareil) :
 *   SUBATLAS_E2E_CODE=XXXXXXXXXX [SUBATLAS_E2E_SERVER=http://localhost:8080] ./gradlew :shared:testAndroidHostTest --tests "*LiveSiteTest*"
 *
 * Tout ce qui est créé porte le marqueur « E2E » et est supprimé à la fin (suppressions logiques ; les sites sont d'abord retirés
 * du partage, pour ne rien laisser dans la recherche du site web).
 */
class LiveSiteTest {
    private class JvmPlatform : PlatformActions {
        val writes = ArrayList<String>()
        val log = ArrayList<String>()
        var failWhen: ((String) -> Boolean)? = null
        /** La requête part et le site la traite, mais sa réponse se perd. */
        var loseResponse: ((String) -> Boolean)? = null
        override val allowsCleartextHttp: Boolean get() = true
        override suspend fun httpRequest(method: String, url: String, headers: Map<String, String>, body: ByteArray?, contentType: String?, timeoutMillis: Int): HttpResponse {
            val path = url.substringAfter("/api/v1").substringBefore('?')
            val tag = "$method $path"
            log += tag
            // `/sites/refresh` est une lecture, bien qu'envoyée en POST.
            if (method != "GET" && tag != "POST /sites/refresh") writes += tag
            if (failWhen?.invoke(tag) == true) throw NetworkException("coupé")
            try {
                val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                try {
                    c.instanceFollowRedirects = false
                    c.connectTimeout = timeoutMillis; c.readTimeout = timeoutMillis
                    if (method == "PATCH") { c.requestMethod = "POST"; c.setRequestProperty("X-HTTP-Method-Override", "PATCH") } else c.requestMethod = method
                    headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                    if (body != null) { c.doOutput = true; if (contentType != null) c.setRequestProperty("Content-Type", contentType); c.outputStream.use { it.write(body) } }
                    val status = c.responseCode
                    val bytes = (if (status >= 400) c.errorStream else c.inputStream)?.use { it.readBytes() } ?: ByteArray(0)
                    if (loseResponse?.invoke(tag) == true) throw NetworkException("réponse perdue")
                    return HttpResponse(status, c.headerFields.filterKeys { it != null }.entries.associate { (k, v) -> k.lowercase() to v.joinToString(", ") }, bytes)
                } finally { c.disconnect() }
            } catch (e: java.io.IOException) { throw NetworkException(e.javaClass.simpleName) }
        }
        override fun openMap(latitude: Double, longitude: Double, label: String) {}
        override fun setLandscape(landscape: Boolean) = false
        override fun shareText(text: String) {}
        override fun openLink(url: String) {}
        override fun systemLanguage() = "fr"
        override suspend fun saveTextFile(suggestedName: String, text: String) = false
        override suspend fun openTextFile(): String? = null
        override suspend fun openFileBytes(): ByteArray? = null
    }

    private fun jpeg(w: Int, h: Int, shade: Int): ByteArray {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until w) for (y in 0 until h) img.setRGB(x, y, (shade shl 16) or ((x * 255 / w) shl 8) or (y * 255 / h))
        return ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()
    }

    private class App(val platform: JvmPlatform, val server: String, val token: String) {
        val storage = MemoryStorage()
        val state = AppState(storage, "fr")
        val store = SyncStore(storage)
        // Le site limite le débit : comme l'appli, on attend vraiment le délai qu'il annonce (un compte déjà rempli le déclenche).
        fun api() = ApiClient(platform, server, store.deviceId(), { token }, sleep = { Thread.sleep(it) })
        fun engine() = SyncEngine(state, store, api(), french = true)
        suspend fun plan() = engine().prepare()
        suspend fun run(d: SyncDecisions = SyncDecisions()): Pair<SyncPlan, SyncReport> { val e = engine(); val p = e.prepare(); return p to e.execute(p, d) }
    }

    /** La photo d'une plongée non publique ne part qu'avec l'accord ; la plongée devient alors publique et verrouillée. */
    private suspend fun checkPublication(app: App, uuid: String, first: SyncPlan, report: SyncReport) {
        suspend fun dive() = app.api().get("/dives/$uuid").data as JsonObject
        val asked = uuid in first.publication
        fun summary(r: SyncReport) = "envoyées ${r.photosSent}, gardées ${r.photosKeptPrivate}, à redemander ${r.photosToAsk}, échec ${r.failure}, refus ${r.rejected.map { it.label + ":" + it.code + it.errors }}"
        println("   photo, 1re synchro : accord demandé $asked (${first.publication.size} plongées), visibilité ${app.store.state.visibility[uuid]}, ${summary(report)}")
        val sent = if (!asked) report else {
            assertEquals(0, report.photosSent); assertEquals(1, report.photosKeptPrivate)
            assertEquals("0", dive().str("photos_count"))
            val (again, second) = app.run(SyncDecisions(publish = true))
            println("   photo, 2e synchro : accord demandé ${uuid in again.publication}, conflits ${again.conflicts.map { it.uuid }}, à envoyer ${again.photosToSend}, ${summary(second)}")
            second
        }
        assertEquals(1, sent.photosSent, summary(sent))
        val published = dive()
        assertEquals("public", published.str("visibility"))
        if (asked) assertEquals("media", published.str("visibility_locked"))
        assertEquals(published.str("visibility"), app.store.state.visibility[uuid]?.value)
        println("   photo : accord ${if (asked) "demandé puis donné" else "inutile (compte public par défaut)"}, verrou ${published.str("visibility_locked")}")
    }

    @Test
    fun scenarios() = runTest(timeout = 15.minutes) {
        val directToken = System.getenv("SUBATLAS_E2E_TOKEN")
        val code = System.getenv("SUBATLAS_E2E_CODE") ?: if (directToken != null) "" else run { println("LiveSiteTest ignoré : pas de SUBATLAS_E2E_CODE ni SUBATLAS_E2E_TOKEN"); return@runTest }
        val server = System.getenv("SUBATLAS_E2E_SERVER") ?: "http://localhost:8080"
        val platform = JvmPlatform()
        val tag = "E2E" + (System.currentTimeMillis() % 100000)

        // --- Connexion : échange du code, puis profil ---
        val anon = ApiClient(platform, server, "e2e-device", { null }, sleep = {})
        val token = directToken ?: (anon.send("POST", "/auth/token/exchange", body = buildJsonObject { put("code", code); put("device_name", "Sensidive E2E"); put("device_id", "e2e-device") }, authenticated = false).json as JsonObject).str("token")!!
        val app = App(platform, server, token)
        val me = (app.api().get("/me").data as JsonObject)
        println("connecté : ${me.str("username")}")
        val created = ArrayList<String>()
        val createdSites = ArrayList<String>()

        suspend fun getDive(uuid: String) = app.api().get("/dives/$uuid").data as JsonObject
        fun writesSince(n: Int) = platform.writes.drop(n)
        suspend fun getSite(uuid: String) = app.api().get("/sites/$uuid").data as JsonObject
        suspend fun siteGone(uuid: String) = try { getSite(uuid); false } catch (e: ApiError) { e.status == 404 }
        /** La suppression de sites par un autre appareil, partage retiré d'abord. */
        fun deletion(uuids: List<String>) = buildJsonObject {
            put("mutations", JsonArray(uuids.map { u ->
                buildJsonObject {
                    put("entity", "sites"); put("uuid", u); put("op", "delete"); put("client_updated_at", nowIso())
                    put("data", buildJsonObject { put("is_shared", false) })
                }
            }))
        }

        try {
            // === 1. Envoi d'un carnet de test ===
            val siteA = DiveSite(app.state.newId(), "$tag Récif A", country = "France", latitude = 43.1, longitude = 5.9, type = SiteType.SEA, access = SiteAccess.BOAT, maxDepthMeters = 35, notes = "note de site")
            val siteB = DiveSite(app.state.newId(), "$tag Lac B", country = "Suisse", latitude = 46.5, longitude = 6.6, type = SiteType.LAKE)
            app.state.saveSite(siteA); app.state.saveSite(siteB)
            val profile = DiveProfile(10, List(40) { if (it < 20) it * 10 else (40 - it) * 10 }, tempDc = List(40) { 220 }, pressureBar = List(40) { 200 - it }, ndlMin = List(40) { 30 }, diveMode = "opencircuit")
            val full = Dive(
                id = app.state.newId(), siteId = siteA.id, date = "2026-03-14", startTime = "09:10", endTime = "09:55", maxDepthMeters = 19.5, avgDepthMeters = 11.2,
                waterTempC = 17.5, visibilityMeters = 12, weightKg = 6.0, suitType = SuitType.WET, suitThicknessMm = 5.0, kind = DiveKind.TEACHING,
                buddy = "Alice $tag", group = listOf(Person("Bob"), Person("Carl")), notes = "notes privées $tag", computer = "Peregrine TX",
                tanks = listOf(Tank(volumeLiters = 12.0, o2Percent = 32, pressureStartBar = 200, pressureEndBar = 70, usedMinutes = 45)), profile = profile,
            )
            val plain = Dive(id = app.state.newId(), siteId = siteB.id, date = "2026-03-15", startTime = null, maxDepthMeters = 8.0)
            val withPhoto = Dive(id = app.state.newId(), siteId = siteB.id, date = "2026-03-16", startTime = "14:00", endTime = "14:30", maxDepthMeters = 12.0)
            listOf(full, plain, withPhoto).forEach { app.state.saveDive(it) }
            app.state.addPhotos(withPhoto.id, listOf(PreparedPhoto(jpeg(800, 600, 90), jpeg(160, 120, 90), 800, 600)))
            val uFull = app.state.dive(full.id)!!.uuid; val uPlain = app.state.dive(plain.id)!!.uuid; val uPhoto = app.state.dive(withPhoto.id)!!.uuid
            created += listOf(uFull, uPlain, uPhoto); createdSites += listOf(app.state.site(siteA.id)!!.uuid, app.state.site(siteB.id)!!.uuid)

            val (p1, r1) = app.run()
            println("1. envoi : ${p1.newDives.size} plongées, ${p1.sitesToSend.size} sites -> ${r1.sentDives}/${r1.sentSites}, courbes ${r1.profilesSent}, photos ${r1.photosSent}, refus ${r1.rejected.map { it.label + ":" + it.code + it.errors }}")
            assertTrue(r1.finished && r1.failure == null, "synchro terminée : ${r1.failure}")
            assertEquals(3, r1.sentDives); assertEquals(2, r1.sentSites); assertEquals(1, r1.profilesSent)
            assertTrue(r1.rejected.isEmpty(), "aucun refus : ${r1.rejected.map { it.label + it.errors }}")
            checkPublication(app, uPhoto, p1, r1)
            // Le serveur peut avoir rattaché le site à un existant : c'est l'uuid adopté qui sert ensuite.
            val uSiteA = app.state.site(siteA.id)!!.uuid

            // Relecture sur le site : numéro, site, courbe, photos, champs.
            val sFull = getDive(uFull)
            println("   relu : n°${sFull.str("dive_number")} site=${(sFull["site"] as? JsonObject)?.str("name")} started=${sFull.str("started_at")} durée=${sFull.str("duration_seconds")} activity=${sFull.str("activity")} purpose=${sFull.str("purpose")}")
            assertNotNull(sFull.str("dive_number"))
            assertEquals("$tag Récif A", (sFull["site"] as JsonObject).str("name"))
            assertEquals("2026-03-14T09:10:00", sFull.str("started_at")?.take(19))
            assertEquals(2700.0, sFull.dbl("duration_seconds"))
            assertEquals("teaching", sFull.str("purpose")); assertEquals("open_circuit", sFull.str("activity"))
            assertEquals("notes privées $tag", sFull.str("private_notes"))
            assertEquals(19.5, sFull.dbl("max_depth_m")); assertEquals(17.5, sFull.dbl("water_temp_c")); assertEquals(12.0, sFull.dbl("visibility_m"))
            assertEquals("wet", sFull.str("suit_type")); assertEquals("Peregrine TX", sFull.str("computer_label"))
            assertEquals(listOf("Alice $tag" to "buddy", "Bob" to "student", "Carl" to "student"), (sFull["people"] as JsonArray).map { (it as JsonObject).let { p -> p.str("name")!! to p.str("role")!! } })
            val tank = ((sFull["tanks"] as JsonArray)[0] as JsonObject)
            assertEquals(32.0, tank.dbl("o2_percent")); assertEquals(200.0, tank.dbl("pressure_start_bar")); assertEquals(12.0, tank.dbl("volume_l"))
            assertEquals("true", sFull.str("has_profile"))
            val prof = (app.api().get("/dives/$uFull/profile/full").data as JsonObject)
            assertEquals(40.0, prof.dbl("sample_count")); assertEquals(10.0, prof.dbl("interval_seconds"))
            assertEquals("2026-03-15T12:00:00", getDive(uPlain).str("started_at")?.take(19), "heure inconnue : 12:00")
            assertEquals("1", getDive(uPhoto).str("photos_count"))
            val photos = (app.api().get("/dives/$uPhoto/photos").data as JsonArray)
            assertEquals(1, photos.size)
            // La visibilité n'est pas envoyée : le site applique le réglage du membre, différent d'un compte à l'autre.
            println("   visibilité donnée par le site : ${sFull.str("visibility")}")
            println("   OK : numéro, site, courbe, photo, champs")

            // === 2. Rejeu identique : aucun changement, l'écho n'est pas une modification ===
            val before = platform.writes.size
            val replay = app.plan()
            assertTrue(replay.isEmpty && replay.toReceive == 0 && replay.matched.isEmpty() && replay.conflicts.isEmpty(),
                "rejeu : rien à faire (envoyer ${replay.toSendDives}, sites ${replay.sitesToSend.map { it.name }}, recevoir ${replay.toReceive}, " +
                    "sites reçus ${replay.incomingSites.map { "${it.kind} ${it.name}" }}, déplacements ${replay.siteMoves.size}, courbes ${replay.profilesToSend}/${replay.profilesToReceive}, photos ${replay.photosToSend}/${replay.photosToReceive})")
            val (_, r2) = app.run()
            assertTrue(r2.finished && writesSince(before).isEmpty(), "rejeu : aucune écriture ${writesSince(before)}")
            println("2. rejeu identique : aucune écriture, aucun écho pris pour une modification")

            // === 3. Plongée créée sur le site, puis reçue dans l'appli ===
            val webUuid = newUuid(); created += webUuid
            app.api().send("POST", "/dives", body = buildJsonObject {
                put("uuid", webUuid); put("started_at", "2026-04-01T10:00:00"); put("duration_seconds", 3000); put("max_depth_m", 27.3)
                put("site_uuid", uSiteA); put("private_notes", "créée sur le web $tag"); put("rating", 5); put("comment", "Magnifique")
            })
            Thread.sleep(1100)
            val (p3, r3) = app.run()
            assertEquals(1, p3.incomingNew.size); assertEquals(1, r3.receivedDives)
            val got = app.state.diveByUuid(webUuid)!!
            assertEquals("2026-04-01", got.date); assertEquals("10:00", got.startTime); assertEquals("10:50", got.endTime); assertEquals(27.3, got.maxDepthMeters)
            assertEquals("créée sur le web $tag", got.notes); assertEquals(app.state.site(siteA.id)!!.id, got.siteId, "site rattaché par uuid")
            println("3. plongée du site reçue : ${got.date} ${got.startTime}-${got.endTime} ${got.maxDepthMeters} m")

            // === 4. Plongée modifiée sur le site, mise à jour dans l'appli ===
            Thread.sleep(1100)
            app.api().send("PATCH", "/dives/$webUuid", body = buildJsonObject { put("client_updated_at", nowIso()); put("max_depth_m", 31.0); put("water_temp_c", 14.0) })
            Thread.sleep(1100)
            val (p4, _) = app.run()
            assertEquals(1, p4.incomingUpdate.size)
            assertEquals(31.0, app.state.diveByUuid(webUuid)!!.maxDepthMeters); assertEquals(14.0, app.state.diveByUuid(webUuid)!!.waterTempC)
            println("4. modification du site reçue : 31.0 m")

            // === 5. Plongée modifiée dans l'appli alors que le site a des champs inconnus de l'appli : ils survivent ===
            Thread.sleep(1100)
            app.api().send("PATCH", "/dives/$webUuid", body = buildJsonObject { put("client_updated_at", nowIso()); put("rating", 4); put("comment", "à garder"); put("visibility", "friends"); put("air_temp_c", 12.0); put("current", "strong") })
            Thread.sleep(1100)
            app.run() // reçoit la modification (sans effet sur les champs gérés)
            val patchesBefore = platform.writes.size
            app.state.saveDive(app.state.diveByUuid(webUuid)!!.copy(notes = "modifiée dans l'appli", waterTempC = null))
            val (_, r5) = app.run()
            assertEquals(1, r5.sentDives)
            val after = getDive(webUuid)
            println("5. PATCH : ${writesSince(patchesBefore)} ; rating=${after.str("rating")} comment=${after.str("comment")} visibility=${after.str("visibility")} air=${after.str("air_temp_c")} current=${after.str("current")} notes=${after.str("private_notes")} temp=${after.str("water_temp_c")}")
            assertEquals(listOf("PATCH /dives/$webUuid"), writesSince(patchesBefore).filter { it.startsWith("PATCH") || it.startsWith("POST /dives/$webUuid") }.map { it.replace("POST", "PATCH") }.take(1))
            assertEquals("modifiée dans l'appli", after.str("private_notes")); assertNull(after.str("water_temp_c"), "null envoyé")
            assertEquals("4", after.str("rating")); assertEquals("à garder", after.str("comment")); assertEquals("friends", after.str("visibility"))
            assertEquals("12.0", after.dbl("air_temp_c")?.toString()); assertEquals("strong", after.str("current"))

            // === 6. Modification des deux côtés : la dernière gagne ===
            Thread.sleep(1100)
            app.api().send("PATCH", "/dives/$webUuid", body = buildJsonObject { put("client_updated_at", nowIso()); put("private_notes", "version site"); put("max_depth_m", 40.0) })
            Thread.sleep(1100)
            app.state.saveDive(app.state.diveByUuid(webUuid)!!.copy(notes = "version appli"))
            Thread.sleep(1100)
            val (p6, r6) = app.run()
            assertEquals(1, p6.conflicts.size); assertTrue(p6.conflicts.single().appWins, "l'appli a été modifiée en dernier")
            assertEquals(1, r6.conflictsResolved)
            assertEquals("version appli", getDive(webUuid).str("private_notes")); assertEquals("4", getDive(webUuid).str("rating"))
            println("6. modifiée des deux côtés : la plus récente (appli) gagne, renvoyée par PATCH")

            // === 7. Suppressions des deux côtés : un seul accord pour toutes ===
            Thread.sleep(1100)
            app.api().send("DELETE", "/dives/$uPlain")
            app.state.deleteDive(app.state.diveByUuid(uPhoto)!!.id)
            Thread.sleep(1100)
            val p7 = app.plan()
            assertEquals(1, p7.remoteDeleted.size); assertEquals(1, p7.localDeleted.size)
            val (_, left) = app.run()
            assertEquals(0, left.removedFromApp + left.deletedFromSite)
            assertNotNull(app.state.diveByUuid(uPlain), "sans accord : rien n'est supprimé")
            val (_, r7) = app.run(SyncDecisions(applyDeletions = true))
            assertEquals(1, r7.removedFromApp); assertEquals(1, r7.deletedFromSite)
            assertNull(app.state.diveByUuid(uPlain))
            for (u in listOf(uPhoto, uPlain)) { val gone = try { getDive(u); false } catch (e: ApiError) { e.status == 404 }; assertTrue(gone, "supprimée sur le site : $u") }
            println("7. suppressions appliquées des deux côtés après accord")

            // === 8. Curseur périmé : synchro complète ===
            app.store.update { it.copy(cursor = "curseur-invalide") }
            val p8 = try { app.plan() } catch (e: ApiError) { println("   (curseur invalide : ${e.status} ${e.code})"); null }
            if (p8 != null) { assertTrue(p8.fullResync); println("8. curseur périmé -> synchro complète ok") }

            // === 9. Coupure réseau en plein envoi, reprise sans doublon ===
            app.store.update { it.copy(cursor = "") }
            val bulk = (1..5).map { Dive(id = app.state.newId(), siteId = siteA.id, date = "2026-05-0$it", startTime = "10:00", endTime = "10:30", maxDepthMeters = 10.0 + it).also { d -> app.state.saveDive(d) } }
            val bulkUuids = bulk.map { app.state.dive(it.id)!!.uuid }; created += bulkUuids
            platform.failWhen = { it.startsWith("POST /sync/push") }
            val (_, r9) = app.run()
            assertEquals(SyncFailure.Network, r9.failure)
            platform.failWhen = null
            val (p9b, r9b) = app.run()
            assertTrue(r9b.finished); assertEquals(5, r9b.sentDives)
            // Les seules plongées du site d'essai : le compte peut en contenir bien plus qu'une page.
            val listed = (app.api().get("/dives", listOf("site" to uSiteA, "limit" to "100")).data as JsonArray).map { (it as JsonObject).str("uuid") }
            assertTrue(bulkUuids.all { u -> listed.count { it == u } == 1 }, "pas de doublon")
            println("9. coupure en plein envoi : reprise ok (${p9b.newDives.size} renvoyées), aucun doublon")

            // === 10. Carnet déjà importé côté web : rapprochement sans doublon ===
            val twinUuid = newUuid(); created += twinUuid
            app.api().send("POST", "/dives", body = buildJsonObject { put("uuid", twinUuid); put("started_at", "2026-06-10T09:30:00"); put("duration_seconds", 2400); put("max_depth_m", 22.0); put("site_uuid", uSiteA) })
            val localTwin = Dive(id = app.state.newId(), siteId = siteA.id, date = "2026-06-10", startTime = "09:50", endTime = "10:30", maxDepthMeters = 22.2, notes = "ma version")
            app.state.saveDive(localTwin)
            val countBefore = app.state.dives.size
            val writes10 = platform.writes.size
            Thread.sleep(1100)
            val (p10, r10) = app.run()
            assertEquals(1, p10.matched.size); assertEquals(1, r10.matchedDives)
            assertEquals(twinUuid, app.state.dive(localTwin.id)!!.uuid); assertEquals("ma version", app.state.dive(localTwin.id)!!.notes)
            assertEquals(countBefore, app.state.dives.size, "pas de doublon local")
            assertTrue(writesSince(writes10).none { it.contains(twinUuid) }, "rien n'est écrit sur la plongée rapprochée")
            println("10. rapprochement : uuid du site adopté, rien d'écrasé")

            // === 11. Sites : tous les champs sont partis ===
            val remoteA = getSite(uSiteA)
            assertEquals("note de site", remoteA.str("notes")); assertEquals("manual", remoteA.str("position_source"))
            assertEquals("true", remoteA.str("is_shared")); assertEquals("FR", remoteA.str("country_code"))
            assertEquals(43.1, remoteA.dbl("latitude")); assertEquals(35.0, remoteA.dbl("max_depth_m")); assertEquals("boat", remoteA.str("access"))
            println("11. site relu : tous les champs")

            // === 12. Site créé, modifié puis supprimé, d'un côté et de l'autre ===
            Thread.sleep(1100)
            val made = app.api().send("POST", "/sites", body = buildJsonObject {
                put("name", "$tag Web"); put("country_code", "FR"); put("latitude", 43.2); put("longitude", 5.8)
                put("position_source", "gps"); put("notes", "notes web"); put("is_shared", false)
            }).data as JsonObject
            val uWeb = made.str("uuid")!!; createdSites += uWeb
            Thread.sleep(1100)
            val (p12, _) = app.run()
            assertTrue(p12.incomingSites.any { it.remote.uuid == uWeb && it.kind == SiteChangeKind.NEW }, "site créé sur le web annoncé")
            val web = app.state.siteByUuid(uWeb)!!
            assertEquals(Triple("$tag Web", PositionSource.GPS, false), Triple(web.name, web.positionSource, web.isShared)); assertEquals("notes web", web.notes)
            Thread.sleep(1100)
            app.api().send("PATCH", "/sites/$uWeb", body = buildJsonObject { put("name", "$tag Web renommé"); put("notes", JsonNull) })
            Thread.sleep(1100)
            app.run()
            assertEquals("$tag Web renommé", app.state.siteByUuid(uWeb)!!.name); assertEquals("", app.state.siteByUuid(uWeb)!!.notes)
            Thread.sleep(1100)
            app.state.saveSite(app.state.siteByUuid(uWeb)!!.copy(notes = "depuis l'appli", maxDepthMeters = 18))
            val (_, r12) = app.run()
            assertEquals(1, r12.sentSites)
            assertEquals("depuis l'appli", getSite(uWeb).str("notes"))
            Thread.sleep(1100)
            app.state.saveSite(app.state.siteByUuid(uWeb)!!.copy(notes = "", maxDepthMeters = null, latitude = null, longitude = null))
            app.run()
            val cleared = getSite(uWeb)
            assertNull(cleared.str("notes")); assertNull(cleared.str("max_depth_m")); assertNull(cleared.str("latitude")); assertNull(cleared.str("position_source"))
            Thread.sleep(1100)
            app.api().send("POST", "/sync/push", body = deletion(listOf(uWeb)))
            Thread.sleep(1100)
            val (_, r12b) = app.run()
            assertEquals(1, r12b.removedSites); assertNull(app.state.siteByUuid(uWeb))
            println("12. site créé, modifié, vidé et supprimé : suivi des deux côtés")

            // === 13. Doublon remplacé dans l'appli ===
            val dup = DiveSite(app.state.newId(), "$tag Doublon", country = "France", latitude = 43.3, longitude = 5.1, notes = "courant")
            val keep = DiveSite(app.state.newId(), "$tag Gardé", country = "France", latitude = 43.3, longitude = 5.1, notes = "parking")
            app.state.saveSite(dup); app.state.saveSite(keep)
            val onDup = Dive(id = app.state.newId(), siteId = dup.id, date = "2026-07-01", startTime = "10:00", endTime = "10:30", maxDepthMeters = 14.0)
            app.state.saveDive(onDup)
            val uOnDup = app.state.dive(onDup.id)!!.uuid; created += uOnDup
            val uDup = app.state.site(dup.id)!!.uuid; val uKeep = app.state.site(keep.id)!!.uuid
            createdSites += listOf(uDup, uKeep)
            app.run()
            Thread.sleep(1100)
            app.state.replaceSite(dup.id, keep.id)
            val (p13, r13) = app.run()
            assertEquals(listOf("$tag Doublon"), p13.siteDeletions.map { it.name })
            assertTrue(r13.rejected.isEmpty(), "aucun refus : ${r13.rejected.map { it.label + it.code + it.errors }}")
            assertEquals(1, r13.deletedSites)
            assertEquals("parking\ncourant", getSite(uKeep).str("notes"))
            assertEquals(uKeep, (getDive(uOnDup)["site"] as JsonObject).str("uuid"))
            assertTrue(siteGone(uDup), "doublon supprimé sur le site")
            println("13. doublon remplacé : plongée et notes sur le site gardé")

            // === 14. Partage retiré puis suppression ===
            Thread.sleep(1100)
            app.state.saveSite(app.state.site(keep.id)!!.copy(isShared = false)); app.state.deleteSite(keep.id)
            val (_, r14) = app.run()
            assertTrue(r14.rejected.isEmpty(), "aucun refus : ${r14.rejected.map { it.label + it.code }}")
            assertEquals(1, r14.deletedSites); assertTrue(siteGone(uKeep))
            assertNull(getDive(uOnDup)["site"].takeIf { it !is JsonNull })
            println("14. partage retiré puis site supprimé")

            // === 15. Réponse perdue pendant l'envoi des sites : reprise sans doublon ===
            val cut = (1..3).map { DiveSite(app.state.newId(), "$tag Coupure $it", country = "France").also { s -> app.state.saveSite(s) } }
            createdSites += cut.map { app.state.site(it.id)!!.uuid }
            platform.loseResponse = { it == "POST /sync/push" }
            val (_, r15) = app.run()
            assertEquals(SyncFailure.Network, r15.failure)
            platform.loseResponse = null
            Thread.sleep(1100)
            val (_, r15b) = app.run()
            assertTrue(r15b.finished && r15b.rejected.isEmpty())
            val names = (app.api().get("/sites", listOf("q" to "$tag Coupure", "limit" to "100")).data as JsonArray).map { (it as JsonObject).str("name") }
            assertEquals(3, names.size, "pas de doublon : $names")
            Thread.sleep(1100)
            val end = app.plan()
            assertTrue(end.isEmpty, "à jour : envoi ${end.sitesToSend.map { it.name }}, reçus ${end.incomingSites.map { it.name }}, déplacements ${end.siteMoves.size}, plongées ${end.toSendDives}/${end.toReceive}")
            println("15. réponse perdue : reprise sans doublon, puis plus rien à faire")

            println("TOUS LES SCÉNARIOS PASSENT")
        } finally {
            // Nettoyage : les plongées de test puis les sites, retirés du partage avant d'être supprimés.
            val api = app.api()
            created.forEach { runCatching { api.send("DELETE", "/dives/$it") } }
            val removed = runCatching { api.send("POST", "/sync/push", body = deletion(createdSites.distinct())) }
            println("nettoyage des sites : ${removed.fold({ it.json.toString().take(800) }, { it.toString() })}")
        }
    }
}
