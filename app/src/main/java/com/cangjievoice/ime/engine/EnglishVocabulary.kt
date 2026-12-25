package com.cangjievoice.ime.engine

/**
 * Immutable index over the bundled words. A single edit of a 3+ letter key leaves
 * its first or last letter intact. For dictionary words of 6+ letters, the first two
 * or last two letters must survive. The two-edit rule already
 * requires a matching pair. This also covers a misspelled first letter.
 */
internal class EnglishVocabulary(rows: List<EnglishRow>) {
    private val byLength = rows.groupBy { it.key.length }.mapValues { (length, words) ->
        Bucket(words, usePairs = length >= 6)
    }

    fun forEachMatch(key: String, range: Int, visit: (EnglishRow) -> Unit) {
        for (length in key.length - range..key.length + range) {
            byLength[length]?.visit(key, visit)
        }
    }

    private class Bucket(private val words: List<EnglishRow>, private val usePairs: Boolean) {
        private val size = if (usePairs) 26 * 26 else 26
        private val starts = IntArray(size) { -1 }
        private val ends = IntArray(size) { -1 }
        private val nextStart = IntArray(words.size)
        private val nextEnd = IntArray(words.size)

        init {
            // Build two chains of row positions without duplicating or boxing the words.
            for (i in words.indices.reversed()) {
                val word = words[i].key
                if (word.isEmpty()) continue
                val start = edge(word, 0)
                val end = edge(word, word.lastIndex)
                nextStart[i] = starts[start]
                nextEnd[i] = ends[end]
                starts[start] = i
                ends[end] = i
            }
        }

        // Both the dictionary keys and the IME's normalized alpha are lowercase ASCII.
        private fun edge(word: String, i: Int): Int {
            val first = word[i] - 'a'
            if (!usePairs) return first
            val second = if (i == 0) word[1] else word[i - 1]
            return first * 26 + (second - 'a')
        }

        fun visit(key: String, visit: (EnglishRow) -> Unit) {
            var left = starts[edge(key, 0)]
            var right = ends[edge(key, key.lastIndex)]
            // Merge sorted positions. A row matching both ends is scored once,
            // and equal-score candidates retain the original dictionary order.
            while (left != -1 || right != -1) {
                val i = if (right == -1 || left != -1 && left < right) left else right
                visit(words[i])
                if (left == i) left = nextStart[i]
                if (right == i) right = nextEnd[i]
            }
        }
    }
}
