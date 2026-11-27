package com.sensitivemobility.subatlas

import kotlinx.serialization.Serializable

@Serializable
data class DiveSite(
    val id: Long,
    val name: String,
    /** Facultatives : un site créé depuis une plongée peut être localisé plus tard. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val maxDepthMeters: Int? = null,
    val access: SiteAccess = SiteAccess.SHORE,
    /** Notes privées : jamais envoyées à SubAtlas.com. */
    val notes: String = "",
    val country: String = "",
    val type: SiteType? = null,
    /** Identifiant stable (UUID v4) du site, partagé avec SubAtlas.com : attribué une fois par [AppState], jamais modifié ensuite (sauf adoption de celui du serveur). */
    val uuid: String = "",
    /** Dernière modification locale (instant UTC, ISO 8601) ; mis à jour par [AppState] à chaque enregistrement. */
    val updatedAt: String = "",
    /** Description publique, volontaire (reçue de SubAtlas.com ou saisie ; pas encore envoyée). */
    val description: String = "",
    /** D'où vient la position ; absente (ou pour d'autres coordonnées) : position ancienne. Voir [positionNow]. */
    val positionOrigin: PositionOrigin? = null,
    /** Les autres noms du site : ceux de SubAtlas.com et les miens d'avant. Ils restent cherchables. */
    val otherNames: List<String> = emptyList(),
    /** Le site dont celui-ci est un secteur (uuid et nom sur SubAtlas.com) ; vide sinon. */
    val parentUuid: String = "",
    val parentName: String = "",
    /** Confiance de SubAtlas.com dans la position : `to_confirm`, `probable`, `confirmed` ; vide si inconnue. */
    val confidence: String = "",
)

/** Ce qu'un import disait du lieu d'une plongée quand il ne nommait aucun site : proposé à la création du site, jamais envoyé. */
@Serializable
data class ImportedPlace(
    val country: String = "",
    /** La ville et les notes du lieu, telles que le fichier les donnait. */
    val notes: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val isEmpty: Boolean get() = country.isBlank() && notes.isBlank() && (latitude == null || longitude == null)
}

/** « 🇫🇷 France · Site » : le pays (avec son drapeau) vient avant le nom du site. */
internal fun DiveSite.fullName(): String = if (country.isBlank()) name else "${countryText()} · $name"

@Serializable
enum class SiteType { SEA, LAKE, RIVER, QUARRY, PIT, CAVE, POOL, WRECK, OTHER }

/** Structure commerciale avec laquelle on peut plonger (club, école, centre). */
@Serializable
data class DiveCenter(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val email: String = "",
    val phone: String = "",
    val website: String = "",
    val notes: String = "",
    val street: String = "",
    val addressLine2: String = "",
    val postalCode: String = "",
    val city: String = "",
    val country: String = "",
) {
    /** « 13007 Marseille » (l'un ou l'autre selon ce qui est renseigné). */
    val cityLine: String get() = listOf(postalCode.trim(), city.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    /** Lignes de l'adresse postale, dans l'ordre d'écriture : rue, complément, code postal et ville, pays (avec drapeau). */
    val addressLines: List<String>
        get() = listOf(
            street.trim(),
            addressLine2.trim(),
            cityLine,
            listOfNotNull(countryFlag(country), country.trim().takeIf { it.isNotEmpty() }).joinToString(" "),
        ).filter { it.isNotEmpty() }
}

@Serializable
enum class SiteAccess { SHORE, BOAT }

@Serializable
enum class ItemState {
    /** Pas encore vérifié. */
    TODO,
    YES,
    NO,
    /** Absent, mais ce n'est pas bloquant. */
    NO_BUT_OK,
}

@Serializable
data class ChecklistItem(
    val id: Long,
    val text: String,
    val state: ItemState = ItemState.TODO,
)

enum class ListStatus { OK, KO, IN_PROGRESS }

@Serializable
data class Checklist(
    val id: Long,
    val title: String,
    val items: List<ChecklistItem> = emptyList(),
) {
    /** KO dès qu'un item est « Non » ; OK quand tout est vérifié sans « Non ». */
    val status: ListStatus
        get() = when {
            items.any { it.state == ItemState.NO } -> ListStatus.KO
            items.isNotEmpty() && items.none { it.state == ItemState.TODO } -> ListStatus.OK
            else -> ListStatus.IN_PROGRESS
        }
}

/**
 * Une photo d'une plongée. Les octets ne sont pas dans `dives.json` mais dans deux fichiers du stockage de l'appli :
 * `photos/<id>.jpg` (l'image réduite) et `photos/<id>_t.jpg` (sa vignette). [width] et [height] sont ceux de l'image.
 */
@Serializable
data class DivePhoto(
    val id: String,
    val width: Int = 0,
    val height: Int = 0,
    /** Adresse de la photo d'origine dans la galerie du téléphone : sert à la supprimer de la galerie (« supprimer du téléphone »). */
    val source: String = "",
) {
    val fileName: String get() = "photos/$id.jpg"
    val thumbName: String get() = "photos/${id}_t.jpg"
}

/** Une bouteille utilisée pendant une plongée. */
@Serializable
data class Tank(
    val volumeLiters: Double? = null,
    /** Mélange : 21 % d'oxygène et 0 % d'hélium = air. */
    val o2Percent: Int = 21,
    val hePercent: Int = 0,
    val pressureStartBar: Int? = null,
    val pressureEndBar: Int? = null,
    /** Ancien champ (profondeur max saisie par bouteille) : remplacé par [Dive.maxDepthMeters], conservé à la lecture. */
    val maxDepthMeters: Double? = null,
    /** Profondeur moyenne pendant l'utilisation de cette bouteille (sert au SAC par bouteille). */
    val avgDepthMeters: Double? = null,
    /** Durée d'utilisation de cette bouteille ; utile quand il y en a plusieurs. */
    val usedMinutes: Int? = null,
) {
    /**
     * SAC de cette bouteille (L/min). Sans durée ni profondeur moyenne propres à la bouteille, on prend celles de la
     * plongée (seulement s'il n'y a qu'une bouteille pour la durée).
     */
    fun sacLitersPerMin(fallbackMinutes: Int?, fallbackAvgDepth: Double?): Double? {
        val used = consumedLiters?.takeIf { it > 0 } ?: return null
        val minutes = (usedMinutes ?: fallbackMinutes)?.takeIf { it > 0 } ?: return null
        val avg = avgDepthMeters ?: fallbackAvgDepth ?: return null
        return used / (minutes * (1.0 + avg / 10.0))
    }

    /** Gaz consommé en litres (détente à pression ambiante), si le volume et les deux pressions sont connus. */
    val consumedLiters: Double?
        get() {
            val v = volumeLiters ?: return null
            val a = pressureStartBar ?: return null
            val b = pressureEndBar ?: return null
            return v * (a - b)
        }
}

@Serializable
enum class SuitType {
    WET,
    SEMI_DRY,
    DRY;

    val hasThickness: Boolean get() = this != DRY
}

@Serializable
enum class DiveKind {
    LEARNING,
    EXPLORATION,
    SUPERVISING,
    TEACHING,
    AUTONOMOUS,
    OTHER;

    /** Encadrement et enseignement se font avec une palanquée. */
    val hasGroup: Boolean get() = this == SUPERVISING || this == TEACHING
}

/** Une personne rencontrée en plongée : binôme ou membre d'une palanquée. */
@Serializable
data class Person(
    val name: String,
    /** Vient du répertoire : on a alors de quoi lui proposer la plongée. */
    val fromContacts: Boolean = false,
    val phone: String = "",
    val email: String = "",
)

/** Un changement de mélange en cours de plongée : à partir de l'échantillon [index], on respire ce gaz. */
@Serializable
data class GasSwitch(val index: Int, val o2Percent: Int, val hePercent: Int = 0)

/** Une alarme de l'ordinateur (texte brut : « ascent », « deco »…) à l'échantillon [index]. */
@Serializable
data class ProfileAlarm(val index: Int, val text: String)

/** Courbe d'une plongée lue sur un ordinateur de plongée : un point par échantillon, à intervalle régulier. */
@Serializable
data class DiveProfile(
    val intervalSeconds: Int,
    /** Profondeur en décimètres (1/10 m). */
    val depthDm: List<Int>,
    /** Température de l'eau en dixièmes de degré Celsius ; vide si inconnue. */
    val tempDc: List<Int> = emptyList(),
    /** Pression de la bouteille 1 en bar ; vide s'il n'y avait pas de capteur. */
    val pressureBar: List<Int> = emptyList(),
    /** Pression des bouteilles suivantes (2, 3…) en bar, une série par bouteille, chacune de la taille de la courbe. */
    val extraPressureBar: List<List<Int>> = emptyList(),
    /** LND (temps sans palier restant) en minutes, plafonné à 99 ; vide si inconnu. */
    val ndlMin: List<Int> = emptyList(),
    /** Profondeur du premier palier (plafond de décompression) en mètres, 0 hors décompression ; vide si inconnu. */
    val decoStopM: List<Int> = emptyList(),
    /** TTS (temps pour remonter en surface, paliers compris) en minutes ; vide si inconnu. */
    val ttsMin: List<Int> = emptyList(),
    /** PPO2 en centibars (0,01 bar) ; vide si inconnue. */
    val ppo2Cb: List<Int> = emptyList(),
    /** Toxicité à l'oxygène (CNS) en pourcent ; vide si inconnue. */
    val cnsPct: List<Int> = emptyList(),
    /** Changements de mélange, dans l'ordre ; vide si l'ordinateur n'en a pas noté. */
    val gasSwitches: List<GasSwitch> = emptyList(),
    /** Alarmes de l'ordinateur, dans l'ordre. */
    val alarms: List<ProfileAlarm> = emptyList(),
    /** Cap du compas en degrés (0–359) ; vide si inconnu. */
    val headingDeg: List<Int> = emptyList(),
    /** Gradient factor en pourcent ; vide si inconnu. */
    val gfPct: List<Int> = emptyList(),
    /** Pouls en battements par minute ; vide si inconnu. */
    val pulseBpm: List<Int> = emptyList(),
    /** OTU (dose d'oxygène cumulée) ; vide si inconnue. */
    val otu: List<Int> = emptyList(),
    /** Temps de fond restant en minutes ; vide si inconnu. */
    val remainingBottomMin: List<Int> = emptyList(),
    /** Mode de plongée noté par l'ordinateur (« opencircuit », « closedcircuit »…) ; vide si inconnu. */
    val diveMode: String = "",
) {
    val durationSeconds: Int get() = (depthDm.size - 1).coerceAtLeast(0) * intervalSeconds

    /**
     * Vitesse de remontée en m/min (positive en remontant, négative en descendant), un point par échantillon : l'écart de
     * profondeur avec l'échantillon précédent, ramené à la minute (sans lissage).
     */
    fun ascentRates(): List<Double> {
        val n = depthDm.size
        if (n < 2 || intervalSeconds <= 0) return List(n) { 0.0 }
        val perMinute = 60.0 / intervalSeconds
        return List(n) { i -> if (i == 0) 0.0 else (depthDm[i - 1] - depthDm[i]) / 10.0 * perMinute }
    }
}


/**
 * Une plongée réalisée. `date` : `yyyy-MM-dd` ; heures : `HH:mm`. [siteId] à 0 (ou désignant un site supprimé) : le site
 * reste à préciser.
 */
@Serializable
data class Dive(
    val id: Long,
    val siteId: Long,
    val date: String,
    val startTime: String? = null,
    val endTime: String? = null,
    val tanks: List<Tank> = listOf(Tank()),
    /** Profondeur max de la plongée. */
    val maxDepthMeters: Double? = null,
    /** Profondeur moyenne de la plongée, avec les bouteilles et la durée : permet de calculer le SAC. */
    val avgDepthMeters: Double? = null,
    val waterTempC: Double? = null,
    val visibilityMeters: Int? = null,
    val weightKg: Double? = null,
    /** Texte libre des anciennes versions ; remplacé par [suitType] et [suitThicknessMm], conservé à la lecture. */
    val suit: String = "",
    val suitType: SuitType? = null,
    /** Épaisseur en mm ; demandée seulement pour une combinaison humide ou semi-étanche. */
    val suitThicknessMm: Double? = null,
    val buddy: String = "",
    /** Renseignés quand le binôme vient du répertoire : sert à lui proposer de partager la plongée. */
    val buddyFromContacts: Boolean = false,
    val buddyPhone: String = "",
    val buddyEmail: String = "",
    val notes: String = "",
    val kind: DiveKind? = null,
    /** Précision libre quand [kind] vaut [DiveKind.OTHER]. */
    val kindOther: String = "",
    /** Personnes encadrées ou enseignées (plongées d'encadrement et d'enseignement). */
    val group: List<Person> = emptyList(),
    /** Ordinateur de plongée dont viennent les données (modèle et numéro de série), si la plongée a été importée. */
    val computer: String = "",
    /** Identifiant de la plongée dans la source importée : évite les doublons si on réimporte le même fichier. */
    val importKey: String = "",
    /** Date de dernière modification de chaque plongée importée dans la source (clé d'import → date) : un réimport ne propose que ce qui a changé depuis. */
    val importModified: Map<String, String> = emptyMap(),
    /** L'utilisateur a refusé la fusion avec la plongée précédente : la liste ne la propose plus. */
    val noMerge: Boolean = false,
    /** Courbe de la plongée (profondeur, température, pression), si elle a été importée. */
    val profile: DiveProfile? = null,
    /** Photos de la plongée, la première étant la couverture. Les fichiers sont dans le stockage de l'appli (voir [DivePhoto]). */
    val photos: List<DivePhoto> = emptyList(),
    /** Identifiant stable (UUID v4) de la plongée, partagé avec SubAtlas.com : attribué une fois par [AppState]. */
    val uuid: String = "",
    /** Dernière modification locale (instant UTC, ISO 8601) ; mis à jour par [AppState] à chaque enregistrement. */
    val updatedAt: String = "",
    /** Ce que l'import disait du lieu, quand il ne nommait aucun site. */
    val importedPlace: ImportedPlace? = null,
) {
    /** Profondeur max : celle de la plongée, sinon (anciennes données) la plus grande saisie par bouteille. */
    val maxDepth: Double? get() = maxDepthMeters ?: tanks.mapNotNull { it.maxDepthMeters }.maxOrNull()

    /** Personnes à qui proposer la plongée : le binôme et la palanquée, quand on a de quoi les joindre. */
    val shareRecipients: List<Person>
        get() = listOfNotNull(
            Person(buddy, buddyFromContacts, buddyPhone, buddyEmail)
                .takeIf { buddy.isNotBlank() && (buddyPhone.isNotBlank() || buddyEmail.isNotBlank()) },
        ) + group.filter { it.name.isNotBlank() && (it.phone.isNotBlank() || it.email.isNotBlank()) }

    /**
     * SAC (consommation à la surface, en L/min) = gaz consommé / (durée × pression absolue moyenne), avec une pression
     * absolue de 1 + profondeur moyenne / 10 bar. Il faut la durée, la profondeur moyenne et, pour au moins une bouteille,
     * le volume et les deux pressions.
     */
    val sacLitersPerMin: Double?
        get() {
            val minutes = durationMinutes?.takeIf { it > 0 } ?: return null
            val avg = avgDepthMeters ?: return null
            val used = tanks.mapNotNull { it.consumedLiters }.takeIf { it.isNotEmpty() }?.sum()?.takeIf { it > 0 } ?: return null
            return used / (minutes * (1.0 + avg / 10.0))
        }

    /** Durée en minutes ; une fin « avant » le début est lue comme passant minuit. */
    val durationMinutes: Int?
        get() {
            val a = minutesOfDay(startTime) ?: return null
            val b = minutesOfDay(endTime) ?: return null
            return if (b >= a) b - a else b + 24 * 60 - a
        }
}

/** Heure `HH:mm` + une durée en secondes (au-delà de minuit, on repart de 00:00). */
internal fun timePlusSeconds(time: String?, seconds: Int): String? {
    val start = minutesOfDay(time) ?: return null
    val minutes = (start + seconds / 60) % (24 * 60)
    return "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
}

internal fun minutesOfDay(time: String?): Int? {
    val parts = time?.split(":") ?: return null
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return h * 60 + m
}
