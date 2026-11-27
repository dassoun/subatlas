package com.sensitivemobility.subatlas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs

/** Plongées reçues et locales rapprochées si elles sont du même jour, à cette tolérance de début et de profondeur max. */
internal const val MATCH_MINUTES = 60
internal const val MATCH_DEPTH_METERS = 0.3

/**
 * Une synchronisation avec SubAtlas.com. Deux temps :
 *  1. [prepare] lit le site (GET seulement) et construit l'aperçu, sans rien modifier ;
 *  2. [execute], après confirmation : applique la réception, envoie (sites, plongées), puis les courbes, les photos, les suppressions.
 *
 * Tout ce qui est confirmé par le site est écrit tout de suite dans l'état de synchro : une coupure n'oblige qu'à relancer, sans doublon
 * (les uuid sont stables et le serveur ignore un envoi déjà appliqué).
 */
internal class SyncEngine(
    private val state: AppState,
    private val store: SyncStore,
    private val client: ApiClient,
    private val french: Boolean,
    private val onProgress: (SyncProgress) -> Unit = {},
) {
    private val s get() = store.state

    // =====================================================================================================================
    // 1. Lecture et aperçu
    // =====================================================================================================================

    suspend fun prepare(): SyncPlan {
        var full = s.cursor.isBlank()
        val fetched = try {
            fetchChanges(s.cursor)
        } catch (e: ApiError) {
            // Curseur périmé : on repart d'une synchro complète.
            if (e.code == "gone" && s.cursor.isNotBlank()) { full = true; fetchChanges("") } else throw e
        }
        val remotes = fetched.dives.filter { it.status == "complete" }

        val incomingNew = ArrayList<RemoteDive>()
        val incomingUpdate = ArrayList<Pair<Dive, RemoteDive>>()
        val refreshOnly = ArrayList<Pair<Dive, RemoteDive>>()
        val matched = ArrayList<Pair<Dive, RemoteDive>>()
        val conflicts = ArrayList<SyncConflict>()
        val remoteDeleted = ArrayList<Pair<Dive, RemoteDive>>()
        val remoteDeletedKept = ArrayList<Dive>()
        val remoteGone = ArrayList<String>()

        val taken = HashSet<Long>() // plongées locales déjà rapprochées
        val fuzzyPool = state.dives.filter { it.uuid !in s.dives && it.uuid !in s.detached }.toMutableList()
        val resolutionsNeeded = LinkedHashMap<String, RemoteDive>()

        for (r in remotes.sortedBy { it.startedAt }) {
            val uuid = r.uuid
            if (uuid in s.detached) continue
            val synced = s.dives[uuid]
            val local = state.diveByUuid(uuid)
            if (r.deleted) {
                when {
                    local != null && synced != null && isDirty(local, synced) -> remoteDeletedKept += local
                    local != null -> remoteDeleted += local to r
                    synced != null -> remoteGone += uuid
                }
                continue
            }
            if (synced != null) {
                if (local == null) {
                    if (!MappingSame.instant(r.clientUpdatedAt, synced.serverClientUpdatedAt)) {
                        conflicts += SyncConflict(uuid, null, r, ConflictKind.DELETED_HERE_EDITED_THERE)
                    }
                } else if (siteMovedByServer(local, synced, r)) {
                    // Réunion de sites ou correction côté serveur : la plongée change de site sans avoir été « modifiée ».
                    incomingUpdate += local to r
                    r.siteUuid?.let { resolutionsNeeded.putIfAbsent(it, r) }
                } else if (!MappingSame.instant(r.clientUpdatedAt, synced.serverClientUpdatedAt)) {
                    val dirty = isDirty(local, synced)
                    val after = SyncMapping.applyReceived(local, r.json, local.siteId) { 0L }
                    val unchanged = SyncMapping.diveFields(after, r.siteUuid) == fieldsOf(local)
                    when {
                        unchanged -> refreshOnly += local to r
                        dirty -> conflicts += SyncConflict(uuid, local, r, ConflictKind.BOTH_EDITED)
                        else -> { incomingUpdate += local to r; r.siteUuid?.let { resolutionsNeeded.putIfAbsent(it, r) } }
                    }
                }
                continue
            }
            // Inconnue du fichier de synchro : notre propre envoi interrompu, ou plongée du carnet déjà importée sur le site.
            if (local != null) { matched += local to r; taken += local.id; fuzzyPool.removeAll { it.id == local.id }; continue }
            val twin = findMatch(r, fuzzyPool)
            if (twin != null) { matched += twin to r; taken += twin.id; fuzzyPool.removeAll { it.id == twin.id }; continue }
            incomingNew += r
            r.siteUuid?.let { resolutionsNeeded.putIfAbsent(it, r) }
        }

        // Sites des plongées à recevoir : par uuid, sinon rapprochés par nom, sinon créés.
        val resolutions = LinkedHashMap<String, SiteResolution>()
        var index = 0
        for ((siteUuid, r) in resolutionsNeeded) {
            onProgress(SyncProgress(SyncPhase.SITE_DETAILS, ++index, resolutionsNeeded.size))
            resolutions[siteUuid] = resolveSite(siteUuid, r.siteJson)
        }

        // À envoyer.
        val matchedIds = matched.map { it.first.id }.toSet()
        val conflictUuids = conflicts.map { it.uuid }.toSet()
        val blocked = conflictUuids + remoteDeleted.map { it.first.uuid } + remoteDeletedKept.map { it.uuid }
        val newDives = state.dives.filter { it.uuid !in s.dives && it.uuid !in s.detached && it.id !in matchedIds }
        val updatedDives = state.dives.filter { d ->
            d.uuid !in blocked && d.uuid !in s.detached && s.dives[d.uuid]?.let { isDirty(d, it) } == true
        }
        val (siteUpdates, siteChanges) = readSiteUpdates()

        val linkTargets = resolutions.values.mapNotNull { it.link?.id }.toSet()
        // Le site d'une plongée mise à jour n'est envoyé que si le PATCH le change (sinon le site garde le sien).
        val referenced = (newDives + updatedDives.filter { d ->
            fieldsOf(d)["site_uuid"] != s.dives[d.uuid]?.fields?.get("site_uuid")
        }).map { it.siteId }.toSet()
        val sitesToSend = state.sites.filter { site ->
            if (site.id in linkTargets) return@filter false
            val entry = s.sites[site.uuid]
            when {
                entry == null -> site.id in referenced
                entry.locked -> false
                else -> SyncMapping.siteChanged(site, entry.fields)
            }
        }

        val (descriptionMoves, descriptionsChecked) = checkDescriptions()

        val localUuids = state.dives.map { it.uuid }.toSet()
        val localDeleted = s.dives.keys
            .filter { it !in localUuids && it !in s.detached && s.tombstones[it]?.declined != true && it !in conflictUuids && it !in remoteGone }
            .map { uuid ->
                val f = s.dives[uuid]!!.fields
                LocalDeletion(uuid, f.str("started_at").orEmpty().take(10), state.siteByUuid(f.str("site_uuid").orEmpty())?.name.orEmpty())
            }

        val localPhotoIds = state.dives.flatMap { d -> d.photos.map { it.id } }.toSet()
        val photosToRemove = s.photos.filter { (id, p) -> id !in localPhotoIds && p.diveUuid in localUuids && p.diveUuid !in s.detached }.keys.toList()

        val syncable = state.dives.filter { it.uuid !in s.detached && it.uuid !in blocked }
        val profilesToSend = syncable.count { d ->
            val p = d.profile ?: return@count false
            val entry = s.dives[d.uuid]
            val twin = matched.firstOrNull { it.first.id == d.id }
            if (twin != null) !twin.second.hasProfile && SyncMapping.profileBody(p) != null
            else SyncMapping.profileBody(p) != null && SyncMapping.profileHash(p) != entry?.profileHash.orEmpty()
        }
        val photosToSend = syncable.sumOf { d -> d.photos.count { it.id !in s.photos } }
        val receiving = incomingNew.map { null as Dive? to it } + incomingUpdate + matched + refreshOnly
        val profilesToReceive = receiving.count { (d, r) -> r.hasProfile && d?.profile == null }
        val photosToReceive = receiving.sumOf { (d, r) ->
            val known = d?.photos?.count { it.id in s.photos } ?: 0
            (r.photosCount - known).coerceAtLeast(0)
        }

        return SyncPlan(
            fullResync = full, cursor = fetched.cursor,
            incomingNew = incomingNew, incomingUpdate = incomingUpdate, refreshOnly = refreshOnly, matched = matched,
            conflicts = conflicts, remoteDeleted = remoteDeleted, remoteDeletedKept = remoteDeletedKept, remoteGone = remoteGone,
            localDeleted = localDeleted, siteResolutions = resolutions,
            newDives = newDives, updatedDives = updatedDives, sitesToSend = sitesToSend, photosToRemove = photosToRemove,
            profilesToSend = profilesToSend, photosToSend = photosToSend,
            profilesToReceive = profilesToReceive, photosToReceive = photosToReceive,
            descriptionMoves = descriptionMoves, descriptionsChecked = descriptionsChecked,
            siteUpdates = siteUpdates, siteChanges = siteChanges,
            positionsToSend = positionsToSend(sitesToSend.map { it.id }.toSet()).size,
        )
    }

    /**
     * Les versions précédentes rangeaient la description d'un site reçu dans ses notes. Pour chaque site concerné, une seule
     * lecture : si le site n'est pas le mien et que mes notes sont exactement sa description, elle sera déplacée. Renvoie les
     * déplacements et les uuid des sites vérifiés.
     */
    private suspend fun checkDescriptions(): Pair<List<DescriptionMove>, List<String>> {
        val candidates = state.sites.filter { site ->
            val entry = s.sites[site.uuid]
            entry != null && entry.locked && !entry.descriptionSorted && site.notes.isNotBlank() && site.description.isBlank()
        }
        val moves = ArrayList<DescriptionMove>()
        val checked = ArrayList<String>()
        fun sameText(a: String, b: String) = a.replace("\r\n", "\n").trim() == b.replace("\r\n", "\n").trim()
        candidates.forEachIndexed { i, site ->
            onProgress(SyncProgress(SyncPhase.SITE_DETAILS, i + 1, candidates.size))
            try {
                val remote = client.get("/sites/${site.uuid}").data as? JsonObject
                // Sans la mention « mine », le serveur ne permet pas de trancher : on reposera la question plus tard.
                val mine = remote?.str("mine") ?: return@forEachIndexed
                if (mine == "false" && sameText(site.notes, remote.str("description").orEmpty())) {
                    moves += DescriptionMove(site.uuid, site.name, site.notes)
                }
                checked += site.uuid
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                checked += site.uuid
            }
        }
        return moves to checked
    }

    /** Lit toutes les pages du flux (200 plongées à la fois) à partir de [since] (vide : synchro complète). */
    internal suspend fun fetchChanges(since: String): Fetched {
        val byUuid = LinkedHashMap<String, RemoteDive>()
        var cursor = since
        var pages = 0
        while (pages++ < 5000) {
            val query = buildList {
                add("entities" to "dives")
                add("limit" to "200")
                if (cursor.isNotBlank()) add("since" to cursor)
            }
            val body = client.get("/sync/changes", query).json as? JsonObject ?: throw ApiError(200, "bad_response", "réponse illisible")
            val dives = ((body["changes"] as? JsonObject)?.get("dives") as? JsonArray).objects()
            dives.map(::RemoteDive).filter { it.uuid.isNotBlank() }.forEach { byUuid[it.uuid] = it }
            cursor = body.str("cursor") ?: cursor
            onProgress(SyncProgress(SyncPhase.READING, byUuid.size))
            if (body.str("has_more") != "true") break
        }
        return Fetched(byUuid.values.toList(), cursor)
    }

    private fun fieldsOf(d: Dive) = SyncMapping.diveFields(d, state.site(d.siteId)?.uuid)

    private fun isDirty(d: Dive, synced: SyncedDive) = fieldsOf(d) != synced.fields

    /** La plongée locale sans uuid serveur qui correspond à la plongée reçue : même jour, début à 60 min près, profondeur max à 0,3 m près. */
    internal fun findMatch(r: RemoteDive, pool: List<Dive>): Dive? {
        val rStart = minutesOfDay(r.startedAt.drop(11).take(5)) ?: return null
        val rDepth = r.json.dbl("max_depth_m")
        return pool
            .filter { it.date == r.date }
            .mapNotNull { d ->
                val start = minutesOfDay(d.startTime) ?: return@mapNotNull null
                val gap = abs(start - rStart)
                val depth = d.maxDepth
                val sameDepth = if (depth == null || rDepth == null) depth == null && rDepth == null else abs(depth - rDepth) <= MATCH_DEPTH_METERS
                if (gap <= MATCH_MINUTES && sameDepth) d to gap else null
            }
            .minByOrNull { it.second }?.first
    }

    /** Où ranger le site d'une plongée reçue : site local connu par uuid, site local de même nom (rapprochement), ou nouveau site. */
    private suspend fun resolveSite(remoteUuid: String, embedded: JsonObject?): SiteResolution {
        val known = state.siteByUuid(remoteUuid)
        if (known != null) return SiteResolution(remoteUuid, remoteUuid, embedded ?: JsonObject(emptyMap()), known.id, null, false)
        // Le détail complet (type, accès, profondeur, description) vient de GET /sites/{uuid} ; un site fusionné répond par une redirection.
        var json = embedded ?: JsonObject(emptyMap())
        var canonical = remoteUuid
        try {
            val r = client.get("/sites/$remoteUuid")
            (r.data as? JsonObject)?.let { json = it; canonical = it.str("uuid") ?: remoteUuid }
        } catch (e: ApiError) {
            if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
        }
        state.siteByUuid(canonical)?.let { return SiteResolution(remoteUuid, canonical, json, it.id, null, false) }
        val name = json.str("name").orEmpty()
        val country = json.str("country_code")?.let { countryNameFor(it, french) ?: it }.orEmpty()
        val lat = json.dbl("latitude")
        val lon = json.dbl("longitude")
        val candidates = state.sites.filter { it.uuid !in s.sites }
        val near = candidates.filter { countriesCompatible(it.country, country) && !farApart(it.latitude, it.longitude, lat, lon) }
        val exact = near.firstOrNull { identicalSiteNames(it.name, name) }
        if (exact != null) return SiteResolution(remoteUuid, canonical, json, null, exact, false)
        val similar = near
            .filter { compareNames(it.name, name).isSame }
            .maxByOrNull { siteNameSimilarity(it.name, name) }
        return SiteResolution(remoteUuid, canonical, json, null, similar, similar != null)
    }

    // =====================================================================================================================
    // 2. Application
    // =====================================================================================================================

    private lateinit var report: SyncReport
    private val siteIdByRemote = HashMap<String, Long>()
    private val touched = ArrayList<String>() // plongées reçues, pour les courbes et les photos

    /** Applique l'aperçu confirmé. Ne lève pas d'exception : une interruption est notée dans [SyncReport.failure]. */
    suspend fun execute(plan: SyncPlan, decisions: SyncDecisions): SyncReport {
        report = SyncReport().also { it.fullResync = plan.fullResync }
        try {
            sortDescriptions(plan)
            applySiteUpdates(plan, decisions)
            applyReception(plan, decisions)
            sendSites(plan)
            sendPositions()
            // « Garder celle de l'appli » : la plongée est renvoyée dans cette même synchro.
            val keptApp = plan.conflicts.filter { decisions.conflictChoices[it.uuid] == ConflictChoice.APP && it.dive != null }.mapNotNull { state.diveByUuid(it.uuid) }
            sendDives(plan, keptApp)
            transferProfiles(plan)
            transferPhotos(plan, decisions)
            deleteOnSite(plan, decisions)
            // Le curseur n'avance que si plus rien ne reste à revoir : un conflit reporté revient à la prochaine synchro.
            if (report.conflictsPending == 0 && report.rejected.none { it.code == "reception" }) store.mutate { it.copy(cursor = plan.cursor) }
            store.mutate { it.copy(lastSync = nowIso()) }
            report.finished = true
        } catch (e: ApiError) {
            report.failure = when {
                e.code == "unauthenticated" -> SyncFailure.Unauthenticated
                e.code == "rate_limited" -> SyncFailure.RateLimited(e.retryAfterSeconds ?: 60)
                else -> SyncFailure.Api(e.code, e.message)
            }
        } catch (e: NetworkException) {
            report.failure = SyncFailure.Network
        } catch (e: InsecureServerException) {
            report.failure = SyncFailure.Insecure
        } finally {
            state.persistDivesAndSites()
            store.flush(force = true)
        }
        return report
    }

    private fun label(d: Dive) = listOfNotNull(d.date, state.site(d.siteId)?.name).joinToString(" ")

    /** Sort des notes les descriptions repérées par [checkDescriptions] ; le site n'apparaît pas pour autant modifié. */
    private fun sortDescriptions(plan: SyncPlan) {
        for (move in plan.descriptionMoves) {
            val site = state.siteByUuid(move.siteUuid) ?: continue
            if (site.notes != move.text || site.description.isNotBlank()) continue
            state.saveSite(site.copy(notes = "", description = move.text), persist = false, touch = false)
            report.descriptionsMoved++
        }
        for (uuid in plan.descriptionsChecked) {
            val entry = s.sites[uuid] ?: continue
            store.mutate { st -> st.copy(sites = st.sites + (uuid to entry.copy(descriptionSorted = true))) }
        }
        state.persistDivesAndSites()
        store.flush()
    }

    /**
     * Le site local d'une plongée reçue : celui que le site web lui donne, et aucun s'il le lui a retiré. Une plongée dont le
     * serveur n'a jamais connu le site garde le sien.
     */
    private fun siteIdFor(r: RemoteDive, local: Dive?): Long {
        // Réunion refusée : la plongée garde son site.
        val before = local?.let { s.dives[it.uuid]?.fields?.str("site_uuid") }
        if (local != null && before != null && before in s.declinedMerges) return local.siteId
        val remote = r.siteUuid ?: run {
            val removed = local == null || s.dives[local.uuid]?.serverHasSite == true
            return if (removed) 0L else local!!.siteId
        }
        return siteIdByRemote[remote] ?: local?.siteId ?: 0L
    }

    private fun applyReception(plan: SyncPlan, decisions: SyncDecisions) {
        val total = plan.incomingNew.size + plan.incomingUpdate.size + plan.refreshOnly.size + plan.matched.size + plan.conflicts.size +
            plan.remoteDeleted.size + plan.remoteGone.size
        var done = 0
        fun tick() { onProgress(SyncProgress(SyncPhase.APPLYING, ++done, total)); if (done % 25 == 0) { state.persistDivesAndSites(); store.flush() } }

        // Sites : adoptés, rapprochés ou créés.
        // Un site qui n'arrive qu'avec une réunion refusée à l'instant n'est pas créé.
        fun refused(local: Dive) = s.dives[local.uuid]?.fields?.str("site_uuid")?.let { it in s.declinedMerges } == true
        val wanted = (plan.incomingNew + plan.incomingUpdate.filterNot { refused(it.first) }.map { it.second }).mapNotNull { it.siteUuid }.toSet()
        for (res in plan.siteResolutions.values.filter { it.remoteUuid in wanted }) {
            materialize(res, res.remoteUuid in decisions.declinedSiteLinks)?.let { siteIdByRemote[res.remoteUuid] = it }
        }

        for (r in plan.incomingNew) {
            val saved = applyRemote(null, r, siteIdFor(r, null))
            setEntry(saved, r, profileHash = "")
            touched += saved.uuid
            report.receivedDives++
            tick()
        }
        for ((local, r) in plan.incomingUpdate) {
            val saved = applyRemote(local, r, siteIdFor(r, local))
            setEntry(saved, r, profileHash = s.dives[saved.uuid]?.profileHash.orEmpty())
            touched += saved.uuid
            report.receivedDives++
            tick()
        }
        for ((local, r) in plan.refreshOnly) {
            setEntry(local, r, profileHash = s.dives[local.uuid]?.profileHash.orEmpty())
            touched += local.uuid
            tick()
        }
        for ((local, r) in plan.matched) {
            // Rapprochée : elle adopte l'uuid du site, rien n'est écrasé ni d'un côté ni de l'autre.
            val adopted = local.copy(uuid = r.uuid)
            state.saveDive(adopted, persist = false, touch = false)
            val hash = if (r.hasProfile && adopted.profile != null) SyncMapping.profileHash(adopted.profile) else ""
            setEntry(adopted, r, profileHash = hash)
            touched += adopted.uuid
            report.matchedDives++
            tick()
        }
        for (c in plan.conflicts) {
            when (decisions.conflictChoices[c.uuid] ?: ConflictChoice.LATER) {
                ConflictChoice.SITE -> {
                    val r = c.remote
                    if (c.dive != null) {
                        // La version du site l'emporte, y compris quand elle n'a pas de site.
                        val saved = applyRemote(c.dive, r, if (r.siteUuid == null) 0L else siteIdFor(r, c.dive))
                        setEntry(saved, r, profileHash = s.dives[saved.uuid]?.profileHash.orEmpty())
                        touched += saved.uuid
                    } else {
                        // Supprimée ici, modifiée là-bas : on garde la version du site, la plongée revient dans l'appli.
                        val saved = applyRemote(null, r, siteIdFor(r, null))
                        setEntry(saved, r, profileHash = "")
                        touched += saved.uuid
                    }
                    report.conflictsResolved++
                }
                ConflictChoice.APP -> {
                    val r = c.remote
                    if (c.dive != null) {
                        // La version de l'appli l'emporte entièrement : tout est renvoyé par PATCH (état synchronisé vide), avec une date neuve.
                        state.saveDive(c.dive, persist = false, touch = true)
                        val kept = state.dive(c.dive.id)!!
                        store.mutate { st ->
                            st.copy(dives = st.dives + (kept.uuid to SyncedDive(r.clientUpdatedAt, kept.updatedAt, JsonObject(emptyMap()), s.dives[kept.uuid]?.profileHash.orEmpty(), r.siteUuid != null)))
                        }
                    } else {
                        // Supprimée ici, modifiée là-bas, on garde la suppression : elle sera proposée comme les autres.
                        store.mutate { st -> st.copy(dives = st.dives + (c.uuid to st.dives.getValue(c.uuid).copy(serverClientUpdatedAt = r.clientUpdatedAt))) }
                    }
                    report.conflictsResolved++
                }
                ConflictChoice.LATER -> report.conflictsPending++
            }
            tick()
        }
        for ((local, r) in plan.remoteDeleted) {
            if (local.uuid in decisions.removeFromApp) {
                state.deleteDive(local.id)
                store.mutate { st -> st.copy(dives = st.dives - local.uuid, photos = st.photos.filterValues { it.diveUuid != local.uuid }) }
                report.removedFromApp++
            } else {
                // Gardée dans l'appli, à la demande de l'utilisateur : elle ne sera plus synchronisée.
                store.mutate { st -> st.copy(detached = st.detached + local.uuid, dives = st.dives - local.uuid) }
                report.keptDeletedOnSite++
            }
            tick()
        }
        for (d in plan.remoteDeletedKept) {
            store.mutate { st -> st.copy(detached = st.detached + d.uuid, dives = st.dives - d.uuid) }
            report.keptDeletedOnSite++
        }
        for (uuid in plan.remoteGone) {
            store.mutate { st -> st.copy(dives = st.dives - uuid, tombstones = st.tombstones - uuid, photos = st.photos.filterValues { it.diveUuid != uuid }) }
            tick()
        }
        state.persistDivesAndSites()
        store.flush()
    }

    /**
     * Le site local d'une plongée reçue : crée, rattache ou retrouve, et note l'état de synchro du site (jamais modifié par
     * l'appli). `null` si le site web ne donne même pas de nom : aucun site n'est inventé.
     */
    private fun materialize(res: SiteResolution, declined: Boolean): Long? {
        res.localId?.let { return it }
        // Le site vient peut-être d'arriver par une réunion appliquée juste avant.
        state.siteByUuid(res.canonicalUuid)?.let { return it.id }
        val link = res.link?.takeIf { !declined }
        val saved: DiveSite = if (link != null) {
            val j = res.json
            val received = SyncMapping.siteFromReceived(j, link.id, french)
            val located = if (link.latitude == null && link.longitude == null) link.withPosition(received.positionOrigin) else link
            val filled = located.copy(
                uuid = res.canonicalUuid,
                country = link.country.ifBlank { received.country },
                type = link.type ?: received.type,
                maxDepthMeters = link.maxDepthMeters ?: received.maxDepthMeters,
                description = link.description.ifBlank { received.description },
            )
            state.saveSite(filled, persist = false, touch = true)
            state.site(link.id)!!
        } else {
            if (res.json.str("name").isNullOrBlank()) return null
            val created = SyncMapping.siteFromReceived(res.json, state.newId(), french).copy(uuid = res.canonicalUuid)
            state.saveSite(created, persist = false, touch = false)
            state.site(created.id)!!
        }
        store.mutate { st ->
            val entry = SyncedSite(
                res.json.str("client_updated_at").orEmpty(), saved.updatedAt, SyncMapping.siteCard(saved),
                locked = true, descriptionSorted = true, revision = res.json.dbl("revision")?.toLong() ?: 0,
            )
            st.copy(sites = st.sites + (saved.uuid to entry))
        }
        return saved.id
    }

    private fun applyRemote(local: Dive?, r: RemoteDive, siteId: Long): Dive {
        val d = SyncMapping.applyReceived(local, r.json, siteId) { state.newId() }.copy(uuid = r.uuid, updatedAt = nowIso())
        state.saveDive(d, persist = false, touch = false)
        return state.dive(d.id)!!
    }

    private fun setEntry(d: Dive, r: RemoteDive, profileHash: String) {
        store.mutate { st ->
            st.copy(
                dives = st.dives + (d.uuid to SyncedDive(r.clientUpdatedAt, d.updatedAt, fieldsOf(d), profileHash, r.siteUuid != null)),
                tombstones = st.tombstones - d.uuid,
            )
        }
    }

    // ----- envoi -----

    private class PushResult(
        val status: String,
        val code: String?,
        val errors: Map<String, List<String>>,
        val resource: JsonObject?,
        val serverUuid: String?,
        /** Avertissement « position loin du site » : la distance annoncée par le serveur, en mètres. */
        val farMeters: Double?,
    )

    private fun mutation(entity: String, uuid: String, clientUpdatedAt: String, op: String, data: JsonObject?) = buildJsonObject {
        put("entity", entity)
        put("uuid", uuid)
        put("op", op)
        put("client_updated_at", clientUpdatedAt)
        if (data != null) put("data", data)
    }

    private suspend fun pushBatch(mutations: List<JsonObject>): Map<String, PushResult> {
        val body = buildJsonObject {
            put("device_id", store.deviceId())
            put("mutations", JsonArray(mutations))
        }
        val results = (client.send("POST", "/sync/push", body = body, timeoutMillis = 60_000).data as? JsonArray).objects()
        return results.associate { r ->
            r.str("uuid").orEmpty() to PushResult(
                status = r.str("status").orEmpty(),
                code = r.str("code"),
                errors = (r["errors"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content } },
                resource = r["resource"] as? JsonObject,
                serverUuid = r.str("server_uuid"),
                farMeters = (r["warnings"] as? JsonArray).objects().firstOrNull { it.str("code") == "far_from_site" }?.dbl("distance_m"),
            )
        }
    }

    private suspend fun sendSites(plan: SyncPlan) {
        var done = 0
        for (chunk in plan.sitesToSend.chunked(100)) {
            val sent = chunk.map { planned ->
                val site = state.site(planned.id) ?: planned
                // Un site proposé pour la première fois emporte l'historique de ses positions.
                val embedded = if (s.sites[site.uuid] == null) {
                    state.recordFirstProposal(site)
                    state.observations.filter { it.siteId == site.id && !it.retracted }.takeLast(50)
                } else {
                    emptyList()
                }
                SiteToSend(site, SyncMapping.apiInstant(site.updatedAt), embedded)
            }
            val results = pushBatch(sent.map { item ->
                val data = SyncMapping.withoutNulls(SyncMapping.siteCard(item.site))
                val observations = JsonArray(item.positions.map { it.toJson(state.dives, null) })
                // La clé « observations », même vide, annonce le contrat à jour : la description est alors volontaire.
                mutation("sites", item.site.uuid, item.at, "upsert", JsonObject(data + ("observations" to observations)))
            })
            for (item in sent) {
                val site = item.site
                val res = results[site.uuid]
                when (res?.status) {
                    "applied" -> {
                        val serverUuid = res.serverUuid ?: site.uuid
                        var current = state.site(site.id) ?: site
                        if (serverUuid != site.uuid) {
                            // Le serveur a remplacé ce site par un site existant très ressemblant : on adopte son uuid.
                            current = current.copy(uuid = serverUuid)
                            state.saveSite(current, persist = false, touch = false)
                            current = state.site(site.id)!!
                        }
                        val entry = SyncedSite(
                            res.resource?.str("client_updated_at") ?: item.at, current.updatedAt, SyncMapping.siteCard(current),
                            locked = serverUuid != site.uuid, descriptionSorted = true,
                        )
                        // Un site web d'une version antérieure ignore les positions : sans « revision », elles ne sont pas parties.
                        val received = res.resource?.str("revision") != null
                        val positions = if (received) item.positions.associate { it.uuid to it.signature(state.dives, serverUuid) } else emptyMap()
                        report.sentPositions += positions.size
                        if (!received && item.positions.isNotEmpty()) report.positionsRefused = true
                        store.mutate { st -> st.copy(sites = st.sites - site.uuid + (current.uuid to entry), observations = st.observations + positions) }
                        report.sentSites++
                        warnIfFar(current, res, replaced = serverUuid != site.uuid)
                    }
                    "conflict" -> { report.conflictsPending++; report.rejected += Rejection(site.name, "conflict") }
                    "rejected" -> {
                        report.rejected += Rejection(site.name, res.code ?: "rejected", res.errors)
                        // Site déjà validé : la synchro ne peut plus le modifier, inutile de réessayer.
                        if (res.code == "forbidden") {
                            val entry = SyncedSite("", site.updatedAt, SyncMapping.siteCard(site), locked = true, descriptionSorted = true)
                            store.mutate { st -> st.copy(sites = st.sites + (site.uuid to entry)) }
                        }
                        warnIfFar(site, res, replaced = false)
                    }
                    else -> report.rejected += Rejection(site.name, "no_result")
                }
                onProgress(SyncProgress(SyncPhase.SENDING_SITES, ++done, plan.sitesToSend.size))
            }
            state.persistDivesAndSites()
            store.flush()
        }
    }

    private class SiteToSend(val site: DiveSite, val at: String, val positions: List<Observation>)

    // ----- positions -----

    /** Les positions à envoyer pour les sites que le serveur connaît (ou [alsoSites], sur le point de lui être proposés). */
    private fun positionsToSend(alsoSites: Set<Long> = emptySet()): List<Pair<Observation, DiveSite>> = state.observations.mapNotNull { o ->
        val site = state.site(o.siteId) ?: return@mapNotNull null
        if (site.uuid !in s.sites && site.id !in alsoSites) return@mapNotNull null
        val sent = s.observations[o.uuid]
        // Retirée avant d'être partie : le serveur n'a rien à en savoir.
        if (o.retracted && sent == null) return@mapNotNull null
        if (sent == o.signature(state.dives, site.uuid)) null else o to site
    }

    private suspend fun sendPositions() {
        // Les sites refusés à l'instant restent inconnus du serveur : leurs positions attendent.
        val pending = positionsToSend()
        var done = 0
        for (chunk in pending.chunked(100)) {
            val results = try {
                pushBatch(chunk.map { (o, site) ->
                    // La correction ne se dit qu'à la création.
                    val facts = if (s.observations[o.uuid] != null) o.copy(replaces = emptyList()) else o
                    val data = if (o.retracted) null else facts.toJson(state.dives, site.uuid)
                    mutation("observations", o.uuid, SyncMapping.apiInstant(o.updatedAt), if (o.retracted) "delete" else "upsert", data)
                })
            } catch (e: ApiError) {
                // Un site web d'une version antérieure refuse tout le lot : le reste de la synchro continue.
                if (e.status != 422) throw e
                report.positionsRefused = true
                return
            }
            for ((o, site) in chunk) {
                val res = results[o.uuid]
                if (res?.status == "applied") {
                    store.mutate { st -> st.copy(observations = st.observations + (o.uuid to o.signature(state.dives, site.uuid))) }
                    report.sentPositions++
                    res.farMeters?.let { report.farSites += FarSite(site.name, it) }
                } else {
                    report.rejected += Rejection(site.name, res?.code ?: "no_result", res?.errors.orEmpty())
                }
                onProgress(SyncProgress(SyncPhase.SENDING_SITES, ++done, pending.size))
            }
            store.flush()
        }
    }

    // ----- sites changés sur le serveur -----

    /** Demande au serveur ceux de mes sites qui ont changé (500 à la fois), et ce qui serait montré dans l'aperçu. */
    private suspend fun readSiteUpdates(): Pair<List<SiteUpdate>, List<SiteChange>> {
        val known = state.sites.mapNotNull { site -> s.sites[site.uuid]?.let { site to it.revision } }
        val updates = ArrayList<SiteUpdate>()
        val changes = ArrayList<SiteChange>()
        val parentNames = HashMap<String, String>()
        for (chunk in known.chunked(500)) {
            val body = buildJsonObject {
                put("sites", buildJsonArray { chunk.forEach { (site, revision) -> add(buildJsonObject { put("uuid", site.uuid); put("revision", revision) }) } })
            }
            val rows = try {
                (client.send("POST", "/sites/refresh", body = body).data as? JsonArray).objects()
            } catch (e: ApiError) {
                // Un site web d'une version antérieure ne connaît pas cette adresse.
                if (e.status == 404 || e.status == 405) return updates to changes
                throw e
            }
            for (row in rows) {
                val uuid = row.str("uuid") ?: continue
                val local = state.siteByUuid(uuid) ?: continue
                val parent = row.str("parent_uuid").orEmpty()
                val parentName = if (parent.isEmpty()) "" else parentNames[parent]
                    ?: (state.siteByUuid(parent)?.name ?: remoteSiteName(parent)).also { parentNames[parent] = it }
                updates += SiteUpdate(uuid, row, parentName)
                if (row.str("status") == "merged") {
                    val target = row["merged_into"] as? JsonObject
                    if (target != null && uuid !in s.declinedMerges) changes += SiteChange(SiteChangeKind.MERGE, uuid, local.name, target.str("name").orEmpty())
                    continue
                }
                val name = row.str("name").orEmpty()
                if (row.str("confidence") == "confirmed" && name.isNotBlank() && name != local.name) {
                    changes += SiteChange(SiteChangeKind.RENAME, uuid, local.name, name)
                }
                val published = publishedPosition(row)
                val lat = local.latitude
                val lon = local.longitude
                if (published != null && lat != null && lon != null && distanceMeters(lat, lon, published.latitude, published.longitude) > 1.0) {
                    changes += SiteChange(SiteChangeKind.POSITION, uuid, local.name)
                }
            }
        }
        return updates to changes
    }

    private suspend fun remoteSiteName(uuid: String): String = try {
        (client.get("/sites/$uuid").data as? JsonObject)?.str("name").orEmpty()
    } catch (e: ApiError) {
        if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
        ""
    }

    /** La position à afficher d'après le serveur : la sienne, seulement quand au moins deux plongeurs concordent. */
    private fun publishedPosition(row: JsonObject): PositionOrigin? {
        if (row.str("confidence") != "probable" && row.str("confidence") != "confirmed") return null
        val center = row["center"] as? JsonObject ?: return null
        return positionFrom(center.dbl("latitude"), center.dbl("longitude"), PositionMethod.RECEIVED)
    }

    /**
     * Pour un site sans position ici : celle du serveur, même à confirmer. Après un effacement, la mienne ne doit pas revenir :
     * seule une position sur laquelle les plongeurs concordent la remplace, une fois mes retraits partis.
     */
    private fun positionToFill(siteId: Long, row: JsonObject): PositionOrigin? {
        val erased = state.observations.filter { it.siteId == siteId && it.retracted }
        if (erased.isEmpty()) {
            val center = row["center"] as? JsonObject
            return positionFrom(center?.dbl("latitude"), center?.dbl("longitude"), PositionMethod.RECEIVED)
        }
        val uuid = state.site(siteId)?.uuid.orEmpty()
        val waiting = erased.any { o -> s.observations[o.uuid].let { it != null && it != o.signature(state.dives, uuid) } }
        return if (waiting) null else publishedPosition(row)
    }

    private fun applySiteUpdates(plan: SyncPlan, decisions: SyncDecisions) {
        val proposed = plan.siteChanges.map { it.id }.toSet()
        fun accepted(kind: SiteChangeKind, uuid: String) = "$kind:$uuid".let { it in proposed && it !in decisions.declinedChanges }
        for (update in plan.siteUpdates) {
            val local = state.siteByUuid(update.uuid) ?: continue
            val entry = s.sites[update.uuid] ?: continue
            val row = update.row
            val revision = row.dbl("revision")?.toLong() ?: entry.revision
            if (row.str("status") == "merged") {
                val target = row["merged_into"] as? JsonObject
                if (target != null && accepted(SiteChangeKind.MERGE, update.uuid)) {
                    mergeFromServer(local, target)
                    report.siteChangesApplied++
                } else {
                    val declined = "${SiteChangeKind.MERGE}:${update.uuid}" in decisions.declinedChanges
                    store.mutate { st ->
                        st.copy(
                            sites = st.sites + (update.uuid to entry.copy(revision = revision)),
                            declinedMerges = if (declined) st.declinedMerges + update.uuid else st.declinedMerges,
                        )
                    }
                }
                continue
            }
            val name = row.str("name").orEmpty()
            val renamed = accepted(SiteChangeKind.RENAME, update.uuid)
            val moved = accepted(SiteChangeKind.POSITION, update.uuid)
            val newName = if (renamed) name else local.name
            var site = local.copy(
                name = newName,
                // L'orthographe d'avant et celles du serveur restent cherchables.
                otherNames = (local.otherNames + local.name + name + SyncMapping.serverNames(row)).filter { it.isNotBlank() && it != newName }.distinct(),
                confidence = row.str("confidence").orEmpty(),
                parentUuid = row.str("parent_uuid").orEmpty(),
                parentName = update.parentName,
            )
            if (moved) {
                publishedPosition(row)?.let { site = site.withPosition(it) }
            } else if (site.latitude == null) {
                positionToFill(local.id, row)?.let { site = site.withPosition(it) }
            }
            if (renamed) report.siteChangesApplied++
            if (moved) report.siteChangesApplied++
            state.saveSite(site, persist = false, touch = false)
            // Reçu : le site n'apparaît pas « modifié » et ne repart pas.
            val fields = if (renamed) JsonObject(entry.fields + ("name" to JsonPrimitive(newName))) else entry.fields
            store.mutate { st -> st.copy(sites = st.sites + (update.uuid to entry.copy(revision = revision, fields = fields))) }
        }
        state.persistDivesAndSites()
        store.flush()
    }

    /** Le serveur a réuni mon site avec [target] : les deux n'en font plus qu'un, notes et anciens noms compris. */
    private fun mergeFromServer(local: DiveSite, target: JsonObject) {
        val targetUuid = target.str("uuid") ?: return
        val received = SyncMapping.siteFromReceived(target, 0, french)
        val existing = state.siteByUuid(targetUuid)?.takeIf { it.id != local.id }
        // Les plongées à jour avant la réunion le restent : elle vient du serveur.
        val clean = state.dives.filter { d -> d.siteId == local.id && s.dives[d.uuid]?.let { !isDirty(d, it) } == true }.map { it.id }
        val keptId = if (existing != null) {
            state.mergeSites(existing.id, setOf(local.id))
            existing.id
        } else {
            state.saveSite(local.copy(uuid = targetUuid), persist = false, touch = false)
            local.id
        }
        val kept = state.site(keptId)!!
        val newName = if (received.confidence == "confirmed" && received.name.isNotBlank()) received.name else kept.name
        var site = kept.copy(
            name = newName,
            otherNames = (kept.otherNames + kept.name + local.name + received.name + received.otherNames)
                .filter { it.isNotBlank() && it != newName }.distinct(),
            confidence = received.confidence,
        )
        // Une position que j'ai effacée ne revient pas par la réunion.
        val fill = site.latitude == null && state.observations.none { it.siteId == keptId && it.retracted }
        if (received.confidence == "probable" || received.confidence == "confirmed" || fill) {
            received.positionOrigin?.let { site = site.withPosition(it) }
        }
        state.saveSite(site, persist = false, touch = false)
        val saved = state.site(keptId)!!
        store.mutate { st ->
            val entry = SyncedSite(
                target.str("client_updated_at").orEmpty(), saved.updatedAt, SyncMapping.siteCard(saved),
                locked = true, descriptionSorted = true, revision = target.dbl("revision")?.toLong() ?: 0,
            )
            st.copy(sites = st.sites - local.uuid + (targetUuid to entry))
        }
        for (id in clean) {
            val d = state.dive(id) ?: continue
            val synced = s.dives[d.uuid] ?: continue
            val fields = JsonObject(synced.fields + ("site_uuid" to JsonPrimitive(targetUuid)))
            store.mutate { st -> st.copy(dives = st.dives + (d.uuid to synced.copy(fields = fields, localUpdatedAt = d.updatedAt))) }
        }
    }

    /** Le serveur a changé le site d'une plongée que je n'ai pas modifiée, sans changer sa date. */
    private fun siteMovedByServer(local: Dive, synced: SyncedDive, r: RemoteDive): Boolean {
        val before = synced.fields.str("site_uuid") ?: return false
        val now = r.siteUuid ?: return false
        return synced.serverHasSite == true && now != before && before !in s.declinedMerges &&
            MappingSame.instant(r.clientUpdatedAt, synced.serverClientUpdatedAt) && !isDirty(local, synced)
    }

    /**
     * Signale un site que SubAtlas.com place loin d'ici : soit il le dit (coordonnées envoyées à plus de 3 km), soit il a
     * remplacé mon site par un autre situé à plus de [GeoRules.FAR_SITE_METERS] de la position que j'en connais.
     */
    private fun warnIfFar(site: DiveSite, res: PushResult, replaced: Boolean) {
        res.farMeters?.let { report.farSites += FarSite(site.name, it); return }
        if (!replaced) return
        val here = site.positionNow() ?: return
        val resource = res.resource ?: return
        // « center » : la position publiée du site ; `latitude`/`longitude` peuvent être celles que je viens d'envoyer.
        val there = resource["center"] as? JsonObject ?: resource
        val lat = there.dbl("latitude") ?: return
        val lon = there.dbl("longitude") ?: return
        val meters = distanceMeters(here.latitude, here.longitude, lat, lon)
        if (meters > GeoRules.FAR_SITE_METERS) report.farSites += FarSite(site.name, meters)
    }

    private suspend fun sendDives(plan: SyncPlan, keptApp: List<Dive>) {
        val updates = plan.updatedDives + keptApp
        val total = plan.newDives.size + updates.size
        var done = 0
        for (chunk in plan.newDives.chunked(100)) {
            val sent = chunk.map { d -> Triple(d, SyncMapping.apiInstant(d.updatedAt), fieldsOf(d)) }
            val results = pushBatch(sent.map { (d, at, f) -> mutation("dives", d.uuid, at, "upsert", SyncMapping.withoutNulls(f)) })
            for ((d, at, fields) in sent) {
                val res = results[d.uuid]
                when (res?.status) {
                    "applied" -> {
                        store.mutate { st -> st.copy(dives = st.dives + (d.uuid to SyncedDive(res.resource?.str("client_updated_at") ?: at, d.updatedAt, fields, "", fields.str("site_uuid") != null))) }
                        report.sentDives++
                    }
                    "conflict" -> { report.conflictsPending++; report.rejected += Rejection(label(d), "conflict") }
                    "rejected" -> report.rejected += Rejection(label(d), res.code ?: "rejected", res.errors)
                    else -> report.rejected += Rejection(label(d), "no_result")
                }
                onProgress(SyncProgress(SyncPhase.SENDING_DIVES, ++done, total))
            }
            store.flush()
        }
        for (d in updates) {
            val entry = s.dives[d.uuid] ?: continue
            val now = fieldsOf(d)
            val patch = JsonObject(now.filter { (k, v) -> entry.fields[k] != v })
            val at = SyncMapping.apiInstant(d.updatedAt)
            val body = JsonObject(patch + ("client_updated_at" to JsonPrimitive(at)))
            try {
                val resp = client.send("PATCH", "/dives/${d.uuid}", body = body)
                val resource = resp.data as? JsonObject
                // Le site n'est connu du serveur que s'il vient de partir, ou s'il l'avait déjà.
                val hasSite = if ("site_uuid" in patch) now.str("site_uuid") != null else entry.serverHasSite
                store.mutate { st -> st.copy(dives = st.dives + (d.uuid to entry.copy(serverClientUpdatedAt = resource?.str("client_updated_at") ?: at, localUpdatedAt = d.updatedAt, fields = now, serverHasSite = hasSite))) }
                report.sentDives++
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                report.rejected += Rejection(label(d), e.code, e.errors)
            }
            onProgress(SyncProgress(SyncPhase.SENDING_DIVES, ++done, total))
            if (done % 20 == 0) store.flush()
        }
        store.flush()
    }

    // ----- courbes -----

    private suspend fun transferProfiles(plan: SyncPlan) {
        val toReceive = (plan.incomingNew.map { it } + plan.incomingUpdate.map { it.second } + plan.matched.map { it.second } + plan.refreshOnly.map { it.second } +
            plan.conflicts.filter { it.uuid in touched }.map { it.remote }).filter { it.hasProfile }
        var done = 0
        val total = toReceive.size + plan.newDives.size + plan.updatedDives.size + plan.matched.size
        // Reçues : seulement si la plongée locale n'a pas de courbe (une courbe locale n'est jamais remplacée).
        for (r in toReceive) {
            val d = state.diveByUuid(r.uuid)
            if (d != null && d.profile == null && r.uuid in touched) {
                try {
                    val data = client.get("/dives/${r.uuid}/profile/full").data as? JsonObject
                    val profile = data?.let(SyncMapping::profileFromReceived)
                    if (profile != null) {
                        val withProfile = d.copy(profile = profile)
                        state.saveDive(withProfile, persist = false, touch = false)
                        val saved = state.dive(d.id)!!
                        val entry = s.dives[saved.uuid]
                        if (entry != null) {
                            // L'activité et la durée dépendent de la courbe : on les remet à jour dans l'état synchronisé, sans masquer le reste.
                            val now = fieldsOf(saved)
                            val merged = JsonObject(entry.fields + now.filterKeys { it == "activity" || it == "duration_seconds" })
                            store.mutate { st -> st.copy(dives = st.dives + (saved.uuid to entry.copy(fields = merged, profileHash = SyncMapping.profileHash(profile)))) }
                        }
                        report.profilesReceived++
                    }
                } catch (e: ApiError) {
                    if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                }
            }
            onProgress(SyncProgress(SyncPhase.PROFILES, ++done, total))
        }
        // Envoyées : seulement si elles ont changé depuis la dernière fois (empreinte).
        for (d in state.dives) {
            val entry = s.dives[d.uuid] ?: continue
            val profile = d.profile ?: continue
            if (d.uuid in s.detached) continue
            val twin = plan.matched.firstOrNull { it.first.id == d.id }
            if (twin != null && twin.second.hasProfile) continue
            val body = SyncMapping.profileBody(profile) ?: continue
            val hash = SyncMapping.profileHash(profile)
            if (hash == entry.profileHash) continue
            if (d.uuid in plan.conflicts.map { it.uuid }) continue
            try {
                client.send("PUT", "/dives/${d.uuid}/profile", body = body, timeoutMillis = 90_000)
                store.mutate { st -> st.copy(dives = st.dives + (d.uuid to entry.copy(profileHash = hash))) }
                report.profilesSent++
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                report.rejected += Rejection(label(d) + " (courbe)", e.code, e.errors)
            }
            onProgress(SyncProgress(SyncPhase.PROFILES, ++done, total))
        }
        store.flush()
    }

    // ----- photos -----

    private suspend fun transferPhotos(plan: SyncPlan, decisions: SyncDecisions) {
        var done = 0
        val total = plan.photosToReceive + plan.photosToSend + plan.photosToRemove.size
        val blocked = plan.conflicts.map { it.uuid }.toSet()

        // Reprise : un envoi interrompu au mauvais moment est retrouvé sur le site au lieu d'être refait.
        for ((photoId, diveUuid) in s.pendingPhotos.toMap()) {
            val photo = state.diveByUuid(diveUuid)?.photos?.firstOrNull { it.id == photoId }
            if (photo != null) {
                val listed = listPhotos(diveUuid)
                val known = s.photos.values.map { it.serverUuid }.toSet()
                val found = listed.firstOrNull { it.str("uuid") !in known && it.dbl("width")?.toInt() == photo.width && it.dbl("height")?.toInt() == photo.height }
                found?.str("uuid")?.let { u -> store.mutate { st -> st.copy(photos = st.photos + (photoId to SyncedPhoto(u, diveUuid))) } }
            }
            store.mutate { st -> st.copy(pendingPhotos = st.pendingPhotos - photoId) }
        }
        store.flush()

        // Reçues : les photos du site que l'appli ne connaît pas.
        for (r in (plan.incomingNew + plan.incomingUpdate.map { it.second } + plan.matched.map { it.second } + plan.refreshOnly.map { it.second })) {
            if (r.uuid !in touched || r.photosCount == 0) continue
            val d = state.diveByUuid(r.uuid) ?: continue
            if (d.photos.count { it.id in s.photos } >= r.photosCount) continue
            val known = s.photos.values.map { it.serverUuid }.toSet()
            for (p in listPhotos(r.uuid)) {
                val uuid = p.str("uuid") ?: continue
                if (uuid in known) continue
                val full = download(p.str("url"))
                if (full == null) { report.rejected += Rejection(label(d) + " (photo)", "download"); continue }
                val thumb = download(p.str("thumb_url")) ?: full
                val photo = DivePhoto(id = uuid, width = p.dbl("width")?.toInt() ?: 0, height = p.dbl("height")?.toInt() ?: 0)
                if (state.addSyncedPhoto(d.id, photo, full, thumb)) {
                    store.mutate { st -> st.copy(photos = st.photos + (uuid to SyncedPhoto(uuid, d.uuid))) }
                    report.photosReceived++
                }
                onProgress(SyncProgress(SyncPhase.PHOTOS, ++done, total))
            }
            store.flush()
        }
        state.persistDivesAndSites()

        // Envoyées : les photos de l'appli pas encore sur le site.
        for (d in state.dives) {
            if (d.uuid in blocked || d.uuid in s.detached || s.dives[d.uuid] == null) continue
            for (p in d.photos) {
                if (p.id in s.photos) continue
                val bytes = state.photoBytes(p, thumb = false) ?: continue
                store.update { st -> st.copy(pendingPhotos = st.pendingPhotos + (p.id to d.uuid)) }
                try {
                    val body = Multipart.build(listOf(MultipartPart("photo", bytes, "photo.jpg", "image/jpeg")))
                    val resp = client.postMultipart("/dives/${d.uuid}/photos", body)
                    val uuid = ((resp.data as? JsonArray).objects().firstOrNull())?.str("uuid")
                    if (uuid != null) {
                        store.update { st -> st.copy(photos = st.photos + (p.id to SyncedPhoto(uuid, d.uuid)), pendingPhotos = st.pendingPhotos - p.id) }
                        report.photosSent++
                    }
                } catch (e: ApiError) {
                    store.update { st -> st.copy(pendingPhotos = st.pendingPhotos - p.id) }
                    if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                    report.rejected += Rejection(label(d) + " (photo)", e.code, e.errors)
                }
                onProgress(SyncProgress(SyncPhase.PHOTOS, ++done, total))
            }
        }

        // Retirées dans l'appli : retirées du site, sur confirmation de l'aperçu.
        if (decisions.removePhotosFromSite) {
            for (photoId in plan.photosToRemove) {
                val entry = s.photos[photoId] ?: continue
                try {
                    client.send("DELETE", "/photos/${entry.serverUuid}")
                } catch (e: ApiError) {
                    if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                    if (e.status != 404) { report.rejected += Rejection("photo", e.code, e.errors); continue }
                }
                store.mutate { st -> st.copy(photos = st.photos - photoId) }
                report.photosRemoved++
                onProgress(SyncProgress(SyncPhase.PHOTOS, ++done, total))
            }
            store.flush()
        }
    }

    private suspend fun listPhotos(diveUuid: String): List<JsonObject> =
        try { (client.get("/dives/$diveUuid/photos").data as? JsonArray).objects() } catch (e: ApiError) {
            if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
            emptyList()
        }

    private suspend fun download(url: String?): ByteArray? =
        if (url.isNullOrBlank()) null else try { client.getBytes(url).body.takeIf { it.isNotEmpty() } } catch (e: ApiError) {
            if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
            null
        }

    // ----- suppressions -----

    private suspend fun deleteOnSite(plan: SyncPlan, decisions: SyncDecisions) {
        var done = 0
        for (del in plan.localDeleted) {
            if (del.uuid !in decisions.deleteFromSite) {
                // Refusée : la plongée reste sur le site, on ne la reproposera pas.
                store.mutate { st -> st.copy(tombstones = st.tombstones + (del.uuid to Tombstone(nowIso(), declined = true))) }
                continue
            }
            try {
                client.send("DELETE", "/dives/${del.uuid}")
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                if (e.status != 404 && e.status != 410) { report.rejected += Rejection(del.date + " " + del.siteName, e.code, e.errors); continue }
            }
            store.mutate { st -> st.copy(dives = st.dives - del.uuid, tombstones = st.tombstones - del.uuid, photos = st.photos.filterValues { it.diveUuid != del.uuid }) }
            report.deletedFromSite++
            onProgress(SyncProgress(SyncPhase.DELETING, ++done, plan.localDeleted.size))
        }
        store.flush()
    }
}

/** Comparaison de dates sans dépendre de leur écriture (alias court pour la lisibilité de [SyncEngine]). */
private object MappingSame {
    fun instant(a: String, b: String) = SyncMapping.sameInstant(a, b)
}
