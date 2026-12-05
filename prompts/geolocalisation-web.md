# Mission : géolocalisation des sites de plongée, côté site web (SubAtlas.com)

Tu es expert en données locales et partagées, en synchronisation, et en consolidation des données d'un utilisateur avec celles
de dizaines de milliers d'autres, en particulier géographiques. Tu travailles dans `E:\Dev\web\subatlasdotcom`.

## 1. Le besoin

SubAtlas suit des plongées. L'appli mobile (`E:\Dev\Android\subatlas`) importe une plongée d'un ordinateur en Bluetooth ;
le plongeur la rattache à un site qu'il nomme (fautes de frappe, nom mal compris, autre langue, autre alphabet) et peut
localiser avec le GPS du téléphone, parfois loin du site, par erreur ou par malveillance. Le site web reçoit les données de
tous : il doit en tirer un référentiel de sites unique, fiable et rapide, avec un minimum de modération, et le redescendre
vers l'appli.

Exigences fermes :

- un site n'existe qu'une fois, par son nom (variantes comprises) comme par sa position ;
- un site est une aire, pas un point ; des milliers de coordonnées brutes se consolident ;
- hiérarchie sur un seul niveau : « Panorama » (autre nom « Panorama reef ») réunit « Panorama Nord » et « Panorama Sud » ;
- l'appli garde sa base de sites personnels ; la synchro enrichit le site web et, quand les données sont solides, nettoie
  et consolide les sites de l'appli.

## 2. À lire avant de proposer quoi que ce soit

`CLAUDE.md`, `docs/conception-sites.md`, `docs/decisions.md` (147 à 163, 195, 196), `docs/endpoints.md`, `docs/rgpd.md`,
`config/sites.php`, `app/Domain/Sites`, `app/Domain/Sync`, `SiteController`, `SiteResource`, `DiveApiMapper`,
`Livewire/Admin/Sites`, `Livewire/Logbook/DiveForm`. Dans l'appli, en lecture seule (sous
`shared/src/commonMain/kotlin/com/sensitivemobility/subatlas/`) : `Models.kt`, `SiteMatch.kt`, `SyncEngine.kt`,
`SyncMapping.kt`, `AppState.kt`.

## 3. Règles de travail

- Celles de `CLAUDE.md` : appli en lecture seule, contraintes de l'hébergement mutualisé (PHP 8.3, MariaDB, cron seul),
  textes dans `lang/{fr,en}`, Policies, `.\dev.ps1 check` avant de rendre la main, jamais d'hypothèse silencieuse, et à
  chaque étape ce qui est fait, ce qui ne l'est pas, ce qui n'est pas vérifié.
- Commit seulement si je le demande ; en français, sans mention de Claude.
- **Jamais de `.\dev.ps1 fresh`, `migrate:fresh` ni `down -v` sans mon accord** : la base de développement contient des
  comptes et des imports à garder. Tout essai destructif se fait sur `subatlas_test`.
- **Lot 0, puis arrêt** : aucune fonctionnalité avant que j'aie validé la conception. Ensuite un lot à la fois, validé avant
  le suivant.
- Le site n'est pas déployé : le contrat d'API peut évoluer. La version actuelle de l'appli doit toutefois continuer à
  synchroniser (ajouts, ou changements tolérants) jusqu'à ce que la nouvelle soit installée.

## 4. Décisions déjà validées (ne pas les rouvrir)

1. Le refus d'un point à plus de 3 km (décision 163) est remplacé : la position est **conservée**, le membre est **averti**,
   et elle reste **sans effet tant qu'un autre membre ne la confirme pas**.
2. **L'historique** des positions d'un membre est conservé (remplace le « point unique qu'on écrase » de la 162), avec
   toujours **un seul vote** par membre et par site. La plongée ne porte toujours aucune position publique.
3. Un site est **validé automatiquement à 3 membres indépendants concordants**.
4. L'appli n'adopte le **nom commun** que pour un site « confirmé » ; sinon elle garde celui du membre. L'orthographe du
   membre reste cherchable dans tous les cas.
5. **« Au moment de la plongée »** = au plus 1 h avant le début ou 1 h après la fin (deux paramètres distincts) : plein poids
   jusqu'à 30 min, réduit de 30 à 60 min, au-delà la position est conservée mais comptée hors plongée. Un bateau en route
   (vitesse GPS) fait chuter le poids. L'appli envoie **l'écart en minutes**, jamais un simple oui/non. Ces durées sont en
   configuration, sans réglage visible par l'utilisateur.

## 5. Constats à corriger

Tirés de la lecture du code le 27/11/2026, **sans exécution** : reproduis chacun par un test avant de le corriger.

- `SitePoints::record` refuse au-delà de 3 km de la coordonnée du premier venu : un créateur mal placé fait rejeter, et
  perdre, les bonnes positions. Par la synchro, sur un site validé, rien n'arrive aux modérateurs.
- `SiteZoneCalculator` : moyenne, ancre du créateur comptée comme un vote, aucun rejet sous 3 points (deux points : le
  milieu) ; l'enveloppe suit chaque aberrant conservé.
- Un point n'a ni précision, ni heure, ni méthode. Une coordonnée renvoyée par un client (centre reçu, point d'un autre
  arrivé par fichier ou partage) compte comme une observation indépendante.
- `SiteMatcher::candidates` : `LIKE '%xxx%'` sur 3 lettres puis `limit(400)` sans tri : à grande échelle le bon site sort du lot.
- `DuplicateSiteFinder` : tous les sites en mémoire, comparaison par paires.
- Un nom contenu dans un autre vaut 0,88, donc « sûr » (« Ras Mohammed » absorbe « Ras Mohammed Shark Reef ») ; sans
  coordonnées ni pays, un homonyme quelconque est rattaché ; `Str::ascii` ne normalise pas comme l'appli, qui garde tous les
  alphabets.
- `MergeSites` est irréversible et supprime le point d'un membre présent sur les deux fiches.
- Un site refusé n'est plus utilisable par son auteur : ses nouvelles plongées sur ce site sont rejetées (`invalid_reference`).
- `SyncPusher::site` enregistre le point puis répond « forbidden » sur un site validé : réponse trompeuse.
- `Site::markZoneDirty` passe par `update()`, qui change `updated_at` : le flux renvoie ces sites à tout le monde.

## 6. Spécification cible

Les nombres sont des **valeurs de départ**, toutes dans `config/sites.php`, à régler au lot 6.

### 6.1 Principes

1. Une position est une **observation** (qui, quand, comment, avec quelle précision). La position d'un site **se calcule**.
2. Seule une observation **de première main** compte. Une coordonnée reçue ne redevient jamais une preuve.
3. **Ne rien refuser, pondérer** : une donnée fausse perd le vote sans modérateur.
4. Le référentiel appartient au serveur, le carnet à l'appli ; les observations ne font que s'ajouter : aucun conflit de
   synchro sur la géolocalisation.
5. Toute consolidation est **réversible**.

### 6.2 Observations (table `site_observations`, remplace `site_points`)

`uuid` (fourni par le client), `site_id`, `origin_site_id` (pour défaire une fusion), `user_id` (nullable), `latitude`,
`longitude` (6 décimales), `method`, `accuracy_m`, `speed_mps`, `mock`, `captured_at` (avec décalage UTC),
`dive_timing` (`before`, `during`, `after`, `none`), `dive_gap_min`, `site_name` (orthographe du membre), `retracted_at`.

- `method` : `device_gps` (téléphone ou navigateur), `computer_gps` (relevée par l'ordinateur pendant la plongée),
  `map_pin`, `manual`, `file_import`, `legacy`, `geocoder` (recherche par nom de lieu). Une position reçue d'un autre
  membre n'est pas une observation.
- Coordonnées et heure de capture sont immuables. Leur auteur peut compléter le contexte de plongée (la plongée arrive
  souvent après la position), changer le site de rattachement, ou **retirer** une observation. Une correction explicite
  (« je me suis trompé ») retire les précédentes : sinon la meilleure note garderait la mauvaise position.
- Aucune ligne n'est détruite par un calcul ou une fusion.
- Le formulaire web relève précision et vitesse quand le navigateur les donne, et calcule le moment d'après la plongée saisie.

### 6.3 Poids (recalculé depuis les faits bruts, jamais figé)

`poids = méthode × précision × moment × vitesse × membre`

| Facteur | Valeurs de départ |
|---|---|
| Méthode | `device_gps` 1 ; `computer_gps` 0,9 ; `map_pin` 0,6 ; `manual` 0,4 ; `file_import` 0,25 ; `legacy` 0,25 ; `geocoder` 0,1 |
| Précision (`device_gps`) | ≤ 25 m : 1 ; ≤ 100 m : 0,7 ; ≤ 500 m : 0,3 ; au-delà : 0,1 ; inconnue : 0,5 |
| Moment (`device_gps`) | écart ≤ 30 min : 1 ; ≤ 60 min : 0,6 ; au-delà, `none` ou `during` : 0,3 |
| Vitesse | plus de 2,5 m/s : 0,3 ; sinon ou inconnue : 1 |
| Position simulée | 0 (conservée) |
| Membre | compte de moins de 7 jours ou de moins de 3 plongées : 0,8 ; sinon 1 ; puis fiabilité de 0,5 à 1,2 selon la part de ses observations passées dans les groupes gagnants (à partir de 5 sites, calculée sur le résultat précédent) |

- `during` : le GPS ne passe pas sous l'eau, c'est l'indice d'une heure d'ordinateur décalée.
- **Écho** (poids 0, marqué) : hors `device_gps` et `computer_gps`, coordonnées identiques à 6 décimales à une observation
  antérieure d'un autre membre ou à la position publiée au moment de la réception.
- Déplacement impossible (deux `device_gps` d'un membre impliquant plus de 1000 km/h) : la seconde pèse 0 et est signalée.

### 6.4 Position, zone, confiance

1. **Un vote par membre** : son observation non retirée la plus lourde, la plus récente à égalité.
2. **Groupes** : de proche en proche à 300 m, diamètre plafonné à 2 km (réglable par type de site), ordre déterministe
   (poids puis uuid). Le plafond empêche de « promener » un site point par point.
3. **Groupe en place** : celui de la position publiée. Sans lui (plus aucun votant), le plus lourd gagne.

| Challenger | Groupe en place « à confirmer » (1 membre) | Groupe en place établi (2 membres ou plus) |
|---|---|---|
| à 3 km ou moins | poids strictement supérieur | poids ≥ 1,5 fois et au moins 2 membres |
| à plus de 3 km | au moins 2 membres et poids supérieur | au moins 2 membres et poids ≥ 1,5 fois |

   Un verrou de modérateur bloque tout.
4. **Position** = médiane géométrique pondérée du groupe gagnant (projection locale, ligne de changement de date ; cas à un
   et deux points traités). Elle n'est republiée que si elle bouge de plus de 10 m.
5. **Zone** = contour lissé existant (`ZoneGeometry`) sur le seul groupe gagnant ; la règle des cellules montrées à partir
   de 2 membres reste. La zone d'un parent réunit celles de ses secteurs.
6. **Confiance** : `à confirmer` (1 membre), `probable` (2), `confirmé` (3 membres **et** poids cumulé ≥ 1,5, ou
   modérateur). Statut (validé, en attente…) et confiance sont deux notions distinctes.
7. Second groupe fort (2 membres et 30 % du poids) : signalé, avec proposition d'homonyme à scinder ou de secteur.
8. Le recalcul est déterministe à observations et groupe en place identiques ; `--all` ne réinitialise pas les groupes en place.

« Membre indépendant » : e-mail vérifié, compte d'au moins 7 jours, observation qui n'est pas un écho.

### 6.5 Noms (`site_names`, remplace `site_aliases`)

- Chaque nom : texte brut, deux clés, langue ou alphabet, nombre de membres distincts qui l'emploient, état (principal,
  affiché, recherche seule, masqué).
- **Principal** = le plus employé par des membres distincts (pondéré), avec une marge avant d'en changer ; figeable par un
  modérateur (les noms posés par un modérateur ou les données de départ le sont). Les autres servent à la recherche et ne
  s'affichent qu'à partir de 2 membres (fautes isolées et abus restent invisibles).
- **Normalisation, identique à l'appli, par des tables du contrat** (ni `Str::ascii` ni bibliothèque propre à une
  plateforme) : forme Unicode NFKC, minuscules ; diacritiques retirés seulement en latin, grec, cyrillique et arabe (avec
  les variantes arabes d'alef, ta marbuta et ya) ; ailleurs les signes combinants sont **conservés** (thaï, devanagari,
  japonais) ; œ, æ, ß, ø, ł, đ développés ; ponctuation → espace. `clé native` (alphabet d'origine) et `clé latine`
  (translittération latin, grec, cyrillique, arabe ; vide ailleurs). Vérifie la disponibilité d'`intl` ou d'un polyfill.
- Distance d'édition **par caractère Unicode**, pas par octet (`levenshtein()` de PHP compte des octets).
- Mots génériques et mots qui distinguent (nord/sud, haut/bas, numéros, lettres finales…) en plusieurs langues.
- **Noms de remplissage** (liste du contrat, nom entier seulement : vide, marque ou modèle d'ordinateur, pays seul,
  « site », « plongée », « dive 12 », chiffres) : jamais un nom partagé, jamais de rapprochement entre membres ni de
  validation automatique ; la plongée n'est pas bloquée.

### 6.6 Rattacher un nom à un site existant (pays compatibles ; distance à la zone du site, 0 à l'intérieur)

| Distance | Nom très proche (≥ 0,84) | Nom approchant (0,70 à 0,84) | Nom différent |
|---|---|---|---|
| ≤ 200 m | automatique | proposé | « Aussi appelé ainsi ? » |
| 200 m à 1 km | automatique | proposé | distinct |
| 1 à 5 km | proposé | distinct | distinct |
| sans position | proposé | proposé | distinct |

Au-delà de 5 km : distincts. **Jamais d'automatique** : mots qui distinguent différents (proposer un secteur), nom contenu
dans un autre, plusieurs candidats, nom fait de mots génériques. Un import en tâche de fond ne peut pas demander : il crée
un site en attente et enregistre le candidat.

### 6.7 Validation, fusion, modération

- Les propositions en attente restent invisibles aux autres : la validation automatique doit donc **regrouper côté serveur
  les propositions concordantes de membres différents**, puis, au troisième membre indépendant et sans doublon ouvert, les
  fusionner et valider.
- **Fusion automatique de deux fiches existantes**, plus stricte que le rattachement du §6.6 : clé identique (nom
  principal, ou autre nom employé par au moins 2 membres), zones à 200 m au plus, pas de mot qui distingue, paire non
  déclarée distincte, pays compatibles. Le reste va dans `site_duplicate_candidates`. La règle 195 (même nom, mêmes
  coordonnées) reste.
- **Réversible** : journal des fusions (fiches, auteur ou automatique, plongées et observations déplacées, noms ajoutés),
  action « défaire » ; action « scinder » (un groupe de positions devient un autre site).
- Un site refusé devient **privé à son auteur** et reste utilisable par lui.
- **« C'est bien ici ? »** : confirmation en un geste par un membre qui a plongé sur un site non confirmé (vote de poids
  0,5 × membre sur le groupe en place, table à part, jamais une observation) ; « non » invite à pointer le bon endroit.
- Signalements sur un site (position, nom, doublon), avec le système existant.
- Garde-fous : au-delà d'un quota quotidien de créations, les sites sont acceptés mais ne comptent pas pour la validation
  (la première synchro d'un gros carnet doit passer).
- File du modérateur : conflits, doublons douteux, zones étendues, signalements, triés par nombre de plongées touchées.

### 6.8 Échelle

- Candidats par **table de trigrammes** sur les clés (MariaDB n'a pas d'analyseur n-grammes intégré) et **grille
  géographique indexée** (ou index spatial, à mesurer) ; classement avant toute limite.
- Doublons recherchés **à la modification d'un site** parmi ses voisins et ses noms proches, jamais toutes les paires.
- Recalcul par la tâche planifiée, borné en durée.
- `revision` : entier croissant, changé seulement quand une donnée publique change (nom, noms affichés, position, zone,
  confiance, statut, parent, fusion). Marquer un site à recalculer ne le change pas.
- Objectifs avec 50 000 sites, 200 000 noms et 500 000 observations : un rapprochement en moins de 200 ms, un site à
  5 000 observations recalculé en moins d'une seconde.

### 6.9 API (proposition : fige-la dans le contrat)

- `/sync/push` : nouvelle entité `observations` (ordre : équipement, sites, observations, plongées), idempotente par `uuid`,
  acceptée **sur tout site**, même validé ; `delete` = retrait ; réponse avec le site réel (après fusion) et un
  avertissement `far_from_site` avec la distance.
- `POST /sites/refresh` : `{ sites: [{ uuid, revision }] }` (500 au plus) → les seuls changés, avec `status`,
  `merged_into_uuid` (et la fiche cible), `parent_uuid`, `name`, `names`, `center`, `zone`, `confidence`, `revision`.
- `POST /sites/match` (existe, inutilisé par l'appli) : ajoute la décision (`auto`, `suggest`, `distinct`), la distance à la
  zone, le parent et la confiance.
- Proposition de site : `parent_uuid` accepté (secteur) ; elle **embarque ses observations** (mêmes champs et mêmes uuid),
  sinon le rapprochement à la création se ferait sans position. `description` est publique et seulement volontaire.
- Confirmation « C'est bien ici ? » et signalement.
- `Site` gagne `confidence`, `revision`, `names`. `latitude/longitude` gardent leur sens actuel (décision 160) et `center`
  reste la position publiée : la nouvelle appli lira `center`.
- Pour l'appli actuelle : coordonnées envoyées avec un site = observation `legacy`, soumise à la règle d'écho.

### 6.10 Vie privée

Observations privées (jamais montrées à d'autres), présentes dans l'export RGPD. À la suppression d'un compte, ne garder
par site que **l'observation qui votait**, anonyme, et effacer les autres (sinon un historique anonyme compterait pour
plusieurs votants). Mettre à jour `docs/rgpd.md` et la politique de confidentialité.

## 7. Lots

**Lot 0 : conception et contrat (puis arrêt).**
`docs/contrat-geolocalisation.md`, versionné, qui fera foi pour les deux applications : modèle de données (diagramme),
migration de l'existant, API avec exemples JSON, règles des §6.3 à §6.6. Cas de test partagés dans
`tests/fixtures/geolocalisation/` : `noms.json` (clés, classe de ressemblance, mots qui distinguent, remplissage),
`rapprochement.json` (noms, distance, pays → décision), `moment.json` (heures de plongée et de capture → `dive_timing`,
`dive_gap_min`). Calcul du moment : heures locales comparées ; fin = heure de fin, sinon début + durée de la courbe, sinon
début ; passage de minuit géré ; sans heure de début ou à plus de 12 h : `none`.

**Lot 1 : urgences.**
Plus de refus à 3 km : le point est gardé, marqué, exclu du calcul actuel, et le membre averti (formulaire, API) ;
écho écarté ; noms de remplissage tenus à l'écart ; liste, pour moi, des descriptions de sites venues de l'appli qui
ressemblent à des notes personnelles (elle les envoyait comme description publique), sans rien modifier.

**Lot 2 : observations et consolidation.**
Migration sans perte, poids, groupes, position, zone, confiance, noms, normalisation, rapprochement, trigrammes, grille.
Acceptation : les cas de test passent, plus ces scénarios : créateur à 30 km puis 2 plongeurs sur place (le site se
corrige seul) ; un malveillant à 40 km d'un site établi (aucun effet) ; membre qui corrige sa position ; écho après
restauration d'une sauvegarde ; Panorama / Panorama Nord / Panorama Sud ; noms grecs, cyrilliques, arabes, japonais.

**Lot 3 : API, automatismes, écrans.**
API du §6.9, validation et fusion automatiques réversibles, scission, sites refusés privés, « C'est bien ici ? »,
signalements, badges de confiance, file du modérateur. Documentation, RGPD, tests d'accès, `a11y-test`. Dis-moi
explicitement quand l'API est prête pour le lot 5 de l'appli.

**Lot 6 : simulation.**
Commande de développement reproductible (graine), **sur la base de test** : des milliers de membres, du bruit GPS, des
positions prises à la maison, des malveillants, des fautes et des alphabets variés, des secteurs. Cibles de départ : 95 %
des sites à 3 membres honnêtes placés à moins de 200 m ; aucune fusion automatique entre sites distincts ; moins de 2 % des
sites en file de modération ; objectifs du §6.8. Donne-moi les mesures avant de changer un réglage.

Chaque lot met à jour `docs/decisions.md` (à partir de la 197), `docs/jalons.md` (jalon 8), `README.md` et l'état
d'avancement de `CLAUDE.md`.

## 8. À me soumettre au lot 0

Ces points précisent le plan validé sans avoir été confirmés un par un : propose, explique en une ligne, attends ma réponse.

- toutes les valeurs de départ des §6.3, §6.4 et §6.7 ;
- la fusion automatique de deux fiches (200 m, clé identique), plus stricte que le rattachement (automatique jusqu'à 1 km) ;
- le retrait d'observation et la correction explicite ;
- la règle de conservation à la suppression d'un compte ;
- la position imprécise (aujourd'hui refusée au-delà de 150 m par le formulaire) : conservée avec avertissement ?
- le sort des ancres actuelles et des sites de démonstration à la migration ;
- tout ce que la lecture du code contredirait dans ce document.

## 9. Compte rendu attendu à chaque lot

Court, en français : ce qui est fait, ce qui ne l'est pas, ce qui n'est pas vérifié, comment l'essayer, et les questions
ouvertes.
