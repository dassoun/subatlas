package com.sensitivemobility.subatlas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/*
 * Les noms de sites tels que l'appli et SubAtlas.com les comparent (contrat de géolocalisation, §5) : deux clés par nom,
 * des mots qui distinguent (« Nord », « 2 »), des noms génériques et de remplissage. Les listes viennent de [NAME_TABLES_JSON].
 */

/** Décomposition de compatibilité Unicode (NFKD) : Kotlin commun ne la propose pas. */
internal expect fun nfkd(text: String): String

/** Recomposition canonique (NFC). */
internal expect fun nfc(text: String): String

/** Clé dans l'alphabet d'origine, et sa translittération latine (vide quand l'écriture n'en a pas). */
internal class NameKeys(val native: String, val latin: String)

/** Les mots d'identité d'un nom et ses mots qui distinguent (« n:2 », « north »…), triés. */
internal data class NameSplit(val base: List<String>, val distinguishing: List<String>)

private class NameTables(root: JsonObject) {
    private fun JsonObject.obj(key: String) = getValue(key).jsonObject
    private fun JsonArray.strings() = map { it.jsonPrimitive.content }
    private fun JsonObject.texts(key: String) = obj(key).mapValues { it.value.jsonPrimitive.content }

    private fun ranges(lists: List<JsonArray>) = lists.flatMap { list ->
        list.map { it.jsonArray.strings().let { (from, to) -> from.toInt(16)..to.toInt(16) } }
    }

    val markRanges = ranges(root.obj("mark_removal_ranges").values.map { it.jsonArray })
    val latinRanges = ranges(listOf(root.obj("mark_removal_ranges").getValue("latin").jsonArray))
    val folds = root.texts("folds")

    private val scripts = root.obj("transliteration").values.map { it.jsonObject }
    private fun merged(key: String) = buildMap { scripts.forEach { s -> if (key in s) putAll(s.texts(key)) } }
    val wordStart = merged("word_start")
    val pairs = merged("any")
    val letters = merged("letters")

    private val distinguishing = root.obj("distinguishing")
    val romanAnywhere = distinguishing.texts("roman_anywhere")
    val romanLastOnly = distinguishing.texts("roman_last_only")
    val lettersLastOnly = distinguishing.getValue("letters_last_only").jsonArray.strings().toSet()
    val rawWords = distinguishing.obj("words").mapValues { it.value.jsonArray.strings() }
    val rawLastOnly = distinguishing.getValue("words_last_only").jsonArray.strings()
    val rawGeneric = root.getValue("generic_words").jsonArray.strings()

    private val filler = root.obj("filler")
    val rawPhrases = filler.getValue("phrases").jsonArray.strings()
    val rawMarkers = filler.getValue("number_markers").jsonArray.strings()
    val rawBrands = filler.getValue("computer_brands").jsonArray.strings()
    val rawModels = filler.getValue("computer_models").jsonArray.strings()
}

private val tables by lazy { NameTables(Json.parseToJsonElement(NAME_TABLES_JSON).jsonObject) }

private val MARKS = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)
private val LETTERS = setOf(
    CharCategory.UPPERCASE_LETTER, CharCategory.LOWERCASE_LETTER, CharCategory.TITLECASE_LETTER, CharCategory.MODIFIER_LETTER,
    CharCategory.OTHER_LETTER,
)

private fun nativeKey(text: String): String {
    // Forme décomposée, en minuscules, sans les accents des écritures latine, grecque, cyrillique et arabe.
    val unmarked = StringBuilder()
    var base = ' '
    for (c in nfkd(nfkd(text).lowercase())) {
        if (c.category in MARKS) {
            if (tables.markRanges.any { base.code in it }) continue
        } else {
            base = c
        }
        unmarked.append(c)
    }
    val folded = buildString { for (c in nfc(unmarked.toString())) append(tables.folds[c.toString()] ?: c.toString()) }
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

/** La translittération latine d'une clé native ; vide dès qu'une lettre n'a pas d'équivalent dans les tables. */
private fun latinKey(native: String): String {
    val words = ArrayList<String>()
    for (word in native.split(' ')) {
        val out = StringBuilder()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            if (c in '0'..'9' || tables.latinRanges.any { c.code in it }) {
                out.append(c)
                i++
                continue
            }
            val two = if (i + 1 < word.length) word.substring(i, i + 2) else null
            val pair = two?.let { (if (i == 0) tables.wordStart[it] else null) ?: tables.pairs[it] }
            if (pair != null) {
                out.append(pair)
                i += 2
                continue
            }
            out.append(tables.letters[c.toString()] ?: return "")
            i++
        }
        if (out.isNotEmpty()) words += out.toString()
    }
    return words.joinToString(" ")
}

private val cache = HashMap<String, NameKeys>()

internal fun nameKeys(name: String): NameKeys {
    cache[name]?.let { return it }
    val native = nativeKey(name)
    if (cache.size > 4000) cache.clear()
    return NameKeys(native, latinKey(native)).also { cache[name] = it }
}

// ------------------------------------------------------------------ Vocabulaire

/** Un mot des listes sous ses deux clés : un mot d'un nom y correspond s'il égale l'une d'elles. */
private fun keysOf(word: String): List<String> = nameKeys(word).let { listOf(it.native, it.latin) }.filter { it.isNotEmpty() }

private fun wordSet(words: List<String>): Set<String> = words.flatMap(::keysOf).toSet()

private val distinguishingWords: Map<String, String> by lazy {
    buildMap { tables.rawWords.forEach { (id, words) -> wordSet(words).forEach { put(it, id) } } }
}
private val lastOnlyWords by lazy { wordSet(tables.rawLastOnly) }
private val genericWords by lazy { wordSet(tables.rawGeneric) }
private val fillerPhrases by lazy { tables.rawPhrases.map { nameKeys(it).native.split(' ') } }
private val numberMarkers by lazy { tables.rawMarkers.map { nameKeys(it).native }.toSet() }
private val computerBrands by lazy { tables.rawBrands.map { nameKeys(it).native.split(' ') } }
private val computerModels by lazy { tables.rawModels.map { nameKeys(it).native }.toSet() }
private val countryKeysAsNames by lazy { allCountryNames().map { nameKeys(it).native }.toSet() }

private fun isNumber(word: String) = word.isNotEmpty() && word.all { it in '0'..'9' }

/** Sépare les mots (d'une clé) qui disent quel site de ceux qui disent lequel de ses voisins. */
internal fun splitName(words: List<String>): NameSplit {
    if (words.size < 2) return NameSplit(words, emptyList())
    val base = ArrayList<String>()
    val found = ArrayList<String>()
    words.forEachIndexed { i, word ->
        val last = i == words.lastIndex
        val roman = tables.romanAnywhere[word] ?: tables.romanLastOnly[word]?.takeIf { last }
        val named = distinguishingWords[word]?.takeIf { last || word !in lastOnlyWords }
        when {
            isNumber(word) -> found += "n:" + word.trimStart('0').ifEmpty { "0" }
            roman != null -> found += "n:$roman"
            last && word in tables.lettersLastOnly -> found += "l:$word"
            named != null -> found += named
            else -> base += word
        }
    }
    // Un nom fait seulement de mots qui distinguent garde tous ses mots comme identité.
    return if (base.isEmpty()) NameSplit(words, emptyList()) else NameSplit(base, found.sorted())
}

/** Le mot est trop courant pour désigner un site à lui seul (avec ou sans « s » final). */
internal fun isGenericWord(word: String): Boolean = word in genericWords || word.removeSuffix("s") in genericWords

/** « La Plage », « House Reef » : proposable, jamais rattaché d'office. */
internal fun isGenericName(name: String): Boolean {
    val key = nameKeys(name).native
    return key.isNotEmpty() && splitName(key.split(' ')).base.all { it in genericWords }
}

/** « Shearwater », « Plongée 12 », un pays seul : le nom entier ne désigne aucun lieu. */
internal fun isFillerName(name: String): Boolean {
    val key = nameKeys(name).native
    if (key.isEmpty()) return true
    val words = key.split(' ')
    if (words.all(::isNumber) || key in countryKeysAsNames) return true
    for (phrase in fillerPhrases) {
        if (words.take(phrase.size) != phrase) continue
        var rest = words.drop(phrase.size)
        if (rest.firstOrNull() in numberMarkers) {
            rest = rest.drop(1)
            if (rest.isEmpty()) continue
        }
        if (rest.all(::isNumber)) return true
    }
    return computerBrands.any { brand ->
        words.take(brand.size) == brand && words.drop(brand.size).all { w -> w in computerModels || w.any { it.isDigit() } }
    }
}
