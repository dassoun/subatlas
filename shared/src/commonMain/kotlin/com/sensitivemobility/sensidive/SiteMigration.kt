package com.sensitivemobility.sensidive

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/*
 * Reprise des sites enregistrés avant « un site par plongeur » (format de sauvegarde 1), sur leur JSON : le même passage
 * sert au fichier `sites.json` du téléphone et aux anciennes sauvegardes. Aucun texte ne se perd : ce que le nouveau
 * modèle n'a plus rejoint le nom ou les notes. La reprise d'un site déjà repris ne change rien.
 */

/** Les champs retirés du modèle : leur présence signale un site à reprendre. */
private val RETIRED_SITE_KEYS = setOf("positionOrigin", "description", "otherNames", "parentUuid", "parentName", "confidence")

private fun JsonElement?.text(): String = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()

private fun JsonElement?.number(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull

/** Ce site porte des champs d'avant, ou une position dont l'origine n'est pas dite. */
internal fun needsSiteMigration(site: JsonObject): Boolean = RETIRED_SITE_KEYS.any { it in site } ||
    (site["latitude"].number() != null && site["longitude"].number() != null && site["positionSource"].text().isEmpty())

/**
 * « GPS » pour un relevé du GPS du téléphone ou de l'ordinateur de plongée ; « Saisie » pour tout le reste, y compris une
 * position sans provenance, ou dont la provenance a été notée pour d'autres coordonnées.
 */
private fun migratedSource(site: JsonObject): PositionSource? {
    val latitude = site["latitude"].number() ?: return null
    val longitude = site["longitude"].number() ?: return null
    val origin = (site["positionOrigin"] as? JsonObject)
        ?.takeIf { it["latitude"].number() == latitude && it["longitude"].number() == longitude }
        ?: return PositionSource.MANUAL
    val method = origin["method"].text()
    // La version d'avant notait une position du réseau mobile comme un relevé GPS « tiré du réseau ».
    val network = (origin["network"] as? JsonPrimitive)?.booleanOrNull == true
    return if ((method == "DEVICE_GPS" && !network) || method == "COMPUTER_GPS") PositionSource.GPS else PositionSource.MANUAL
}

/** [notes] suivies de [text], sauf si elles le contiennent déjà. */
internal fun joinTexts(notes: String, text: String): String {
    fun plain(s: String) = s.replace("\r\n", "\n").trim()
    return when {
        text.isBlank() || plain(notes).contains(plain(text)) -> notes
        notes.isBlank() -> text
        else -> "$notes\n$text"
    }
}

internal fun migrateSiteJson(site: JsonObject): JsonObject {
    if (!needsSiteMigration(site)) return site
    val name = site["name"].text()
    // Un secteur prend le nom de son site : « Nord » dans « Panorama » devient « Panorama Nord ».
    val parent = site["parentName"].text().trim()
    val newName = if (parent.isNotEmpty() && !searchKey(name).contains(searchKey(parent))) "$parent ${name.trim()}".trim() else name

    var notes = joinTexts(site["notes"].text(), site["description"].text())
    (site["otherNames"] as? JsonArray).orEmpty().map { it.text().trim() }
        .filter { it.isNotEmpty() && !it.equals(newName.trim(), ignoreCase = true) }
        .distinct()
        .forEach { notes = joinTexts(notes, "Autre nom : $it") }

    val source = site["positionSource"].text().takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) }
        ?: migratedSource(site)?.let { JsonPrimitive(it.name) }
    return JsonObject(
        site.filterKeys { it !in RETIRED_SITE_KEYS } +
            buildMap {
                put("name", JsonPrimitive(newName))
                put("notes", JsonPrimitive(notes))
                if (source != null) put("positionSource", source)
            },
    )
}
