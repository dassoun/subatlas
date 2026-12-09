package com.sensitivemobility.sensidive

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * État de la synchronisation avec Sensidive.com. Il vit dans son propre fichier (`nobackup/sync.json`), hors de `dives.json` et
 * de la sauvegarde, et hors des sauvegardes automatiques du système. Le jeton d'accès n'y est JAMAIS : il est dans un stockage
 * secret à part (voir [SecretStore]).
 *
 * Les plongées et sites sont désignés par leur uuid, qui est aussi celui du serveur : à l'envoi on le fournit, à la réception
 * ou au rapprochement l'élément local l'adopte. Une entrée dans [dives] ou [sites] signifie « le serveur connaît cet élément ».
 */
@Serializable
data class SyncState(
    /** Le modèle des sites pour lequel cet état a été écrit : voir [SITE_MODEL]. */
    val model: Int = 0,
    /** L'appli s'est déconnectée à cause du nouveau modèle : à dire jusqu'à la prochaine connexion. */
    val reconnectNeeded: Boolean = false,
    /** Adresse du serveur, sans barre finale (« https://sensidive.com »). */
    val server: String = "",
    /** Identifiant de cette installation (uuid v4), créé une fois ; envoyé dans `X-Device-Id`. */
    val deviceId: String = "",
    /** Nom d'utilisateur du compte connecté (`GET /me`) ; vide tant que l'appli n'est pas connectée. */
    val account: String = "",
    /** Dernier compte connecté : à la reconnexion au même compte, on garde l'état ; avec un autre compte, on repart de zéro. */
    val lastAccount: String = "",
    /**
     * Identifiant du compte [lastAccount] (`GET /me`) : un compte recréé sous le même nom en a un autre. Vide avec un
     * [lastAccount] : état d'une version qui ne le notait pas, confronté au site à la prochaine synchro (voir `SyncEngine`).
     */
    val accountUuid: String = "",
    /** Dernière synchro menée à son terme (instant ISO 8601). */
    val lastSync: String = "",
    /** Curseur opaque de `/sync/changes`, mémorisé tel quel pour le compte [account] ; vide : prochaine synchro complète. */
    val cursor: String = "",
    val dives: Map<String, SyncedDive> = emptyMap(),
    val sites: Map<String, SyncedSite> = emptyMap(),
    /** Photos : identifiant dans l'appli ([DivePhoto.id]) → photo du site. Une photo qui y figure n'est jamais renvoyée. */
    val photos: Map<String, SyncedPhoto> = emptyMap(),
    /** Photo en cours d'envoi (id dans l'appli → uuid de plongée) : si l'appli est coupée au mauvais moment, on la retrouve sur le site au lieu de l'envoyer deux fois. */
    val pendingPhotos: Map<String, String> = emptyMap(),
    /**
     * La visibilité de chaque plongée sur le site (clé : uuid), telle que le site la donne. En lecture seule dans l'appli,
     * jamais envoyée, et rangée à part des plongées : la changer ne les rend pas « modifiées ».
     */
    val visibility: Map<String, ServerVisibility> = emptyMap(),
    /** La visibilité de toutes les plongées a été lue une fois ; sinon la prochaine synchro relit tout. */
    val visibilityRead: Boolean = false,
    /**
     * Plongées gardées d'un seul côté, pour de bon : supprimées du site mais gardées dans l'appli, ou supprimées dans l'appli
     * mais gardées sur le site. Elles ne sont plus jamais synchronisées (ni reçues, ni envoyées, ni reproposées).
     */
    val detached: Set<String> = emptySet(),
    /** Plongées supprimées dans l'appli, en attente de confirmation de leur suppression sur le site (clé : uuid). */
    val tombstones: Map<String, Tombstone> = emptyMap(),
    /** Réglages de cette installation : photos reçues ou envoyées, suppressions. Gardés quand on change de compte. */
    val prefs: SyncPrefs = SyncPrefs(),
    /**
     * Des photos du site ont été laissées de côté parce que le réglage « Recevoir les photos » était coupé. Ces plongées ne
     * reviendront pas d'elles-mêmes dans le flux des changements : la première synchro réglage remis relit donc tout le flux.
     */
    val photosSkipped: Boolean = false,
) {
    val connected: Boolean get() = account.isNotBlank()
}

/** Que faire d'une suppression faite d'un côté, quand l'autre côté a encore l'élément. */
@Serializable
enum class SyncRule {
    /** L'élément reste de l'autre côté, pour de bon : il n'est plus reproposé. */
    KEEP,

    /** La suppression est reprise de l'autre côté, sans demander (elle figure à l'aperçu). */
    APPLY,

    /** L'aperçu liste les éléments, à cocher un par un. */
    ASK,
}

/**
 * Les réglages de synchro de cette installation (pas du compte : la place et l'usage dépendent de l'appareil). Par défaut, les
 * photos circulent dans les deux sens et aucune suppression n'est reprise de l'autre côté. Les sites n'ont pas de réglage : leurs
 * suppressions et fusions de doublons partent toujours au site.
 */
@Serializable
data class SyncPrefs(
    /** Télécharger les photos ajoutées sur le site. Sinon elles y restent. */
    val receivePhotos: Boolean = true,
    /** Envoyer les photos de l'appli (avec l'accord de publication habituel). Sinon elles restent sur le téléphone. */
    val sendPhotos: Boolean = true,
    /** Une photo supprimée dans l'appli. */
    val photoDeletedHere: SyncRule = SyncRule.KEEP,
    /** Une plongée supprimée dans l'appli. */
    val diveDeletedHere: SyncRule = SyncRule.KEEP,
    /** Une plongée supprimée sur le site. */
    val diveDeletedThere: SyncRule = SyncRule.KEEP,
)

/** Qui voit une plongée sur le site (`private`, `friends`, `organisation`, `public`) et ce qui empêche d'en changer. */
@Serializable
data class ServerVisibility(
    val value: String = "",
    /** `visibility_locked` : « media » (publique tant qu'elle a une photo ou une vidéo), « moderation », ou vide. */
    val lock: String = "",
) {
    /** Une photo ajoutée à cette plongée la rendrait publique : le site exige l'accord du plongeur. */
    val needsConsent: Boolean get() = lock.isEmpty() && value != "public"
}

/** Ce que l'on sait d'une plongée connue du serveur, à la fin de la dernière synchro réussie de cette plongée. */
@Serializable
data class SyncedDive(
    /** `client_updated_at` tel que le serveur le garde : une plongée reçue qui le porte est notre propre écho. */
    val serverClientUpdatedAt: String = "",
    /** [Dive.updatedAt] local au moment de cette synchro. */
    val localUpdatedAt: String = "",
    /**
     * Valeur de chaque champ géré par l'appli (voir `SyncMapping`) à cette synchro, au format JSON de l'API : la différence avec
     * l'état courant donne les seuls champs à envoyer par PATCH, et dit si la plongée locale a été modifiée depuis.
     */
    val fields: JsonObject = JsonObject(emptyMap()),
    /** Empreinte de la courbe déjà envoyée ou reçue ; vide : pas de courbe côté serveur. */
    val profileHash: String = "",
    /**
     * Le serveur avait un site pour cette plongée à cette synchro : s'il n'en a plus, c'est qu'il l'a retiré. `null`
     * (enregistré par une version précédente) : on ne sait pas, la plongée garde son site.
     */
    val serverHasSite: Boolean? = null,
    /**
     * Le site que le serveur avait pour cette plongée (uuid ; vide : aucun). Il peut différer de celui d'ici (plongée
     * rapprochée) : seul son changement dit que le serveur l'a déplacée. `null` : inconnu.
     */
    val serverSite: String? = null,
)

@Serializable
data class SyncedSite(
    /** `client_updated_at` tel que le serveur le garde. */
    val serverClientUpdatedAt: String = "",
    /** [DiveSite.updatedAt] local au moment de cette synchro. */
    val localUpdatedAt: String = "",
    /** Le site tel qu'il a été envoyé ou reçu (`SyncMapping.siteFields`) : un écart veut dire « modifié ici ». */
    val fields: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class SyncedPhoto(
    val serverUuid: String,
    val diveUuid: String,
    /** Retirée de l'appli seulement : elle reste sur le site, et n'y est ni retirée ni retéléchargée. */
    val removedHere: Boolean = false,
)

@Serializable
data class Tombstone(
    /** Quand la plongée a été constatée supprimée dans l'appli. */
    val deletedAt: String,
    /** L'utilisateur a refusé de supprimer la plongée du site : on ne le reproposera pas. */
    val declined: Boolean = false,
)

/** Un site par plongeur : le serveur et l'échange des sites ont changé. */
const val SITE_MODEL = 2

/** Lecture et écriture de [SyncState] dans le fichier d'état de synchro. */
class SyncStore(private val storage: Storage) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    /** Cette ouverture a effacé l'état d'avant le nouveau modèle : le jeton est à oublier aussi. */
    var wasReset = false
        private set

    private var unsaved = false

    var state: SyncState = load()
        private set

    /**
     * L'état enregistré. Écrit pour l'ancien modèle, il perd les sites et le curseur, et le compte est déconnecté : le serveur
     * a changé, il faut se reconnecter. L'état des plongées est gardé.
     */
    private fun load(): SyncState {
        val saved = storage.read(FILE)?.let { runCatching { json.decodeFromString(SyncState.serializer(), it) }.getOrNull() }
            ?: return SyncState(model = SITE_MODEL)
        if (saved.model >= SITE_MODEL) return saved
        wasReset = true
        val fresh = saved.copy(model = SITE_MODEL, sites = emptyMap(), cursor = "", account = "", reconnectNeeded = saved.account.isNotBlank())
        storage.write(FILE, json.encodeToString(SyncState.serializer(), fresh))
        return fresh
    }

    /** Modifie l'état et l'enregistre aussitôt (une coupure en pleine synchro ne perd rien de ce qui est déjà confirmé). */
    fun update(transform: (SyncState) -> SyncState): SyncState {
        state = transform(state)
        flush(force = true)
        return state
    }

    /** Modifie l'état en mémoire seulement : pour les longues séries, suivies d'un [flush] tous les quelques éléments. */
    fun mutate(transform: (SyncState) -> SyncState) {
        state = transform(state)
        unsaved = true
    }

    fun flush(force: Boolean = false) {
        if (!unsaved && !force) return
        storage.write(FILE, json.encodeToString(SyncState.serializer(), state))
        unsaved = false
    }

    /** Identifiant de cette installation : créé à la première demande, puis conservé. */
    fun deviceId(): String = state.deviceId.ifBlank { newUuid().also { id -> update { it.copy(deviceId = id) } } }

    companion object {
        /** Le préfixe « nobackup/ » demande au stockage de ne pas inclure ce fichier dans les sauvegardes automatiques. */
        const val FILE = "nobackup/sync.json"
    }
}

/**
 * Stockage du jeton d'accès. L'implémentation Android le chiffre avec une clé du Keystore, dans un fichier exclu des sauvegardes.
 * Le jeton n'est jamais journalisé ni exporté.
 */
interface SecretStore {
    fun get(): String?
    fun set(token: String)
    fun clear()
}
