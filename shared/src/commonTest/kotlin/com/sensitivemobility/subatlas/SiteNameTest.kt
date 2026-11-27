package com.sensitivemobility.subatlas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

private fun JsonObject.list(key: String) = (getValue(key) as JsonArray).map { it as JsonObject }
private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
private fun JsonObject.textOrNull(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
private fun JsonObject.flag(key: String) = textOrNull(key) == "true"
private fun JsonObject.strings(key: String) = (getValue(key) as JsonArray).map { it.jsonPrimitive.content }

/** Les cas de test du contrat de géolocalisation (noms et rapprochement), puis leur effet dans le carnet. */
class SiteNameTest {
    private val names = Json.parseToJsonElement(NAME_CASES_JSON).jsonObject
    private val matches = Json.parseToJsonElement(MATCH_CASES_JSON).jsonObject

    /** Tous les écarts d'un coup : un seul passage suffit à les voir. */
    private fun check(failures: List<String>) = assertEquals("", failures.joinToString("\n"))

    @Test
    fun keys() = check(
        names.list("keys").mapNotNull { c ->
            val k = nameKeys(c.text("input"))
            val got = k.native to k.latin
            val expected = c.text("native") to c.text("latin")
            if (got == expected) null else "${c.text("input")} : $got au lieu de $expected"
        },
    )

    @Test
    fun split() = check(
        names.list("split").mapNotNull { c ->
            val got = splitName(nameKeys(c.text("input")).native.split(' '))
            val expected = NameSplit(c.strings("base"), c.strings("distinguishing").sorted())
            if (got == expected) null else "${c.text("input")} : $got au lieu de $expected"
        },
    )

    @Test
    fun similarity() = check(
        names.list("similarity").mapNotNull { c ->
            val r = compareNames(c.text("a"), c.text("b"))
            val got = listOf(r.nameClass.name.lowercase(), r.contained, r.distinguishingDiffer, r.parent)
            val expected = listOf(c.text("class"), c.flag("contained"), c.flag("distinguishing_differ"), c.textOrNull("parent"))
            if (got == expected) null else "${c.text("a")} / ${c.text("b")} : $got au lieu de $expected (score ${r.score})"
        },
    )

    @Test
    fun genericAndFiller() = check(
        names.list("generic_only").mapNotNull { c ->
            if (isGenericName(c.text("input")) == c.flag("generic_only")) null else "générique : ${c.text("input")}"
        } + names.list("filler").mapNotNull { c ->
            if (isFillerName(c.text("input")) == c.flag("filler")) null else "remplissage : « ${c.text("input")} »"
        },
    )

    @Test
    fun matching() = check(
        matches.list("cases").flatMap { c ->
            val query = c.getValue("query").jsonObject
            val candidates = c.list("candidates").map { site ->
                MatchCandidate(
                    site.text("id"),
                    site.list("names").map { CandidateName(it.text("name"), it.textOrNull("visibility") == "search", it.textOrNull("visibility") == "hidden") },
                    site.textOrNull("country").orEmpty(),
                    site.flag("has_parent"),
                    site.textOrNull("distance_m")?.toDouble(),
                )
            }
            val got = matchSites(query.text("name"), query.textOrNull("country").orEmpty(), candidates)
            c.getValue("expected").jsonObject.mapNotNull { (id, e) ->
                val m = got.getValue(id)
                val result = m.decision.name.lowercase() to m.reason?.name?.lowercase()
                val expected = e.jsonObject.text("decision") to e.jsonObject.textOrNull("reason")
                if (result == expected) null else "${c.text("id")} / $id : $result au lieu de $expected"
            }
        },
    )

    // --- Dans le carnet ---

    private fun state(vararg sites: DiveSite) = AppState(MemoryStorage(), "fr").also { s -> sites.forEach { s.saveSite(it) } }

    @Test
    fun aSectorIsNeitherItsParentNorItsNeighbour() {
        val s = state(DiveSite(1, "Panorama", latitude = 27.0, longitude = 34.0), DiveSite(2, "Panorama Sud", latitude = 27.001, longitude = 34.0))
        assertEquals(emptyList(), s.siteDuplicateGroups())
        assertEquals(null, s.similarSiteFor("Panorama Nord", "", 27.0005, 34.0))
        // Une plongée partagée à quelques mètres de « Panorama », sous un autre nom, crée son site.
        s.addSharedDive(SharedDive(site = SharedSite("Panorama Nord", lat = 27.0001, lon = 34.0), date = "2026-11-01"))
        assertEquals(3, s.sites.size)
    }

    @Test
    fun accentsSpellingAndAlphabetsFindTheSameSite() {
        val s = state(DiveSite(1, "Épave du Donator", country = "France"), DiveSite(2, "Navagio", country = "Grèce"))
        s.addSharedDive(SharedDive(site = SharedSite("epave du donator", "FR"), date = "2026-11-01"))
        s.addSharedDive(SharedDive(site = SharedSite("Ναυάγιο", "Greece"), date = "2026-11-02"))
        assertEquals(2, s.sites.size)
    }

    @Test
    fun twoSitesOfTheSameNameFarApartStayTwo() {
        val s = state(DiveSite(1, "Le Tombant", latitude = 43.0, longitude = 5.0))
        s.addSharedDive(SharedDive(site = SharedSite("Le Tombant", lat = 42.5, lon = 3.1), date = "2026-11-01"))
        assertEquals(2, s.sites.size)
    }

    @Test
    fun aContainedNameIsOfferedAsADuplicateButNeverAttached() {
        val s = state(DiveSite(1, "Abu Soma"), DiveSite(2, "Abu Soma Garden"))
        assertEquals(1, s.siteDuplicateGroups().size)
        assertEquals(1L, s.similarSiteFor("Abu Soma", "", null, null)?.id)
        assertEquals(null, state(DiveSite(2, "Abu Soma Garden")).similarSiteFor("Abu Soma", "", null, null))
    }
}
