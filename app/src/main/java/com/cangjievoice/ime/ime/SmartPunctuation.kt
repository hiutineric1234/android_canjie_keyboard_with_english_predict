package com.cangjievoice.ime.ime

import java.lang.Character.UnicodeScript

/** Resolve a single punctuation tap from a short, transient prefix of the current line. */
internal object SmartPunctuation {
    const val CONTEXT = 48
    private const val LATIN = ",.!?;:"
    private const val CHINESE = "，。！？；："
    private val domainPath = Regex("[A-Za-z0-9-]+[.][A-Za-z]{2,}[/#?]")

    private fun index(symbol: String): Int {
        val ch = symbol.singleOrNull() ?: return -1
        return maxOf(LATIN.indexOf(ch), CHINESE.indexOf(ch))
    }

    fun supports(symbol: String): Boolean = index(symbol) >= 0

    fun resolve(symbol: String, before: String): String {
        val key = index(symbol)
        if (key < 0) return symbol
        val tail = before.takeLast(CONTEXT)
        var end = tail.length
        while (end > 0) {
            val cp = Character.codePointBefore(tail, end)
            end -= Character.charCount(cp)
            if (cp == 10 || cp == 13 || cp == 0x2028 || cp == 0x2029) return symbol
            // Keep decimal points, version separators and times usable on the Chinese layout.
            if (Character.isDigit(cp)) return LATIN[key].toString()
            if (!Character.isLetter(cp)) continue
            return when (UnicodeScript.of(cp)) {
                UnicodeScript.LATIN -> LATIN[key].toString()
                UnicodeScript.HAN -> if (inAddress(tail)) LATIN[key].toString() else CHINESE[key].toString()
                else -> symbol
            }
        }
        return symbol
    }

    // A URL path or email domain can itself end in Han characters.
    private fun inAddress(tail: String): Boolean {
        val token = tail.takeLastWhile {
            !it.isWhitespace() && it !in "，。！？；：、,;()（）「」『』【】"
        }
        return "://" in token || token.startsWith("www.", ignoreCase = true) ||
            token.indexOf('@') > 0 || domainPath.containsMatchIn(token)
    }
}
