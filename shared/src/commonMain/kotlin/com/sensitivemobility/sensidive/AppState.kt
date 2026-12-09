package com.sensitivemobility.sensidive

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.time.Clock

private const val SITES_FILE = "sites.json"
private const val CHECKLISTS_FILE = "checklists_v2.json"
private const val CENTERS_FILE = "centers.json"
private const val DIVES_FILE = "dives.json"
private const val SETTINGS_FILE = "settings.json"

/** L'historique des positions d'avant « un site par plongeur » : plus lu, supprimé une fois les sites repris. */
private const val OLD_POSITIONS_FILE = "positions.json"

/** Les sites supprimés ici, à faire suivre à Sensidive.com : un état de synchro, hors des sauvegardes. */
private const val SITE_DELETIONS_FILE = "nobackup/site-deletions.json"
/** Présent quand le nettoyage des photos sans image a été fait une fois sur cette installation. */
private const val PHOTO_REFS_CHECKED_FILE = "nobackup/photo-refs-checked"

/** La liste des sites telle qu'elle était avant la reprise, gardée par précaution. */
private const val SITES_BEFORE_MIGRATION_FILE = "sites-avant-reprise.json"

/**
 * La « pierre tombale » d'un site supprimé ici, gardée jusqu'à son envoi. [replacedBy] est le uuid du site finalement gardé à
 * sa place (vide : supprimé sans remplaçant) ; [isShared], le partage au moment de partir.
 */
@Serializable
internal data class SiteDeletion(
    val uuid: String,
    val name: String = "",
    val replacedBy: String = "",
    val isShared: Boolean = true,
    val deletedAt: String = "",
)

/** Plus récente d'abord. */
internal val diveOrder: Comparator<Dive> =
    compareByDescending<Dive> { it.date }.thenByDescending { it.startTime.orEmpty() }.thenByDescending { it.id }

/** Une plongée d'un export Shearwater et la plongée du carnet avec laquelle elle sera fusionnée (`null` : nouvelle). */
internal class ImportPlanItem(val dive: ImportedDive, val mergeInto: Dive?) {
    /**
     * Plongée déjà créée ou fusionnée à partir de cet export, et inchangée dans Shearwater depuis (même date de dernière
     * modification que celle mémorisée à l'import) : rien à refaire. Une plongée importée avant que la date soit mémorisée
     * est aussi considérée à jour si elle est déjà fusionnée ou a déjà les courbes LND / déco / CNS / PPO2.
     */
    val alreadyDone: Boolean
        get() {
            val d = mergeInto ?: return false
            if (dive.key !in d.importKeys()) return false
            val seen = d.importModified[dive.key]
            if (seen != null && dive.modified.isNotEmpty()) return seen == dive.modified
            if (d.importKeys().size > 1) return true
            return dive.profile?.ndlMin.isNullOrEmpty() || d.profile?.ndlMin?.isNotEmpty() == true
        }
}

class AppState(private val storage: Storage, private val systemLanguage: String) {
    // coerceInputValues : une valeur d'énumération devenue inconnue retombe sur la valeur par défaut (anciens réglages).
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; prettyPrint = true }
    private val siteSerializer = ListSerializer(DiveSite.serializer())
    private val checklistSerializer = ListSerializer(Checklist.serializer())
    private val centerSerializer = ListSerializer(DiveCenter.serializer())
    private val diveSerializer = ListSerializer(Dive.serializer())

    val sites = mutableStateListOf<DiveSite>()
    val checklists = mutableStateListOf<Checklist>()
    val centers = mutableStateListOf<DiveCenter>()
    val dives = mutableStateListOf<Dive>()

    /** Les sites supprimés ici que Sensidive.com ne sait pas encore, dans l'ordre des suppressions. */
    internal val siteDeletions = mutableStateListOf<SiteDeletion>()
    private val deletionSerializer = ListSerializer(SiteDeletion.serializer())

    var settings by mutableStateOf(Settings())
        private set

    init {
        // Les seuils de remontée enregistrés avant la liste modifiable (trois niveaux fixes) sont repris dans la liste.
        settings = (load(SETTINGS_FILE, Settings.serializer()) ?: Settings()).let { it.copy(ascent = it.ascent.migrated()) }
        sites += loadSites()
        centers += load(CENTERS_FILE, centerSerializer) ?: emptyList()
        dives += load(DIVES_FILE, diveSerializer) ?: emptyList()
        checklists += load(CHECKLISTS_FILE, checklistSerializer) ?: defaultChecklists().also {
            storage.write(CHECKLISTS_FILE, json.encodeToString(checklistSerializer, it))
        }
        siteDeletions += load(SITE_DELETIONS_FILE, deletionSerializer) ?: emptyList()
        ensureIdentity()
    }

    private fun saveSiteDeletions() = storage.write(SITE_DELETIONS_FILE, json.encodeToString(deletionSerializer, siteDeletions.toList()))

    /**
     * Note la suppression de [site], remplacé par [kept] le cas échéant. Les sites qu'il remplaçait lui-même suivent le site
     * finalement gardé ; sans remplaçant, ces doublons sont retirés de la recherche comme tels (partage coupé).
     */
    private fun recordSiteDeletion(site: DiveSite, kept: DiveSite?) {
        if (site.uuid.isBlank()) return
        for (i in siteDeletions.indices) if (siteDeletions[i].replacedBy == site.uuid) {
            siteDeletions[i] = if (kept != null) siteDeletions[i].copy(replacedBy = kept.uuid) else siteDeletions[i].copy(replacedBy = "", isShared = false)
        }
        siteDeletions.removeAll { it.uuid == site.uuid }
        siteDeletions.add(SiteDeletion(site.uuid, site.name, kept?.uuid.orEmpty(), site.isShared, nowIso()))
        saveSiteDeletions()
    }

    /** La suppression du site [uuid] n'est plus à envoyer : elle l'a été, ou le site existe de nouveau. */
    fun forgetSiteDeletion(uuid: String) {
        if (siteDeletions.removeAll { it.uuid == uuid }) saveSiteDeletions()
    }

    /** Le serveur connaît le site [old] sous [new] : les suppressions qui le désignaient comme remplaçant suivent. */
    fun renameReplacement(old: String, new: String) {
        var changed = false
        for (i in siteDeletions.indices) if (siteDeletions[i].replacedBy == old) {
            siteDeletions[i] = siteDeletions[i].copy(replacedBy = new)
            changed = true
        }
        if (changed) saveSiteDeletions()
    }

    /** Un autre compte : rien de ce qui a été supprimé ici ne le concerne. */
    fun clearSiteDeletions() {
        siteDeletions.clear()
        saveSiteDeletions()
    }

    /**
     * Le site a disparu de Sensidive.com : il disparaît d'ici, sans suppression à renvoyer. Ses plongées doivent avoir été
     * déplacées par l'appelant, ou passent « sans site ».
     */
    fun removeSiteDeletedOnServer(id: Long) {
        val gone = site(id) ?: return
        detachDives(setOf(id))
        sites.removeAll { it.id == id }
        // Les doublons qu'il remplaçait ne peuvent plus lui passer : ils partent sans remplaçant.
        var changed = false
        for (i in siteDeletions.indices) if (siteDeletions[i].replacedBy == gone.uuid) {
            siteDeletions[i] = siteDeletions[i].copy(replacedBy = "", isShared = false)
            changed = true
        }
        if (changed) saveSiteDeletions()
        saveSites()
        saveDives()
    }

    /**
     * Les sites du téléphone. Ceux d'une version précédente sont repris (voir `SiteMigration`) ; la liste d'avant est mise
     * de côté, et rien n'est réécrit tant que chaque site n'a pas été relu : une reprise impossible ne perd rien.
     */
    private fun loadSites(): List<DiveSite> {
        val text = storage.read(SITES_FILE) ?: return emptyList<DiveSite>().also { storage.delete(OLD_POSITIONS_FILE) }
        val raw = runCatching { json.parseToJsonElement(text) as? JsonArray }.getOrNull() ?: return emptyList()
        val old = raw.any { it is JsonObject && needsSiteMigration(it) }
        val read = raw.mapNotNull { element ->
            runCatching {
                val site = if (old && element is JsonObject) migrateSiteJson(element) else element
                json.decodeFromJsonElement(DiveSite.serializer(), site)
            }.getOrNull()
        }
        val complete = read.size == raw.size
        // La toute première liste est gardée : un nouvel essai ne l'écrase pas.
        if ((old || !complete) && storage.read(SITES_BEFORE_MIGRATION_FILE) == null) storage.write(SITES_BEFORE_MIGRATION_FILE, text)
        if (!complete) return read
        if (old) storage.write(SITES_FILE, json.encodeToString(siteSerializer, read))
        storage.delete(OLD_POSITIONS_FILE)
        return read
    }

    /**
     * Donne un uuid et une date de modification aux sites et plongées qui n'en ont pas (données d'avant la synchronisation,
     * sauvegarde ancienne) et enregistre aussitôt : l'identifiant est attribué UNE fois, il ne dépend jamais de la lecture.
     */
    private fun ensureIdentity() {
        var sitesChanged = false
        var divesChanged = false
        val now = nowIso()
        for (i in sites.indices) {
            val s = sites[i]
            if (s.uuid.isBlank() || s.updatedAt.isBlank()) {
                sites[i] = s.copy(uuid = s.uuid.ifBlank { newUuid() }, updatedAt = s.updatedAt.ifBlank { now })
                sitesChanged = true
            }
        }
        for (i in dives.indices) {
            val d = dives[i]
            if (d.uuid.isBlank() || d.updatedAt.isBlank()) {
                dives[i] = d.copy(uuid = d.uuid.ifBlank { newUuid() }, updatedAt = d.updatedAt.ifBlank { now })
                divesChanged = true
            }
        }
        if (sitesChanged) saveSites()
        if (divesChanged) saveDives()
    }

    private fun <T> load(file: String, serializer: kotlinx.serialization.KSerializer<T>): T? =
        storage.read(file)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private fun saveSites() = storage.write(SITES_FILE, json.encodeToString(siteSerializer, sites.toList()))
    private fun saveChecklists() =
        storage.write(CHECKLISTS_FILE, json.encodeToString(checklistSerializer, checklists.toList()))

    private fun saveDives() = storage.write(DIVES_FILE, json.encodeToString(diveSerializer, dives.toList()))

    private fun saveCenters() = storage.write(CENTERS_FILE, json.encodeToString(centerSerializer, centers.toList()))

    private var lastId = Clock.System.now().toEpochMilliseconds()
    fun newId(): Long = maxOf(lastId + 1, Clock.System.now().toEpochMilliseconds()).also { lastId = it }

    // --- Réglages ---
    fun updateSettings(transform: (Settings) -> Settings) {
        settings = transform(settings)
        storage.write(SETTINGS_FILE, json.encodeToString(Settings.serializer(), settings))
    }

    // --- Export / import ---
    fun exportJson(): String = BackupCodec.encode(sites.toList(), centers.toList(), dives.toList(), checklists.toList(), Clock.System.now().toString())

    /**
     * Cette plongée sans les références de photos dont l'image n'est pas ici : une sauvegarde contient la liste des photos, pas
     * leurs images. Rien ne change sur une plateforme qui ne garde pas de fichiers.
     */
    private fun withoutMissingPhotos(d: Dive): Dive =
        if (!storage.keepsFiles || d.photos.all { hasPhotoFile(it) }) d else d.copy(photos = d.photos.filter { hasPhotoFile(it) })

    /** Retire des plongées les références de photos sans image ; rend leur nombre. Enregistre si quelque chose a changé. */
    fun dropPhotosWithoutImage(): Int {
        if (!storage.keepsFiles) return 0
        var dropped = 0
        for (i in dives.indices) {
            val d = dives[i]
            val kept = withoutMissingPhotos(d)
            if (kept !== d) { dropped += d.photos.size - kept.photos.size; dives[i] = kept }
        }
        if (dropped > 0) saveDives()
        return dropped
    }

    /**
     * Le même nettoyage, une seule fois par installation : il rattrape les références arrivées par une sauvegarde importée avant
     * que l'import les écarte. Rend le nombre de références retirées (0 si c'est déjà fait).
     */
    fun dropPhotosWithoutImageOnce(): Int {
        if (storage.read(PHOTO_REFS_CHECKED_FILE) != null) return 0
        return dropPhotosWithoutImage().also { storage.write(PHOTO_REFS_CHECKED_FILE, "1") }
    }

    /**
     * Rend le nombre de références de photos écartées faute d'image dans cette installation.
     * @param replace `true` : remplace toutes les données ; `false` : fusionne (un élément de même identifiant écrase
     * l'existant, les autres sont ajoutés).
     */
    fun importData(data: ImportData, replace: Boolean): Int {
        var dropped = 0
        if (replace) {
            sites.clear()
            checklists.clear()
            // Une sauvegarde antérieure aux centres n'en parle pas : on garde alors ceux qu'on a.
            if (data.centers != null) centers.clear()
            // Idem pour les plongées d'une sauvegarde antérieure à leur ajout.
            if (data.dives != null) dives.clear()
        }
        data.sites.forEach { s ->
            val i = sites.indexOfFirst { it.id == s.id }
            // Une sauvegarde d'avant la synchronisation n'a pas d'uuid : le site déjà présent garde le sien.
            if (i >= 0) sites[i] = s.copy(uuid = s.uuid.ifBlank { sites[i].uuid }, updatedAt = s.updatedAt.ifBlank { sites[i].updatedAt }) else sites.add(s)
        }
        data.checklists.forEach { c ->
            val i = checklists.indexOfFirst { it.id == c.id }
            if (i >= 0) checklists[i] = c else checklists.add(c)
        }
        data.centers?.forEach { c ->
            val i = centers.indexOfFirst { it.id == c.id }
            if (i >= 0) centers[i] = c else centers.add(c)
        }
        data.dives?.forEach { incoming ->
            val d = withoutMissingPhotos(incoming)
            dropped += incoming.photos.size - d.photos.size
            val i = dives.indexOfFirst { it.id == d.id }
            if (i >= 0) dives[i] = d.copy(uuid = d.uuid.ifBlank { dives[i].uuid }, updatedAt = d.updatedAt.ifBlank { dives[i].updatedAt }) else dives.add(d)
        }
        // Les identifiants viennent de l'horloge : on évite d'en redonner un déjà présent dans les données importées.
        val maxId = (data.sites.map { it.id } + data.centers.orEmpty().map { it.id } + data.dives.orEmpty().map { it.id } + data.checklists.flatMap { c -> listOf(c.id) + c.items.map { it.id } }).maxOrNull()
        if (maxId != null) lastId = maxOf(lastId, maxId)
        ensureIdentity()
        // Un site revenu par une sauvegarde n'est plus à supprimer.
        data.sites.forEach { forgetSiteDeletion(it.uuid) }
        saveSites()
        saveCenters()
        saveDives()
        saveChecklists()
        return dropped
    }

    // --- Sites ---
    fun site(id: Long) = sites.firstOrNull { it.id == id }

    /**
     * Enregistre le site. L'uuid est celui déjà connu pour cet [DiveSite.id] (les formulaires reconstruisent le site de zéro),
     * sinon un nouveau. [touch] : date de modification mise à l'instant ; la synchronisation passe `false` pour écrire la sienne.
     */
    fun saveSite(site: DiveSite, persist: Boolean = true, touch: Boolean = true) {
        val i = sites.indexOfFirst { it.id == site.id }
        val uuid = site.uuid.ifBlank { sites.getOrNull(i)?.uuid.orEmpty() }.ifBlank { newUuid() }
        val stamped = site.withCoherentSource().copy(uuid = uuid, updatedAt = if (touch || site.updatedAt.isBlank()) nowIso() else site.updatedAt)
        if (i >= 0) sites[i] = stamped else sites.add(stamped)
        forgetSiteDeletion(stamped.uuid)
        if (persist) saveSites()
    }

    /** Les plongées faites sur ce site sont conservées, sans site. */
    fun deleteSite(id: Long) {
        site(id)?.let { recordSiteDeletion(it, null) }
        val orphans = detachDives(setOf(id))
        sites.removeAll { it.id == id }
        saveSites()
        if (orphans > 0) saveDives()
    }

    /** Les plongées de ces sites passent « sans site » : aucune ne garde un lien vers un site disparu. */
    private fun detachDives(siteIds: Set<Long>): Int {
        var count = 0
        for (i in dives.indices) {
            if (dives[i].siteId in siteIds) {
                dives[i] = dives[i].copy(siteId = 0L, updatedAt = nowIso())
                count++
            }
        }
        return count
    }

    /** Outil développeur : supprime les sites sans coordonnées GPS ; les plongées sont conservées. Renvoie le nombre de sites supprimés. */
    fun deleteSitesWithoutGps(): Int {
        val ids = sites.filter { it.latitude == null || it.longitude == null }.map { it.id }.toSet()
        if (ids.isEmpty()) return 0
        sites.filter { it.id in ids }.forEach { recordSiteDeletion(it, null) }
        val orphans = detachDives(ids)
        sites.removeAll { it.id in ids }
        saveSites()
        if (orphans > 0) saveDives()
        return ids.size
    }

    /**
     * Remplace le site [oldId] par le site [keptId] : les plongées passent à ce dernier, les notes de l'ancien sont ajoutées
     * aux siennes, l'ancien est supprimé. Rien d'autre ne change. Renvoie le nombre de plongées déplacées.
     */
    fun replaceSite(oldId: Long, keptId: Long): Int {
        if (oldId == keptId) return 0
        val old = site(oldId) ?: return 0
        val kept = site(keptId) ?: return 0
        var moved = 0
        for (i in dives.indices) {
            if (dives[i].siteId == oldId) {
                dives[i] = dives[i].copy(siteId = keptId, updatedAt = nowIso())
                moved++
            }
        }
        recordSiteDeletion(old, kept)
        sites.removeAll { it.id == oldId }
        val notes = joinTexts(kept.notes, old.notes)
        if (notes != kept.notes) saveSite(kept.copy(notes = notes), persist = false)
        saveSites()
        if (moved > 0) saveDives()
        return moved
    }

    // --- Import Shearwater ---
    /** Fenêtre de tolérance (en minutes) entre l'heure saisie dans le carnet et celle de l'ordinateur de plongée. */
    private val mergeWindowMinutes = 60

    /**
     * Pour chaque plongée du fichier, la plongée du carnet avec laquelle la fusionner : celle déjà importée de la même
     * source, sinon celle du même jour dont l'heure de début est la plus proche (à moins d'une heure), sinon la seule
     * plongée du jour sans heure sur le même site. `null` : nouvelle plongée.
     */
    internal fun planImport(list: List<ImportedDive>): List<ImportPlanItem> {
        val taken = HashSet<Long>()
        var stamped = false
        val plan = list.sortedByDescending { it.date + " " + it.startTime.orEmpty() }.map { sw ->
            // Une plongée issue d'une fusion porte plusieurs clés : chacune la retrouve, sans en refaire une nouvelle.
            val match = dives.firstOrNull { sw.key in it.importKeys() } ?: closestByTime(sw, taken)
            if (match != null) taken += match.id
            val item = ImportPlanItem(sw, match)
            // Plongée importée avant la mémorisation des dates et déjà à jour : on mémorise la date de l'export, pour
            // repérer plus tard une modification faite dans Shearwater.
            if (match != null && item.alreadyDone && sw.modified.isNotEmpty() && match.importModified[sw.key] == null) {
                saveDive(match.copy(importModified = match.importModified + (sw.key to sw.modified)), persist = false)
                stamped = true
            }
            item
        }
        if (stamped) saveDives()
        return plan
    }

    private fun closestByTime(sw: ImportedDive, taken: Set<Long>): Dive? {
        val swStart = minutesOfDay(sw.startTime)
        // Un export Divelogs se fusionne aussi avec une plongée déjà importée d'ailleurs (Shearwater) : c'est la même plongée.
        val sameDay = dives.filter { it.date == sw.date && it.id !in taken && (sw.fromLogbook || it.importKey.isEmpty()) }
        if (swStart != null) {
            val timed = sameDay
                .mapNotNull { d -> minutesOfDay(d.startTime)?.let { d to kotlin.math.abs(it - swStart) } }
                .filter { it.second <= mergeWindowMinutes }
                .minByOrNull { it.second }
            if (timed != null) return timed.first
        }
        return sameDay
            .filter { it.startTime == null && site(it.siteId)?.name.equals(sw.siteName, ignoreCase = true) }
            .singleOrNull()
    }

    /** Applique l'import : renvoie (plongées créées, plongées fusionnées). Aucun site existant n'est modifié. */
    internal fun applyImport(plan: List<ImportPlanItem>): Pair<Int, Int> {
        var created = 0
        var merged = 0
        for (item in plan) {
            if (item.alreadyDone) continue
            val existing = item.mergeInto?.let { dive(it.id) ?: it }
            if (existing != null) {
                val merge = if (item.dive.fromLogbook) mergeDivelogs(existing, item.dive) else mergeDive(existing, item.dive)
                val result = completeSite(merge, item.dive)
                saveDive(result.copy(importModified = existing.importModified + result.importModified + (item.dive.key to item.dive.modified)), persist = false)
                merged++
            } else {
                saveDive(newDiveFrom(item.dive), persist = false)
                created++
            }
        }
        // Un gros import ne réécrit les fichiers qu'une fois (et non à chaque plongée).
        saveSites()
        saveDives()
        return created to merged
    }

    /** Le nom du site selon la source ; vide quand elle n'en donne pas : aucun site n'est alors inventé. */
    private fun siteName(sw: ImportedDive) = sw.siteName.trim()

    /** Ce que la source dit du lieu quand elle ne nomme aucun site ; `null` si elle n'en dit rien. */
    private fun placeOf(sw: ImportedDive): ImportedPlace? {
        if (siteName(sw).isNotEmpty()) return null
        val located = sw.latitude != null && sw.longitude != null
        return ImportedPlace(sw.country.trim(), sw.siteNotes.trim(), sw.latitude.takeIf { located }, sw.longitude.takeIf { located })
            .takeUnless { it.isEmpty }
    }

    /** Une plongée « à préciser » reçoit le site que la source connaît ; à défaut, ce qu'elle dit du lieu. */
    private fun completeSite(dive: Dive, sw: ImportedDive): Dive {
        if (site(dive.siteId) != null) return dive
        val found = siteFor(sw)
        return if (found != null) dive.copy(siteId = found.id) else dive.copy(importedPlace = dive.importedPlace ?: placeOf(sw))
    }

    /** Mon site identique à celui décrit par un fichier (voir [isIdenticalSite]) ; le plus ancien s'il y en a plusieurs. */
    private fun identicalSite(name: String, country: String, latitude: Double?, longitude: Double?): DiveSite? =
        sites.filter { isIdenticalSite(it, name, country, latitude, longitude) }.minByOrNull { it.id }

    /**
     * Le site de la plongée importée : mon site identique, sinon un nouveau (partagé, position « Saisie ») ; `null` si la
     * source ne le nomme pas. Un site existant n'est jamais modifié par un import.
     */
    private fun siteFor(sw: ImportedDive): DiveSite? {
        val name = siteName(sw)
        if (name.isEmpty()) return null
        return identicalSite(name, sw.country, sw.latitude, sw.longitude)
            ?: DiveSite(id = newId(), name = name, country = sw.country.trim(), notes = sw.siteNotes)
                .withPosition(sw.latitude, sw.longitude, PositionSource.MANUAL)
                .also { saveSite(it, persist = false) }
    }

    private fun newDiveFrom(sw: ImportedDive): Dive = Dive(
        id = newId(),
        siteId = siteFor(sw)?.id ?: 0L,
        importedPlace = placeOf(sw),
        date = sw.date,
        startTime = sw.startTime,
        endTime = sw.endTime,
        tanks = sw.tanks.ifEmpty { listOf(Tank()) },
        maxDepthMeters = sw.maxDepth,
        avgDepthMeters = sw.avgDepth,
        waterTempC = sw.waterTempC,
        visibilityMeters = sw.visibilityMeters,
        weightKg = sw.weightKg,
        suitType = sw.suitType,
        buddy = sw.buddy,
        notes = sw.notes,
        computer = sw.computer,
        importKey = sw.key,
        importModified = mapOf(sw.key to sw.modified),
        profile = sw.profile,
    )

    /** Complète la plongée du carnet avec les données de l'ordinateur, sans écraser ce que l'utilisateur a saisi. */
    private fun mergeDive(d: Dive, sw: ImportedDive): Dive {
        // Plongée issue d'une fusion : sa courbe et ses heures sont déjà complètes.
        if (d.importKeys().size > 1) return d
        val tanks = d.tanks.toMutableList()
        // Chaque bouteille de l'ordinateur retrouve celle du carnet qui contient le même gaz (une plongée à plusieurs gaz ne doit pas
        // voir ses mélanges se mélanger) ; à défaut, la bouteille de même rang laissée à l'air par défaut prend le gaz de l'ordinateur ;
        // sinon la bouteille est ajoutée.
        val matched = HashSet<Int>()
        sw.tanks.forEachIndexed { i, t ->
            val sameGas = tanks.indices.firstOrNull { it !in matched && tanks[it].o2Percent == t.o2Percent && tanks[it].hePercent == t.hePercent }
            val byRank = i.takeIf { it < tanks.size && it !in matched && tanks[it].o2Percent == 21 && tanks[it].hePercent == 0 }
            val j = sameGas ?: byRank
            if (j != null) {
                matched += j
                val cur = tanks[j]
                tanks[j] = cur.copy(
                    volumeLiters = cur.volumeLiters ?: t.volumeLiters,
                    pressureStartBar = cur.pressureStartBar ?: t.pressureStartBar,
                    pressureEndBar = cur.pressureEndBar ?: t.pressureEndBar,
                    avgDepthMeters = cur.avgDepthMeters ?: t.avgDepthMeters,
                    usedMinutes = cur.usedMinutes ?: t.usedMinutes,
                    o2Percent = t.o2Percent.takeIf { sameGas == null } ?: cur.o2Percent,
                    hePercent = t.hePercent.takeIf { sameGas == null } ?: cur.hePercent,
                )
            } else {
                tanks += t
                matched += tanks.lastIndex
            }
        }
        return d.copy(
            startTime = d.startTime ?: sw.startTime,
            // La fin se déduit de la durée mesurée par l'ordinateur, à partir de l'heure de début du carnet si elle existe.
            endTime = d.endTime ?: sw.durationSeconds?.let { timePlusSeconds(d.startTime ?: sw.startTime, it) } ?: sw.endTime,
            tanks = tanks,
            maxDepthMeters = d.maxDepthMeters ?: if (d.maxDepth == null) sw.maxDepth else null,
            avgDepthMeters = d.avgDepthMeters ?: sw.avgDepth,
            waterTempC = d.waterTempC ?: sw.waterTempC,
            visibilityMeters = d.visibilityMeters ?: sw.visibilityMeters,
            weightKg = d.weightKg ?: sw.weightKg,
            suitType = if (d.suitType == null && d.suit.isBlank()) sw.suitType else d.suitType,
            buddy = d.buddy.ifBlank { sw.buddy },
            notes = d.notes.ifBlank { sw.notes },
            computer = sw.computer,
            importKey = sw.key,
            profile = sw.profile ?: d.profile,
        )
    }

    /**
     * Complète la plongée du carnet avec celle d'un export Divelogs : comme pour Shearwater, rien de ce qui est déjà renseigné n'est
     * écrasé. En plus : la courbe et l'ordinateur d'une plongée déjà importée de Shearwater sont gardés (leur courbe est plus riche :
     * LND, paliers, CNS), et la source Divelogs s'ajoute à celles de la plongée, pour qu'un second import ne la refasse pas.
     */
    private fun mergeDivelogs(d: Dive, dl: ImportedDive): Dive = mergeDive(d, dl).copy(
        computer = d.computer.ifBlank { dl.computer },
        profile = d.profile ?: dl.profile,
        importKey = (d.importKeys() + dl.key).distinct().joinToString("\n"),
    )

    // --- Plongées ---
    fun dive(id: Long) = dives.firstOrNull { it.id == id }

    fun divesAt(siteId: Long) = dives.filter { it.siteId == siteId }.sortedWith(diveOrder)

    /** Enregistre la plongée ; mêmes règles que [saveSite] pour l'uuid et la date de modification. */
    fun saveDive(dive: Dive, persist: Boolean = true, touch: Boolean = true) {
        val i = dives.indexOfFirst { it.id == dive.id }
        val uuid = dive.uuid.ifBlank { dives.getOrNull(i)?.uuid.orEmpty() }.ifBlank { newUuid() }
        val stamped = dive.copy(uuid = uuid, updatedAt = if (touch || dive.updatedAt.isBlank()) nowIso() else dive.updatedAt)
        if (i >= 0) dives[i] = stamped else dives.add(stamped)
        if (persist) saveDives()
    }

    /** La plongée du même jour qui précède [d] de moins de [MERGE_GAP_MINUTES] minutes (fin de l'une, début de l'autre). */
    fun mergeCandidate(d: Dive): Dive? {
        val start = minutesOfDay(d.startTime) ?: return null
        return dives.filter { it.id != d.id && it.date == d.date }
            .mapNotNull { p ->
                val ps = minutesOfDay(p.startTime) ?: return@mapNotNull null
                val pe = minutesOfDay(p.endTime) ?: return@mapNotNull null
                if (pe >= ps && start - pe in 0 until MERGE_GAP_MINUTES) p to ps else null
            }
            .maxByOrNull { it.second }?.first
    }

    fun setNoMerge(id: Long) {
        dive(id)?.let { saveDive(it.copy(noMerge = true)) }
    }

    /** Fusionne la plongée [id] avec la précédente et supprime la plongée absorbée. */
    fun mergeWithPrevious(id: Long) {
        val later = dive(id) ?: return
        val earlier = mergeCandidate(later) ?: return
        dives.removeAll { it.id == later.id }
        // Le site de la première plongée, à défaut celui de la seconde (l'une peut être « à préciser »).
        val siteId = listOf(earlier.siteId, later.siteId).firstOrNull { site(it) != null } ?: 0L
        saveDive(mergeDives(earlier, later).copy(siteId = siteId), persist = false)
        saveDives()
    }

    /**
     * Intègre les sites d'un fichier d'une autre installation. Un site est reconnu à son identifiant (`uuid`), sinon à la
     * règle « identique » ([isIdenticalSite]) ; un site reconnu est laissé tel quel. Un site inconnu est ajouté, partagé,
     * avec une position « Saisie ». Les sites sans nom sont ignorés.
     */
    fun importSites(incoming: List<ExchangedSite>): SitesImportResult {
        var added = 0
        var unchanged = 0
        var ignored = 0
        for (s in incoming) {
            val lat = s.lat?.takeIf { it in -90.0..90.0 }
            val lon = s.lon?.takeIf { it in -180.0..180.0 }
            if (s.name.isBlank()) { ignored++; continue }
            val known = s.uuid.takeIf { it.isNotBlank() }?.let(::siteByUuid) ?: identicalSite(s.name, s.country, lat, lon)
            if (known != null) { unchanged++; continue }
            saveSite(
                DiveSite(
                    id = newId(), name = s.name.trim(), country = s.country.trim(), type = s.type,
                    maxDepthMeters = s.maxDepthMeters, access = s.access ?: SiteAccess.SHORE, uuid = s.uuid.trim(),
                ).withPosition(lat, lon, PositionSource.MANUAL),
                persist = false,
            )
            added++
        }
        if (added > 0) saveSites()
        return SitesImportResult(added, unchanged, ignored)
    }

    /** Efface toutes les plongées du carnet (les sites, centres et listes de contrôle sont conservés), avec leurs photos. */
    fun deleteAllDives() {
        dives.forEach { d -> d.photos.forEach(::deletePhotoFiles) }
        dives.clear()
        saveDives()
    }

    fun deleteDive(id: Long) {
        dive(id)?.photos?.forEach(::deletePhotoFiles)
        dives.removeAll { it.id == id }
        saveDives()
    }

    // --- Photos des plongées ---

    private fun deletePhotoFiles(photo: DivePhoto) {
        storage.delete(photo.fileName)
        storage.delete(photo.thumbName)
    }

    /** Ajoute des photos (déjà réduites) à la fin de celles de la plongée [diveId] ; celles qu'on n'a pas pu écrire sont ignorées. */
    fun addPhotos(diveId: Long, prepared: List<PreparedPhoto>): Int {
        val dive = dive(diveId) ?: return 0
        val added = prepared.mapNotNull { p ->
            val photo = DivePhoto(newId().toString(), p.width, p.height, p.source)
            if (storage.writeBytes(photo.fileName, p.full) && storage.writeBytes(photo.thumbName, p.thumb)) {
                photo
            } else {
                deletePhotoFiles(photo)
                null
            }
        }
        if (added.isNotEmpty()) saveDive(dive.copy(photos = dive.photos + added))
        return added.size
    }

    /** Retire la photo [photoId] de la plongée [diveId] et supprime la copie réduite de l'appli (la photo d'origine, elle, reste dans la galerie). */
    fun removePhoto(diveId: Long, photoId: String) {
        val dive = dive(diveId) ?: return
        val photo = dive.photos.firstOrNull { it.id == photoId } ?: return
        deletePhotoFiles(photo)
        saveDive(dive.copy(photos = dive.photos - photo))
    }

    /** Met la photo [photoId] en première position : c'est la couverture de la plongée. */
    fun makeCover(diveId: Long, photoId: String) {
        val dive = dive(diveId) ?: return
        val photo = dive.photos.firstOrNull { it.id == photoId } ?: return
        saveDive(dive.copy(photos = listOf(photo) + (dive.photos - photo)))
    }

    /** Octets de la photo (ou de sa vignette) ; `null` si le fichier manque. Lecture de fichier : pas sur le fil principal. */
    /** Ajoute à la plongée une photo reçue de Sensidive.com (déjà réduite par le site) ; `false` si les fichiers n'ont pas pu être écrits. */
    fun addSyncedPhoto(diveId: Long, photo: DivePhoto, full: ByteArray, thumb: ByteArray): Boolean {
        val dive = dive(diveId) ?: return false
        if (!storage.writeBytes(photo.fileName, full) || !storage.writeBytes(photo.thumbName, thumb)) return false
        saveDive(dive.copy(photos = dive.photos + photo), persist = false, touch = false)
        return true
    }

    fun diveByUuid(uuid: String) = dives.firstOrNull { it.uuid == uuid }

    fun siteByUuid(uuid: String) = sites.firstOrNull { it.uuid == uuid }

    /** Écrit sur disque les plongées et les sites après une série de `saveDive` / `saveSite` sans `persist`. */
    fun persistDivesAndSites() {
        saveSites()
        saveDives()
    }

    fun photoBytes(photo: DivePhoto, thumb: Boolean): ByteArray? = storage.readBytes(if (thumb) photo.thumbName else photo.fileName)

    /**
     * L'image de cette photo est-elle sur le téléphone ? Une sauvegarde (Exporter / Importer les données) emporte les références des
     * photos mais pas leurs images : importée dans une autre installation, elle laisse des références sans fichier.
     */
    fun hasPhotoFile(photo: DivePhoto): Boolean = storage.exists(photo.fileName)

    // --- Centres de plongée ---
    fun center(id: Long) = centers.firstOrNull { it.id == id }

    fun saveCenter(center: DiveCenter) {
        val i = centers.indexOfFirst { it.id == center.id }
        if (i >= 0) centers[i] = center else centers.add(center)
        saveCenters()
    }

    fun deleteCenter(id: Long) {
        centers.removeAll { it.id == id }
        saveCenters()
    }

    // --- Checklists ---
    fun checklist(id: Long) = checklists.firstOrNull { it.id == id }

    fun addChecklist(title: String): Long {
        val c = Checklist(newId(), title)
        checklists.add(c)
        saveChecklists()
        return c.id
    }

    fun deleteChecklist(id: Long) {
        checklists.removeAll { it.id == id }
        saveChecklists()
    }

    private fun update(id: Long, transform: (Checklist) -> Checklist) {
        val i = checklists.indexOfFirst { it.id == id }
        if (i >= 0) {
            checklists[i] = transform(checklists[i])
            saveChecklists()
        }
    }

    fun renameChecklist(id: Long, title: String) = update(id) { it.copy(title = title) }

    fun editItem(listId: Long, itemId: Long, text: String) =
        update(listId) { c -> c.copy(items = c.items.map { if (it.id == itemId) it.copy(text = text) else it }) }

    fun addItem(listId: Long, text: String) =
        update(listId) { it.copy(items = it.items + ChecklistItem(newId(), text)) }

    /** À vérifier → Oui → Non → Non mais OK → à vérifier. */
    fun cycleItem(listId: Long, itemId: Long) = update(listId) { c ->
        c.copy(items = c.items.map {
            if (it.id != itemId) it else it.copy(
                state = when (it.state) {
                    ItemState.TODO -> ItemState.YES
                    ItemState.YES -> ItemState.NO
                    ItemState.NO -> ItemState.NO_BUT_OK
                    ItemState.NO_BUT_OK -> ItemState.TODO
                },
            )
        })
    }

    fun moveItem(listId: Long, from: Int, to: Int) = update(listId) { c ->
        if (from !in c.items.indices || to !in c.items.indices || from == to) c
        else c.copy(items = c.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun deleteItem(listId: Long, itemId: Long) =
        update(listId) { c -> c.copy(items = c.items.filterNot { it.id == itemId }) }

    fun resetChecklist(listId: Long) =
        update(listId) { c -> c.copy(items = c.items.map { it.copy(state = ItemState.TODO) }) }

    /** Créées au premier lancement, dans la langue de l'appli à ce moment-là. */
    private fun defaultChecklists(): List<Checklist> {
        var n = newId()
        return stringsFor(settings.language, systemLanguage).defaultChecklists.map { (title, items) ->
            Checklist(id = n++, title = title, items = items.map { ChecklistItem(n++, it) })
        }
    }
}
