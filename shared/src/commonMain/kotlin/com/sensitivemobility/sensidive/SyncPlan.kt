package com.sensitivemobility.sensidive

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** Étapes d'une synchronisation, pour la progression affichée. */
enum class SyncPhase { READING, SITE_DETAILS, APPLYING, SENDING_SITES, SENDING_DIVES, PROFILES, PHOTOS, DELETING }

class SyncProgress(val phase: SyncPhase, val done: Int = 0, val total: Int = 0, val waitSeconds: Int = 0)

enum class ConflictKind {
    /** Plongée modifiée dans l'appli ET sur le site depuis la dernière synchro. */
    BOTH_EDITED,

    /** Plongée supprimée dans l'appli, mais modifiée sur le site depuis. */
    DELETED_HERE_EDITED_THERE,
}

/** Plongée telle que le site la renvoie dans le flux de changements. */
internal class RemoteDive(val json: JsonObject) {
    val uuid: String = json.str("uuid").orEmpty()
    val deleted: Boolean = json.str("deleted_at") != null
    val status: String = json.str("status") ?: "complete"
    val clientUpdatedAt: String = json.str("client_updated_at").orEmpty()
    val hasProfile: Boolean = json.str("has_profile") == "true"
    val photosCount: Int = json.dbl("photos_count")?.toInt() ?: 0
    val siteJson: JsonObject? = json["site"] as? JsonObject
    val siteUuid: String? = json.str("site_uuid") ?: siteJson?.str("uuid")
    val startedAt: String = json.str("started_at").orEmpty()
    val date: String get() = startedAt.take(10)
}

/**
 * Une plongée changée des deux côtés. La dernière modification gagne ([appWins] : c'est celle de l'appli) ; supprimée ici et
 * modifiée sur le site, elle revient, rien ne disant laquelle des deux est la dernière.
 */
internal class SyncConflict(val uuid: String, val dive: Dive?, val remote: RemoteDive, val kind: ConflictKind, val appWins: Boolean = false)

/** Un site tel que le site web le renvoie dans le flux de changements (docs/plan-sites-web.md § 6.2). */
internal class RemoteSite(val json: JsonObject) {
    val uuid: String = json.str("uuid").orEmpty()
    val deleted: Boolean = json.str("deleted_at") != null
    val name: String = json.str("name").orEmpty()
    val clientUpdatedAt: String = json.str("client_updated_at").orEmpty()
}

internal enum class SiteChangeKind { NEW, UPDATE, DELETE }

/** Un changement de site venu de Sensidive.com, compté dans l'aperçu. */
internal class IncomingSite(val kind: SiteChangeKind, val remote: RemoteSite, val name: String)

/** Une plongée supprimée d'un côté, avec de quoi la reconnaître dans l'aperçu (date et nom du site). */
internal class LocalDeletion(val uuid: String, val date: String, val siteName: String) {
    val label: String get() = listOf(date, siteName).filter { it.isNotBlank() }.joinToString(" ")
}

/** Les photos retirées dans l'appli, rangées par plongée (identifiants dans l'appli) : l'aperçu les propose plongée par plongée. */
internal class PhotoRemoval(val diveUuid: String, val date: String, val siteName: String, val photoIds: List<String>) {
    val label: String get() = listOf(date, siteName).filter { it.isNotBlank() }.joinToString(" ")
}

/** Aperçu d'une synchro : tout ce qui a été lu sur le site et ce qui serait fait, sans que rien n'ait été modifié. */
internal class SyncPlan(
    val fullResync: Boolean,
    val cursor: String,
    val incomingNew: List<RemoteDive>,
    val incomingUpdate: List<Pair<Dive, RemoteDive>>,
    /** Modifiée sur le site mais identique dans l'appli : on met seulement l'état de synchro à jour. */
    val refreshOnly: List<Pair<Dive, RemoteDive>>,
    val matched: List<Pair<Dive, RemoteDive>>,
    val conflicts: List<SyncConflict>,
    val remoteDeleted: List<Pair<Dive, RemoteDive>>,
    /** Les mêmes, pour l'aperçu. */
    val remoteDeletedItems: List<LocalDeletion>,
    /** Supprimées sur le site mais modifiées dans l'appli depuis : gardées. */
    val remoteDeletedKept: List<Dive>,
    /** Supprimées des deux côtés : seul l'état de synchro est nettoyé. */
    val remoteGone: List<String>,
    val localDeleted: List<LocalDeletion>,
    /** Sites créés, modifiés ou supprimés sur le site web. */
    val incomingSites: List<IncomingSite>,
    /** Sites reçus qui ne changent rien (notre propre écho) : seul l'état de synchro est mis à jour. */
    val silentSites: List<RemoteSite>,
    /** Suppressions faites ici que le site web a à connaître. */
    val siteDeletions: List<SiteDeletion>,
    /** Plongées dont le site web a changé le site sans autre modification. */
    val siteMoves: List<Pair<Dive, RemoteDive>>,
    val newDives: List<Dive>,
    val updatedDives: List<Dive>,
    val sitesToSend: List<DiveSite>,
    /** Photos retirées dans l'appli, qui sont encore sur le site. */
    val photoRemovals: List<PhotoRemoval>,
    val profilesToSend: Int,
    val photosToSend: Int,
    val profilesToReceive: Int,
    val photosToReceive: Int,
    /** Plongées (uuid) que l'envoi de leurs photos rendrait publiques : l'accord est demandé une fois pour toutes. */
    val publication: Set<String>,
    /** Plongées que le site a dotées de photos sans changer leur date. */
    val morePhotos: List<RemoteDive>,
    /** Photos de l'appli qui ne partent pas parce que le réglage « Envoyer mes photos » est coupé (information seulement). */
    val photosHeldBack: Int = 0,
    /** Photos du site qui ne viennent pas parce que le réglage « Recevoir les photos » est coupé (information seulement). */
    val photosLeftOnSite: Int = 0,
) {
    val photosToRemove: List<String> get() = photoRemovals.flatMap { it.photoIds }
    val toSendDives: Int get() = newDives.size + updatedDives.size
    val toReceive: Int get() = incomingNew.size + incomingUpdate.size

    /** Rien à faire (hors mise à jour silencieuse de l'état de synchro). */
    val isEmpty: Boolean
        get() = toSendDives == 0 && sitesToSend.isEmpty() && toReceive == 0 && matched.isEmpty() && conflicts.isEmpty() &&
            remoteDeleted.isEmpty() && remoteDeletedKept.isEmpty() && localDeleted.isEmpty() && photosToRemove.isEmpty() &&
            profilesToSend == 0 && photosToSend == 0 && profilesToReceive == 0 && photosToReceive == 0 &&
            incomingSites.isEmpty() && siteDeletions.isEmpty() && siteMoves.isEmpty()
}

/**
 * Les choix faits à la confirmation. Pour chaque suppression à l'aperçu, l'élément est dans l'ensemble (la suppression est
 * reprise de l'autre côté) ou n'y est pas (il reste de l'autre côté, pour de bon : il ne sera plus reproposé). Fermer l'aperçu sans
 * confirmer ne décide rien.
 */
internal class SyncDecisions(
    /** L'accord du plongeur pour rendre publiques les plongées de [SyncPlan.publication]. Sinon leurs photos restent ici. */
    val publish: Boolean = false,
    /** Plongées supprimées sur le site (uuid) à retirer aussi de l'appli. */
    val removeFromApp: Set<String> = emptySet(),
    /** Plongées supprimées dans l'appli (uuid) à supprimer aussi du site. */
    val deleteOnSite: Set<String> = emptySet(),
    /** Photos retirées dans l'appli (identifiants dans l'appli) à retirer aussi du site. */
    val removePhotosFromSite: Set<String> = emptySet(),
) {
    companion object {
        /**
         * Ce que les réglages décident d'avance : [SyncRule.APPLY] reprend toutes les suppressions, [SyncRule.KEEP] aucune, et
         * [SyncRule.ASK] part de « aucune » (l'aperçu laisse cocher).
         */
        fun fromPrefs(plan: SyncPlan, prefs: SyncPrefs, publish: Boolean = false) = SyncDecisions(
            publish = publish,
            removeFromApp = if (prefs.diveDeletedThere == SyncRule.APPLY) plan.remoteDeleted.mapTo(HashSet()) { it.first.uuid } else emptySet(),
            deleteOnSite = if (prefs.diveDeletedHere == SyncRule.APPLY) plan.localDeleted.mapTo(HashSet()) { it.uuid } else emptySet(),
            removePhotosFromSite = if (prefs.photoDeletedHere == SyncRule.APPLY) plan.photosToRemove.toHashSet() else emptySet(),
        )
    }
}

/** Une plongée ou un site refusé, avec le motif champ par champ. */
class Rejection(val label: String, val code: String, val errors: Map<String, List<String>> = emptyMap())

sealed interface SyncFailure {
    /** Jeton révoqué ou expiré : l'appli repasse en « déconnecté ». */
    data object Unauthenticated : SyncFailure
    data class RateLimited(val seconds: Int) : SyncFailure
    data object Network : SyncFailure
    data object Insecure : SyncFailure
    data class Api(val code: String, val message: String) : SyncFailure
}

class SyncReport {
    var sentDives = 0
    var sentSites = 0
    var receivedSites = 0
    var removedSites = 0
    var deletedSites = 0
    var receivedDives = 0
    var matchedDives = 0
    var removedFromApp = 0
    var deletedFromSite = 0
    /** Plongées gardées dans l'appli alors qu'elles sont supprimées du site (par choix, ou parce qu'elles ont été modifiées ici). */
    var keptDeletedOnSite = 0
    /** Plongées supprimées dans l'appli et gardées sur le site, par choix. */
    var keptOnSite = 0
    /** Photos retirées dans l'appli et gardées sur le site, par choix. */
    var photosKeptOnSite = 0
    var profilesSent = 0
    var profilesReceived = 0
    var photosSent = 0
    var photosReceived = 0
    var photosRemoved = 0
    /** Photos restées sur le téléphone : l'accord pour publier leur plongée n'a pas été donné. */
    var photosKeptPrivate = 0
    /** Photos restées sur le téléphone : leur plongée a changé sur le site depuis l'aperçu, l'accord reste à demander. */
    var photosToAsk = 0
    var conflictsResolved = 0
    var conflictsPending = 0
    var fullResync = false
    val rejected = ArrayList<Rejection>()
    var failure: SyncFailure? = null
    var finished = false
}

/** Résultat d'une lecture du flux : pour les tests et l'aperçu. */
internal class Fetched(val dives: List<RemoteDive>, val sites: List<RemoteSite>, val cursor: String)

internal fun JsonArray?.objects(): List<JsonObject> = orEmpty().mapNotNull { it as? JsonObject }
