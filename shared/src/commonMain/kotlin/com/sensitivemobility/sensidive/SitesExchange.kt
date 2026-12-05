package com.sensitivemobility.sensidive

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Fichier d'échange des sites entre deux installations de l'appli (Réglages > Données). */
@Serializable
class SitesFile(
    val format: String = SitesExchange.FORMAT,
    val version: Int = 1,
    val exported: String = "",
    val sites: List<ExchangedSite> = emptyList(),
)

/**
 * Un site du fichier d'échange : ce qui décrit le lieu. Ni `id` (numéro propre à chaque installation), ni `updatedAt`, ni
 * les notes, qui sont privées (la sauvegarde complète les garde). Les champs ajoutés ont une valeur par défaut : les
 * fichiers d'avant restent lisibles, leurs notes et descriptions sont ignorées.
 */
@Serializable
class ExchangedSite(
    val name: String,
    val country: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val type: SiteType? = null,
    val maxDepthMeters: Int? = null,
    val access: SiteAccess? = null,
    val uuid: String = "",
)

/** Ce qu'un import de sites a fait. */
class SitesImportResult(val added: Int, val unchanged: Int, val ignored: Int)

object SitesExchange {
    const val FORMAT = "sensidive-sites"

    /** Nom du format avant le renommage en Sensidive : toujours lu à l'import, jamais écrit. */
    private const val LEGACY_FORMAT = "subatlas-sites"
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; prettyPrint = true; encodeDefaults = true }

    /** Le fichier : la description de chaque site (ni ses notes, ni rien qui touche aux plongées). */
    fun encode(sites: List<DiveSite>, date: String): String = json.encodeToString(
        SitesFile.serializer(),
        SitesFile(
            exported = date,
            sites = sites.map {
                ExchangedSite(it.name, it.country, it.latitude, it.longitude, it.type, it.maxDepthMeters, it.access, it.uuid)
            },
        ),
    )

    /** Lit un fichier de sites ; `null` si le contenu n'en est pas un. */
    fun decode(text: String): List<ExchangedSite>? = runCatching { json.decodeFromString(SitesFile.serializer(), text.removePrefix("﻿")) }
        .getOrNull()?.takeIf { it.format == FORMAT || it.format == LEGACY_FORMAT }?.sites
}
