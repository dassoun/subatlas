package com.sensitivemobility.subatlas

/**
 * Ressemblance entre noms de sites et rapprochement d'un nom avec des sites, selon le contrat commun avec SubAtlas.com
 * (§5.3 et §6) : sert à repérer les doublons du carnet et à rattacher un site importé ou reçu à un site existant
 * (« Abu Soma Garden » ≈ « abu-soma gardens », mais « Panorama Nord » n'est ni « Panorama Sud » ni « Panorama »).
 */

/** Seuils de ressemblance : très proche, approchant. */
internal const val SITE_NAME_THRESHOLD = 0.84
private const val CLOSE_NAME_THRESHOLD = 0.70
private const val CONFLICT_SCORE = 0.60
private const val CONTAINED_SCORE = 0.80

/** Distances (en mètres) qui bornent le rapprochement : voisin, proche, au-delà ce sont deux sites. */
private const val NEAR_METERS = 200.0
private const val CLOSE_METERS = 1000.0
private const val SITE_FAR_METERS = 5000.0

internal enum class NameClass { IDENTICAL, VERY_CLOSE, CLOSE, DIFFERENT }

internal data class NameComparison(
    val score: Double,
    val nameClass: NameClass,
    /** Les mots d'un nom se retrouvent dans l'autre, plus long. */
    val contained: Boolean = false,
    /** Leurs mots qui distinguent diffèrent (« Nord » et « Sud », « 1 » et « 2 ») : jamais le même site. */
    val distinguishingDiffer: Boolean = false,
    /** « a » ou « b » : ce nom, sans mot qui distingue, peut être le site dont l'autre est un secteur. */
    val parent: String? = null,
) {
    /** Le même nom, à l'orthographe près. */
    val isSame: Boolean get() = nameClass == NameClass.IDENTICAL || nameClass == NameClass.VERY_CLOSE
}

private fun codePoints(text: String): IntArray {
    val out = ArrayList<Int>(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            out += 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
            i += 2
        } else {
            out += c.code
            i++
        }
    }
    return out.toIntArray()
}

/** Distance d'édition (Levenshtein), par point de code. */
private fun editDistance(a: IntArray, b: IntArray): Int {
    if (a.isEmpty()) return b.size
    if (b.isEmpty()) return a.size
    var prev = IntArray(b.size + 1) { it }
    var cur = IntArray(b.size + 1)
    for (i in 1..a.size) {
        cur[0] = i
        for (j in 1..b.size) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
        }
        val t = prev; prev = cur; cur = t
    }
    return prev[b.size]
}

private fun ratio(a: String, b: String): Double {
    val x = codePoints(a)
    val y = codePoints(b)
    val longest = maxOf(x.size, y.size)
    return if (longest == 0) 1.0 else 1.0 - editDistance(x, y).toDouble() / longest
}

/** Les mots du nom le plus court se retrouvent chacun dans un mot distinct du plus long. */
private fun isContained(a: List<String>, b: List<String>): Boolean {
    val (shorter, longer) = if (a.size <= b.size) a to b else b to a
    if (shorter.size >= longer.size) return false
    val free = longer.toMutableList()
    for (word in shorter) {
        val best = free.maxByOrNull { ratio(word, it) } ?: return false
        if (ratio(word, best) < 0.8) return false
        free.remove(best)
    }
    return shorter.any { codePoints(it).size >= 3 && !isGenericWord(it) } && codePoints(shorter.joinToString("")).size >= 5
}

/** La comparaison dans un alphabet : les mots de [a] et de [b] sont leurs clés. */
private fun compareKeys(a: String, b: String): NameComparison {
    val x = splitName(a.split(' '))
    val y = splitName(b.split(' '))
    fun whole() = ratio(a.replace(" ", ""), b.replace(" ", ""))
    fun identity() = ratio(x.base.joinToString(""), y.base.joinToString(""))
    if (x.distinguishing != y.distinguishing) {
        val oneIsPlain = x.distinguishing.isEmpty() != y.distinguishing.isEmpty()
        val parent = if (oneIsPlain && identity() >= SITE_NAME_THRESHOLD) (if (x.distinguishing.isEmpty()) "a" else "b") else null
        return NameComparison(minOf(whole(), CONFLICT_SCORE), NameClass.DIFFERENT, distinguishingDiffer = true, parent = parent)
    }
    val contained = isContained(x.base, y.base)
    var score = if (x.distinguishing.isNotEmpty()) identity() else whole()
    if (score < SITE_NAME_THRESHOLD && contained) score = maxOf(score, CONTAINED_SCORE)
    val nameClass = when {
        score >= SITE_NAME_THRESHOLD -> NameClass.VERY_CLOSE
        score >= CLOSE_NAME_THRESHOLD -> NameClass.CLOSE
        else -> NameClass.DIFFERENT
    }
    return NameComparison(score, nameClass, contained = contained)
}

internal fun compareNames(a: String, b: String): NameComparison {
    val x = nameKeys(a)
    val y = nameKeys(b)
    if (x.native.isEmpty() || y.native.isEmpty()) return NameComparison(0.0, NameClass.DIFFERENT)
    if (x.native == y.native || (x.latin.isNotEmpty() && x.latin == y.latin)) return NameComparison(1.0, NameClass.IDENTICAL)
    val variants = buildList {
        add(compareKeys(x.native, y.native))
        if (x.latin.isNotEmpty() && y.latin.isNotEmpty()) add(compareKeys(x.latin, y.latin))
    }
    // Un conflit dans un alphabet l'emporte.
    val conflicts = variants.filter { it.distinguishingDiffer }
    if (conflicts.isNotEmpty()) return conflicts.firstOrNull { it.parent != null } ?: conflicts.first()
    return variants.maxBy { it.score }.copy(contained = variants.any { it.contained })
}

// ------------------------------------------------------------------ Rapprochement (§6)

internal enum class MatchDecision { AUTO, SUGGEST, DISTINCT }

internal enum class MatchReason { NAME, ALIAS, SECTOR }

/** Un nom d'un site candidat : [searchOnly] n'est employé que par un membre, [hidden] ne sert à rien. */
internal class CandidateName(val name: String, val searchOnly: Boolean = false, val hidden: Boolean = false)

/** [distanceMeters] : à la zone ou à la position du site ; `null` si l'un des deux n'a pas de position. */
internal class MatchCandidate<T>(
    val id: T,
    val names: List<CandidateName>,
    val country: String = "",
    val isSector: Boolean = false,
    val distanceMeters: Double? = null,
)

internal data class Match(val decision: MatchDecision, val reason: MatchReason?, val comparison: NameComparison?)

/** La décision pour chaque candidat, quand on cherche le site « [name] ». */
internal fun <T> matchSites(name: String, country: String, candidates: List<MatchCandidate<T>>): Map<T, Match> {
    val distinct = Match(MatchDecision.DISTINCT, null, null)
    val filler = isFillerName(name)
    val generic = isGenericName(name)
    val matches = candidates.associate { c ->
        val usable = c.names.filter { !it.hidden && !isFillerName(it.name) }
        val distance = c.distanceMeters
        if (filler || !countriesCompatible(name = country, other = c.country) || (distance != null && distance > SITE_FAR_METERS) || usable.isEmpty()) {
            return@associate c.id to distinct
        }
        val compared = usable.map { it to compareNames(name, it.name) }
        val best = compared.filter { !it.second.distinguishingDiffer }
            .maxWithOrNull(compareBy<Pair<CandidateName, NameComparison>> { it.second.score }.thenBy { !it.first.searchOnly })
        val match = if (best == null || best.second.nameClass == NameClass.DIFFERENT) {
            when {
                !c.isSector && compared.any { it.second.parent == "b" } -> Match(MatchDecision.SUGGEST, MatchReason.SECTOR, null)
                compared.none { it.second.distinguishingDiffer } && distance != null && distance <= NEAR_METERS ->
                    Match(MatchDecision.SUGGEST, MatchReason.ALIAS, best?.second)
                else -> distinct
            }
        } else {
            val same = best.second.isSame
            val decision = when {
                distance == null -> MatchDecision.SUGGEST
                distance <= CLOSE_METERS -> if (same) MatchDecision.AUTO else MatchDecision.SUGGEST
                else -> if (same) MatchDecision.SUGGEST else MatchDecision.DISTINCT
            }
            when {
                decision == MatchDecision.DISTINCT -> distinct
                decision == MatchDecision.AUTO && (generic || best.first.searchOnly) -> Match(MatchDecision.SUGGEST, MatchReason.NAME, best.second)
                else -> Match(decision, MatchReason.NAME, best.second)
            }
        }
        c.id to match
    }
    // Plusieurs candidats sûrs : plus aucun ne l'est.
    if (matches.values.count { it.decision == MatchDecision.AUTO } < 2) return matches
    return matches.mapValues { (_, m) -> if (m.decision == MatchDecision.AUTO) m.copy(decision = MatchDecision.SUGGEST) else m }
}

// ------------------------------------------------------------------ Dans le carnet

/** La clé d'un texte, pour chercher sans se soucier des majuscules, des accents ni de la ponctuation. */
internal fun normalizeSiteName(text: String): String = nameKeys(text).native

/** Ressemblance de 0 (rien en commun) à 1 (même nom). */
internal fun siteNameSimilarity(a: String, b: String): Double = compareNames(a, b).score

/** Le même nom écrit pareil, aux majuscules, accents, ponctuation ou alphabet près. */
internal fun identicalSiteNames(a: String, b: String): Boolean =
    a.trim().equals(b.trim(), ignoreCase = true) || compareNames(a, b).nameClass == NameClass.IDENTICAL

/** Pays compatibles : l'un des deux est vide, ou c'est le même (« Égypte », « egypte » et « EG » vont ensemble). */
internal fun countriesCompatible(name: String, other: String): Boolean =
    name.isBlank() || other.isBlank() || countryKey(name) == countryKey(other)

internal fun farApart(la1: Double?, lo1: Double?, la2: Double?, lo2: Double?): Boolean =
    la1 != null && lo1 != null && la2 != null && lo2 != null && distanceMeters(la1, lo1, la2, lo2) > SITE_FAR_METERS

/**
 * Deux sites du carnet à proposer comme doublons : pays compatible, pas manifestement éloignés, et même nom à l'orthographe
 * près ou nom contenu dans l'autre. Jamais deux noms aux mots qui distinguent différents (un site et son secteur compris).
 */
internal fun likelySameSite(a: DiveSite, b: DiveSite): Boolean {
    if (!countriesCompatible(a.country, b.country) || farApart(a.latitude, a.longitude, b.latitude, b.longitude)) return false
    if (a.name.trim().equals(b.name.trim(), ignoreCase = true)) return true
    val c = compareNames(a.name, b.name)
    return !c.distinguishingDiffer && (c.isSame || c.contained)
}

/** Clé stable d'un couple de sites (pour mémoriser « ce ne sont pas des doublons »). */
internal fun sitePairKey(a: Long, b: Long): String = if (a < b) "$a:$b" else "$b:$a"
