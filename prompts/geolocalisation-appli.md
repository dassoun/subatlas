# Mission : géolocalisation des sites de plongée, côté appli (SubAtlas)

Tu es expert en données locales et partagées, en synchronisation, et en consolidation des données d'un utilisateur avec celles
de dizaines de milliers d'autres, en particulier géographiques. Tu travailles dans `E:\Dev\Android\subatlas`
(Kotlin Multiplatform, Compose).

## 1. Le besoin

SubAtlas suit des plongées. L'appli importe une plongée d'un ordinateur en Bluetooth ; le plongeur la rattache à un site
qu'il nomme (fautes de frappe, nom mal compris, autre langue, autre alphabet) et peut localiser avec le GPS du téléphone,
parfois loin du site, par erreur ou par malveillance. SubAtlas.com consolide les données de tous en un référentiel de sites
et le redescend vers l'appli.

Exigences fermes :

- un site n'existe qu'une fois, par son nom (variantes comprises) comme par sa position ;
- un site est une aire, pas un point ;
- hiérarchie sur un seul niveau : « Panorama » (autre nom « Panorama reef ») réunit « Panorama Nord » et « Panorama Sud » ;
- l'appli garde sa base de sites personnels ; la synchro enrichit le site web et, quand les données sont solides, nettoie
  et consolide les sites de l'appli ;
- simple pour le plongeur, souvent hors réseau, sur un bateau.

## 2. À lire avant de proposer quoi que ce soit

Mémoire du projet, `README.md`, `docs/import-ordinateur-plongee.md`. Dans
`shared/src/commonMain/kotlin/com/sensitivemobility/subatlas/` : `Models.kt`, `AppState.kt`, `Dives.kt`, `App.kt`
(`SiteForm`), `Platform.kt`, `SiteMatch.kt`, `SiteDuplicates.kt`, `SitesExchange.kt`, `Sharing.kt`, `DiveFile.kt`,
`Backup.kt`, `PlaceSearch.kt`, les imports (`ImportedDive.kt` et lecteurs), `Sync*.kt`, `ApiClient.kt`. Implémentations de la
position : `AndroidPlatform.kt`, `IosPlatform.kt`. Tests : `commonTest` (`FakeSite.kt`).

Côté site web, **en lecture seule** : `E:\Dev\web\subatlasdotcom\docs\contrat-geolocalisation.md` et
`tests\fixtures\geolocalisation\` (le contrat commun, quand il existe).

## 3. Règles de travail

- Le dépôt du site est une référence : rien à y écrire, aucun git qui écrive, pas de `cd` dedans (chemins absolus ou
  `git -C`), rien dans sa base ni ses comptes. `LiveSiteTest` écrit dans la base de développement du site : **demande avant
  de le lancer**.
- Commit seulement si je le demande ; en français, sans co-auteur ni mention de Claude.
- Tests : `JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"` puis `./gradlew :shared:testAndroidHostTest`.
- Essais sur l'émulateur (`ANDROID_SERIAL=emulator-5554`, sinon `installDebug` vise tous les appareils). Après validation,
  installation sur le téléphone et copie de l'APK selon la mémoire du projet. **Jamais de désinstallation** : le téléphone
  porte de vraies données.
- Textes en français et en anglais (`Strings.kt`, `SyncStrings.kt`).
- iOS : adapte les implémentations quand une interface change ; non compilable sous Windows, dis-le.
- Aucune donnée perdue : nouveaux champs avec valeur par défaut ; anciennes sauvegardes, fichiers de sites et plongées
  partagées toujours lisibles ; export proposé avant tout nettoyage en masse.
- L'import Bluetooth (Shearwater et Mares) ne régresse pas.
- Un lot à la fois, validé avant le suivant. Jamais d'hypothèse silencieuse. À chaque lot : ce qui est fait, ce qui ne l'est
  pas, ce qui n'est pas vérifié.

## 4. Décisions déjà validées (ne pas les rouvrir)

1. Une position loin du site (plus de 3 km) n'est pas refusée : **avertissement**, position conservée ; le serveur ne lui
   donne d'effet que si un autre plongeur la confirme.
2. L'**historique** des positions du plongeur est conservé ; il peut corriger.
3. L'appli adopte le **nom commun** seulement pour un site « confirmé » ; sinon elle garde le nom du plongeur. Son
   orthographe reste cherchable dans tous les cas.
4. **« Au moment de la plongée »** = au plus 1 h avant le début ou 1 h après la fin (deux paramètres distincts) : pleine
   valeur jusqu'à 30 min, réduite de 30 à 60 min, au-delà hors plongée. Un bateau en route compte moins. L'appli envoie
   **l'écart en minutes**, pas un oui/non. Réglages dans le code, **pas dans les Réglages** de l'appli.
5. Validation et fusion des sites partagés sont l'affaire du serveur (validation automatique à 3 membres concordants).

## 5. Dépendances

- Lot 1 : faisable tout de suite.
- Lot 4 : le contrat commun du site web (son lot 0) doit exister.
- Lot 5 : le lot 3 du site web doit être livré.

S'il manque quelque chose, arrête-toi et dis-le. Si le contrat diffère de ce document, le contrat l'emporte : signale
l'écart.

## 6. Constats à corriger

Tirés de la lecture du code le 27/11/2026, **sans exécution** : vérifie chacun avant de le corriger.

- `Dives.kt` : « Enregistrer ma position » est **cochée par défaut** dans `NewSiteDialog` ; la position est prise à
  l'ouverture du formulaire d'une nouvelle plongée, même à l'hôtel.
- `LocationResult` ne porte ni précision, ni heure, ni vitesse ; `AndroidLocationProvider` accepte sans le dire la position
  du réseau mobile.
- Les coordonnées d'une recherche par nom (Nominatim), d'un import, d'un fichier de sites ou d'une plongée partagée sont
  ensuite envoyées comme celles du membre.
- `AppState.siteFor(SharedSite)` rattache à tout site à moins de 300 m, quel que soit son nom.
- `SyncEngine` : un site `locked` (reçu, adopté ou validé) n'est plus envoyé, ses nouvelles positions non plus.
- `SyncEngine` ne lit que les plongées et ignore une plongée dont `client_updated_at` n'a pas bougé : fusions et renommages
  du serveur n'arrivent jamais ; un site fusionné peut réapparaître en double.
- `SyncMapping.siteFields` envoie les **notes personnelles** du site comme `description` publique.
- Un import sans nom de site crée un site nommé d'après les notes, le pays, « Shearwater » ou « Mares »
  (`AppState.siteName`, `ImportedDive.fallbackSiteName`).
- `SiteMatch.kt` : accents d'une courte liste seulement, aucun mot qui distingue (« Panorama Nord » vu comme doublon de
  « Panorama »), nom contenu dans un autre jugé identique.

## 7. Spécification

Les nombres sont des valeurs de départ, réunis dans un seul objet de constantes.

### 7.1 Principes

1. Une position est une **observation** (quand, comment, avec quelle précision), pas un simple champ du site.
2. Seules les observations **de première main** sont envoyées. Une coordonnée reçue ne repart jamais.
3. Ne rien refuser : avertir, et dire d'où vient la donnée.
4. Aucune capture sans un geste de l'utilisateur, aucune position en arrière-plan.
5. Le référentiel appartient au serveur ; carnet, notes et nom personnel appartiennent à l'appli.

### 7.2 Capture

La position porte latitude, longitude, précision, vitesse, instant et décalage UTC, indicateur de position simulée. GPS du
téléphone : précision affichée en direct, attente jusqu'à 30 s pour atteindre 25 m, « Utiliser quand même », pas de dernière
position connue vieille de plus de 60 s. La position du réseau n'est utilisée que dite comme telle. Gérer l'autorisation
approximative d'Android.

### 7.3 Provenance

| `method` | Origine |
|---|---|
| `device_gps` | GPS du téléphone |
| `computer_gps` | relevée par l'ordinateur **pendant** la plongée (seulement si un format le garantit : vérifie-le) |
| `map_pin` | point posé sur la carte |
| `manual` | coordonnées tapées |
| `file_import` | Shearwater Cloud, Divelogs, UDDF |
| `legacy` | donnée d'avant la provenance |
| `geocoder` | recherche par nom de lieu |
| reçue | serveur, fichier de sites, plongée partagée : **jamais envoyée** |

### 7.4 Moment de la plongée (identique au contrat)

Heures locales comparées (instant de capture converti avec le décalage du téléphone). Fin = heure de fin, sinon début +
durée de la courbe, sinon début ; passage de minuit géré. Résultat : `before`, `during`, `after` ou `none`, et l'écart en
minutes. Sans heure de début, ou à plus de 12 h : `none`. Dans la fenêtre : `before` ou `after` avec un écart d'au plus
60 min. `during` n'est pas une position sur place (le GPS ne passe pas sous l'eau) : indice d'une heure décalée. Fonctions
pures, testées, y compris avec la plongée arrivée après la position.

### 7.5 « Marquer ma position »

- Un geste depuis l'accueil, hors réseau ; confirmation avec la précision ; liste des positions en attente, effaçables.
- **Rien n'est envoyé** tant qu'une position n'est pas rattachée à un site.
- À l'import, chaque position est proposée à **une seule plongée**, la plus proche dans le temps et dans la fenêtre ; entre
  deux sites différents, en cas de doute, demander. La position rattachée guide les sites proposés.
- En import automatique : rattacher la position à la plongée seulement sans ambiguïté, **ne jamais choisir un site seul**.
- **Heure décalée** : si les positions ne concordent qu'avec un même décalage (multiple de 15 min, 14 h au plus), ou
  tombent en pleine plongée, proposer de le prendre en compte. Jamais en silence. Corriger les heures des plongées
  elles-mêmes est une question à me poser (clé d'import et détection des doublons).

### 7.6 Choisir ou créer un site

- **Chercher avant de créer** : sites du carnet (recherche tolérante, autres noms compris), proches de la position, puis
  candidats du serveur quand un compte est connecté (`/sites/match`, `/sites?near=`). La création passe par ces
  propositions ; « Panorama Nord » près de « Panorama » propose un secteur.
- « Enregistrer ma position » : décochée, sauf position dans la fenêtre de cette plongée, précise à 100 m au plus, vitesse
  d'au plus 2,5 m/s et non simulée.
- Ajuster sur la carte. Un résultat de recherche par nom est annoncé comme approximatif.
- Changer la position d'un site est une **correction** : la nouvelle observation remplace les précédentes du plongeur.
- Une plongée sans site reste **« à préciser »** : aucun site n'est inventé.

### 7.7 Noms et rapprochement (le contrat et ses cas de test font foi)

Deux clés par nom (alphabet d'origine, translittération latine), tables communes avec le site ; Kotlin commun n'a pas de
normalisation Unicode (`expect/actual` ou tables) ; distance d'édition par point de code. Mots génériques, mots qui
distinguent et noms de remplissage du contrat.

| Distance | Nom très proche (≥ 0,84) | Nom approchant (0,70 à 0,84) | Nom différent |
|---|---|---|---|
| ≤ 200 m | automatique | proposé | « Aussi appelé ainsi ? » |
| 200 m à 1 km | automatique | proposé | distinct |
| 1 à 5 km | proposé | distinct | distinct |
| sans position | proposé | proposé | distinct |

Au-delà de 5 km : distincts ; pays compatibles. Jamais d'automatique entre mots qui distinguent différents, pour un nom
contenu dans un autre, ou avec plusieurs candidats. Dans le carnet personnel, un nom **identique** à un seul de mes sites,
compatible et pas éloigné, reste rattaché d'office. L'écran des doublons ne propose jamais un parent avec son secteur.

### 7.8 Modèle local

- Observations dans leur propre fichier : uuid, site et plongée éventuels, coordonnées, `method`, précision, vitesse,
  simulée, instant et décalage, moment et écart, orthographe employée, observations remplacées, retrait, état d'envoi.
- Site : `notes` (privées) distinctes de `description` (publique, volontaire) ; parent ; nom commun, autres noms, position
  publiée, confiance, révision.
- Position affichée : celle du référentiel si « probable » ou « confirmé », sinon la mienne, sinon celle du référentiel.
- La sauvegarde inclut les observations avec leurs uuid (restaurer puis synchroniser ne crée rien de nouveau). Fichiers de
  sites et plongées partagées : positions **reçues**.

### 7.9 Synchronisation

- Montée : sites, puis observations (`/sync/push`, entité `observations`), puis plongées. Les observations partent même
  pour un site verrouillé ; `locked` ne protège que la fiche descriptive. Les coordonnées ne voyagent plus comme champs de
  la fiche : la proposition d'un nouveau site **embarque ses observations** (mêmes uuid), pour que le serveur la rapproche
  avec une position.
- Descente : `POST /sites/refresh` avec mes sites et leur révision. **Jamais toute la base.**
- Appliquer : fusions (plongées rattachées, sites locaux de même uuid réunis, notes privées conservées, anciens noms
  cherchables), nom commun si « confirmé », parent, confiance ; un site indisponible reste dans le carnet.
- Appliquer un changement de site d'une plongée décidé par le serveur, même sans nouveau `client_updated_at`, si la plongée
  locale n'est pas modifiée.
- Ce qui vient d'être reçu met à jour l'état de synchro : rien n'apparaît « modifié » ni ne repart.
- Les changements de sites figurent dans l'aperçu, cochés. Refuser ou annuler un regroupement (journal local) garde les
  sites séparés, ne le repropose pas, et propose de le signaler.
- « C'est bien ici ? » : une seule fois par site non confirmé où le plongeur a plongé, sans bloquer.

### 7.10 Nettoyage de l'existant (assistant, relançable depuis les réglages)

Export proposé d'abord. Positions à moins de 100 m les unes des autres sur 3 sites de noms différents ou plus : « sans doute
chez vous ou à l'hôtel », à retirer en un geste. Sites de remplissage : plongées repassées « à préciser » (demander si le
site porte des notes ou une position). Doublons selon le §7.7. Ensuite seulement, les anciennes positions des sites **non
reçus du serveur** partent en `legacy`.

### 7.11 Secteurs

Un niveau : liste (secteurs sous leur parent), choix dans la plongée (parent ou secteur), carte, synchro.

## 8. Lots

**Lot 1 : urgences.**
- Précision, heure, vitesse et position simulée dans `LocationResult` ; provenance enregistrée sur la position du site.
- Case décochée par défaut selon le §7.6 (fonctions du §7.4).
- Tant que le serveur n'accepte pas la provenance (lot 5), n'envoyer des coordonnées que de première main et fiables
  (`device_gps` dans la fenêtre, précis et non simulé ; `manual`). Les autres, anciennes comprises, attendent. Ne pas rendre
  tous les sites « modifiés » aux yeux de l'état de synchro.
- Notes privées : plus envoyées ; champ `description` distinct ; une description reçue ne va plus dans les notes ; les notes
  des sites reçus identiques à la description reçue y sont déplacées.
- Plus de site de remplissage : plongée « à préciser » (site 0), enregistrable telle quelle ; vérifier listes, détail,
  fusion, partage, exports, accueil et synchro ; mettre à jour la doc d'import.

**Lot 4 : capture et saisie.** §7.2 à §7.7, observations locales et sauvegarde. Les cas de test du contrat passent.

**Lot 5 : descente et nettoyage.** §7.8 à §7.11.

**Lot 6 : vérification de bout en bout.** `FakeSite` conforme au contrat. Scénarios : restaurer puis synchroniser (aucune
observation nouvelle) ; fusion faite sur le serveur, suivie par l'appli ; plongée « à préciser » aller et retour ; position
marquée à bord puis import le soir ; ordinateur resté à l'heure d'un autre fuseau ; recevoir une plongée partagée (rien
n'est renvoyé comme mien).

## 9. À me soumettre avant de coder le lot concerné

- les écrans nouveaux (marquage, choix du site, aperçu, assistant), en quelques lignes ou une maquette ;
- les valeurs de départ des §7.2, §7.6 et §7.10 ;
- la règle de position affichée (§7.8) et le rattachement d'office du nom identique (§7.7) ;
- une saisie manuelle peut-elle aussi rester sans site ?
- au lot 1 : les anciennes positions ne partiront plus jusqu'au lot 5 ;
- tout ce que la lecture du code contredirait dans ce document.

## 10. Compte rendu attendu à chaque lot

Court, en français : ce qui est fait, ce qui ne l'est pas, ce qui n'est pas vérifié, comment l'essayer, les questions
ouvertes.
