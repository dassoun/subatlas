package com.sensitivemobility.subatlas

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.datetime.LocalDate

/**
 * Tous les textes de l'appli. Pour ajouter une langue : implémenter cette interface (le compilateur signale chaque texte
 * manquant), puis l'ajouter à [AppLanguage] et à [stringsFor].
 */
interface Strings {
    // Navigation
    val tabSites: String
    val tabChecklists: String
    val tabSettings: String
    val sitesTitle: String
    val checklistsTitle: String
    val settingsTitle: String

    // Actions communes
    val ok: String
    val cancel: String
    val delete: String
    val mergePrevious: String
    val noMerge: String
    val mergeAction: String
    val mergeTitle: String
    fun mergeMessage(earlier: String, later: String): String
    val edit: String
    val save: String
    val rename: String

    // Sites
    val newSite: String
    val editSite: String
    val noSites: String
    val searchSites: String
    val noSiteFound: String
    val allCountries: String
    val noCountry: String
    val showOnMap: String
    fun mapTitle(count: Int): String
    val mapWhichSitesTitle: String
    fun mapWhichSitesMessage(withoutDives: Int): String
    fun mapAllSites(count: Int): String
    fun mapDivedSites(count: Int): String
    val mapNoPosition: String
    val mapOffline: String
    val mapCredit: String
    val mapZoomIn: String
    val mapZoomOut: String
    val mapSatelliteView: String
    val mapPlanView: String
    val mapSatelliteFailed: String
    val mapNoDive: String
    val mapOpenSite: String
    val addSite: String
    fun maxDepthShort(depth: String): String
    fun access(access: SiteAccess): String
    fun position(coords: String): String
    fun accessLine(access: SiteAccess): String
    fun maxDepthLine(depth: String): String
    fun notesLine(notes: String): String
    val openInMaps: String
    fun confirmDelete(name: String): String
    val siteName: String
    val locating: String
    val useMyPosition: String
    val permissionDenied: String
    val locationUnavailable: String
    val latitude: String
    val longitude: String
    val maxDepthField: String
    val notesField: String
    val notesHint: String
    val descriptionField: String
    val descriptionHint: String
    fun descriptionLine(text: String): String
    fun sectorOf(name: String): String
    fun otherNamesLine(names: String): String

    // Check-lists
    val statusOk: String
    fun statusKo(missing: Int): String
    fun statusInProgress(toCheck: Int): String
    val newChecklist: String
    val titleField: String
    val addItem: String
    val resetAll: String
    val editItem: String
    val deleteChecklist: String
    val newItem: String
    val textField: String
    val stateYes: String
    val stateNo: String
    val stateNoButOk: String

    /** Check-lists créées au premier lancement : (titre, éléments). */
    val defaultChecklists: List<Pair<String, List<String>>>

    // Centres de plongée
    val tabCenters: String
    val centersTitle: String
    val newCenter: String
    val editCenter: String
    val noCenters: String
    val addCenter: String
    val centerName: String
    val phone: String
    val email: String
    val website: String
    val centerNotesField: String
    val addressLabel: String
    val streetField: String
    val addressLine2Field: String
    val postalCodeField: String
    val cityField: String
    val invalidEmail: String
    fun phoneLine(phone: String): String
    fun emailLine(email: String): String
    fun websiteLine(website: String): String
    val call: String
    val sendEmail: String
    val openWebsite: String

    // Plongées
    val tabDives: String
    val divesTitle: String

    // Accueil (tableau de bord)
    val tabHome: String
    val homeTitle: String
    fun homeDives(count: Int): String
    fun homeUnderwater(time: String): String
    fun daysText(days: Int): String
    fun hoursText(hours: Int): String
    fun minutesText(minutes: Int): String
    fun homeTimedNote(timed: Int, total: Int): String
    val homeEmptyTitle: String
    val homeEmptyText: String
    val homeSitesTile: String
    val homeCountriesTile: String
    val homeDeepest: String
    val homeLongest: String
    val homeColdest: String
    val homeFavourite: String
    val homeByYear: String
    val homeCountries: String
    val homeLast: String
    val homeShowMap: String
    val unsavedTitle: String
    val unsavedMessage: String
    val unsavedDiscard: String
    val newDive: String
    val editDive: String
    val noDives: String
    val addDive: String
    fun formatDate(date: LocalDate): String

    /** « Novembre 2026 » : titre d'un groupe de plongées dans la liste. */
    fun monthYear(date: LocalDate): String
    fun diveCount(count: Int): String
    fun tankCount(count: Int): String
    fun minutesShort(minutes: Int): String
    val diveSite: String
    val country: String
    val languageCode: String
    val siteTypeLabel: String
    fun siteType(type: SiteType): String
    fun sortLabel(sort: DiveSort): String
    val diveKindLabel: String
    fun diveKind(kind: DiveKind): String
    val kindOtherField: String
    val groupSection: String
    val personField: String
    val addPerson: String
    val shareGroupCheckbox: String
    val shareWithPeople: String
    val shareIntroMany: String
    val usedMinutesLabel: String
    val importShearwater: String
    val importDivelogs: String
    val divelogsTitle: String
    val divelogsInvalid: String
    val divelogsMergeHelp: String
    val bleEntry: String
    val bleTitle: String
    val bleIntro: String
    val bleScan: String
    val bleScanning: String
    val blePermissionDenied: String
    val bleDives: String
    val bleDeleted: String
    val bleLog: String
    val bleImportTitle: String
    val bleAlready: String
    val bleSelectNew: String
    val bleSelectNone: String
    val bleStop: String
    val bleSummary: (String, String) -> String
    fun bleDownload(n: Int): String
    fun bleProgress(i: Int, n: Int, percent: Int): String
    val bleConnecting: String
    val bleReadingList: String
    val bleKeepScreen: String
    val computersSection: String
    val computersHint: String
    val computerNone: String
    val computerAssociate: String
    val computerAssociated: String
    fun computerForget(name: String): String
    fun computerForgetTitle(name: String): String
    fun computerForgetMessage(label: String): String
    val computerForgetConfirm: String
    val associateTitle: String
    val associateIntro: String
    val associateChecking: String
    val associateNone: String
    val associateShowAll: String
    fun associateSeen(n: Int): String
    val computerAuto: String
    val computerAutoHint: String
    fun computerDetectHint(name: String): String
    val computerImportNow: String
    fun computerImportConnecting(name: String): String
    val computerImportReading: String
    val computerImportApplying: String
    fun computerImportNone(name: String): String
    fun computerImportFound(n: Int, name: String): String
    fun computerImportAction(n: Int): String
    val computerImportLater: String
    fun computerImportFailed(detail: String): String
    val computerImportRestartHint: String
    fun computerImportUnreadable(n: Int): String
    fun computerAssociateFailed(detail: String): String
    fun bleLost(detail: String): String
    val bleRestart: String
    fun bleImportRead(n: Int): String
    val bleCopyLog: String
    val exportUddf: String
    val importUddf: String
    val uddfTitle: String
    val uddfInvalid: String
    val uddfHint: String
    val uddfExported: String
    val shearwaterTitle: String
    fun shearwaterFound(total: Int, created: Int, merged: Int): String
    val shearwaterNone: String
    val shearwaterInvalid: String
    val shearwaterConfirm: String
    fun importDone(created: Int, merged: Int): String
    val shearwaterNewTag: String
    val shearwaterMergeTag: String
    val shearwaterMergeHelp: String
    fun shearwaterMore(count: Int): String
    fun shearwaterPresent(count: Int): String
    val advancedSection: String
    val shareAscentColors: String
    val shareAscentColorsHint: String
    val devSection: String
    val deleteNoGps: String
    val deleteNoGpsHint: String
    val deleteNoGpsTitle: String
    fun deleteNoGpsMessage(sites: Int, dives: Int): String
    val deleteNoGpsDoneTitle: String
    fun deleteNoGpsDone(count: Int): String
    val deleteAllDives: String
    val deleteAllDivesHint: String
    val deleteAllTitle: String
    fun deleteAllMessage(count: Int): String
    val deleteAllConfirm: String
    val deleteAllDoneTitle: String
    fun deleteAllDone(count: Int): String
    fun shearwaterSkipped(count: Int): String
    val shearwaterReading: String
    val computerLabel: String
    val profileTitle: String
    val profileDepthLegend: String
    val profilePressureLegend: String
    val seriesNdl: String
    val seriesDeco: String
    val seriesCns: String
    val seriesTemp: String
    val seriesPpo2: String
    val seriesTts: String
    val ascentRateLabel: String
    fun ascentOver(limit: String, seconds: Int): String
    val ascentFine: String
    fun shareWithCheckbox(name: String): String
    val shareTitle: String
    fun shareIntro(name: String): String
    val shareBySms: String
    val shareByEmail: String
    val shareFileButton: String
    val shareImageButton: String
    val shareImageTitle: String
    val shareImageIntro: String
    val shareImageAction: String
    val shareImageFailed: String
    val photosTitle: String
    val photosAdd: String
    fun photoCount(count: Int): String
    val photoMakeCover: String
    val photoShare: String
    val photoUnlink: String
    val photoUnlinkConfirm: String
    val photoUnlinkAction: String
    val photoDeleteDevice: String
    val photoDeleteDeviceConfirm: String
    val photoDeleteDeviceFailed: String
    val photoClose: String
    val sitePhotos: String
    val shareFileIntroNone: String
    val pickContact: String
    val shareOther: String
    val shareLater: String
    fun shareButton(name: String): String
    val shareSubject: String
    fun shareMessage(site: String, date: String, link: String): String
    val contactsDenied: String
    val sharedTitle: String
    val sharedLead: String
    val sharedAdd: String
    val sharedIgnore: String
    val sharedInvalid: String
    val pasteSharedButton: String
    val pasteSharedTitle: String
    val pasteSharedHint: String
    val retry: String
    val diveDate: String
    val startTime: String
    val endTime: String
    val notSet: String
    val clear: String
    val chooseSite: String
    val createSite: String
    val nearbySites: String
    val sitesByName: String
    val searchingPosition: String
    val positionFound: String
    val positionNotFound: String
    val noPositionShort: String
    val positionNotSet: String
    val saveMyPosition: String
    val positionOptionalHint: String
    val saveFilePosition: String

    // Plongée sans site
    val siteToSpecify: String
    val noSiteChoice: String
    val specifySite: String
    fun fromFile(text: String): String
    val shareNeedsSite: String

    // Ce que vaut un relevé de position
    fun positionAccuracy(distance: String): String
    val positionUnknownAccuracy: String
    val positionFromNetwork: String
    val positionSimulated: String
    val positionMoving: String
    val positionImprecise: String
    val positionAtDiveTime: String
    val positionOutsideDive: String
    val positionNeedsDiveTime: String
    fun distanceAway(text: String): String
    val tanksSection: String
    fun tankTitle(number: Int): String
    val addTank: String
    val removeTank: String
    val volume: String
    val gas: String
    val gasAir: String
    val gasNitrox: String
    val gasTrimix: String
    val o2Field: String
    val heField: String
    val pressureStart: String
    val pressureEnd: String
    val depthLabel: String
    val avgDepthLabel: String
    val avgDepthShort: String
    val avgDepthHint: String
    val sacLabel: String
    val conditionsSection: String
    val notesLabel: String
    fun duplicatesButton(count: Int): String
    val duplicatesTitle: String
    val duplicatesNone: String
    val duplicatesHelp: String
    val mergeKeepHint: String
    fun mergeSitesAction(count: Int): String
    val notDuplicates: String
    val mergeSitesTitle: String
    fun mergeSitesMessage(keeper: String, removed: Int, dives: Int): String
    val mergeExportFirst: String
    val mergeSitesConfirm: String
    val mergeWithOther: String
    val mergePickTitle: String
    fun mergePickHelp(keeper: String): String
    fun importAttachSimilar(count: Int): String
    val pressureLabel: String
    val consumedLabel: String
    val waterTemp: String
    val visibility: String
    val weight: String
    val suit: String
    fun suitType(type: SuitType): String
    val thickness: String
    val buddy: String
    val diveNotesField: String
    fun labelled(label: String, value: String): String
    fun consumedLine(liters: Int): String
    val durationLabel: String
    val siteDivesTitle: String
    val addDiveHere: String
    fun confirmDeleteSiteWithDives(name: String, diveCount: Int): String
    fun confirmDeleteDive(site: String, date: String): String
    fun confirmDeleteDiveWithoutSite(date: String): String

    /** Textes de la synchronisation avec SubAtlas.com. */
    val sync: SyncStrings

    // Réglages
    val themeSection: String
    val unitsSection: String
    val unitsMetric: String
    val unitsImperial: String
    val unitsHint: String
    val themeSystem: String
    val themeLight: String
    val themeDark: String
    val languageSection: String
    val kindColorsSection: String
    val kindNone: String
    val kindColorsHint: String
    val colorNone: String
    val ascentSection: String
    val ascentHint: String
    fun ascentLevel(i: Int): String
    fun ascentLimit(v: String): String
    val ascentReset: String
    val ascentAdd: String
    val ascentRemove: String
    val ascentNone: String
    val tabSafety: String
    val safetyTitle: String
    val emergencyTitle: String
    val emergencyEurope: String
    val emergencySamu: String
    val emergencySea: String
    val safetyDisclaimer: String
    val safetySourceNote: String
    val safetyOpenSource: String
    val safetySeeProcedure: String
    val safetyCards: List<SafetyCard>
    val languageSystem: String
    val dataSection: String
    val importFromApps: String
    val dataHint: String
    val exportData: String
    val exportSites: String
    val importSites: String
    val sitesHint: String
    val sitesExported: String
    fun sitesIncomingAsk(total: Int, located: Int): String
    val sitesImportInvalid: String
    fun sitesImported(added: Int, updated: Int, unchanged: Int, ignored: Int): String
    val importData: String

    // Export / import
    val dataExported: String
    fun exportFailed(detail: String): String
    fun importFailed(detail: String): String
    val unknownError: String
    fun importContains(sites: Int, centers: Int?, dives: Int?, checklists: Int): String
    fun importSkipped(count: Int): String
    val importMergeHelp: String
    val importReplace: String
    val importMerge: String
    val dataImported: String
    val dataReplaced: String
    fun backupError(error: BackupException): String
}

object FrStrings : Strings {
    override val tabSites = "Sites"
    override val tabChecklists = "Check-lists"
    override val tabSettings = "Paramètres"
    override val sitesTitle = "Sites de plongée"
    override val checklistsTitle = "Check-lists"
    override val settingsTitle = "Paramètres"

    override val ok = "OK"
    override val cancel = "Annuler"
    override val delete = "Supprimer"
    override val mergePrevious = "Fusionner avec la précédente"
    override val noMerge = "Ne pas fusionner"
    override val mergeAction = "Fusionner"
    override val mergeTitle = "Fusionner les plongées ?"
    override fun mergeMessage(earlier: String, later: String) =
        "La plongée du $later sera fusionnée dans celle du $earlier : une seule plongée, du début de la première à la fin de la seconde, avec les deux courbes mises bout à bout. La plongée du $later disparaîtra. Cette action est irréversible."
    override val edit = "Modifier"
    override val save = "Enregistrer"
    override val rename = "Renommer"

    override val newSite = "Nouveau site"
    override val editSite = "Modifier le site"
    override val searchSites = "Rechercher un site"
    override val noSiteFound = "Aucun site ne correspond."
    override val allCountries = "Tous les pays"
    override val noCountry = "Sans pays"
    override val showOnMap = "Voir les sites sur la carte"
    override fun mapTitle(count: Int) = "Carte · $count site${if (count > 1) "s" else ""}"
    override val mapWhichSitesTitle = "Quels sites afficher ?"
    override fun mapWhichSitesMessage(withoutDives: Int) =
        if (withoutDives == 1) "1 site n'a aucune plongée rattachée. Afficher tous les sites enregistrés dans l'appli, ou seulement ceux qui ont au moins une plongée ?"
        else "$withoutDives sites n'ont aucune plongée rattachée. Afficher tous les sites enregistrés dans l'appli, ou seulement ceux qui ont au moins une plongée ?"
    override fun mapAllSites(count: Int) = "Tous les sites ($count)"
    override fun mapDivedSites(count: Int) = "Avec plongée ($count)"
    override val mapNoPosition = "Aucun site de cette liste n'a de position GPS : il n'y a rien à afficher sur la carte."
    override val mapOffline = "Fond de carte indisponible : vérifie ta connexion internet. Les sites restent affichés."
    override val mapCredit = "© contributeurs OpenStreetMap · Natural Earth"
    override val mapZoomIn = "Zoomer"
    override val mapZoomOut = "Dézoomer"
    override val mapSatelliteView = "Vue satellite"
    override val mapPlanView = "Revenir au plan"
    override val mapSatelliteFailed = "La vue satellite ne s'est pas chargée (réseau, clé Google refusée ou quota). Plan affiché."
    override val mapNoDive = "Aucune plongée"
    override val mapOpenSite = "Ouvrir la fiche"
    override val noSites = "Aucun site pour l'instant.\nAppuyez sur « Ajouter un site » pour enregistrer votre position GPS."
    override val addSite = "Ajouter un site"
    override fun maxDepthShort(depth: String) = "max $depth"
    override fun access(access: SiteAccess) = when (access) {
        SiteAccess.SHORE -> "Depuis le bord"
        SiteAccess.BOAT -> "En bateau"
    }
    override fun position(coords: String) = "Position : $coords"
    override fun accessLine(access: SiteAccess) = "Accès : ${access(access)}"
    override fun maxDepthLine(depth: String) = "Profondeur max : $depth"
    override fun notesLine(notes: String) = "Notes privées : $notes"
    override val notesHint = "Pour vous : jamais envoyées à SubAtlas.com."
    override val descriptionField = "Description publique"
    override val descriptionHint = "Visible de tous sur SubAtlas.com."
    override fun sectorOf(name: String) = "Partie de « $name »"
    override fun otherNamesLine(names: String) = "Aussi appelé : $names"
    override fun descriptionLine(text: String) = "Description : $text"
    override val openInMaps = "Ouvrir dans la carte"
    override fun confirmDelete(name: String) = "Supprimer « $name » ?"
    override val siteName = "Nom du site"
    override val locating = "Recherche du signal GPS…"
    override val useMyPosition = "Utiliser ma position GPS"
    override val permissionDenied = "Permission de localisation refusée."
    override val locationUnavailable = "Position indisponible. Activez le GPS et réessayez."
    override val latitude = "Latitude"
    override val longitude = "Longitude"
    override val maxDepthField = "Profondeur max"
    override val notesField = "Notes privées (courant, visibilité, faune…)"

    override val statusOk = "✓ LISTE OK"
    override fun statusKo(missing: Int) = "✗ LISTE KO  ($missing manquant${if (missing > 1) "s" else ""})"
    override fun statusInProgress(toCheck: Int) = "… EN COURS  ($toCheck à vérifier)"
    override val newChecklist = "Nouvelle check-list"
    override val titleField = "Titre"
    override val addItem = "Ajouter un élément"
    override val resetAll = "Réinitialiser"
    override val editItem = "Modifier l'élément"
    override val deleteChecklist = "Supprimer la check-list"
    override val newItem = "Nouvel élément"
    override val textField = "Texte"
    override val stateYes = "Oui"
    override val stateNo = "Non"
    override val stateNoButOk = "Non mais OK"

    override val defaultChecklists = listOf(
        "Équipement plongée (voyage)" to listOf(
            "Combinaison", "Palmes", "Masque", "Tuba", "Gilet stabilisateur", "Détendeur", "Ordinateur", "Parachute", "Phare", "Ardoise",
            "Cintre", "Chaussons", "Poncho", "Tongs", "Shaker",
        ),
        "Briefing et sécurité" to listOf(
            "Plan de plongée (profondeur, durée, palier)",
            "Signes de communication rappelés",
            "Pression de remontée convenue",
            "Binôme vérifié (buddy check)",
            "Point de sortie / conditions météo",
        ),
    )

    override val tabCenters = "Centres"
    override val centersTitle = "Centres de plongée"
    override val newCenter = "Nouveau centre"
    override val editCenter = "Modifier le centre"
    override val noCenters = "Aucun centre pour l'instant.\nAppuyez sur « Ajouter un centre » pour référencer un club ou une école de plongée."
    override val addCenter = "Ajouter un centre"
    override val centerName = "Nom de l'enseigne"
    override val phone = "Téléphone"
    override val email = "E-mail"
    override val website = "Site web"
    override val centerNotesField = "Notes (tarifs, horaires, langues parlées…)"
    override val addressLabel = "Adresse"
    override val streetField = "Numéro et rue"
    override val addressLine2Field = "Complément d'adresse"
    override val postalCodeField = "Code postal"
    override val cityField = "Ville"
    override val invalidEmail = "Adresse e-mail invalide"
    override fun phoneLine(phone: String) = "Téléphone : $phone"
    override fun emailLine(email: String) = "E-mail : $email"
    override fun websiteLine(website: String) = "Site web : $website"
    override val call = "Appeler"
    override val sendEmail = "Écrire un e-mail"
    override val openWebsite = "Ouvrir le site web"

    override val tabDives = "Plongées"
    override val divesTitle = "Mes plongées"
    override val tabHome = "Accueil"
    override val homeTitle = "Accueil"
    override fun homeDives(count: Int) = if (count > 1) "plongées" else "plongée"
    override fun homeUnderwater(time: String) = "$time sous l'eau"
    override fun daysText(days: Int) = if (days > 1) "$days jours" else "$days jour"
    override fun hoursText(hours: Int) = if (hours > 1) "$hours heures" else "$hours heure"
    override fun minutesText(minutes: Int) = if (minutes > 1) "$minutes minutes" else "$minutes minute"
    override fun homeTimedNote(timed: Int, total: Int) = "Durée connue pour $timed plongées sur $total."
    override val homeEmptyTitle = "Bienvenue dans SubAtlas"
    override val homeEmptyText = "Aucune plongée pour l'instant. Ajoutez-en une, ou importez vos plongées depuis Shearwater : vos statistiques apparaîtront ici."
    override val homeSitesTile = "Sites visités"
    override val homeCountriesTile = "Pays"
    override val homeDeepest = "Profondeur max"
    override val homeLongest = "Plongée la plus longue"
    override val homeColdest = "Eau la plus froide"
    override val homeFavourite = "Site favori"
    override val homeByYear = "Plongées par année"
    override val homeCountries = "Pays visités"
    override val homeLast = "Dernière plongée"
    override val homeShowMap = "Voir mes sites sur la carte"
    override val unsavedTitle = "Modifications non enregistrées"
    override val unsavedMessage = "Enregistrer cette plongée avant de passer à une autre ?"
    override val unsavedDiscard = "Ignorer"
    override val newDive = "Nouvelle plongée"
    override val editDive = "Modifier la plongée"
    override val noDives = "Aucune plongée pour l'instant.\nAppuyez sur « Ajouter une plongée » pour l'enregistrer dans votre carnet."
    override val addDive = "Ajouter une plongée"
    private val monthsFr = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")
    override fun formatDate(date: LocalDate) = "${date.day} ${monthsFr[date.month.ordinal]} ${date.year}"
    private val monthsFrLong = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")
    override fun monthYear(date: LocalDate) = "${monthsFrLong[date.month.ordinal].replaceFirstChar { it.uppercase() }} ${date.year}"
    override fun diveCount(count: Int) = "$count plongée${if (count > 1) "s" else ""}"
    override fun tankCount(count: Int) = "$count bouteille${if (count > 1) "s" else ""}"
    override fun minutesShort(minutes: Int) =
        if (minutes < 60) "$minutes min" else "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
    override val diveSite = "Site"
    override val retry = "Réessayer"
    override val country = "Pays"
    override val languageCode = "fr"
    override val siteTypeLabel = "Type de site"
    override fun siteType(type: SiteType) = when (type) {
        SiteType.SEA -> "Mer"
        SiteType.LAKE -> "Lac"
        SiteType.RIVER -> "Rivière"
        SiteType.QUARRY -> "Carrière"
        SiteType.PIT -> "Fosse"
        SiteType.CAVE -> "Grotte"
        SiteType.POOL -> "Piscine"
        SiteType.WRECK -> "Épave"
        SiteType.OTHER -> "Autre"
    }
    override fun sortLabel(sort: DiveSort) = when (sort) {
        DiveSort.DATE -> "Date"
        DiveSort.SITE -> "Site"
        DiveSort.COUNTRY -> "Pays"
        DiveSort.DEPTH -> "Prof. max"
        DiveSort.DURATION -> "Durée"
        DiveSort.SAC -> "SAC"
    }
    override val diveKindLabel = "Type de plongée"
    override fun diveKind(kind: DiveKind) = when (kind) {
        DiveKind.LEARNING -> "Formation"
        DiveKind.EXPLORATION -> "Exploration"
        DiveKind.SUPERVISING -> "Encadrement"
        DiveKind.TEACHING -> "Enseignement"
        DiveKind.AUTONOMOUS -> "Autonomie"
        DiveKind.OTHER -> "Autre"
    }
    override val kindOtherField = "Précisez le type de plongée"
    override val groupSection = "Palanquée"
    override val personField = "Nom"
    override val addPerson = "Ajouter une personne"
    override val shareGroupCheckbox = "Proposer de partager cette plongée avec la palanquée"
    override val shareWithPeople = "Partager avec…"
    override val shareIntroMany =
        "Envoie le fichier de la plongée, avec toutes ses données, à chacun : il l'ouvre avec SubAtlas pour l'ajouter à son carnet."
    override val usedMinutesLabel = "Durée d'utilisation"
    override val importShearwater = "Importer depuis Shearwater"
    override val importDivelogs = "Importer Dive Logs Data"
    override val divelogsTitle = "Import Dive Logs Data"
    override val divelogsInvalid = "Ce fichier n'est pas un export Dive Logs Data (.DLD) lisible."
    override val divelogsMergeHelp =
        "Une plongée du carnet à la même date et à moins d'une heure est complétée (notes, binôme, visibilité, bouteilles, lestage…) ; rien de ce que vous avez saisi n'est écrasé, et la courbe d'une plongée déjà importée est conservée."
    override val bleEntry = "Importer d'un Shearwater en Bluetooth"
    override val bleTitle = "Ordinateur Shearwater"
    override val bleIntro = "Allumez le Bluetooth de l'ordinateur (Peregrine, Perdix, Teric…) et fermez Shearwater Cloud, puis recherchez l'ordinateur et touchez-le. Les plongées qui ne sont pas encore dans le carnet sont cochées ; un aperçu demande confirmation avant tout ajout."
    override val bleScan = "Rechercher les appareils"
    override val bleScanning = "Recherche en cours…"
    override val blePermissionDenied = "Permission Bluetooth refusée."
    override val bleDives = "Plongées de l'ordinateur"
    override val bleDeleted = "effacée"
    override val bleLog = "Journal"
    override val bleCopyLog = "Partager le journal"
    override val bleImportTitle = "Import depuis l'ordinateur"
    override val bleAlready = "déjà dans le carnet"
    override val bleSelectNew = "Les nouvelles"
    override val bleSelectNone = "Aucune"
    override val bleStop = "Arrêter"
    override val bleSummary = { model: String, firmware: String -> "$model · $firmware" }
    override fun bleDownload(n: Int) = if (n == 0) "Rien à télécharger" else "Télécharger $n plongée${if (n > 1) "s" else ""}"
    override fun bleProgress(i: Int, n: Int, percent: Int) = "Plongée $i sur $n · $percent %"
    override val bleConnecting = "Connexion à l'ordinateur…"
    override val bleReadingList = "Lecture du sommaire des plongées…"
    override val bleKeepScreen = "Gardez l'écran allumé et l'ordinateur à portée pendant le téléchargement."
    override val computersSection = "Importer depuis un ordinateur de plongée"
    override val computersHint = "Associez votre ordinateur de plongée : SubAtlas le retrouvera sans nouvelle recherche parmi les appareils Bluetooth."
    override val computerNone = "Aucun ordinateur associé."
    override val computerAssociate = "Associer un ordinateur de plongée"
    override val computerAssociated = "Associé : SubAtlas le reconnaît par son adresse Bluetooth."
    override fun computerForget(name: String) = "Dissocier le $name"
    override fun computerForgetTitle(name: String) = "Dissocier le $name ?"
    override fun computerForgetMessage(label: String) = "L'association avec $label sera effacée. Les plongées déjà importées sont conservées ; il faudra associer à nouveau l'ordinateur pour le retrouver sans recherche."
    override val computerForgetConfirm = "Dissocier"
    override val associateTitle = "Associer un ordinateur"
    override val associateIntro = "Activez le Bluetooth sur l'ordinateur et fermez l'application du fabricant (Shearwater Cloud, Mares…), puis touchez votre ordinateur dans la liste."
    override val associateChecking = "Vérification de l'ordinateur…"
    override val associateNone = "Aucun ordinateur de plongée reconnu. Vérifiez que son Bluetooth est activé et qu'il est à portée, puis recherchez à nouveau."
    override val associateShowAll = "Afficher tous les appareils Bluetooth"
    override val computerAuto = "Importer automatiquement les nouvelles plongées"
    override val computerAutoHint = "Sans demander de confirmation : une jauge et un message indiquent le traitement en cours."
    override fun computerDetectHint(name: String) = "Quand SubAtlas est ouverte et que vous activez le Bluetooth du $name, l'appli le détecte et propose d'importer ses nouvelles plongées."
    override val computerImportNow = "Importer les nouvelles plongées"
    override fun computerImportConnecting(name: String) = "Connexion au $name…"
    override val computerImportReading = "Lecture de la liste des plongées…"
    override val computerImportApplying = "Ajout des plongées au carnet…"
    override fun computerImportNone(name: String) = "Aucune nouvelle plongée sur le $name."
    override fun computerImportFound(n: Int, name: String) = "$n nouvelle${if (n > 1) "s" else ""} plongée${if (n > 1) "s" else ""} sur le $name :"
    override fun computerImportAction(n: Int) = "Importer ($n)"
    override val computerImportLater = "Plus tard"
    override fun computerImportFailed(detail: String) = "Import interrompu ($detail)."
    override val computerImportRestartHint = "Sur l'ordinateur, quittez le mode Bluetooth, réactivez-le, puis réessayez."
    override fun computerImportUnreadable(n: Int) = if (n > 1) "$n plongées n'ont pas pu être lues." else "1 plongée n'a pas pu être lue."
    override fun associateSeen(n: Int) = if (n == 0) "Aucun appareil Bluetooth vu : vérifiez que le Bluetooth et la localisation du téléphone sont activés." else "$n appareil${if (n > 1) "s" else ""} Bluetooth vu${if (n > 1) "s" else ""}, aucun n'est reconnu comme un ordinateur de plongée pris en charge."
    override fun computerAssociateFailed(detail: String) = "Cet appareil n'a pas répondu comme un ordinateur de plongée pris en charge ($detail)."
    override fun bleLost(detail: String) = "Connexion interrompue ($detail). L'ordinateur arrête de transmettre dès que la liaison est coupée : rapprochez-le, rallumez son Bluetooth si besoin, puis touchez « Recommencer ». Les plongées déjà lues peuvent être importées."
    override val bleRestart = "Recommencer"
    override fun bleImportRead(n: Int) = "Importer les $n lue${if (n > 1) "s" else ""}"
    override val exportUddf = "Exporter au format UDDF"
    override val importUddf = "Importer un fichier UDDF"
    override val uddfTitle = "Import UDDF"
    override val uddfInvalid = "Ce fichier n'est pas un fichier UDDF lisible."
    override val uddfHint =
        "UDDF est le format d'échange des carnets de plongée (Subsurface, MacDive, divelogs.de, Shearwater Cloud…). L'export contient les plongées avec leur courbe, les sites et les mélanges de gaz."
    override val uddfExported = "Carnet exporté au format UDDF."
    override val shearwaterTitle = "Import Shearwater"
    override fun shearwaterFound(total: Int, created: Int, merged: Int) =
        "$total plongée${if (total > 1) "s" else ""} dans ce fichier : $created nouvelle${if (created > 1) "s" else ""}, $merged à fusionner avec une plongée du carnet."
    override val shearwaterNone = "Aucune plongée trouvée dans ce fichier."
    override val shearwaterInvalid = "Ce fichier n'est pas un export Shearwater Cloud lisible."
    override val shearwaterConfirm = "Importer"
    override fun importDone(created: Int, merged: Int) =
        "$created plongée${if (created > 1) "s" else ""} ajoutée${if (created > 1) "s" else ""}, $merged fusionnée${if (merged > 1) "s" else ""}."
    override val shearwaterNewTag = "nouvelle"
    override val shearwaterMergeTag = "fusion"
    override val shearwaterMergeHelp =
        "Une plongée du carnet à la même date et à moins d'une heure est complétée avec les données de l'ordinateur et reçoit la courbe ; rien de ce que vous avez saisi n'est écrasé."
    override fun shearwaterMore(count: Int) = "… et $count autres plongées"
    override val advancedSection = "Avancé"
    override val shareAscentColors = "Couleurs de remontée sur l'image à partager"
    override val shareAscentColorsHint = "Colore la courbe de l'image selon la vitesse de remontée (seuils ci-dessus). Désactivé : courbe d'une seule couleur."
    override val devSection = "Développeur"
    override val deleteNoGps = "Effacer les sites sans GPS"
    override val deleteNoGpsHint = "Supprime tous les sites sans coordonnées GPS. Les plongées sont conservées."
    override val deleteNoGpsTitle = "Effacer les sites sans GPS ?"
    override fun deleteNoGpsMessage(sites: Int, dives: Int) =
        "$sites site${if (sites > 1) "s" else ""} sans coordonnées GPS ${if (sites > 1) "seront supprimés" else "sera supprimé"}. Les $dives plongée${if (dives > 1) "s" else ""} rattachée${if (dives > 1) "s" else ""} ${if (dives > 1) "sont conservées" else "est conservée"} mais n'${if (dives > 1) "auront" else "aura"} plus de site. Cette opération est IRRÉVERSIBLE."
    override val deleteNoGpsDoneTitle = "Sites effacés"
    override fun deleteNoGpsDone(count: Int) = "$count site${if (count > 1) "s" else ""} supprimé${if (count > 1) "s" else ""}."
    override val deleteAllDives = "Effacer les plongées"
    override val deleteAllDivesHint = "Supprime définitivement toutes les plongées du carnet. Les sites, centres et listes de contrôle sont conservés."
    override val deleteAllTitle = "Effacer toutes les plongées ?"
    override fun deleteAllMessage(count: Int) =
        "Les $count plongée${if (count > 1) "s" else ""} du carnet (courbes, bouteilles, notes…) seront supprimées définitivement. Cette opération est IRRÉVERSIBLE : il n'y a ni corbeille ni annulation. Pense à exporter tes données avant."
    override val deleteAllConfirm = "Tout effacer"
    override val deleteAllDoneTitle = "Plongées effacées"
    override fun deleteAllDone(count: Int) = "Les $count plongée${if (count > 1) "s" else ""} ${if (count > 1) "ont" else "a"} été effacée${if (count > 1) "s" else ""}."
    override fun shearwaterPresent(count: Int) = "$count plongée${if (count > 1) "s" else ""} déjà créée${if (count > 1) "s" else ""} / fusionnée${if (count > 1) "s" else ""}"
    override fun shearwaterSkipped(count: Int) = "$count plongée${if (count > 1) "s" else ""} du fichier illisible${if (count > 1) "s" else ""}, ignorée${if (count > 1) "s" else ""}."
    override val shearwaterReading = "Lecture du fichier…"
    override val computerLabel = "Ordinateur"
    override val profileTitle = "Profil de plongée"
    override val profileDepthLegend = "Profondeur"
    override val profilePressureLegend = "Pression"
    override val seriesNdl = "LND"
    override val seriesDeco = "Déco"
    override val seriesCns = "CNS"
    override val seriesTemp = "Température"
    override val seriesPpo2 = "PPO2"
    override val seriesTts = "TTS"
    override val ascentRateLabel = "Vitesse de remontée"
    override fun ascentOver(limit: String, seconds: Int) = "au-dessus de $limit pendant ${if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"}"
    override val ascentFine = "toujours sous la limite"
    override fun shareWithCheckbox(name: String) = "Proposer de partager cette plongée avec $name"
    override val shareTitle = "Partager la plongée"
    override fun shareIntro(name: String) =
        "Envoie à $name un fichier avec toutes les données de la plongée (courbe, bouteilles, conditions, équipement, notes) : il l'ouvre avec SubAtlas pour l'ajouter à son carnet."
    override val shareBySms = "Envoyer par SMS"
    override val shareByEmail = "Envoyer par e-mail"
    override val shareFileButton = "Envoyer le fichier de la plongée"
    override val shareImageButton = "Partager en image"
    override val shareImageTitle = "Image de la plongée"
    override val shareImageIntro = "Une carte à envoyer ou à poster : le site, la courbe et les chiffres clés."
    override val shareImageAction = "Partager l'image"
    override val shareImageFailed = "L'image n'a pas pu être créée ou envoyée."
    override val photosTitle = "Photos"
    override val photosAdd = "Ajouter des photos"
    override fun photoCount(count: Int) = "$count photo${if (count > 1) "s" else ""}"
    override val photoMakeCover = "Définir comme couverture"
    override val photoShare = "Partager la photo"
    override val photoUnlink = "Retirer de la plongée"
    override val photoUnlinkConfirm = "Retirer cette photo de la plongée ? Votre photo d'origine reste dans la galerie du téléphone."
    override val photoUnlinkAction = "Retirer"
    override val photoDeleteDevice = "Supprimer du téléphone"
    override val photoDeleteDeviceConfirm = "Supprimer cette photo du téléphone ? La photo d'origine sera effacée de la galerie (Android vous demandera de confirmer), et retirée de la plongée."
    override val photoDeleteDeviceFailed = "La photo n'a pas été supprimée du téléphone : elle reste dans la plongée. Vous pouvez la retirer de la plongée, puis la supprimer depuis la galerie."
    override val photoClose = "Fermer"
    override val sitePhotos = "Photos de ce site"
    override val shareFileIntroNone = "Envoie un fichier avec toutes les données de la plongée (courbe, bouteilles, conditions, équipement, notes). Ton binôme l'ouvre avec SubAtlas pour l'ajouter à son carnet."
    override val pickContact = "Choisir dans le répertoire"
    override val shareOther = "Autres applications…"
    override val shareLater = "Plus tard"
    override fun shareButton(name: String) = "Partager avec $name"
    override val shareSubject = "Plongée partagée"
    override fun shareMessage(site: String, date: String, link: String) =
        "Plongée du $date – $site.\nOuvre ce lien pour l'ajouter à ton carnet SubAtlas (la page te propose de télécharger l'appli si besoin) : $link"
    override val contactsDenied = "Accès aux contacts refusé : seuls les binômes déjà saisis sont proposés."
    override val sharedTitle = "Plongée partagée"
    override val sharedLead = "On vous propose d'ajouter cette plongée à votre carnet :"
    override val sharedAdd = "Ajouter à mon carnet"
    override val sharedIgnore = "Ignorer"
    override val sharedInvalid = "Ce lien de plongée n'est pas valide."
    override val pasteSharedButton = "Coller une plongée reçue"
    override val pasteSharedTitle = "Plongée reçue"
    override val pasteSharedHint = "Collez ici le lien ou le message reçu"
    override val diveDate = "Date"
    override val startTime = "Début"
    override val endTime = "Fin"
    override val notSet = "Non renseigné"
    override val clear = "Effacer"
    override val chooseSite = "Choisir un site"
    override val createSite = "＋ Créer un nouveau site"
    override val nearbySites = "Sites triés du plus proche au plus lointain"
    override val sitesByName = "Position GPS indisponible : sites triés par nom"
    override val searchingPosition = "Recherche de votre position…"
    override val positionFound = "Position GPS trouvée"
    override val positionNotFound = "Position GPS non trouvée"
    override val noPositionShort = "position inconnue"
    override val positionNotSet = "Position non renseignée"
    override val saveMyPosition = "Enregistrer ma position GPS actuelle"
    override val positionOptionalHint = "Les coordonnées sont facultatives : vous pourrez les ajouter plus tard."
    override val saveFilePosition = "Enregistrer la position du fichier"
    override val siteToSpecify = "Site à préciser"
    override val noSiteChoice = "À préciser (aucun site)"
    override val specifySite = "Préciser le site"
    override fun fromFile(text: String) = "D'après le fichier importé : $text"
    override val shareNeedsSite = "Précisez le site pour envoyer la plongée à un binôme."
    override fun positionAccuracy(distance: String) = "±$distance"
    override val positionUnknownAccuracy = "précision inconnue"
    override val positionFromNetwork = "position du réseau mobile, approximative"
    override val positionSimulated = "position simulée"
    override val positionMoving = "prise en mouvement"
    override val positionImprecise = "imprécise"
    override val positionAtDiveTime = "prise au moment de la plongée"
    override val positionOutsideDive = "hors du moment de la plongée"
    override val positionNeedsDiveTime = "saisissez l'heure de la plongée pour la situer"
    override fun distanceAway(text: String) = "à $text"
    override val tanksSection = "Bouteilles"
    override fun tankTitle(number: Int) = "Bouteille $number"
    override val addTank = "Ajouter une bouteille"
    override val removeTank = "Retirer"
    override val volume = "Volume"
    override val gas = "Mélange"
    override val gasAir = "Air"
    override val gasNitrox = "Nitrox"
    override val gasTrimix = "Trimix"
    override val o2Field = "O₂ (%)"
    override val heField = "He (%)"
    override val pressureStart = "Pression début"
    override val pressureEnd = "Pression fin"
    override val depthLabel = "Profondeur max"
    override val avgDepthLabel = "Profondeur moyenne"
    override val avgDepthShort = "Prof. moyenne"
    override val avgDepthHint = "Avec les pressions, le volume des bouteilles et la durée, elle permet de calculer votre SAC (consommation à la surface)."
    override val sacLabel = "SAC"
    override val conditionsSection = "Conditions et matériel"
    override val notesLabel = "Notes"
    override fun duplicatesButton(count: Int) = "Sites en double ($count)"
    override val duplicatesTitle = "Sites en double"
    override val duplicatesNone = "Aucun doublon probable."
    override val duplicatesHelp = "Ces sites ont des noms proches. Choisis celui à conserver : les plongées des autres lui seront rattachées, puis les autres seront supprimés."
    override val mergeKeepHint = "Touche un site pour le conserver. Décoche ceux qui ne sont pas des doublons."
    override fun mergeSitesAction(count: Int) = "Fusionner ces $count sites"
    override val notDuplicates = "Ce ne sont pas des doublons"
    override val mergeSitesTitle = "Fusionner les sites ?"
    override fun mergeSitesMessage(keeper: String, removed: Int, dives: Int) =
        "« $keeper » est conservé.\n\nPlongées rattachées : $dives\nSites supprimés : $removed\n\n" +
            "Ce qui manque au site conservé (position, pays, type, notes) est complété avec les autres. " +
            "Cette opération est IRRÉVERSIBLE : pense à exporter tes données avant."
    override val mergeExportFirst = "Exporter d'abord"
    override val mergeSitesConfirm = "Fusionner"
    override val mergeWithOther = "Fusionner avec un autre site…"
    override val mergePickTitle = "Fusionner avec quel site ?"
    override fun mergePickHelp(keeper: String) = "Le site choisi sera supprimé et ses plongées rattachées à « $keeper »."
    override fun importAttachSimilar(count: Int) = "Rattacher $count site${if (count > 1) "s" else ""} à un site existant au nom proche"
    override val pressureLabel = "Pression"
    override val consumedLabel = "Consommé"
    override val waterTemp = "Température de l'eau"
    override val visibility = "Visibilité"
    override val weight = "Lestage"
    override val suit = "Combinaison"
    override fun suitType(type: SuitType) = when (type) {
        SuitType.WET -> "Humide"
        SuitType.SEMI_DRY -> "Semi-étanche"
        SuitType.DRY -> "Étanche"
    }
    override val thickness = "Épaisseur de la combinaison"
    override val buddy = "Binôme"
    override val diveNotesField = "Notes (observations, faune, ressenti…)"
    override fun labelled(label: String, value: String) = "$label : $value"
    override fun consumedLine(liters: Int) = "Consommé : $liters L"
    override val durationLabel = "Durée"
    override val siteDivesTitle = "Plongées sur ce site"
    override val addDiveHere = "Ajouter une plongée ici"
    override fun confirmDeleteSiteWithDives(name: String, diveCount: Int) =
        "Supprimer « $name » ? Ses $diveCount plongée${if (diveCount > 1) "s" else ""} ${if (diveCount > 1) "seront conservées" else "sera conservée"} sans site."
    override fun confirmDeleteDive(site: String, date: String) = "Supprimer la plongée du $date sur « $site » ?"
    override fun confirmDeleteDiveWithoutSite(date: String) = "Supprimer la plongée du $date (site à préciser) ?"

    override val themeSection = "Thème"
    override val unitsSection = "Unités"
    override val unitsMetric = "Métrique"
    override val unitsImperial = "Impérial"
    override val unitsHint = "Métrique : m, °C, bar, L, kg. Impérial : ft, °F, psi, cuft, lb. Les données restent enregistrées en métrique ; le volume d'une bouteille en cuft suit la convention de 3000 psi."
    override val themeSystem = "Système"
    override val themeLight = "Clair"
    override val themeDark = "Sombre"
    override val languageSection = "Langue"
    override val kindColorsSection = "Couleurs des plongées"
    override val kindNone = "Type non précisé"
    override val kindColorsHint = "Couleur de fond des cartes de la liste, selon le type de plongée."
    override val colorNone = "Aucune"
    override val ascentSection = "Vitesse de remontée"
    override val ascentHint = "La courbe change de couleur quand la vitesse de remontée dépasse chaque seuil."
    override fun ascentLevel(i: Int) = "Seuil $i"
    override fun ascentLimit(v: String) = "au-delà de $v"
    override val ascentReset = "Valeurs par défaut"
    override val ascentAdd = "Ajouter un seuil"
    override val ascentRemove = "Retirer"
    override val ascentNone = "Aucun seuil : la courbe n'est jamais colorée selon la vitesse de remontée."
    override val tabSafety = "Sécurité"
    override val safetyTitle = "Procédures de sécurité"
    override val emergencyTitle = "Urgence : appeler"
    override val emergencyEurope = "112 · Numéro d'urgence européen"
    override val emergencySamu = "15 · SAMU"
    override val emergencySea = "196 · CROSS (urgence en mer)"
    override val safetyDisclaimer = "Aide-mémoire fondé sur les préconisations fédérales pour la plongée à l'air avec ordinateur. Il ne remplace ni la formation, ni les consignes du directeur de plongée, ni les secours."
    override val safetySourceNote = "Source : FFESSM, fiche guide technique « Préconisations fédérales en cas de remontées anormales en plongée avec ordinateur » (validation CDN du 13 octobre 2024)."
    override val safetyOpenSource = "Ouvrir le document officiel"
    override val safetySeeProcedure = "Voir la procédure de remontée rapide"
    override val safetyCards = listOf(
        SafetyCard(
            id = SAFETY_FAST_ASCENT,
            title = "Remontée rapide",
            summary = "Plus de 15 m/min entre 30 m et la surface : se réimmerger dans les 3 minutes.",
            sections = listOf(
                SafetySection("Définition", listOf("Remontée à plus de 15 m/min, entre 30 m et la surface, sur une distance d'au moins 10 m.")),
                SafetySection(
                    "Conduite à tenir",
                    listOf(
                        "Se réimmerger dans un délai maximum de 3 minutes, au minimum à mi-profondeur de la plongée.",
                        "Y rester 5 minutes.",
                        "Remonter, en ajoutant aux éventuels paliers indiqués par l'ordinateur ou la table : 1 minute à 6 m, puis 5 minutes à 3 m.",
                    ),
                    numbered = true,
                ),
                SafetySection(
                    "Si la réimmersion est impossible",
                    listOf("Mise sous oxygène et évacuation vers un centre hyperbare."),
                ),
                SafetySection(
                    "Exemples (plongée à 30 m)",
                    listOf(
                        "Sans palier affiché : redescendre à 15 m minimum pendant 5 min, puis 1 min à 6 m et 5 min à 3 m.",
                        "Avec 3 min à 3 m affichées : redescendre à 15 m minimum pendant 5 min, puis 1 min à 6 m et 8 min à 3 m.",
                    ),
                ),
            ),
        ),
        SafetyCard(
            id = "deco-interrupted",
            title = "Palier obligatoire interrompu",
            summary = "Se réimmerger dans les 3 minutes et ajouter 3 minutes au palier de 3 m.",
            sections = listOf(
                SafetySection(
                    "Conduite à tenir",
                    listOf(
                        "Se réimmerger dans les 3 minutes.",
                        "Suivre les indications du moyen de décompression utilisé, en ajoutant 3 minutes au palier de 3 m.",
                    ),
                    numbered = true,
                ),
                SafetySection(
                    "Si la réimmersion est impossible",
                    listOf(
                        "Signe d'un possible accident, OU plus de 3 minutes de paliers non réalisés : mise sous oxygène et déclenchement des secours.",
                        "Pas de signe d'un possible accident, ET moins de 3 minutes de paliers non réalisés : période d'observation de 3 heures et interdiction de replonger pendant 24 heures. Au moindre signe pouvant évoquer un accident : déclenchement des secours.",
                    ),
                ),
            ),
        ),
        SafetyCard(
            id = "yoyo",
            title = "Remontées multiples (yoyos)",
            summary = "Si possible, ne pas dépasser le seuil de 6 m ; limites recommandées par la CTN.",
            sections = listOf(
                SafetySection(
                    "Conduite à tenir",
                    listOf("En cas de remontées multiples, elles ne doivent pas, si possible, dépasser le seuil de 6 m."),
                ),
                SafetySection(
                    "Maximum recommandé par la CTN",
                    listOf("4 remontées de 20 m", "3 remontées de 25 m ou de 30 m", "2 remontées de 40 m"),
                ),
            ),
        ),
    )
    override val languageSystem = "Système"
    override val sync: SyncStrings = FrSyncStrings
    override val dataSection = "Données"
    override val importFromApps = "Importer depuis d'autres applications"
    override val dataHint = "Enregistrez vos plongées, sites et check-lists dans un fichier, ou restaurez-les depuis une sauvegarde."
    override val exportData = "Exporter les données"
    override val exportSites = "Exporter les sites"
    override val importSites = "Importer des sites"
    override val sitesHint = "Les sites seuls, dans un fichier JSON à importer sur une autre installation : les sites localisés sont ajoutés, et un site déjà connu mais sans position reçoit celle du fichier."
    override val sitesExported = "Sites exportés."
    override fun sitesIncomingAsk(total: Int, located: Int) = "Ce fichier est un export de sites SubAtlas : $total site${if (total > 1) "s" else ""}, dont $located avec position GPS. Les sites inconnus seront ajoutés ; un site déjà connu ne recevra que les informations qui lui manquent (position, profondeur, notes…), sans rien écraser. Importer ?"
    override val sitesImportInvalid = "Ce fichier n'est pas un export de sites de SubAtlas."
    override fun sitesImported(added: Int, updated: Int, unchanged: Int, ignored: Int) = listOf(
        "$added site${if (added > 1) "s" else ""} ajouté${if (added > 1) "s" else ""}",
        "$updated site${if (updated > 1) "s" else ""} complété${if (updated > 1) "s" else ""}",
        "$unchanged déjà à jour",
        "$ignored sans nom (ignoré${if (ignored > 1) "s" else ""})",
    ).joinToString("\n")
    override val importData = "Importer des données"

    override val dataExported = "Données exportées."
    override fun exportFailed(detail: String) = "Export impossible : $detail."
    override fun importFailed(detail: String) = "Import impossible : $detail."
    override val unknownError = "erreur inconnue"
    override fun importContains(sites: Int, centers: Int?, dives: Int?, checklists: Int): String {
        val parts = listOfNotNull(
            "$sites site${if (sites > 1) "s" else ""}",
            centers?.let { "$it centre${if (it > 1) "s" else ""} de plongée" },
            dives?.let { "$it plongée${if (it > 1) "s" else ""}" },
            "$checklists check-list${if (checklists > 1) "s" else ""}",
        )
        return "Ce fichier contient ${parts.dropLast(1).joinToString(", ")} et ${parts.last()}."
    }
    override fun importSkipped(count: Int) = "$count élément(s) illisible(s) seront ignorés."
    override val importMergeHelp = "Fusionner garde vos données et ajoute celles du fichier (à identifiant égal, le fichier l'emporte)."
    override val importReplace = "Tout remplacer (efface vos données actuelles)"
    override val importMerge = "Fusionner"
    override val dataImported = "Données importées."
    override val dataReplaced = "Données remplacées."
    override fun backupError(error: BackupException) = when (error.error) {
        BackupError.INVALID_JSON -> "Ce fichier n'est pas une sauvegarde SubAtlas (JSON invalide)."
        BackupError.NOT_A_BACKUP -> "Ce fichier n'est pas une sauvegarde SubAtlas."
        BackupError.NEWER_VERSION ->
            "Cette sauvegarde vient d'une version plus récente de SubAtlas (format ${error.version}). Mettez l'application à jour pour l'importer."
        BackupError.UNSUPPORTED_VERSION -> "Format de sauvegarde ${error.version} non pris en charge."
    }
}

object EnStrings : Strings {
    override val tabSites = "Sites"
    override val tabChecklists = "Checklists"
    override val tabSettings = "Settings"
    override val sitesTitle = "Dive sites"
    override val checklistsTitle = "Checklists"
    override val settingsTitle = "Settings"

    override val ok = "OK"
    override val cancel = "Cancel"
    override val delete = "Delete"
    override val mergePrevious = "Merge with previous"
    override val noMerge = "Do not merge"
    override val mergeAction = "Merge"
    override val mergeTitle = "Merge the dives?"
    override fun mergeMessage(earlier: String, later: String) =
        "The dive of $later will be merged into the one of $earlier: a single dive, from the start of the first to the end of the second, with both profiles joined. The dive of $later will disappear. This cannot be undone."
    override val edit = "Edit"
    override val save = "Save"
    override val rename = "Rename"

    override val newSite = "New site"
    override val editSite = "Edit site"
    override val searchSites = "Search a site"
    override val noSiteFound = "No matching site."
    override val allCountries = "All countries"
    override val noCountry = "No country"
    override val showOnMap = "Show sites on the map"
    override fun mapTitle(count: Int) = "Map · $count site${if (count != 1) "s" else ""}"
    override val mapWhichSitesTitle = "Which sites to show?"
    override fun mapWhichSitesMessage(withoutDives: Int) =
        if (withoutDives == 1) "1 site has no dive attached. Show every site saved in the app, or only those with at least one dive?"
        else "$withoutDives sites have no dive attached. Show every site saved in the app, or only those with at least one dive?"
    override fun mapAllSites(count: Int) = "All sites ($count)"
    override fun mapDivedSites(count: Int) = "With dives ($count)"
    override val mapNoPosition = "None of the sites in this list has a GPS position: there is nothing to show on the map."
    override val mapOffline = "Map background unavailable: check your internet connection. The sites are still shown."
    override val mapCredit = "© OpenStreetMap contributors · Natural Earth"
    override val mapZoomIn = "Zoom in"
    override val mapZoomOut = "Zoom out"
    override val mapSatelliteView = "Satellite view"
    override val mapPlanView = "Back to the map"
    override val mapSatelliteFailed = "Satellite view did not load (network, Google key refused or quota). Showing the map."
    override val mapNoDive = "No dive"
    override val mapOpenSite = "Open the site"
    override val noSites = "No sites yet.\nTap “Add a site” to save your GPS position."
    override val addSite = "Add a site"
    override fun maxDepthShort(depth: String) = "max $depth"
    override fun access(access: SiteAccess) = when (access) {
        SiteAccess.SHORE -> "From shore"
        SiteAccess.BOAT -> "By boat"
    }
    override fun position(coords: String) = "Position: $coords"
    override fun accessLine(access: SiteAccess) = "Access: ${access(access)}"
    override fun maxDepthLine(depth: String) = "Max depth: $depth"
    override fun notesLine(notes: String) = "Private notes: $notes"
    override val notesHint = "For you only: never sent to SubAtlas.com."
    override val descriptionField = "Public description"
    override val descriptionHint = "Visible to everyone on SubAtlas.com."
    override fun sectorOf(name: String) = "Part of “$name”"
    override fun otherNamesLine(names: String) = "Also known as: $names"
    override fun descriptionLine(text: String) = "Description: $text"
    override val openInMaps = "Open in maps"
    override fun confirmDelete(name: String) = "Delete “$name”?"
    override val siteName = "Site name"
    override val locating = "Looking for GPS signal…"
    override val useMyPosition = "Use my GPS position"
    override val permissionDenied = "Location permission denied."
    override val locationUnavailable = "Position unavailable. Turn on GPS and try again."
    override val latitude = "Latitude"
    override val longitude = "Longitude"
    override val maxDepthField = "Max depth"
    override val notesField = "Private notes (current, visibility, wildlife…)"

    override val statusOk = "✓ LIST OK"
    override fun statusKo(missing: Int) = "✗ LIST KO  ($missing missing)"
    override fun statusInProgress(toCheck: Int) = "… IN PROGRESS  ($toCheck to check)"
    override val newChecklist = "New checklist"
    override val titleField = "Title"
    override val addItem = "Add an item"
    override val resetAll = "Reset all"
    override val editItem = "Edit item"
    override val deleteChecklist = "Delete checklist"
    override val newItem = "New item"
    override val textField = "Text"
    override val stateYes = "Yes"
    override val stateNo = "No"
    override val stateNoButOk = "No but OK"

    override val defaultChecklists = listOf(
        "Dive gear (travel)" to listOf(
            "Wetsuit", "Fins", "Mask", "Snorkel", "BCD", "Regulator", "Dive computer", "Surface marker buoy", "Dive light", "Slate",
            "Hanger", "Booties", "Poncho", "Flip-flops", "Shaker",
        ),
        "Briefing and safety" to listOf(
            "Dive plan (depth, duration, safety stop)",
            "Hand signals reviewed",
            "Agreed ascent pressure",
            "Buddy check done",
            "Exit point / weather conditions",
        ),
    )

    override val tabCenters = "Centers"
    override val centersTitle = "Dive centers"
    override val newCenter = "New center"
    override val editCenter = "Edit center"
    override val noCenters = "No centers yet.\nTap “Add a center” to list a dive club or school."
    override val addCenter = "Add a center"
    override val centerName = "Business name"
    override val phone = "Phone"
    override val email = "Email"
    override val website = "Website"
    override val centerNotesField = "Notes (prices, hours, languages spoken…)"
    override val addressLabel = "Address"
    override val streetField = "Street address"
    override val addressLine2Field = "Address line 2"
    override val postalCodeField = "Postal code"
    override val cityField = "City"
    override val invalidEmail = "Invalid email address"
    override fun phoneLine(phone: String) = "Phone: $phone"
    override fun emailLine(email: String) = "Email: $email"
    override fun websiteLine(website: String) = "Website: $website"
    override val call = "Call"
    override val sendEmail = "Send an email"
    override val openWebsite = "Open website"

    override val tabDives = "Dives"
    override val divesTitle = "My dives"
    override val tabHome = "Home"
    override val homeTitle = "Home"
    override fun homeDives(count: Int) = if (count != 1) "dives" else "dive"
    override fun homeUnderwater(time: String) = "$time underwater"
    override fun daysText(days: Int) = if (days != 1) "$days days" else "$days day"
    override fun hoursText(hours: Int) = if (hours != 1) "$hours hours" else "$hours hour"
    override fun minutesText(minutes: Int) = if (minutes != 1) "$minutes minutes" else "$minutes minute"
    override fun homeTimedNote(timed: Int, total: Int) = "Duration known for $timed of $total dives."
    override val homeEmptyTitle = "Welcome to SubAtlas"
    override val homeEmptyText = "No dives yet. Add one, or import your dives from Shearwater: your statistics will show up here."
    override val homeSitesTile = "Sites visited"
    override val homeCountriesTile = "Countries"
    override val homeDeepest = "Max depth"
    override val homeLongest = "Longest dive"
    override val homeColdest = "Coldest water"
    override val homeFavourite = "Favourite site"
    override val homeByYear = "Dives per year"
    override val homeCountries = "Countries visited"
    override val homeLast = "Latest dive"
    override val homeShowMap = "Show my sites on the map"
    override val unsavedTitle = "Unsaved changes"
    override val unsavedMessage = "Save this dive before moving to another one?"
    override val unsavedDiscard = "Discard"
    override val newDive = "New dive"
    override val editDive = "Edit dive"
    override val noDives = "No dives yet.\nTap “Add a dive” to record it in your logbook."
    override val addDive = "Add a dive"
    private val monthsEn = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    override fun formatDate(date: LocalDate) = "${monthsEn[date.month.ordinal]} ${date.day}, ${date.year}"
    private val monthsEnLong = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    override fun monthYear(date: LocalDate) = "${monthsEnLong[date.month.ordinal]} ${date.year}"
    override fun diveCount(count: Int) = "$count dive${if (count != 1) "s" else ""}"
    override fun tankCount(count: Int) = "$count tank${if (count != 1) "s" else ""}"
    override fun minutesShort(minutes: Int) =
        if (minutes < 60) "$minutes min" else "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
    override val diveSite = "Site"
    override val retry = "Retry"
    override val country = "Country"
    override val languageCode = "en"
    override val siteTypeLabel = "Site type"
    override fun siteType(type: SiteType) = when (type) {
        SiteType.SEA -> "Sea"
        SiteType.LAKE -> "Lake"
        SiteType.RIVER -> "River"
        SiteType.QUARRY -> "Quarry"
        SiteType.PIT -> "Pit"
        SiteType.CAVE -> "Cave"
        SiteType.POOL -> "Pool"
        SiteType.WRECK -> "Wreck"
        SiteType.OTHER -> "Other"
    }
    override fun sortLabel(sort: DiveSort) = when (sort) {
        DiveSort.DATE -> "Date"
        DiveSort.SITE -> "Site"
        DiveSort.COUNTRY -> "Country"
        DiveSort.DEPTH -> "Max depth"
        DiveSort.DURATION -> "Duration"
        DiveSort.SAC -> "SAC"
    }
    override val diveKindLabel = "Dive type"
    override fun diveKind(kind: DiveKind) = when (kind) {
        DiveKind.LEARNING -> "Training"
        DiveKind.EXPLORATION -> "Exploration"
        DiveKind.SUPERVISING -> "Supervising"
        DiveKind.TEACHING -> "Teaching"
        DiveKind.AUTONOMOUS -> "Autonomous"
        DiveKind.OTHER -> "Other"
    }
    override val kindOtherField = "Describe the dive type"
    override val groupSection = "Group"
    override val personField = "Name"
    override val addPerson = "Add a person"
    override val shareGroupCheckbox = "Offer to share this dive with the group"
    override val shareWithPeople = "Share with…"
    override val shareIntroMany =
        "Send the dive file, with all its data, to each person: they open it with SubAtlas to add it to their logbook."
    override val usedMinutesLabel = "Time on this tank"
    override val importShearwater = "Import from Shearwater"
    override val importDivelogs = "Import Dive Logs Data"
    override val divelogsTitle = "Dive Logs Data import"
    override val divelogsInvalid = "This file is not a readable Dive Logs Data (.DLD) export."
    override val divelogsMergeHelp =
        "A logbook dive on the same date within an hour is completed (notes, buddy, visibility, tanks, weight…); nothing you entered is overwritten, and the profile of an already imported dive is kept."
    override val bleEntry = "Import from a Shearwater over Bluetooth"
    override val bleTitle = "Shearwater computer"
    override val bleIntro = "Turn on the computer's Bluetooth (Peregrine, Perdix, Teric…) and close Shearwater Cloud, then search for the computer and tap it. Dives not yet in the logbook are ticked; a preview asks for confirmation before anything is added."
    override val bleScan = "Search for devices"
    override val bleScanning = "Searching…"
    override val blePermissionDenied = "Bluetooth permission denied."
    override val bleDives = "Dives on the computer"
    override val bleDeleted = "deleted"
    override val bleLog = "Log"
    override val bleCopyLog = "Share log"
    override val bleImportTitle = "Import from the computer"
    override val bleAlready = "already in the logbook"
    override val bleSelectNew = "New ones"
    override val bleSelectNone = "None"
    override val bleStop = "Stop"
    override val bleSummary = { model: String, firmware: String -> "$model · $firmware" }
    override fun bleDownload(n: Int) = if (n == 0) "Nothing to download" else "Download $n dive${if (n != 1) "s" else ""}"
    override fun bleProgress(i: Int, n: Int, percent: Int) = "Dive $i of $n · $percent %"
    override val bleConnecting = "Connecting to the computer…"
    override val bleReadingList = "Reading the dive list…"
    override val bleKeepScreen = "Keep the screen on and the computer within reach during the download."
    override val computersSection = "Import from a dive computer"
    override val computersHint = "Pair your dive computer: SubAtlas will find it again without searching through all Bluetooth devices."
    override val computerNone = "No computer paired."
    override val computerAssociate = "Pair a dive computer"
    override val computerAssociated = "Paired: SubAtlas recognises it by its Bluetooth address."
    override fun computerForget(name: String) = "Unpair the $name"
    override fun computerForgetTitle(name: String) = "Unpair the $name?"
    override fun computerForgetMessage(label: String) = "The pairing with $label will be erased. Dives already imported are kept; you will need to pair the computer again to find it without searching."
    override val computerForgetConfirm = "Unpair"
    override val associateTitle = "Pair a computer"
    override val associateIntro = "Turn on the computer's Bluetooth and close the maker's app (Shearwater Cloud, Mares…), then tap your computer in the list."
    override val associateChecking = "Checking the computer…"
    override val associateNone = "No supported dive computer found. Check that its Bluetooth is on and that it is within range, then search again."
    override val associateShowAll = "Show all Bluetooth devices"
    override val computerAuto = "Import new dives automatically"
    override val computerAutoHint = "Without asking for confirmation: a gauge and a message show what is being processed."
    override fun computerDetectHint(name: String) = "When SubAtlas is open and you turn on the Bluetooth of the $name, the app detects it and offers to import its new dives."
    override val computerImportNow = "Import new dives"
    override fun computerImportConnecting(name: String) = "Connecting to the $name…"
    override val computerImportReading = "Reading the dive list…"
    override val computerImportApplying = "Adding the dives to the logbook…"
    override fun computerImportNone(name: String) = "No new dive on the $name."
    override fun computerImportFound(n: Int, name: String) = "$n new dive${if (n != 1) "s" else ""} on the $name:"
    override fun computerImportAction(n: Int) = "Import ($n)"
    override val computerImportLater = "Later"
    override fun computerImportFailed(detail: String) = "Import interrupted ($detail)."
    override val computerImportRestartHint = "On the computer, leave Bluetooth mode, turn it on again, then retry."
    override fun computerImportUnreadable(n: Int) = if (n != 1) "$n dives could not be read." else "1 dive could not be read."
    override fun associateSeen(n: Int) = if (n == 0) "No Bluetooth device seen: check that the phone's Bluetooth and location are on." else "$n Bluetooth device${if (n != 1) "s" else ""} seen, none recognised as a supported dive computer."
    override fun computerAssociateFailed(detail: String) = "This device did not answer like a supported dive computer ($detail)."
    override fun bleLost(detail: String) = "Connection lost ($detail). The computer stops transmitting as soon as the link is cut: bring it closer, turn its Bluetooth back on if needed, then tap “Start over”. The dives already read can be imported."
    override val bleRestart = "Start over"
    override fun bleImportRead(n: Int) = "Import the $n already read"
    override val exportUddf = "Export as UDDF"
    override val importUddf = "Import a UDDF file"
    override val uddfTitle = "UDDF import"
    override val uddfInvalid = "This file is not a readable UDDF file."
    override val uddfHint =
        "UDDF is the exchange format of dive logs (Subsurface, MacDive, divelogs.de, Shearwater Cloud…). The export holds the dives with their profile, the sites and the gas mixes."
    override val uddfExported = "Logbook exported as UDDF."
    override val shearwaterTitle = "Shearwater import"
    override fun shearwaterFound(total: Int, created: Int, merged: Int) =
        "$total dive${if (total != 1) "s" else ""} in this file: $created new, $merged to merge with a logbook dive."
    override val shearwaterNone = "No dive found in this file."
    override val shearwaterInvalid = "This file is not a readable Shearwater Cloud export."
    override val shearwaterConfirm = "Import"
    override fun importDone(created: Int, merged: Int) = "$created dive${if (created != 1) "s" else ""} added, $merged merged."
    override val shearwaterNewTag = "new"
    override val shearwaterMergeTag = "merge"
    override val shearwaterMergeHelp =
        "A logbook dive on the same date and within one hour is completed with the computer's data and gets the profile; nothing you typed is overwritten."
    override fun shearwaterMore(count: Int) = "… and $count more dives"
    override val advancedSection = "Advanced"
    override val shareAscentColors = "Ascent colours on the shared image"
    override val shareAscentColorsHint = "Colours the image's profile by ascent rate (thresholds above). Off: a single-colour profile."
    override val devSection = "Developer"
    override val deleteNoGps = "Delete sites without GPS"
    override val deleteNoGpsHint = "Deletes every site without GPS coordinates. Dives are kept."
    override val deleteNoGpsTitle = "Delete sites without GPS?"
    override fun deleteNoGpsMessage(sites: Int, dives: Int) =
        "$sites site${if (sites != 1) "s" else ""} without GPS coordinates will be deleted. The $dives attached dive${if (dives != 1) "s" else ""} will be kept but left without a site. This CANNOT be undone."
    override val deleteNoGpsDoneTitle = "Sites deleted"
    override fun deleteNoGpsDone(count: Int) = "$count site${if (count != 1) "s" else ""} deleted."
    override val deleteAllDives = "Delete all dives"
    override val deleteAllDivesHint = "Permanently deletes every dive in the logbook. Sites, centers and checklists are kept."
    override val deleteAllTitle = "Delete all dives?"
    override fun deleteAllMessage(count: Int) =
        "The $count dive${if (count != 1) "s" else ""} in the logbook (profiles, tanks, notes…) will be permanently deleted. This CANNOT be undone: there is no trash and no undo. Consider exporting your data first."
    override val deleteAllConfirm = "Delete everything"
    override val deleteAllDoneTitle = "Dives deleted"
    override fun deleteAllDone(count: Int) = "$count dive${if (count != 1) "s" else ""} ${if (count != 1) "were" else "was"} deleted."
    override fun shearwaterPresent(count: Int) = "$count dive${if (count != 1) "s" else ""} already created / merged"
    override fun shearwaterSkipped(count: Int) = "$count unreadable dive${if (count != 1) "s" else ""} in the file skipped."
    override val shearwaterReading = "Reading the file…"
    override val computerLabel = "Dive computer"
    override val profileTitle = "Dive profile"
    override val profileDepthLegend = "Depth"
    override val profilePressureLegend = "Pressure"
    override val seriesNdl = "NDL"
    override val seriesDeco = "Deco"
    override val seriesCns = "CNS"
    override val seriesTemp = "Temperature"
    override val seriesPpo2 = "PPO2"
    override val seriesTts = "TTS"
    override val ascentRateLabel = "Ascent rate"
    override fun ascentOver(limit: String, seconds: Int) = "above $limit for ${if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"}"
    override val ascentFine = "always under the limit"
    override fun shareWithCheckbox(name: String) = "Offer to share this dive with $name"
    override val shareTitle = "Share the dive"
    override fun shareIntro(name: String) =
        "Send $name a file with all the dive's data (profile, tanks, conditions, gear, notes): they open it with SubAtlas to add it to their logbook."
    override val shareBySms = "Send by SMS"
    override val shareByEmail = "Send by email"
    override val shareFileButton = "Send the dive file"
    override val shareImageButton = "Share as image"
    override val shareImageTitle = "Dive image"
    override val shareImageIntro = "A card to send or post: the site, the profile and the key figures."
    override val shareImageAction = "Share the image"
    override val shareImageFailed = "The image could not be created or sent."
    override val photosTitle = "Photos"
    override val photosAdd = "Add photos"
    override fun photoCount(count: Int) = "$count photo${if (count != 1) "s" else ""}"
    override val photoMakeCover = "Set as cover"
    override val photoShare = "Share the photo"
    override val photoUnlink = "Remove from the dive"
    override val photoUnlinkConfirm = "Remove this photo from the dive? Your original photo stays in the phone's gallery."
    override val photoUnlinkAction = "Remove"
    override val photoDeleteDevice = "Delete from the phone"
    override val photoDeleteDeviceConfirm = "Delete this photo from the phone? The original photo will be erased from the gallery (Android will ask you to confirm), and removed from the dive."
    override val photoDeleteDeviceFailed = "The photo was not deleted from the phone: it stays in the dive. You can remove it from the dive, then delete it from the gallery."
    override val photoClose = "Close"
    override val sitePhotos = "Photos from this site"
    override val shareFileIntroNone = "Sends a file with all the dive's data (profile, tanks, conditions, gear, notes). Your buddy opens it with SubAtlas to add it to their logbook."
    override val pickContact = "Pick from contacts"
    override val shareOther = "Other apps…"
    override val shareLater = "Later"
    override fun shareButton(name: String) = "Share with $name"
    override val shareSubject = "Shared dive"
    override fun shareMessage(site: String, date: String, link: String) =
        "Dive on $date – $site.\nOpen this link to add it to your SubAtlas logbook (the page offers to download the app if you need it): $link"
    override val contactsDenied = "Contacts access denied: only buddies you already entered are suggested."
    override val sharedTitle = "Shared dive"
    override val sharedLead = "You are invited to add this dive to your logbook:"
    override val sharedAdd = "Add to my logbook"
    override val sharedIgnore = "Ignore"
    override val sharedInvalid = "This dive link is not valid."
    override val pasteSharedButton = "Paste a received dive"
    override val pasteSharedTitle = "Received dive"
    override val pasteSharedHint = "Paste the link or message you received here"
    override val diveDate = "Date"
    override val startTime = "Start"
    override val endTime = "End"
    override val notSet = "Not set"
    override val clear = "Clear"
    override val chooseSite = "Choose a site"
    override val createSite = "＋ Create a new site"
    override val nearbySites = "Sites sorted from nearest to farthest"
    override val sitesByName = "GPS position unavailable: sites sorted by name"
    override val searchingPosition = "Looking for your position…"
    override val positionFound = "GPS position found"
    override val positionNotFound = "GPS position not found"
    override val noPositionShort = "position unknown"
    override val positionNotSet = "Position not set"
    override val saveMyPosition = "Save my current GPS position"
    override val positionOptionalHint = "Coordinates are optional: you can add them later."
    override val saveFilePosition = "Save the position from the file"
    override val siteToSpecify = "Site to be specified"
    override val noSiteChoice = "To be specified (no site)"
    override val specifySite = "Specify the site"
    override fun fromFile(text: String) = "From the imported file: $text"
    override val shareNeedsSite = "Specify the site to send the dive to a buddy."
    override fun positionAccuracy(distance: String) = "±$distance"
    override val positionUnknownAccuracy = "unknown accuracy"
    override val positionFromNetwork = "mobile network position, approximate"
    override val positionSimulated = "simulated position"
    override val positionMoving = "taken while moving"
    override val positionImprecise = "inaccurate"
    override val positionAtDiveTime = "taken at dive time"
    override val positionOutsideDive = "outside dive time"
    override val positionNeedsDiveTime = "enter the dive time to place it"
    override fun distanceAway(text: String) = "$text away"
    override val tanksSection = "Tanks"
    override fun tankTitle(number: Int) = "Tank $number"
    override val addTank = "Add a tank"
    override val removeTank = "Remove"
    override val volume = "Volume"
    override val gas = "Gas mix"
    override val gasAir = "Air"
    override val gasNitrox = "Nitrox"
    override val gasTrimix = "Trimix"
    override val o2Field = "O₂ (%)"
    override val heField = "He (%)"
    override val pressureStart = "Start pressure"
    override val pressureEnd = "End pressure"
    override val depthLabel = "Max depth"
    override val avgDepthLabel = "Average depth"
    override val avgDepthShort = "Avg depth"
    override val avgDepthHint = "Together with the pressures, the tank volumes and the duration, it lets the app compute your SAC (surface air consumption)."
    override val sacLabel = "SAC"
    override val conditionsSection = "Conditions and gear"
    override val notesLabel = "Notes"
    override fun duplicatesButton(count: Int) = "Duplicate sites ($count)"
    override val duplicatesTitle = "Duplicate sites"
    override val duplicatesNone = "No likely duplicates."
    override val duplicatesHelp = "These sites have similar names. Pick the one to keep: the dives of the others are moved to it, then the others are deleted."
    override val mergeKeepHint = "Tap a site to keep it. Untick the ones that are not duplicates."
    override fun mergeSitesAction(count: Int) = "Merge these $count sites"
    override val notDuplicates = "These are not duplicates"
    override val mergeSitesTitle = "Merge the sites?"
    override fun mergeSitesMessage(keeper: String, removed: Int, dives: Int) =
        "\"$keeper\" is kept.\n\nDives moved: $dives\nSites deleted: $removed\n\n" +
            "Whatever the kept site lacks (position, country, type, notes) is filled in from the others. " +
            "This is IRREVERSIBLE: export your data first."
    override val mergeExportFirst = "Export first"
    override val mergeSitesConfirm = "Merge"
    override val mergeWithOther = "Merge with another site…"
    override val mergePickTitle = "Merge with which site?"
    override fun mergePickHelp(keeper: String) = "The chosen site will be deleted and its dives moved to \"$keeper\"."
    override fun importAttachSimilar(count: Int) = "Attach $count site${if (count > 1) "s" else ""} to an existing site with a similar name"
    override val pressureLabel = "Pressure"
    override val consumedLabel = "Used"
    override val waterTemp = "Water temperature"
    override val visibility = "Visibility"
    override val weight = "Weights"
    override val suit = "Exposure suit"
    override fun suitType(type: SuitType) = when (type) {
        SuitType.WET -> "Wetsuit"
        SuitType.SEMI_DRY -> "Semi-dry"
        SuitType.DRY -> "Drysuit"
    }
    override val thickness = "Suit thickness"
    override val buddy = "Buddy"
    override val diveNotesField = "Notes (observations, wildlife, how it felt…)"
    override fun labelled(label: String, value: String) = "$label: $value"
    override fun consumedLine(liters: Int) = "Gas used: $liters L"
    override val durationLabel = "Duration"
    override val siteDivesTitle = "Dives at this site"
    override val addDiveHere = "Add a dive here"
    override fun confirmDeleteSiteWithDives(name: String, diveCount: Int) =
        "Delete “$name”? Its $diveCount dive${if (diveCount != 1) "s" else ""} will be kept without a site."
    override fun confirmDeleteDive(site: String, date: String) = "Delete the dive of $date at “$site”?"
    override fun confirmDeleteDiveWithoutSite(date: String) = "Delete the dive of $date (site to be specified)?"

    override val themeSection = "Theme"
    override val unitsSection = "Units"
    override val unitsMetric = "Metric"
    override val unitsImperial = "Imperial"
    override val unitsHint = "Metric: m, °C, bar, L, kg. Imperial: ft, °F, psi, cuft, lb. Data stays stored in metric; a tank's volume in cuft follows the 3000 psi convention."
    override val themeSystem = "System"
    override val themeLight = "Light"
    override val themeDark = "Dark"
    override val languageSection = "Language"
    override val kindColorsSection = "Dive colours"
    override val kindNone = "Type not set"
    override val kindColorsHint = "Background colour of the cards in the dive list, by dive type."
    override val colorNone = "None"
    override val ascentSection = "Ascent rate"
    override val ascentHint = "The curve changes colour when the ascent rate goes above each threshold."
    override fun ascentLevel(i: Int) = "Threshold $i"
    override fun ascentLimit(v: String) = "above $v"
    override val ascentReset = "Reset to defaults"
    override val ascentAdd = "Add a threshold"
    override val ascentRemove = "Remove"
    override val ascentNone = "No threshold: the curve is never coloured by ascent rate."
    override val tabSafety = "Safety"
    override val safetyTitle = "Safety procedures"
    override val emergencyTitle = "Emergency: call"
    override val emergencyEurope = "112 · European emergency number"
    override val emergencySamu = "15 · SAMU (medical emergency, France)"
    override val emergencySea = "196 · CROSS (emergency at sea, France)"
    override val safetyDisclaimer = "Memo based on the French federation's recommendations for air diving with a dive computer. It replaces neither training, nor the dive director's instructions, nor the emergency services."
    override val safetySourceNote = "Source: FFESSM, technical guide sheet \"Federal recommendations for abnormal ascents when diving with a computer\" (validated by the CDN on 13 October 2024). In French."
    override val safetyOpenSource = "Open the official document"
    override val safetySeeProcedure = "See the fast ascent procedure"
    override val safetyCards = listOf(
        SafetyCard(
            id = SAFETY_FAST_ASCENT,
            title = "Fast ascent",
            summary = "Over 15 m/min between 30 m and the surface: go back down within 3 minutes.",
            sections = listOf(
                SafetySection("Definition", listOf("An ascent faster than 15 m/min, between 30 m and the surface, over a distance of at least 10 m.")),
                SafetySection(
                    "What to do",
                    listOf(
                        "Go back down within 3 minutes at most, to at least half the dive's depth.",
                        "Stay there for 5 minutes.",
                        "Come back up, adding to any stops shown by the computer or table: 1 minute at 6 m, then 5 minutes at 3 m.",
                    ),
                    numbered = true,
                ),
                SafetySection(
                    "If going back down is impossible",
                    listOf("Give oxygen and evacuate to a hyperbaric centre."),
                ),
                SafetySection(
                    "Examples (30 m dive)",
                    listOf(
                        "No stop shown: go back down to 15 m or deeper for 5 min, then 1 min at 6 m and 5 min at 3 m.",
                        "3 min at 3 m shown: go back down to 15 m or deeper for 5 min, then 1 min at 6 m and 8 min at 3 m.",
                    ),
                ),
            ),
        ),
        SafetyCard(
            id = "deco-interrupted",
            title = "Interrupted mandatory stop",
            summary = "Go back down within 3 minutes and add 3 minutes to the 3 m stop.",
            sections = listOf(
                SafetySection(
                    "What to do",
                    listOf(
                        "Go back down within 3 minutes.",
                        "Follow the decompression device's indications, adding 3 minutes to the 3 m stop.",
                    ),
                    numbered = true,
                ),
                SafetySection(
                    "If going back down is impossible",
                    listOf(
                        "Sign of a possible accident, OR more than 3 minutes of stops not done: give oxygen and call the emergency services.",
                        "No sign of a possible accident, AND less than 3 minutes of stops not done: observe for 3 hours and no diving for 24 hours. At the slightest sign that could suggest an accident: call the emergency services.",
                    ),
                ),
            ),
        ),
        SafetyCard(
            id = "yoyo",
            title = "Multiple ascents (yo-yos)",
            summary = "If possible, do not go above 6 m; limits recommended by the CTN.",
            sections = listOf(
                SafetySection(
                    "What to do",
                    listOf("With multiple ascents, they should, if possible, not go above the 6 m threshold."),
                ),
                SafetySection(
                    "Maximum recommended by the CTN",
                    listOf("4 ascents from 20 m", "3 ascents from 25 m or 30 m", "2 ascents from 40 m"),
                ),
            ),
        ),
    )
    override val languageSystem = "System"
    override val sync: SyncStrings = EnSyncStrings
    override val dataSection = "Data"
    override val importFromApps = "Import from other apps"
    override val dataHint = "Save your dives, sites and checklists to a file, or restore them from a backup."
    override val exportData = "Export data"
    override val exportSites = "Export sites"
    override val importSites = "Import sites"
    override val sitesHint = "Sites only, in a JSON file to import into another installation: located sites are added, and a known site without a position gets the one from the file."
    override val sitesExported = "Sites exported."
    override fun sitesIncomingAsk(total: Int, located: Int) = "This file is a SubAtlas sites export: $total site${if (total != 1) "s" else ""}, $located with a GPS position. Unknown sites will be added; a known site only gets the information it lacks (position, depth, notes…), nothing is overwritten. Import?"
    override val sitesImportInvalid = "This file is not a SubAtlas sites export."
    override fun sitesImported(added: Int, updated: Int, unchanged: Int, ignored: Int) = listOf(
        "$added site${if (added != 1) "s" else ""} added",
        "$updated site${if (updated != 1) "s" else ""} completed",
        "$unchanged already up to date",
        "$ignored without name (ignored)",
    ).joinToString("\n")
    override val importData = "Import data"

    override val dataExported = "Data exported."
    override fun exportFailed(detail: String) = "Export failed: $detail."
    override fun importFailed(detail: String) = "Import failed: $detail."
    override val unknownError = "unknown error"
    override fun importContains(sites: Int, centers: Int?, dives: Int?, checklists: Int): String {
        val parts = listOfNotNull(
            "$sites site${if (sites != 1) "s" else ""}",
            centers?.let { "$it dive center${if (it != 1) "s" else ""}" },
            dives?.let { "$it dive${if (it != 1) "s" else ""}" },
            "$checklists checklist${if (checklists != 1) "s" else ""}",
        )
        val list = if (parts.size == 2) "${parts[0]} and ${parts[1]}" else parts.dropLast(1).joinToString(", ") + ", and " + parts.last()
        return "This file contains $list."
    }
    override fun importSkipped(count: Int) = "$count unreadable item(s) will be skipped."
    override val importMergeHelp = "Merge keeps your data and adds the file's (when ids match, the file wins)."
    override val importReplace = "Replace everything (erases your current data)"
    override val importMerge = "Merge"
    override val dataImported = "Data imported."
    override val dataReplaced = "Data replaced."
    override fun backupError(error: BackupException) = when (error.error) {
        BackupError.INVALID_JSON -> "This file is not a SubAtlas backup (invalid JSON)."
        BackupError.NOT_A_BACKUP -> "This file is not a SubAtlas backup."
        BackupError.NEWER_VERSION ->
            "This backup comes from a newer version of SubAtlas (format ${error.version}). Update the app to import it."
        BackupError.UNSUPPORTED_VERSION -> "Backup format ${error.version} is not supported."
    }
}

/** La langue « système » retombe sur l'anglais quand elle n'est pas prise en charge. */
fun stringsFor(language: AppLanguage, systemLanguage: String): Strings = when (language) {
    AppLanguage.FR -> FrStrings
    AppLanguage.EN -> EnStrings
    AppLanguage.SYSTEM -> if (systemLanguage.lowercase().startsWith("fr")) FrStrings else EnStrings
}

val LocalStrings = staticCompositionLocalOf<Strings> { EnStrings }
