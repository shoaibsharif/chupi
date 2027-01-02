package sh.shoaib.chupi

// A comparison alphabet, never displayed to the user. Both scripts use the
// same sounds. Unwritten Bangla vowels are handled by the alignment costs.
private val banglaSounds = buildMap<Char, String> {
    fun sound(letters: String, value: String) = letters.forEach { put(it, value) }
    sound("অআা", "a"); sound("ইঈিী", "i"); sound("উঊুূ", "u")
    sound("এে", "e"); sound("ঐৈ", "oi"); sound("ওো", "o"); sound("ঔৌ", "ou")
    sound("ঋৃ", "ri"); sound("কখ", "k"); sound("গঘ", "g"); sound("ঙং", "ng")
    sound("চছ", "c"); sound("জঝয", "j"); sound("ঞণন", "n")
    sound("টঠতথৎ", "t"); sound("ডঢদধ", "d"); sound("প", "p"); sound("ফ", "f")
    sound("ব", "b"); sound("ভ", "v"); sound("ম", "m"); sound("য়", "y")
    sound("রড়ঢ়", "r"); sound("ল", "l"); sound("শষস", "s"); sound("হঃ", "h")
    sound("্ঁ\u200c\u200d", "")
}

private val digraph = Regex("sh|ch|kh|gh|th|dh|ph|bh|ck|qu|ee|oo")
private val repeated = Regex("""([a-z])\1+""")

internal fun pronunciation(key: String): String {
    val folded = digraph.replace(key) {
        when (it.value) {
            "ph" -> "f"
            "bh" -> "v"
            "ck", "qu" -> "k"
            "ee" -> "i"
            "oo" -> "u"
            else -> it.value.first().toString()
        }
    }
    val sounds = buildString {
        for (c in folded.replace("য\u09BC", "য়").replace("ড\u09BC", "ড়").replace("ঢ\u09BC", "ঢ়")) {
            when {
                c in 'a'..'z' -> append(c)
                c == ' ' -> Unit
                else -> append(banglaSounds[c] ?: return "")
            }
        }
    }
    return repeated.replace(sounds, "$1")
}

private const val vowels = "aeiou"
private val inflections = setOf("s", "es", "ed", "er", "ing", "ly")
private val closeSounds = listOf("bpv", "jz", "cgkq", "td", "fv", "sz", "iy", "owu")
private fun near(a: Char, b: Char) = a == b || closeSounds.any { a in it && b in it }
private fun gap(c: Char) = when (c) {
    in vowels -> 4
    'h', 'y', 'w' -> 5
    else -> 10
}

// Costs are tenths of a full edit. Common consonant confusions and alternate
// vowel spellings cost less than replacing a consonant with an unrelated one.
private fun distance(left: String, right: String): Int {
    val row = IntArray(right.length + 1)
    for (j in right.indices) row[j + 1] = row[j] + gap(right[j])
    for (a in left) {
        var diagonal = row[0]
        row[0] += gap(a)
        for (j in right.indices) {
            val b = right[j]
            val change = when {
                a == b -> 0
                near(a, b) -> 2
                a in vowels && b in vowels -> 3
                else -> 10
            }
            val above = row[j + 1]
            row[j + 1] = minOf(above + gap(a), row[j] + gap(b), diagonal + change)
            diagonal = above
        }
    }
    return row.last()
}

internal const val CLIPPED_NAME = 80

// Compare consonants separately so a low edit cost cannot hide an extra
// consonant in a different name. Ignore vowel glides and common transliterations.
internal fun consonantKey(sounds: String) = sounds.filterNot { it in "aeiouyw" }
    .replace('z', 'j').replace('v', 'b')

internal data class Pronunciation(val spelling: String, val key: String) {
    val sounds = pronunciation(key)
    val consonants = consonantKey(sounds)
    val compact = key.replace(" ", "")
    val bangla = key.any { it in '\u0980'..'\u09FF' }

    fun inflectedBy(word: String) = !bangla && word.length > compact.length &&
        word.startsWith(compact) && word.substring(compact.length) in inflections

    // Use the score to rank possible spellings, never as a probability.
    fun score(other: String, nameCue: Boolean, crossScript: Boolean): Int? {
        if (sounds.isEmpty() || other.isEmpty()) return null
        val length = maxOf(sounds.length, other.length)
        if (kotlin.math.abs(sounds.length - other.length) > 3 ||
            !near(sounds.first(), other.first())) return null
        if (sounds == other) return 100
        // An introduction can justify offering a clipped final consonant.
        // Bangla য and য় can alternate in ASR. Never auto-apply this guess.
        if (nameCue && other.length >= 5 && sounds.length == other.length + 1 &&
            sounds.last() !in vowels && sounds.dropLast(1).replace('y', 'j') == other.replace('y', 'j')) return CLIPPED_NAME
        // Final vowels distinguish names even when every consonant agrees.
        if ((sounds.last() in vowels) != (other.last() in vowels)) return null
        // Avoid collapsing a distinct short name by dropping a vowel or syllable.
        if (!crossScript && sounds.length != other.length && length < 8 &&
            sounds.replace("y", "") != other.replace("y", "")) return null
        if (!crossScript && sounds.length == other.length && sounds.indices.any { i ->
                sounds[i] != other[i] && sounds[i] in vowels && other[i] in vowels
            }) return null
        if (length <= 5 && !near(sounds.last(), other.last())) return null
        // Avoid expanding an ordinary short word into the start of a longer term.
        if (other.length <= 4 && sounds.length > other.length + 1 && sounds.startsWith(other)) return null
        val cost = distance(sounds, other)
        // Cross-script guesses need closer agreement, especially on consonants.
        val maxCost = if (crossScript) 9 else 14
        return (100 - cost * 10 / length).takeIf { it >= 83 && cost <= maxCost }
    }
}
