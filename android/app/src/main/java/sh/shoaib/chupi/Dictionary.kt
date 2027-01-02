package sh.shoaib.chupi

import java.text.Normalizer

private fun canonical(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)
private val spaces = Regex("[ \\t]+")
private val dictionaryToken = Regex("""[\p{L}\p{M}\p{N}]+|\S""")
private fun key(text: String) = normalized(text).replace(spaces, " ")

// Keep the 0.1.6 format for saved words. Only preferred spellings are speech hints.
internal val Config.dictionaryWords: List<String>
    get() = dictionary.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy(::canonical).toList()

internal fun Config.dictionaryError(input: String, preferred: String? = null): String? {
    val word = input.trim()
    val words = dictionaryWords
    return when {
        word.isEmpty() -> "Enter a word or name."
        word.any { it.isISOControl() } -> "Enter one word or name at a time."
        !word.any { it.isLetter() } -> "Include at least one letter."
        words.any { key(it) == key(word) } -> "Already in your dictionary."
        heardAs.keys.any { key(it) == key(word) } -> "Already saved as a mishearing."
        preferred != null && preferred !in words -> "Choose a saved word."
        preferred != null && (word.any { it.isDigit() } || preferred.any { it.isDigit() }) ->
            "Use spellings without numbers."
        word.length > 120 -> "Use 120 characters or fewer."
        dictionary.length + heardAs.keys.sumOf { it.length + 1 } + word.length +
            (if (dictionary.isEmpty()) 0 else 1) > 3000 -> "Dictionary full. Delete a word to make room."
        else -> null
    }
}

internal fun Config.addSpelling(input: String, preferred: String? = null): Config {
    if (dictionaryError(input, preferred) != null) return this
    val word = input.trim()
    return if (preferred == null) copy(dictionary = (listOf(word) + dictionaryWords).joinToString("\n"))
    else copy(heardAs = heardAs + (word to preferred))
}

internal fun Config.deleteSpelling(word: String): Config = copy(
    dictionary = (dictionaryWords - word).joinToString("\n"),
    heardAs = heardAs.filter { (heard, preferred) -> heard != word && preferred != word }
)

// The TinyASR context extractor rejects a standalone nukta in decomposed Bangla.
// Keep the user's original Unicode spelling for output.
internal fun Config.speechHints() = if (exactDictionary) "" else dictionaryWords.joinToString("\n") {
    canonical(it).replace("য\u09BC", "য়").replace("ড\u09BC", "ড়").replace("ঢ\u09BC", "ঢ়")
}

private val suffixes = listOf("গুলোর", "গুলো", "দেরকে", "দের", "টির", "টার", "কে", "তে", "ের", "র", "টি", "টা", "এ", "ে")
private val namingCues = setOf("নাম", "মি", "মিস্টার", "ডাকো", "name", "called")
private enum class WordContext { NAME, INTRODUCTION, OTHER }
private val literalBefore = setOf("spell", "spelling", "literally", "word", "type", "quote", "লিখুন", "বানান", "শব্দ")
private val literalAfter = setOf("মানে", "অর্থ", "শব্দ", "শব্দের", "শব্দটি", "বানান", "means", "spelled")
private val identifiers = Regex("""(?:[\p{L}\p{N}]+://|www\.|[@#_]|\.[a-zA-Z]{2,}\b|[\p{L}\p{M}]-\p{N})""")

private fun protectedUse(text: String, start: Int, end: Int, previous: String?, next: String?, automatic: Boolean): Boolean {
    if (previous in literalBefore || next in literalAfter || previous == "দিকে" || next?.startsWith("কর") == true) return true
    if (!automatic && text.getOrNull(start - 1) in listOf('"', '“', '‘', '\'', '`')) return true
    val left = text.lastIndexOfAny(charArrayOf(' ', '\n', '\t'), start - 1) + 1
    val right = text.indexOfAny(charArrayOf(' ', '\n', '\t'), end).let { if (it < 0) text.length else it }
    return identifiers.containsMatchIn(text.substring(left, right))
}
private fun String.banglaLetters() = count { it in '\u0980'..'\u09FF' && it.isLetter() }
private fun sibilants(word: String) = word.replace('স', 'শ').replace('ষ', 'শ')
private fun soundKey(word: String): String {
    val folded = sibilants(word)
    return if (word.banglaLetters() >= 4 && folded.last() in "পভ") folded.dropLast(1) + "ব" else folded
}

internal data class Candidate(
    val start: Int, val wordIndex: Int, val recognized: String, val preferred: String,
    val match: String, val score: Int, val automatic: Boolean
) {
    val end get() = start + recognized.length
}

internal class VocabularyPlan(val source: String, val candidates: List<Candidate> = emptyList()) {
    val transcript = render(emptySet())

    fun render(approved: Set<Int>) = buildString {
        var cursor = 0
        for (candidate in candidates) {
            if (!candidate.automatic && candidate.wordIndex !in approved) continue
            append(source, cursor, candidate.start)
            append(candidate.preferred)
            cursor = candidate.end
        }
        append(source, cursor, source.length)
    }
}

private data class Match(val preferred: String, val kind: String, val score: Int, val automatic: Boolean = false)

internal class PersonalDictionary(config: Config) {
    private val words = config.dictionaryWords.toSet()
    private val exactOnly = config.exactDictionary
    private val exact = (words.map { it to it } + config.heardAs.toList().filter { it.second in words })
        .groupBy({ key(it.first) }, { it.second }).mapValues { it.value.distinct().singleOrNull() }
    private val phraseLengths = exact.keys.mapNotNull { phrase ->
        val tokens = dictionaryToken.findAll(phrase).toList()
        if (tokens.size > 1) tokens.first().value to tokens.size else null
    }.groupBy({ it.first }, { it.second }).mapValues { it.value.distinct().sortedDescending() }
    private val profiles = words.map { Pronunciation(it, key(it)) }
        .filter { it.sounds.length in 4..48 }
    private val strong = words.filter { wordPattern.matches(it) && it.banglaLetters() >= 3 && it.none(Char::isDigit) }
        .groupBy { soundKey(key(it)) }.mapValues { it.value.singleOrNull() }

    // Resolve user-taught phrases before approximate matching. Preserve punctuation
    // and whitespace outside the matched span, and don't rescan a replacement.
    private fun resolve(text: String, protected: MutableList<IntRange>): String {
        val tokens = dictionaryToken.findAll(text).toList()
        return buildString {
            var cursor = 0
            var i = 0
            while (i < tokens.size) {
                val token = tokens[i]
                val start = token.range.first
                append(text, cursor, start)
                val first = key(token.value)
                val phrase = phraseLengths[first]?.firstNotNullOfOrNull { length ->
                    val last = tokens.getOrNull(i + length - 1) ?: return@firstNotNullOfOrNull null
                    exact[key(text.substring(start, last.range.last + 1))]?.let { length to it }
                }
                val replacement = phrase?.second ?: exact[first]
                if (replacement != null) protected += length until length + replacement.length
                append(replacement ?: token.value)
                i += phrase?.first ?: 1
                cursor = tokens[i - 1].range.last + 1
            }
            append(text, cursor, text.length)
        }
    }

    private fun lookup(token: String, context: WordContext): Match? {
        if (token in exact || token.length > 64 || token.any(Char::isDigit)) return null
        val stems = suffixes.filter { token.endsWith(it) && token.length > it.length + 2 }
            .map { token.dropLast(it.length) to it }
        for ((stem, suffix) in stems) {
            if (stem in exact) return exact[stem]?.let { Match(it + suffix, "suffix", 100, true) }
        }
        var best: Match? = null
        var runnerUp = 0
        for ((stem, suffix) in listOf(token to "") + stems) {
            val letters = stem.banglaLetters()
            if (letters in 1..2 && stem.none { it in 'a'..'z' }) continue
            val folded = soundKey(stem)
            if (folded in strong) {
                val preferred = strong[folded] ?: return null
                // A different final consonant can turn an ordinary word into a name.
                if (sibilants(stem) != sibilants(key(preferred)) && context == WordContext.OTHER) return null
                return Match(preferred + suffix, "phonetic", 99, true)
            }
            val sounds = pronunciation(stem)
            if (sounds.length !in 4..51) continue
            val joined = stem.replace(" ", "")
            val consonants = consonantKey(sounds)
            for (profile in profiles) {
                if (profile.inflectedBy(joined)) continue
                val compact = joined == profile.compact
                val crossScript = (letters > 0) != profile.bangla
                val score = if (compact) 100 else profile.score(sounds, context == WordContext.NAME, crossScript) ?: continue
                // Reject different consonant sequences even if the model always agrees.
                // The lower score is reserved for an explicitly introduced, clipped name.
                val clipped = score == CLIPPED_NAME && context == WordContext.NAME
                if (!compact && !clipped && (score < 90 || consonants != profile.consonants)) continue
                if (letters == 3 && !crossScript && context != WordContext.NAME && score < 95) continue
                // Don't consume neighboring words to improve an approximate match.
                if (' ' in stem && score < 97 &&
                    sounds.replace("y", "") != profile.sounds.replace("y", "")) continue
                val kind = when {
                    compact -> "spacing"
                    crossScript -> "transliteration"
                    else -> "phonetic"
                }
                val match = Match(profile.spelling + suffix, kind, score)
                if (best == null || score > best.score) {
                    if (best != null && best.preferred != match.preferred) runnerUp = best.score
                    best = match
                } else if (match.preferred != best.preferred) runnerUp = maxOf(runnerUp, score)
            }
        }
        // Abstain on near ties, independent of the user's dictionary order.
        return best?.takeIf { it.score - runnerUp >= 3 }
    }

    fun analyze(text: String): VocabularyPlan {
        if (words.isEmpty()) return VocabularyPlan(text)
        val ranges = mutableListOf<IntRange>()
        val source = resolve(text, ranges)
        if (exactOnly) return VocabularyPlan(source)
        val tokens = wordPattern.findAll(source).toList()
        val keys = tokens.map { key(it.value) }
        var range = 0
        val protected = BooleanArray(tokens.size) { i ->
            val start = tokens[i].range.first
            while (range < ranges.size && ranges[range].last < start) range++
            range < ranges.size && start in ranges[range]
        }
        val cache = mutableMapOf<Pair<String, WordContext>, Match?>()
        val candidates = mutableListOf<Candidate>()
        var i = 0
        while (i < tokens.size) {
            val index = i++
            if (protected[index]) continue
            val previous = keys.getOrNull(index - 1)
            val start = tokens[index].range.first
            for (length in minOf(3, tokens.size - index) downTo 1) {
                val next = index + length
                if ((index until next).any { protected[it] }) continue
                val recognized = source.substring(start, tokens[next - 1].range.last + 1)
                val token = key(recognized)
                if (length > 1 && token != keys.subList(index, next).joinToString(" ")) continue
                val context = when {
                    previous in namingCues -> WordContext.NAME
                    (previous == "আমি" || previous == "am" || index == 0) &&
                        (next == tokens.size || keys[next].first().isDigit() ||
                            source.substring(tokens[next - 1].range.last + 1, tokens[next].range.first)
                                .any { it in "।.?!,\n" }) -> WordContext.INTRODUCTION
                    else -> WordContext.OTHER
                }
                val query = token to context
                if (query !in cache) cache[query] = lookup(token, context)
                val match = cache[query] ?: continue
                if (previous == "is" && keys.getOrNull(index - 2) in literalBefore) continue
                if (protectedUse(source, start, start + recognized.length, previous, keys.getOrNull(next), match.automatic)) continue
                if (recognized != match.preferred)
                    candidates += Candidate(start, index, recognized, match.preferred, match.kind, match.score, match.automatic)
                i = next
                break
            }
        }
        return VocabularyPlan(source, candidates)
    }

    fun applyTo(text: String) = analyze(text).transcript
}
