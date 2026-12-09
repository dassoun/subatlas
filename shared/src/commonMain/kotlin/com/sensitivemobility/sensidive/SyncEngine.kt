package com.sensitivemobility.sensidive

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.time.Instant

/** Plongées reçues et locales rapprochées si elles sont du même jour, à cette tolérance de début et de profondeur max. */
internal const val MATCH_MINUTES = 60
internal const val MATCH_DEPTH_METERS = 0.3

/**
 * Une synchronisation avec Sensidive.com. Deux temps :
 *  1. [prepare] lit le site (GET seulement) et construit l'aperçu, sans rien modifier ;
 *  2. [execute], après confirmation : applique la réception (sites puis plongées), envoie (sites puis plongées), puis les courbes,
 *     les photos et les suppressions (les sites supprimés en dernier, comme le serveur les traite).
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
        val unverified = s.lastAccount.isNotBlank() && s.accountUuid.isBlank()
        var full = unverified || s.cursor.isBlank()
        // La visibilité des plongées déjà synchronisées n'a jamais été lue : tout est relu, une fois. Idem pour retrouver les
        // photos laissées sur le site quand le réglage pour les recevoir était coupé.
        var everything = full || !s.visibilityRead || (s.photosSkipped && s.prefs.receivePhotos)
        val fetched = try {
            fetchChanges(if (everything) "" else s.cursor)
        } catch (e: ApiError) {
            // Curseur périmé : on repart d'une synchro complète.
            if (e.code == "gone" && !everything) { full = true; everything = true; fetchChanges("") } else throw e
        }
        if (unverified) verifyAccount(fetched)
        noteVisibility(fetched.dives.map { it.json })
        if (everything) store.update { it.copy(visibilityRead = true) }
        val remotes = fetched.dives.filter { it.status == "complete" }

        val incomingNew = ArrayList<RemoteDive>()
        val incomingUpdate = ArrayList<Pair<Dive, RemoteDive>>()
        val refreshOnly = ArrayList<Pair<Dive, RemoteDive>>()
        val matched = ArrayList<Pair<Dive, RemoteDive>>()
        val conflicts = ArrayList<SyncConflict>()
        val remoteDeleted = ArrayList<Pair<Dive, RemoteDive>>()
        val remoteDeletedKept = ArrayList<Dive>()
        val remoteGone = ArrayList<String>()
        val siteMoves = ArrayList<Pair<Dive, RemoteDive>>()
        val morePhotos = ArrayList<RemoteDive>()
        val prefs = s.prefs
        val syncedPhotos = s.photos.values.groupingBy { it.diveUuid }.eachCount()
        // Les photos retirées d'ici seulement comptent comme connues : elles sont toujours sur le site, mais ne reviennent pas.
        val awayPhotos = s.photos.values.filter { it.removedHere }.groupingBy { it.diveUuid }.eachCount()

        val taken = HashSet<Long>() // plongées locales déjà rapprochées
        val fuzzyPool = state.dives.filter { it.uuid !in s.dives && it.uuid !in s.detached }.toMutableList()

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
                } else if (!MappingSame.instant(r.clientUpdatedAt, synced.serverClientUpdatedAt)) {
                    val dirty = isDirty(local, synced)
                    val after = SyncMapping.applyReceived(local, r.json, local.siteId) { 0L }
                    val unchanged = SyncMapping.diveFields(after, r.siteUuid) == fieldsOf(local)
                    when {
                        unchanged -> refreshOnly += local to r
                        dirty -> conflicts += SyncConflict(uuid, local, r, ConflictKind.BOTH_EDITED, appWins = isAfter(local.updatedAt, r.clientUpdatedAt))
                        else -> incomingUpdate += local to r
                    }
                } else {
                    // Sans nouvelle date, le site peut avoir ajouté des photos…
                    if (r.photosCount > (syncedPhotos[uuid] ?: 0)) morePhotos += r
                    // … ou, par le remplacement ou la suppression d'un site côté web, changé la plongée de site.
                    if (siteMovedByServer(local, synced, r)) siteMoves += local to r
                }
                continue
            }
            // Inconnue du fichier de synchro : notre propre envoi interrompu, ou plongée du carnet déjà importée sur le site.
            if (local != null) { matched += local to r; taken += local.id; fuzzyPool.removeAll { it.id == local.id }; continue }
            val twin = findMatch(r, fuzzyPool)
            if (twin != null) { matched += twin to r; taken += twin.id; fuzzyPool.removeAll { it.id == twin.id }; continue }
            incomingNew += r
        }

        val (changed, silentSites) = classifySites(fetched.sites)
        val receivedDives = incomingNew + incomingUpdate.map { it.second } + matched.map { it.second } + conflicts.map { it.remote }
        val incomingSites = changed + missingSites(receivedDives, changed)

        // À envoyer.
        val matchedIds = matched.map { it.first.id }.toSet()
        val conflictUuids = conflicts.map { it.uuid }.toSet()
        val blocked = conflictUuids + remoteDeleted.map { it.first.uuid } + remoteDeletedKept.map { it.uuid }
        val newDives = state.dives.filter { it.uuid !in s.dives && it.uuid !in s.detached && it.id !in matchedIds }
        val updatedDives = state.dives.filter { d ->
            d.uuid !in blocked && d.uuid !in s.detached && s.dives[d.uuid]?.let { isDirty(d, it) } == true
        }
        val sitesToSend = sitesToSend(incomingSites, silentSites)
        // Les suppressions à montrer : celles de sites que le serveur connaît. Les autres partent sans effet.
        val remoteLive = fetched.sites.filterNot { it.deleted }.mapTo(HashSet()) { it.uuid }
        val restored = incomingSites.mapTo(HashSet()) { it.remote.uuid }
        val siteDeletions = state.siteDeletions.filter { it.uuid !in restored && (it.uuid in s.sites || it.uuid in remoteLive) }

        val localUuids = state.dives.map { it.uuid }.toSet()
        val localDeleted = s.dives.keys
            .filter { it !in localUuids && it !in s.detached && s.tombstones[it]?.declined != true && it !in conflictUuids && it !in remoteGone }
            .map { uuid ->
                val f = s.dives[uuid]!!.fields
                LocalDeletion(uuid, f.str("started_at").orEmpty().take(10), state.siteByUuid(f.str("site_uuid").orEmpty())?.name.orEmpty())
            }

        val localPhotoIds = state.dives.flatMap { d -> d.photos.map { it.id } }.toSet()
        val photoRemovals = s.photos
            .filter { (id, p) -> !p.removedHere && id !in localPhotoIds && p.diveUuid in localUuids && p.diveUuid !in s.detached }
            .entries.groupBy({ it.value.diveUuid }, { it.key })
            .map { (diveUuid, ids) ->
                val dive = state.diveByUuid(diveUuid)
                PhotoRemoval(diveUuid, dive?.date.orEmpty(), dive?.let { state.site(it.siteId)?.name }.orEmpty(), ids)
            }
        val remoteDeletedItems = remoteDeleted.map { (d, _) -> LocalDeletion(d.uuid, d.date, state.site(d.siteId)?.name.orEmpty()) }

        val syncable = state.dives.filter { it.uuid !in s.detached && it.uuid !in blocked }
        val profilesToSend = syncable.count { d ->
            val p = d.profile ?: return@count false
            val entry = s.dives[d.uuid]
            val twin = matched.firstOrNull { it.first.id == d.id }
            if (twin != null) !twin.second.hasProfile && SyncMapping.profileBody(p) != null
            else SyncMapping.profileBody(p) != null && SyncMapping.profileHash(p) != entry?.profileHash.orEmpty()
        }
        val photosUnsent = syncable.sumOf { d -> unsentPhotos(d).size }
        val receiving = incomingNew.map { null as Dive? to it } + incomingUpdate + matched + refreshOnly
        val profilesToReceive = receiving.count { (d, r) -> r.hasProfile && d?.profile == null }
        val photosAvailable = receiving.sumOf { (d, r) ->
            val known = (d?.photos?.count { it.id in s.photos } ?: 0) + (awayPhotos[r.uuid] ?: 0)
            (r.photosCount - known).coerceAtLeast(0)
        } + morePhotos.sumOf { it.photosCount - (syncedPhotos[it.uuid] ?: 0) }
        // Les réglages : photos qui ne partent pas, ou qui ne viennent pas. Elles restent où elles sont, sans rien demander.
        val photosToSend = if (prefs.sendPhotos) photosUnsent else 0
        val photosToReceive = if (prefs.receivePhotos) photosAvailable else 0
        val publication = if (prefs.sendPhotos) publicationNeeded(syncable, matched) else emptySet()

        return SyncPlan(
            fullResync = full, cursor = fetched.cursor,
            incomingNew = incomingNew, incomingUpdate = incomingUpdate, refreshOnly = refreshOnly, matched = matched,
            conflicts = conflicts, remoteDeleted = remoteDeleted, remoteDeletedItems = remoteDeletedItems,
            remoteDeletedKept = remoteDeletedKept, remoteGone = remoteGone,
            localDeleted = localDeleted, incomingSites = incomingSites, silentSites = silentSites, siteDeletions = siteDeletions,
            siteMoves = siteMoves,
            newDives = newDives, updatedDives = updatedDives, sitesToSend = sitesToSend, photoRemovals = photoRemovals,
            profilesToSend = profilesToSend, photosToSend = photosToSend,
            profilesToReceive = profilesToReceive, photosToReceive = photosToReceive,
            publication = publication, morePhotos = if (prefs.receivePhotos) morePhotos else emptyList(),
            photosHeldBack = photosUnsent - photosToSend, photosLeftOnSite = photosAvailable - photosToReceive,
        )
    }

    /** La visibilité que le site donne à ces plongées, reprise telle quelle, que leur date ait changé ou non. */
    private fun noteVisibility(dives: List<JsonObject>) {
        if (dives.isEmpty()) return
        store.update { st ->
            val all = HashMap(st.visibility)
            for (r in dives) {
                val uuid = r.str("uuid") ?: continue
                val value = r.str("visibility")
                if (r.str("deleted_at") != null || value == null) all.remove(uuid)
                else all[uuid] = ServerVisibility(value, r.str("visibility_locked").orEmpty())
            }
            st.copy(visibility = all)
        }
    }

    /**
     * Les plongées dont des photos vont partir et que cela rendrait publiques. Une plongée pas encore sur le site y prendra
     * la visibilité par défaut du compte ; une visibilité inconnue se demande aussi.
     */
    /**
     * Les photos d'une plongée qui peuvent partir : pas encore sur le site, et dont l'image est bien sur ce téléphone. Une photo dont
     * le fichier manque (références venues d'une sauvegarde importée) ne peut pas être envoyée : elle n'est ni comptée, ni cause
     * d'une question sur la publication.
     */
    private fun unsentPhotos(d: Dive): List<DivePhoto> = d.photos.filter { it.id !in s.photos && state.hasPhotoFile(it) }

    private suspend fun publicationNeeded(syncable: List<Dive>, matched: List<Pair<Dive, RemoteDive>>): Set<String> {
        val twins = matched.associate { (d, r) -> d.id to r.uuid }
        var accountDefault: ServerVisibility? = null
        val needed = HashSet<String>()
        for (d in syncable) {
            if (unsentPhotos(d).isEmpty()) continue
            // Une plongée rapprochée prendra l'identifiant de sa jumelle du site.
            val uuid = twins[d.id] ?: d.uuid
            val visibility = if (uuid in s.dives || d.id in twins) s.visibility[uuid] else {
                accountDefault ?: ServerVisibility((client.get("/me").data as? JsonObject)?.str("default_dive_visibility").orEmpty())
                    .also { accountDefault = it }
            }
            if (visibility?.needsConsent != false) needed += uuid
        }
        return needed
    }

    /**
     * L'état enregistré ne dit pas de quel compte il vient (le compte a pu être recréé sous le même nom). D'après la lecture
     * complète [everything], suppressions comprises : ce que ce compte ne connaît pas est oublié et repartira ; le reste est
     * gardé, rien n'est envoyé deux fois. L'identifiant du compte est ensuite noté.
     */
    private suspend fun verifyAccount(everything: Fetched) {
        val uuid = (client.get("/me").data as? JsonObject)?.str("uuid")?.takeIf { it.isNotBlank() }
            ?: throw ApiError(200, "bad_response", "compte sans identifiant")
        val dives = everything.dives.mapTo(HashSet()) { it.uuid }
        val sites = everything.sites.mapTo(HashSet()) { it.uuid }
        state.siteDeletions.map { it.uuid }.filter { it !in sites }.forEach { state.forgetSiteDeletion(it) }
        store.update { st ->
            st.copy(
                accountUuid = uuid,
                cursor = "",
                dives = st.dives.filterKeys { it in dives },
                sites = st.sites.filterKeys { it in sites },
                photos = st.photos.filterValues { it.diveUuid in dives },
                pendingPhotos = st.pendingPhotos.filterValues { it in dives },
                detached = st.detached.filterTo(HashSet()) { it in dives },
                tombstones = st.tombstones.filterKeys { it in dives },
                visibility = st.visibility.filterKeys { it in dives },
            )
        }
    }

    /** Lit toutes les pages du flux (200 éléments par entité) à partir de [since] (vide : synchro complète). */
    internal suspend fun fetchChanges(since: String): Fetched {
        val dives = LinkedHashMap<String, RemoteDive>()
        val sites = LinkedHashMap<String, RemoteSite>()
        var cursor = since
        var pages = 0
        while (pages++ < 5000) {
            val query = buildList {
                add("entities" to "dives,sites")
                add("limit" to "200")
                if (cursor.isNotBlank()) add("since" to cursor)
            }
            val body = client.get("/sync/changes", query).json as? JsonObject ?: throw ApiError(200, "bad_response", "réponse illisible")
            val changes = body["changes"] as? JsonObject
            (changes?.get("dives") as? JsonArray).objects().map(::RemoteDive).filter { it.uuid.isNotBlank() }.forEach { dives[it.uuid] = it }
            (changes?.get("sites") as? JsonArray).objects().map(::RemoteSite).filter { it.uuid.isNotBlank() }.forEach { sites[it.uuid] = it }
            cursor = body.str("cursor") ?: cursor
            onProgress(SyncProgress(SyncPhase.READING, dives.size + sites.size))
            if (body.str("has_more") != "true") break
        }
        return Fetched(dives.values.toList(), sites.values.toList(), cursor)
    }

    private fun siteDirty(site: DiveSite) = s.sites[site.uuid]?.let { SyncMapping.siteFields(site) != it.fields } ?: true

    /** [a] est strictement postérieure à [b] (à la seconde, comme le serveur les compare). */
    private fun isAfter(a: String, b: String): Boolean {
        val x = parseInstant(a)?.epochSeconds ?: return false
        val y = parseInstant(b)?.epochSeconds ?: return true
        return x > y
    }

    /**
     * Ce que chaque site reçu change ici : à montrer dans l'aperçu, ou seulement à noter. La dernière modification gagne ;
     * un site que cette version n'a encore jamais synchronisé est réuni avec le sien sans rien perdre.
     */
    private fun classifySites(remotes: List<RemoteSite>): Pair<List<IncomingSite>, List<RemoteSite>> {
        val changes = ArrayList<IncomingSite>()
        val silent = ArrayList<RemoteSite>()
        val deletions = state.siteDeletions.associateBy { it.uuid }
        for (r in remotes) {
            val local = state.siteByUuid(r.uuid)
            val entry = s.sites[r.uuid]
            val deletedHere = deletions[r.uuid]
            if (r.deleted) {
                when {
                    local == null -> silent += r
                    // Modifié ici après sa suppression sur le web : il repart, et le serveur le rétablit.
                    siteDirty(local) && isAfter(local.updatedAt, r.clientUpdatedAt) -> {}
                    else -> changes += IncomingSite(SiteChangeKind.DELETE, r, local.name)
                }
                continue
            }
            if (r.name.isBlank()) continue
            when {
                // Supprimé ici : il ne revient que s'il a été modifié sur le web depuis.
                deletedHere != null && local == null -> if (isAfter(r.clientUpdatedAt, deletedHere.deletedAt)) changes += IncomingSite(SiteChangeKind.NEW, r, r.name)
                local == null -> changes += IncomingSite(SiteChangeKind.NEW, r, r.name)
                SyncMapping.siteFields(SyncMapping.siteReceived(local, r.json, french)) == SyncMapping.siteFields(local) -> silent += r
                entry == null -> changes += IncomingSite(SiteChangeKind.UPDATE, r, local.name)
                MappingSame.instant(r.clientUpdatedAt, entry.serverClientUpdatedAt) -> {}
                siteDirty(local) && isAfter(local.updatedAt, r.clientUpdatedAt) -> {}
                else -> changes += IncomingSite(SiteChangeKind.UPDATE, r, local.name)
            }
        }
        return changes to silent
    }

    /** Les sites que des plongées reçues désignent et que ni le carnet ni le flux ne donnent : lus un par un. */
    private suspend fun missingSites(dives: List<RemoteDive>, known: List<IncomingSite>): List<IncomingSite> {
        val listed = known.mapTo(HashSet()) { it.remote.uuid }
        val missing = dives.mapNotNull { it.siteUuid }.distinct()
            .filter { it !in listed && state.siteByUuid(it) == null && state.siteDeletions.none { d -> d.uuid == it } }
        val found = ArrayList<IncomingSite>()
        missing.forEachIndexed { i, uuid ->
            onProgress(SyncProgress(SyncPhase.SITE_DETAILS, i + 1, missing.size))
            try {
                val json = client.get("/sites/$uuid").data as? JsonObject
                val site = json?.let(::RemoteSite)
                if (site != null && !site.deleted && site.uuid == uuid && site.name.isNotBlank()) found += IncomingSite(SiteChangeKind.NEW, site, site.name)
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
            }
        }
        return found
    }

    /** Les sites à envoyer : nouveaux ou modifiés ici, sauf ceux que la version du serveur va remplacer ou supprimer. */
    private fun sitesToSend(incoming: List<IncomingSite>, silent: List<RemoteSite>): List<DiveSite> {
        val byUuid = incoming.associateBy { it.remote.uuid }
        val identical = silent.mapTo(HashSet()) { it.uuid }
        return state.sites.filter { site ->
            val change = byUuid[site.uuid]
            when {
                // Le serveur a déjà exactement cette version.
                site.uuid in identical -> false
                change == null -> siteDirty(site)
                change.kind == SiteChangeKind.DELETE -> false
                // Réunion de deux versions jamais synchronisées, ou notes d'un doublon à ne pas perdre : le résultat repart.
                else -> mustSendBack(site, change.remote)
            }
        }
    }

    /** Le site tel qu'il sera après réception de [r] devra repartir : il dit autre chose que le serveur. */
    private fun mustSendBack(local: DiveSite, r: RemoteSite): Boolean =
        SyncMapping.siteFields(received(local, r)) != SyncMapping.siteFields(SyncMapping.siteFromServer(r.json, local.id, french))

    /** Le site local après réception de [r]. */
    private fun received(local: DiveSite, r: RemoteSite): DiveSite {
        if (s.sites[local.uuid] == null) return SyncMapping.siteJoined(local, r.json, french)
        val updated = SyncMapping.siteReceived(local, r.json, french)
        // Les notes d'un doublon remplacé ici, pas encore parties, ne se perdent pas dans la version du serveur.
        val absorbing = state.siteDeletions.any { it.replacedBy == local.uuid }
        return if (absorbing) updated.copy(notes = SyncMapping.joinNotes(local.notes, updated.notes)) else updated
    }

    /** Le serveur a changé le site d'une plongée sans changer sa date, et le site n'a pas été changé ici. */
    private fun siteMovedByServer(local: Dive, synced: SyncedDive, r: RemoteDive): Boolean {
        val base = synced.fields.str("site_uuid")
        val before = synced.serverSite ?: when (synced.serverHasSite) {
            true -> base.orEmpty()
            false -> ""
            null -> return false
        }
        return r.siteUuid.orEmpty() != before && state.site(local.siteId)?.uuid == base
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

    // =====================================================================================================================
    // 2. Application
    // =====================================================================================================================

    private lateinit var report: SyncReport
    private val touched = ArrayList<String>() // plongées reçues, pour les courbes et les photos

    /** Applique l'aperçu confirmé. Ne lève pas d'exception : une interruption est notée dans [SyncReport.failure]. */
    suspend fun execute(plan: SyncPlan, decisions: SyncDecisions): SyncReport {
        report = SyncReport().also { it.fullResync = plan.fullResync }
        try {
            receiveSites(plan)
            applyReception(plan, decisions)
            moveDives(plan)
            removeSites(plan)
            sendSites(plan)
            // La version de l'appli l'emporte : la plongée est renvoyée dans cette même synchro.
            val keptApp = plan.conflicts.filter { it.appWins }.mapNotNull { state.diveByUuid(it.uuid) }
            sendDives(plan, keptApp)
            transferProfiles(plan)
            transferPhotos(plan, decisions)
            deleteOnSite(plan, decisions)
            deleteSites()
            // Le curseur n'avance que si plus rien ne reste à revoir : un conflit d'envoi revient à la prochaine synchro.
            // Une suppression est toujours réglée (reprise ou gardée pour de bon), elle ne retient plus le curseur.
            if (report.conflictsPending == 0 && report.rejected.none { it.code == "reception" }) store.mutate { it.copy(cursor = plan.cursor) }
            // Réglage remis, tout le flux a été relu : plus rien à retrouver. Réglage coupé : on retient qu'il y a des photos à aller chercher.
            store.mutate { it.copy(photosSkipped = if (it.prefs.receivePhotos) false else it.photosSkipped || plan.photosLeftOnSite > 0) }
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

    /**
     * Le site local désigné par [uuid] : le site de même uuid, sinon celui qui l'a remplacé ici ; `null` s'il n'y en a pas.
     */
    private fun localSite(uuid: String): Long? {
        var current = uuid
        repeat(20) {
            state.siteByUuid(current)?.let { return it.id }
            current = state.siteDeletions.firstOrNull { it.uuid == current }?.replacedBy?.takeIf { it.isNotBlank() } ?: return null
        }
        return null
    }

    /**
     * Le site local d'une plongée reçue : celui que le site web lui donne, et aucun s'il le lui a retiré. Une plongée dont le
     * serveur n'a jamais connu le site garde le sien.
     */
    private fun siteIdFor(r: RemoteDive, local: Dive?): Long {
        val remote = r.siteUuid ?: run {
            val removed = local == null || s.dives[local.uuid]?.serverHasSite == true
            return if (removed) 0L else local!!.siteId
        }
        return localSite(remote) ?: local?.siteId ?: 0L
    }

    private fun setSiteEntry(site: DiveSite, serverTime: String, fields: JsonObject) {
        store.mutate { st -> st.copy(sites = st.sites + (site.uuid to SyncedSite(serverTime, site.updatedAt, fields))) }
    }

    /** Applique la version du serveur d'un site ; s'il doit repartir, il prend la date de maintenant pour l'emporter. */
    private fun receiveSite(r: RemoteSite) {
        val local = state.siteByUuid(r.uuid)
        val server = SyncMapping.siteFromServer(r.json, local?.id ?: state.newId(), french)
        val result = if (local == null) server else received(local, r)
        // Datée de maintenant : s'il diffère de la version du serveur (réunion, notes gardées), c'est lui qui l'emportera.
        state.saveSite(result.copy(updatedAt = nowIso()), persist = false, touch = false)
        val saved = state.siteByUuid(r.uuid) ?: return
        // L'état mémorise la version du serveur : un écart avec elle fait repartir le site.
        setSiteEntry(saved, r.clientUpdatedAt, SyncMapping.siteFields(server))
    }

    private fun receiveSites(plan: SyncPlan) {
        for (change in plan.incomingSites) {
            if (change.kind == SiteChangeKind.DELETE) continue
            receiveSite(change.remote)
            report.receivedSites++
        }
        for (r in plan.silentSites) {
            val local = state.siteByUuid(r.uuid)
            if (r.deleted) {
                // Supprimé des deux côtés.
                if (local == null) {
                    state.forgetSiteDeletion(r.uuid)
                    store.mutate { st -> st.copy(sites = st.sites - r.uuid) }
                }
            } else if (local != null) {
                setSiteEntry(local, r.clientUpdatedAt, SyncMapping.siteFields(local))
            }
        }
        state.persistDivesAndSites()
        store.flush()
    }

    /** Les plongées dont le serveur a changé le site, sans toucher au reste. */
    private fun moveDives(plan: SyncPlan) {
        for ((dive, r) in plan.siteMoves) {
            val local = state.diveByUuid(dive.uuid) ?: continue
            val entry = s.dives[local.uuid] ?: continue
            val there = r.siteUuid
            // Un site que le carnet n'a pas (encore) : la plongée garde le sien jusqu'à ce qu'il arrive.
            val target = if (there == null) 0L else localSite(there) ?: continue
            state.saveDive(local.copy(siteId = target), persist = false, touch = false)
            setSiteBaseline(local.uuid, state.site(target)?.uuid, there.orEmpty())
        }
        state.persistDivesAndSites()
        store.flush()
    }

    /** Dans l'état de synchro de la plongée, son site est désormais [siteUuid] : cela ne compte pas comme une modification d'ici. */
    private fun setSiteBaseline(diveUuid: String, siteUuid: String?, serverSite: String) {
        val entry = s.dives[diveUuid] ?: return
        val fields = JsonObject(entry.fields + ("site_uuid" to (siteUuid?.let { JsonPrimitive(it) } ?: JsonNull)))
        store.mutate { st -> st.copy(dives = st.dives + (diveUuid to entry.copy(fields = fields, serverHasSite = serverSite.isNotEmpty(), serverSite = serverSite))) }
    }

    /** Les sites supprimés sur le web disparaissent ; les plongées qui les désignent encore passent sans site. */
    private fun removeSites(plan: SyncPlan) {
        for (change in plan.incomingSites) {
            val uuid = change.remote.uuid
            if (change.kind != SiteChangeKind.DELETE) continue
            val local = state.siteByUuid(uuid) ?: continue
            for (d in state.dives.filter { it.siteId == local.id }) {
                if (s.dives[d.uuid]?.fields?.str("site_uuid") == uuid) setSiteBaseline(d.uuid, null, "")
            }
            state.removeSiteDeletedOnServer(local.id)
            state.forgetSiteDeletion(uuid)
            store.mutate { st -> st.copy(sites = st.sites - uuid) }
            report.removedSites++
        }
        store.flush()
    }

    private fun applyReception(plan: SyncPlan, decisions: SyncDecisions) {
        val total = plan.incomingNew.size + plan.incomingUpdate.size + plan.refreshOnly.size + plan.matched.size + plan.conflicts.size +
            plan.remoteDeleted.size + plan.remoteGone.size
        var done = 0
        fun tick() { onProgress(SyncProgress(SyncPhase.APPLYING, ++done, total)); if (done % 25 == 0) { state.persistDivesAndSites(); store.flush() } }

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
            val r = c.remote
            val dive = c.dive?.let { state.diveByUuid(c.uuid) ?: it }
            if (dive != null && c.appWins) {
                // La version de l'appli l'emporte entièrement : tout est renvoyé par PATCH (état synchronisé vide), avec une date neuve.
                state.saveDive(dive, persist = false, touch = true)
                val kept = state.dive(dive.id)!!
                store.mutate { st ->
                    st.copy(dives = st.dives + (kept.uuid to SyncedDive(r.clientUpdatedAt, kept.updatedAt, JsonObject(emptyMap()), s.dives[kept.uuid]?.profileHash.orEmpty(), r.siteUuid != null, r.siteUuid.orEmpty())))
                }
            } else {
                // La version du site l'emporte, y compris quand elle n'a pas de site ; une plongée supprimée ici revient.
                val saved = applyRemote(dive, r, if (r.siteUuid == null) 0L else siteIdFor(r, dive))
                setEntry(saved, r, profileHash = s.dives[saved.uuid]?.profileHash.orEmpty())
                touched += saved.uuid
            }
            report.conflictsResolved++
            tick()
        }
        for ((local, _) in plan.remoteDeleted) {
            if (local.uuid in decisions.removeFromApp) {
                state.deleteDive(local.id)
                store.mutate { st -> st.copy(dives = st.dives - local.uuid, photos = st.photos.filterValues { it.diveUuid != local.uuid }) }
                report.removedFromApp++
            } else {
                // Gardée dans l'appli, pour de bon : elle n'est plus synchronisée, ni reproposée.
                store.mutate { st -> st.copy(detached = st.detached + local.uuid, dives = st.dives - local.uuid, photos = st.photos.filterValues { it.diveUuid != local.uuid }) }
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

    private fun applyRemote(local: Dive?, r: RemoteDive, siteId: Long): Dive {
        val d = SyncMapping.applyReceived(local, r.json, siteId) { state.newId() }.copy(uuid = r.uuid, updatedAt = nowIso())
        state.saveDive(d, persist = false, touch = false)
        return state.dive(d.id)!!
    }

    private fun setEntry(d: Dive, r: RemoteDive, profileHash: String) {
        store.mutate { st ->
            st.copy(
                dives = st.dives + (d.uuid to SyncedDive(r.clientUpdatedAt, d.updatedAt, fieldsOf(d), profileHash, r.siteUuid != null, r.siteUuid.orEmpty())),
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
            )
        }
    }

    /**
     * La date d'envoi d'un site : celle de sa modification, portée au moins une seconde après la version du serveur connue
     * ici. Sans cela, une modification faite dans la même seconde, ou une réunion de notes, serait ignorée là-bas.
     */
    private fun sendTime(site: DiveSite): String {
        val mine = SyncMapping.apiInstant(site.updatedAt)
        val known = s.sites[site.uuid]?.serverClientUpdatedAt?.let(::parseInstant)?.epochSeconds ?: return mine
        val sent = parseInstant(mine)?.epochSeconds ?: return mine
        return if (sent > known) mine else Instant.fromEpochSeconds(known + 1).toString()
    }

    private suspend fun sendSites(plan: SyncPlan) {
        // Relus après la réception : ce que le serveur vient de remplacer n'est plus à envoyer.
        val skipped = plan.incomingSites.filter { it.kind == SiteChangeKind.DELETE }.mapTo(HashSet()) { it.remote.uuid }
        val pending = state.sites.filter { it.uuid !in skipped && it.name.isNotBlank() && siteDirty(it) }
        var done = 0
        for (chunk in pending.chunked(100)) {
            val sent = chunk.map { site -> Triple(site, sendTime(site), SyncMapping.siteFields(site)) }
            val results = pushBatch(sent.map { (site, at, fields) -> mutation("sites", site.uuid, at, "upsert", fields) })
            for ((site, at, fields) in sent) {
                val res = results[site.uuid]
                when (res?.status) {
                    "applied" -> {
                        var current = state.site(site.id) ?: site
                        val serverUuid = res.serverUuid ?: site.uuid
                        if (serverUuid != site.uuid) {
                            // Cet identifiant appartient à un autre membre : le serveur en a donné un nouveau, on l'adopte.
                            state.saveSite(current.copy(uuid = serverUuid), persist = false, touch = false)
                            state.renameReplacement(site.uuid, serverUuid)
                            current = state.site(site.id)!!
                            store.mutate { st -> st.copy(sites = st.sites - site.uuid) }
                        }
                        setSiteEntry(current, res.resource?.str("client_updated_at") ?: at, fields)
                        report.sentSites++
                    }
                    "conflict" -> {
                        // La version du serveur est plus récente : elle l'emporte. Supprimé là-bas, ce sera proposé à la prochaine synchro.
                        report.conflictsPending++
                        val remote = res.resource?.let(::RemoteSite)
                        if (remote != null && !remote.deleted && remote.uuid == site.uuid) {
                            receiveSite(remote)
                            report.receivedSites++
                        }
                    }
                    "rejected" -> report.rejected += Rejection(site.name, res.code ?: "rejected", res.errors)
                    else -> report.rejected += Rejection(site.name, "no_result")
                }
                onProgress(SyncProgress(SyncPhase.SENDING_SITES, ++done, pending.size))
            }
            state.persistDivesAndSites()
            store.flush()
        }
    }

    // ----- suppressions de sites -----

    private class Removal(val deletion: SiteDeletion, val replacedBy: String, val isShared: Boolean)

    /** Les pierres tombales parties, après les plongées : le serveur traite les suppressions de sites en dernier. */
    private suspend fun deleteSites() {
        val removals = state.siteDeletions.toList().mapNotNull { d ->
            if (d.replacedBy.isBlank()) return@mapNotNull Removal(d, "", d.isShared)
            val target = state.siteByUuid(d.replacedBy)
            when {
                // Le site gardé n'est pas encore sur le serveur (refusé) : la suppression attend.
                target != null && target.uuid !in s.sites -> null
                // Il a disparu sans jamais partir : le doublon est retiré de la recherche sans remplaçant.
                target == null && d.replacedBy !in s.sites -> Removal(d, "", false)
                else -> Removal(d, d.replacedBy, d.isShared)
            }
        }
        sendRemovals(removals, retry = true)
    }

    private suspend fun sendRemovals(removals: List<Removal>, retry: Boolean) {
        var done = 0
        val again = ArrayList<Removal>()
        for (chunk in removals.chunked(100)) {
            val results = pushBatch(chunk.map { r ->
                val data = buildJsonObject {
                    put("is_shared", r.isShared)
                    if (r.replacedBy.isNotBlank()) put("replaced_by", r.replacedBy)
                }
                mutation("sites", r.deletion.uuid, SyncMapping.apiInstant(r.deletion.deletedAt), "delete", data)
            })
            for (r in chunk) {
                val uuid = r.deletion.uuid
                val res = results[uuid]
                when {
                    res?.status == "applied" -> {
                        state.forgetSiteDeletion(uuid)
                        store.mutate { st -> st.copy(sites = st.sites - uuid) }
                        // Un site que le serveur ne connaissait pas revient sans ressource : rien n'a été supprimé là-bas.
                        if (res.resource != null) report.deletedSites++
                    }
                    res?.status == "conflict" -> {
                        // Modifié sur le web après la suppression : la modification l'emporte, le site revient.
                        report.conflictsPending++
                        val remote = res.resource?.let(::RemoteSite)
                        if (remote != null && !remote.deleted && remote.uuid == uuid) {
                            state.forgetSiteDeletion(uuid)
                            store.mutate { st -> st.copy(sites = st.sites - uuid) }
                            receiveSite(remote)
                            report.receivedSites++
                        }
                    }
                    res?.code == "invalid_reference" && r.replacedBy.isNotBlank() && retry -> {
                        // Le remplaçant n'existe plus là-bas : le doublon est retiré de la recherche sans lui.
                        report.rejected += Rejection(r.deletion.name, "replacement_gone")
                        again += Removal(r.deletion, "", false)
                    }
                    else -> report.rejected += Rejection(r.deletion.name, res?.code ?: "no_result", res?.errors.orEmpty())
                }
                onProgress(SyncProgress(SyncPhase.DELETING, ++done, removals.size))
            }
            state.persistDivesAndSites()
            store.flush()
        }
        if (again.isNotEmpty()) sendRemovals(again, retry = false)
    }

    private suspend fun sendDives(plan: SyncPlan, keptApp: List<Dive>) {
        // Relues : la réception a pu changer leur site depuis l'aperçu.
        fun current(list: List<Dive>) = list.mapNotNull { state.diveByUuid(it.uuid) }
        val updates = current(plan.updatedDives) + keptApp
        val fresh = current(plan.newDives)
        val total = fresh.size + updates.size
        var done = 0
        for (chunk in fresh.chunked(100)) {
            val sent = chunk.map { d -> Triple(d, SyncMapping.apiInstant(d.updatedAt), fieldsOf(d)) }
            val results = pushBatch(sent.map { (d, at, f) -> mutation("dives", d.uuid, at, "upsert", SyncMapping.withoutNulls(f)) })
            for ((d, at, fields) in sent) {
                val res = results[d.uuid]
                when (res?.status) {
                    "applied" -> {
                        val site = fields.str("site_uuid")
                        store.mutate { st -> st.copy(dives = st.dives + (d.uuid to SyncedDive(res.resource?.str("client_updated_at") ?: at, d.updatedAt, fields, "", site != null, site.orEmpty()))) }
                        noteVisibility(listOfNotNull(res.resource))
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
            // Rien d'autre que ce que la réception vient de régler.
            if (patch.isEmpty()) continue
            val at = SyncMapping.apiInstant(d.updatedAt)
            val body = JsonObject(patch + ("client_updated_at" to JsonPrimitive(at)))
            try {
                val resp = client.send("PATCH", "/dives/${d.uuid}", body = body)
                val resource = resp.data as? JsonObject
                // Le site n'est connu du serveur que s'il vient de partir, ou s'il l'avait déjà.
                val hasSite = if ("site_uuid" in patch) now.str("site_uuid") != null else entry.serverHasSite
                val serverSite = if ("site_uuid" in patch) now.str("site_uuid").orEmpty() else entry.serverSite
                store.mutate { st ->
                    st.copy(dives = st.dives + (d.uuid to entry.copy(serverClientUpdatedAt = resource?.str("client_updated_at") ?: at, localUpdatedAt = d.updatedAt, fields = now, serverHasSite = hasSite, serverSite = serverSite)))
                }
                noteVisibility(listOfNotNull(resource))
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
            if (d.uuid in plan.conflicts.map { it.uuid } || plan.remoteDeleted.any { it.first.uuid == d.uuid }) continue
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
        val blocked = (plan.conflicts.map { it.uuid } + plan.remoteDeleted.map { it.first.uuid }).toSet()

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

        // Reçues : les photos du site que l'appli ne connaît pas. Le réglage « Recevoir les photos » coupé : elles restent sur le site.
        val prefs = s.prefs
        val received = if (!prefs.receivePhotos) emptyList() else
            (plan.incomingNew + plan.incomingUpdate.map { it.second } + plan.matched.map { it.second } + plan.refreshOnly.map { it.second })
                .filter { it.uuid in touched }
        for (r in received + plan.morePhotos) {
            if (r.photosCount == 0) continue
            val d = state.diveByUuid(r.uuid) ?: continue
            // Les photos retirées d'ici seulement sont toujours sur le site : elles comptent comme connues.
            val away = s.photos.values.count { it.removedHere && it.diveUuid == r.uuid }
            if (r !in plan.morePhotos && d.photos.count { it.id in s.photos } + away >= r.photosCount) continue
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

        // Envoyées : les photos de l'appli pas encore sur le site. Jamais d'accord supposé : sans lui, elles restent ici.
        // Le réglage « Envoyer mes photos » coupé : elles restent ici, sans rien demander.
        val republished = LinkedHashSet<String>() // plongées dont la visibilité est à relire
        for (d in if (prefs.sendPhotos) state.dives else emptyList()) {
            if (d.uuid in blocked || d.uuid in s.detached || s.dives[d.uuid] == null) continue
            val unsent = unsentPhotos(d)
            if (unsent.isEmpty()) continue
            val asked = d.uuid in plan.publication
            val needsConsent = s.visibility[d.uuid]?.needsConsent != false
            if (needsConsent && !(asked && decisions.publish)) {
                if (asked) report.photosKeptPrivate += unsent.size else report.photosToAsk += unsent.size
                continue
            }
            for ((i, p) in unsent.withIndex()) {
                val bytes = state.photoBytes(p, thumb = false) ?: continue
                store.update { st -> st.copy(pendingPhotos = st.pendingPhotos + (p.id to d.uuid)) }
                try {
                    val parts = listOfNotNull(
                        MultipartPart("photo", bytes, "photo.jpg", "image/jpeg"),
                        if (needsConsent) MultipartPart("publish", "1".encodeToByteArray()) else null,
                    )
                    val resp = client.postMultipart("/dives/${d.uuid}/photos", Multipart.build(parts))
                    val uuid = ((resp.data as? JsonArray).objects().firstOrNull())?.str("uuid")
                    if (uuid != null) {
                        store.update { st -> st.copy(photos = st.photos + (p.id to SyncedPhoto(uuid, d.uuid)), pendingPhotos = st.pendingPhotos - p.id) }
                        report.photosSent++
                        republished += d.uuid
                    }
                } catch (e: ApiError) {
                    store.update { st -> st.copy(pendingPhotos = st.pendingPhotos - p.id) }
                    if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                    if (e.code == "publication_required") {
                        // La plongée n'est plus publique depuis l'aperçu.
                        report.photosToAsk += unsent.size - i
                        republished += d.uuid
                        break
                    }
                    report.rejected += Rejection(label(d) + " (photo)", e.code, e.errors)
                }
                onProgress(SyncProgress(SyncPhase.PHOTOS, ++done, total))
            }
        }

        // Retirées dans l'appli : retirées du site si l'aperçu l'a confirmé ; sinon elles y restent, pour de bon (ni reproposées,
        // ni retéléchargées : l'entrée reste, marquée « retirée d'ici »).
        for (photoId in plan.photosToRemove) {
            val entry = s.photos[photoId] ?: continue
            if (photoId !in decisions.removePhotosFromSite) {
                store.mutate { st -> st.copy(photos = st.photos + (photoId to entry.copy(removedHere = true))) }
                report.photosKeptOnSite++
                continue
            }
            try {
                client.send("DELETE", "/photos/${entry.serverUuid}")
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
                if (e.status != 404) { report.rejected += Rejection("photo", e.code, e.errors); continue }
            }
            store.mutate { st -> st.copy(photos = st.photos - photoId) }
            republished += entry.diveUuid
            report.photosRemoved++
            onProgress(SyncProgress(SyncPhase.PHOTOS, ++done, total))
        }
        store.flush()

        // Ajouter ou retirer des photos change la visibilité : on la reprend sans attendre la prochaine synchro.
        for (uuid in republished) {
            try {
                (client.get("/dives/$uuid").data as? JsonObject)?.let { noteVisibility(listOf(it)) }
            } catch (e: ApiError) {
                if (e.code == "unauthenticated" || e.code == "rate_limited" || e.status >= 500) throw e
            }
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
            if (del.uuid !in decisions.deleteOnSite) {
                // Gardée sur le site, pour de bon : elle n'est plus synchronisée, ni reproposée.
                store.mutate { st ->
                    st.copy(detached = st.detached + del.uuid, dives = st.dives - del.uuid, tombstones = st.tombstones - del.uuid, photos = st.photos.filterValues { it.diveUuid != del.uuid })
                }
                report.keptOnSite++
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
