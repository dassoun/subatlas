package com.sensitivemobility.sensidive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Un Sensidive.com minimal, en mémoire, qui se comporte comme le vrai pour ce que l'appli utilise : flux de changements avec curseur,
 * `/sync/push` (un upsert REMPLACE la plongée entière, comme le vrai ; les sites selon docs/plan-sites-web.md § 6), PATCH
 * (fusion), DELETE logique, courbes, photos. Il ne connaît que les sites du membre connecté.
 * Il garde des champs que l'appli ne connaît pas (`rating`, `comment`, `visibility`…) pour vérifier qu'ils survivent.
 */
class FakeSite : PlatformActions {
    val dives = LinkedHashMap<String, MutableMap<String, JsonElement>>()
    val sites = LinkedHashMap<String, MutableMap<String, JsonElement>>()
    /** Identifiants de sites d'un autre membre : un envoi qui les reprend est créé sous un nouvel identifiant. */
    val foreignSites = HashSet<String>()
    /** Sites restés dans la recherche après leur suppression (partagés, localisés, non remplacés), par leur nom. */
    val leftInSearch = ArrayList<String>()
    val profiles = HashMap<String, JsonObject>()
    val photos = LinkedHashMap<String, MutableList<JsonObject>>()
    val photoBytes = HashMap<String, ByteArray>()
    val log = ArrayList<String>()
    val pushes = ArrayList<JsonObject>()
    val patches = ArrayList<Pair<String, JsonObject>>()
    var staleOnce = false
    /** Fait échouer (coupure réseau) la requête dont « METHOD chemin » satisfait ce test. */
    var failWhen: ((String) -> Boolean)? = null
    private var seq = 0
    private val seqOf = HashMap<String, Int>()
    private var photoCounter = 0
    private val json = Json { ignoreUnknownKeys = true }

    /** Le compte connecté, tel que `GET /me` le présente. */
    var accountUuid = "compte-1"
    var username = "plongeur"

    override val allowsCleartextHttp: Boolean get() = true

    override val secretStore: SecretStore = object : SecretStore {
        private var token: String? = null
        override fun get() = token
        override fun set(token: String) { this.token = token }
        override fun clear() { token = null }
    }

    /** La visibilité d'une nouvelle plongée du compte. */
    var defaultVisibility = "private"
    /** Plongées tenues publiques par un média (uuid → visibilité d'avant), et plongées retirées par la modération. */
    private val held = HashMap<String, String>()
    private val moderated = HashSet<String>()
    /** Les envois de photos reçus, avec ou sans l'accord de publier. */
    val photoUploads = ArrayList<Pair<String, Boolean>>()

    fun visibility(uuid: String) = (dives.getValue(uuid)["visibility"] as JsonPrimitive).content

    /** Le plongeur change la visibilité d'une plongée sur le site, ou la modération la retire : la date ne change pas ici. */
    fun setVisibility(uuid: String, value: String) { dives.getValue(uuid)["visibility"] = JsonPrimitive(value); touch(uuid) }

    fun moderate(uuid: String) { moderated += uuid; held -= uuid; setVisibility(uuid, "private") }

    private fun needsConsent(uuid: String) = uuid !in moderated && uuid !in held && visibility(uuid) != "public"

    /** Une photo ajoutée avec l'accord nécessaire : la plongée devient publique, sans nouvelle date. */
    fun publishPhoto(uuid: String): String {
        if (uuid !in moderated && uuid !in held) { held[uuid] = visibility(uuid); dives.getValue(uuid)["visibility"] = JsonPrimitive("public") }
        return addPhoto(uuid)
    }

    /** Le compte est supprimé puis recréé sous le même nom : tout ce qu'il avait a disparu. */
    fun recreateAccount() {
        accountUuid += "-bis"
        dives.clear(); sites.clear(); profiles.clear(); photos.clear()
    }

    // --- données du site, comme si elles venaient du formulaire web ---

    fun addSite(
        uuid: String, name: String, country: String? = "FR", lat: Double? = 43.0, lon: Double? = 5.0, notes: String? = null,
        shared: Boolean = true, source: String = "manual", cua: String = "2026-01-01T00:00:00Z",
    ) {
        fun value(v: String?) = v?.let { JsonPrimitive(it) } ?: JsonNull
        val located = lat != null && lon != null
        sites[uuid] = linkedMapOf(
            "uuid" to JsonPrimitive(uuid), "name" to JsonPrimitive(name), "country_code" to value(country), "region" to JsonNull,
            // Comme le vrai, les coordonnées sortent en texte à 6 décimales.
            "latitude" to value(lat?.takeIf { located }?.toString()), "longitude" to value(lon?.takeIf { located }?.toString()),
            "position_source" to value(source.takeIf { located }), "type" to JsonPrimitive("sea"), "access" to JsonPrimitive("boat"),
            "max_depth_m" to JsonPrimitive(30), "notes" to value(notes), "is_shared" to JsonPrimitive(shared),
            "client_updated_at" to JsonPrimitive(cua), "deleted_at" to JsonNull,
        )
        touch(siteKey(uuid))
    }

    fun site(uuid: String) = JsonObject(sites.getValue(uuid))

    /** Les sites vivants. */
    fun liveSites() = sites.values.filter { it["deleted_at"] is JsonNull }.map { JsonObject(it) }

    /** Une modification faite sur le site web. */
    fun editSite(uuid: String, cua: String, vararg changes: Pair<String, JsonElement>) {
        sites.getValue(uuid).apply { changes.forEach { (k, v) -> put(k, v) }; put("client_updated_at", JsonPrimitive(cua)) }
        touch(siteKey(uuid))
    }

    /** Suppression ou remplacement : les plongées changent de site sans changer de date, comme sur le vrai. */
    fun deleteSiteOnWeb(uuid: String, cua: String, replacedBy: String? = null) {
        val site = sites.getValue(uuid)
        dives.forEach { (id, d) ->
            if ((d["site_uuid"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content == uuid) {
                d["site_uuid"] = replacedBy?.let { JsonPrimitive(it) } ?: JsonNull
                touch(id)
            }
        }
        val offered = (site["is_shared"] as JsonPrimitive).content == "true" && site["latitude"] !is JsonNull
        if (replacedBy == null && offered) leftInSearch += (site["name"] as JsonPrimitive).content
        site["deleted_at"] = JsonPrimitive(cua)
        site["client_updated_at"] = JsonPrimitive(cua)
        touch(siteKey(uuid))
    }

    private fun siteKey(uuid: String) = "site:$uuid"

    private fun alive(uuid: String?) = uuid != null && sites[uuid]?.get("deleted_at") is JsonNull

    fun addDive(uuid: String, startedAt: String, depth: Double?, siteUuid: String?, cua: String, status: String = "complete", extra: Map<String, JsonElement> = emptyMap()) {
        val d = LinkedHashMap<String, JsonElement>()
        d["uuid"] = JsonPrimitive(uuid)
        d["started_at"] = JsonPrimitive(startedAt)
        d["duration_seconds"] = JsonPrimitive(2400)
        d["max_depth_m"] = depth?.let { JsonPrimitive(it.toString()) } ?: JsonNull
        d["site_uuid"] = siteUuid?.let { JsonPrimitive(it) } ?: JsonNull
        d["rating"] = JsonPrimitive(4)
        d["comment"] = JsonPrimitive("Super plongée")
        d["visibility"] = JsonPrimitive("friends")
        d["status"] = JsonPrimitive(status)
        d["client_updated_at"] = JsonPrimitive(cua)
        d["deleted_at"] = JsonNull
        d.putAll(extra)
        dives[uuid] = d
        touch(uuid)
    }

    fun editDive(uuid: String, cua: String, vararg changes: Pair<String, JsonElement>) {
        dives.getValue(uuid).apply { changes.forEach { (k, v) -> put(k, v) }; put("client_updated_at", JsonPrimitive(cua)) }
        touch(uuid)
    }

    fun removeDive(uuid: String, cua: String) {
        dives.getValue(uuid)["deleted_at"] = JsonPrimitive(cua)
        dives.getValue(uuid)["client_updated_at"] = JsonPrimitive(cua)
        touch(uuid)
    }

    fun addPhoto(diveUuid: String, width: Int = 1600, height: Int = 1200): String {
        val uuid = "photo-${++photoCounter}"
        photos.getOrPut(diveUuid) { ArrayList() } += buildJsonObject {
            put("uuid", uuid); put("width", width); put("height", height)
            put("url", "http://localhost:8080/api/v1/photos/$uuid/photo"); put("thumb_url", "http://localhost:8080/api/v1/photos/$uuid/thumb")
        }
        photoBytes["/photos/$uuid/photo"] = byteArrayOf(1, 2, 3, uuid.length.toByte())
        photoBytes["/photos/$uuid/thumb"] = byteArrayOf(9)
        if (diveUuid in dives) touch(diveUuid)
        return uuid
    }

    private fun touch(uuid: String) { seqOf[uuid] = ++seq }

    private fun resource(uuid: String): JsonObject {
        val d = dives.getValue(uuid)
        val site = d["site_uuid"]?.let { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content }?.let { sites[it] }?.let { JsonObject(it) }
        return JsonObject(
            d + mapOf(
                "site" to (site?.let { buildJsonObject { put("uuid", it.str("uuid").orEmpty()); put("name", it.str("name").orEmpty()); put("country_code", it.str("country_code")?.let(::JsonPrimitive) ?: JsonNull) } } ?: JsonNull),
                "has_profile" to JsonPrimitive(profiles.containsKey(uuid)),
                "photos_count" to JsonPrimitive(photos[uuid]?.size ?: 0),
                "dive_number" to JsonPrimitive(1),
                "visibility_locked" to when (uuid) {
                    in moderated -> JsonPrimitive("moderation")
                    in held -> JsonPrimitive("media")
                    else -> JsonNull
                },
            ),
        )
    }

    // --- HTTP ---

    private fun reply(status: Int, body: JsonElement? = null, headers: Map<String, String> = emptyMap()) =
        HttpResponse(status, headers, body?.toString()?.encodeToByteArray() ?: ByteArray(0))

    private fun error(status: Int, code: String, errors: Map<String, List<String>> = emptyMap()) = reply(
        status,
        buildJsonObject {
            put("message", code); put("code", code)
            put("errors", JsonObject(errors.mapValues { (_, v) -> JsonArray(v.map(::JsonPrimitive)) }))
        },
    )

    override suspend fun httpRequest(method: String, url: String, headers: Map<String, String>, body: ByteArray?, contentType: String?, timeoutMillis: Int): HttpResponse {
        val path = url.substringAfter("/api/v1").substringBefore('?')
        val query = url.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to urlDecode(it.substringAfter('=')) }
        log += "$method $path"
        if (failWhen?.invoke("$method $path") == true) throw NetworkException("coupé")
        if (method == "POST" && path == "/auth/token/exchange") return reply(200, buildJsonObject { put("token", "tok") })
        if (headers["Authorization"] != "Bearer tok") return error(401, "unauthenticated")
        val parts = path.trim('/').split('/')
        val payload = body?.takeIf { contentType?.startsWith("application/json") == true }?.let { json.parseToJsonElement(it.decodeToString()) as? JsonObject }
        return when {
            method == "GET" && path == "/me" -> reply(200, buildJsonObject { put("data", buildJsonObject { put("uuid", accountUuid); put("username", username); put("default_dive_visibility", defaultVisibility) }) })
            method == "GET" && parts[0] == "dives" && parts.size == 2 -> if (parts[1] in dives) reply(200, buildJsonObject { put("data", resource(parts[1])) }) else error(404, "not_found")
            method == "DELETE" && path == "/auth/token" -> reply(204)
            method == "GET" && path == "/sync/changes" -> changes(query)
            method == "POST" && path == "/sync/push" -> push(payload!!)
            method == "GET" && parts[0] == "sites" && parts.size == 2 -> if (alive(parts[1])) reply(200, buildJsonObject { put("data", site(parts[1])) }) else error(404, "not_found")
            parts[0] == "dives" && parts.size == 2 && method == "PATCH" -> patch(parts[1], payload!!)
            parts[0] == "dives" && parts.size == 2 && method == "DELETE" -> {
                if (!dives.containsKey(parts[1])) error(404, "not_found") else { removeDive(parts[1], "2099-01-01T00:00:00Z"); reply(204) }
            }
            parts[0] == "dives" && parts.size == 3 && parts[2] == "profile" && method == "PUT" -> { profiles[parts[1]] = payload!!; touch(parts[1]); reply(200, buildJsonObject { put("data", payload) }) }
            parts[0] == "dives" && parts.size == 4 && parts[2] == "profile" && parts[3] == "full" ->
                profiles[parts[1]]?.let { reply(200, buildJsonObject { put("data", it) }) } ?: error(404, "not_found")
            parts[0] == "dives" && parts.size == 3 && parts[2] == "photos" && method == "GET" ->
                reply(200, buildJsonObject { put("data", JsonArray(photos[parts[1]].orEmpty())) })
            parts[0] == "dives" && parts.size == 3 && parts[2] == "photos" && method == "POST" -> {
                val publish = body?.decodeToString().orEmpty().contains("name=\"publish\"\r\n\r\n1\r\n")
                photoUploads += parts[1] to publish
                if (needsConsent(parts[1]) && !publish) error(409, "publication_required") else {
                    val uuid = publishPhoto(parts[1])
                    reply(201, buildJsonObject { put("data", JsonArray(listOf(photos.getValue(parts[1]).last { it.str("uuid") == uuid }))) })
                }
            }
            parts[0] == "photos" && parts.size == 3 && method == "GET" -> photoBytes[path]?.let { HttpResponse(200, emptyMap(), it) } ?: error(404, "not_found")
            parts[0] == "photos" && parts.size == 2 && method == "DELETE" -> {
                photos.forEach { (dive, l) ->
                    if (l.removeAll { it.str("uuid") == parts[1] }) {
                        if (l.isEmpty()) held.remove(dive)?.let { dives.getValue(dive)["visibility"] = JsonPrimitive(it) }
                        if (dive in dives) touch(dive)
                    }
                }
                reply(204)
            }
            else -> error(404, "not_found")
        }
    }

    private fun changes(query: Map<String, String>): HttpResponse {
        if (staleOnce && query.containsKey("since")) { staleOnce = false; return error(410, "gone") }
        val since = query["since"]?.toIntOrNull() ?: 0
        val entities = query["entities"]?.split(',').orEmpty()
        val list = dives.keys.filter { (seqOf[it] ?: 0) > since }.map { resource(it) }
        val changedSites = sites.keys.filter { (seqOf[siteKey(it)] ?: 0) > since }.map { site(it) }
        return reply(200, buildJsonObject {
            put("cursor", seq.toString()); put("has_more", false); put("server_time", "now")
            put("changes", buildJsonObject {
                if ("dives" in entities) put("dives", JsonArray(list))
                if ("sites" in entities) put("sites", JsonArray(changedSites))
            })
        })
    }

    private fun time(iso: String) = parseInstant(iso)!!.epochSeconds

    private fun push(payload: JsonObject): HttpResponse {
        pushes += payload
        val results = ArrayList<JsonElement>()
        val renamed = HashMap<String, String>()
        val mutations = (payload["mutations"] as JsonArray).map { it as JsonObject }
        // Comme le vrai : sites créés ou modifiés, puis plongées, puis suppressions de sites.
        for (m in mutations.sortedBy { if (it.str("entity") != "sites") 1 else if (it.str("op") == "delete") 2 else 0 }) {
            val uuid = m.str("uuid")!!
            val cua = m.str("client_updated_at")!!
            val data = m["data"] as? JsonObject
            if (m.str("entity") == "sites") {
                results += pushSite(m.str("op")!!, uuid, cua, data, renamed)
            } else {
                val site = data?.str("site_uuid")?.let { renamed[it] ?: it }
                val d = data!!
                val problems = HashMap<String, List<String>>()
                if (d.str("started_at")?.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?""")) != true) problems["started_at"] = listOf("format")
                if (problems.isNotEmpty() || (site != null && !alive(site))) {
                    val code = if (problems.isEmpty()) "invalid_reference" else "validation_failed"
                    if (problems.isEmpty()) problems["site_uuid"] = listOf("site inconnu")
                    results += buildJsonObject {
                        put("entity", "dives"); put("uuid", uuid); put("status", "rejected"); put("code", code)
                        put("errors", JsonObject(problems.mapValues { JsonArray(it.value.map(::JsonPrimitive)) }))
                    }
                    continue
                }
                val existing = dives[uuid]
                val version = existing?.get("client_updated_at")?.let { (it as JsonPrimitive).content }
                when {
                    existing != null && version != null && time(cua) == time(version) -> results += applied(uuid)
                    existing != null && version != null && time(cua) < time(version) ->
                        results += buildJsonObject { put("entity", "dives"); put("uuid", uuid); put("status", "conflict"); put("resource", resource(uuid)) }
                    else -> {
                        // Un upsert REMPLACE la plongée : ce que l'appli ne connaît pas (note, commentaire, visibilité…) est perdu, comme sur le vrai site.
                        val fresh = LinkedHashMap<String, JsonElement>()
                        fresh["uuid"] = JsonPrimitive(uuid)
                        d.forEach { (k, v) -> fresh[k] = v }
                        if (site != null) fresh["site_uuid"] = JsonPrimitive(site)
                        fresh["status"] = JsonPrimitive("complete"); fresh["deleted_at"] = JsonNull
                        fresh["client_updated_at"] = JsonPrimitive(cua)
                        fresh["visibility"] = JsonPrimitive(if (uuid in held) "public" else defaultVisibility)
                        dives[uuid] = fresh
                        touch(uuid)
                        results += applied(uuid)
                    }
                }
            }
        }
        return reply(200, buildJsonObject { put("data", JsonArray(results)); put("summary", buildJsonObject {}) })
    }

    private fun pushSite(op: String, sent: String, cua: String, data: JsonObject?, renamed: HashMap<String, String>): JsonObject {
        // L'identifiant d'un autre membre est remplacé par un identifiant à soi, toujours le même.
        val uuid = if (sent in foreignSites) "mine-$sent" else sent
        if (uuid != sent) renamed[sent] = uuid
        val existing = sites[uuid]
        fun result(status: String, code: String? = null, resource: Boolean = true) = buildJsonObject {
            put("entity", "sites"); put("uuid", sent); put("status", status)
            if (uuid != sent) put("server_uuid", uuid)
            code?.let { put("code", it) }
            if (resource && uuid in sites) put("resource", site(uuid))
        }
        val version = existing?.get("client_updated_at")?.let { (it as JsonPrimitive).content }
        if (op == "delete") {
            if (existing == null || !alive(uuid)) return result("applied")
            val replacedBy = data?.str("replaced_by")?.let { renamed[it] ?: it }
            if (time(cua) < time(version!!)) return result("conflict")
            if (replacedBy != null && (replacedBy == uuid || !alive(replacedBy))) return result("rejected", "invalid_reference", resource = false)
            data?.get("is_shared")?.let { existing["is_shared"] = it }
            deleteSiteOnWeb(uuid, cua, replacedBy)
            return result("applied")
        }
        val d = data!!
        val name = d.str("name")
        val latitude = d.str("latitude")
        if (name.isNullOrBlank() || name.length > 160 || d["is_shared"] is JsonNull || (latitude == null) != (d.str("longitude") == null)) {
            return result("rejected", "validation_failed", resource = false)
        }
        if (existing != null) {
            if (time(cua) == time(version!!)) return result("applied")
            if (time(cua) < time(version)) return result("conflict")
        } else {
            addSite(uuid, name, country = null, lat = null, lon = null)
            sites.getValue(uuid).apply { put("type", JsonNull); put("access", JsonPrimitive("shore")); put("max_depth_m", JsonNull) }
        }
        val site = sites.getValue(uuid)
        // Champ absent : inchangé ; champ à null : effacé.
        d.forEach { (k, v) -> site[k] = if (v is JsonNull && k == "access") JsonPrimitive("shore") else v }
        if ("latitude" in d && "position_source" !in d) site["position_source"] = JsonPrimitive("manual")
        if (site["latitude"] is JsonNull) site["position_source"] = JsonNull
        site["client_updated_at"] = JsonPrimitive(cua)
        site["deleted_at"] = JsonNull
        touch(siteKey(uuid))
        return result("applied")
    }

    private fun applied(uuid: String) = buildJsonObject { put("entity", "dives"); put("uuid", uuid); put("status", "applied"); put("resource", resource(uuid)) }

    private fun patch(uuid: String, body: JsonObject): HttpResponse {
        val d = dives[uuid] ?: return error(404, "not_found")
        val target = body.str("site_uuid")
        if (target != null && !alive(target)) return error(422, "invalid_reference", mapOf("site_uuid" to listOf("site inconnu")))
        patches += uuid to body
        body.forEach { (k, v) -> d[k] = v }
        touch(uuid)
        return reply(200, buildJsonObject { put("data", resource(uuid)) })
    }

    override fun openMap(latitude: Double, longitude: Double, label: String) {}
    override fun setLandscape(landscape: Boolean) = false
    override fun shareText(text: String) {}
    override fun openLink(url: String) {}
    override fun systemLanguage() = "fr"
    override suspend fun saveTextFile(suggestedName: String, text: String) = false
    override suspend fun openTextFile(): String? = null
    override suspend fun openFileBytes(): ByteArray? = null
}
