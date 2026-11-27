package com.sensitivemobility.subatlas

/**
 * Cas partagés : rapprocher un nom d'un site.
 * Copie à l'identique de `tests/fixtures/geolocalisation/rapprochement.json` de SubAtlas.com (contrat de géolocalisation 1.5) : ne pas retoucher à la main,
 * recopier le fichier quand la version du contrat change.
 */
internal const val MATCH_CASES_JSON = """
{
  "contract_version": "1.5",
  "description": "Cas partagés site / appli : un nom saisi, des sites candidats (distance à leur zone en mètres, null = pas de position d'un côté ou de l'autre) et la décision attendue pour chacun. Règles : docs/contrat-geolocalisation.md, §6. « visibility » vaut « principal » par défaut.",

  "cases": [
    {
      "id": "tres-proche-150m",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": 150 }],
      "expected": { "a": { "decision": "auto", "reason": "name" } }
    },
    {
      "id": "tres-proche-1000m-borne",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": 1000 }],
      "expected": { "a": { "decision": "auto", "reason": "name" } }
    },
    {
      "id": "tres-proche-1001m",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": 1001 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "tres-proche-5000m-borne",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": 5000 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "tres-proche-5001m",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": 5001 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "tres-proche-sans-position",
      "query": { "name": "Abu Soma Gardens", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "country": "EG", "distance_m": null }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "approchant-150m",
      "query": { "name": "Thistelgorm" },
      "candidates": [{ "id": "a", "names": [{ "name": "Thistlegorm" }], "distance_m": 150 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "approchant-1000m-borne",
      "query": { "name": "Thistelgorm" },
      "candidates": [{ "id": "a", "names": [{ "name": "Thistlegorm" }], "distance_m": 1000 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "approchant-1001m",
      "query": { "name": "Thistelgorm" },
      "candidates": [{ "id": "a", "names": [{ "name": "Thistlegorm" }], "distance_m": 1001 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "approchant-sans-position",
      "query": { "name": "Thistelgorm" },
      "candidates": [{ "id": "a", "names": [{ "name": "Thistlegorm" }], "distance_m": null }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "different-dans-la-zone",
      "query": { "name": "Jardin de corail" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": 0 }],
      "expected": { "a": { "decision": "suggest", "reason": "alias" } }
    },
    {
      "id": "different-200m-borne",
      "query": { "name": "Jardin de corail" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": 200 }],
      "expected": { "a": { "decision": "suggest", "reason": "alias" } }
    },
    {
      "id": "different-201m",
      "query": { "name": "Jardin de corail" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": 201 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "different-sans-position",
      "query": { "name": "Jardin de corail" },
      "candidates": [{ "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": null }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "pays-incompatibles",
      "query": { "name": "Blue Hole", "country": "MT" },
      "candidates": [{ "id": "a", "names": [{ "name": "Blue Hole" }], "country": "EG", "distance_m": 0 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "pays-absent-d-un-cote",
      "query": { "name": "Blue Hole" },
      "candidates": [{ "id": "a", "names": [{ "name": "Blue Hole" }], "country": "EG", "distance_m": 100 }],
      "expected": { "a": { "decision": "auto", "reason": "name" } }
    },
    {
      "id": "homonyme-sans-position-ni-pays",
      "query": { "name": "Blue Hole" },
      "candidates": [{ "id": "a", "names": [{ "name": "Blue Hole" }], "country": "BZ", "distance_m": null }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "nom-contenu-proche",
      "query": { "name": "Ras Mohammed Shark Reef", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Ras Mohammed" }], "country": "EG", "distance_m": 100 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "nom-contenu-loin",
      "query": { "name": "Ras Mohammed Shark Reef", "country": "EG" },
      "candidates": [{ "id": "a", "names": [{ "name": "Ras Mohammed" }], "country": "EG", "distance_m": 3000 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "secteurs-voisins",
      "query": { "name": "Panorama Nord" },
      "candidates": [{ "id": "sud", "names": [{ "name": "Panorama Sud" }], "has_parent": true, "distance_m": 50 }],
      "expected": { "sud": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "secteur-d-un-parent",
      "query": { "name": "Panorama Nord" },
      "candidates": [
        { "id": "parent", "names": [{ "name": "Panorama" }], "distance_m": 150 },
        { "id": "sud", "names": [{ "name": "Panorama Sud" }], "has_parent": true, "distance_m": 120 }
      ],
      "expected": {
        "parent": { "decision": "suggest", "reason": "sector" },
        "sud": { "decision": "distinct", "reason": null }
      }
    },
    {
      "id": "secteur-sans-position",
      "query": { "name": "Panorama Nord" },
      "candidates": [{ "id": "parent", "names": [{ "name": "Panorama" }], "distance_m": null }],
      "expected": { "parent": { "decision": "suggest", "reason": "sector" } }
    },
    {
      "id": "secteur-trop-loin",
      "query": { "name": "Panorama Nord" },
      "candidates": [{ "id": "parent", "names": [{ "name": "Panorama" }], "distance_m": 6000 }],
      "expected": { "parent": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "secteur-d-un-secteur-impossible",
      "query": { "name": "Panorama Nord" },
      "candidates": [{ "id": "s", "names": [{ "name": "Panorama" }], "has_parent": true, "distance_m": 100 }],
      "expected": { "s": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "parent-saisi-secteur-existant",
      "query": { "name": "Panorama" },
      "candidates": [{ "id": "nord", "names": [{ "name": "Panorama Nord" }], "distance_m": 100 }],
      "expected": { "nord": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "panorama-autre-nom-affiche",
      "query": { "name": "Panorama reef" },
      "candidates": [{ "id": "a", "names": [{ "name": "Panorama" }, { "name": "Panorama Reef", "visibility": "shown" }], "distance_m": 800 }],
      "expected": { "a": { "decision": "auto", "reason": "name" } }
    },
    {
      "id": "autre-nom-recherche-seule",
      "query": { "name": "Panorama reef" },
      "candidates": [{ "id": "a", "names": [{ "name": "Jardin" }, { "name": "Panorama Reef", "visibility": "search" }], "distance_m": 100 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "nom-masque-ignore",
      "query": { "name": "Panorama reef" },
      "candidates": [{ "id": "a", "names": [{ "name": "Jardin" }, { "name": "Panorama Reef", "visibility": "hidden" }], "distance_m": 600 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "deux-candidats-surs",
      "query": { "name": "Abu Soma Gardens" },
      "candidates": [
        { "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": 100 },
        { "id": "b", "names": [{ "name": "Abu Soma Gardens" }], "distance_m": 700 }
      ],
      "expected": {
        "a": { "decision": "suggest", "reason": "name" },
        "b": { "decision": "suggest", "reason": "name" }
      }
    },
    {
      "id": "un-sur-un-voisin-different",
      "query": { "name": "Abu Soma Gardens" },
      "candidates": [
        { "id": "a", "names": [{ "name": "Abu Soma Garden" }], "distance_m": 100 },
        { "id": "b", "names": [{ "name": "Tobia Arba" }], "distance_m": 150 }
      ],
      "expected": {
        "a": { "decision": "auto", "reason": "name" },
        "b": { "decision": "suggest", "reason": "alias" }
      }
    },
    {
      "id": "nom-generique-jamais-automatique",
      "query": { "name": "House Reef" },
      "candidates": [{ "id": "a", "names": [{ "name": "House Reef" }], "distance_m": 50 }],
      "expected": { "a": { "decision": "suggest", "reason": "name" } }
    },
    {
      "id": "nom-de-remplissage",
      "query": { "name": "Shearwater" },
      "candidates": [{ "id": "a", "names": [{ "name": "Shearwater" }], "distance_m": 0 }],
      "expected": { "a": { "decision": "distinct", "reason": null } }
    },
    {
      "id": "alphabets-cle-latine",
      "query": { "name": "Ναυάγιο Βράχου" },
      "candidates": [{ "id": "a", "names": [{ "name": "Navagio Vrachou" }], "distance_m": 300 }],
      "expected": { "a": { "decision": "auto", "reason": "name" } }
    }
  ]
}
"""
