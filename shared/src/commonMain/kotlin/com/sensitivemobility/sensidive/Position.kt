package com.sensitivemobility.sensidive

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Instant

/*
 * La position d'un site : seule son origine est enregistrée ([PositionSource]). La précision, la vitesse et l'heure d'un
 * relevé ne servent que pendant la saisie, à décider si « Enregistrer ma position » est cochée d'office.
 */

/** D'où vient la position d'un site. */
@Serializable
enum class PositionSource {
    /** Relevée par le GPS du téléphone (ou de l'ordinateur de plongée, dans les données d'avant) et gardée telle quelle. */
    GPS,

    /** Saisie : coordonnées tapées, point d'une carte, fichier, réseau mobile ou Wi-Fi. */
    MANUAL,
}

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
}

/** Le site avec cette position (`null` pour l'une des coordonnées : sans position). */
internal fun DiveSite.withPosition(latitude: Double?, longitude: Double?, source: PositionSource): DiveSite =
    if (latitude != null && longitude != null) {
        copy(latitude = latitude, longitude = longitude, positionSource = source)
    } else {
        copy(latitude = null, longitude = null, positionSource = null)
    }

/** Le site dont l'origine de position est cohérente : aucune sans position, « Saisie » quand rien ne la dit. */
internal fun DiveSite.withCoherentSource(): DiveSite {
    val source = if (latitude != null && longitude != null) positionSource ?: PositionSource.MANUAL else null
    return if (source == positionSource) this else copy(positionSource = source)
}

/**
 * L'origine de la position d'un site après saisie dans sa fiche : celle du relevé que le bouton GPS vient de donner
 * ([captured]) s'il est gardé tel quel, sinon l'origine qu'elle avait si les coordonnées n'ont pas changé, sinon « Saisie ».
 */
internal fun editedSource(existing: DiveSite?, captured: PhonePosition?, latitude: Double, longitude: Double): PositionSource =
    captured?.takeIf { it.latitude == latitude && it.longitude == longitude }?.source
        ?: existing?.takeIf { it.latitude == latitude && it.longitude == longitude }?.positionSource
        ?: PositionSource.MANUAL

// --------------------------------------------------------------- Le relevé du téléphone

/** La position que donne le téléphone, avec ce qui permet d'en juger pendant la saisie ; jamais enregistrée ainsi. */
internal data class PhonePosition(
    val latitude: Double,
    val longitude: Double,
    /** Rayon d'incertitude annoncé par le téléphone, en mètres. */
    val accuracyMeters: Double? = null,
    /** Vitesse au moment du relevé, en m/s. */
    val speedMps: Double? = null,
    /** Position simulée (appli de fausse position). */
    val mock: Boolean = false,
    /** Estimée par le réseau mobile ou le Wi-Fi, quand le téléphone le dit (Android). */
    val network: Boolean = false,
    /** Instant du relevé, avec le décalage du téléphone (« 2026-07-14T08:41:12+03:00 ») ; vide si inconnu. */
    val capturedAt: String = "",
) {
    /** « GPS » seulement pour un vrai relevé du GPS : ni réseau, ni position simulée. */
    val source: PositionSource get() = if (network || mock) PositionSource.MANUAL else PositionSource.GPS
}

internal fun LocationResult.Success.toPhonePosition(zone: TimeZone = TimeZone.currentSystemDefault()) = PhonePosition(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracyMeters,
    speedMps = speedMps,
    mock = mock,
    network = network,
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
internal fun PhonePosition.qualityText(s: Strings, u: Units): String = listOfNotNull(
    accuracyMeters?.let { s.positionAccuracy(u.distance(it)) } ?: s.positionUnknownAccuracy,
    s.positionFromNetwork.takeIf { network },
    s.positionSimulated.takeIf { mock },
    s.positionMoving.takeIf { (speedMps ?: 0.0) > GeoRules.MAX_SPEED_MPS },
    s.positionImprecise.takeIf { !network && (accuracyMeters ?: 0.0) > GeoRules.MAX_ACCURACY_METERS },
).joinToString(" · ")

/** [qualityText], suivi de ce que vaut son heure pour la plongée : ce qui explique que la case soit cochée ou non. */
internal fun PhonePosition.diveText(s: Strings, u: Units, date: String, startTime: String?, endTime: String?, profileSeconds: Int?): String {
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

// --------------------------------------------------------------- Fiabilité

/** Un relevé du téléphone assez bon pour situer un site : GPS, précis, à l'arrêt ou presque, non simulé. */
internal val PhonePosition.isAccurateFix: Boolean
    get() {
        val accuracy = accuracyMeters ?: return false
        return source == PositionSource.GPS && accuracy <= GeoRules.MAX_ACCURACY_METERS && (speedMps ?: 0.0) <= GeoRules.MAX_SPEED_MPS
    }

/** Fiable pour cette plongée (un bon relevé pris dans sa fenêtre) : coche « Enregistrer ma position ». */
internal fun PhonePosition.isReliableFor(date: String, startTime: String?, endTime: String?, profileSeconds: Int?): Boolean =
    isAccurateFix && diveMoment(date, startTime, endTime, profileSeconds, capturedAt).inWindow
