package com.cangjievoice.ime.engine

import kotlin.math.abs

/** A single substitution, never a wildcard, insertion or deletion. No input is retained. */
internal object CangjieCorrections {
    // Half-key units account for the stagger between adjacent rows.
    private val positions = buildMap {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { y, row ->
            row.forEachIndexed { x, key -> put(key, (2 * x + y) to y) }
        }
    }

    private fun adjacent(a: Char, b: Char): Boolean {
        val (ax, ay) = positions.getValue(a)
        val (bx, by) = positions.getValue(b)
        return abs(ay - by) <= 1 && abs(ax - bx) <= 2
    }

    private fun supported(table: String) = table == "cangjie3" || table == "cangjie5"

    // Both dictionary tables have an index starting with code. All alternatives
    // are bound in one read, with room for multiple characters per code.
    fun querySql(table: String, count: Int): String {
        require(supported(table) && count in 1..125)
        val slots = "?,".repeat(count - 1) + "?"
        return "SELECT code, ch, score FROM $table WHERE code IN ($slots) LIMIT 256"
    }

    fun lookup(dataSource: DictionaryDataSource, table: String, code: String): List<CangjieRow> {
        if (!supported(table) || code.length !in 3..5 || code.any { it !in 'a'..'z' }) return emptyList()
        val weights = HashMap<String, Int>(code.length * 25)
        val letters = code.toCharArray()
        for (i in code.indices) {
            for (key in 'a'..'z') {
                if (key == code[i]) continue
                letters[i] = key
                // A nearby key helps, but a common character can still outrank a rare neighbour.
                weights[letters.concatToString()] = if (adjacent(code[i], key)) 3 else 1
            }
            letters[i] = code[i]
        }
        return dataSource.queryCangjieAlternatives(table, weights.keys.toTypedArray()).asSequence()
            // The dictionary also contains symbols, punctuation and private-use glyphs.
            .filter { it.code in weights && it.ch.isNotEmpty() && Character.isIdeographic(it.ch.codePointAt(0)) }
            .sortedByDescending { it.score.toLong() * weights.getValue(it.code) }
            .distinctBy { it.ch }
            .take(16)
            .toList()
    }
}
