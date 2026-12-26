package com.cangjievoice.ime.emoji

import java.io.Reader

/** Only for drawing a picker cell. These private font indices are never input or history. */
internal class EmojiPreviews private constructor(private val glyphs: Map<String, String>) {
    fun fallbackFor(emoji: String): String? = glyphs[emoji]

    private val byStart by lazy {
        glyphs.keys.sortedByDescending { it.length }.groupBy { it.codePointAt(0) }
    }

    /** Prefer a whole family or tone sequence to its first character. */
    fun matchAt(text: CharSequence, start: Int, end: Int): String? {
        if (start >= end) return null
        return byStart[Character.codePointAt(text, start)]?.firstOrNull {
            start + it.length <= end && text.regionMatches(start, it, 0, it.length)
        }
    }

    companion object {
        fun read(reader: Reader): EmojiPreviews {
            val glyphs = HashMap<String, String>(5500)
            reader.forEachLine { line ->
                val index = line.substringAfter('\t').toInt(16)
                require(index in 0xF0000..0xFFFFD)
                val emoji = line.substringBefore('\t')
                require(emoji.isNotEmpty() && glyphs.put(emoji, String(Character.toChars(index))) == null)
            }
            return EmojiPreviews(glyphs)
        }
    }
}
