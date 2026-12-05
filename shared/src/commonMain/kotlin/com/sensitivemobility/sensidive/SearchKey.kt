package com.sensitivemobility.sensidive

/*
 * La recherche ignore les majuscules, les accents et la ponctuation, dans tous les alphabets.
 */

/** Décomposition de compatibilité Unicode (NFKD) : Kotlin commun ne la propose pas. */
internal expect fun nfkd(text: String): String

/** Recomposition canonique (NFC). */
internal expect fun nfc(text: String): String

/** Les écritures dont les accents sont ignorés (latine, grecque, cyrillique, arabe) ; ailleurs un signe change le mot. */
private val UNMARKED_SCRIPTS = listOf(
    0x0041..0x024F, 0x1E00..0x1EFF, 0x2C60..0x2C7F, 0xA720..0xA7FF,
    0x0370..0x03FF, 0x1F00..0x1FFF,
    0x0400..0x052F, 0x2DE0..0x2DFF, 0xA640..0xA69F,
    0x0600..0x06FF, 0x0750..0x077F, 0x08A0..0x08FF, 0xFB50..0xFDFF, 0xFE70..0xFEFF,
)

/** Les lettres que la décomposition laisse entières. */
private val FOLDS = mapOf(
    'œ' to "oe", 'æ' to "ae", 'ß' to "ss", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ħ' to "h", 'ŧ' to "t",
    'ı' to "i", 'ŋ' to "ng", 'ς' to "σ", 'ة' to "ه", 'ى' to "ي", 'ی' to "ي", 'ٱ' to "ا", 'ک' to "ك", 'ـ' to "",
)

private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)
private val LETTERS = setOf(
    CharCategory.UPPERCASE_LETTER, CharCategory.LOWERCASE_LETTER, CharCategory.TITLECASE_LETTER, CharCategory.MODIFIER_LETTER,
    CharCategory.OTHER_LETTER,
)

/** La forme sous laquelle un texte se cherche : minuscules, sans accents, mots séparés par une seule espace. */
internal fun searchKey(text: String): String {
    // Forme décomposée, en minuscules, sans les accents.
    val unmarked = StringBuilder()
    var base = ' '
    for (c in nfkd(nfkd(text).lowercase())) {
        if (c.category in MARKS) {
            if (UNMARKED_SCRIPTS.any { base.code in it }) continue
        } else {
            base = c
        }
        unmarked.append(c)
    }
    val folded = buildString { for (c in nfc(unmarked.toString())) append(FOLDS[c] ?: c.toString()) }
    val out = StringBuilder()
    var i = 0
    while (i < folded.length) {
        val c = folded[i]
        if (c.isHighSurrogate() && i + 1 < folded.length) {
            // Hors du plan de base, seuls les idéogrammes (plans 2 et 3) sont gardés ; le reste est de la ponctuation ou des symboles.
            if (c.code in 0xD840..0xD8BF) out.append(c).append(folded[i + 1]) else out.append(' ')
            i += 2
            continue
        }
        when (c.category) {
            CharCategory.DECIMAL_DIGIT_NUMBER -> out.append(c.digitToIntOrNull() ?: c)
            CharCategory.FORMAT -> {}
            in LETTERS, in MARKS -> out.append(c)
            else -> out.append(' ')
        }
        i++
    }
    return out.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
}

/** Le site correspond à ce qui est tapé : son nom ou son pays le contient. */
internal fun DiveSite.matchesSearch(query: String): Boolean {
    val needle = searchKey(query)
    return needle.isEmpty() || searchKey("$name ${countryText()} $country").contains(needle)
}
