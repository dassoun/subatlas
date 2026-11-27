package com.sensitivemobility.subatlas

/**
 * Cas partagés : clés, séparation, ressemblance, noms génériques et de remplissage.
 * Copie à l'identique de `tests/fixtures/geolocalisation/noms.json` de SubAtlas.com (contrat de géolocalisation 1.6) : ne pas retoucher à la main,
 * recopier le fichier quand la version du contrat change.
 */
internal const val NAME_CASES_JSON = """
{
  "contract_version": "1.6",
  "description": "Cas partagés site / appli : clés, séparation des mots qui distinguent, ressemblance, noms génériques et de remplissage. Règles : docs/contrat-geolocalisation.md, §5.",

  "keys": [
    { "input": "Abu-Soma  GARDEN", "native": "abu soma garden", "latin": "abu soma garden" },
    { "input": "Œil d’Œdipe", "native": "oeil d oedipe", "latin": "oeil d oedipe" },
    { "input": "Épave du Donator", "native": "epave du donator", "latin": "epave du donator" },
    { "input": "Straße / Øresund Łódź", "native": "strasse oresund lodz", "latin": "strasse oresund lodz" },
    { "input": "İskele Kırmızı", "native": "iskele kirmizi", "latin": "iskele kirmizi" },
    { "input": "Ｂｌｕｅ　Ｈｏｌｅ", "native": "blue hole", "latin": "blue hole" },
    { "input": "Reef Ⅱ", "native": "reef ii", "latin": "reef ii" },
    { "input": "SS Thistlegorm (épave)", "native": "ss thistlegorm epave", "latin": "ss thistlegorm epave" },
    { "input": "Site ٣", "native": "site 3", "latin": "site 3" },
    { "input": "  … — !  ", "native": "", "latin": "" },

    { "input": "Γαλάζια Σπηλιά", "native": "γαλαζια σπηλια", "latin": "galazia spilia" },
    { "input": "ΝΑΥΆΓΙΟ", "native": "ναυαγιο", "latin": "navagio" },
    { "input": "ΟΔΟΣ", "native": "οδοσ", "latin": "odos" },
    { "input": "Μπλε Λιμάνι", "native": "μπλε λιμανι", "latin": "ble limani" },

    { "input": "Голубая дыра", "native": "голубая дыра", "latin": "golubaya dyra" },
    { "input": "Чёрный камень", "native": "черныи камень", "latin": "chernyi kamen" },

    { "input": "رأسُ محمّد", "native": "راس محمد", "latin": "ras mhmd" },
    { "input": "شعاب أم قمر", "native": "شعاب ام قمر", "latin": "shab am qmr" },
    { "input": "الغردقة", "native": "الغردقه", "latin": "alghrdqh" },

    { "input": "ﾌﾞﾙｰﾎｰﾙ", "native": "ブルーホール", "latin": "" },
    { "input": "がけ", "native": "がけ", "latin": "" },
    { "input": "青の洞窟", "native": "青の洞窟", "latin": "" },
    { "input": "蓝洞", "native": "蓝洞", "latin": "" },
    { "input": "หินแดง", "native": "หินแดง", "latin": "" },
    { "input": "नीला छेद", "native": "नीला छेद", "latin": "" },
    { "input": "Blue Hole ブルーホール", "native": "blue hole ブルーホール", "latin": "" }
  ],

  "split": [
    { "input": "Panorama Nord", "base": ["panorama"], "distinguishing": ["north"] },
    { "input": "Panorama North", "base": ["panorama"], "distinguishing": ["north"] },
    { "input": "Nord", "base": ["nord"], "distinguishing": [] },
    { "input": "Shark Reef 2", "base": ["shark", "reef"], "distinguishing": ["n:2"] },
    { "input": "Shark Reef II", "base": ["shark", "reef"], "distinguishing": ["n:2"] },
    { "input": "Shark Reef 02", "base": ["shark", "reef"], "distinguishing": ["n:2"] },
    { "input": "Site A", "base": ["site"], "distinguishing": ["l:a"] },
    { "input": "Pointe a Pitre", "base": ["pointe", "a", "pitre"], "distinguishing": [] },
    { "input": "Villefranche sur Mer", "base": ["villefranche", "sur", "mer"], "distinguishing": [] },
    { "input": "Punta Sur", "base": ["punta"], "distinguishing": ["south"] },
    { "input": "Grand Tombant Nord", "base": ["tombant"], "distinguishing": ["big", "north"] },
    { "input": "Πανόραμα Βόρεια", "base": ["πανοραμα"], "distinguishing": ["north"] },
    { "input": "رأس محمد الشمالي", "base": ["راس", "محمد"], "distinguishing": ["north"] }
  ],

  "similarity": [
    { "a": "Abu Soma Garden", "b": "abu-soma garden", "class": "identical", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Abu Soma Garden", "b": "Abu Soma Gardens", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Abu Soma Garden", "b": "Abusoma Garden", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Abu Dabbab", "b": "Abu Dabab", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Thistlegorm", "b": "Thistlegom", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Thistlegorm", "b": "Thistelgorm", "class": "close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Blue Hole", "b": "Bleu Hole", "class": "close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Abu Soma Garden", "b": "Abu Soma", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Ras Mohammed", "b": "Ras Mohammed Shark Reef", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Panorama", "b": "Panorama Reef", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Sormiou", "b": "Calanque de Sormiou", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Elphinstone", "b": "Elphinstone Reef", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Panorama Reef Nord", "b": "Panorama Nord", "class": "close", "contained": true, "distinguishing_differ": false, "parent": null },
    { "a": "Plage", "b": "Plage de Sormiou", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Abu Soma Garden", "b": "Giftun", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null },

    { "a": "Panorama Nord", "b": "Panorama Sud", "class": "different", "contained": false, "distinguishing_differ": true, "parent": null },
    { "a": "Panorama", "b": "Panorama Nord", "class": "different", "contained": false, "distinguishing_differ": true, "parent": "a" },
    { "a": "Panorama Sud", "b": "Panorama", "class": "different", "contained": false, "distinguishing_differ": true, "parent": "b" },
    { "a": "Panorama Nord", "b": "Panorama North", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Panorama Sud", "b": "Panorama South", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Shark Reef 1", "b": "Shark Reef 2", "class": "different", "contained": false, "distinguishing_differ": true, "parent": null },
    { "a": "Shark Reef 2", "b": "Shark Reef II", "class": "very_close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Site A", "b": "Site B", "class": "different", "contained": false, "distinguishing_differ": true, "parent": null },

    { "a": "Ναυάγιο", "b": "Navagio", "class": "identical", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Тарханкут", "b": "Tarkhankut", "class": "identical", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "Голубая дыра", "b": "Golubaya Dyra", "class": "identical", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "راس ام سيد", "b": "Ras Um Sid", "class": "close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "راس محمد", "b": "Ras Mohammed", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "ブルーホール", "b": "ﾌﾞﾙｰﾎｰﾙ", "class": "identical", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "ブルーホール", "b": "Blue Hole", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "青の洞窟", "b": "青の洞門", "class": "close", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "がけ", "b": "かけ", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null },
    { "a": "หินแดง", "b": "หินดำ", "class": "different", "contained": false, "distinguishing_differ": false, "parent": null }
  ],

  "generic_only": [
    { "input": "La Plage", "generic_only": true },
    { "input": "Pointe Nord", "generic_only": true },
    { "input": "Le Tombant", "generic_only": true },
    { "input": "House Reef", "generic_only": true },
    { "input": "Ναυάγιο", "generic_only": true },
    { "input": "Blue Hole", "generic_only": false },
    { "input": "Plage de Sormiou", "generic_only": false },
    { "input": "Ras Mohammed", "generic_only": false }
  ],

  "filler": [
    { "input": "", "filler": true },
    { "input": "---", "filler": true },
    { "input": "Shearwater", "filler": true },
    { "input": "Mares", "filler": true },
    { "input": "Suunto D5", "filler": true },
    { "input": "Shearwater Perdix 2", "filler": true },
    { "input": "Garmin Descent Mk2i", "filler": true },
    { "input": "site", "filler": true },
    { "input": "Plongée 12", "filler": true },
    { "input": "Plongée n°5", "filler": true },
    { "input": "Dive #3", "filler": true },
    { "input": "Dive site 4", "filler": true },
    { "input": "12", "filler": true },
    { "input": "2024-07-14", "filler": true },
    { "input": "Inconnu", "filler": true },
    { "input": "France", "filler": true },
    { "input": "Égypte", "filler": true },
    { "input": "Egypt", "filler": true },
    { "input": "Blue Hole", "filler": false },
    { "input": "Nemo 33", "filler": false },
    { "input": "Mares Reef", "filler": false },
    { "input": "Dive Rite Reef", "filler": false },
    { "input": "Site Paulo", "filler": false },
    { "input": "Egypt Wall", "filler": false },
    { "input": "Dos Ojos", "filler": false },
    { "input": "ブルーホール", "filler": false }
  ]
}
"""
