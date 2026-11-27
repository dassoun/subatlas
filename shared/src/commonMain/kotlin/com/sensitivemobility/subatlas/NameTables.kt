package com.sensitivemobility.subatlas

/**
 * Tables de normalisation et de vocabulaire des noms de sites.
 * Copie à l'identique de `resources/geolocalisation/tables.json` de SubAtlas.com (contrat de géolocalisation 1.5) : ne pas retoucher à la main,
 * recopier le fichier quand la version du contrat change.
 */
internal const val NAME_TABLES_JSON = """
{
  "contract_version": "1.5",
  "description": "Tables de normalisation et de vocabulaire des noms de sites, communes à SubAtlas.com et à l'appli. Algorithme : docs/contrat-geolocalisation.md, §5. Toute modification change la version du contrat.",

  "mark_removal_ranges": {
    "latin": [["0041", "024F"], ["1E00", "1EFF"], ["2C60", "2C7F"], ["A720", "A7FF"]],
    "greek": [["0370", "03FF"], ["1F00", "1FFF"]],
    "cyrillic": [["0400", "052F"], ["2DE0", "2DFF"], ["A640", "A69F"]],
    "arabic": [["0600", "06FF"], ["0750", "077F"], ["08A0", "08FF"], ["FB50", "FDFF"], ["FE70", "FEFF"]]
  },

  "folds": {
    "œ": "oe", "æ": "ae", "ß": "ss", "ø": "o", "ł": "l", "đ": "d", "ð": "d", "þ": "th", "ħ": "h", "ŧ": "t", "ı": "i", "ŋ": "ng",
    "ς": "σ",
    "ة": "ه", "ى": "ي", "ی": "ي", "ٱ": "ا", "ک": "ك", "ـ": ""
  },

  "transliteration": {
    "greek": {
      "any": { "ου": "ou", "αυ": "av", "ευ": "ev", "γγ": "ng" },
      "word_start": { "μπ": "b", "ντ": "d", "γκ": "g" },
      "letters": {
        "α": "a", "β": "v", "γ": "g", "δ": "d", "ε": "e", "ζ": "z", "η": "i", "θ": "th", "ι": "i", "κ": "k", "λ": "l", "μ": "m",
        "ν": "n", "ξ": "x", "ο": "o", "π": "p", "ρ": "r", "σ": "s", "τ": "t", "υ": "y", "φ": "f", "χ": "ch", "ψ": "ps", "ω": "o"
      }
    },
    "cyrillic": {
      "letters": {
        "а": "a", "б": "b", "в": "v", "г": "g", "д": "d", "е": "e", "ж": "zh", "з": "z", "и": "i", "к": "k", "л": "l", "м": "m",
        "н": "n", "о": "o", "п": "p", "р": "r", "с": "s", "т": "t", "у": "u", "ф": "f", "х": "kh", "ц": "ts", "ч": "ch",
        "ш": "sh", "щ": "shch", "ъ": "", "ы": "y", "ь": "", "э": "e", "ю": "yu", "я": "ya",
        "і": "i", "є": "ye", "ґ": "g", "ђ": "dj", "ј": "j", "љ": "lj", "њ": "nj", "ћ": "c", "џ": "dz", "ѕ": "dz"
      }
    },
    "arabic": {
      "letters": {
        "ا": "a", "ب": "b", "ت": "t", "ث": "th", "ج": "j", "ح": "h", "خ": "kh", "د": "d", "ذ": "dh", "ر": "r", "ز": "z",
        "س": "s", "ش": "sh", "ص": "s", "ض": "d", "ط": "t", "ظ": "z", "ع": "", "غ": "gh", "ف": "f", "ق": "q", "ك": "k",
        "ل": "l", "م": "m", "ن": "n", "ه": "h", "و": "w", "ي": "y", "ء": "", "پ": "p", "چ": "ch", "ژ": "zh", "گ": "g", "ڤ": "v"
      }
    }
  },

  "distinguishing": {
    "words": {
      "north": ["nord", "north", "norte", "noord", "sjever", "sjeverni", "kuzey", "βόρειος", "βόρεια", "βόρειο", "север", "северный", "северная", "северное", "شمال", "شمالي", "شمالية", "الشمالي", "الشمالية"],
      "south": ["sud", "south", "sur", "sul", "süd", "zuid", "jug", "južni", "güney", "νότιος", "νότια", "νότιο", "юг", "южный", "южная", "южное", "جنوب", "جنوبي", "جنوبية", "الجنوبي", "الجنوبية"],
      "east": ["est", "east", "este", "leste", "ost", "oost", "istok", "istočni", "doğu", "ανατολικός", "ανατολική", "ανατολικό", "восток", "восточный", "восточная", "восточное", "شرق", "شرقي", "شرقية", "الشرقي", "الشرقية"],
      "west": ["ouest", "west", "oeste", "ovest", "zapad", "zapadni", "batı", "δυτικός", "δυτική", "δυτικό", "запад", "западный", "западная", "западное", "غرب", "غربي", "غربية", "الغربي", "الغربية"],
      "upper": ["haut", "haute", "upper", "alto", "alta", "superior", "superiore", "oberer", "верхний", "верхняя", "верхнее", "العلوي", "العلوية"],
      "lower": ["bas", "basse", "lower", "bajo", "baja", "baixo", "baixa", "basso", "bassa", "inferior", "inferiore", "unterer", "нижний", "нижняя", "нижнее", "السفلي", "السفلية"],
      "inner": ["intérieur", "intérieure", "interne", "inner", "interior", "interno", "interna", "внутренний", "внутренняя", "الداخلي", "الداخلية"],
      "outer": ["extérieur", "extérieure", "externe", "outer", "exterior", "externo", "externa", "esterno", "esterna", "внешний", "внешняя", "الخارجي", "الخارجية"],
      "center": ["centre", "center", "central", "centrale", "centro", "центральный", "центральная", "الأوسط", "الوسطى"],
      "left": ["gauche", "left", "izquierda", "sinistra", "esquerda", "links", "левый", "левая"],
      "right": ["droite", "right", "derecha", "destra", "direita", "rechts", "правый", "правая"],
      "big": ["grand", "grande", "big", "gran", "groß", "grosse", "большой", "большая", "الكبير", "الكبيرة"],
      "small": ["petit", "petite", "small", "little", "pequeño", "pequeña", "pequeno", "pequena", "piccolo", "piccola", "klein", "kleine", "малый", "малая", "маленький", "الصغير", "الصغيرة"]
    },
    "roman_anywhere": { "ii": 2, "iii": 3, "iv": 4, "vi": 6, "vii": 7, "viii": 8, "ix": 9 },
    "roman_last_only": { "i": 1, "v": 5, "x": 10 },
    "letters_last_only": ["a", "b", "c", "d"],
    "words_last_only": ["sur", "sul"]
  },

  "generic_words": [
    "plage", "site", "spot", "épave", "récif", "grotte", "le", "la", "les", "l", "d", "du", "de", "des", "au", "aux", "sur", "mer",
    "baie", "pointe", "île", "îlot", "lac", "carrière", "piscine", "fosse", "plongée", "calanque", "anse", "cap", "port", "rocher",
    "roche", "tombant", "mouillage",
    "wreck", "reef", "house", "jetty", "cave", "the", "of", "bay", "point", "island", "lake", "quarry", "pool", "pit", "dive",
    "beach", "wall", "rock", "harbour", "harbor", "anchorage", "cape",
    "el", "al", "los", "las", "del", "playa", "pecio", "arrecife", "cueva", "punta", "isla", "lago", "cala", "relitto", "secca",
    "scoglio", "spiaggia", "grotta", "il", "lo", "di", "della", "praia", "naufragio", "ilha", "gruta", "wrack", "riff", "strand",
    "höhle", "see", "bucht", "insel", "der", "die", "das", "ras", "marsa", "shaab",
    "ναυάγιο", "ύφαλος", "σπηλιά", "παραλία", "κόλπος", "ακρωτήρι", "νησί",
    "риф", "пляж", "бухта", "остров", "озеро", "пещера", "мыс", "карьер", "рэк",
    "شعاب", "شعب", "شاطئ", "خليج", "جزيرة", "حطام", "راس", "مغارة", "كهف"
  ],

  "filler": {
    "phrases": [
      "site", "plongée", "dive", "divesite", "dive site", "dive spot", "divespot", "site de plongée", "spot", "sito", "inconnu",
      "unknown", "sans nom", "sans titre", "no name", "unnamed", "untitled", "new site", "nouveau site", "test", "tauchgang",
      "tauchplatz", "buceo", "inmersión", "immersione", "mergulho", "nd", "nc", "n a"
    ],
    "number_markers": ["n", "no", "nr", "num", "numéro", "number"],
    "computer_brands": [
      "shearwater", "mares", "suunto", "garmin", "scubapro", "uwatec", "aqualung", "aqua lung", "oceanic", "cressi", "ratio",
      "heinrichs weikamp", "divesoft", "apeks", "deepblu", "atomic aquatics", "aeris", "sherwood", "liquivision", "seabear",
      "dive rite", "tusa", "beuchat", "seac", "hollis", "genesis", "dive system"
    ],
    "computer_models": [
      "perdix", "teric", "petrel", "peregrine", "tern", "nerd", "predator", "puck", "quad", "smart", "genius", "sirius", "icon",
      "matrix", "nemo", "eon", "steel", "core", "zoop", "novo", "vyper", "gekko", "vytec", "cobra", "ocean", "descent", "mk",
      "galileo", "aladin", "luna", "sol", "terra", "atom", "geo", "veo", "leonardo", "giotto", "newton", "goa", "michelangelo",
      "drake", "ostc", "freedom", "air", "ai", "tx", "pro", "plus", "mini", "one", "two"
    ]
  }
}
"""
