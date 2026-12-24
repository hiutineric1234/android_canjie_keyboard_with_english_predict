package com.cangjievoice.ime.engine

/**
 * Lightweight offline Traditional -> Simplified Chinese character converter
 * backed by the CC-CEDICT `trad_simp` table in `ime_dict.db`.
 */
class TradSimpConverter(private val charMap: Map<Char, Char>) {

    fun toSimplified(text: String): String {
        if (text.isEmpty() || charMap.isEmpty()) return text
        var changed = false
        val chars = text.toCharArray()
        for (i in chars.indices) {
            val mapped = charMap[chars[i]]
            if (mapped != null) {
                chars[i] = mapped
                changed = true
            }
        }
        return if (changed) String(chars) else text
    }
}
