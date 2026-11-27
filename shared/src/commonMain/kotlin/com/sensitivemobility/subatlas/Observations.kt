package com.sensitivemobility.subatlas

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * L'historique des positions que j'ai données à mes sites (contrat de géolocalisation, §7) : une « observation » par
 * position de première main. Elles partent vers SubAtlas.com, qui juge ce que chacune vaut ; une position reçue d'autrui
 * n'en est jamais une.
 */

/** Une position donnée pour le site [siteId]. Ses faits (coordonnées, méthode, précision, heure) ne changent jamais. */
@Serializable
data class Observation(
    val uuid: String,
    val siteId: Long,
    val latitude: Double,
    val longitude: Double,
    val method: PositionMethod = PositionMethod.LEGACY,
    val accuracyMeters: Double? = null,
    val speedMps: Double? = null,
    val mock: Boolean = false,
    val capturedAt: String = "",
    /** Le nom du site tel que je l'employais. */
    val siteName: String = "",
    /** Elle corrige les positions que j'avais données avant : [replaces]. */
    val replaces: List<String> = emptyList(),
    /** J'ai retiré la position du site. */
    val retracted: Boolean = false,
    /** Dernière modification locale (instant UTC, ISO 8601). */
    val updatedAt: String = "",
)

/** Les positions qui sont les miennes : saisies, relevées par mon téléphone ou lues dans mes fichiers. */
internal val PositionMethod.isFirstHand: Boolean
    get() = when (this) {
        PositionMethod.DEVICE_GPS, PositionMethod.NETWORK, PositionMethod.COMPUTER_GPS, PositionMethod.MAP_PIN,
        PositionMethod.MANUAL, PositionMethod.FILE_IMPORT,
        -> true
        // Les positions d'avant la provenance ne partent qu'avec la première proposition d'un site (le ménage viendra ensuite).
        PositionMethod.LEGACY, PositionMethod.GEOCODER, PositionMethod.RECEIVED -> false
    }

internal fun observationOf(uuid: String, site: DiveSite, position: PositionOrigin, replaces: List<String>) = Observation(
    uuid = uuid, siteId = site.id, latitude = position.latitude, longitude = position.longitude, method = position.method,
    accuracyMeters = position.accuracyMeters, speedMps = position.speedMps, mock = position.mock, capturedAt = position.capturedAt,
    siteName = site.name, replaces = replaces, updatedAt = nowIso(),
)

internal fun Observation.samePlace(p: PositionOrigin) = latitude == p.latitude && longitude == p.longitude && method == p.method

/**
 * Le moment d'un relevé par rapport à la plongée du site qui l'explique le mieux : la plus proche dans le temps, en
 * préférant « avant » ou « après » à « pendant ».
 */
internal fun Observation.bestMoment(dives: List<Dive>): DiveMoment = dives.filter { it.siteId == siteId }
    .map { diveMoment(it, capturedAt) }
    .filter { it.timing != DiveTiming.NONE }
    .minWithOrNull(compareBy<DiveMoment> { !it.inWindow }.thenBy { it.timing == DiveTiming.DURING }.thenBy { it.gapMinutes })
    ?: DiveMoment(DiveTiming.NONE, null)

/** L'observation telle que l'API la reçoit ; [siteUuid] `null` quand elle accompagne la proposition de son site. */
internal fun Observation.toJson(dives: List<Dive>, siteUuid: String?): JsonObject = buildJsonObject {
    val moment = bestMoment(dives)
    // Sans heure, un relevé du téléphone ne peut pas être annoncé comme tel.
    val sent = if (capturedAt.isBlank() && method in setOf(PositionMethod.DEVICE_GPS, PositionMethod.NETWORK, PositionMethod.COMPUTER_GPS)) PositionMethod.LEGACY else method
    if (siteUuid == null) put("uuid", uuid) else put("site_uuid", siteUuid)
    put("latitude", latitude)
    put("longitude", longitude)
    put("method", sent.name.lowercase())
    accuracyMeters?.takeIf { it >= 0 }?.let { put("accuracy_m", it) }
    speedMps?.takeIf { it >= 0 }?.let { put("speed_mps", it) }
    put("mock", mock)
    if (capturedAt.isNotBlank()) put("captured_at", capturedAt)
    put("dive_timing", moment.timing.name.lowercase())
    moment.gapMinutes?.let { put("dive_gap_min", it) }
    siteName.trim().takeIf { it.isNotEmpty() }?.let { put("site_name", it.take(160)) }
    if (replaces.isNotEmpty()) {
        put("correction", true)
        put("replaces", buildJsonArray { replaces.forEach { add(JsonPrimitive(it)) } })
    }
}

/** Ce qui peut changer d'une observation déjà envoyée : si cette signature change, elle repart. */
internal fun Observation.signature(dives: List<Dive>, siteUuid: String): String {
    val m = bestMoment(dives)
    return "$siteUuid|${m.timing}|${m.gapMinutes}|$retracted"
}
