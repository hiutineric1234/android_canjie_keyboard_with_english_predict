package com.cangjievoice.ime.engine

import java.util.Locale
import kotlin.math.abs

internal const val ENGLISH_CONTEXT = 48

internal fun englishCase(word: String): String = when (word) {
    "i", "i'm", "i'd", "i've", "i'll" -> word.replaceFirstChar { 'I' }
    "english", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday" ->
        word.replaceFirstChar { it.uppercaseChar() }
    else -> word
}

internal class EnglishPredictor(private val source: DictionaryDataSource) {
    // Cache only bundled words. Grouping by length bounds work even with a wrong first letter.
    private val vocabulary by lazy { source.loadEnglishVocabulary().groupBy { it.key.length } }

    fun next(context: String): List<String> {
        if (!context.endsWith(' ')) return emptyList()
        val tail = context.takeLast(ENGLISH_CONTEXT).lowercase(Locale.ROOT).replace('’', '\'')
            .takeLastWhile { it in 'a'..'z' || it == '\'' || it == ' ' }
        val words = tail.split(' ').filter { it.isNotEmpty() }.takeLast(3)
        if (words.isEmpty()) return emptyList()
        val keys = Array(2 * PREDICTION_CONTEXT) { "" }
        for (n in 1..words.size) {
            keys[n * 2 - 1] = "en:" + words.takeLast(n).joinToString(" ")
        }
        return source.queryContinuations(keys).flatMap { it.split(' ') }
            .map(::englishCase).distinctBy { it.lowercase(Locale.ROOT) }
    }

    // Real-word swaps (form/from, trail/trial) stay optional behind the typed word.
    fun swaps(key: String): List<EnglishRow> {
        if (key.length !in 4..18) return emptyList()
        val alternatives = HashSet<String>()
        val letters = key.toCharArray()
        for (i in 1 until key.length) {
            if (key[i - 1] == key[i]) continue
            letters[i - 1] = key[i]
            letters[i] = key[i - 1]
            alternatives.add(String(letters))
            letters[i - 1] = key[i - 1]
            letters[i] = key[i]
        }
        return vocabulary[key.length].orEmpty().filter { it.freq >= 5000 && it.key in alternatives }
            .sortedByDescending { it.freq }
    }

    fun corrections(key: String, contextual: List<String>): List<EnglishRow> {
        if (key.length !in 3..24) return emptyList()
        val found = mutableListOf<Pair<EnglishRow, Double>>()
        val range = if (key.length >= 6) 2 else 1
        val scratch = Array(3) { IntArray(key.length + 3) }
        for (length in key.length - range..key.length + range) {
            for (row in vocabulary[length].orEmpty()) {
                val word = row.key
                if (word.startsWith(key)) continue
                val single = damerauLevenshteinAtMost1(key, word) == 1
                if (!single && (range < 2 ||
                        !(key.regionMatches(0, word, 0, 2) ||
                            key.regionMatches(key.length - 2, word, word.length - 2, 2)) ||
                        !withinTwo(key, word, scratch))) continue
                var score = kotlin.math.ln(1.0 + row.freq)
                if (!single) score -= 7.0
                if (row.word in contextual) score += 4.0
                if (key.first() == word.first()) score += 0.7
                if (key.last() == word.last()) score += 0.4
                // Dropping a repeated letter is common on touch keyboards (helo → hello).
                if (single && length == key.length + 1) {
                    val index = key.indices.firstOrNull { key[it] != word[it] }
                    if (index != null && index > 0 && word[index] == word[index - 1]) score += 2.2
                }
                if (length == key.length) {
                    val i = key.indices.first { key[it] != word[it] }
                    if (i + 1 < length && key[i] == word[i + 1] && key[i + 1] == word[i]) score += 3.0
                    else if (neighbors(key[i], word[i])) score += 1.6
                }
                found.add(row to score)
            }
        }
        return found.sortedByDescending { it.second }.take(5).map { it.first }
    }

    private fun neighbors(a: Char, b: Char): Boolean {
        val keyboard = "qwertyuiop asdfghjkl zxcvbnm"
        val gap = abs(keyboard.indexOf(a) - keyboard.indexOf(b))
        return gap == 1 || gap in 9..11
    }

    // Banded optimal string alignment with three reusable rows for adjacent swaps.
    private fun withinTwo(a: String, b: String, rows: Array<IntArray>): Boolean {
        for (j in 0..b.length) rows[0][j] = j
        for (i in 1..a.length) {
            val cur = rows[i % 3]
            val prev = rows[(i - 1) % 3]
            cur.fill(3)
            cur[0] = i
            var best = 3
            for (j in maxOf(1, i - 2)..minOf(b.length, i + 2)) {
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    cur[j] = minOf(cur[j], rows[(i - 2) % 3][j - 2] + 1)
                }
                best = minOf(best, cur[j])
            }
            if (best > 2) return false
        }
        return rows[a.length % 3][b.length] <= 2
    }

    /**
     * Returns 0 if equal, 1 if within optimal string alignment distance 1
     * (single insert, delete, substitution, or adjacent transposition), else 2.
     */
    private fun damerauLevenshteinAtMost1(a: String, b: String): Int {
        if (a == b) return 0
        val la = a.length
        val lb = b.length
        val diff = la - lb
        if (diff > 1 || diff < -1) return 2

        return when (diff) {
            0 -> {
                var firstDiff = -1
                for (i in 0 until la) {
                    if (a[i] != b[i]) {
                        firstDiff = i
                        break
                    }
                }
                if (firstDiff < 0) return 0
                if (firstDiff + 1 < la &&
                    a[firstDiff] == b[firstDiff + 1] &&
                    a[firstDiff + 1] == b[firstDiff]
                ) {
                    for (j in firstDiff + 2 until la) {
                        if (a[j] != b[j]) return 2
                    }
                    return 1
                }
                for (j in firstDiff + 1 until la) {
                    if (a[j] != b[j]) return 2
                }
                1
            }
            1 -> isOneDeletionAway(longer = a, shorter = b)
            else -> isOneDeletionAway(longer = b, shorter = a)
        }
    }

    private fun isOneDeletionAway(longer: String, shorter: String): Int {
        var i = 0
        var j = 0
        var skipped = false
        while (i < longer.length && j < shorter.length) {
            if (longer[i] == shorter[j]) {
                i++
                j++
            } else {
                if (skipped) return 2
                skipped = true
                i++
            }
        }
        return 1
    }
}
