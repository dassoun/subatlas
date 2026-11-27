package com.sensitivemobility.subatlas

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * La position d'un site : d'où elle vient, quand elle a été prise, et ce qu'elle vaut.
 * Les règles communes avec SubAtlas.com sont celles de son contrat de géolocalisation (« moment de la plongée »).
 */

/** Valeurs de départ, réunies ici : elles ne figurent pas dans les Réglages de l'appli. */
internal object GeoRules {
    /** Fenêtre « au moment de la plongée » : au plus tant de minutes avant le début. */
    const val MINUTES_BEFORE_DIVE = 60

    /** … et au plus tant de minutes après la fin. */
    const val MINUTES_AFTER_DIVE = 60

    /** Au-delà de cet écart (en minutes), une position n'a plus de lien avec la plongée. */
    const val MAX_LINK_MINUTES = 720

    /** Rayon d'incertitude maximal d'un relevé GPS fiable, en mètres. */
    const val MAX_ACCURACY_METERS = 100.0

    /** Vitesse maximale (m/s, soit 9 km/h) d'un relevé fiable : au-delà, le téléphone était en route. */
    const val MAX_SPEED_MPS = 2.5

    /** SubAtlas.com a rattaché un site à un site situé plus loin que cela : à signaler. */
    const val FAR_SITE_METERS = 5000.0
}

/** Comment une position a été obtenue : les mêmes noms que le contrat commun avec SubAtlas.com, plus [RECEIVED]. */
@Serializable
enum class PositionMethod {
    /** GPS du téléphone (iPhone : la source n'est pas connue). */
    DEVICE_GPS,
    /** Position estimée par le réseau mobile ou le Wi-Fi, quand le téléphone le dit (Android). */
    NETWORK,
    /** Relevée par l'ordinateur pendant la plongée : aucune source lue aujourd'hui ne le garantit. */
    COMPUTER_GPS,
    /** Point posé sur la carte. */
    MAP_PIN,
    /** Coordonnées tapées. */
    MANUAL,
    /** Fichier importé (Shearwater Cloud, Dive Logs Data, UDDF). */
    FILE_IMPORT,
    /** Position d'avant la provenance. */
    LEGACY,
    /** Recherche par nom de lieu, approximative. L'appli n'en propose plus : seules des données déjà enregistrées l'ont. */
    GEOCODER,
    /** Reçue (SubAtlas.com, fichier de sites, plongée partagée) : jamais renvoyée. */
    RECEIVED,
}

/**
 * La provenance d'une position. Les coordonnées y sont recopiées : la provenance ne vaut que pour elles.
 * Une méthode inconnue (écrite par une version plus récente) est lue comme [PositionMethod.RECEIVED] : dans le doute, rien n'est envoyé.
 */
@Serializable
data class PositionOrigin(
    val latitude: Double,
    val longitude: Double,
    val method: PositionMethod = PositionMethod.RECEIVED,
    /** Rayon d'incertitude annoncé par le téléphone, en mètres. */
    val accuracyMeters: Double? = null,
    /** Vitesse au moment du relevé, en m/s. */
    val speedMps: Double? = null,
    /** Position simulée (appli de fausse position). */
    val mock: Boolean = false,
    /** Ancienne mention d'une position du réseau, devenue la méthode [PositionMethod.NETWORK] (voir [positionNow]). */
    val network: Boolean = false,
    /** Instant du relevé, avec le décalage du téléphone (« 2026-07-14T08:41:12+03:00 ») ; vide si inconnu. */
    val capturedAt: String = "",
)

/**
 * La provenance de la position actuelle du site ; `null` sans position. Une position sans provenance notée (ou notée pour
 * d'autres coordonnées) est une position ancienne.
 */
internal fun DiveSite.positionNow(): PositionOrigin? {
    val lat = latitude ?: return null
    val lon = longitude ?: return null
    val origin = positionOrigin?.takeIf { it.latitude == lat && it.longitude == lon } ?: return PositionOrigin(lat, lon, PositionMethod.LEGACY)
    // Enregistrée par la version précédente comme un relevé GPS « tiré du réseau ».
    return if (origin.method == PositionMethod.DEVICE_GPS && origin.network) origin.copy(method = PositionMethod.NETWORK, network = false) else origin
}

/** Le site avec cette position et sa provenance (`null` : sans position). */
internal fun DiveSite.withPosition(position: PositionOrigin?): DiveSite =
    copy(latitude = position?.latitude, longitude = position?.longitude, positionOrigin = position)

/** Une position venue d'ailleurs (fichier, site web, plongée partagée) ; `null` s'il manque une coordonnée. */
internal fun positionFrom(latitude: Double?, longitude: Double?, method: PositionMethod): PositionOrigin? =
    if (latitude != null && longitude != null) PositionOrigin(latitude, longitude, method) else null

/**
 * La position d'un site après saisie dans sa fiche : celle que [captured] (le bouton GPS) vient de donner,
 * sinon celle que le site avait déjà si les coordonnées n'ont pas changé, sinon des coordonnées tapées à la main.
 */
internal fun editedPosition(existing: DiveSite?, captured: PositionOrigin?, latitude: Double, longitude: Double): PositionOrigin =
    captured?.takeIf { it.latitude == latitude && it.longitude == longitude }
        ?: existing?.positionNow()?.takeIf { it.latitude == latitude && it.longitude == longitude }
        ?: PositionOrigin(latitude, longitude, PositionMethod.MANUAL)

// --------------------------------------------------------------- Le relevé du téléphone

/** La position que donne le téléphone, avec ce qui permet d'en juger. */
internal fun LocationResult.Success.toOrigin(zone: TimeZone = TimeZone.currentSystemDefault()) = PositionOrigin(
    latitude = latitude,
    longitude = longitude,
    method = if (network) PositionMethod.NETWORK else PositionMethod.DEVICE_GPS,
    accuracyMeters = accuracyMeters,
    speedMps = speedMps,
    mock = mock,
    capturedAt = isoWithOffset(timeMillis?.let(Instant::fromEpochMilliseconds) ?: Clock.System.now(), zone),
)

/** « 2026-07-14T08:41:12+03:00 » : l'heure locale dans [zone] et son décalage sur UTC. */
internal fun isoWithOffset(instant: Instant, zone: TimeZone): String {
    val local = instant.toLocalDateTime(zone)
    // Le décalage est l'écart entre l'heure locale lue comme si elle était en UTC et l'instant réel.
    val offsetMinutes = ((local.toInstant(TimeZone.UTC).epochSeconds - instant.epochSeconds) / 60).toInt()
    fun two(n: Int) = n.toString().padStart(2, '0')
    val sign = if (offsetMinutes < 0) "-" else "+"
    return "${local.date}T${two(local.hour)}:${two(local.minute)}:${two(local.second)}$sign${two(abs(offsetMinutes) / 60)}:${two(abs(offsetMinutes) % 60)}"
}

// --------------------------------------------------------------- Moment de la plongée

/** Quand une position a été prise par rapport à une plongée. */
internal enum class DiveTiming { BEFORE, DURING, AFTER, NONE }

internal data class DiveMoment(val timing: DiveTiming, val gapMinutes: Int?) {
    /** Peu avant ou peu après. « Pendant » n'est pas une position sur place : le GPS ne passe pas sous l'eau. */
    val inWindow: Boolean
        get() = when (timing) {
            DiveTiming.BEFORE -> gapMinutes != null && gapMinutes <= GeoRules.MINUTES_BEFORE_DIVE
            DiveTiming.AFTER -> gapMinutes != null && gapMinutes <= GeoRules.MINUTES_AFTER_DIVE
            DiveTiming.DURING, DiveTiming.NONE -> false
        }
}

/**
 * Le moment d'un relevé ([capturedAt], avec son décalage) par rapport à une plongée. On compare des heures locales : le
 * relevé est lu dans son propre décalage, la plongée n'a pas de fuseau. Fin = heure de fin (antérieure au début : le
 * lendemain), sinon début + durée de la courbe, sinon début.
 */
internal fun diveMoment(date: String, startTime: String?, endTime: String?, profileSeconds: Int?, capturedAt: String): DiveMoment {
    val none = DiveMoment(DiveTiming.NONE, null)
    val start = minutesOfDay(startTime) ?: return none
    val diveDay = runCatching { LocalDate.parse(date) }.getOrNull() ?: return none
    val captureDay = runCatching { LocalDate.parse(capturedAt.take(10)) }.getOrNull() ?: return none
    // Les secondes du relevé sont ignorées.
    val captureTime = minutesOfDay(capturedAt.drop(11).take(5)) ?: return none
    val end = minutesOfDay(endTime)?.let { if (it < start) it + 24 * 60 else it }
        ?: profileSeconds?.takeIf { it > 0 }?.let { start + it / 60 }
        ?: start
    val t = (captureDay.toEpochDays().toLong() - diveDay.toEpochDays().toLong()) * 24 * 60 + captureTime
    val (timing, gap) = when {
        t <= start -> DiveTiming.BEFORE to start - t
        t >= end -> DiveTiming.AFTER to t - end
        else -> DiveTiming.DURING to 0L
    }
    return if (gap > GeoRules.MAX_LINK_MINUTES) none else DiveMoment(timing, gap.toInt())
}

// --------------------------------------------------------------- Ce qu'on en dit à l'écran

/** « ±12 m », suivi de ce qui affaiblit le relevé (réseau mobile, simulation, mouvement, imprécision). */
internal fun PositionOrigin.qualityText(s: Strings, u: Units): String = listOfNotNull(
    accuracyMeters?.let { s.positionAccuracy(u.distance(it)) } ?: s.positionUnknownAccuracy,
    s.positionFromNetwork.takeIf { method == PositionMethod.NETWORK },
    s.positionSimulated.takeIf { mock },
    s.positionMoving.takeIf { (speedMps ?: 0.0) > GeoRules.MAX_SPEED_MPS },
    s.positionImprecise.takeIf { method != PositionMethod.NETWORK && (accuracyMeters ?: 0.0) > GeoRules.MAX_ACCURACY_METERS },
).joinToString(" · ")

/** [qualityText], suivi de ce que vaut son heure pour la plongée : ce qui explique que la case soit cochée ou non. */
internal fun PositionOrigin.diveText(s: Strings, u: Units, date: String, startTime: String?, endTime: String?, profileSeconds: Int?): String {
    val moment = when {
        minutesOfDay(startTime) == null -> s.positionNeedsDiveTime
        diveMoment(date, startTime, endTime, profileSeconds, capturedAt).inWindow -> s.positionAtDiveTime
        else -> s.positionOutsideDive
    }
    return qualityText(s, u) + " · " + moment
}

/** « Égypte · Safaga · 26.73000, 33.93000 » : ce que l'import disait du lieu, sur une ligne. */
internal fun ImportedPlace.summary(): String = listOfNotNull(
    country.takeIf { it.isNotBlank() },
    notes.takeIf { it.isNotBlank() }?.replace("\n", " · "),
    latitude?.let { lat -> longitude?.let { lon -> formatCoords(lat, lon) } },
).joinToString(" · ")

// --------------------------------------------------------------- Fiabilité et envoi

/** Un relevé du téléphone assez bon pour situer un site : GPS, précis, à l'arrêt ou presque, non simulé. */
internal val PositionOrigin.isAccurateFix: Boolean
    get() {
        val accuracy = accuracyMeters ?: return false
        val speed = speedMps ?: 0.0
        return method == PositionMethod.DEVICE_GPS && !mock &&
            accuracy <= GeoRules.MAX_ACCURACY_METERS && speed <= GeoRules.MAX_SPEED_MPS
    }

/** Fiable pour cette plongée (un bon relevé pris dans sa fenêtre) : coche « Enregistrer ma position » et autorise l'envoi. */
internal fun PositionOrigin.isReliableFor(date: String, startTime: String?, endTime: String?, profileSeconds: Int?): Boolean =
    isAccurateFix && diveMoment(date, startTime, endTime, profileSeconds, capturedAt).inWindow

internal fun PositionOrigin.isReliableFor(dive: Dive): Boolean =
    isReliableFor(dive.date, dive.startTime, dive.endTime, dive.profile?.durationSeconds)

internal fun diveMoment(dive: Dive, capturedAt: String): DiveMoment =
    diveMoment(dive.date, dive.startTime, dive.endTime, dive.profile?.durationSeconds, capturedAt)

/**
 * La position d'un site qui peut partir vers SubAtlas.com, tant que celui-ci n'accepte pas la provenance :
 * - jamais une position reçue d'autrui, trouvée par une recherche de nom ou simulée ;
 * - des coordonnées tapées à la main, toujours ;
 * - un relevé GPS du téléphone, seulement s'il est fiable pour une plongée faite sur ce site ; une position du réseau
 *   mobile (jamais fiable) seulement à la première proposition du site ([firstProposal]) et prise au moment d'une de ses
 *   plongées ;
 * - une position ancienne ou venue d'un fichier, à la première proposition du site seulement, pour que le site web le
 *   reconnaisse.
 */
internal fun sendablePosition(site: DiveSite, dives: List<Dive>, firstProposal: Boolean): PositionOrigin? {
    val position = site.positionNow() ?: return null
    if (position.latitude !in -90.0..90.0 || position.longitude !in -180.0..180.0) return null
    if (position.mock) return null
    val here = dives.filter { it.siteId == site.id }
    return position.takeIf {
        when (position.method) {
            PositionMethod.MANUAL -> true
            PositionMethod.DEVICE_GPS -> here.any { position.isReliableFor(it) }
            PositionMethod.NETWORK -> firstProposal && here.any { diveMoment(it, position.capturedAt).inWindow }
            PositionMethod.LEGACY, PositionMethod.FILE_IMPORT -> firstProposal
            PositionMethod.COMPUTER_GPS, PositionMethod.MAP_PIN, PositionMethod.GEOCODER, PositionMethod.RECEIVED -> false
        }
    }
}
