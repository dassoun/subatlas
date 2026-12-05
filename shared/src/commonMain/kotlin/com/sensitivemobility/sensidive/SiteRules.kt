package com.sensitivemobility.sensidive

/*
 * Les règles des sites d'un plongeur : quand deux sites sont « identiques » (imports de fichiers, mêmes règles que
 * Sensidive.com) et dans quel ordre ils se présentent.
 */

/** Une coordonnée à 6 décimales, la précision à laquelle deux positions se comparent. */
private fun sixDecimals(v: Double): Long = kotlin.math.round(v * 1_000_000.0).toLong()

private fun identicalName(name: String): String = nfc(name.trim().replace(Regex("\\s+"), " ")).lowercase()

/**
 * « Identique » : même nom (espaces en trop et majuscules ignorés, accents comptés), même pays, mêmes coordonnées à
 * 6 décimales ; un champ vide ne vaut qu'un champ vide. Type, accès, profondeur et notes ne comptent pas.
 */
internal fun isIdenticalSite(site: DiveSite, name: String, country: String, latitude: Double?, longitude: Double?): Boolean {
    if (identicalName(site.name) != identicalName(name)) return false
    if (countryKey(site.country) != countryKey(country)) return false
    // Une position est une paire : une coordonnée seule vaut une absence de position.
    fun point(la: Double?, lo: Double?) = if (la != null && lo != null) sixDecimals(la) to sixDecimals(lo) else null
    return point(site.latitude, site.longitude) == point(latitude, longitude)
}

/** Les sites du plus proche de [here] au plus loin (ceux sans position à la fin), puis par nom ; sans [here], par nom. */
internal fun sitesByDistance(sites: List<DiveSite>, here: Pair<Double, Double>?): List<DiveSite> = sites.sortedWith(
    compareBy<DiveSite> { site -> here?.let { distanceFrom(site, it) } ?: Double.MAX_VALUE }.thenBy { searchKey(it.name) },
)

/** Distance en mètres de [here] au site ; `null` s'il n'a pas de position. */
internal fun distanceFrom(site: DiveSite, here: Pair<Double, Double>): Double? {
    val la = site.latitude ?: return null
    val lo = site.longitude ?: return null
    return distanceMeters(here.first, here.second, la, lo)
}
