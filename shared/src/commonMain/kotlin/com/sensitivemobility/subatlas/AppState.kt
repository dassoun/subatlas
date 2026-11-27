package com.sensitivemobility.subatlas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.time.Clock

private const val SITES_FILE = "sites.json"
private const val CHECKLISTS_FILE = "checklists_v2.json"
private const val CENTERS_FILE = "centers.json"
private const val DIVES_FILE = "dives.json"
private const val SETTINGS_FILE = "settings.json"
private const val OBSERVATIONS_FILE = "positions.json"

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

    /** L'historique des positions que j'ai données à mes sites. */
    val observations = mutableStateListOf<Observation>()
    private val observationSerializer = ListSerializer(Observation.serializer())

    var settings by mutableStateOf(Settings())
        private set

    init {
        // Les seuils de remontée enregistrés avant la liste modifiable (trois niveaux fixes) sont repris dans la liste.
        settings = (load(SETTINGS_FILE, Settings.serializer()) ?: Settings()).let { it.copy(ascent = it.ascent.migrated()) }
        sites += load(SITES_FILE, siteSerializer) ?: emptyList()
        centers += load(CENTERS_FILE, centerSerializer) ?: emptyList()
        dives += load(DIVES_FILE, diveSerializer) ?: emptyList()
        checklists += load(CHECKLISTS_FILE, checklistSerializer) ?: defaultChecklists().also {
            storage.write(CHECKLISTS_FILE, json.encodeToString(checklistSerializer, it))
        }
        observations += load(OBSERVATIONS_FILE, observationSerializer) ?: emptyList()
        ensureIdentity()
        // Les positions déjà enregistrées avec leur provenance entrent dans l'historique.
        if (sites.map { recordPosition(it) }.any { it }) saveObservations()
    }

    private fun saveObservations() = storage.write(OBSERVATIONS_FILE, json.encodeToString(observationSerializer, observations.toList()))

    /**
     * Tient l'historique à jour quand le site [site] est enregistré : une nouvelle position de première main s'y ajoute et
     * corrige les précédentes ; une position effacée les retire. Renvoie `true` si l'historique a changé.
     */
    private fun recordPosition(site: DiveSite): Boolean {
        val mine = observations.filter { it.siteId == site.id && !it.retracted }
        val position = site.positionNow()
        if (position == null) {
            if (mine.isEmpty()) return false
            mine.forEach { observations[observations.indexOf(it)] = it.copy(retracted = true, updatedAt = nowIso()) }
            return true
        }
        if (!position.method.isFirstHand || mine.any { it.samePlace(position) }) return false
        observations.add(observationOf(newUuid(), site, position, replaces = mine.map { it.uuid }))
        return true
    }

    /** La position ancienne d'un site proposé pour la première fois entre dans l'historique, pour l'accompagner. */
    fun recordFirstProposal(site: DiveSite) {
        val position = site.positionNow()?.takeIf { it.method == PositionMethod.LEGACY } ?: return
        if (observations.any { it.siteId == site.id && it.samePlace(position) }) return
        observations.add(observationOf(newUuid(), site, position, replaces = emptyList()))
        saveObservations()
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
    fun exportJson(): String = BackupCodec.encode(sites.toList(), centers.toList(), dives.toList(), checklists.toList(), Clock.System.now().toString(), observations.toList())

    /**
     * @param replace `true` : remplace toutes les données ; `false` : fusionne (un élément de même identifiant écrase
     * l'existant, les autres sont ajoutés).
     */
    fun importData(data: ImportData, replace: Boolean) {
        if (replace) {
            sites.clear()
            checklists.clear()
            // Une sauvegarde antérieure aux centres n'en parle pas : on garde alors ceux qu'on a.
            if (data.centers != null) centers.clear()
            // Idem pour les plongées d'une sauvegarde antérieure à leur ajout.
            if (data.dives != null) dives.clear()
            observations.clear()
        }
        // L'historique garde ses identifiants : restaurer puis synchroniser ne crée rien de nouveau.
        data.observations.forEach { o ->
            val i = observations.indexOfFirst { it.uuid == o.uuid }
            if (i >= 0) observations[i] = o else observations.add(o)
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
        data.dives?.forEach { d ->
            val i = dives.indexOfFirst { it.id == d.id }
            if (i >= 0) dives[i] = d.copy(uuid = d.uuid.ifBlank { dives[i].uuid }, updatedAt = d.updatedAt.ifBlank { dives[i].updatedAt }) else dives.add(d)
        }
        // Les identifiants viennent de l'horloge : on évite d'en redonner un déjà présent dans les données importées.
        val maxId = (data.sites.map { it.id } + data.centers.orEmpty().map { it.id } + data.dives.orEmpty().map { it.id } + data.checklists.flatMap { c -> listOf(c.id) + c.items.map { it.id } }).maxOrNull()
        if (maxId != null) lastId = maxOf(lastId, maxId)
        ensureIdentity()
        sites.forEach { recordPosition(it) }
        saveObservations()
        saveSites()
        saveCenters()
        saveDives()
        saveChecklists()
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
        val stamped = site.copy(uuid = uuid, updatedAt = if (touch || site.updatedAt.isBlank()) nowIso() else site.updatedAt)
        if (i >= 0) sites[i] = stamped else sites.add(stamped)
        if (recordPosition(stamped)) saveObservations()
        if (persist) saveSites()
    }

    /** Oublie l'historique des sites [ids], supprimés d'ici. */
    private fun dropObservations(ids: Set<Long>) {
        if (observations.removeAll { it.siteId in ids }) saveObservations()
    }

    /** Les plongées faites sur ce site sont conservées, sans site. */
    fun deleteSite(id: Long) {
        dropObservations(setOf(id))
        sites.removeAll { it.id == id }
        saveSites()
    }

    /** Outil développeur : supprime les sites sans coordonnées GPS ; les plongées sont conservées. Renvoie le nombre de sites supprimés. */
    fun deleteSitesWithoutGps(): Int {
        val ids = sites.filter { it.latitude == null || it.longitude == null }.map { it.id }.toSet()
        if (ids.isEmpty()) return 0
        dropObservations(ids)
        sites.removeAll { it.id in ids }
        saveSites()
        return ids.size
    }

    // --- Doublons de sites ---
    /** Groupes de sites qui semblent n'en faire qu'un (noms proches, même pays), hors ceux déclarés distincts. */
    fun siteDuplicateGroups(): List<List<DiveSite>> {
        val list = sites.toList()
        val parent = IntArray(list.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }
            return x
        }
        for (i in list.indices) for (j in i + 1 until list.size) {
            if (sitePairKey(list[i].id, list[j].id) !in settings.distinctSites && likelySameSite(list[i], list[j])) {
                parent[find(i)] = find(j)
            }
        }
        return list.indices.groupBy { find(it) }.values
            .filter { it.size >= 2 }
            .map { idx -> idx.map { list[it] } }
            .sortedBy { it.first().name.lowercase() }
    }

    /** Ces sites ne sont pas des doublons : on ne les reproposera plus. */
    fun markDistinct(group: List<DiveSite>) {
        val keys = buildSet { for (i in group.indices) for (j in i + 1 until group.size) add(sitePairKey(group[i].id, group[j].id)) }
        updateSettings { it.copy(distinctSites = it.distinctSites + keys) }
    }

    /**
     * Fusionne les sites [otherIds] dans [keeperId] : leurs plongées sont rattachées au site conservé, qui récupère ce qui
     * lui manque (position, pays, type, profondeur, notes), puis ils sont supprimés. Renvoie le nombre de plongées rattachées.
     */
    fun mergeSites(keeperId: Long, otherIds: Set<Long>): Int {
        var keeper = site(keeperId) ?: return 0
        val others = otherIds.filter { it != keeperId }.mapNotNull(::site)
        for (o in others) {
            // La position reprise garde sa provenance.
            if ((keeper.latitude == null || keeper.longitude == null) && o.latitude != null && o.longitude != null) {
                keeper = keeper.copy(latitude = o.latitude, longitude = o.longitude, positionOrigin = o.positionOrigin)
            }
            keeper = keeper.copy(
                maxDepthMeters = keeper.maxDepthMeters ?: o.maxDepthMeters,
                country = keeper.country.ifBlank { o.country },
                type = keeper.type ?: o.type,
                notes = joinTexts(keeper.notes, o.notes),
                description = joinTexts(keeper.description, o.description),
                // L'ancien nom reste cherchable.
                otherNames = (keeper.otherNames + o.name + o.otherNames).distinct().filter { it != keeper.name },
            )
        }
        val gone = others.map { it.id }.toSet()
        var moved = 0
        for (i in dives.indices) {
            if (dives[i].siteId in gone) {
                dives[i] = dives[i].copy(siteId = keeperId, updatedAt = nowIso())
                moved++
            }
        }
        sites.removeAll { it.id in gone }
        // L'historique des sites réunis suit le site conservé.
        var history = false
        for (i in observations.indices) if (observations[i].siteId in gone) {
            observations[i] = observations[i].copy(siteId = keeperId)
            history = true
        }
        if (history) saveObservations()
        saveSite(keeper, persist = false)
        saveSites()
        if (moved > 0) saveDives()
        return moved
    }

    /** [text] suivi de [other], sauf si [text] le contient déjà. */
    private fun joinTexts(text: String, other: String): String = when {
        other.isBlank() || text.contains(other) -> text
        text.isBlank() -> other
        else -> "$text\n$other"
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

    /** Applique l'import : renvoie (plongées créées, plongées fusionnées). */
    internal fun applyImport(plan: List<ImportPlanItem>, declined: Set<String> = emptySet()): Pair<Int, Int> {
        var created = 0
        var merged = 0
        for (item in plan) {
            if (item.alreadyDone) {
                // Plongée déjà importée : rien à refaire, mais le site du carnet encore sans position reçoit celle du fichier.
                // Seulement si le site du carnet porte le même nom (à l'orthographe près) : le rattachement d'une plongée à un site a pu être
                // choisi par l'utilisateur, il ne faut pas lui donner la position d'un autre lieu.
                if (item.dive.fromLogbook) item.mergeInto?.let { m ->
                    val cur = dive(m.id) ?: m
                    val known = site(cur.siteId)
                    if (known != null && compareNames(known.name, siteName(item.dive)).isSame) completeSitePosition(cur.siteId, item.dive)
                }
                continue
            }
            val existing = item.mergeInto?.let { dive(it.id) ?: it }
            if (existing != null) {
                val merge = if (item.dive.fromLogbook) mergeDivelogs(existing, item.dive) else mergeDive(existing, item.dive)
                val result = completeSite(merge, item.dive, declined)
                saveDive(result.copy(importModified = existing.importModified + result.importModified + (item.dive.key to item.dive.modified)), persist = false)
                // Divelogs donne la position du site de chaque plongée : un site du carnet encore sans position la reçoit.
                if (item.dive.fromLogbook) completeSitePosition(result.siteId, item.dive)
                merged++
            } else {
                saveDive(newDiveFrom(item.dive, declined), persist = false)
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
    private fun completeSite(dive: Dive, sw: ImportedDive, declined: Set<String>): Dive {
        if (site(dive.siteId) != null) return dive
        val found = siteFor(sw, declined)
        return if (found != null) dive.copy(siteId = found.id) else dive.copy(importedPlace = dive.importedPlace ?: placeOf(sw))
    }

    /** Distance en mètres entre un site du carnet et une position ; `null` si l'un des deux n'en a pas. */
    private fun distanceTo(site: DiveSite, lat: Double?, lon: Double?): Double? {
        val la = site.latitude
        val lo = site.longitude
        return if (la != null && lo != null && lat != null && lon != null) distanceMeters(la, lo, lat, lon) else null
    }

    /**
     * Le site du carnet qui porte le même nom (aux majuscules, accents, ponctuation ou alphabet près), de pays compatible et
     * pas éloigné ; s'il y en a plusieurs, le plus proche.
     */
    private fun exactSite(name: String, country: String, lat: Double?, lon: Double?): DiveSite? = sites
        .filter { site ->
            (identicalSiteNames(site.name, name) || site.otherNames.any { identicalSiteNames(it, name) }) &&
                countriesCompatible(site.country, country) && !farApart(site.latitude, site.longitude, lat, lon)
        }
        .minByOrNull { distanceTo(it, lat, lon) ?: Double.MAX_VALUE }

    /**
     * Le site existant dont le nom ressemble à [name] à l'orthographe près, dans le même pays et pas manifestement ailleurs.
     * `null` s'il n'y en a pas : un nom contenu dans un autre ou aux mots qui distinguent différents (« Panorama Nord » et
     * « Panorama ») ne suffit pas. Préfère le site le plus ressemblant, puis le site localisé.
     */
    internal fun similarSiteFor(name: String, country: String, lat: Double?, lon: Double?): DiveSite? {
        val matches = matchSites(
            name, country,
            sites.map { site ->
                MatchCandidate(site.id, (listOf(site.name) + site.otherNames).map { CandidateName(it) }, site.country, distanceMeters = distanceTo(site, lat, lon))
            },
        )
        fun score(site: DiveSite) = matches.getValue(site.id).comparison?.score ?: 0.0
        return sites
            .filter { site -> matches.getValue(site.id).let { it.reason == MatchReason.NAME && it.comparison?.isSame == true } }
            .maxWithOrNull(compareBy<DiveSite> { score(it) }.thenBy { it.latitude != null })
    }

    /** Les sites de l'export qui seront rattachés à un site existant au nom proche : (nom dans l'export, site du carnet). */
    internal fun similarSiteMatches(plan: List<ImportPlanItem>): List<Pair<String, DiveSite>> = plan
        // Les nouvelles plongées, et celles du carnet encore sans site, qui recevront celui de l'export.
        .filter { item -> !item.alreadyDone && item.mergeInto.let { it == null || site(it.siteId) == null } }
        .map { it.dive }
        .filter { siteName(it).isNotEmpty() }
        .distinctBy { siteName(it).lowercase() }
        .mapNotNull { sw ->
            val name = siteName(sw)
            if (exactSite(name, sw.country, sw.latitude, sw.longitude) != null) null
            else similarSiteFor(name, sw.country, sw.latitude, sw.longitude)?.let { name to it }
        }

    /**
     * Le site de la plongée importée, retrouvé ou créé ; `null` si la source ne le nomme pas.
     * [declined] : noms (en minuscules) des sites de l'export dont l'utilisateur refuse le rattachement à un site proche.
     */
    private fun siteFor(sw: ImportedDive, declined: Set<String>): DiveSite? {
        val name = siteName(sw)
        if (name.isEmpty()) return null
        val position = positionFrom(sw.latitude, sw.longitude, PositionMethod.FILE_IMPORT)
        val found = exactSite(name, sw.country, sw.latitude, sw.longitude) ?: if (name.lowercase() !in declined) similarSiteFor(name, sw.country, sw.latitude, sw.longitude) else null
        if (found != null) {
            // Site connu mais sans position, que l'export localise : on le complète.
            if (found.latitude == null && found.longitude == null && position != null) {
                return found.withPosition(position).also { saveSite(it, persist = false) }
            }
            return found
        }
        return DiveSite(id = newId(), name = name, country = sw.country, notes = sw.siteNotes)
            .withPosition(position)
            .also { saveSite(it, persist = false) }
    }

    private fun newDiveFrom(sw: ImportedDive, declined: Set<String>): Dive = Dive(
        id = newId(),
        siteId = siteFor(sw, declined)?.id ?: 0L,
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

    /** Donne au site la position de la plongée importée s'il n'en a pas (et son pays s'il n'en a pas). */
    private fun completeSitePosition(siteId: Long, sw: ImportedDive) {
        val site = site(siteId) ?: return
        val position = positionFrom(sw.latitude, sw.longitude, PositionMethod.FILE_IMPORT) ?: return
        if (site.latitude == null || site.longitude == null) {
            saveSite(site.withPosition(position).copy(country = site.country.ifBlank { sw.country }), persist = false)
        }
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

    // --- Plongées partagées ---
    /** Le site du carnet qui porte le nom du site reçu (à l'orthographe près) ; il est créé s'il n'existe pas. La seule
     *  proximité ne suffit pas : deux sites voisins ont des noms différents. */
    private fun siteFor(shared: SharedSite): DiveSite {
        val lat = shared.lat
        val lon = shared.lon
        return exactSite(shared.name, shared.country, lat, lon)
            ?: similarSiteFor(shared.name, shared.country, lat, lon)
            ?: DiveSite(id = newId(), name = shared.name, latitude = lat, longitude = lon, country = shared.country, type = shared.type)
            // Une position reçue d'un binôme n'est pas la mienne : elle ne sera pas renvoyée.
            .let { it.copy(positionOrigin = positionFrom(lat, lon, PositionMethod.RECEIVED)) }
            .also { saveSite(it) }
    }

    /** Ajoute au carnet une plongée reçue en fichier, avec toutes ses données (courbe, bouteilles, conditions…). */
    fun addDiveFile(file: DiveFile): Long {
        val dive = file.dive.copy(id = newId(), siteId = siteFor(file.site).id, importKey = "", noMerge = false, photos = emptyList(), uuid = "", updatedAt = "", importedPlace = null)
        saveDive(dive)
        return dive.id
    }

    fun addSharedDive(shared: SharedDive): Long {
        val site = siteFor(shared.site)
        val dive = Dive(
            id = newId(),
            siteId = site.id,
            date = shared.date,
            startTime = shared.start,
            endTime = shared.end,
            tanks = listOf(Tank()),
            maxDepthMeters = shared.depth,
            avgDepthMeters = shared.avg,
            waterTempC = shared.tempC,
            visibilityMeters = shared.visibility,
            profile = shared.profile?.toProfile(),
        )
        saveDive(dive)
        return dive.id
    }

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
     * Intègre les sites d'un fichier d'une autre installation. Un site est reconnu à son identifiant (`uuid`), puis à son nom
     * (même nom, ou nom très proche dans le même pays). Un site inconnu est ajouté avec tous ses champs ; un site connu ne
     * reçoit que ce qui lui manque (position, pays, type, profondeur, notes) : une valeur déjà saisie n'est jamais écrasée.
     * Seuls les sites sans nom sont ignorés.
     */
    fun importSites(incoming: List<ExchangedSite>): SitesImportResult {
        var added = 0
        var updated = 0
        var unchanged = 0
        var ignored = 0
        for (s in incoming) {
            if (s.name.isBlank()) { ignored++; continue }
            val found = s.uuid.takeIf { it.isNotBlank() }?.let { u -> sites.firstOrNull { it.uuid == u } }
                ?: exactSite(s.name, s.country, s.lat, s.lon)
                ?: similarSiteFor(s.name, s.country, s.lat, s.lon)
            if (found == null) {
                // L'identifiant du fichier n'est adopté que s'il n'existe pas déjà ici.
                saveSite(
                    DiveSite(
                        id = newId(), name = s.name, latitude = s.lat, longitude = s.lon, country = s.country, type = s.type,
                        maxDepthMeters = s.maxDepthMeters, access = s.access ?: SiteAccess.SHORE, notes = s.notes,
                        description = s.description,
                        positionOrigin = positionFrom(s.lat, s.lon, PositionMethod.RECEIVED),
                        uuid = s.uuid.takeIf { u -> u.isNotBlank() && sites.none { it.uuid == u } }.orEmpty(),
                    ),
                    persist = false,
                )
                added++
                continue
            }
            val position = positionFrom(s.lat, s.lon, PositionMethod.RECEIVED)
            val located = if ((found.latitude == null || found.longitude == null) && position != null) found.withPosition(position) else found
            val filled = located.copy(
                country = found.country.ifBlank { s.country },
                type = found.type ?: s.type,
                maxDepthMeters = found.maxDepthMeters ?: s.maxDepthMeters,
                notes = found.notes.ifBlank { s.notes },
                description = found.description.ifBlank { s.description },
            )
            if (filled == found) {
                unchanged++
            } else {
                saveSite(filled, persist = false)
                updated++
            }
        }
        if (added + updated > 0) saveSites()
        return SitesImportResult(added, updated, unchanged, ignored)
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
    /** Ajoute à la plongée une photo reçue de SubAtlas.com (déjà réduite par le site) ; `false` si les fichiers n'ont pas pu être écrits. */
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
