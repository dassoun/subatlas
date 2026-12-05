package com.sensitivemobility.sensidive

/** Textes de la synchronisation avec Sensidive.com (français et anglais, comme le reste de l'appli : voir [Strings.sync]). */
interface SyncStrings {
    val title: String
    val hint: String
    val serverLabel: String
    val codeLabel: String
    val codeHelp: String
    val connect: String
    val connecting: String
    val useEmulator: String
    val linkReceived: String
    fun connectedAs(name: String): String
    fun lastSync(date: String): String
    val neverSynced: String
    val syncNow: String
    /** Après le changement de modèle des sites : pourquoi l'appli est déconnectée. */
    val reconnectNeeded: String
    val disconnect: String
    val disconnectTitle: String
    val disconnectMessage: String
    val cancelSync: String
    val close: String

    // Erreurs
    val errInvalidServer: String
    val errInsecure: String
    val errInvalidCode: String
    val errNetwork: String
    val errExpired: String
    fun errRateLimited(seconds: Int): String
    fun errApi(code: String, message: String): String

    // Progression
    val phaseReading: String
    val phaseSites: String
    val phaseApplying: String
    val phaseSendingSites: String
    val phaseSendingDives: String
    val phaseProfiles: String
    val phasePhotos: String
    val phaseDeleting: String
    fun waiting(seconds: Int): String
    fun progress(done: Int, total: Int): String

    // Aperçu
    val previewTitle: String
    val previewIntro: String
    val upToDate: String
    val fullSyncNote: String
    fun toSend(dives: Int, sites: Int): String
    fun toReceive(dives: Int): String
    fun matchedLine(n: Int): String
    fun profilesLine(send: Int, receive: Int): String
    fun photosLine(send: Int, receive: Int, remove: Int): String
    val removePhotos: String
    fun applyDeletions(n: Int): String
    fun deletionsHint(fromApp: Int, fromSite: Int): String
    fun conflictsLine(fromApp: Int, fromSite: Int): String
    fun restoredLine(n: Int): String
    fun keptLine(n: Int): String
    val runSync: String
    fun movedLine(n: Int): String
    fun sharedLine(n: Int): String
    fun sitesReceivedLine(added: Int, updated: Int, removed: Int): String
    fun sitesDeletedLine(n: Int, replaced: Int): String

    // Rapport
    val reportTitle: String
    val reportInterrupted: String
    val reportDone: String
    fun reportSent(dives: Int, sites: Int): String
    fun reportReceived(n: Int): String
    fun reportMatched(n: Int): String
    fun reportRemoved(fromApp: Int, fromSite: Int): String
    fun reportProfiles(sent: Int, received: Int): String
    fun reportPhotos(sent: Int, received: Int, removed: Int): String
    fun reportConflicts(resolved: Int, pending: Int): String
    fun reportKept(n: Int): String
    fun reportRejected(n: Int): String
    val reportFullSync: String
    val reportNothing: String
    fun reportSites(received: Int, removed: Int, deleted: Int): String
    val replacementGone: String
    val publicationTitle: String
    fun publicationMessage(n: Int): String
    val publicationYes: String
    val publicationNo: String
    fun reportKeptPrivate(n: Int): String
    fun reportToAsk(n: Int): String
    val onSiteTitle: String
    fun visibilityName(value: String): String
    /** La raison d'un verrou (`media` ou `moderation`) ; `null` sans verrou. */
    fun visibilityLock(lock: String): String?
}

object FrSyncStrings : SyncStrings {
    override val title = "Synchronisation Sensidive.com"
    override val hint = "Facultatif. Envoyez vos sites et vos plongées (avec leurs courbes et photos) sur votre compte Sensidive.com et recevez ceux du site. Rien ne part en arrière-plan : tout se fait quand vous appuyez sur « Synchroniser », et rien n'est envoyé, reçu, remplacé ni supprimé sans votre confirmation."
    override val serverLabel = "Adresse du serveur"
    override val codeLabel = "Code de connexion"
    override val codeHelp = "Sur le site : Réglages > Appareils et API > « Connecter un appareil »."
    override val connect = "Connecter"
    override val connecting = "Connexion…"
    override val useEmulator = "Émulateur : http://10.0.2.2:8080"
    override val linkReceived = "Lien de connexion reçu : vérifiez l'adresse, puis appuyez sur « Connecter »."
    override fun connectedAs(name: String) = "Connecté : $name"
    override fun lastSync(date: String) = "Dernière synchronisation : $date"
    override val neverSynced = "Pas encore synchronisé"
    override val syncNow = "Synchroniser"
    override val reconnectNeeded = "La gestion des sites a changé : reconnectez l'appli avec un nouveau code pour synchroniser."
    override val disconnect = "Se déconnecter"
    override val disconnectTitle = "Se déconnecter ?"
    override val disconnectMessage = "L'appli ne synchronisera plus tant que vous ne vous reconnectez pas. Vos plongées restent dans l'appli et sur le site."
    override val cancelSync = "Interrompre"
    override val close = "Fermer"

    override val errInvalidServer = "Adresse du serveur invalide."
    override val errInsecure = "Connexion non chiffrée refusée : utilisez une adresse en https://."
    override val errInvalidCode = "Code refusé ou expiré. Générez-en un nouveau sur le site."
    override val errNetwork = "Impossible de joindre le serveur. Vérifiez la connexion et l'adresse."
    override val errExpired = "Session expirée ou révoquée : reconnectez l'appareil."
    override fun errRateLimited(seconds: Int) = "Trop de requêtes : réessayez dans $seconds s."
    override fun errApi(code: String, message: String) = "Le serveur a répondu : $message ($code)"

    override val phaseReading = "Lecture des modifications du site"
    override val phaseSites = "Lecture des sites"
    override val phaseApplying = "Réception"
    override val phaseSendingSites = "Envoi des sites"
    override val phaseSendingDives = "Envoi des plongées"
    override val phaseProfiles = "Courbes"
    override val phasePhotos = "Photos"
    override val phaseDeleting = "Suppressions"
    override fun waiting(seconds: Int) = "Limite du serveur atteinte : reprise dans $seconds s"
    override fun progress(done: Int, total: Int) = if (total > 0) "$done / $total" else "$done"

    override val previewTitle = "Synchronisation : aperçu"
    override val previewIntro = "Rien n'a encore été modifié. Vérifiez, puis confirmez."
    override val upToDate = "Tout est à jour."
    override val fullSyncNote = "Synchronisation complète du site (première synchronisation, ou curseur périmé)."
    override fun toSend(dives: Int, sites: Int) = "À envoyer : $dives plongée${if (dives > 1) "s" else ""}, $sites site${if (sites > 1) "s" else ""}."
    override fun toReceive(dives: Int) = "À recevoir : $dives plongée${if (dives > 1) "s" else ""}."
    override fun matchedLine(n: Int) = "Déjà présentes (rapprochées) : $n."
    override fun profilesLine(send: Int, receive: Int) = "Courbes : $send à envoyer, $receive à recevoir."
    override fun photosLine(send: Int, receive: Int, remove: Int) = "Photos : $send à envoyer, $receive à recevoir" + (if (remove > 0) ", $remove à retirer du site." else ".")
    override val removePhotos = "Retirer du site les photos supprimées dans l'appli"
    override fun applyDeletions(n: Int) = "Appliquer les suppressions de plongées ($n)"
    override fun deletionsHint(fromApp: Int, fromSite: Int) =
        "$fromApp à retirer de l'appli (supprimées sur le site), $fromSite à supprimer sur le site (supprimées dans l'appli). Case décochée : rien n'est supprimé, elles vous seront reproposées."
    override fun conflictsLine(fromApp: Int, fromSite: Int) =
        "Plongées modifiées des deux côtés : ${fromApp + fromSite}. La plus récente est gardée : $fromApp de l'appli, $fromSite du site."
    override fun restoredLine(n: Int) = "Supprimées dans l'appli mais modifiées sur le site depuis : $n. Elles reviennent dans l'appli."
    override fun keptLine(n: Int) = "Supprimées sur le site mais modifiées dans l'appli : $n. Elles restent dans l'appli et ne seront plus synchronisées."
    override val runSync = "Synchroniser"

    override val reportTitle = "Rapport de synchronisation"
    override val reportInterrupted = "Synchronisation interrompue. Relancez-la : elle reprendra là où elle s'est arrêtée, sans doublon."
    override val reportDone = "Synchronisation terminée."
    override fun reportSent(dives: Int, sites: Int) = "Envoyées : $dives plongée${if (dives > 1) "s" else ""}, $sites site${if (sites > 1) "s" else ""}."
    override fun reportReceived(n: Int) = "Reçues : $n plongée${if (n > 1) "s" else ""}."
    override fun reportMatched(n: Int) = "Rapprochées : $n."
    override fun reportRemoved(fromApp: Int, fromSite: Int) = "Supprimées : $fromApp dans l'appli, $fromSite sur le site."
    override fun reportProfiles(sent: Int, received: Int) = "Courbes : $sent envoyées, $received reçues."
    override fun reportPhotos(sent: Int, received: Int, removed: Int) = "Photos : $sent envoyées, $received reçues, $removed retirées du site."
    override fun reportConflicts(resolved: Int, pending: Int) = "Conflits : $resolved résolus, $pending en attente."
    override fun reportKept(n: Int) = "Gardées dans l'appli (supprimées sur le site) : $n."
    override fun reportRejected(n: Int) = "Refusées par le site : $n"
    override val reportFullSync = "Synchronisation complète du site effectuée."
    override val reportNothing = "Rien à synchroniser."
    override fun movedLine(n: Int) = "Plongées qui changent de site : $n."
    override fun sharedLine(n: Int) = "Parmi ces sites, $n ${if (n > 1) "seront proposés" else "sera proposé"} aux autres plongeurs, sans votre nom ni vos notes."
    override fun sitesReceivedLine(added: Int, updated: Int, removed: Int) =
        "Sites venus du site web : $added nouveau${if (added > 1) "x" else ""}, $updated modifié${if (updated > 1) "s" else ""}, $removed à retirer de l'appli."
    override fun sitesDeletedLine(n: Int, replaced: Int) =
        "Sites à supprimer sur le site web : $n" + (if (replaced > 0) ", dont $replaced remplacé${if (replaced > 1) "s" else ""} par un autre." else ".")
    override fun reportSites(received: Int, removed: Int, deleted: Int) =
        "Sites : $received reçu${if (received > 1) "s" else ""}, $removed retiré${if (removed > 1) "s" else ""} de l'appli, $deleted supprimé${if (deleted > 1) "s" else ""} sur le site."
    override val replacementGone = "le site de remplacement n'existe plus sur Sensidive.com ; celui-ci est retiré sans remplaçant"
    override val publicationTitle = "Photos et plongées publiques"
    override fun publicationMessage(n: Int) =
        (if (n > 1) "$n plongées deviendront publiques, avec leurs photos." else "1 plongée deviendra publique, avec ses photos.") +
            " Les noms de vos équipiers restent masqués aux autres.\n\nNon : ces photos restent sur le téléphone, le reste de la synchro se fait."
    override val publicationYes = "Oui"
    override val publicationNo = "Non"
    override fun reportKeptPrivate(n: Int) = "Photos restées sur le téléphone, sans votre accord pour publier : $n."
    override fun reportToAsk(n: Int) =
        "Photos restées sur le téléphone, leur plongée ayant changé sur le site : $n. La question vous sera posée à la prochaine synchro."
    override val onSiteTitle = "Sur Sensidive.com"
    override fun visibilityName(value: String) = when (value) {
        "private" -> "Privée"
        "friends" -> "Amis"
        "organisation" -> "Structure"
        "public" -> "Publique"
        else -> value
    }
    override fun visibilityLock(lock: String) = when (lock) {
        "media" -> "Verrouillée : publique tant qu'elle a une photo ou une vidéo."
        "moderation" -> "Verrouillée : retirée par la modération, elle reste privée."
        else -> null
    }
}

object EnSyncStrings : SyncStrings {
    override val title = "Sensidive.com sync"
    override val hint = "Optional. Send your sites and dives (with their profiles and photos) to your Sensidive.com account and receive the ones from the website. Nothing runs in the background: it all happens when you tap “Sync”, and nothing is sent, received, replaced or deleted without your confirmation."
    override val serverLabel = "Server address"
    override val codeLabel = "Connection code"
    override val codeHelp = "On the website: Settings > Devices and API > “Connect a device”."
    override val connect = "Connect"
    override val connecting = "Connecting…"
    override val useEmulator = "Emulator: http://10.0.2.2:8080"
    override val linkReceived = "Connection link received: check the address, then tap “Connect”."
    override fun connectedAs(name: String) = "Connected: $name"
    override fun lastSync(date: String) = "Last sync: $date"
    override val neverSynced = "Not synced yet"
    override val syncNow = "Sync"
    override val reconnectNeeded = "Site handling has changed: connect the app again with a new code to sync."
    override val disconnect = "Disconnect"
    override val disconnectTitle = "Disconnect?"
    override val disconnectMessage = "The app will stop syncing until you connect again. Your dives stay in the app and on the website."
    override val cancelSync = "Stop"
    override val close = "Close"

    override val errInvalidServer = "Invalid server address."
    override val errInsecure = "Unencrypted connection refused: use an https:// address."
    override val errInvalidCode = "Code refused or expired. Generate a new one on the website."
    override val errNetwork = "Cannot reach the server. Check your connection and the address."
    override val errExpired = "Session expired or revoked: connect the device again."
    override fun errRateLimited(seconds: Int) = "Too many requests: try again in $seconds s."
    override fun errApi(code: String, message: String) = "The server answered: $message ($code)"

    override val phaseReading = "Reading changes from the website"
    override val phaseSites = "Reading sites"
    override val phaseApplying = "Receiving"
    override val phaseSendingSites = "Sending sites"
    override val phaseSendingDives = "Sending dives"
    override val phaseProfiles = "Profiles"
    override val phasePhotos = "Photos"
    override val phaseDeleting = "Deletions"
    override fun waiting(seconds: Int) = "Server limit reached: resuming in $seconds s"
    override fun progress(done: Int, total: Int) = if (total > 0) "$done / $total" else "$done"

    override val previewTitle = "Sync: preview"
    override val previewIntro = "Nothing has been changed yet. Check, then confirm."
    override val upToDate = "Everything is up to date."
    override val fullSyncNote = "Full sync of the website (first sync, or the cursor expired)."
    override fun toSend(dives: Int, sites: Int) = "To send: $dives dive${if (dives != 1) "s" else ""}, $sites site${if (sites != 1) "s" else ""}."
    override fun toReceive(dives: Int) = "To receive: $dives dive${if (dives != 1) "s" else ""}."
    override fun matchedLine(n: Int) = "Already present (matched): $n."
    override fun profilesLine(send: Int, receive: Int) = "Profiles: $send to send, $receive to receive."
    override fun photosLine(send: Int, receive: Int, remove: Int) = "Photos: $send to send, $receive to receive" + (if (remove > 0) ", $remove to remove from the site." else ".")
    override val removePhotos = "Remove from the website the photos deleted in the app"
    override fun applyDeletions(n: Int) = "Apply the dive deletions ($n)"
    override fun deletionsHint(fromApp: Int, fromSite: Int) =
        "$fromApp to remove from the app (deleted on the website), $fromSite to delete on the website (deleted in the app). Unticked: nothing is deleted and they will be offered again."
    override fun conflictsLine(fromApp: Int, fromSite: Int) =
        "Dives changed on both sides: ${fromApp + fromSite}. The most recent one is kept: $fromApp from the app, $fromSite from the website."
    override fun restoredLine(n: Int) = "Deleted in the app but changed on the website since: $n. They come back to the app."
    override fun keptLine(n: Int) = "Deleted on the website but changed in the app: $n. They stay in the app and will no longer be synced."
    override val runSync = "Sync"

    override val reportTitle = "Sync report"
    override val reportInterrupted = "Sync interrupted. Run it again: it resumes where it stopped, without duplicates."
    override val reportDone = "Sync finished."
    override fun reportSent(dives: Int, sites: Int) = "Sent: $dives dive${if (dives != 1) "s" else ""}, $sites site${if (sites != 1) "s" else ""}."
    override fun reportReceived(n: Int) = "Received: $n dive${if (n != 1) "s" else ""}."
    override fun reportMatched(n: Int) = "Matched: $n."
    override fun reportRemoved(fromApp: Int, fromSite: Int) = "Deleted: $fromApp in the app, $fromSite on the website."
    override fun reportProfiles(sent: Int, received: Int) = "Profiles: $sent sent, $received received."
    override fun reportPhotos(sent: Int, received: Int, removed: Int) = "Photos: $sent sent, $received received, $removed removed from the website."
    override fun reportConflicts(resolved: Int, pending: Int) = "Conflicts: $resolved resolved, $pending pending."
    override fun reportKept(n: Int) = "Kept in the app (deleted on the website): $n."
    override fun reportRejected(n: Int) = "Refused by the website: $n"
    override val reportFullSync = "Full website sync done."
    override val reportNothing = "Nothing to sync."
    override fun movedLine(n: Int) = "Dives changing site: $n."
    override fun sharedLine(n: Int) = "Of these sites, $n will be offered to other divers, without your name or your notes."
    override fun sitesReceivedLine(added: Int, updated: Int, removed: Int) =
        "Sites from the website: $added new, $updated changed, $removed to remove from the app."
    override fun sitesDeletedLine(n: Int, replaced: Int) =
        "Sites to delete on the website: $n" + (if (replaced > 0) ", $replaced of them replaced by another." else ".")
    override fun reportSites(received: Int, removed: Int, deleted: Int) =
        "Sites: $received received, $removed removed from the app, $deleted deleted on the website."
    override val replacementGone = "the replacement site no longer exists on Sensidive.com; this one is removed without a replacement"
    override val publicationTitle = "Photos and public dives"
    override fun publicationMessage(n: Int) =
        (if (n > 1) "$n dives will become public, with their photos." else "1 dive will become public, with its photos.") +
            " Your buddies' names stay hidden from others.\n\nNo: these photos stay on the phone, the rest of the sync goes ahead."
    override val publicationYes = "Yes"
    override val publicationNo = "No"
    override fun reportKeptPrivate(n: Int) = "Photos kept on the phone, without your consent to publish: $n."
    override fun reportToAsk(n: Int) =
        "Photos kept on the phone because their dive changed on the website: $n. You will be asked at the next sync."
    override val onSiteTitle = "On Sensidive.com"
    override fun visibilityName(value: String) = when (value) {
        "private" -> "Private"
        "friends" -> "Friends"
        "organisation" -> "Organisation"
        "public" -> "Public"
        else -> value
    }
    override fun visibilityLock(lock: String) = when (lock) {
        "media" -> "Locked: public as long as it has a photo or a video."
        "moderation" -> "Locked: removed by moderation, it stays private."
        else -> null
    }
}
